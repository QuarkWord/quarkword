package org.quarkword.blocksrender.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.quarkword.blocksrender.runtime.supports.DuotoneState;

/**
 * Where a page prints the collected assets (RP25, RP-G116/G119, BT28, G166): on a classic theme the stored styles
 * and then the duotone handle before {@code </head>}, the bare support tags and the duotone SVG filters at the end of
 * the body, computed once per request. The expected markup is WordPress's, from the driver's {@code page} function on
 * the {@code quarkword} theme (the parity case {@code t15-page-duotone}).
 */
class CollectedRenderedAssetsTest {

    /** A group with a link colour holding a preset duotone image and a custom one (G166's blocks). */
    static final String DUOTONE =
            "<!-- wp:group {\"style\":{\"elements\":{\"link\":{\"color\":{\"text\":\"#ff0000\"}}}}} -->"
                    + "<div class=\"wp-block-group\">"
                    + "<!-- wp:image {\"style\":{\"color\":{\"duotone\":\"var:preset|duotone|grayscale\"}}} -->"
                    + "<figure class=\"wp-block-image\"><img src=\"https://example.org/a.jpg\" alt=\"\"/></figure><!-- /wp:image -->"
                    + "<!-- wp:image {\"style\":{\"color\":{\"duotone\":[\"#000000\",\"#ff0000\"]}}} -->"
                    + "<figure class=\"wp-block-image\"><img src=\"https://example.org/b.jpg\" alt=\"\"/></figure><!-- /wp:image -->"
                    + "</div><!-- /wp:group -->";

    /**
     * WordPress's head for {@link #DUOTONE}: the auto-sizes style every page starts with, core-block-supports without
     * any duotone rule, then the duotone handle.
     */
    static final String AUTO_SIZES = "<style id=\"wp-img-auto-sizes-contain-inline-css\">\n"
            + "img:is([sizes=auto i],[sizes^=\"auto,\" i]){contain-intrinsic-size:3000px 1500px}\n"
            + "/*# sourceURL=wp-img-auto-sizes-contain-inline-css */\n</style>\n";

    static final String HEAD = AUTO_SIZES
            + "<style id=\"core-block-supports-inline-css\">\n"
            + ".wp-elements-1 a:where(:not(.wp-element-button)){color:#ff0000;}\n"
            + "/*# sourceURL=core-block-supports-inline-css */\n</style>\n"
            + "<style id=\"core-block-supports-duotone-inline-css\">\n"
            + ":root{--wp--preset--duotone--grayscale:url(#wp-duotone-grayscale);}\n"
            + ".wp-duotone-grayscale.wp-block-image img, .wp-duotone-grayscale.wp-block-image .components-placeholder"
            + "{filter:var(--wp--preset--duotone--grayscale);}.wp-duotone-000000-ff0000-1.wp-block-image img,"
            + " .wp-duotone-000000-ff0000-1.wp-block-image .components-placeholder"
            + "{filter:url(#wp-duotone-000000-ff0000-1);}\n"
            + "/*# sourceURL=core-block-supports-duotone-inline-css */\n</style>\n";

    private static CollectedRenderedAssets.Printed classicPage(RequestRenderScope scope, String markup) {
        return ScopeAccess.runIn(scope, () -> {
            SupportsHarness.inTheme(
                    "qwclassic",
                    () -> SupportsPipelines.pipeline("qwclassic").doBlocks(markup, TestBlocks.Context.NONE));
            return CollectedRenderedAssets.print(scope, false, false);
        });
    }

    @Test
    void aClassicPageHoistsTheStoredStylesAndTheDuotoneHandleAndKeepsTheSvgsInTheFooter() {
        CollectedRenderedAssets.Printed printed = classicPage(new RequestRenderScope(), DUOTONE);
        assertThat(printed.head()).isEqualTo(HEAD);
        assertThat(printed.footer())
                .startsWith("<svg xmlns=\"http://www.w3.org/2000/svg\"")
                .contains("<filter id=\"wp-duotone-grayscale\">", "<filter id=\"wp-duotone-000000-ff0000-1\">")
                .doesNotContain("<style");
        // the head's core-block-supports holds no duotone rule (the rules are stored only on a block theme)
        assertThat(printed.head()).containsOnlyOnce("wp-img-auto-sizes-contain-inline-css\">");
        String core = printed.head().substring(0, printed.head().indexOf("<style id=\"" + DuotoneState.HANDLE));
        assertThat(core).doesNotContain("duotone");
    }

    @Test
    void theFooterPrintsSupportStylesAroundTheSvgsByPriority() {
        RequestRenderScope scope = new RequestRenderScope();
        scope.assets().addSupportStyle(".late{}", 11);
        scope.assets().addSupportStyle(".ten{}", 10);
        scope.assets().addSupportStyle(".early{}", 1);
        CollectedRenderedAssets.Printed printed = classicPage(scope, DUOTONE);
        String footer = printed.footer();
        assertThat(footer).startsWith("<style>.early{}</style>\n<svg ");
        assertThat(footer).endsWith("</svg><style>.ten{}</style>\n<style>.late{}</style>\n");
    }

    @Test
    void theOutputIsComputedOncePerRequest() {
        RequestRenderScope scope = new RequestRenderScope();
        CollectedRenderedAssets assets =
                new CollectedRenderedAssets(new ClassicGlobalSettings(), TestChain.classicSupports());
        String[] first = ScopeAccess.runIn(scope, () -> {
            SupportsHarness.inTheme(
                    "qwclassic",
                    () -> SupportsPipelines.pipeline("qwclassic").doBlocks(DUOTONE, TestBlocks.Context.NONE));
            return new String[] {assets.lateHeadMarkup(), assets.footerMarkup()};
        });
        String[] again = ScopeAccess.runIn(scope, () -> new String[] {assets.lateHeadMarkup(), assets.footerMarkup()});
        assertThat(first[0]).isEqualTo(HEAD);
        assertThat(again).containsExactly(first);
        // the duotone handle was queued once, on the page's own collector, never on the request's
        assertThat(scope.assets().styles()).doesNotContain(DuotoneState.HANDLE);
    }

    @Test
    void aBlockThemeStoresTheDuotoneRulesAndPrintsTheSupportStylesInTheHead() {
        RequestRenderScope scope = new RequestRenderScope();
        scope.assets().addSupportStyle(".ten{}", 10);
        CollectedRenderedAssets.Printed printed = ScopeAccess.runIn(scope, () -> {
            SupportsHarness.inTheme(
                    "qwclassic",
                    () -> SupportsPipelines.pipeline("qwclassic").doBlocks(DUOTONE, TestBlocks.Context.NONE));
            return CollectedRenderedAssets.print(scope, true, true);
        });
        assertThat(printed.head())
                .startsWith(AUTO_SIZES
                        + "<style id=\"core-block-supports-inline-css\">\n.wp-elements-1 a:where(:not(.wp-element-button))"
                        + "{color:#ff0000;}.wp-duotone-grayscale.wp-block-image img,")
                .doesNotContain(DuotoneState.HANDLE)
                .endsWith("</style>\n<style>.ten{}</style>\n");
        assertThat(printed.footer()).startsWith("<svg ").doesNotContain("<style");
    }

    @Test
    void aPageWithoutCollectedStylesPrintsTheAutoSizesStyleAlone() {
        CollectedRenderedAssets.Printed printed = classicPage(new RequestRenderScope(), "<p>plain</p>");
        assertThat(printed.head()).isEqualTo(AUTO_SIZES);
        assertThat(printed.footer()).isEmpty();
        CollectedRenderedAssets assets =
                new CollectedRenderedAssets(new ClassicGlobalSettings(), TestChain.classicSupports());
        assertThat(assets.lateHeadMarkup()).isEmpty();
        assertThat(assets.footerMarkup()).isEmpty();
    }
}
