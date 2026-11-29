package org.quarkword.blocksrender.runtime.supports;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.quarkword.blocksrender.runtime.ScopeAccess;
import org.quarkword.blocksrender.runtime.SupportsPipelines;

/**
 * The classic-theme fix-ups of {@code render_block_core/group} and {@code render_block_core/image} (BS46, BS47): the
 * verification items as WordPress 7.1.3 recorded them, then shapes settled with php through the parity driver
 * ({@code supports_render}, theme {@code classic}) where the group's regular expressions and the image's figure lookup
 * decide.
 */
class GroupImageFixupTest {

    static Stream<Arguments> items() {
        return LayoutItems.of(new int[] {1, 7}, new int[] {9, 10}, new int[] {14}, new int[] {29}, new int[] {31});
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("items")
    void itemsRenderAsWordPressRecordedThem(String g, ReaderItems.Item item) {
        SupportsPipelines.Rendered out = SupportsPipelines.render(item.theme(), item.in());
        assertThat(out.html()).as(g + " html: " + item.desc()).isEqualTo(item.html());
        assertThat(out.css()).as(g + " stored CSS: " + item.desc()).isEqualTo(item.css());
    }

    private static final String P = "<!-- wp:paragraph --><p>x</p><!-- /wp:paragraph -->";
    private static final String PX = "<p class=\"wp-block-paragraph\">x</p>";
    private static final String INNER =
            "<div class=\"wp-block-group__inner-container is-layout-flow wp-block-group-is-layout-flow\">";

    private static String group(String attributes, String markup) {
        return SupportsPipelines.doBlocks(
                "classic", "<!-- wp:group" + attributes + " -->" + markup + "<!-- /wp:group -->");
    }

    @Test
    void wrapsFromALineStartToTheLastCloserBeforeALineEnd() {
        // the closer may be followed by white space up to a line feed; the opener may start any line
        assertThat(group("", "<div class=\"wp-block-group\">" + P + "</div>\ntail"))
                .isEqualTo("<div class=\"wp-block-group\">" + INNER + PX + "</div></div>\ntail");
        assertThat(group("", "tail\n<div class=\"wp-block-group\">" + P + "</div>"))
                .isEqualTo("tail\n<div class=\"wp-block-group\">" + INNER + PX + "</div></div>");
        assertThat(group("", "<div class=\"wp-block-group\">" + P + "</div></div>"))
                .isEqualTo("<div class=\"wp-block-group\">" + INNER + PX + "</div></div></div>");
        assertThat(group("", "<div class=\"wp-block-group\">" + P + "</div>\r\n"))
                .isEqualTo("<div class=\"wp-block-group\">" + INNER + PX + "</div></div>\r\n");
        // a carriage return alone does not start a line; a no-break space is not white space
        assertThat(group("", "x\r<div class=\"wp-block-group\">" + P + "</div>"))
                .isEqualTo("x\r<div class=\"wp-block-group\">" + PX + "</div>");
        assertThat(group("", "<div class=\"wp-block-group\">" + P + "</div> "))
                .isEqualTo("<div class=\"wp-block-group\">" + PX + "</div> ");
    }

    @Test
    void movedClassesAreLostWithoutAWrap() {
        // the classes leave the first tag with the class wp-block-group even when nothing is wrapped
        assertThat(group("", "<DIV class=\"wp-block-group\">" + P + "</DIV>"))
                .isEqualTo("<DIV class=\"wp-block-group\">" + PX + "</DIV>");
        assertThat(group("", "<div class=\"wp-block-group\">" + P + "</div>tail"))
                .isEqualTo("<div class=\"wp-block-group\">" + PX + "</div>tail");
        assertThat(group(" {\"tagName\":\"section\"}", "<div class=\"wp-block-group\">" + P + "</div>"))
                .isEqualTo("<div class=\"wp-block-group\">" + PX + "</div>");
        assertThat(group(" {\"tagName\":\"\"}", "<div class=\"wp-block-group\">" + P + "</div>"))
                .isEqualTo("<div class=\"wp-block-group\">" + PX + "</div>");
        assertThat(group("", "<div title=\"a>b\" class=\"wp-block-group\">" + P + "</div>"))
                .isEqualTo("<div title=\"a>b\" class=\"wp-block-group\">" + PX + "</div>");
        // ... and go to the first inner container there is
        assertThat(group("", "<DIV class=\"wp-block-group\"><p class=\"wp-block-group__inner-container\">x</p></DIV>"))
                .isEqualTo(
                        "<DIV class=\"wp-block-group\"><p class=\"wp-block-group__inner-container is-layout-flow wp-block-group-is-layout-flow\">x</p></DIV>");
    }

    @Test
    void theWrapRegexMatchesTextNotTags() {
        // a wp-block-group in another attribute opens the wrap; the classes stay where the layout put them
        assertThat(group("", "<div data-x=\"wp-block-group\" class=\"y\">" + P + "</div>"))
                .isEqualTo(
                        "<div data-x=\"wp-block-group\" class=\"y is-layout-flow wp-block-group-is-layout-flow\"><div class=\"wp-block-group__inner-container\">"
                                + PX + "</div></div>");
        // a > inside an attribute ends the opener for the expression: WordPress inserts the wrapper there
        assertThat(group("", "<div class=\"wp-block-group a>b\"><div class=\"inner\">" + P + "</div></div>"))
                .isEqualTo(
                        "<div class=\"wp-block-group a><div class=\"wp-block-group__inner-container\">b\"><div class=\"inner is-layout-flow wp-block-group-is-layout-flow\">"
                                + PX + "</div></div></div>");
        // the classes are taken off before the wrap, so the rewritten opener is the one matched
        assertThat(group("", "<div class=\"wp-block-group is-layout-a>b\"><div class=\"inner\">" + P + "</div></div>"))
                .isEqualTo(
                        "<div class=\"wp-block-group\"><div class=\"wp-block-group__inner-container is-layout-a&gt;b\"><div class=\"inner is-layout-flow wp-block-group-is-layout-flow\">"
                                + PX + "</div></div></div>");
    }

    @Test
    void alreadyWrappedOnlyAtTheVeryStart() {
        assertThat(group(
                        "",
                        " <div class=\"wp-block-group\"> <div class=\"wp-block-group__inner-container\">" + P
                                + "</div></div>"))
                .isEqualTo(" <div class=\"wp-block-group\"> " + INNER + PX + "</div></div>");
        assertThat(group(
                        "",
                        "x\n<div class=\"wp-block-group\"><div class=\"wp-block-group__inner-container\">" + P
                                + "</div></div>"))
                .isEqualTo("x\n<div class=\"wp-block-group\"><div class=\"wp-block-group__inner-container\">" + INNER
                        + PX + "</div></div></div>");
        assertThat(group(
                        "",
                        "<div class=\"wp-block-group\"><DIV class=\"wp-block-group__inner-container\">" + P
                                + "</DIV></div>"))
                .isEqualTo(
                        "<div class=\"wp-block-group\"><div class=\"wp-block-group__inner-container\"><DIV class=\"wp-block-group__inner-container is-layout-flow wp-block-group-is-layout-flow\">"
                                + PX + "</DIV></div></div>");
    }

    private static String image(String attributes, String markup) {
        return SupportsPipelines.doBlocks(
                "classic", "<!-- wp:image" + attributes + " -->" + markup + "<!-- /wp:image -->");
    }

    private static final String IMG = "<img src=\"a.jpg\" alt=\"\"/>";

    @Test
    void imageWrapperTakesTheFirstFigure() {
        assertThat(image("", "<p>x</p><figure class=\"wp-block-image aligncenter\">" + IMG + "</figure>"))
                .isEqualTo("<div class=\"wp-block-image\"><p>x</p><figure class=\"aligncenter\">" + IMG
                        + "</figure></div>");
        assertThat(image(
                        "",
                        "<figure class=\"x\">" + IMG + "</figure><figure class=\"wp-block-image aligncenter\">" + IMG
                                + "</figure>"))
                .isEqualTo("<figure class=\"x\">" + IMG + "</figure><figure class=\"wp-block-image aligncenter\">" + IMG
                        + "</figure>");
        assertThat(image("", "<figure class=\"wp-block-image alignwide\">" + IMG + "</figure>"))
                .isEqualTo("<figure class=\"wp-block-image alignwide\">" + IMG + "</figure>");
        assertThat(image("", "<figure class=\"WP-BLOCK-IMAGE ALIGNCENTER\">" + IMG + "</figure>"))
                .isEqualTo("<figure class=\"WP-BLOCK-IMAGE ALIGNCENTER\">" + IMG + "</figure>");
    }

    @Test
    void imageWrapperClassesComeOffTheFigureAsHtmlSplitsThem() {
        assertThat(image(
                        " {\"className\":\"a\\tb\"}",
                        "<figure class=\"wp-block-image alignleft a b\">" + IMG + "</figure>"))
                .isEqualTo("<div class=\"wp-block-image a\tb\"><figure class=\"alignleft\">" + IMG + "</figure></div>");
        assertThat(image(
                        " {\"className\":\"a\\u000bb\"}",
                        "<figure class=\"wp-block-image alignleft a b\">" + IMG + "</figure>"))
                .isEqualTo("<div class=\"wp-block-image a\u000bb\"><figure class=\"alignleft a b\">" + IMG
                        + "</figure></div>");
        assertThat(image(
                        " {\"className\":\"aligncenter\"}",
                        "<figure class=\"wp-block-image aligncenter\">" + IMG + "</figure>"))
                .isEqualTo("<div class=\"wp-block-image aligncenter\"><figure >" + IMG + "</figure></div>");
        assertThat(image(
                        " {\"className\":\"a&amp;b\"}",
                        "<figure class=\"wp-block-image aligncenter a&amp;b\">" + IMG + "</figure>"))
                .isEqualTo("<div class=\"wp-block-image a&amp;amp;b\"><figure class=\"aligncenter a&amp;b\">" + IMG
                        + "</figure></div>");
        assertThat(image(
                        " {\"className\":\"a\\\"<b\"}",
                        "<figure class=\"wp-block-image alignleft a\">" + IMG + "</figure>"))
                .isEqualTo("<div class=\"wp-block-image a&quot;&lt;b\"><figure class=\"alignleft a\">" + IMG
                        + "</figure></div>");
        assertThat(image(" {\"className\":5}", "<figure class=\"wp-block-image alignright\">" + IMG + "</figure>"))
                .isEqualTo("<div class=\"wp-block-image\"><figure class=\"alignright\">" + IMG + "</figure></div>");
        assertThat(image(" {\"className\":\"\"}", "<figure class=\"wp-block-image aligncenter\">" + IMG + "</figure>"))
                .isEqualTo("<div class=\"wp-block-image \"><figure class=\"aligncenter\">" + IMG + "</figure></div>");
    }

    @Test
    void storedStylesPrintAfterAClassicRender() {
        // BS-G23
        String css = ".wp-container-core-group-is-layout-d05cb3ef{flex-wrap:nowrap;justify-content:center;}";
        String printed = ScopeAccess.run(() -> {
            SupportsPipelines.doBlocks(
                    "classic",
                    "<!-- wp:group {\"layout\":{\"type\":\"flex\",\"flexWrap\":\"nowrap\",\"justifyContent\":\"center\"}} --><div class=\"wp-block-group\"><!-- wp:paragraph --><p>One</p><!-- /wp:paragraph --></div><!-- /wp:group -->");
            return ScopeAccess.current().assets().printStoredStyles();
        });
        assertThat(printed)
                .isEqualTo("<style id=\"core-block-supports-inline-css\">\n" + css
                        + "\n/*# sourceURL=core-block-supports-inline-css */\n</style>\n");
        assertThat(ReaderItems.callResult("classic", 23).asText()).isEqualTo(printed);
    }
}
