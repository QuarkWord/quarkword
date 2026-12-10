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
 * The icon block, each render a request of its own. The values are WordPress 7.1.3's for the same markup with
 * {@code do_blocks} on a classic theme, each in a fresh process.
 */
class IconTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = CoreBlocksApp.with(IconTest.class, CoreRenders.class);

    /** The arrow-left icon's SVG after its opening tag's name, as WordPress's icon registry holds it. */
    static final String ARROW_LEFT_REST = " xmlns=\"http://www.w3.org/2000/svg\" viewbox=\"0 0 24 24\">\n\t<path"
            + " d=\"M20 11.2H6.8l3.7-3.7-1-1L3.9 12l5.6 5.5 1-1-3.7-3.7H20z\" />\n</svg>\n";

    @Inject
    BlockRendering rendering;

    private Rendered render(String markup) {
        return CoreRenders.doBlocks(rendering, markup, Optional.empty());
    }

    /** A void icon block with {@code attributes}, a JSON object's members after the arrow-left icon's name. */
    static String icon(String attributes) {
        return "<!-- wp:icon {\"icon\":\"core/arrow-left\"" + (attributes.isEmpty() ? "" : "," + attributes) + "} /-->";
    }

    /** The arrow-left icon in a wrapper with {@code wrapper} attributes, its {@code svg} tag with {@code svg}. */
    static String arrowLeft(String wrapper, String svg) {
        return "<div " + wrapper + "><svg " + svg + ARROW_LEFT_REST + "</div>";
    }

    /** {@link #arrowLeft} in the plain wrapper. */
    static String arrowLeft(String svg) {
        return arrowLeft("class=\"wp-block-icon\"", svg);
    }

    static final String HIDDEN = "aria-hidden=\"true\" focusable=\"false\"";

    @Test
    void basicIcon() {
        assertThat(render(icon("")))
                .isEqualTo(new Rendered(
                        "<div class=\"wp-block-icon\"><svg aria-hidden=\"true\" focusable=\"false\""
                                + " xmlns=\"http://www.w3.org/2000/svg\" viewbox=\"0 0 24 24\">\n\t<path d=\"M20"
                                + " 11.2H6.8l3.7-3.7-1-1L3.9 12l5.6 5.5 1-1-3.7-3.7H20z\" />\n</svg>\n</div>",
                        List.of("wp-block-icon"),
                        List.of(),
                        Map.of(),
                        Map.of(),
                        "",
                        List.of()));
        // saved inner markup is not part of the output; markup after the block stays
        assertThat(render("<!-- wp:icon {\"icon\":\"core/arrow-left\"} --><div>saved</div><!-- /wp:icon -->x")
                        .html())
                .isEqualTo(arrowLeft(HIDDEN) + "x");
    }

    @Test
    void unknownEmptyOrUnprefixedRendersNothing() {
        for (String markup : List.of(
                "<!-- wp:icon {\"icon\":\"core/nope\"} /-->",
                "<!-- wp:icon /-->",
                "<!-- wp:icon {\"icon\":\"arrow-left\"} /-->",
                "<!-- wp:icon {\"icon\":\"core/\"} /-->",
                "<!-- wp:icon {\"icon\":\"core/arrow-left \"} /-->",
                "<!-- wp:icon {\"icon\":\"core/Arrow-Left\"} /-->",
                "<!-- wp:icon {\"icon\":\"core/../x\"} /-->",
                "<!-- wp:icon {\"icon\":[\"core/arrow-left\"]} /-->",
                "<!-- wp:icon {\"icon\":5} /-->")) {
            Rendered nothing = render(markup);
            assertThat(nothing.html()).as(markup).isEmpty();
            assertThat(nothing.styles()).as(markup).isEmpty();
        }
    }

    @Test
    void allStylesLabelFlipsRotation() {
        String all = icon("\"textColor\":\"vivid-red\",\"backgroundColor\":\"black\",\"borderColor\":\"white\","
                + "\"flipHorizontal\":true,\"flipVertical\":true,\"rotation\":90,\"ariaLabel\":\"Back \\\"<x>\","
                + "\"style\":{\"border\":{\"radius\":\"4px\",\"width\":\"2px\",\"style\":\"solid\",\"top\":"
                + "{\"color\":\"#f00\",\"width\":\"1px\"}},\"spacing\":{\"padding\":\"var:preset|spacing|20\"},"
                + "\"dimensions\":{\"width\":\"48px\"},\"color\":{\"text\":\"#00f\"}},\"className\":\"extra\"");
        assertThat(render(all).html())
                .isEqualTo(arrowLeft(
                        "class=\"extra wp-block-icon\"",
                        "style=\"color:var(--wp--preset--color--vivid-red);background-color:var(--wp--preset--color"
                                + "--black);border-radius:4px;border-style:solid;border-width:2px;border-top-color:#f00;"
                                + "border-top-width:1px;width:48px;padding:var(--wp--preset--spacing--20); rotate:"
                                + " 90deg;\" aria-label=\"Back &quot;&lt;x&gt;\" class=\"has-text-color"
                                + " has-vivid-red-color has-background has-black-background-color has-border-color"
                                + " has-white-border-color is-flip-horizontal is-flip-vertical\" role=\"img\""));
        // the wrapper keeps its own supports: alignment, anchor and margin; padding goes on the icon
        assertThat(render(icon("\"align\":\"center\",\"anchor\":\"a1\",\"style\":{\"spacing\":{\"margin\":"
                                + "{\"top\":\"3px\"},\"padding\":\"4px\"}}"))
                        .html())
                .isEqualTo(arrowLeft(
                        "style=\"margin-top:3px\" class=\"aligncenter wp-block-icon\" id=\"a1\"",
                        "style=\"padding:4px;\" " + HIDDEN));
        assertThat(render(icon("\"className\":\"a  b wp-block-icon\",\"align\":\"wide\""))
                        .html())
                .isEqualTo(arrowLeft("class=\"alignwide a b wp-block-icon\"", HIDDEN));
    }

    @Test
    void customColoursFloatRotationHostileSlug() {
        assertThat(render(icon("\"rotation\":45.7,\"textColor\":\"a b\\\"x\",\"style\":{\"color\":{\"background\":"
                                + "\"#0f0\"},\"dimensions\":{\"width\":\"1px;}x{\"}}"))
                        .html())
                .isEqualTo(arrowLeft(
                        "style=\"color:var(--wp--preset--color--a-b-x);background-color:#0f0;width:1px; rotate:"
                                + " 45deg;\" aria-hidden=\"true\" class=\"has-text-color has-a-b-x-color"
                                + " has-background\" focusable=\"false\""));
        assertThat(render(icon("\"rotation\":\"90\"")).html())
                .isEqualTo(arrowLeft("style=\"rotate: 90deg;\" " + HIDDEN));
    }

    @Test
    void rotationIsPhpsIntegerOfTheSavedNumber() {
        Map<String, String> rotations = new LinkedHashMap<>();
        rotations.put("-90", "-90");
        rotations.put("360", "360");
        rotations.put("\"-90.9\"", "-90");
        rotations.put("\" 90\"", "90");
        rotations.put("\"90 \"", "90");
        rotations.put("\"+5\"", "5");
        rotations.put("\".5e1\"", "5");
        rotations.put("\"1e3\"", "1000");
        rotations.put("\"1e30\"", "9223372036854775807");
        rotations.put("\"" + "9".repeat(308) + "\"", "9223372036854775807");
        rotations.put("9223372036854775807", "9223372036854775807");
        rotations.put("9223372036854775808", "-9223372036854775808");
        rotations.put("-1e19", "8446744073709551616");
        rotations.put("1e30", "5076964154930102272");
        rotations.forEach((saved, degrees) -> assertThat(
                        render(icon("\"rotation\":" + saved)).html())
                .as(saved)
                .isEqualTo(arrowLeft("style=\"rotate: " + degrees + "deg;\" " + HIDDEN)));
        // 0 after the conversion, or a value the number schema rejects: no rotation
        // (more than 308 digits make an infinite number, whose integer is 0)
        for (String none : List.of(
                "0",
                "0.9",
                "-0.0",
                "\"-0\"",
                "\"abc\"",
                "\"0x1A\"",
                "true",
                "null",
                "[90]",
                "1e400",
                "\"" + "9".repeat(309) + "\"")) {
            assertThat(render(icon("\"rotation\":" + none)).html()).as(none).isEqualTo(arrowLeft(HIDDEN));
        }
    }

    @Test
    void presetsWinWhenSavedAtAll() {
        // a saved preset name, even "" or "0", wins over the custom colour
        assertThat(render(icon("\"backgroundColor\":\"black\",\"style\":{\"color\":{\"background\":\"#fff\","
                                + "\"text\":\"#000\"}},\"textColor\":\"white\""))
                        .html())
                .isEqualTo(arrowLeft("style=\"color:var(--wp--preset--color--white);background-color:var(--wp--preset"
                        + "--color--black);\" aria-hidden=\"true\" class=\"has-text-color has-white-color has-background"
                        + " has-black-background-color\" focusable=\"false\""));
        assertThat(render(icon("\"textColor\":\"\",\"style\":{\"color\":{\"text\":\"#00f\",\"gradient\":"
                                + "\"linear-gradient(red,blue)\"}},\"gradient\":\"x\""))
                        .html())
                .isEqualTo(arrowLeft("aria-hidden=\"true\" class=\"has-text-color\" focusable=\"false\""));
        assertThat(render(icon("\"textColor\":\"0\",\"style\":{\"color\":{\"text\":\"#00f\"}}"))
                        .html())
                .isEqualTo(arrowLeft("style=\"color:var(--wp--preset--color--0);\" aria-hidden=\"true\""
                        + " class=\"has-text-color\" focusable=\"false\""));
        // a preset name the string schema rejects counts as not saved
        assertThat(render(icon("\"textColor\":5")).html()).isEqualTo(arrowLeft(HIDDEN));
        // the border preset replaces the border colour, not the sides' colours, whatever the saved border is
        assertThat(render(icon("\"borderColor\":\"red\",\"style\":{\"border\":{\"color\":\"#0f0\",\"left\":"
                                + "{\"width\":\"2px\"}}}"))
                        .html())
                .isEqualTo(arrowLeft("style=\"border-left-width:2px;\" aria-hidden=\"true\" class=\"has-border-color"
                        + " has-red-border-color\" focusable=\"false\""));
        assertThat(render(icon("\"borderColor\":\"red\",\"style\":{\"border\":{\"top\":{\"color\":\"#0f0\","
                                + "\"width\":\"1px\"},\"radius\":\"2px\"}}"))
                        .html())
                .isEqualTo(arrowLeft("style=\"border-radius:2px;border-top-color:#0f0;border-top-width:1px;\""
                        + " aria-hidden=\"true\" class=\"has-border-color has-red-border-color\" focusable=\"false\""));
        for (String border : List.of("\"x\"", "[\"a\"]")) {
            assertThat(render(icon("\"borderColor\":\"red\",\"style\":{\"border\":" + border + "}"))
                            .html())
                    .as(border)
                    .isEqualTo(arrowLeft("aria-hidden=\"true\" class=\"has-border-color has-red-border-color\""
                            + " focusable=\"false\""));
        }
    }

    @Test
    void onlyColourBorderPaddingAndWidthReachTheIcon() {
        assertThat(render(icon("\"style\":{\"dimensions\":{\"height\":\"5px\",\"minHeight\":\"6px\",\"aspectRatio\":"
                                + "\"1\"},\"typography\":{\"fontSize\":\"9px\"},\"spacing\":{\"blockGap\":\"3px\","
                                + "\"padding\":{\"top\":\"1px\",\"left\":\"var:preset|spacing|30\"}},\"shadow\":"
                                + "\"0 0 1px red\",\"color\":{\"link\":\"red\"}}"))
                        .html())
                .isEqualTo(
                        arrowLeft("style=\"padding-top:1px;padding-left:var(--wp--preset--spacing--30);\" " + HIDDEN));
        assertThat(render(icon("\"style\":{\"dimensions\":{\"width\":\"calc(1px + 2px)\"},\"border\":{\"radius\":"
                                + "{\"topLeft\":\"1px\",\"topRight\":\"2px\",\"bottomLeft\":\"3px\",\"bottomRight\":"
                                + "\"4px\"},\"style\":\"dashed\"}}"))
                        .html())
                .isEqualTo(arrowLeft("style=\"border-top-left-radius:1px;border-top-right-radius:2px;"
                        + "border-bottom-left-radius:3px;border-bottom-right-radius:4px;border-style:dashed;"
                        + "width:calc(1px + 2px);\" " + HIDDEN));
        // a side's colour, style and width come out in that order, whatever order they were saved in; the radius's
        // corners in the saved order
        assertThat(render(icon("\"style\":{\"border\":{\"left\":{\"width\":\"4px\",\"style\":\"dashed\","
                                + "\"color\":\"#0f0\",\"radius\":\"3px\"},\"top\":{\"foo\":\"x\",\"width\":\"1px\"},"
                                + "\"radius\":{\"bottomRight\":\"1px\",\"topLeft\":\"2px\"}}}"))
                        .html())
                .isEqualTo(arrowLeft("style=\"border-bottom-right-radius:1px;border-top-left-radius:2px;"
                        + "border-top-width:1px;border-left-color:#0f0;border-left-style:dashed;border-left-width:4px;\" "
                        + HIDDEN));
        // values that are not objects where the style expects one add nothing
        for (String style : List.of(
                "\"x\"",
                "{\"color\":\"red\"}",
                "{\"border\":\"x\",\"spacing\":[\"a\"],\"dimensions\":{\"width\":5}}")) {
            assertThat(render(icon("\"style\":" + style)).html()).as(style).isEqualTo(arrowLeft(HIDDEN));
        }
        // a colour that is not text gives the class without a declaration, as the style engine writes it
        assertThat(render(icon("\"style\":{\"color\":{\"text\":5,\"background\":true}}"))
                        .html())
                .isEqualTo(arrowLeft(
                        "aria-hidden=\"true\" class=\"has-text-color has-background\"" + " focusable=\"false\""));
    }

    @Test
    void flipsAndLabelsAsPhpReadsThem() {
        // the boolean schema takes "true", "false", "1", "0", 1 and 0, and PHP reads "false" as true
        assertThat(render(icon("\"flipHorizontal\":\"false\",\"flipVertical\":\"yes\""))
                        .html())
                .isEqualTo(arrowLeft("class=\"is-flip-horizontal\" " + HIDDEN));
        assertThat(render(icon("\"flipHorizontal\":\"true\",\"flipVertical\":\"1\""))
                        .html())
                .isEqualTo(arrowLeft("class=\"is-flip-horizontal is-flip-vertical\" " + HIDDEN));
        assertThat(render(icon("\"flipHorizontal\":1")).html())
                .isEqualTo(arrowLeft("class=\"is-flip-horizontal\" " + HIDDEN));
        // the flips are added after the first pass: to the style engine's class names, or as a class of their own
        // written before the style
        assertThat(render(icon("\"flipVertical\":true,\"textColor\":\"\"")).html())
                .isEqualTo(arrowLeft(
                        "aria-hidden=\"true\" class=\"has-text-color is-flip-vertical\"" + " focusable=\"false\""));
        assertThat(render(icon("\"flipHorizontal\":true,\"rotation\":90")).html())
                .isEqualTo(arrowLeft("class=\"is-flip-horizontal\" style=\"rotate: 90deg;\" " + HIDDEN));
        assertThat(render(icon("\"flipVertical\":true,\"flipHorizontal\":true,\"style\":{\"dimensions\":"
                                + "{\"width\":\"2px\"}}"))
                        .html())
                .isEqualTo(arrowLeft("class=\"is-flip-horizontal is-flip-vertical\" style=\"width:2px;\" " + HIDDEN));
        assertThat(render(icon("\"flipVertical\":true,\"ariaLabel\":\"L\"")).html())
                .isEqualTo(arrowLeft("class=\"is-flip-vertical\" aria-label=\"L\" role=\"img\""));
        assertThat(render(icon("\"flipHorizontal\":true,\"className\":\"x\"")).html())
                .isEqualTo(arrowLeft("class=\"x wp-block-icon\"", "class=\"is-flip-horizontal\" " + HIDDEN));
        for (String none : List.of("\"flipHorizontal\":\"0\",\"flipVertical\":0", "\"flipHorizontal\":\"no\"")) {
            assertThat(render(icon(none)).html()).as(none).isEqualTo(arrowLeft(HIDDEN));
        }
        // an empty label, "0" or a label that is not text leaves the icon hidden
        for (String label : List.of("\"\"", "\"0\"", "5", "[\"x\"]")) {
            assertThat(render(icon("\"ariaLabel\":" + label)).html()).as(label).isEqualTo(arrowLeft(HIDDEN));
        }
        assertThat(render(icon("\"ariaLabel\":\" \"")).html()).isEqualTo(arrowLeft("aria-label=\" \" role=\"img\""));
        // the label is written as saved, escaped once: a saved reference is printed as text
        assertThat(render(icon("\"ariaLabel\":\"a&amp;b\"")).html())
                .isEqualTo(arrowLeft("aria-label=\"a&amp;amp;b\" role=\"img\""));
    }
}
