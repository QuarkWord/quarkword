package org.quarkword.blocksrender.runtime.supports;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.quarkword.blocksrender.runtime.SupportsPipelines;

/**
 * The layout support's render filter (BS30, BS33–BS36, BS40, BS41) on the core block types of
 * {@code testing/wp-core-blocks} and reader C's probes: the verification items' HTML and stored CSS as WordPress
 * 7.1.3 recorded them, on the item's theme; then inputs settled with php through the parity driver
 * ({@code supports_render}): the inner wrapper scan, the variation gap lookup, odd layout values.
 */
class LayoutFilterTest {

    static Stream<Arguments> items() {
        return LayoutItems.of(
                new int[] {8},
                new int[] {11, 12},
                new int[] {16, 18},
                new int[] {24},
                new int[] {26, 27},
                new int[] {30},
                new int[] {32, 87},
                new int[] {92, 101},
                new int[] {119, 126},
                new int[] {128, 131},
                new int[] {256},
                new int[] {271});
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("items")
    void itemsRenderAsWordPressRecordedThem(String g, ReaderItems.Item item) {
        SupportsPipelines.Rendered out = SupportsPipelines.render(item.theme(), item.in());
        assertThat(out.html()).as(g + " html: " + item.desc()).isEqualTo(item.html());
        assertThat(out.css()).as(g + " stored CSS: " + item.desc()).isEqualTo(item.css());
    }

    @Test
    void registeredVariationGap() {
        // BS-G127: the variation class is-style-tight--1 comes from the block style variation support, not from layout
        ReaderItems.Item item = LayoutItems.item(127);
        SupportsPipelines.Rendered out = SupportsPipelines.render(item.theme(), item.in());
        assertThat(out.html()).isEqualTo(item.html().replace(" is-style-tight--1", ""));
        assertThat(out.css()).isEqualTo(item.css());
    }

    private static final String P = "<!-- wp:paragraph --><p>x</p><!-- /wp:paragraph -->";

    private static String box(String first) {
        int open = 0;
        for (int at = first.indexOf("<div"); at >= 0; at = first.indexOf("<div", at + 1)) {
            open++;
        }
        for (int at = first.indexOf("</div"); at >= 0; at = first.indexOf("</div", at + 1)) {
            open--;
        }
        return SupportsPipelines.doBlocks(
                "block", "<!-- wp:acme/box -->" + first + P + "</div>".repeat(open) + "<!-- /wp:acme/box -->");
    }

    @Test
    void innerWrapperIsTheLastNonEmptyClassStillOpen() {
        // php: "0", "" and a missing class are skipped, " " is a class; a stray closer pops; voids never push; a
        // self-closing flag on a non-void element is ignored
        assertThat(box("<div class=\"q\"><div class=\"0\">"))
                .isEqualTo(
                        "<div class=\"wp-block-acme-box\"><div class=\"q is-layout-flow wp-block-acme-box-is-layout-flow\"><div class=\"0\"><p class=\"wp-block-paragraph\">x</p></div></div></div>");
        assertThat(box("<div class=\"q\"><div class>"))
                .isEqualTo(
                        "<div class=\"wp-block-acme-box\"><div class=\"q is-layout-flow wp-block-acme-box-is-layout-flow\"><div class><p class=\"wp-block-paragraph\">x</p></div></div></div>");
        assertThat(box("<div class=\"q\"><div class=\" \">"))
                .isEqualTo(
                        "<div class=\"wp-block-acme-box\"><div class=\"q\"><div class=\"is-layout-flow wp-block-acme-box-is-layout-flow\"><p class=\"wp-block-paragraph\">x</p></div></div></div>");
        assertThat(SupportsPipelines.doBlocks(
                        "block",
                        "<!-- wp:acme/box --><div class=\"q\"></span></div><div class=\"r\">" + P
                                + "</div></div><!-- /wp:acme/box -->"))
                .isEqualTo(
                        "<div class=\"wp-block-acme-box\"><div class=\"q\"></span></div><div class=\"r is-layout-flow wp-block-acme-box-is-layout-flow\"><p class=\"wp-block-paragraph\">x</p></div></div></div>");
        assertThat(box("<div class=\"q\"><p class=\"r\"/>"))
                .isEqualTo(
                        "<div class=\"wp-block-acme-box\"><div class=\"q\"><p class=\"r is-layout-flow wp-block-acme-box-is-layout-flow\"/><p class=\"wp-block-paragraph\">x</p></div></div>");
    }

    @Test
    void wrapperClassIsMatchedAsASubstringFromTheFirstTag() {
        // php: the wrapper class "wp-block-x" first appears inside the second element, which gets the classes
        assertThat(SupportsPipelines.doBlocks(
                        "block",
                        "<!-- wp:acme/box --><div class=\"zz\"></div><div class=\"wp-block-x\"><div class=\"wp-block-x\">"
                                + P + "</div></div><!-- /wp:acme/box -->"))
                .isEqualTo(
                        "<div class=\"wp-block-acme-box\"><div class=\"zz\"></div><div class=\"wp-block-x is-layout-flow wp-block-acme-box-is-layout-flow\"><div class=\"wp-block-x\"><p class=\"wp-block-paragraph\">x</p></div></div></div>");
    }

    private static String group(String attributes) {
        return "<!-- wp:group " + attributes + " --><div class=\"wp-block-group\">" + P + "</div><!-- /wp:group -->";
    }

    @Test
    void registeredVariationGapIsTheFallback() {
        // php (theme block, core/group "tight" registered with spacing.blockGap 3px): only the first registered
        // is-style- class that is not default counts; classes split on single spaces; a prefix must start the class
        String left = "\"layout\":{\"type\":\"flex\"},\"style\":{\"spacing\":{\"blockGap\":{\"left\":\"1px\"}}}";
        for (String className :
                new String[] {"is-style-x is-style-tight", "is-style-default is-style-tight", "a  is-style-tight"}) {
            assertThat(SupportsPipelines.render("block", group("{\"className\":\"" + className + "\"," + left + "}"))
                            .css())
                    .as(className)
                    .isEqualTo(".wp-container-core-group-is-layout-ac0358c8{gap:3px 1px;}");
        }
        for (String className : new String[] {
            "foois-style-tight", "a\\tis-style-tight", "IS-STYLE-tight", "is-style-tight-x", "x is-style-"
        }) {
            assertThat(SupportsPipelines.render("block", group("{\"className\":\"" + className + "\"," + left + "}"))
                            .css())
                    .as(className)
                    .isEqualTo(".wp-container-core-group-is-layout-8a32733d{gap:24px 1px;}");
        }
    }

    @Test
    void oddLayoutValues() {
        // php (theme block): a layout that is text is the default flow; a numeric type is unknown; numbers and
        // booleans in the classes print as PHP casts them; a non-text flow gap is dropped by the style engine; a
        // flex gap number prints; a list gap takes the fallback for both sides
        assertThat(SupportsPipelines.doBlocks("block", group("{\"layout\":\"flex\"}")))
                .isEqualTo(
                        "<div class=\"wp-block-group is-layout-flow wp-block-group-is-layout-flow\"><p class=\"wp-block-paragraph\">x</p></div>");
        assertThat(SupportsPipelines.doBlocks(
                        "block", group("{\"layout\":{\"type\":5,\"orientation\":5,\"justifyContent\":true}}")))
                .isEqualTo(
                        "<div class=\"wp-block-group is-5 is-content-justification-1 wp-block-group-\"><p class=\"wp-block-paragraph\">x</p></div>");
        assertThat(SupportsPipelines.render("block", group("{\"style\":{\"spacing\":{\"blockGap\":5}}}"))
                        .css())
                .isEqualTo(
                        ".wp-container-core-group-is-layout-973a9528 > *{margin-block-start:0;margin-block-end:0;}.wp-container-core-group-is-layout-973a9528 > * + *{margin-block-end:0;}");
        assertThat(SupportsPipelines.render(
                                "block",
                                group(
                                        "{\"layout\":{\"type\":\"flex\",\"orientation\":\"foo\",\"justifyContent\":\"right\"},\"style\":{\"spacing\":{\"blockGap\":5}}}"))
                        .css())
                .isEqualTo(
                        ".wp-container-core-group-is-layout-b36ba846{gap:5;flex-direction:column;align-items:flex-end;}");
        assertThat(SupportsPipelines.render(
                                "block",
                                group(
                                        "{\"style\":{\"spacing\":{\"blockGap\":[\"1px\",\"2px\"]}},\"layout\":{\"type\":\"flex\"}}"))
                        .css())
                .isEqualTo(".wp-container-core-group-is-layout-2eea9827{gap:24px 24px;}");
        assertThat(SupportsPipelines.render(
                                "block",
                                group(
                                        "{\"style\":{\"spacing\":{\"blockGap\":{\"top\":5,\"left\":true}}},\"layout\":{\"type\":\"grid\",\"minimumColumnWidth\":\"5rem\",\"columnCount\":2}}"))
                        .css())
                .isEqualTo(
                        ".wp-container-core-group-is-layout-e6bedfd9{grid-template-columns:repeat(auto-fill, minmax(max(min(5rem, 100%), (100% - (5 1 * (2 - 1))) /2), 1fr));container-type:inline-size;gap:5 1;}");
        assertThat(SupportsPipelines.render(
                                "block",
                                group("{\"layout\":{\"type\":\"constrained\",\"contentSize\":700,\"wideSize\":1.5}}"))
                        .css())
                .isEqualTo(
                        ".wp-container-core-group-is-layout-3009a009 > :where(:not(.alignleft):not(.alignright):not(.alignfull)){max-width:700;margin-left:auto !important;margin-right:auto !important;}.wp-container-core-group-is-layout-3009a009 > .alignwide{max-width:1.5;}.wp-container-core-group-is-layout-3009a009 .alignfull{max-width:none;}");
    }

    @Test
    void arraysWhereLayoutExpectsTextAreLeftOut() {
        // README D25: WordPress stops with a type error (sanitize_title, or the layout definition lookup); the class
        // is left out here and the other classes render (an orientation that is not "horizontal" is vertical)
        assertThat(SupportsPipelines.doBlocks(
                        "block", group("{\"layout\":{\"type\":\"flex\",\"orientation\":[1],\"justifyContent\":[1]}}")))
                .isEqualTo(
                        "<div class=\"wp-block-group is-layout-flex wp-container-core-group-is-layout-984b11b5 wp-block-group-is-layout-flex\"><p class=\"wp-block-paragraph\">x</p></div>");
        assertThat(SupportsPipelines.doBlocks("block", group("{\"layout\":{\"type\":[1]}}")))
                .isEqualTo("<div class=\"wp-block-group wp-block-group-\"><p class=\"wp-block-paragraph\">x</p></div>");
    }

    @Test
    void arrayAlignmentAndTagNameAreLeftOut() {
        // README D25: php gives a TypeError for a list verticalAlignment (the alignment map lookup) and for a list
        // tagName on a block theme (preg_quote); the alignment is left out, the group's markup stays as it is
        assertThat(SupportsPipelines.render(
                                "block", group("{\"layout\":{\"type\":\"flex\",\"verticalAlignment\":[1]}}"))
                        .css())
                .isEmpty();
        assertThat(SupportsPipelines.doBlocks("block", group("{\"tagName\":[1]}")))
                .isEqualTo(
                        "<div class=\"wp-block-group is-layout-flow wp-block-group-is-layout-flow\"><p class=\"wp-block-paragraph\">x</p></div>");
        assertThat(SupportsPipelines.doBlocks("classic", group("{\"tagName\":[1]}")))
                .isEqualTo(
                        "<div class=\"wp-block-group is-layout-flow wp-block-group-is-layout-flow\"><p class=\"wp-block-paragraph\">x</p></div>");
    }

    @Test
    void storedRulesChildrenBeforeParents() {
        // BS42: the inner group's rules reach the store before its parent's (php, theme block)
        String inner =
                "<!-- wp:group {\"layout\":{\"type\":\"flex\",\"flexWrap\":\"nowrap\"}} --><div class=\"wp-block-group\">"
                        + P + "</div><!-- /wp:group -->";
        String outer =
                "<!-- wp:group {\"layout\":{\"type\":\"constrained\",\"contentSize\":\"5px\"}} --><div class=\"wp-block-group\">"
                        + inner + "</div><!-- /wp:group -->";
        String css = SupportsPipelines.render("block", outer).css();
        assertThat(css.indexOf("{flex-wrap:nowrap;}")).isPositive().isLessThan(css.indexOf("max-width:5px"));
    }
}
