package org.quarkword.globalstyles.deployment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.node.TextNode;
import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.arc.Arc;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.Callable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.core.PostId;
import org.quarkword.core.SiteCreated;
import org.quarkword.core.SiteId;
import org.quarkword.core.SiteInfo;
import org.quarkword.globalstyles.ThemeSourceFiles;
import org.quarkword.globalstyles.runtime.UserPostSeed;
import org.quarkword.globalstyles.runtime.UserStylesPosts;
import org.quarkword.persistence.runtime.OptionWrites;
import org.quarkword.posts.PostChanges;
import org.quarkword.posts.PostSnapshot;
import org.quarkword.posts.Posts;
import org.quarkword.taxonomy.TermRef;
import org.quarkword.taxonomy.TermSnapshot;
import org.quarkword.taxonomy.Terms;

/**
 * The user global styles post seeded for every theme as WordPress creates it for a user who may save unfiltered HTML
 * (with no author), at start-up, when a site is created and when a site's theme changes; never twice for one
 * stylesheet, never when the theme's own or compatible name has a published post, and never failing the loop for a
 * site deleted meanwhile.
 */
class UserPostSeedDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = GlobalStylesApp.withThemes(UserPostSeedDbTest.class);

    static final String A = "qwgs-db-a";
    static final String B = "qwgs-db-b";
    static final String CLASSIC = "qwgs-db-classic";
    static final String KID = "qwgs-db-kid";

    /** WordPress's content of the post it creates, byte for byte. */
    static final String SEEDED = "{\"version\": 3, \"isGlobalStylesUserThemeJSON\": true }";

    @Inject
    @DataSource("quarkword")
    AgroalDataSource dataSource;

    private static <T> T bean(Class<T> type) {
        return Arc.container().instance(type).get();
    }

    private Optional<PostId> seed(SiteId site, String stylesheet, Optional<String> compatible) throws Exception {
        return Identities.onSite(
                site, Identities.system(), () -> bean(UserStylesPosts.class).seed(stylesheet, compatible));
    }

    private PostSnapshot stored(SiteId site, PostId post) throws Exception {
        return Identities.onSite(
                site, Identities.system(), () -> bean(Posts.class).find(post).orElseThrow());
    }

    private List<String> themeTerms(SiteId site, PostId post) throws Exception {
        return Identities.onSite(
                site,
                Identities.system(),
                () -> bean(Terms.class).postTerms(post, "wp_theme").stream()
                        .map(TermSnapshot::name)
                        .toList());
    }

    /** The site's published global styles posts under the theme term {@code theme}, by id. */
    private List<Long> postsOf(SiteId site, String theme) {
        return Jdbc.strings(
                        dataSource,
                        "select p.id from qw_post p, qw_term_assignment a, qw_term t where p.site_id = ?"
                                + " and a.post_id = p.id and t.id = a.term_id and t.taxonomy = 'wp_theme'"
                                + " and t.name = ? and p.type = 'wp_global_styles' and p.status = 'publish'"
                                + " order by p.id",
                        site.value(),
                        theme)
                .stream()
                .map(Long::valueOf)
                .filter(id -> theme.equals(termName(id)))
                .toList();
    }

    /** The exact name of the post's theme term (the query above may fold case or trailing spaces). */
    private String termName(long post) {
        List<String> names = Jdbc.strings(
                dataSource,
                "select t.name from qw_term t, qw_term_assignment a where a.post_id = ? and t.id = a.term_id"
                        + " and t.taxonomy = 'wp_theme'",
                post);
        return names.isEmpty() ? null : names.get(0);
    }

    @Test
    void hc14SeededPostColumns() throws Exception {
        SiteId site = TestData.site(dataSource);
        PostId post = seed(site, A, Optional.empty()).orElseThrow();
        PostSnapshot seeded = stored(site, post);
        assertThat(seeded.type()).isEqualTo("wp_global_styles");
        assertThat(seeded.title()).isEqualTo("Custom Styles");
        assertThat(seeded.content()).isEqualTo(SEEDED);
        assertThat(seeded.status()).isEqualTo("publish");
        assertThat(seeded.slug()).isEqualTo("wp-global-styles-qwgs-db-a");
        assertThat(seeded.author()).isEmpty();
        assertThat(seeded.commentStatus()).isEqualTo("closed");
        assertThat(seeded.pingStatus()).isEqualTo("closed");
        assertThat(seeded.excerpt()).isEmpty();
        assertThat(seeded.password()).isEmpty();
        assertThat(seeded.parent()).isEmpty();
        assertThat(seeded.menuOrder()).isZero();
        assertThat(seeded.meta()).isEmpty();
        assertThat(seeded.modifiedAt()).isEqualTo(seeded.publishedAt().orElseThrow());
        assertThat(themeTerms(site, post)).containsExactly(A);
        assertThat(bean(UserStylesPosts.class).pristine(seeded)).isTrue();

        // the slug is WordPress's for each stylesheet: urlencoded, then the slug rules
        Map<String, String> slugs = Map.of(
                "a/b", "wp-global-styles-a%2fb",
                "A B", "wp-global-styles-ab",
                "\u00e9", "wp-global-styles-%c3%a9");
        for (Map.Entry<String, String> slug : slugs.entrySet()) {
            SiteId own = TestData.site(dataSource);
            PostId named = seed(own, slug.getKey(), Optional.empty()).orElseThrow();
            assertThat(stored(own, named).slug()).as(slug.getKey()).isEqualTo(slug.getValue());
            assertThat(themeTerms(own, named)).as(slug.getKey()).containsExactly(slug.getKey());
        }

        // a name whose term slug another theme's term already has would get that term (the assignment looks a name
        // up by its slug first) and never be found: nothing is seeded
        SiteId shared = TestData.site(dataSource);
        seed(shared, "a/b", Optional.empty()).orElseThrow();
        assertThatThrownBy(() -> seed(shared, "A B", Optional.empty()))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("A B");
        assertThat(TestData.stylesPosts(dataSource, shared)).hasSize(1);
    }

    @Test
    void everyThemeGetsItsPost() throws Exception {
        // the main site was seeded at start-up, once, with the default theme
        assertThat(postsOf(TestData.MAIN, A)).hasSize(1);

        Map<String, Optional<String>> installed = bean(ThemeSourceFiles.class).installed();
        assertThat(installed.keySet())
                .containsExactly(
                        A,
                        B,
                        CLASSIC,
                        KID,
                        "qwgs-db-partials",
                        "qwgs-db-partials-kid",
                        "qwrest",
                        "qwrestkid",
                        "qwgs-duotone");
        List<SiteId> sites = new ArrayList<>();
        for (String theme : installed.keySet()) {
            sites.add(TestData.site(dataSource, theme));
        }
        bean(UserPostSeed.class).seedSites(sites);
        for (int i = 0; i < sites.size(); i++) {
            String theme = List.copyOf(installed.keySet()).get(i);
            assertThat(postsOf(sites.get(i), theme)).as(theme).hasSize(1);
            assertThat(TestData.stylesPosts(dataSource, sites.get(i))).as(theme).hasSize(1);
        }

        // a change of the stylesheet option seeds the new theme's post, once committed
        SiteId site = TestData.site(dataSource, A);
        setStylesheet(site, CLASSIC);
        assertThat(Eventually.holds(() -> postsOf(site, CLASSIC).size() == 1)).isTrue();
        setStylesheet(site, KID);
        assertThat(Eventually.holds(() -> postsOf(site, KID).size() == 1)).isTrue();
        // a name no installed theme has seeds nothing
        setStylesheet(site, "qwgs-db-missing");
        assertThat(Eventually.stays(() -> TestData.stylesPosts(dataSource, site).size() == 2))
                .isTrue();
    }

    @Test
    void seedingIsIdempotentAndNeverClobbers() throws Exception {
        // seeded twice: one post
        SiteId twice = TestData.site(dataSource);
        PostId first = seed(twice, A, Optional.empty()).orElseThrow();
        assertThat(seed(twice, A, Optional.empty())).isEmpty();
        assertThat(TestData.stylesPosts(dataSource, twice)).containsExactly(first.value());

        // on four threads at once: one post
        SiteId raced = TestData.site(dataSource);
        Callable<Object> seeding = () -> seed(raced, A, Optional.empty());
        List<Object> results = Races.run(List.of(seeding, seeding, seeding, seeding));
        assertThat(results).allSatisfy(result -> assertThat(result).isInstanceOf(Optional.class));
        assertThat(results.stream().filter(result -> ((Optional<?>) result).isPresent()))
                .hasSize(1);
        assertThat(postsOf(raced, A)).hasSize(1);

        // a stylesheet change racing the start-up loop: never two posts of one stylesheet
        for (int round = 0; round < 3; round++) {
            SiteId site = TestData.site(dataSource, CLASSIC);
            Races.run(List.of(
                    () -> {
                        setStylesheet(site, B);
                        return null;
                    },
                    () -> {
                        bean(UserPostSeed.class).seedSites(List.of(site));
                        return null;
                    },
                    () -> {
                        bean(UserPostSeed.class).seedSites(List.of(site));
                        return null;
                    }));
            assertThat(Eventually.holds(() -> postsOf(site, B).size() == 1)).isTrue();
            assertThat(Eventually.stays(() -> postsOf(site, B).size() == 1
                            && postsOf(site, CLASSIC).size() <= 1))
                    .isTrue();
        }

        // the theme's own published post: nothing seeded
        SiteId own = TestData.site(dataSource);
        PostId kept = TestData.stylesPost(dataSource, own, A, "publish", "2026-01-01T09:00:00Z", "{}");
        assertThat(seed(own, A, Optional.empty())).isEmpty();
        assertThat(TestData.stylesPosts(dataSource, own)).containsExactly(kept.value());
        assertThat(stored(own, kept).content()).isEqualTo("{}");

        // the compatible theme's published post: nothing seeded
        SiteId compatible = TestData.site(dataSource);
        PostId theirs = TestData.stylesPost(dataSource, compatible, A, "publish", "2026-01-01T09:00:00Z", "{}");
        assertThat(seed(compatible, B, Optional.of(A))).isEmpty();
        assertThat(TestData.stylesPosts(dataSource, compatible)).containsExactly(theirs.value());

        // a draft is no post: seeded
        SiteId drafted = TestData.site(dataSource);
        PostId draft = TestData.stylesPost(dataSource, drafted, A, "draft", "2026-01-01T09:00:00Z", "{}");
        PostId made = seed(drafted, A, Optional.empty()).orElseThrow();
        assertThat(TestData.stylesPosts(dataSource, drafted)).containsExactly(draft.value(), made.value());

        // a site deleted after the loop read the ids is skipped; the next sites are still seeded
        SiteId before = TestData.site(dataSource);
        SiteId gone = TestData.site(dataSource);
        SiteId after = TestData.site(dataSource);
        TestData.deleteSite(dataSource, gone);
        bean(UserPostSeed.class).seedSites(List.of(before, gone, after));
        assertThat(postsOf(before, A)).hasSize(1);
        assertThat(postsOf(after, A)).hasSize(1);
        assertThat(TestData.stylesPosts(dataSource, gone)).isEmpty();
    }

    /**
     * The seeding and other writers of the same theme's {@code wp_theme} term (template parts given the theme's term at
     * the moment the theme is seeded) create the term at once: every writer takes the site's post lock before it looks
     * the name up, so one creates the term, the others find it, and all of them succeed.
     */
    @Test
    void seedingAndAnotherWriterOfTheThemeTermBothSucceed() throws Exception {
        for (int round = 0; round < 10; round++) {
            SiteId site = TestData.site(dataSource);
            PostId header = templatePart(site, "header");
            PostId footer = templatePart(site, "footer");
            List<Object> results = Races.run(List.of(
                    () -> seed(site, A, Optional.empty()),
                    () -> themeTerm(site, header, A),
                    () -> themeTerm(site, footer, A)));
            assertThat(results).as("round %d", round).noneMatch(result -> result instanceof Exception);
            assertThat(Jdbc.strings(
                            dataSource,
                            "select name from qw_term where site_id = ? and taxonomy = 'wp_theme'",
                            site.value()))
                    .as("round %d", round)
                    .containsExactly(A);
            assertThat(themeTerms(site, header)).as("round %d", round).containsExactly(A);
            assertThat(themeTerms(site, footer)).as("round %d", round).containsExactly(A);
            assertThat(postsOf(site, A)).as("round %d", round).hasSize(1);
        }
    }

    /** A published template part of the site, without terms, saved as the system. */
    private PostId templatePart(SiteId site, String slug) throws Exception {
        return Identities.onSite(
                site,
                Identities.system(),
                () -> bean(Posts.class)
                        .create(PostChanges.builder()
                                .type("wp_template_part")
                                .status("publish")
                                .title(slug)
                                .slug(slug)
                                .content("")
                                .build())
                        .id());
    }

    @Test
    void aSiteCreatedLaterGetsItsPostWithoutAThemeModule() throws Exception {
        // this application has no theme module: nothing writes a new site's stylesheet option, and the creation alone
        // seeds the post of the site's active theme once committed
        SiteId named = TestData.site(dataSource, B);
        created(named);
        assertThat(Eventually.holds(() -> postsOf(named, B).size() == 1)).isTrue();
        // a site without the option runs the default theme, whose post it gets
        SiteId plain = TestData.site(dataSource);
        created(plain);
        assertThat(Eventually.holds(() -> postsOf(plain, A).size() == 1)).isTrue();
        assertThat(Eventually.stays(
                        () -> TestData.stylesPosts(dataSource, plain).size() == 1))
                .isTrue();

        // created twice over, and the start-up loop at the same moment: one post
        SiteId twice = TestData.site(dataSource, KID);
        Races.run(List.of(
                () -> {
                    created(twice);
                    return null;
                },
                () -> {
                    created(twice);
                    return null;
                },
                () -> {
                    bean(UserPostSeed.class).seedSites(List.of(twice));
                    return null;
                }));
        assertThat(Eventually.holds(() -> postsOf(twice, KID).size() == 1)).isTrue();
        assertThat(Eventually.stays(
                        () -> TestData.stylesPosts(dataSource, twice).size() == 1))
                .isTrue();

        // both paths for one new site (a theme module writing the option in the creating transaction): one post of
        // the theme the option names
        for (int round = 0; round < 3; round++) {
            SiteId both = TestData.site(dataSource);
            Identities.onSite(both, Identities.system(), () -> {
                QuarkusTransaction.requiringNew().run(() -> {
                    bean(OptionWrites.class).set(both, "stylesheet", TextNode.valueOf(CLASSIC), null);
                    fireCreated(both);
                });
                return null;
            });
            assertThat(Eventually.holds(() -> postsOf(both, CLASSIC).size() == 1))
                    .isTrue();
            assertThat(Eventually.stays(
                            () -> TestData.stylesPosts(dataSource, both).size() == 1))
                    .isTrue();
        }
    }

    /**
     * Announces the creation of {@code site} as the sites module does, in a transaction of its own, bound to the new
     * site as the system (the other observers write the site's own rows).
     */
    private void created(SiteId site) throws Exception {
        Identities.onSite(site, Identities.system(), () -> {
            QuarkusTransaction.requiringNew().run(() -> fireCreated(site));
            return null;
        });
    }

    private static void fireCreated(SiteId site) {
        SiteInfo info = new SiteInfo(site, "styles.test", "/", "styles", 1, false, false, false, false);
        Arc.container()
                .beanManager()
                .getEvent()
                .select(SiteCreated.class)
                .fire(new SiteCreated(site, Instant.now(), info));
    }

    /** Gives {@code post} the {@code wp_theme} term named {@code theme} (made when missing), as the system. */
    private Object themeTerm(SiteId site, PostId post, String theme) throws Exception {
        return Identities.onSite(
                site,
                Identities.system(),
                () -> bean(Terms.class).setPostTerms(post, "wp_theme", List.of(TermRef.name(theme)), false));
    }

    /** Sets the site's {@code stylesheet} option through the options writes, as the system bound to the site. */
    private void setStylesheet(SiteId site, String stylesheet) throws Exception {
        Identities.onSite(
                site,
                Identities.system(),
                () -> bean(OptionWrites.class).set(site, "stylesheet", TextNode.valueOf(stylesheet), null));
    }
}
