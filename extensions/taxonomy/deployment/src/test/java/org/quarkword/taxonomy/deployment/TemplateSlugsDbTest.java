package org.quarkword.taxonomy.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.security.identity.SecurityIdentity;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.core.PostId;
import org.quarkword.core.SiteId;
import org.quarkword.core.TermId;
import org.quarkword.core.UserId;
import org.quarkword.posts.PostChanges;
import org.quarkword.posts.PostSlugFilter;
import org.quarkword.posts.PostSnapshot;
import org.quarkword.posts.Posts;
import org.quarkword.posts.SlugContext;
import org.quarkword.taxonomy.TermRef;
import org.quarkword.taxonomy.Terms;

/**
 * Template and template part slugs are unique per theme, as WordPress makes them: a published template or part is
 * checked against the published (and, for a caller who may read them, private) posts of its type under the same
 * {@code wp_theme} term; on insert that is the active theme, or the theme the caller names; on update the post's first
 * theme term by name, or the active theme when it has none. Drafts never take part, feed names are no exception, and
 * theme names are compared exactly on both databases. The active theme is {@code qwhybrid}.
 */
class TemplateSlugsDbTest {

    /**
     * Holds each writer of a template part in the slug filter, after its slug is made unique and before it is
     * written, until the other writer arrives or two seconds pass. Armed only by the concurrency test.
     */
    @ApplicationScoped
    static class Rendezvous implements PostSlugFilter {
        private volatile CountDownLatch arrivals = new CountDownLatch(0);

        void expect(int writers) {
            arrivals = new CountDownLatch(writers);
        }

        @Override
        public String apply(String uniqueSlug, SlugContext context) {
            if (context.type().equals(PART)) {
                CountDownLatch latch = arrivals;
                latch.countDown();
                try {
                    latch.await(2, TimeUnit.SECONDS);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                }
            }
            return uniqueSlug;
        }
    }

    @RegisterExtension
    static final QuarkusExtensionTest app = TaxonomyApp.multisite(TemplateSlugsDbTest.class, Rendezvous.class)
            .overrideConfigKey("quarkword.theme.synthetic.stylesheet", "qwhybrid");

    private static final String PART = "wp_template_part";

    private static final String TEMPLATE = "wp_template";

    @Inject
    @DataSource("quarkword")
    AgroalDataSource dataSource;

    @Inject
    Posts posts;

    @Inject
    Terms terms;

    @Inject
    Rendezvous rendezvous;

    @AfterEach
    void disarm() {
        rendezvous.expect(0);
    }

    @Test
    void perThemeAsWordPress() throws Exception {
        // a published part of the active theme takes the name
        SiteId same = TestData.site(dataSource);
        TermId sameHybrid = theme(same, "qwhybrid");
        row(same, PART, "publish", "header", sameHybrid);
        assertThat(insert(same, part("header"), sameHybrid)).isEqualTo("header-2");
        // a template of the active theme: the second and the third get a number
        SiteId templates = TestData.site(dataSource);
        TermId templatesHybrid = theme(templates, "qwhybrid");
        row(templates, TEMPLATE, "publish", "single", templatesHybrid);
        assertThat(insert(templates, template("single"), templatesHybrid)).isEqualTo("single-2");
        assertThat(insert(templates, template("single"), templatesHybrid)).isEqualTo("single-3");
        // only another theme has the name: a new part keeps it, then its first update, under that theme, renames it
        SiteId otherOnly = TestData.site(dataSource);
        TermId otherOnlyClassic = theme(otherOnly, "qwclassicb");
        row(otherOnly, PART, "publish", "header", otherOnlyClassic);
        PostSnapshot classic = create(otherOnly, part("header"), otherOnlyClassic);
        assertThat(classic.slug()).isEqualTo("header");
        assertThat(update(otherOnly, classic.id())).isEqualTo("header-2");
        // the active theme has the name: a part made for another theme is renamed on insert, and stays so
        SiteId active = TestData.site(dataSource);
        row(active, PART, "publish", "header", theme(active, "qwhybrid"));
        PostSnapshot forClassic = create(active, part("header"), theme(active, "qwclassicb"));
        assertThat(forClassic.slug()).isEqualTo("header-2");
        assertThat(update(active, forClassic.id())).isEqualTo("header-2");
        // the given names become the stored one first, then collide with it
        SiteId accents = TestData.site(dataSource);
        TermId accentsHybrid = theme(accents, "qwhybrid");
        row(accents, PART, "publish", "header", accentsHybrid);
        assertThat(insert(accents, part("h\u00e9ader"), accentsHybrid)).isEqualTo("header-2");
        assertThat(insert(accents, part("HEADER"), accentsHybrid)).isEqualTo("header-3");
        SiteId utf8 = TestData.site(dataSource);
        TermId utf8Hybrid = theme(utf8, "qwhybrid");
        PostChanges.Builder japanese = PostChanges.builder()
                .type(PART)
                .status("publish")
                .title("\u65e5\u672c")
                .content("x");
        assertThat(insert(utf8, japanese, utf8Hybrid)).isEqualTo("%e6%97%a5%e6%9c%ac");
        assertThat(insert(utf8, japanese, utf8Hybrid)).isEqualTo("%e6%97%a5%e6%9c%ac-2");
        // a part without a theme term is checked against the active theme when updated
        SiteId bare = TestData.site(dataSource);
        row(bare, PART, "publish", "header", theme(bare, "qwhybrid"));
        PostId termless = row(bare, PART, "publish", "header");
        assertThat(update(bare, termless)).isEqualTo("header-2");
        // and a part without a theme term blocks nobody
        SiteId none = TestData.site(dataSource);
        row(none, PART, "publish", "header");
        assertThat(update(none, row(none, PART, "publish", "header"))).isEqualTo("header");
        assertThat(insert(none, part("header"), theme(none, "qwhybrid"))).isEqualTo("header");
        // a part under two themes is checked under the first by name
        SiteId twoTerms = TestData.site(dataSource);
        TermId twoTermsHybrid = theme(twoTerms, "qwhybrid");
        TermId twoTermsClassic = theme(twoTerms, "qwclassicb");
        row(twoTerms, PART, "publish", "header", twoTermsHybrid);
        assertThat(update(twoTerms, row(twoTerms, PART, "publish", "header", twoTermsClassic, twoTermsHybrid)))
                .isEqualTo("header");
        SiteId twoTermsB = TestData.site(dataSource);
        TermId twoTermsBClassic = theme(twoTermsB, "qwclassicb");
        TermId twoTermsBHybrid = theme(twoTermsB, "qwhybrid");
        row(twoTermsB, PART, "publish", "header", twoTermsBClassic);
        assertThat(update(twoTermsB, row(twoTermsB, PART, "publish", "header", twoTermsBHybrid, twoTermsBClassic)))
                .isEqualTo("header-2");
        // scheduled and trashed parts block nothing
        SiteId later = TestData.site(dataSource);
        TermId laterHybrid = theme(later, "qwhybrid");
        row(later, PART, "future", "header", laterHybrid);
        row(later, PART, "trash", "header", laterHybrid);
        assertThat(insert(later, part("header"), laterHybrid)).isEqualTo("header");
        // feed names are no exception for templates and parts
        SiteId feeds = TestData.site(dataSource);
        TermId feedsHybrid = theme(feeds, "qwhybrid");
        assertThat(insert(feeds, part("feed"), feedsHybrid)).isEqualTo("feed");
        assertThat(insert(feeds, template("embed"), feedsHybrid)).isEqualTo("embed");
    }

    @Test
    void privateRowsBlockOnlyCallersWhoMayReadThem() throws Exception {
        SiteId site = TestData.site(dataSource);
        TermId hybrid = theme(site, "qwhybrid");
        row(site, PART, "private", "header", hybrid);
        row(site, TEMPLATE, "private", "single", hybrid);
        // with no user behind the write, the private rows are not seen
        assertThat(insert(site, part("header"), null)).isEqualTo("header");
        assertThat(insert(site, template("single"), null)).isEqualTo("single");
        // an administrator reads them
        SiteId admin = TestData.site(dataSource);
        row(admin, PART, "private", "header", theme(admin, "qwhybrid"));
        UserId administrator = TestData.profile(dataSource, "administrator");
        TestData.member(dataSource, admin, administrator, "[\"administrator\"]");
        assertThat(Identities.onSite(
                        admin,
                        Identities.user(administrator),
                        () -> posts.create(part("header").build()).slug()))
                .isEqualTo("header-2");
    }

    @Test
    void draftsNeverBlock() throws Exception {
        SiteId site = TestData.site(dataSource);
        TermId hybrid = theme(site, "qwhybrid");
        row(site, PART, "draft", "header", hybrid);
        assertThat(insert(site, part("header"), hybrid)).isEqualTo("header");
        assertThat(insert(site, part("header").status("draft"), hybrid)).isEqualTo("header");
        // drafts, pending and auto-draft parts keep a taken name
        SiteId taken = TestData.site(dataSource);
        TermId takenHybrid = theme(taken, "qwhybrid");
        row(taken, PART, "publish", "header", takenHybrid);
        assertThat(insert(taken, part("header").status("pending"), takenHybrid)).isEqualTo("header");
        assertThat(insert(taken, part("header").status("auto-draft"), takenHybrid))
                .isEqualTo("header");
    }

    @Test
    void otherTypesNeverCollide() throws Exception {
        SiteId site = TestData.site(dataSource);
        TermId hybrid = theme(site, "qwhybrid");
        row(site, "page", "publish", "header");
        row(site, TEMPLATE, "publish", "header", hybrid);
        assertThat(insert(site, part("header"), hybrid)).isEqualTo("header");
        SiteId parts = TestData.site(dataSource);
        TermId partsHybrid = theme(parts, "qwhybrid");
        row(parts, PART, "publish", "header", partsHybrid);
        assertThat(insert(parts, template("header"), partsHybrid)).isEqualTo("header");
    }

    @Test
    void longSlugs() throws Exception {
        SiteId site = TestData.site(dataSource);
        TermId hybrid = theme(site, "qwhybrid");
        row(site, PART, "publish", "a".repeat(200), hybrid);
        String slug = insert(site, part("a".repeat(200)), hybrid);
        assertThat(slug).hasSize(200).endsWith("aa-2").isEqualTo("a".repeat(198) + "-2");
    }

    @Test
    void callerThemeOnInsert() throws Exception {
        // the active theme has a header: a part the caller makes for another theme keeps the name
        SiteId site = TestData.site(dataSource);
        row(site, PART, "publish", "header", theme(site, "qwhybrid"));
        TermId classic = theme(site, "qwclassicb");
        PostSnapshot forClassic = create(site, part("header").templateTheme("qwclassicb"), classic);
        assertThat(forClassic.slug()).isEqualTo("header");
        // and keeps it on update, now that its own theme term is checked
        assertThat(update(site, forClassic.id())).isEqualTo("header");
        // the named theme's own header takes the name
        assertThat(insert(site, part("header").templateTheme("qwclassicb"), classic))
                .isEqualTo("header-2");
        assertThat(insert(site, part("header").templateTheme("qwhybrid"), null)).isEqualTo("header-2");
        // the theme an update names is not read: the post's own term is
        SiteId updated = TestData.site(dataSource);
        TermId updatedHybrid = theme(updated, "qwhybrid");
        row(updated, PART, "publish", "header", updatedHybrid);
        PostId second = row(updated, PART, "publish", "header", updatedHybrid);
        assertThat(Identities.onSite(
                        updated,
                        Identities.system(),
                        () -> posts.update(
                                        second,
                                        PostChanges.builder()
                                                .title("y")
                                                .templateTheme("qwclassicb")
                                                .build())
                                .slug()))
                .isEqualTo("header-2");
        // other types do not read it
        SiteId other = TestData.site(dataSource);
        row(other, "post", "publish", "hello");
        assertThat(insert(
                        other,
                        PostChanges.builder()
                                .status("publish")
                                .title("x")
                                .slug("hello")
                                .templateTheme("qwclassicb"),
                        null))
                .isEqualTo("hello-2");
    }

    @Test
    void exactNames() throws Exception {
        SiteId site = TestData.site(dataSource);
        TermId hybrid = theme(site, "qwhybrid");
        row(
                site,
                PART,
                "publish",
                "header",
                TestData.term(dataSource, site, "wp_theme", "QWHybrid", "qwhybrid-2", null));
        row(
                site,
                PART,
                "publish",
                "header",
                TestData.term(dataSource, site, "wp_theme", "qwhybrid\u00e9", "qwhybride", null));
        row(
                site,
                PART,
                "publish",
                "header",
                TestData.term(dataSource, site, "wp_theme", "qwhybrid ", "qwhybrid-3", null));
        row(site, PART, "publish", "header ", hybrid);
        assertThat(insert(site, part("header"), hybrid)).isEqualTo("header");
        // each odd name is a theme of its own
        assertThat(insert(site, part("header").templateTheme("QWHybrid"), null)).isEqualTo("header-2");
        assertThat(insert(site, part("header").templateTheme("qwhybrid\u00e9"), null))
                .isEqualTo("header-2");
        // hostile theme names find nothing and fail nothing; an empty one is no theme given
        long started = System.nanoTime();
        SiteId oddSite = TestData.site(dataSource);
        row(oddSite, PART, "publish", "header", theme(oddSite, "qwhybrid"));
        assertThat(insert(oddSite, part("header").templateTheme(""), null)).isEqualTo("header-2");
        // what a save would give without a caller's theme: the active theme's header takes the name
        assertThat(onSite(
                        oddSite,
                        Identities.system(),
                        () -> posts.uniqueSlug(PART, "header", Optional.empty(), Optional.empty(), "publish")))
                .isEqualTo("header-2");
        for (String odd :
                new String[] {"\u0000", "qwhybrid\u0000", "qwhybrid".repeat(1_200), "\ud800", "../qwhybrid"}) {
            assertThat(insert(oddSite, part("odd").templateTheme(odd), null))
                    .as(odd)
                    .isEqualTo("odd");
            assertThat(insert(oddSite, part("header").templateTheme(odd), null))
                    .as(odd)
                    .isEqualTo("header");
        }
        assertThat(Duration.ofNanos(System.nanoTime() - started)).isLessThan(Duration.ofSeconds(10));
    }

    @Test
    void concurrentInsertsPerTheme() throws Exception {
        // two writers of one theme meet after their slug checks: the site's post lock lets one through first
        SiteId site = TestData.site(dataSource);
        TermId hybrid = theme(site, "qwhybrid");
        rendezvous.expect(2);
        List<Object> one = Races.run(List.<Callable<Object>>of(
                () -> insert(site, part("header").templateTheme("qwhybrid"), hybrid),
                () -> insert(site, part("header").templateTheme("qwhybrid"), hybrid)));
        assertThat(one).containsExactlyInAnyOrder("header", "header-2");
        // two writers of two themes both keep the name
        SiteId two = TestData.site(dataSource);
        TermId twoHybrid = theme(two, "qwhybrid");
        TermId twoClassic = theme(two, "qwclassicb");
        rendezvous.expect(2);
        List<Object> both = Races.run(List.<Callable<Object>>of(
                () -> insert(two, part("header").templateTheme("qwhybrid"), twoHybrid),
                () -> insert(two, part("header").templateTheme("qwclassicb"), twoClassic)));
        assertThat(both).containsExactly("header", "header");
        assertThat(Jdbc.strings(
                        dataSource,
                        "select slug from qw_post where site_id = ? and type = '" + PART + "' order by slug",
                        two.value()))
                .containsExactly("header", "header");
    }

    private static PostChanges.Builder part(String slug) {
        return PostChanges.builder()
                .type(PART)
                .status("publish")
                .title("x")
                .content("x")
                .slug(slug);
    }

    private static PostChanges.Builder template(String slug) {
        return PostChanges.builder()
                .type(TEMPLATE)
                .status("publish")
                .title("x")
                .content("x")
                .slug(slug);
    }

    /** Creates the post as the system and, when {@code term} is given, gives it that theme in the same transaction. */
    private PostSnapshot create(SiteId site, PostChanges.Builder changes, TermId term) throws Exception {
        return onSite(site, Identities.system(), () -> {
            PostSnapshot post = posts.create(changes.build());
            if (term != null) {
                terms.setPostTerms(post.id(), "wp_theme", List.of(TermRef.id(term)), false);
            }
            return post;
        });
    }

    private String insert(SiteId site, PostChanges.Builder changes, TermId term) throws Exception {
        return create(site, changes, term).slug();
    }

    /** Saves the post again with a new title, as the system; its slug. */
    private String update(SiteId site, PostId post) throws Exception {
        return onSite(
                site,
                Identities.system(),
                () -> posts.update(post, PostChanges.builder().title("y").build())
                        .slug());
    }

    private static <T> T onSite(SiteId site, SecurityIdentity identity, Callable<T> work) throws Exception {
        return Identities.onSite(site, identity, work);
    }

    private TermId theme(SiteId site, String name) {
        return TestData.term(dataSource, site, "wp_theme", name, name, null);
    }

    /** A row of {@code type} and {@code status} whose stored slug is {@code slug}, written past the service. */
    private PostId row(SiteId site, String type, String status, String slug, TermId... themes) {
        PostId post = TestData.post(dataSource, site, type, status, slug, slug);
        for (TermId theme : themes) {
            TestData.assign(dataSource, site, post, theme);
        }
        return post;
    }
}
