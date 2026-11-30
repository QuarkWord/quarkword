package org.quarkword.blocksrender.runtime.supports;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.quarkword.blocksrender.runtime.SupportsPipelines;

/**
 * Block visibility (BT49, BT50): a {@code metadata.blockVisibility} of {@code false} hides a registered block whatever
 * its support says, and viewport sizes set to {@code false} add {@code wp-block-hidden-*} classes, their media-query
 * rules and {@code fetchpriority="auto"} on the images. The verification items as WordPress 7.1.3 recorded them
 * (reader D, Twenty Twenty-Five), then inputs settled with php through the parity driver ({@code supports_render},
 * theme {@code twentytwentyfive}).
 */
class VisibilityTest {

    private static final String THEME = "twentytwentyfive";
    private static final String MOBILE = "@media (width <= 480px){.wp-block-hidden-mobile{display:none !important;}}";

    @ParameterizedTest(name = "BT-G{0}")
    @ValueSource(ints = {130, 131, 132, 133, 134, 135, 136, 137, 138, 139, 140})
    void itemsRenderAsWordPressRecordedThem(int g) {
        // BT-G131 and G139 use qw/novis (visibility: false); BT-G140 the unregistered qw/nope, which is never hidden
        JsonNode item = ReaderItems.readerD(g);
        SupportsPipelines.Rendered rendered =
                SupportsPipelines.render(THEME, item.path("markup").asText());
        assertThat(rendered.html())
                .as("BT-G" + g + ": " + item.path("title").asText())
                .isEqualTo(item.path("html").asText());
        assertThat(rendered.css())
                .as("BT-G" + g + " stored CSS")
                .isEqualTo(item.path("css").asText());
    }

    @Test
    void theThemesBreakpointsKeepTheirUnits() {
        // BT-G141: the theme's settings.viewport (mobile 600px, tablet 64em)
        JsonNode item = ReaderItems.readerD(141);
        ThemeFixture fixture = ThemeFixture.load(THEME);
        ObjectNode settings = (ObjectNode) fixture.globalSettings().settings();
        settings.set(
                "viewport",
                item.path("setup").path("themeJson").path("settings").path("viewport"));
        SupportsPipelines.Rendered rendered = SupportsPipelines.renderVisibility(
                new FixedGlobalSettings(settings, fixture.globalSettings().styles(), true),
                item.path("markup").asText());
        assertThat(rendered.html()).isEqualTo(item.path("html").asText());
        assertThat(rendered.css()).isEqualTo(item.path("css").asText());
    }

    @Test
    void contentWithoutATagStillStoresTheRules() {
        // php: a void block renders "" and text has no tag; both store the rule and keep the content
        String viewport = "{\"metadata\":{\"blockVisibility\":{\"viewport\":{\"mobile\":false}}}}";
        assertThat(SupportsPipelines.render(THEME, "<!-- wp:paragraph " + viewport + " /-->"))
                .isEqualTo(new SupportsPipelines.Rendered("", MOBILE));
        assertThat(SupportsPipelines.render(
                        THEME, "<!-- wp:paragraph " + viewport + " -->text only<!-- /wp:paragraph -->"))
                .isEqualTo(new SupportsPipelines.Rendered("text only", MOBILE));
    }

    @Test
    void everyImageFromTheFirstTagOnLosesItsPriority() {
        // php: the first tag is itself an IMG; a bare fetchpriority and an upper-case tag are set too
        assertThat(SupportsPipelines.render(
                        THEME,
                        "<!-- wp:image {\"metadata\":{\"blockVisibility\":{\"viewport\":{\"mobile\":false}}}} --><img"
                                + " src=\"a\" fetchpriority=\"high\"><p><img src=\"b\"><IMG src=c fetchpriority></p>"
                                + "<!-- /wp:image -->"))
                .isEqualTo(new SupportsPipelines.Rendered(
                        "<img class=\"wp-block-hidden-mobile\" src=\"a\" fetchpriority=\"auto\"><p><img"
                                + " fetchpriority=\"auto\" src=\"b\"><IMG src=c fetchpriority=\"auto\"></p>",
                        MOBILE));
    }

    @Test
    void shapesThatHideNothing() {
        // php: a list blockVisibility, a list viewport and a text metadata leave the block alone
        for (String attrs : new String[] {
            "{\"metadata\":{\"blockVisibility\":[false]}}",
            "{\"metadata\":{\"blockVisibility\":{\"viewport\":[false]}}}",
            "{\"metadata\":\"x\"}"
        }) {
            assertThat(SupportsPipelines.render(
                            THEME, "<!-- wp:paragraph " + attrs + " --><p>x</p><!-- /wp:paragraph -->"))
                    .as(attrs)
                    .isEqualTo(new SupportsPipelines.Rendered("<p class=\"wp-block-paragraph\">x</p>", ""));
        }
        // php: a "0" key is not a size; an existing class stays where it is
        assertThat(SupportsPipelines.render(
                                THEME,
                                "<!-- wp:paragraph {\"metadata\":{\"blockVisibility\":{\"viewport\":{\"mobile\":false,"
                                        + "\"0\":false}}}} --><p>x</p><!-- /wp:paragraph -->")
                        .html())
                .isEqualTo("<p class=\"wp-block-hidden-mobile wp-block-paragraph\">x</p>");
        assertThat(SupportsPipelines.render(
                        THEME,
                        "<!-- wp:paragraph {\"metadata\":{\"blockVisibility\":{\"viewport\":{\"desktop\":false},\"x\":1}}}"
                                + " --><p class=\"wp-block-hidden-desktop a\">x</p><!-- /wp:paragraph -->"))
                .isEqualTo(new SupportsPipelines.Rendered(
                        "<p class=\"wp-block-hidden-desktop a wp-block-paragraph\">x</p>",
                        "@media (width > 782px){.wp-block-hidden-desktop{display:none !important;}}"));
    }

    @Test
    void equalRulesAreStoredOnce() {
        // php: two blocks hiding the tablet size share its rule; the store keeps first-added order
        assertThat(
                        SupportsPipelines.render(
                                THEME,
                                "<!-- wp:paragraph {\"metadata\":{\"blockVisibility\":{\"viewport\":{\"tablet\":false}}}} --><p>a"
                                        + "</p><!-- /wp:paragraph --><!-- wp:paragraph {\"metadata\":{\"blockVisibility\":"
                                        + "{\"viewport\":{\"tablet\":false,\"mobile\":false}}}} --><p>b</p><!-- /wp:paragraph -->"))
                .isEqualTo(new SupportsPipelines.Rendered(
                        "<p class=\"wp-block-hidden-tablet wp-block-paragraph\">a</p><p class=\"wp-block-hidden-mobile"
                                + " wp-block-hidden-tablet wp-block-paragraph\">b</p>",
                        "@media (480px < width <= 782px){.wp-block-hidden-tablet{display:none !important;}}" + MOBILE));
    }

    @Test
    void aHiddenGroupHidesItsInnerBlocksAndAHiddenChildLeavesItsParent() {
        // php (theme classic, as BlockSupportsDbTest renders it): a false child disappears, its viewport-hidden
        // parent keeps its other children
        String markup = "<!-- wp:group {\"metadata\":{\"blockVisibility\":{\"viewport\":{\"tablet\":false,\"desktop\":"
                + "false}}}} --><div class=\"wp-block-group\"><!-- wp:paragraph {\"metadata\":{\"blockVisibility\":"
                + "false}} --><p>Gone too</p><!-- /wp:paragraph --><!-- wp:paragraph --><p>Phones</p><!-- /wp:paragraph"
                + " --></div><!-- /wp:group --><!-- wp:group {\"metadata\":{\"blockVisibility\":false}} --><div"
                + " class=\"wp-block-group\"><!-- wp:paragraph --><p>Inside</p><!-- /wp:paragraph --></div><!--"
                + " /wp:group -->";
        assertThat(SupportsPipelines.render("classic", markup))
                .isEqualTo(new SupportsPipelines.Rendered(
                        "<div class=\"wp-block-group wp-block-hidden-desktop wp-block-hidden-tablet\"><div"
                                + " class=\"wp-block-group__inner-container is-layout-flow"
                                + " wp-block-group-is-layout-flow\"><p class=\"wp-block-paragraph\">Phones</p></div></div>",
                        "@media (width > 782px){.wp-block-hidden-desktop{display:none !important;}}@media (480px <"
                                + " width <= 782px){.wp-block-hidden-tablet{display:none !important;}}"));
    }
}
