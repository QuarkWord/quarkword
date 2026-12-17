package org.quarkword.coreblocks.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.blocks.BlockRendering;
import org.quarkword.persistence.SiteScope;
import org.quarkword.posts.LinkBuilder;
import org.quarkword.posts.NavigationFallbacks;
import org.quarkword.posts.PostSnapshot;
import org.quarkword.security.SystemIdentity;

/**
 * A page view never writes, and a navigation's reads do not grow with its links, on both databases. Without any
 * menu, WordPress creates its "Navigation" menu during the page view and renders the page list it holds; QuarkWord
 * renders the same page list and sends no write (core-blocks D69). A menu's post-type links are read in one go, as
 * WordPress primes them, so a menu of 5,000 links to 50 pages sends as many statements as one of 50 links. Expected
 * markup comes from WordPress 7.1.3's php runs. The menu is written only by the fallback service the REST fallback
 * route and the import call, once however many callers ask at the same moment, and the page then shows the same
 * blocks.
 */
class PageViewWritesDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = CoreBlocksApp.with(
            PageViewWritesDbTest.class,
            CoreRenders.class,
            Bounded.class,
            SqlStatements.class,
            PostFixtures.class,
            PostFixtures.Provisioner.class,
            Jdbc.class);

    /** The statements a render of a menu of post-type links sends, whatever the number of links. */
    private static final int MENU_STATEMENTS = 3;

    @Inject
    PostFixtures fixtures;

    @Inject
    BlockRendering rendering;

    @Inject
    LinkBuilder links;

    @Inject
    @DataSource("quarkword")
    AgroalDataSource dataSource;

    @Inject
    NavigationFallbacks fallbacks;

    @Inject
    SiteScope sites;

    @Inject
    SystemIdentity system;

    @AfterEach
    void cleanUp() throws Exception {
        SqlStatements.stop();
        fixtures.cleanUp();
    }

    @Test
    void aPageViewWritesNothing() throws Exception {
        // two navigations without a menu, for a visitor: each renders the page list, and nothing is written
        PostSnapshot about = fixtures.create(PostFixtures.page("About", 0, 0, "publish"));
        PostSnapshot contact = fixtures.create(PostFixtures.page("Contact", 0, 1, "publish"));
        SqlStatements.start();
        String html = CoreRenders.doBlocksOnThisThread(
                rendering,
                "[one]<!-- wp:navigation {\"overlayMenu\":\"never\",\"ariaLabel\":\"one\"} /-->"
                        + "[two]<!-- wp:navigation {\"overlayMenu\":\"never\",\"ariaLabel\":\"two\"} /-->[end]");
        List<String> statements = SqlStatements.stop();
        String home = CoreRenders.inRequest(scope -> links.home()).html();
        String items = "<ul class=\"wp-block-page-list\"><li class=\"wp-block-pages-list__item wp-block-navigation-item"
                + " open-on-hover-click\"><a class=\"wp-block-pages-list__item__link wp-block-navigation-item__content\""
                + " href=\"" + home + "/?page_id=" + about.id().value() + "\">About</a></li><li"
                + " class=\"wp-block-pages-list__item wp-block-navigation-item open-on-hover-click\"><a"
                + " class=\"wp-block-pages-list__item__link wp-block-navigation-item__content\" href=\"" + home
                + "/?page_id=" + contact.id().value() + "\">Contact</a></li></ul>";
        assertThat(html).isEqualTo("[one]" + nav("one", items) + "[two]" + nav("two", items) + "[end]");
        assertThat(statements).isNotEmpty();
        assertThat(statements)
                .filteredOn(sql -> {
                    String verb = sql.stripLeading().toLowerCase(Locale.ROOT);
                    return verb.startsWith("insert")
                            || verb.startsWith("update")
                            || verb.startsWith("delete")
                            || verb.startsWith("merge");
                })
                .isEmpty();
        assertThat(Jdbc.firstRow(dataSource, "select count(*) from qw_post where type = 'wp_navigation'")
                        .get(0))
                .isEqualTo("0");
    }

    @Test
    void onlyTheFallbackServiceWritesTheMenuOnce() throws Exception {
        fixtures.create(PostFixtures.page("About", 0, 0, "publish"));
        String navigation = "<!-- wp:navigation {\"overlayMenu\":\"never\",\"ariaLabel\":\"one\"} /-->";
        String before = CoreRenders.doBlocksOnThisThread(rendering, navigation);
        assertThat(menus()).isEqualTo("0");
        // the writer the REST fallback route and the import call, by two callers at the same moment: one menu
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            CountDownLatch start = new CountDownLatch(1);
            List<Future<PostSnapshot>> calls = new ArrayList<>();
            for (int i = 0; i < 2; i++) {
                calls.add(pool.submit(() -> {
                    start.await();
                    return sites.call(PostFixtures.MAIN, () -> system.call(() -> fallbacks.ensure(Optional.empty())));
                }));
            }
            start.countDown();
            PostSnapshot first = calls.get(0).get(60, TimeUnit.SECONDS);
            PostSnapshot second = calls.get(1).get(60, TimeUnit.SECONDS);
            assertThat(second.id()).isEqualTo(first.id());
            assertThat(first.title()).isEqualTo("Navigation");
            assertThat(menus()).isEqualTo("1");
            // the page view reads the menu, writes nothing, and shows the page list it showed before
            SqlStatements.start();
            String after = CoreRenders.doBlocksOnThisThread(rendering, navigation);
            List<String> statements = SqlStatements.stop();
            assertThat(after).isEqualTo(before);
            assertThat(statements).isNotEmpty().noneMatch(PageViewWritesDbTest::writes);
        } finally {
            pool.shutdownNow();
            Jdbc.update(dataSource, "delete from qw_post where type = 'wp_navigation'");
        }
    }

    private String menus() {
        return Jdbc.firstRow(dataSource, "select count(*) from qw_post where type = 'wp_navigation'")
                .get(0);
    }

    private static boolean writes(String sql) {
        String verb = sql.stripLeading().toLowerCase(Locale.ROOT);
        return verb.startsWith("insert")
                || verb.startsWith("update")
                || verb.startsWith("delete")
                || verb.startsWith("merge");
    }

    @Test
    void linksArePrimed() throws Exception {
        // a menu of 5,000 links of kind post-type to 50 published pages: the pages are read in one go, so the render
        // sends the statements a menu of one link per page sends; WordPress's output, by length and digest
        List<Long> pages = new ArrayList<>();
        for (int i = 0; i < 50; i++) {
            pages.add(fixtures.create(PostFixtures.page("P" + i, 0, 0, "publish"))
                    .id()
                    .value());
        }
        StringBuilder many = new StringBuilder();
        StringBuilder few = new StringBuilder();
        for (int i = 0; i < 50; i++) {
            for (int k = 0; k < 100; k++) {
                String link = link("L" + i + "-" + k, pages.get(i), "/p" + i);
                many.append(link);
                if (k == 0) {
                    few.append(link);
                }
            }
        }
        PostSnapshot big = fixtures.navigation("", many.toString(), "publish", Instant.parse("2024-01-01T00:00:00Z"));
        PostSnapshot small = fixtures.navigation("", few.toString(), "publish", Instant.parse("2024-01-01T00:00:00Z"));

        CoreRenders.doBlocksOnThisThread(rendering, ref(small));
        SqlStatements.start();
        CoreRenders.doBlocksOnThisThread(rendering, ref(small));
        int fewStatements = SqlStatements.stop().size();

        String warm = CoreRenders.doBlocksOnThisThread(rendering, ref(big));
        SqlStatements.start();
        // bounded by what it writes: each link's item is about 190 bytes
        String html = Bounded.bounded(
                "a menu of 5,000 post-type links",
                warm.length(),
                () -> CoreRenders.doBlocksOnThisThread(rendering, ref(big)));
        int manyStatements = SqlStatements.stop().size();

        byte[] bytes = html.getBytes(StandardCharsets.UTF_8);
        assertThat(bytes.length).isEqualTo(937_657);
        assertThat(HexFormat.of().formatHex(MessageDigest.getInstance("MD5").digest(bytes)))
                .isEqualTo("9b4429713e76198bf178e901b305ffd9");
        assertThat(html).isEqualTo(warm);
        assertThat(manyStatements).isEqualTo(fewStatements).isEqualTo(MENU_STATEMENTS);
    }

    @Test
    void fallbackNavigationsStayLinear() throws Exception {
        // a page of 1,000 navigations without a ref, the newest menu as their fallback: each navigation reads the
        // fallback again, as WordPress queries it again, so the statements and the allocation grow by a constant per
        // navigation, never with anything else
        fixtures.navigation(
                "",
                "<!-- wp:navigation-link {\"label\":\"FB\",\"url\":\"https://example.com/FB\"} /-->",
                "publish",
                Instant.parse("2026-01-01T00:00:00Z"));
        String one = "<!-- wp:navigation {\"overlayMenu\":\"never\"} /-->";
        String ten = one.repeat(10);
        String thousand = one.repeat(1_000);
        CoreRenders.doBlocksOnThisThread(rendering, ten);
        SqlStatements.start();
        String tenHtml = CoreRenders.doBlocksOnThisThread(rendering, ten);
        int tenStatements = SqlStatements.stop().size();
        String warm = CoreRenders.doBlocksOnThisThread(rendering, thousand);
        SqlStatements.start();
        String html = Bounded.bounded(
                "1,000 fallback navigations",
                1_000L * NAVIGATION_UNITS,
                () -> CoreRenders.doBlocksOnThisThread(rendering, thousand));
        int thousandStatements = SqlStatements.stop().size();
        // as WordPress writes them: the first unnamed, each later one named by the counter of the empty name
        assertThat(tenHtml).isEqualTo(fallbacks(10));
        assertThat(html).isEqualTo(warm).isEqualTo(fallbacks(1_000));
        assertThat(tenStatements).isEqualTo(10 * NAVIGATION_STATEMENTS);
        assertThat(thousandStatements).isEqualTo(1_000 * NAVIGATION_STATEMENTS);
    }

    /** The statements one navigation without a ref sends: the fallback's newest menu, read again for each. */
    private static final int NAVIGATION_STATEMENTS = 1;

    /**
     * The allocation unit of one navigation without a ref, in {@link Bounded}'s units: the fallback query and its
     * menu's parse and render, the same for each navigation.
     */
    private static final long NAVIGATION_UNITS = 2_000;

    /** WordPress's navigation showing the fallback menu FB. */
    private static final String FALLBACK_NAV =
            "<nav class=\"wp-block-navigation is-layout-flex wp-block-navigation-is-layout-flex\"><ul"
                    + " class=\"wp-block-navigation__container wp-block-navigation\"><li class=\"wp-block-navigation-item"
                    + " wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\" "
                    + " href=\"https://example.com/FB\"><span class=\"wp-block-navigation-item__label\">FB</span></a></li>"
                    + "</ul></nav>";

    /** {@code count} navigations showing the fallback menu FB, the n-th from the second on named {@code " n"}. */
    private static String fallbacks(int count) {
        StringBuilder out = new StringBuilder(FALLBACK_NAV);
        String open = "wp-block-navigation-is-layout-flex\"";
        for (int n = 2; n <= count; n++) {
            out.append(FALLBACK_NAV.replace(open, open + " aria-label=\" " + n + "\""));
        }
        return out.toString();
    }

    private static String ref(PostSnapshot menu) {
        return "<!-- wp:navigation {\"ref\":" + menu.id().value() + ",\"overlayMenu\":\"never\"} /-->";
    }

    private static String link(String label, long page, String url) {
        return "<!-- wp:navigation-link {\"label\":\"" + label + "\",\"kind\":\"post-type\",\"type\":\"page\",\"id\":"
                + page + ",\"url\":\"" + url + "\"} /-->";
    }

    /** WordPress's navigation labelled {@code label} with {@code inner} in its container list. */
    private static String nav(String label, String inner) {
        return "<nav class=\"wp-block-navigation is-layout-flex wp-block-navigation-is-layout-flex\" aria-label=\""
                + label + "\"><ul class=\"wp-block-navigation__container wp-block-navigation\" aria-label=\"" + label
                + "\">" + inner + "</ul></nav>";
    }
}
