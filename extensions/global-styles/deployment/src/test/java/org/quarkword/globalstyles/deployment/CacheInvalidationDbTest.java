package org.quarkword.globalstyles.deployment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.quarkword.globalstyles.deployment.Styles.bean;

import com.fasterxml.jackson.databind.node.TextNode;
import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.arc.Arc;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.core.PostId;
import org.quarkword.core.SiteDeleted;
import org.quarkword.core.SiteDirectory;
import org.quarkword.core.SiteId;
import org.quarkword.core.TermId;
import org.quarkword.globalstyles.GlobalStyles;
import org.quarkword.globalstyles.ResolvedStyles;
import org.quarkword.globalstyles.runtime.GlobalStylesResolver;
import org.quarkword.globalstyles.runtime.SiteResolution;
import org.quarkword.persistence.runtime.OptionWrites;
import org.quarkword.posts.PostChanges;
import org.quarkword.posts.PostImports;
import org.quarkword.posts.Posts;
import org.quarkword.taxonomy.TermChanges;
import org.quarkword.taxonomy.TermRef;
import org.quarkword.taxonomy.Terms;

/**
 * A change to a site's global styles shows on the site's next read, never later: every write of its user post, every
 * change of the post's theme term, a change of the {@code stylesheet} or {@code template} option and the site's
 * deletion drop what the cache holds for the site once committed, and a read racing a save never keeps the styles from
 * before the save. A change made past every service is not seen until such a change, and writes that cannot change
 * the styles (another post type, other taxonomies, other options) leave what the cache holds alone.
 */
class CacheInvalidationDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = GlobalStylesApp.withThemes(CacheInvalidationDbTest.class);

    static final String A = "qwgs-db-a";
    static final String B = "qwgs-db-b";

    /**
     * Eight times the slowest read measured on the machine the bound was set on (a miss on a new site, 30 ms through a
     * site scope of its own; the CI runners are about two and a half times slower), rounded up to whole seconds.
     */
    static final Duration MISS_BOUND = Duration.ofSeconds(1);

    /** The same for a read the cache answers (measured: 6 ms, the site scope's own cost included). */
    static final Duration HIT_BOUND = Duration.ofSeconds(1);

    @Inject
    @DataSource("quarkword")
    AgroalDataSource dataSource;

    /** Injected, so the application keeps the bean: nothing else in it uses the importer's writes. */
    @Inject
    PostImports imports;

    /** The site's next read equals its resolution made past the cache; returns the user text colour read. */
    private static String seen(SiteId site, String change) throws Exception {
        String color = Styles.color(site);
        SiteResolution fresh = Styles.fresh(site, true);
        assertThat(Styles.current(site).settings()).as(change).isEqualTo(fresh.settings());
        assertThat(Styles.current(site).styles()).as(change).isEqualTo(fresh.styles());
        assertThat(Styles.current(site).userPostId()).as(change).isEqualTo(fresh.userPostId());
        assertThat(bean(GlobalStylesResolver.class).cached(site)).as(change).isTrue();
        return color;
    }

    private static <T> T system(SiteId site, Callable<T> work) throws Exception {
        return Styles.asSystem(site, work);
    }

    private static void option(SiteId site, String name, String value) throws Exception {
        system(site, () -> bean(OptionWrites.class).set(site, name, TextNode.valueOf(value), null));
    }

    private static void terms(SiteId site, PostId post, String name) throws Exception {
        system(site, () -> bean(Terms.class).setPostTerms(post, "wp_theme", List.of(TermRef.name(name)), false));
    }

    private static PostChanges content(String color) {
        return PostChanges.builder().content(Styles.content(color)).build();
    }

    private static PostChanges status(String status) {
        return PostChanges.builder().status(status).build();
    }

    @Test
    void everyChangeIsSeenOnTheNextRead() throws Exception {
        SiteId site = TestData.site(dataSource, A);
        assertThat(seen(site, "no post")).isEmpty();

        // a post written past every service is not seen while the site's styles are kept
        PostId post =
                TestData.stylesPost(dataSource, site, A, "publish", "2026-01-01T09:00:00Z", Styles.content("#0a0a0a"));
        assertThat(Styles.color(site)).isEmpty();
        // the template option changes: the post is seen
        option(site, "template", A);
        assertThat(seen(site, "template")).isEqualTo("#0a0a0a");

        Styles.update(site, post, content("#0b0b0b"));
        assertThat(seen(site, "saved")).isEqualTo("#0b0b0b");

        Styles.update(site, post, status("draft"));
        assertThat(seen(site, "status draft")).isEmpty();
        Styles.update(site, post, status("publish"));
        assertThat(seen(site, "status publish")).isEqualTo("#0b0b0b");

        system(site, () -> bean(Posts.class).trash(post));
        assertThat(seen(site, "trashed")).isEmpty();
        system(site, () -> bean(Posts.class).untrash(post));
        seen(site, "restored");
        Styles.update(site, post, status("publish"));
        assertThat(seen(site, "published again")).isEqualTo("#0b0b0b");

        // an import's backfill rewrites the text
        system(site, () -> {
            imports.replaceText(post, Styles.content("#0c0c0c"), "");
            return null;
        });
        assertThat(seen(site, "text replaced")).isEqualTo("#0c0c0c");

        // the post's theme term changes
        terms(site, post, B);
        assertThat(seen(site, "other theme's term")).isEmpty();
        terms(site, post, A);
        assertThat(seen(site, "own term again")).isEqualTo("#0c0c0c");

        // the theme term itself is renamed, then deleted
        TermId term = TestData.themeTerm(dataSource, site, A);
        system(
                site,
                () -> bean(Terms.class)
                        .update(
                                term,
                                "wp_theme",
                                TermChanges.builder().name("qwgs-db-renamed").build()));
        assertThat(seen(site, "term renamed")).isEmpty();
        system(
                site,
                () -> bean(Terms.class)
                        .update(term, "wp_theme", TermChanges.builder().name(A).build()));
        assertThat(seen(site, "term named back")).isEqualTo("#0c0c0c");
        system(site, () -> bean(Terms.class).delete(term, "wp_theme"));
        assertThat(seen(site, "term deleted")).isEmpty();
        terms(site, post, A);
        assertThat(seen(site, "term given again")).isEqualTo("#0c0c0c");

        // the active theme changes to one declaring itself compatible with the old one: it reads the old theme's
        // post, and gets no seeded post of its own (the compatible name has a published post)
        option(site, "stylesheet", B);
        assertThat(Styles.current(site).stylesheet()).isEqualTo(B);
        assertThat(seen(site, "stylesheet")).isEqualTo("#0c0c0c");
        assertThat(Eventually.stays(() -> TestData.stylesPosts(dataSource, site).size() == 1))
                .isTrue();
        // a change past every service, then the stylesheet back: the change is seen
        Jdbc.update(dataSource, "update qw_post set content = ? where id = ?", Styles.content("#0e0e0e"), post.value());
        assertThat(Styles.color(site)).isEqualTo("#0c0c0c");
        option(site, "stylesheet", A);
        assertThat(seen(site, "stylesheet back")).isEqualTo("#0e0e0e");

        // deleted for good
        system(site, () -> bean(Posts.class).delete(post, true));
        assertThat(seen(site, "deleted")).isEmpty();

        // the site is deleted
        system(site, () -> {
            Arc.container()
                    .beanManager()
                    .getEvent()
                    .select(SiteDeleted.class)
                    .fire(new SiteDeleted(
                            site,
                            Instant.now(),
                            bean(SiteDirectory.class).find(site).orElseThrow()));
            return null;
        });
        assertThat(bean(GlobalStylesResolver.class).cached(site)).isFalse();
    }

    @Test
    void unrelatedWritesLeaveTheKeptStylesAlone() throws Exception {
        SiteId site = TestData.site(dataSource, A);
        TestData.stylesPost(dataSource, site, A, "publish", "2026-01-01T09:00:00Z", Styles.content("#0f0f0f"));
        ResolvedStyles kept = Styles.current(site);
        assertThat(Styles.color(site)).isEqualTo("#0f0f0f");

        // a post of another type: created, saved, given a category and a tag, trashed, restored, deleted
        PostId post = system(
                site,
                () -> bean(Posts.class)
                        .create(PostChanges.builder()
                                .type("post")
                                .status("publish")
                                .title("Unrelated")
                                .content("<p>x</p>")
                                .build())
                        .id());
        Styles.update(site, post, PostChanges.builder().content("<p>y</p>").build());
        system(
                site,
                () -> bean(Terms.class)
                        .setPostTerms(post, "category", List.of(TermRef.name("Unrelated category")), false));
        system(site, () -> bean(Terms.class).setPostTerms(post, "post_tag", List.of(TermRef.name("unrelated")), false));
        system(site, () -> bean(Posts.class).trash(post));
        system(site, () -> bean(Posts.class).untrash(post));
        system(site, () -> bean(Posts.class).delete(post, true));
        // an option other than the theme's
        option(site, "blogname", "Unrelated");

        assertThat(Styles.current(site)).isSameAs(kept);
        assertThat(bean(GlobalStylesResolver.class).cached(site)).isTrue();
    }

    @Test
    void aReadRacingASaveNeverKeepsTheOldStyles() throws Exception {
        SiteId site = TestData.site(dataSource, A);
        PostId post =
                TestData.stylesPost(dataSource, site, A, "publish", "2026-01-01T09:00:00Z", Styles.content("#100000"));
        assertThat(Styles.color(site)).isEqualTo("#100000");

        AtomicBoolean stop = new AtomicBoolean();
        List<Callable<Object>> tasks = new ArrayList<>();
        for (int reader = 0; reader < 8; reader++) {
            tasks.add(() -> {
                int reads = 0;
                while (!stop.get()) {
                    Styles.color(site);
                    reads++;
                }
                return reads;
            });
        }
        tasks.add(() -> {
            try {
                for (int save = 1; save <= 20; save++) {
                    String color = String.format("#1%05d", save);
                    Styles.update(site, post, content(color));
                    // the save is committed: no read from now on may see an older colour
                    String read = Styles.color(site);
                    if (!read.equals(color)) {
                        return "save " + save + " read " + read;
                    }
                }
                return "ok";
            } finally {
                stop.set(true);
            }
        });
        List<Object> results = Races.run(tasks);
        assertThat(results.get(8)).isEqualTo("ok");
        assertThat(results.subList(0, 8)).allMatch(reads -> reads instanceof Integer count && count > 0);
        assertThat(Styles.color(site)).isEqualTo("#100020");
        assertThat(Styles.current(site).settings())
                .isEqualTo(Styles.fresh(site, true).settings());
    }

    @Test
    void aReadKeepsOnlyCommittedStyles() throws Exception {
        SiteId site = TestData.site(dataSource, A);
        PostId post =
                TestData.stylesPost(dataSource, site, A, "publish", "2026-01-01T09:00:00Z", Styles.content("#200000"));
        // the site's first read comes after a save in the same transaction, which then rolls back: the read is of
        // committed data, so nothing of the save is seen or kept
        assertThatThrownBy(() -> system(site, () -> {
                    bean(Posts.class).update(post, content("#200001"));
                    String read = bean(GlobalStyles.class)
                            .current()
                            .merged()
                            .rawData()
                            .at("/styles/color/text")
                            .asText();
                    throw new IllegalStateException("rolled back after reading " + read);
                }))
                .hasMessage("rolled back after reading #200000");
        assertThat(Styles.color(site)).isEqualTo("#200000");
    }

    @Test
    void readsAreBounded() throws Exception {
        // the theme's data is built once, before the timed reads
        Styles.current(TestData.site(dataSource, A));
        SiteId site = TestData.site(dataSource, A);
        TestData.stylesPost(
                dataSource, site, A, "publish", "2026-01-01T09:00:00Z", Styles.palette("qwdb-timed", "#111111"));

        long missStarted = System.nanoTime();
        assertTimeoutPreemptively(MISS_BOUND, () -> Styles.current(site));
        long miss = System.nanoTime() - missStarted;
        long hitStarted = System.nanoTime();
        assertTimeoutPreemptively(HIT_BOUND, () -> Styles.current(site));
        long hit = System.nanoTime() - hitStarted;
        System.out.println("global styles reads: miss " + miss / 1_000_000 + " ms, hit " + hit / 1_000_000 + " ms");
        assertThat(bean(GlobalStylesResolver.class).cached(site)).isTrue();
    }
}
