package org.quarkword.coreblocks.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import java.time.Instant;
import java.util.OptionalLong;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.blocks.BlockRendering;
import org.quarkword.blocksrender.ThemeSupports;
import org.quarkword.lib.wpblocks.Block;
import org.quarkword.lib.wpblocks.WpBlocks;
import org.quarkword.posts.PostSnapshot;

/**
 * The request's render budget (blocks-render D11) with {@code quarkword.blocks-render.max-blocks} at 20, on both
 * databases: once a request has run that many block renders, a template part, a navigation reading its menu, a synced
 * pattern and a post content block write nothing, wrapper and all, while the page's own blocks still render.
 * WordPress has no such budget.
 */
class RenderBudgetDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = CoreBlocksApp.with(
                    RenderBudgetDbTest.class,
                    CoreRenders.class,
                    TestMainQueries.class,
                    PostFixtures.class,
                    PostFixtures.Provisioner.class,
                    SitePatterns.class,
                    Jdbc.class)
            .overrideConfigKey("quarkword.blocks-render.max-blocks", "20");

    private static final String P_OPEN = "<p class=\"wp-block-paragraph\">";

    @Inject
    PostFixtures fixtures;

    @Inject
    BlockRendering rendering;

    @Inject
    ThemeSupports theme;

    @Inject
    TestMainQueries queries;

    @AfterEach
    void cleanUp() throws Exception {
        fixtures.cleanUp();
    }

    @Test
    void pastTheBudgetReEnteringBlocksWriteNothing() throws Exception {
        fixtures.templatePart(theme.stylesheet(), "budget", null, SitePatterns.paragraph("part"), "publish");
        PostSnapshot menu = fixtures.navigation(
                "",
                "<!-- wp:navigation-link {\"label\":\"m\",\"url\":\"https://example.com/m\"} /-->",
                "publish",
                Instant.parse("2026-01-01T00:00:00Z"));
        PostSnapshot synced = fixtures.syncedPattern(SitePatterns.paragraph("synced"), "publish", "");
        PostSnapshot post = fixtures.create(PostFixtures.post("Budget", SitePatterns.paragraph("body")));
        String reentering = "<!-- wp:template-part {\"slug\":\"budget\"} /-->"
                + "<!-- wp:navigation {\"overlayMenu\":\"never\",\"ariaLabel\":\"n\",\"ref\":"
                + menu.id().value()
                + "} /--><!-- wp:block {\"ref\":" + synced.id().value() + "} /--><!-- wp:post-content /-->";
        // within the budget each renders
        String within = render(reentering, post);
        assertThat(within)
                .startsWith("<div class=\"wp-block-template-part\">" + P_OPEN + "part</p></div><nav"
                        + " class=\"wp-block-navigation is-layout-flex wp-block-navigation-is-layout-flex\""
                        + " aria-label=\"n\"><ul class=\"wp-block-navigation__container wp-block-navigation\""
                        + " aria-label=\"n\"><li class=\"wp-block-navigation-item wp-block-navigation-link\"><a"
                        + " class=\"wp-block-navigation-item__content\"  href=\"https://example.com/m\"><span"
                        + " class=\"wp-block-navigation-item__label\">m</span></a></li></ul></nav>" + P_OPEN
                        + "synced</p><div class=\"entry-content")
                .contains(P_OPEN + "body</p>");
        // after twenty paragraphs of the page itself, which all render, each writes nothing
        String page = SitePatterns.paragraph("p").repeat(20);
        assertThat(render(page + reentering, post)).isEqualTo((P_OPEN + "p</p>").repeat(20));
    }

    /** {@code markup}'s top-level blocks rendered in one request, on {@code post}'s own page. */
    private String render(String markup, PostSnapshot post) {
        return CoreRenders.inRequest(scope -> {
                    queries.set(TestMainQueries.singular(post));
                    StringBuilder out = new StringBuilder();
                    for (Block block : WpBlocks.parse(markup)) {
                        out.append(rendering.render(
                                block, OptionalLong.of(post.id().value())));
                    }
                    return out.toString();
                })
                .html();
    }
}
