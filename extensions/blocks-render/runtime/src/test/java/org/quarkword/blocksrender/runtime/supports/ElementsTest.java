package org.quarkword.blocksrender.runtime.supports;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.quarkword.blocksrender.runtime.SupportsPipelines;

/**
 * The elements support: the {@code render_block_data} filter that gives a block with element colours its
 * {@code wp-elements-N} class and stores the element rules, and the {@code render_block} filter that copies the class
 * to the first tag. The verification items as WordPress 7.1.3 recorded them (bt.jsonl, Twenty Twenty-Five), then
 * inputs settled with php through the parity driver ({@code supports_render}, theme {@code twentytwentyfive}): how a
 * set {@code className} is written, which element values trigger and what is stored, and how the class token is
 * found.
 */
class ElementsTest {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String THEME = "twentytwentyfive";
    private static final String FLOW = "is-layout-flow wp-block-group-is-layout-flow";

    @BeforeEach
    void noExtras() {
        SupportTestBlocks.extra = JSON.createObjectNode();
    }

    static Stream<Integer> items() {
        return Stream.concat(
                Stream.of(30), Stream.concat(IntStream.rangeClosed(86, 100).boxed(), Stream.of(170)));
    }

    @ParameterizedTest(name = "BT-G{0}")
    @MethodSource("items")
    void itemsRenderAsWordPressRecordedThem(int g) {
        assertRecorded(
                g,
                SupportsPipelines.page(
                        THEME, ReaderItems.readerD(g).path("markup").asText()));
    }

    /** Compares a render with the recorded HTML, stored CSS and inline styles of item {@code g}. */
    static void assertRecorded(int g, SupportsPipelines.Page page) {
        JsonNode item = ReaderItems.readerD(g);
        assertThat(item.path("theme").asText()).isEqualTo(THEME);
        assertThat(page.html())
                .as("BT-G" + g + ": " + item.path("title").asText())
                .isEqualTo(item.path("html").asText());
        assertThat(page.css())
                .as("BT-G" + g + " stored CSS")
                .isEqualTo(item.path("css").asText());
        Map<String, String> inline = new LinkedHashMap<>();
        item.path("inline")
                .properties()
                .forEach(e -> inline.put(e.getKey(), e.getValue().asText()));
        assertThat(page.inline()).as("BT-G" + g + " inline styles").isEqualTo(inline);
    }

    @Test
    @Disabled(
            "core/site-title renders through its own renderer (bt-171), which blocks-render does not have and the core"
                    + " blocks module does not provide yet")
    void dynamicBlocksInsideAnElementsGroupAreUnaffected() {
        assertRecorded(
                171,
                SupportsPipelines.page(
                        THEME, ReaderItems.readerD(171).path("markup").asText()));
    }

    private static String dyn(String className, String style) {
        return SupportsPipelines.page(
                        THEME, "<!-- wp:qw/dyn {\"className\":" + className + ",\"style\":{" + style + "}} /-->")
                .html();
    }

    @Test
    void aSetClassNameIsWrittenAsPhpWritesIt() {
        String link = "\"elements\":{\"link\":{\"color\":{\"text\":\"#00f\"}}}";
        Map<String, String> forms = new LinkedHashMap<>();
        // php: isset className . ' ' . class, PHP's string cast (true "1", false "", an array "Array", floats as PHP
        // writes them); null alone gives the class alone. The wrapper prints the class list it reads.
        forms.put("5", "5 wp-elements-1");
        forms.put("true", "1 wp-elements-1");
        forms.put("false", "wp-elements-1");
        forms.put("\"\"", "wp-elements-1");
        forms.put("\"0\"", "0 wp-elements-1");
        forms.put("null", "wp-elements-1");
        forms.put("[\"a\",\"b\"]", "Array wp-elements-1");
        forms.put("1.5", "1.5 wp-elements-1");
        forms.put("{\"a\":1}", "Array wp-elements-1");
        forms.put("1e100", "1.0E+100 wp-elements-1");
        forms.put("-0.0", "-0 wp-elements-1");
        forms.put("0", "0 wp-elements-1");
        forms.forEach((className, classes) -> assertThat(dyn(className, link))
                .as(className)
                .isEqualTo("<div class=\"" + classes + " wp-block-qw-dyn\"></div>"));
    }

    private static SupportsPipelines.Page group(String elements) {
        return SupportsPipelines.page(
                THEME,
                "<!-- wp:group {\"style\":{\"elements\":" + elements
                        + "}} --><div class=\"wp-block-group\">x</div><!-- /wp:group -->");
    }

    private static void assertGroup(String elements, boolean classed, String css) {
        SupportsPipelines.Page page = group(elements);
        assertThat(page.html())
                .as(elements)
                .isEqualTo("<div class=\"wp-block-group " + (classed ? "wp-elements-1 " : "") + FLOW + "\">x</div>");
        assertThat(page.css()).as(elements + " stored CSS").isEqualTo(css);
    }

    @Test
    void anyColourValueOtherThanNullTriggers() {
        // php: false, 0, "", [] and {} trigger the class; the engine renders nothing for them
        for (String value : new String[] {"false", "0", "\"\"", "[]", "{\"a\":1}"}) {
            assertGroup("{\"link\":{\"color\":{\"text\":" + value + "}}}", true, "");
        }
        // php: a colour group or an element that is not an object, a link background, and elements that are not an
        // object, empty or a list trigger nothing
        for (String elements : new String[] {
            "{\"link\":{\"color\":\"red\"}}",
            "{\"link\":\"red\"}",
            "\"x\"",
            "[]",
            "{}",
            "[{\"color\":{\"text\":\"red\"}}]",
            "{\"link\":{\"color\":{\"background\":\"red\"}}}"
        }) {
            assertGroup(elements, false, "");
        }
        assertGroup(
                "{\"button\":{\"color\":{\"text\":null,\"gradient\":\"g\"}}}",
                true,
                ".wp-elements-1 .wp-element-button, .wp-elements-1 .wp-block-button__link{background:g;}");
    }

    @Test
    void triggeredElementsStoreTheirWholeStyles() {
        // php: a heading that is text is skipped while its h2 triggers and is stored
        assertGroup("{\"heading\":\"x\",\"h2\":{\"color\":{\"text\":\"red\"}}}", true, ".wp-elements-1 h2{color:red;}");
        assertGroup(
                "{\"button\":{\"color\":{\"background\":\"#111\"},\"typography\":{\"fontSize\":\"12px\"},"
                        + "\"spacing\":{\"padding\":\"1px\"},\"border\":{\"radius\":\"2px\"}}}",
                true,
                ".wp-elements-1 .wp-element-button, .wp-elements-1 .wp-block-button__link{background-color:#111;"
                        + "border-radius:2px;padding:1px;font-size:12px;}");
        // php: the heading rule before the h1–h6 rules, each in order, a triggered group stores its other elements
        assertGroup(
                "{\"h6\":{\"color\":{\"gradient\":\"linear-gradient(red,blue)\"}},\"h1\":{\"typography\":{\"fontSize\":\"3em\"}}}",
                true,
                ".wp-elements-1 h1{font-size:3em;}.wp-elements-1 h6{background:linear-gradient(red,blue);}");
        assertGroup(
                "{\"heading\":{\"typography\":{\"fontSize\":\"3em\"}},\"h3\":{\"color\":{\"text\":\"#123\"}}}",
                true,
                ".wp-elements-1 h1, .wp-elements-1 h2, .wp-elements-1 h3, .wp-elements-1 h4, .wp-elements-1 h5, "
                        + ".wp-elements-1 h6{font-size:3em;}.wp-elements-1 h3{color:#123;}");
        // php: button, link, link hover, heading
        assertGroup(
                "{\"link\":{\":hover\":{\"color\":{\"text\":\"#f00\"}},\"color\":{\"text\":\"#00f\"}},"
                        + "\"button\":{\"color\":{\"text\":\"#0f0\"}},\"heading\":{\"color\":{\"text\":\"#00f\"}}}",
                true,
                ".wp-elements-1 .wp-element-button, .wp-elements-1 .wp-block-button__link{color:#0f0;}"
                        + ".wp-elements-1 a:where(:not(.wp-element-button)){color:#00f;}"
                        + ".wp-elements-1 a:where(:not(.wp-element-button)):hover{color:#f00;}"
                        + ".wp-elements-1 h1, .wp-elements-1 h2, .wp-elements-1 h3, .wp-elements-1 h4, .wp-elements-1 h5, "
                        + ".wp-elements-1 h6{color:#00f;}");
        // php: a hover that is text or empty stores nothing; a hover without colour is stored once the link triggers
        String link = ".wp-elements-1 a:where(:not(.wp-element-button)){color:#00f;}";
        assertGroup("{\"link\":{\":hover\":\"x\",\"color\":{\"text\":\"#00f\"}}}", true, link);
        assertGroup("{\"link\":{\":hover\":{},\"color\":{\"text\":\"#00f\"}}}", true, link);
        assertGroup(
                "{\"link\":{\":hover\":{\"typography\":{\"fontWeight\":\"700\"}},\"color\":{\"text\":\"#00f\"}}}",
                true,
                link + ".wp-elements-1 a:where(:not(.wp-element-button)):hover{font-weight:700;}");
        // php: the safe-CSS filter cuts a value at its ";"; a preset becomes its custom property
        assertGroup(
                "{\"link\":{\"color\":{\"text\":\"red;}body{x\"}}}",
                true,
                ".wp-elements-1 a:where(:not(.wp-element-button)){color:red;}");
        assertGroup(
                "{\"link\":{\"color\":{\"text\":\"var:preset|color|x\"}}}",
                true,
                ".wp-elements-1 a:where(:not(.wp-element-button)){color:var(--wp--preset--color--x);}");
        // php: h2 0, h3 "" and h5 [1] are not stored; the text h4 is given to the engine, which stores nothing
        assertGroup(
                "{\"h1\":{\"color\":{\"text\":\"red\"}},\"h2\":0,\"h3\":\"\",\"h4\":\"x\",\"h5\":[1]}",
                true,
                ".wp-elements-1 h1{color:red;}");
    }

    @Test
    void skippedGroupsAreLeftOut() {
        // php: qw/elskip skips the link colour: the button still triggers and is stored, a hover link alone does not
        SupportsPipelines.Page page = SupportsPipelines.page(
                THEME,
                "<!-- wp:qw/elskip {\"style\":{\"elements\":{\"link\":{\"color\":{\"text\":\"#f00\"}},"
                        + "\"button\":{\"color\":{\"text\":\"#0f0\"}}}}} --><div>x</div><!-- /wp:qw/elskip -->");
        assertThat(page.html()).isEqualTo("<div class=\"wp-elements-1\">x</div>");
        assertThat(page.css())
                .isEqualTo(".wp-elements-1 .wp-element-button, .wp-elements-1 .wp-block-button__link{color:#0f0;}");
        page = SupportsPipelines.page(
                THEME,
                "<!-- wp:qw/elskip {\"style\":{\"elements\":{\"link\":{\":hover\":{\"color\":{\"text\":\"#f00\"}}}}}} -->"
                        + "<div>x</div><!-- /wp:qw/elskip -->");
        assertThat(page.html()).isEqualTo("<div>x</div>");
        assertThat(page.css()).isEmpty();
    }

    @Test
    void contentWithoutATagKeepsTheStoredRule() {
        // php: the class is not placed, the rule is stored, and a style that is not an object gives nothing
        SupportsPipelines.Page page = SupportsPipelines.page(
                THEME,
                "<!-- wp:paragraph {\"style\":{\"elements\":{\"link\":{\"color\":{\"text\":\"#f00\"}}}}} -->text"
                        + "<!-- /wp:paragraph -->");
        assertThat(page.html()).isEqualTo("text");
        assertThat(page.css()).isEqualTo(".wp-elements-1 a:where(:not(.wp-element-button)){color:#f00;}");
        assertThat(SupportsPipelines.page(
                                THEME, "<!-- wp:paragraph {\"style\":\"x\"} --><p>a</p><!-- /wp:paragraph -->")
                        .html())
                .isEqualTo("<p class=\"wp-block-paragraph\">a</p>");
    }

    private static String paragraph(String className) {
        try {
            return SupportsPipelines.page(
                            THEME,
                            "<!-- wp:paragraph {\"className\":" + JSON.writeValueAsString(className)
                                    + "} --><p>a</p><!-- /wp:paragraph -->")
                    .html();
        } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    @Test
    void theClassTokenIsTheFirstStartingWithThePrefix() {
        String none = "<p class=\"wp-block-paragraph\">a</p>";
        // php: classes split on space, tab, line feed, carriage return and form feed, not on the vertical tab, NUL or
        // a no-break space; the first class starting with the prefix wins, exactly as written
        for (String sep : new String[] {"\f", "\t", "\r", "\n", "  "}) {
            assertThat(paragraph("a" + sep + "wp-elements-1"))
                    .isEqualTo("<p class=\"wp-elements-1 wp-block-paragraph\">a</p>");
        }
        for (String sep : new String[] {"\u000b", "\u0000", " ", ","}) {
            assertThat(paragraph("a" + sep + "wp-elements-1"))
                    .as("U+%04X", (int) sep.charAt(0))
                    .isEqualTo(none);
        }
        assertThat(paragraph("wp-elements-1 wp-elements-2"))
                .isEqualTo("<p class=\"wp-elements-1 wp-block-paragraph\">a</p>");
        assertThat(paragraph("Wp-elements-1")).isEqualTo(none);
        assertThat(paragraph(" wp-elements-x")).isEqualTo("<p class=\"wp-elements-x wp-block-paragraph\">a</p>");
        assertThat(paragraph("xwp-elements-abc\twp-elements-2"))
                .isEqualTo("<p class=\"wp-elements-2 wp-block-paragraph\">a</p>");
        assertThat(paragraph("wp-elements-")).isEqualTo("<p class=\"wp-elements- wp-block-paragraph\">a</p>");
        // php: an unregistered block gets the token too
        assertThat(SupportsPipelines.page(
                                THEME,
                                "<!-- wp:qw/nope {\"className\":\"x wp-elements-abc\"} --><div>a</div><!-- /wp:qw/nope -->")
                        .html())
                .isEqualTo("<div class=\"wp-elements-abc\">a</div>");
    }
}
