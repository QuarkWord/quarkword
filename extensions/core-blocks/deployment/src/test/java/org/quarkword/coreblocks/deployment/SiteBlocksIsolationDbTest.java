package org.quarkword.coreblocks.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import io.quarkus.arc.Arc;
import io.quarkus.arc.ManagedContext;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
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
import org.quarkword.posts.PostChanges;
import org.quarkword.posts.PostSnapshot;

/**
 * Two visitors at the same moment, each rendering the site and structure blocks of its own page: the requests meet
 * inside those blocks (a step both reach), so each holds its marks while the other renders. Each request keeps its
 * own seen guards (a synced pattern, a pattern or a template part the other request is rendering still renders once
 * here) and shows its own site's structures only. The structure block tasks add their counters and flags here.
 */
class SiteBlocksIsolationDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = CoreBlocksApp.with(
            SiteBlocksIsolationDbTest.class,
            SiteBlocksIsolationDbTest.SteppingPatterns.class,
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
