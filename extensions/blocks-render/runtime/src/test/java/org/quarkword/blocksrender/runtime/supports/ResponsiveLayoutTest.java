package org.quarkword.blocksrender.runtime.supports;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.quarkword.blocksrender.runtime.SupportsPipelines;

/**
 * The responsive layouts (BS30, BS36, BS43; hazards 11 and 21): a block's {@code @mobile} and {@code @tablet} layout
 * and gap overrides as container rules in the theme's media queries, and breakpoint child layouts. The verification
 * items of theme {@code viewport} as WordPress 7.1.3 recorded them, then renders settled with php through the parity
 * driver ({@code supports_render}).
 */
class ResponsiveLayoutTest {

    static Stream<Arguments> items() {
        List<Arguments> out = new ArrayList<>();
        IntStream.rangeClosed(272, 285)
                .forEach(g -> out.add(Arguments.of("BS-G" + g, ReaderItems.render("viewport", g - 271))));
        return out.stream();
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("items")
    void itemsRenderAsWordPressRecordedThem(String g, ReaderItems.Item item) {
        SupportsPipelines.Rendered out = SupportsPipelines.render(item.theme(), item.in());
        assertThat(out.html()).as(g + " html: " + item.desc()).isEqualTo(item.html());
        assertThat(out.css()).as(g + " stored CSS: " + item.desc()).isEqualTo(item.css());
    }

    private static SupportsPipelines.Rendered group(String attributes) {
        return SupportsPipelines.render(
                "viewport",
                "<!-- wp:group " + attributes + " --><div class=\"wp-block-group\"></div><!-- /wp:group -->");
    }

    @Test
    void aBreakpointGapAloneWritesOnlyTheGap() {
        // php: the base justification is not repeated in the media query
        assertThat(
                        group(
                                "{\"layout\":{\"type\":\"flex\",\"justifyContent\":\"right\"},\"style\":{\"@mobile\":{\"spacing\":{\"blockGap\":\"1px\"}}}}"))
                .isEqualTo(
                        new SupportsPipelines.Rendered(
                                "<div class=\"wp-block-group is-content-justification-right is-layout-flex wp-container-core-group-is-layout-4a89dd26 wp-block-group-is-layout-flex\"></div>",
                                ".wp-container-core-group-is-layout-4a89dd26{justify-content:flex-end;}@media (width <= 600px){.wp-container-core-group-is-layout-4a89dd26{gap:1px;}}"));
        // php: a constrained breakpoint with only a gap writes the flow margins, never the sizes again
        assertThat(
                        group(
                                "{\"layout\":{\"type\":\"constrained\",\"contentSize\":\"5px\"},\"style\":{\"spacing\":\"x\",\"@mobile\":{\"spacing\":{\"blockGap\":\"1px\"}}}}"))
                .isEqualTo(
                        new SupportsPipelines.Rendered(
                                "<div class=\"wp-block-group is-layout-constrained wp-container-core-group-is-layout-061e5583 wp-block-group-is-layout-constrained\"></div>",
                                ".wp-container-core-group-is-layout-061e5583 > :where(:not(.alignleft):not(.alignright):not(.alignfull)){max-width:5px;margin-left:auto !important;margin-right:auto !important;}.wp-container-core-group-is-layout-061e5583 > .alignwide{max-width:5px;}.wp-container-core-group-is-layout-061e5583 .alignfull{max-width:none;}@media (width <= 600px){.wp-container-core-group-is-layout-061e5583 > *{margin-block-start:0;margin-block-end:0;}}@media (width <= 600px){.wp-container-core-group-is-layout-061e5583 > * + *{margin-block-start:1px;margin-block-end:0;}}"));
    }

    @Test
    void breakpointsThatAreNoArraysOrSetNothingAreIgnored() {
        // php: a text breakpoint, a null gap and a text spacing change neither the class nor the rules
        assertThat(group("{\"layout\":{\"type\":\"flex\"},\"style\":{\"@mobile\":{\"spacing\":{\"blockGap\":null}}}}"))
                .isEqualTo(new SupportsPipelines.Rendered(
                        "<div class=\"wp-block-group is-layout-flex wp-block-group-is-layout-flex\"></div>", ""));
        assertThat(group(
                                "{\"layout\":{\"type\":\"constrained\",\"contentSize\":\"5px\"},\"style\":{\"@mobile\":{\"spacing\":\"x\"}}}")
                        .html())
                .isEqualTo(
                        "<div class=\"wp-block-group is-layout-constrained wp-container-core-group-is-layout-4fb17454 wp-block-group-is-layout-constrained\"></div>");
    }

    @Test
    void breakpointChildLayoutsAndContainerKeysTogether() {
        // php: a breakpoint's child keys make the content class, its container keys the container rules
        assertThat(
                        group(
                                "{\"layout\":{\"type\":\"flex\"},\"style\":{\"@tablet\":{\"layout\":{\"orientation\":\"vertical\",\"columnSpan\":2}}}}"))
                .isEqualTo(
                        new SupportsPipelines.Rendered(
                                "<div class=\"wp-block-group wp-container-content-95261727 is-layout-flex wp-container-core-group-is-layout-55326094 wp-block-group-is-layout-flex\"></div>",
                                "@media (600px < width <= 1024px){.wp-container-content-95261727{grid-column:span 2;}}@media (600px < width <= 1024px){.wp-container-core-group-is-layout-55326094{flex-direction:column;align-items:flex-start;}}"));
        // php: the breakpoints' rules follow the queries' order, not the attribute's
        assertThat(
                        SupportsPipelines.render(
                                "viewport",
                                "<!-- wp:group {\"layout\":{\"type\":\"flex\"}} --><div class=\"wp-block-group\"><!-- wp:paragraph {\"style\":{\"layout\":{\"selfStretch\":\"fixed\",\"flexSize\":\"3px\"},\"@tablet\":{\"layout\":{\"flexSize\":\"4px\"}},\"@mobile\":{\"layout\":{\"selfStretch\":\"fill\"}}}} --><p>A</p><!-- /wp:paragraph --></div><!-- /wp:group -->"))
                .isEqualTo(
                        new SupportsPipelines.Rendered(
                                "<div class=\"wp-block-group is-layout-flex wp-block-group-is-layout-flex\"><p class=\"wp-container-content-3205032f wp-block-paragraph\">A</p></div>",
                                ".wp-container-content-3205032f{flex-basis:3px;}@media (width <= 600px){.wp-container-content-3205032f{flex-basis:unset;flex-grow:1;}}@media (600px < width <= 1024px){.wp-container-content-3205032f{flex-basis:4px;}}"));
        // php: a block with no first tag keeps its content; the breakpoint rule is stored all the same
        assertThat(SupportsPipelines.render(
                        "viewport",
                        "<!-- wp:paragraph {\"style\":{\"layout\":{\"columnSpan\":2}}} -->A<!-- /wp:paragraph -->"))
                .isEqualTo(
                        new SupportsPipelines.Rendered(
                                "A",
                                ".wp-container-content-d8344436{grid-column:span 2;}@container (max-width: 25.5rem ){.wp-container-content-d8344436{grid-column:1/-1;grid-row:auto;}}"));
    }

    @Test
    void defaultBreakpointsApplyOnAClassicTheme() {
        // hazard 21: no theme.json, the default 480px and 782px breakpoints
        assertThat(
                        SupportsPipelines.render(
                                "classic",
                                "<!-- wp:paragraph {\"style\":{\"@mobile\":{\"layout\":{\"selfStretch\":\"fill\"}}}} --><p>A</p><!-- /wp:paragraph -->"))
                .isEqualTo(new SupportsPipelines.Rendered(
                        "<p class=\"wp-container-content-308c0611 wp-block-paragraph\">A</p>",
                        "@media (width <= 480px){.wp-container-content-308c0611{flex-grow:1;}}"));
    }
}
