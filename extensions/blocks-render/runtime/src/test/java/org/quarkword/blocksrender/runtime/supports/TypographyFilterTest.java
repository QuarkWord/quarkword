package org.quarkword.blocksrender.runtime.supports;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.quarkword.blocksrender.runtime.ScopeAccess;
import org.quarkword.blocksrender.runtime.SupportsPipelines;
import org.quarkword.core.SiteId;

/**
 * BS16 through the theme pipelines: the reader items BS-G13 ({@code classic}), BS-G137–BS-G145 ({@code block}),
 * BS-G255 ({@code fluid2}) and BS-G270 ({@code fluidwide}), and the shapes recorded with php through the parity
 * driver's {@code supports_render} on theme {@code block}.
 */
class TypographyFilterTest {

    private static final String CLAMP_2REM = "clamp(1.25rem, 1.25rem + ((1vw - 0.2rem) * 1.364), 2rem)";

    private static String render(String theme, String markup) {
        return SupportsPipelines.doBlocks(theme, markup);
    }

    private static String paragraph(String attributes, String html) {
        return "<!-- wp:paragraph " + attributes + " -->" + html + "<!-- /wp:paragraph -->";
    }

    @Test
    void classicThemeKeepsTheSize() {
        // BS-G13
        assertThat(render(
                        "classic",
                        paragraph(
                                "{\"style\":{\"typography\":{\"fontSize\":\"48px\"}}}",
                                "<p style=\"font-size:48px\">Big</p>")))
                .isEqualTo("<p class=\"wp-block-paragraph\" style=\"font-size:48px\">Big</p>");
    }

    @Test
    void readerItemsOnFluidThemes() {
        // BS-G137
        assertThat(render(
                        "block",
                        paragraph(
                                "{\"style\":{\"typography\":{\"fontSize\":\"48px\"}}}",
                                "<p style=\"font-size:48px\">Big</p>")))
                .isEqualTo(
                        "<p class=\"wp-block-paragraph\" style=\"font-size:clamp(27.894px, 1.743rem + ((1vw - 3.2px) * 2.285), 48px);\">Big</p>");
        // BS-G138
        assertThat(
                        render(
                                "block",
                                "<!-- wp:heading {\"style\":{\"typography\":{\"fontSize\":\"3rem\",\"lineHeight\":\"1.2\"}}} --><h2 class=\"wp-block-heading\" style=\"font-size:3rem;line-height:1.2\">T</h2><!-- /wp:heading -->"))
                .isEqualTo(
                        "<h2 class=\"wp-block-heading\" style=\"font-size:clamp(1.743rem, 1.743rem + ((1vw - 0.2rem) * 2.285), 3rem);line-height:1.2\">T</h2>");
        // BS-G139
        assertThat(render(
                        "block",
                        paragraph(
                                "{\"style\":{\"typography\":{\"fontSize\":\"14px\"}}}",
                                "<p style=\"font-size:14px\">s</p>")))
                .isEqualTo("<p class=\"wp-block-paragraph\" style=\"font-size:14px\">s</p>");
        // BS-G140
        assertThat(render(
                        "block",
                        paragraph(
                                "{\"style\":{\"typography\":{\"fontSize\":\"2rem\"}}}",
                                "<p style=\"color:red;font-size: 2rem ;\">x</p>")))
                .isEqualTo("<p class=\"wp-block-paragraph\" style=\"color:red;font-size:" + CLAMP_2REM + ";\">x</p>");
        // BS-G141
        assertThat(render(
                        "block",
                        paragraph(
                                "{\"style\":{\"typography\":{\"fontSize\":\"2rem\"}}}",
                                "<p>font-size:2rem in text</p>")))
                .isEqualTo("<p class=\"wp-block-paragraph\">font-size:" + CLAMP_2REM + ";in text</p>");
        // BS-G142
        assertThat(render("block", paragraph("{\"fontSize\":\"huge\"}", "<p class=\"has-huge-font-size\">x</p>")))
                .isEqualTo("<p class=\"has-huge-font-size wp-block-paragraph\">x</p>");
        // BS-G144: a number matches its PHP text and leaves the unit behind
        assertThat(render(
                        "block",
                        paragraph(
                                "{\"style\":{\"typography\":{\"fontSize\":32}}}", "<p style=\"font-size:32px\">n</p>")))
                .isEqualTo(
                        "<p class=\"wp-block-paragraph\" style=\"font-size:clamp(20px, 1.25rem + ((1vw - 3.2px) * 1.364), 32px);px\">n</p>");
        // BS-G145
        assertThat(render(
                        "block",
                        paragraph(
                                "{\"style\":{\"typography\":{\"fontSize\":\"clamp(1rem, 2vw, 3rem)\"}}}",
                                "<p style=\"font-size:clamp(1rem, 2vw, 3rem)\">c</p>")))
                .isEqualTo("<p class=\"wp-block-paragraph\" style=\"font-size:clamp(1rem, 2vw, 3rem)\">c</p>");
        String heading40 =
                "<!-- wp:heading {\"style\":{\"typography\":{\"fontSize\":\"40px\"}}} --><h2 class=\"wp-block-heading\" style=\"font-size:40px\">T</h2><!-- /wp:heading -->";
        // BS-G255
        assertThat(render("fluid2", heading40))
                .isEqualTo(
                        "<h2 class=\"wp-block-heading\" style=\"font-size:clamp(24.034px, 1.502rem + ((1vw - 7.68px) * 3.696), 40px);\">T</h2>");
        // BS-G270
        assertThat(render("fluidwide", heading40))
                .isEqualTo(
                        "<h2 class=\"wp-block-heading\" style=\"font-size:clamp(24.034px, 1.502rem + ((1vw - 3.2px) * 1.663), 40px);\">T</h2>");
    }

    /** BS-G143: fitText puts the directives on the first tag, enqueues the module and skips the rewrite. */
    @Test
    void fitText() {
        String markup = paragraph(
                "{\"fitText\":true,\"style\":{\"typography\":{\"fontSize\":\"48px\"}}}",
                "<p style=\"font-size:48px\">Fit</p>");
        List<String> modules = ScopeAccess.run(() -> {
            assertThat(SupportsPipelines.pipeline("block").doBlocks(markup, () -> SiteId.of(1)))
                    .isEqualTo(
                            "<p class=\"wp-block-paragraph\" data-wp-context---core-fit-text=\"core/fit-text::{&quot;fontSize&quot;:&quot;&quot;}\" data-wp-init---core-fit-text=\"core/fit-text::callbacks.init\" data-wp-interactive data-wp-style--font-size=\"core/fit-text::context.fontSize\" style=\"font-size:48px\">Fit</p>");
            return ScopeAccess.current().assets().scriptModules();
        });
        assertThat(modules).containsExactly(TypographyFilter.FIT_TEXT_MODULE);
        // an existing data-wp-interactive (with a value) is kept; the others are overwritten in place
        assertThat(render(
                        "block",
                        paragraph(
                                "{\"fitText\":1}",
                                "<p data-wp-interactive=\"x\" data-wp-style--font-size=\"y\">x</p>")))
                .isEqualTo(
                        "<p class=\"wp-block-paragraph\" data-wp-context---core-fit-text=\"core/fit-text::{&quot;fontSize&quot;:&quot;&quot;}\" data-wp-init---core-fit-text=\"core/fit-text::callbacks.init\" data-wp-interactive=\"x\" data-wp-style--font-size=\"core/fit-text::context.fontSize\">x</p>");
        // "0" is not truthy: the rewrite runs
        assertThat(render(
                        "block",
                        paragraph(
                                "{\"fitText\":\"0\",\"style\":{\"typography\":{\"fontSize\":\"48px\"}}}",
                                "<p style=\"font-size:48px\">x</p>")))
                .isEqualTo(
                        "<p class=\"wp-block-paragraph\" style=\"font-size:clamp(27.894px, 1.743rem + ((1vw - 3.2px) * 2.285), 48px);\">x</p>");
        // no tag, no content, a closer first
        assertThat(render(
                        "block",
                        paragraph(
                                "{\"fitText\":true,\"style\":{\"typography\":{\"fontSize\":\"48px\"}}}", "just text")))
                .isEqualTo("just text");
        assertThat(render("block", paragraph("{\"fitText\":true}", ""))).isEmpty();
        assertThat(render("block", paragraph("{\"fitText\":true}", "</p><p>x</p>")))
                .isEqualTo(
                        "</p><p class=\"wp-block-paragraph\" data-wp-context---core-fit-text=\"core/fit-text::{&quot;fontSize&quot;:&quot;&quot;}\" data-wp-init---core-fit-text=\"core/fit-text::callbacks.init\" data-wp-interactive data-wp-style--font-size=\"core/fit-text::context.fontSize\">x</p>");
        // a dynamic block: the directives come before the wrapper's class
        assertThat(render("block", "<!-- wp:qw/dyn {\"fitText\":true} /-->"))
                .isEqualTo(
                        "<div data-wp-context---core-fit-text=\"core/fit-text::{&quot;fontSize&quot;:&quot;&quot;}\" data-wp-init---core-fit-text=\"core/fit-text::callbacks.init\" data-wp-interactive data-wp-style--font-size=\"core/fit-text::context.fontSize\" class=\"wp-block-qw-dyn\"></div>");
    }

    /** A data-wp-interactive whose value PHP reads as false becomes the bare attribute; others stay (php answers). */
    @Test
    void fitTextInteractiveValues() {
        String directives = "data-wp-context---core-fit-text=\"core/fit-text::{&quot;fontSize&quot;:&quot;&quot;}\""
                + " data-wp-init---core-fit-text=\"core/fit-text::callbacks.init\""
                + " data-wp-style--font-size=\"core/fit-text::context.fontSize\"";
        String[][] cases = {
            {"data-wp-interactive=\"\"", "data-wp-interactive"},
            {"data-wp-interactive=\"0\"", "data-wp-interactive"},
            {"DATA-WP-INTERACTIVE=\"0\"", "data-wp-interactive"},
            {"data-wp-interactive=\"0\" data-wp-interactive=\"x\"", "data-wp-interactive data-wp-interactive=\"x\""},
            {"data-wp-interactive=\"x\"", "data-wp-interactive=\"x\""},
            {"data-wp-interactive", "data-wp-interactive"},
        };
        for (String[] c : cases) {
            assertThat(render("block", paragraph("{\"fitText\":true}", "<p " + c[0] + ">t</p>")))
                    .as(c[0])
                    .isEqualTo("<p class=\"wp-block-paragraph\" " + directives + " " + c[1] + ">t</p>");
        }
    }

    /** A custom size with one trailing line feed is fluid, so its declaration is rewritten (php answers). */
    @Test
    void trailingLineFeedSize() {
        assertThat(render(
                        "block",
                        paragraph(
                                "{\"style\":{\"typography\":{\"fontSize\":\"1rem\\n\"}}}",
                                "<p style=\"font-size:\t1rem\n\n;\">x</p>")))
                .isEqualTo(
                        "<p class=\"wp-block-paragraph\" style=\"font-size:clamp(0.875rem, 0.875rem + ((1vw - 0.2rem) * 0.227), 1rem);\">x</p>");
        assertThat(render(
                        "block",
                        paragraph(
                                "{\"style\":{\"typography\":{\"fontSize\":\"124px\\n\"}}}",
                                "<p style=\"font-size:124px\n\">x</p>")))
                .isEqualTo(
                        "<p class=\"wp-block-paragraph\" style=\"font-size:clamp(59.326px, 3.708rem + ((1vw - 3.2px) * 7.349), 124px);\">x</p>");
    }

    /** Hazard 4: the filter runs for any block, registered with no typography support or not registered at all. */
    @Test
    void filterRunsWithoutTypographySupport() {
        String expected = "<div style=\"font-size:" + CLAMP_2REM + ";\">u</div>";
        assertThat(
                        render(
                                "block",
                                "<!-- wp:qw/unregistered-x {\"style\":{\"typography\":{\"fontSize\":\"2rem\"}}} --><div style=\"font-size:2rem\">u</div><!-- /wp:qw/unregistered-x -->"))
                .isEqualTo(expected);
        assertThat(
                        render(
                                "block",
                                "<!-- wp:qw/static {\"style\":{\"typography\":{\"fontSize\":\"2rem\"}}} --><div style=\"font-size:2rem\">u</div><!-- /wp:qw/static -->"))
                .isEqualTo(expected);
    }

    /** The pattern's white space, case, first-match and replacement details, as php answered them. */
    @Test
    void patternDetails() {
        String size2 = "{\"style\":{\"typography\":{\"fontSize\":\"2rem\"}}}";
        // PCRE white space around the colon and the value, all normalised away
        assertThat(render("block", paragraph(size2, "<p style=\"color:red;font-size\t:\n2rem\u000b\f;\">x</p>")))
                .isEqualTo("<p class=\"wp-block-paragraph\" style=\"color:red;font-size:" + CLAMP_2REM + ";\">x</p>");
        assertThat(render("block", paragraph(size2, "<p style=\"font-size: 2rem  \">x</p>")))
                .isEqualTo("<p class=\"wp-block-paragraph\" style=\"font-size:" + CLAMP_2REM + ";\">x</p>");
        // case-sensitive
        assertThat(render("block", paragraph(size2, "<p style=\"FONT-SIZE:2rem\">x</p>")))
                .isEqualTo("<p class=\"wp-block-paragraph\" style=\"FONT-SIZE:2rem\">x</p>");
        // an earlier declaration with another value does not match; the later one does
        assertThat(render("block", paragraph(size2, "<p style=\"font-size:3rem;font-size:2rem\">x</p>")))
                .isEqualTo(
                        "<p class=\"wp-block-paragraph\" style=\"font-size:3rem;font-size:" + CLAMP_2REM + ";\">x</p>");
        // replacement text is literal
        assertThat(render("block", paragraph(size2, "<p style=\"font-size:2rem;\">$1 \\\\0</p>")))
                .isEqualTo("<p class=\"wp-block-paragraph\" style=\"font-size:" + CLAMP_2REM + ";\">$1 \\\\0</p>");
        // floats print as PHP's string cast; a numeric string gets px in the fluid value only
        assertThat(render(
                        "block",
                        paragraph(
                                "{\"style\":{\"typography\":{\"fontSize\":32.0}}}",
                                "<p style=\"font-size:32px\">n</p>")))
                .isEqualTo(
                        "<p class=\"wp-block-paragraph\" style=\"font-size:clamp(20px, 1.25rem + ((1vw - 3.2px) * 1.364), 32px);px\">n</p>");
        assertThat(render(
                        "block",
                        paragraph(
                                "{\"style\":{\"typography\":{\"fontSize\":32.5}}}",
                                "<p style=\"font-size:32.5px\">n</p>")))
                .isEqualTo(
                        "<p class=\"wp-block-paragraph\" style=\"font-size:clamp(20.258px, 1.266rem + ((1vw - 3.2px) * 1.391), 32.5px);px\">n</p>");
        assertThat(render(
                        "block",
                        paragraph(
                                "{\"style\":{\"typography\":{\"fontSize\":\"18\"}}}",
                                "<p style=\"font-size:18px\">n</p>")))
                .isEqualTo(
                        "<p class=\"wp-block-paragraph\" style=\"font-size:clamp(14px, 0.875rem + ((1vw - 3.2px) * 0.455), 18px);px\">n</p>");
        // not a string or a number: untouched
        assertThat(render(
                        "block",
                        paragraph(
                                "{\"style\":{\"typography\":{\"fontSize\":[\"2rem\"]}}}",
                                "<p style=\"font-size:2rem\">n</p>")))
                .isEqualTo("<p class=\"wp-block-paragraph\" style=\"font-size:2rem\">n</p>");
        assertThat(render(
                        "block",
                        paragraph(
                                "{\"style\":{\"typography\":{\"fontSize\":true}}}", "<p style=\"font-size:1\">n</p>")))
                .isEqualTo("<p class=\"wp-block-paragraph\" style=\"font-size:1\">n</p>");
        // an unparsable size stays; an empty block stays empty
        assertThat(render(
                        "block",
                        paragraph(
                                "{\"style\":{\"typography\":{\"fontSize\":\"2rem\\u003c\"}}}",
                                "<p style=\"font-size:2rem&lt;\">n</p>")))
                .isEqualTo("<p class=\"wp-block-paragraph\" style=\"font-size:2rem&lt;\">n</p>");
        assertThat(render("block", paragraph(size2, ""))).isEmpty();
    }

    @Test
    void rewriteFirstDirectly() {
        assertThat(FontSizeRewrite.rewriteFirst("a font-size :  1px ; b", "1px", "x\"y"))
                .isEqualTo("a font-size:x&quot;y; b");
        assertThat(FontSizeRewrite.rewriteFirst("font-size:1pxfont-size:1px", "1px", "z"))
                .isEqualTo("font-size:z;font-size:1px");
        assertThat(FontSizeRewrite.rewriteFirst("font-size", "1px", "z")).isEqualTo("font-size");
        assertThat(FontSizeRewrite.rewriteFirst("font-sizefont-size:1px", "1px", "z"))
                .isEqualTo("font-sizefont-size:z;");
        // a custom value with leading white space is found by giving back the greedy white space
        assertThat(FontSizeRewrite.rewriteFirst("font-size:   1px", " 1px", "z"))
                .isEqualTo("font-size:z;");
    }
}
