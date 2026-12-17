package org.quarkword.coreblocks.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import io.quarkus.arc.Arc;
import io.quarkus.arc.ManagedContext;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.blocks.BlockPattern;
import org.quarkword.blocks.BlockPatternProvider;
import org.quarkword.blocksrender.ThemeSupports;
import org.quarkword.blocksrender.runtime.Pipeline;
import org.quarkword.blocksrender.runtime.ScopeAccess;
import org.quarkword.core.RenderContext;
import org.quarkword.core.RenderPost;
import org.quarkword.core.SiteId;
import org.quarkword.persistence.SiteScope;
import org.quarkword.posts.LinkBuilder;
import org.quarkword.posts.PostChanges;
import org.quarkword.posts.PostSnapshot;

/**
 * Two visitors at the same moment, each rendering the site and structure blocks of its own page: the requests meet
 * inside those blocks (a step both reach), so each holds its marks while the other renders. Each request keeps its own
 * seen guards (a synced pattern, a pattern or a template part the other request is rendering still renders once here),
 * its own navigation name counter and its own id sequence (modal ids, search input ids and playlist ids), and shows its
 * own site's structures only. The structure block tasks add their counters and flags here.
 */
class SiteBlocksIsolationDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = CoreBlocksApp.with(
            SiteBlocksIsolationDbTest.class,
            SiteBlocksIsolationDbTest.SteppingPatterns.class,
            NavigationExpected.class,
            SubmenuExpected.class,
            SearchExpected.class,
            PlaylistExpected.class,
            CoreRenders.class,
            ListBlocksIsolationDbTest.Types.class,
            ListBlocksIsolationDbTest.Steps.class,
            ListBlocksIsolationDbTest.StepRenderer.class,
            ListBlocksIsolationDbTest.PublishRenderer.class,
            TestMainQueries.class,
            PostFixtures.class,
            PostFixtures.Provisioner.class,
            Jdbc.class);

    private static final String STEP = "<!-- wp:qw-test/loop-step /-->";

    private static final String P_OPEN = "<p class=\"wp-block-paragraph\">";

    /** {@code qw-test/stepping}: a paragraph, a step, and the pattern itself. */
    @ApplicationScoped
    public static class SteppingPatterns implements BlockPatternProvider {
        @Override
        public List<BlockPattern> patterns() {
            return List.of(BlockPattern.builder(
                            "qw-test/stepping",
                            "Stepping",
                            paragraph("p") + STEP + "<!-- wp:pattern {\"slug\":\"qw-test/stepping\"} /-->")
                    .build());
        }
    }

    @Inject
    PostFixtures fixtures;

    @Inject
    ListBlocksIsolationDbTest.Steps steps;

    @Inject
    SiteScope sites;

    @Inject
    Pipeline pipeline;

    @Inject
    ThemeSupports theme;

    @Inject
    LinkBuilder links;

    @AfterEach
    void cleanUp() throws Exception {
        steps.barrier = null;
        fixtures.cleanUp();
    }

    @Test
    void twoRequestsShareNoCounterFlagOrGuard() throws Exception {
        // the same synced pattern, the same pattern and the same template part in two requests on one site: each
        // request is inside each while the other is too, and each shows each once, with its nested copy empty
        PostSnapshot shared = fixtures.syncedPattern("tmp", "publish", "");
        fixtures.update(shared, paragraph("s") + STEP + block(shared));
        String part = "<!-- wp:template-part {\"slug\":\"stepping\"} /-->";
        fixtures.templatePart(theme.stylesheet(), "stepping", null, paragraph("t") + STEP + part, "publish");
        String page = block(shared) + "<!-- wp:pattern {\"slug\":\"qw-test/stepping\"} /-->" + part;
        List<String> same = concurrently(List.of(PostFixtures.MAIN, PostFixtures.MAIN), List.of(page, page));
        for (String html : same) {
            assertThat(html)
                    .isEqualTo(P_OPEN + "s</p>" + P_OPEN + "p</p><div class=\"wp-block-template-part\">" + P_OPEN
                            + "t</p></div>");
        }

        // the submenu colour switch: one request switches it on before the step, so its coloured submenu after the
        // step carries its colours on its item; the other renders the same coloured submenu after the step with its
        // own switch still off
        String child = "<!-- wp:navigation-link {\"label\":\"c\",\"url\":\"/c\"} /-->";
        String plain = "<!-- wp:navigation-submenu {\"label\":\"A\",\"url\":\"/a\"} -->" + child
                + "<!-- /wp:navigation-submenu -->";
        String coloured = "<!-- wp:navigation-submenu {\"label\":\"B\",\"url\":\"/b\",\"textColor\":\"accent-1\","
                + "\"backgroundColor\":\"base\"} -->" + child + "<!-- /wp:navigation-submenu -->";
        List<String> colours = concurrently(
                List.of(PostFixtures.MAIN, PostFixtures.MAIN), List.of(plain + STEP + coloured, STEP + coloured));
        assertThat(colours.get(0)).isEqualTo(PLAIN_THEN_COLOURED);
        assertThat(colours.get(1)).isEqualTo(COLOURED_FIRST);

        // two sites: each request shows its own site's synced pattern, and nothing for the other site's ref
        SiteId beta = fixtures.site("beta structures");
        PostSnapshot mainOwn = fixtures.syncedPattern(paragraph("main") + STEP, "publish", "");
        PostSnapshot betaOwn = fixtures.create(
                beta,
                PostChanges.builder()
                        .type("wp_block")
                        .status("publish")
                        .title("Beta")
                        .content(paragraph("beta") + STEP));
        String both = block(mainOwn) + block(betaOwn);
        List<String> sitesHtml =
                concurrently(List.of(PostFixtures.MAIN, beta), List.of(both, block(betaOwn) + block(mainOwn)));
        assertThat(sitesHtml.get(0)).isEqualTo(P_OPEN + "main</p>");
        assertThat(sitesHtml.get(1)).isEqualTo(P_OPEN + "beta</p>");

        // two sites' menus: each request's fallback is its own site's newest menu, and the other site's menu is no
        // post there, so that navigation has no blocks
        PostSnapshot mainMenu =
                fixtures.navigation("", menuLink("main"), "publish", Instant.parse("2026-01-01T00:00:00Z"));
        PostSnapshot betaMenu =
                fixtures.navigation(beta, "", menuLink("beta"), "publish", Instant.parse("2026-01-01T00:00:00Z"));
        String fallback = "<!-- wp:navigation {\"overlayMenu\":\"never\",\"ariaLabel\":\"a\"} /-->";
        List<String> menus = concurrently(
                List.of(PostFixtures.MAIN, beta),
                List.of(fallback + STEP + menuRef(betaMenu), fallback + STEP + menuRef(mainMenu)));
        assertThat(menus.get(0)).isEqualTo(menuNav("a", "main") + EMPTY_NAV);
        assertThat(menus.get(1)).isEqualTo(menuNav("a", "beta") + EMPTY_NAV);

        // the name counter and the modal ids: one request writes an unnamed responsive navigation before the step and
        // one after it (" 2", modal-2); the other writes its first after the step (no name, modal-1)
        String unnamed = "<!-- wp:navigation {\"hasIcon\":false} -->" + menuLink("a") + "<!-- /wp:navigation -->";
        List<String> named = concurrently(
                List.of(PostFixtures.MAIN, PostFixtures.MAIN), List.of(unnamed + STEP + unnamed, STEP + unnamed));
        assertThat(named.get(0)).isEqualTo(responsive("", 1) + responsive(" aria-label=\" 2\"", 2));
        assertThat(named.get(1)).isEqualTo(responsive("", 1));

        // the layout class takes its number from the request's wp_unique_id sequence: one request writes a navigation
        // with a breakpoint layout before the step and one after it (wp-block-navigation-2); the other writes its
        // first after the step (wp-block-navigation-1)
        String layout = "<!-- wp:navigation {\"overlayMenu\":\"never\",\"ariaLabel\":\"L\",\"style\":{\"@mobile\":"
                + "{\"layout\":{\"orientation\":\"vertical\"}}}} -->" + menuLink("a") + "<!-- /wp:navigation -->";
        List<String> layouts = concurrently(
                List.of(PostFixtures.MAIN, PostFixtures.MAIN), List.of(layout + STEP + layout, STEP + layout));
        assertThat(layouts.get(0))
                .contains(
                        "wp-block-navigation-is-layout-flex wp-block-navigation-1\" aria-label=\"L\"",
                        "wp-block-navigation-is-layout-flex wp-block-navigation-2\" aria-label=\"L 2\"")
                .doesNotContain("wp-block-navigation-3");
        assertThat(layouts.get(1))
                .contains("wp-block-navigation-is-layout-flex wp-block-navigation-1\" aria-label=\"L\"")
                .doesNotContain("wp-block-navigation-2");

        // the sticky "has submenus" flag: one request writes a navigation with a submenu before the step, so its
        // navigation after the step walks the submenu a synced pattern gives it; the other's flag is still unset
        PostSnapshot synced = fixtures.syncedPattern(
                "<!-- wp:navigation-submenu {\"label\":\"Q\",\"url\":\"https://example.com/Q\"} -->" + menuLink("d")
                        + "<!-- /wp:navigation-submenu -->",
                "publish",
                "");
        String first = "<!-- wp:navigation {\"overlayMenu\":\"never\",\"ariaLabel\":\"First\"} -->"
                + "<!-- wp:navigation-submenu {\"label\":\"P\",\"url\":\"https://example.com/P\"} -->" + menuLink("c")
                + "<!-- /wp:navigation-submenu --><!-- /wp:navigation -->";
        String second = "<!-- wp:navigation {\"overlayMenu\":\"never\",\"ariaLabel\":\"Second\"} -->" + block(synced)
                + "<!-- /wp:navigation -->";
        List<String> flags = concurrently(
                List.of(PostFixtures.MAIN, PostFixtures.MAIN), List.of(first + STEP + second, STEP + second));
        assertThat(flags.get(0)).isEqualTo(SubmenuExpected.STICKY_SYNCED_SUBMENU);
        assertThat(flags.get(1)).isEqualTo(SubmenuExpected.SYNCED_SUBMENU_SECOND);

        // one wp_unique_id sequence per request, shared by the navigations' modals and the search inputs: one request
        // writes a responsive navigation before the step and a search and a second navigation after it (modal-1,
        // wp-block-search__input-2, modal-3); the other writes its search after the step (wp-block-search__input-1)
        String nav = "<!-- wp:navigation {\"hasIcon\":false} --><!-- wp:navigation-link {\"label\":\"A\",\"url\":"
                + "\"/a\"} /--><!-- /wp:navigation -->";
        String search = "<!-- wp:search /-->";
        String two = "<!-- wp:navigation {\"hasIcon\":false,\"ariaLabel\":\"Two\"} --><!-- wp:navigation-link"
                + " {\"label\":\"B\",\"url\":\"/b\"} /--><!-- /wp:navigation -->";
        assertThat(nav + search + two).isEqualTo(SearchExpected.T_BETWEEN_NAVIGATIONS_IN);
        List<String> ids = concurrently(
                List.of(PostFixtures.MAIN, PostFixtures.MAIN), List.of(nav + STEP + search + two, STEP + search));
        String home = CoreRenders.inRequest(scope -> links.home()).html();
        assertThat(ids.get(0)).isEqualTo(SearchExpected.T_BETWEEN_NAVIGATIONS_HTML.replace("{home}", home));
        assertThat(ids.get(1)).isEqualTo(SearchExpected.T_DEFAULTS_HTML.replace("{home}", home));

        // the playlists take their ids from the same per-request sequence: one request writes a playlist before the
        // step and a search and a second playlist after it (playlist-1, wp-block-search__input-2, playlist-3); the
        // other writes its playlist after the step (playlist-1)
        String playlist = PlaylistExpected.markup(PlaylistExpected.ONE_IN);
        String twoTracks = PlaylistExpected.markup("{open}{tid}{tid}{close}");
        assertThat(playlist + search + twoTracks)
                .isEqualTo(PlaylistExpected.markup(PlaylistExpected.BETWEEN_SEARCH_IN));
        List<String> playlists = concurrently(
                List.of(PostFixtures.MAIN, PostFixtures.MAIN),
                List.of(playlist + STEP + search + twoTracks, STEP + playlist));
        assertThat(playlists.get(0))
                .isEqualTo(PlaylistExpected.html(PlaylistExpected.BETWEEN_SEARCH_HTML)
                        .replace("{home}", home));
        assertThat(playlists.get(1)).isEqualTo(PlaylistExpected.html(PlaylistExpected.ONE_HTML));
    }

    /** WordPress's unnamed responsive navigation without icons, its name attribute {@code label}, modal {@code modal}. */
    private static String responsive(String label, int modal) {
        return NavigationExpected.container(
                NavigationExpected.RESPONSIVE_CLASS + label,
                NavigationExpected.OPEN_TEXT,
                "Menu",
                "",
                modal,
                NavigationExpected.CLOSE_TEXT,
                "<ul class=\"wp-block-navigation__container is-responsive wp-block-navigation\"><li"
                        + " class=\"wp-block-navigation-item wp-block-navigation-link\"><a"
                        + " class=\"wp-block-navigation-item__content\"  href=\"https://example.com/a\"><span"
                        + " class=\"wp-block-navigation-item__label\">a</span></a></li></ul>",
                "");
    }

    /** WordPress's navigation labelled {@code b} with no blocks. */
    private static final String EMPTY_NAV =
            "<nav class=\"wp-block-navigation is-layout-flex wp-block-navigation-is-layout-flex\" aria-label=\"b\"></nav>";

    private static String menuLink(String label) {
        return "<!-- wp:navigation-link {\"label\":\"" + label + "\",\"url\":\"https://example.com/" + label
                + "\"} /-->";
    }

    private static String menuRef(PostSnapshot menu) {
        return "<!-- wp:navigation {\"overlayMenu\":\"never\",\"ariaLabel\":\"b\",\"ref\":"
                + menu.id().value() + "} /-->";
    }

    /** WordPress's navigation labelled {@code label} holding a link to {@code https://example.com/<link>}. */
    private static String menuNav(String label, String link) {
        return "<nav class=\"wp-block-navigation is-layout-flex wp-block-navigation-is-layout-flex\" aria-label=\""
                + label + "\"><ul class=\"wp-block-navigation__container wp-block-navigation\" aria-label=\"" + label
                + "\"><li class=\"wp-block-navigation-item wp-block-navigation-link\"><a"
                + " class=\"wp-block-navigation-item__content\"  href=\"https://example.com/" + link + "\"><span"
                + " class=\"wp-block-navigation-item__label\">" + link + "</span></a></li></ul></nav>";
    }

    /** WordPress's output for a plain submenu, then a coloured one: the switch is on for the second. */
    private static final String PLAIN_THEN_COLOURED =
            "<li class=\"wp-block-navigation-item has-child wp-block-navigation-submenu\"><a class=\"wp-block-navigation-item__content\" href=\"/a\"><span class=\"wp-block-navigation-item__label\">A</span></a><ul class=\"wp-block-navigation__submenu-container wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/c\"><span class=\"wp-block-navigation-item__label\">c</span></a></li></ul></li><li class=\"wp-block-navigation-item has-child wp-block-navigation-submenu has-text-color has-accent-1-color has-background has-base-background-color\"><a class=\"wp-block-navigation-item__content\" href=\"/b\"><span class=\"wp-block-navigation-item__label\">B</span></a><ul class=\"wp-block-navigation__submenu-container has-text-color has-accent-1-color has-background has-base-background-color wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/c\"><span class=\"wp-block-navigation-item__label\">c</span></a></li></ul></li>";

    /** WordPress's output for a coloured submenu first in its request: no colours on its item. */
    private static final String COLOURED_FIRST =
            "<li class=\"wp-block-navigation-item has-child wp-block-navigation-submenu\"><a class=\"wp-block-navigation-item__content\" href=\"/b\"><span class=\"wp-block-navigation-item__label\">B</span></a><ul class=\"wp-block-navigation__submenu-container has-text-color has-accent-1-color has-background has-base-background-color wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/c\"><span class=\"wp-block-navigation-item__label\">c</span></a></li></ul></li>";

    private static String paragraph(String text) {
        return "<!-- wp:paragraph --><p>" + text + "</p><!-- /wp:paragraph -->";
    }

    private static String block(PostSnapshot post) {
        return "<!-- wp:block {\"ref\":" + post.id().value() + "} /-->";
    }

    /** {@code markups.get(i)} on {@code sites.get(i)}, for a visitor, as two requests that start together. */
    private List<String> concurrently(List<SiteId> on, List<String> markups) throws Exception {
        steps.barrier = new CyclicBarrier(2);
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService workers = Executors.newFixedThreadPool(2);
        List<String> pages = new ArrayList<>();
        try {
            List<Future<String>> renders = new ArrayList<>();
            for (int i = 0; i < 2; i++) {
                SiteId site = on.get(i);
                String markup = markups.get(i);
                renders.add(workers.submit(() -> {
                    start.await();
                    return inRequest(site, markup);
                }));
            }
            start.countDown();
            for (Future<String> render : renders) {
                pages.add(render.get(5, TimeUnit.MINUTES));
            }
        } finally {
            workers.shutdownNow();
            steps.barrier = null;
        }
        return pages;
    }

    /** {@code markup} on {@code site} without a post, for a visitor, as one request. */
    private String inRequest(SiteId site, String markup) throws Exception {
        ManagedContext request = Arc.container().requestContext();
        request.activate();
        try {
            return sites.call(
                    site,
                    () -> ScopeAccess.run(() -> pipeline.doBlocks(markup, new RenderContext() {
                        @Override
                        public SiteId site() {
                            return site;
                        }

                        @Override
                        public Optional<RenderPost> post() {
                            return Optional.empty();
                        }
                    })));
        } finally {
            request.terminate();
        }
    }
}
