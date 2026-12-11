package org.quarkword.coreblocks.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.blocks.BlockRendering;
import org.quarkword.coreblocks.deployment.CoreRenders.Rendered;

/**
 * The button block, each render a request of its own, on the module's default global settings (a classic theme). The
 * values are WordPress 7.1.3's for the same markup with {@code do_blocks}; the button reads only its own
 * {@code dimensionSizes} setting, which holds the same four default presets on the classic theme and on the block
 * theme with top-level dimension presets the widths were also run on, so both give these values.
 */
class ButtonTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = CoreBlocksApp.with(ButtonTest.class, CoreRenders.class);

    static final String LINK = "<a class=\"wp-block-button__link wp-element-button\">Go</a>";

    @Inject
    BlockRendering rendering;

    private Rendered render(String markup) {
        return CoreRenders.doBlocks(rendering, markup, Optional.empty());
    }

    private String html(String markup) {
        return render(markup).html();
    }

    /** A button block around {@code inner}, with {@code attributes} (JSON, or empty) and a saved style (or none). */
    static String button(String attributes, String inner, String style) {
        String attrs = attributes.isEmpty() ? "" : " " + attributes;
        String styled = style.isEmpty() ? "" : " style=\"" + style + "\"";
        return "<!-- wp:button" + attrs + " --><div class=\"wp-block-button\"" + styled + ">" + inner
                + "</div><!-- /wp:button -->";
    }

    /** The attributes of a saved {@code style.dimensions.width}, given as JSON. */
    static String width(String json) {
        return "{\"style\":{\"dimensions\":{\"width\":" + json + "}}}";
    }

    /** A button with the saved width (JSON) and the saved style {@code margin:0}, as the widths were run. */
    private String widthHtml(String json) {
        return html(button(width(json), LINK, "margin:0"));
    }

    @Test
    void emptyButtonsRenderNothing() {
        Rendered plain = render(button("", LINK, ""));
        assertThat(plain.html()).isEqualTo("<div class=\"wp-block-button\">" + LINK + "</div>");
        assertThat(plain.styles()).containsExactly("wp-block-button");

        Map<String, String> cases = new LinkedHashMap<>();
        cases.put("empty link", button("", "<a class=\"wp-block-button__link wp-element-button\"></a>", ""));
        cases.put("link with a comment only", button("", "<a class=\"wp-block-button__link\"><!-- x --></a>", ""));
        cases.put("no link or button element", button("", "<span>Go</span>", ""));
        cases.put("void", "<!-- wp:button /-->");
        cases.put("a link inside a link", button("", "<a><a>x</a></a>", ""));
        cases.put("an empty button element", button("", "<button></button>", ""));
        cases.put("a bogus comment", button("", "<a><!x></a>", ""));
        cases.put("a CDATA look-alike comment", button("", "<a><![CDATA[x]]></a>", ""));
        cases.put("an upper-case closer", button("", "<a></A>", ""));
        cases.put("the link inside a span", button("", "<span><a></a></span>x", ""));
        cases.forEach((label, markup) -> {
            Rendered empty = render(markup);
            assertThat(empty.html()).as(label).isEmpty();
        });
        // an empty render dequeues the block's style, as WordPress does for empty output
        assertThat(render("<!-- wp:button /-->").styles()).isEmpty();

        // a space, an image, a funky comment, a processing instruction and a closer of another name keep the content
        for (String inner : List.of(
                "<a class=\"wp-block-button__link\"> </a>",
                "<a class=\"wp-block-button__link\"><img src=\"x\"></a>",
                "<a></3></a>",
                "<a><?x></a>",
                "<a></b></a>",
                "<a/>x",
                "<a>text")) {
            assertThat(html(button("", inner, "")))
                    .as(inner)
                    .isEqualTo("<div class=\"wp-block-button\">" + inner + "</div>");
        }
        // a button element is kept
        String element = "<button type=\"button\" class=\"wp-block-button__link wp-element-button\">Go</button>";
        assertThat(html(button("{\"tagName\":\"button\"}", element, "")))
                .isEqualTo("<div class=\"wp-block-button\">" + element + "</div>");
        // content without any tag comes back as saved
        assertThat(html("<!-- wp:button -->Go<!-- /wp:button -->")).isEqualTo("Go");
        assertThat(html("<!-- wp:button --><!-- x --><!-- /wp:button -->")).isEqualTo("<!-- x -->");
    }

    @Test
    void percentWidths() {
        String fifty = "<div class=\"wp-block-button has-custom-width wp-block-button__width"
                + " wp-block-button__width-50\" style=\"--wp--block-button--width: 50; margin:0\">" + LINK + "</div>";
        assertThat(widthHtml("\"50%\"")).isEqualTo(fifty);
        assertThat(widthHtml("\"33.3%\""))
                .isEqualTo("<div class=\"wp-block-button has-custom-width wp-block-button__width\""
                        + " style=\"--wp--block-button--width: 33.3; margin:0\">" + LINK + "</div>");
        assertThat(widthHtml("\"100%\""))
                .isEqualTo("<div class=\"wp-block-button has-custom-width wp-block-button__width"
                        + " wp-block-button__width-100\" style=\"--wp--block-button--width: 100; margin:0\">" + LINK
                        + "</div>");
        // the number PHP reads from the text before the %, printed as PHP prints a float
        Map<String, String> numbers = new LinkedHashMap<>();
        numbers.put("\"abc%\"", "0");
        numbers.put("\"50.0%\"", "50");
        numbers.put("\"050%\"", "50");
        numbers.put("\"1e2%\"", "100");
        numbers.put("\" 50%\"", "50");
        numbers.put("\"25 %\"", "25");
        numbers.put("\"-0%\"", "-0");
        numbers.put("\"1e400%\"", "INF");
        numbers.put("\"%\"", "0");
        numbers.forEach((json, number) -> assertThat(widthHtml(json))
                .as(json)
                .isEqualTo("<div class=\"wp-block-button has-custom-width wp-block-button__width\""
                        + " style=\"--wp--block-button--width: " + number + "; margin:0\">" + LINK + "</div>"));
    }

    @Test
    void lengthAndPresetWidths() {
        Map<String, String> widths = new LinkedHashMap<>();
        widths.put("\"200px\"", "width: 200px");
        widths.put("\"var:preset|dimension|half-ish\"", "width: var(--wp--preset--dimension--half-ish)");
        widths.put("\"var:preset|dimension|wideBox\"", "width: var(--wp--preset--dimension--wide-box)");
        widths.put("\"var:preset|dimension|nope\"", "width: var(--wp--preset--dimension--nope)");
        widths.put("\"var:preset|dimension|a;b:c\"", "width: var(--wp--preset--dimension--a-b-c)");
        widths.put("\"var:preset|dimension|x|y\"", "width: var(--wp--preset--dimension--x-y)");
        widths.put("\"var:preset|spacing|50\"", "width: var:preset|spacing|50");
        widths.put("50", "width: 50");
        widths.put("50.5", "width: 50.5");
        widths.put("true", "width: 1");
        widths.put("\"calc(1px + 2px)\"", "width: calc(1px + 2px)");
        widths.put("\"1px !important\"", "width: 1px !important");
        widths.put("\"\\\"><x\"", "width: &quot;&gt;&lt;x");
        widths.forEach((json, declaration) -> assertThat(widthHtml(json))
                .as(json)
                .isEqualTo("<div class=\"wp-block-button has-custom-width\" style=\"" + declaration + "; margin:0\">"
                        + LINK + "</div>"));

        // a falsy width writes nothing
        for (String json : List.of("\"0\"", "\"\"", "0", "false", "null", "[]", "{}")) {
            assertThat(widthHtml(json))
                    .as(json)
                    .isEqualTo("<div class=\"wp-block-button\" style=\"margin:0\">" + LINK + "</div>");
        }

        // the button's own default preset 50 is 50%, so it takes the percentage path
        assertThat(widthHtml("\"var:preset|dimension|50\""))
                .isEqualTo("<div class=\"wp-block-button has-custom-width wp-block-button__width"
                        + " wp-block-button__width-50\" style=\"--wp--block-button--width: 50; margin:0\">" + LINK
                        + "</div>");
        // an unknown preset ending in % takes it too, with the number 0
        assertThat(widthHtml("\"var:preset|dimension|x%\""))
                .isEqualTo("<div class=\"wp-block-button has-custom-width wp-block-button__width\""
                        + " style=\"--wp--block-button--width: 0; margin:0\">" + LINK + "</div>");

        // without a saved style the new attribute comes first, as the tag processor adds it
        assertThat(html(button(width("\"var:preset|dimension|half-ish\""), LINK, "")))
                .isEqualTo("<div style=\"width: var(--wp--preset--dimension--half-ish);\" class=\"wp-block-button"
                        + " has-custom-width\">" + LINK + "</div>");
    }

    @Test
    void theDeclarationGoesBeforeTheSavedStyle() {
        String inner = "<a class=\"wp-block-button__link\">Go</a>";
        Map<String, String> styles = new LinkedHashMap<>();
        styles.put(" style=\"\"", "width: 200px;");
        styles.put(" style", "width: 200px;");
        styles.put(" style=\"0\"", "width: 200px;");
        styles.put(" style=\"  \"", "width: 200px;   ");
        styles.put(" style=\"00\"", "width: 200px; 00");
        styles.put(" style=\"a:b;\"", "width: 200px; a:b;");
        styles.put(" STYLE=\"x:y\"", "width: 200px; x:y");
        styles.forEach((saved, written) -> assertThat(html("<!-- wp:button " + width("\"200px\"")
                        + " --><div class=\"wp-block-button\"" + saved + ">" + inner + "</div><!-- /wp:button -->"))
                .as(saved)
                .isEqualTo("<div class=\"wp-block-button has-custom-width\" style=\"" + written + "\">" + inner
                        + "</div>"));
        // a second style attribute is left alone
        assertThat(html("<!-- wp:button " + width("\"50%\"") + " --><div class=\"wp-block-button\" style=\"x\""
                        + " style=\"y\">" + inner + "</div><!-- /wp:button -->"))
                .isEqualTo("<div class=\"wp-block-button has-custom-width wp-block-button__width"
                        + " wp-block-button__width-50\" style=\"--wp--block-button--width: 50; x\" style=\"y\">"
                        + inner + "</div>");
        // the first tag with the class takes the width, whatever its name
        assertThat(html("<!-- wp:button " + width("\"200px\"") + " --><p class=\"wp-block-button\">x</p>"
                        + "<div class=\"wp-block-button\">" + inner + "</div><!-- /wp:button -->"))
                .isEqualTo("<p style=\"width: 200px;\" class=\"wp-block-button has-custom-width\">x</p>"
                        + "<div class=\"wp-block-button\">" + inner + "</div>");
        assertThat(html("<!-- wp:button " + width("\"200px\"") + " --><div class=\"x\"><a class=\"wp-block-button\">"
                        + "Go</a></div><!-- /wp:button -->"))
                .isEqualTo("<div class=\"x\"><a style=\"width: 200px;\" class=\"wp-block-button has-custom-width\">"
                        + "Go</a></div>");
    }

    /** Where WordPress writes the saved width raw and the value adds a declaration, the whole width is left out. */
    @Test
    void widthWithAnInjectedDeclarationIsDropped() {
        String none = "<div class=\"wp-block-button\" style=\"margin:0\">" + LINK + "</div>";
        for (String json : List.of(
                "\"1px;color:red\"",
                "\"1px;background:url(//x)\"",
                "\"50px;color:red\"",
                "\"\\\"a\\n;color:red\"",
                "\"1px);color:red\"",
                "\"1px}a{b:c\"",
                "\"url(x)\"",
                "\"expression(x)\"",
                "\"1px/*x*/\"",
                "\"a\\\\b\"",
                "\"1px\\\\;color:red\"",
                // safecss ends a declaration at every ';', inside quotes too: a quoted ';' counts as one
                "\"1\\\";background:url(x)\"",
                "\"\\\"a;b\\\"\"",
                "\"'1;2'\"",
                // WordPress writes this one whole (width: 'a;b'), safecss keeping both parts: left out all the same
                "\"'a;b'\"")) {
            assertThat(widthHtml(json)).as(json).isEqualTo(none);
        }
        // a value that does not end in % is written raw by WordPress, though it starts as a percentage
        assertThat(widthHtml("\"50%;color:red\"")).isEqualTo(none);
    }

    /** WordPress stops the page with a type error here; QuarkWord renders the button as if no width were saved. */
    @Test
    void widthArrayCountsAsAbsent() {
        String plain = "<div class=\"wp-block-button\">" + LINK + "</div>";
        assertThat(html(button(width("[\"1px\"]"), LINK, ""))).isEqualTo(plain);
        assertThat(html(button(width("{\"x\":1}"), LINK, ""))).isEqualTo(plain);
        // a style or dimensions that is not an object holds no width
        assertThat(html(button("{\"style\":{\"dimensions\":\"x\"}}", LINK, ""))).isEqualTo(plain);
        assertThat(html(button("{\"style\":\"x\"}", LINK, ""))).isEqualTo(plain);
    }

    @Test
    void noButtonClassLeavesTheMarkup() {
        assertThat(html("<!-- wp:button " + width("\"50%\"")
                        + " --><div class=\"x\"><a class=\"wp-block-button__link\">"
                        + "Go</a></div><!-- /wp:button -->"))
                .isEqualTo("<div class=\"x\"><a class=\"wp-block-button__link\">Go</a></div>");
        // class names are compared exactly
        assertThat(html("<!-- wp:button " + width("\"200px\"") + " --><div class=\"WP-BLOCK-BUTTON\">" + LINK
                        + "</div><!-- /wp:button -->"))
                .isEqualTo("<div class=\"WP-BLOCK-BUTTON\">" + LINK + "</div>");
    }

    @Test
    void legacyWidthMarkupIsKept() {
        String saved = "<div class=\"wp-block-button has-custom-width wp-block-button__width-50\">" + LINK + "</div>";
        assertThat(html("<!-- wp:button {\"width\":50} -->" + saved + "<!-- /wp:button -->"))
                .isEqualTo(saved);
    }
}
