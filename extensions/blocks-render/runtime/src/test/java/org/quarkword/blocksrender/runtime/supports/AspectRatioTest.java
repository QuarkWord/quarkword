package org.quarkword.blocksrender.runtime.supports;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.quarkword.blocksrender.runtime.SupportsPipelines;

/**
 * The aspect-ratio part of the dimensions support, the render filter that runs after the wrapper path, on
 * {@code core/cover} and the probes {@code qw/all} and {@code qw/skip-dims}: the verification items as WordPress 7.1.3
 * recorded them, then inputs settled with php through the parity driver ({@code supports_render}, theme
 * {@code block}): which ratios are explicit, when a min height unsets the ratio, and how the existing {@code style}
 * attribute is extended.
 */
class AspectRatioTest {

    private static final String FLOW = "is-layout-flow wp-block-cover-is-layout-flow";

    @ParameterizedTest(name = "BS-G{0}")
    @ValueSource(ints = {88, 89, 90, 161, 179})
    void itemsRenderAsWordPressRecordedThem(int g) {
        ReaderItems.Item item = LayoutItems.item(g);
        SupportsPipelines.Rendered out = SupportsPipelines.render(item.theme(), item.in());
        assertThat(out.html()).as("BS-G" + g + " html: " + item.desc()).isEqualTo(item.html());
        assertThat(out.css()).as("BS-G" + g + " stored CSS: " + item.desc()).isEqualTo(item.css());
    }

    private static String cover(String attributes, String html) {
        return SupportsPipelines.doBlocks(
                "block", "<!-- wp:cover " + attributes + " -->" + html + "<!-- /wp:cover -->");
    }

    private static String cover(String attributes) {
        return cover(attributes, "<div class=\"wp-block-cover\">x</div>");
    }

    private static String ratio(String value, String more) {
        return "{\"style\":{\"dimensions\":{\"aspectRatio\":" + value + more + "}}}";
    }

    @Test
    void explicitRatios() {
        // php: text and numbers are explicit unless PHP's trim and an ASCII lower-casing give "" or "auto" (a
        // no-break space is not trimmed); the class needs a non-empty ratio (the engine's), the CSS a text one
        String unset = "<div style=\"height:unset;min-height:unset;\" class=\"wp-block-cover " + FLOW;
        assertThat(cover(ratio("0", ""))).isEqualTo(unset + "\">x</div>");
        assertThat(cover(ratio("-0.0", ""))).isEqualTo(unset + "\">x</div>");
        assertThat(cover(ratio("1.5", ""))).isEqualTo(unset + " has-aspect-ratio\">x</div>");
        assertThat(cover(ratio("12345678901234567890", ""))).isEqualTo(unset + " has-aspect-ratio\">x</div>");
        assertThat(cover(ratio("\"0\"", ",\"minHeight\":\"5px\"")))
                .isEqualTo("<div style=\"aspect-ratio:0;height:unset;min-height:unset;\" class=\"wp-block-cover " + FLOW
                        + "\">x</div>");
        assertThat(cover(ratio("\"1e2\"", "")))
                .isEqualTo("<div style=\"aspect-ratio:1e2;height:unset;min-height:unset;\" class=\"wp-block-cover "
                        + FLOW + " has-aspect-ratio\">x</div>");
        assertThat(cover(ratio("\"\\u00a0auto\"", "")))
                .isEqualTo(
                        "<div style=\"aspect-ratio:\u00a0auto;height:unset;min-height:unset;\" class=\"wp-block-cover "
                                + FLOW + " has-aspect-ratio\">x</div>");
        // not explicit: the ratio is kept (the engine trims it) but never gets the class
        assertThat(cover(ratio("\"  AUTO \"", "")))
                .isEqualTo("<div style=\"aspect-ratio:AUTO;\" class=\"wp-block-cover " + FLOW + "\">x</div>");
        assertThat(cover(ratio("\"\\u000bauto\"", "")))
                .isEqualTo("<div style=\"aspect-ratio:auto;\" class=\"wp-block-cover " + FLOW + "\">x</div>");
        assertThat(cover(ratio("\"\\u0000auto\"", "")))
                .isEqualTo("<div style=\"aspect-ratio:auto;\" class=\"wp-block-cover " + FLOW + "\">x</div>");
        for (String value : new String[] {"\"\"", "\" \"", "true", "false", "null", "[1]", "{\"a\":1}"}) {
            assertThat(cover(ratio(value, "")))
                    .as(value)
                    .isEqualTo("<div class=\"wp-block-cover " + FLOW + "\">x</div>");
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"\"\"", "0", "false", "\"0\"", "[]", "{}"})
    void anySetMinHeightUnsetsTheRatio(String minHeight) {
        // php: isset, so only null and a missing value leave the ratio alone; the cover's own attribute counts too
        String unset = "<div style=\"aspect-ratio:unset;\" class=\"wp-block-cover " + FLOW + "\">x</div>";
        assertThat(cover("{\"style\":{\"dimensions\":{\"minHeight\":" + minHeight + "}}}"))
                .isEqualTo(unset);
        assertThat(cover("{\"minHeight\":" + minHeight + "}")).isEqualTo(unset);
        assertThat(cover("{\"minHeight\":3,\"style\":{\"dimensions\":{\"aspectRatio\":\"auto\"}}}"))
                .isEqualTo(unset);
        assertThat(cover("{\"minHeight\":null,\"style\":{\"dimensions\":{\"minHeight\":null}}}"))
                .isEqualTo("<div class=\"wp-block-cover " + FLOW + "\">x</div>");
    }

    @Test
    void existingStyleIsExtended() {
        String explicit = ratio("\"1\"", "");
        String css = "aspect-ratio:1;height:unset;min-height:unset;";
        String cls = "<div class=\"" + FLOW + " has-aspect-ratio\" style=\"";
        // php: a PHP-empty value ("", "0") is replaced, other text gets a ";" unless it ends with one
        assertThat(cover(explicit, "<div style=\"\">x</div>")).isEqualTo(cls + css + "\">x</div>");
        assertThat(cover(explicit, "<div style=\"0\">x</div>")).isEqualTo(cls + css + "\">x</div>");
        assertThat(cover(explicit, "<div style=\" \">x</div>")).isEqualTo(cls + " ;" + css + "\">x</div>");
        assertThat(cover(explicit, "<div style=\"a;  \">x</div>")).isEqualTo(cls + "a;  ;" + css + "\">x</div>");
        // php: a bare style attribute is PHP's true, the text "1"
        assertThat(cover(explicit, "<div style>x</div>")).isEqualTo(cls + "1;" + css + "\">x</div>");
        assertThat(cover(ratio("\"auto\"", ",\"minHeight\":\"1px\""), "<div style>x</div>"))
                .isEqualTo("<div class=\"" + FLOW + "\" style=\"1;aspect-ratio:unset;\">x</div>");
        // php: the attribute name is rewritten in lower case, the first of two is the one changed
        assertThat(cover(explicit, "<div STYLE=\"a\">x</div>")).isEqualTo(cls + "a;" + css + "\">x</div>");
        assertThat(cover(explicit, "<div style=\"a\" style=\"b\">x</div>"))
                .isEqualTo(cls + "a;" + css + "\" style=\"b\">x</div>");
    }

    @Test
    void firstTagOrNothing() {
        // php: text and a comment before the first tag are skipped; content without a tag is unchanged
        String explicit = ratio("\"1\"", "");
        assertThat(cover(explicit, "x<!--c--><span>a</span>"))
                .isEqualTo("x<!--c--><span style=\"aspect-ratio:1;height:unset;min-height:unset;\" class=\"" + FLOW
                        + " has-aspect-ratio\">a</span>");
        assertThat(cover(explicit, "plain")).isEqualTo("plain");
        assertThat(cover(explicit, "<div class=\"has-aspect-ratio\">x</div>"))
                .isEqualTo("<div style=\"aspect-ratio:1;height:unset;min-height:unset;\" class=\"has-aspect-ratio "
                        + FLOW + "\">x</div>");
    }

    @Test
    void dynamicBlockKeepsTheWrapperMinHeight() {
        // php: the wrapper's min-height stays and the filter's unset follows it (the recorded item's shape)
        assertThat(SupportsPipelines.doBlocks(
                        "block", "<!-- wp:qw/all " + ratio("\"0\"", ",\"minHeight\":\"5px\"") + " /-->"))
                .isEqualTo(
                        "<div style=\"min-height:5px;aspect-ratio:0;height:unset;min-height:unset;\" class=\"wp-block-qw-all\"></div>");
        assertThat(SupportsPipelines.doBlocks(
                        "block", "<!-- wp:qw/all " + ratio("true", ",\"minHeight\":\"5px\"") + " /-->"))
                .isEqualTo("<div style=\"min-height:5px;aspect-ratio:unset;\" class=\"wp-block-qw-all\"></div>");
        // the aspect ratio of a type that skips it is not applied
        assertThat(
                        SupportsPipelines.doBlocks(
                                "block",
                                "<!-- wp:qw/skip-dims {\"style\":{\"dimensions\":{\"aspectRatio\":\"1\",\"minHeight\":\"2px\"}}} /-->"))
                .isEqualTo("<div class=\"wp-block-qw-skip-dims\"></div>");
    }
}
