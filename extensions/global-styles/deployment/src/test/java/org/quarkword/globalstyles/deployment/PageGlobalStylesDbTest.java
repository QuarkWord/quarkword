package org.quarkword.globalstyles.deployment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.quarkword.globalstyles.deployment.Styles.bean;

import com.fasterxml.jackson.databind.node.TextNode;
import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.function.Predicate;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.core.PostId;
import org.quarkword.core.SiteId;
import org.quarkword.globalstyles.FrontStyles;
import org.quarkword.globalstyles.runtime.ResolvedSiteStyles;
import org.quarkword.globalstyles.runtime.UserStylesPosts;
import org.quarkword.persistence.runtime.OptionWrites;
import org.quarkword.posts.PostChanges;
import org.quarkword.taxonomy.TermRef;
import org.quarkword.taxonomy.Terms;

/**
 * The global styles a site's pages print come from the site's own kept styles: a saved user post, a theme switch and
 * an import replacing the seeded post each show on the site's next page and leave every other site's front styles as
 * they were; two sites never share front styles, even two pristine sites of one theme; and a site's front styles are
 * built once per version of its styles and page address, however many pages read them.
 */
class PageGlobalStylesDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = GlobalStylesApp.withThemes(PageGlobalStylesDbTest.class);

    static final String A = "qwgs-db-a";
    static final String B = "qwgs-db-b";
    static final String CLASSIC = "qwgs-db-classic";

    static final String SITE_URL = "http://example.org";

    static final int THREADS = 8;
    static final int REQUESTS = 2_000;

    /** A page's queue: two core block styles and a handle of no block. */
    static final Predicate<String> QUEUE = Set.of("wp-block-paragraph", "wp-block-group", "qwdb-style")::contains;

    /**
     * Eight times the slowest first read measured on the machine the bound was set on (a new site's styles resolved
     * and its front styles built through a site scope of its own, 14 ms in a fresh application; the CI runners are
     * about two and a half times slower), rounded up to whole seconds.
     */
    static final Duration FIRST_BOUND = Duration.ofSeconds(1);

    /** The same for a read the kept front styles answer (measured: under 1 ms, the site scope's own cost included). */
    static final Duration KEPT_BOUND = Duration.ofSeconds(1);

    @Inject
    @DataSource("quarkword")
    AgroalDataSource dataSource;

    private static FrontStyles front(SiteId site, String siteUrl) throws Exception {
        return Styles.front(site, siteUrl);
    }

    /** Front styles built now from the site's own resolved styles, past every kept front styles. */
    static FrontStyles fresh(SiteId site, String siteUrl) throws Exception {
        return FrontStyles.of(Styles.current(site), siteUrl);
    }

    /** The page's front styles equal those built now from the site's own resolved styles. */
    static FrontStyles asBuiltNow(SiteId site, String change) throws Exception {
        FrontStyles page = front(site, SITE_URL);
        FrontStyles now = fresh(site, SITE_URL);
        assertThat(page.items(QUEUE)).as(change).isEqualTo(now.items(QUEUE));
        assertThat(page.allItems()).as(change).isEqualTo(now.allItems());
        assertThat(page.items(handle -> false)).as(change).isEqualTo(now.items(handle -> false));
        return page;
    }

    private static String first(FrontStyles front) {
        return front.allItems().get(0);
    }

    private PostId seed(SiteId site, String stylesheet) throws Exception {
        return Identities.onSite(
                        site,
                        Identities.system(),
                        () -> bean(UserStylesPosts.class).seed(stylesheet, Optional.empty()))
                .orElseThrow();
    }

    /** A published post of an import, older than any seeded post, without a theme term yet. */
    private PostId arriving(SiteId site, String content) {
        String guid = "guid-" + UUID.randomUUID();
        Timestamp at = Timestamp.from(Instant.parse("2026-03-01T09:00:00Z"));
        Jdbc.update(
                dataSource,
                "insert into qw_post (site_id, type, status, slug, title, content, excerpt, created_at, published_at,"
                        + " modified_at, comment_status, ping_status, guid) values (?, 'wp_global_styles', 'publish',"
                        + " 'wp-global-styles-imported', 'Custom Styles', ?, '', ?, ?, ?, 'closed', 'closed', ?)",
                site.value(),
                content,
                at,
                at,
                at,
                guid);
        return PostId.of(Jdbc.count(dataSource, "select id from qw_post where guid = ?", guid));
    }

    private static boolean showing(SiteId site, String text) {
        try {
            return first(front(site, SITE_URL)).contains(text);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    @Test
    void changesReachTheNextPageOfTheirSiteOnly() throws Exception {
        SiteId a = TestData.site(dataSource, A);
        SiteId b = TestData.site(dataSource, B);
        PostId seeded = seed(a, A);
        TestData.stylesPost(
                dataSource, b, B, "publish", "2026-01-01T09:00:00Z", Styles.palette("qwdb-second", "#202020"));

        FrontStyles firstA = asBuiltNow(a, "the first site, seeded");
        FrontStyles keptB = asBuiltNow(b, "the second site");
        assertThat(first(firstA)).contains("qwdb-sand").doesNotContain("qwdb-first");
        assertThat(first(keptB)).contains("qwdb-slate", "qwdb-second", "#202020");
        assertThat(front(b, SITE_URL)).isSameAs(keptB);

        // an import brings the first site a post of its own: it replaces the seeded post, and the next page shows it
        PostId imported = arriving(a, Styles.palette("qwdb-first", "#101010"));
        Identities.onSite(
                a,
                Identities.system(),
                () -> bean(Terms.class).setPostTerms(imported, "wp_theme", List.of(TermRef.name(A)), false));
        assertThat(Eventually.holds(() -> showing(a, "qwdb-first"))).isTrue();
        assertThat(TestData.stylesPosts(dataSource, a)).containsExactly(imported.value());
        assertThat(seeded).isNotEqualTo(imported);
        FrontStyles importedA = asBuiltNow(a, "imported");
        assertThat(first(importedA)).contains("#101010");
        assertThat(front(b, SITE_URL)).isSameAs(keptB);

        // a save of the first site's post shows on its next page
        Styles.update(
                a,
                imported,
                PostChanges.builder()
                        .content(Styles.palette("qwdb-first-saved", "#303030"))
                        .build());
        FrontStyles savedA = asBuiltNow(a, "saved");
        assertThat(savedA).isNotSameAs(importedA);
        assertThat(first(savedA)).contains("qwdb-first-saved", "#303030");
        assertThat(front(b, SITE_URL)).isSameAs(keptB);

        // two sites read in turns on eight threads: each page gets its own site's kept front styles, never the other's
        List<String> expectedA = savedA.items(QUEUE);
        List<String> expectedB = keptB.items(QUEUE);
        assertThat(expectedA).isNotEqualTo(expectedB);
        Set<FrontStyles> seenA = Collections.synchronizedSet(Collections.newSetFromMap(new IdentityHashMap<>()));
        Set<FrontStyles> seenB = Collections.synchronizedSet(Collections.newSetFromMap(new IdentityHashMap<>()));
        List<Callable<Object>> readers = new ArrayList<>();
        for (int thread = 0; thread < THREADS; thread++) {
            int offset = thread;
            readers.add(() -> {
                int wrong = 0;
                for (int request = 0; request < REQUESTS / THREADS; request++) {
                    boolean odd = (request + offset) % 2 == 1;
                    FrontStyles read = front(odd ? b : a, SITE_URL);
                    (odd ? seenB : seenA).add(read);
                    if (!read.items(QUEUE).equals(odd ? expectedB : expectedA)) {
                        wrong++;
                    }
                }
                return wrong;
            });
        }
        long started = System.nanoTime();
        List<Object> results = Races.run(readers);
        System.out.println("page global styles: " + REQUESTS + " reads on " + THREADS + " threads in "
                + (System.nanoTime() - started) / 1_000_000 + " ms");
        assertThat(results).containsOnly(0);
        assertThat(seenA).as("front styles of the first site").containsExactly(savedA);
        assertThat(seenB).as("front styles of the second site").containsExactly(keptB);

        // a theme switch shows on the first site's next page
        Styles.asSystem(a, () -> bean(OptionWrites.class).set(a, "stylesheet", TextNode.valueOf(CLASSIC), null));
        assertThat(Styles.current(a).stylesheet()).isEqualTo(CLASSIC);
        FrontStyles switchedA = asBuiltNow(a, "switched");
        assertThat(switchedA).isNotSameAs(savedA);
        assertThat(first(switchedA)).doesNotContain("qwdb-sand");
        assertThat(front(b, SITE_URL)).isSameAs(keptB);

        // two pristine sites of one theme share no front styles
        SiteId pristine = TestData.site(dataSource, A);
        SiteId other = TestData.site(dataSource, A);
        FrontStyles pristineFront = front(pristine, SITE_URL);
        FrontStyles otherFront = front(other, SITE_URL);
        assertThat(otherFront).isNotSameAs(pristineFront);
        assertThat(otherFront.allItems()).isEqualTo(pristineFront.allItems());
        assertThat(Styles.current(other)).isNotSameAs(Styles.current(pristine));
        assertThat(front(pristine, SITE_URL)).isSameAs(pristineFront);
        assertThat(front(other, SITE_URL)).isSameAs(otherFront);
    }

    @Test
    void computedOncePerVersionAndAddress() throws Exception {
        SiteId site = TestData.site(dataSource, A);

        long started = System.nanoTime();
        FrontStyles built = assertTimeoutPreemptively(FIRST_BOUND, () -> front(site, SITE_URL));
        long firstNanos = System.nanoTime() - started;

        // one address: one build, whatever the number of pages and queues
        Set<FrontStyles> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        for (int page = 0; page < 100; page++) {
            FrontStyles read = front(site, SITE_URL);
            seen.add(read);
            int modulus = page + 2;
            read.items(handle -> Math.floorMod(handle.hashCode(), modulus) == 0);
        }
        assertThat(seen).containsExactly(built);
        started = System.nanoTime();
        FrontStyles kept = assertTimeoutPreemptively(KEPT_BOUND, () -> front(site, SITE_URL));
        long keptNanos = System.nanoTime() - started;
        assertThat(kept).isSameAs(built);
        System.out.println("page global styles: first read " + firstNanos / 1_000_000 + " ms (bound "
                + FIRST_BOUND.toMillis() + " ms), kept read " + keptNanos / 1_000 + " us (bound "
                + KEPT_BOUND.toMillis() + " ms)");

        // two pristine sites read in turns: two builds in all
        SiteId pristine = TestData.site(dataSource, A);
        SiteId other = TestData.site(dataSource, A);
        Set<FrontStyles> turns = Collections.newSetFromMap(new IdentityHashMap<>());
        for (int page = 0; page < 200; page++) {
            turns.add(front(page % 2 == 0 ? pristine : other, SITE_URL));
        }
        assertThat(turns).hasSize(2);

        // another address is built once more, and both are kept
        FrontStyles secure = front(site, "https://example.org");
        assertThat(secure).isNotSameAs(built);
        assertThat(front(site, "https://example.org")).isSameAs(secure);
        assertThat(front(site, SITE_URL)).isSameAs(built);

        // a fifth address drops the least recently used
        SiteId many = TestData.site(dataSource, A);
        List<FrontStyles> addresses = new ArrayList<>();
        for (int address = 1; address <= ResolvedSiteStyles.FRONT_ADDRESSES + 1; address++) {
            addresses.add(front(many, "http://a" + address + ".example"));
        }
        assertThat(front(many, "http://a" + (ResolvedSiteStyles.FRONT_ADDRESSES + 1) + ".example"))
                .isSameAs(addresses.get(ResolvedSiteStyles.FRONT_ADDRESSES));
        assertThat(front(many, "http://a2.example")).isSameAs(addresses.get(1));
        FrontStyles again = front(many, "http://a1.example");
        assertThat(again).isNotSameAs(addresses.get(0));
        assertThat(again.allItems()).isEqualTo(addresses.get(0).allItems());
    }
}
