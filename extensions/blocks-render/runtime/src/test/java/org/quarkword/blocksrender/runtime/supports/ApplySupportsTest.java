package org.quarkword.blocksrender.runtime.supports;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.quarkword.blocks.BlockType;
import org.quarkword.blocksrender.runtime.ClassicGlobalSettings;
import org.quarkword.blocksrender.runtime.ScopeAccess;
import org.quarkword.blocksrender.runtime.SupportsPipelines;
import org.quarkword.blocksrender.runtime.supports.wrapper.BorderSupport;
import org.quarkword.blocksrender.runtime.supports.wrapper.ColorsSupport;
import org.quarkword.blocksrender.runtime.supports.wrapper.DimensionsSupport;
import org.quarkword.blocksrender.runtime.supports.wrapper.SpacingSupport;
import org.quarkword.blocksrender.runtime.supports.wrapper.TypographySupport;
import org.quarkword.blocksrender.supports.WrapperSupport;

/**
 * The colour, typography, border, spacing and dimensions supports of the wrapper path (BS11–BS15, BS21–BS24) on
 * reader C's {@code qw/*} probes: the items BS-G146–BS-G180 (theme {@code block}; BS-G161 and BS-G179 belong to the
 * aspect-ratio filter of Task 7), BS-G19 and BS-G22 (theme {@code classic}), BS-G183 and BS-G193, and direct calls of
 * each support's apply step on block types built from supports, as WordPress's {@code wp_apply_*_support} answers
 * them (recorded with php through the parity driver's {@code supports_call}).
 */
class ApplySupportsTest {

    private static String block(String markup) {
        return SupportsPipelines.doBlocks("block", markup);
    }

    private static String qwAll(String attributes) {
        return block("<!-- wp:qw/all " + attributes + " /-->");
    }

    @Test
    void presetsForEveryColourAndTypographyKey() {
        // BS-G146
        assertThat(
                        qwAll(
                                "{\"textColor\":\"vivid-red\",\"backgroundColor\":\"white\",\"gradient\":\"cool-to-warm\",\"fontSize\":\"huge\",\"fontFamily\":\"system-sans\",\"borderColor\":\"black\"}"))
                .isEqualTo(
                        "<div class=\"wp-block-qw-all has-text-color has-vivid-red-color has-background has-white-background-color has-cool-to-warm-gradient-background has-huge-font-size has-system-sans-font-family has-border-color has-black-border-color\"></div>");
    }

    @Test
    void customColours() {
        // BS-G147
        assertThat(qwAll("{\"style\":{\"color\":{\"text\":\"#111111\",\"background\":\"#eeeeee\"}}}"))
                .isEqualTo(
                        "<div style=\"color:#111111;background-color:#eeeeee\" class=\"wp-block-qw-all has-text-color has-background\"></div>");
    }

    @Test
    void customGradient() {
        // BS-G148
        assertThat(qwAll("{\"style\":{\"color\":{\"gradient\":\"linear-gradient(90deg,#000 0%,#fff 100%)\"}}}"))
                .isEqualTo(
                        "<div style=\"background:linear-gradient(90deg,#000 0%,#fff 100%)\" class=\"wp-block-qw-all has-background\"></div>");
    }

    @Test
    void presetWinsOverCustom() {
        // BS-G149
        assertThat(qwAll("{\"textColor\":\"primary\",\"style\":{\"color\":{\"text\":\"#ff0000\"}}}"))
                .isEqualTo("<div class=\"wp-block-qw-all has-text-color has-primary-color\"></div>");
    }

    @Test
    void presetKeyAlwaysWins() {
        // BS-G150: an empty slug still wins, the custom colour is lost
        assertThat(qwAll("{\"textColor\":\"\",\"style\":{\"color\":{\"text\":\"#ff0000\"}}}"))
                .isEqualTo("<div class=\"wp-block-qw-all has-text-color\"></div>");
        // the same for fontSize "": no class, and the custom size is lost (php, supports_render on qw/all)
        assertThat(qwAll("{\"fontSize\":\"\",\"style\":{\"typography\":{\"fontSize\":\"48px\"}}}"))
                .isEqualTo("<div class=\"wp-block-qw-all\"></div>");
    }

    @Test
    void backgroundGradientSuppressesTheColourGradientOnlyWithItsSupport() {
        // BS-G151
        assertThat(
                        qwAll(
                                "{\"style\":{\"color\":{\"gradient\":\"linear-gradient(red,blue)\"},\"background\":{\"gradient\":\"linear-gradient(green,blue)\"}}}"))
                .isEqualTo(
                        "<div style=\"background:linear-gradient(red,blue)\" class=\"wp-block-qw-all has-background\"></div>");
    }

    @Test
    void spacingObjectsAndPresets() {
        // BS-G152
        assertThat(
                        qwAll(
                                "{\"style\":{\"spacing\":{\"padding\":{\"top\":\"1rem\",\"left\":\"var:preset|spacing|40\"},\"margin\":\"0\"}}}"))
                .isEqualTo(
                        "<div style=\"padding-top:1rem;padding-left:var(--wp--preset--spacing--40);margin:0\" class=\"wp-block-qw-all\"></div>");
    }

    @Test
    void everyCustomTypographyFeature() {
        // BS-G153: a numeric textColumns renders nothing, textAlign only its class
        assertThat(
                        qwAll(
                                "{\"style\":{\"typography\":{\"fontSize\":\"1.25rem\",\"lineHeight\":\"1.6\",\"fontStyle\":\"italic\",\"fontWeight\":\"700\",\"letterSpacing\":\"2px\",\"textDecoration\":\"underline\",\"textTransform\":\"uppercase\",\"writingMode\":\"vertical-rl\",\"textColumns\":2,\"textIndent\":\"1em\",\"textAlign\":\"center\"}}}"))
                .isEqualTo(
                        "<div style=\"font-size:clamp(0.875rem, 0.875rem + ((1vw - 0.2rem) * 0.682), 1.25rem);font-style:italic;font-weight:700;line-height:1.6;text-decoration:underline;text-indent:1em;text-transform:uppercase;letter-spacing:2px;writing-mode:vertical-rl\" class=\"wp-block-qw-all has-text-align-center\"></div>");
    }

    @Test
    void legacyTypographyPresets() {
        // BS-G154
        assertThat(
                        qwAll(
                                "{\"style\":{\"typography\":{\"textDecoration\":\"var:preset|text-decoration|line-through\",\"textTransform\":\"var:preset|text-transform|uppercase\",\"fontFamily\":\"var:preset|font-family|serifBody\",\"letterSpacing\":\"var:preset|letter-spacing|wide\"}}}"))
                .isEqualTo(
                        "<div style=\"font-family:var(--wp--preset--font-family--serif-body);text-decoration:var(--wp--preset--text-decoration--line-through);text-transform:var(--wp--preset--text-transform--uppercase);letter-spacing:var(--wp--preset--letter-spacing--wide)\" class=\"wp-block-qw-all\"></div>");
    }

    @Test
    void customFontSizeGoesThroughFluidTypography() {
        // BS-G155
        assertThat(qwAll("{\"style\":{\"typography\":{\"fontSize\":\"3rem\"}}}"))
                .isEqualTo(
                        "<div style=\"font-size:clamp(1.743rem, 1.743rem + ((1vw - 0.2rem) * 2.285), 3rem)\" class=\"wp-block-qw-all\"></div>");
    }

    @Test
    void camelCasePresetSlug() {
        // BS-G156
        assertThat(qwAll("{\"fontSize\":\"xLarge\"}"))
                .isEqualTo("<div class=\"wp-block-qw-all has-x-large-font-size\"></div>");
    }

    @Test
    void numericFontSizeAttributeIsDroppedBySchema() {
        // BS-G157
        assertThat(qwAll("{\"fontSize\":20}")).isEqualTo("<div class=\"wp-block-qw-all\"></div>");
    }

    @Test
    void borderShorthandWithNumbers() {
        // BS-G158
        assertThat(qwAll("{\"style\":{\"border\":{\"radius\":8,\"width\":2,\"style\":\"solid\",\"color\":\"#333\"}}}"))
                .isEqualTo(
                        "<div style=\"border-color:#333;border-radius:8px;border-style:solid;border-width:2px\" class=\"wp-block-qw-all has-border-color\"></div>");
    }

    @Test
    void borderCornersAndSides() {
        // BS-G159
        assertThat(
                        qwAll(
                                "{\"style\":{\"border\":{\"radius\":{\"topLeft\":\"4px\",\"bottomRight\":\"1em\"},\"top\":{\"width\":\"1px\",\"style\":\"dashed\",\"color\":\"var:preset|color|primary\"},\"left\":{\"color\":\"#f00\"}}}}"))
                .isEqualTo(
                        "<div style=\"border-top-left-radius:4px;border-bottom-right-radius:1em;border-top-width:1px;border-top-color:var(--wp--preset--color--primary);border-top-style:dashed;border-left-color:#f00\" class=\"wp-block-qw-all\"></div>");
    }

    @Test
    void dimensions() {
        // BS-G160: the wrapper part is wp_apply_dimensions_support's answer for the same attributes (php,
        // supports_call); the aspect-ratio filter (Task 7) then appends "aspect-ratio:unset;" for the min height
        assertThat(
                        qwAll(
                                "{\"style\":{\"dimensions\":{\"minHeight\":\"50vh\",\"minWidth\":\"10rem\",\"height\":\"200px\",\"width\":\"var:preset|dimension|half\"}}}"))
                .isEqualTo(
                        "<div style=\"height:200px;min-height:50vh;min-width:10rem;width:var(--wp--preset--dimension--half);aspect-ratio:unset;\" class=\"wp-block-qw-all\"></div>");
    }

    @Test
    void everythingAtOnce() {
        // BS-G162, the aspect-ratio filter's "aspect-ratio:unset;" (Task 7) last; every piece is php's
        assertThat(
                        qwAll(
                                "{\"textColor\":\"a\",\"backgroundColor\":\"b\",\"fontSize\":\"c\",\"borderColor\":\"d\",\"style\":{\"color\":{\"gradient\":\"var:preset|gradient|e\"},\"typography\":{\"lineHeight\":\"2\",\"textAlign\":\"right\"},\"border\":{\"width\":\"1px\"},\"spacing\":{\"padding\":\"1px\",\"margin\":{\"top\":\"2px\"}},\"dimensions\":{\"minHeight\":\"3px\"}}}"))
                .isEqualTo(
                        "<div style=\"line-height:2;border-width:1px;padding:1px;margin-top:2px;min-height:3px;aspect-ratio:unset;\" class=\"wp-block-qw-all has-text-color has-a-color has-background has-b-background-color has-e-gradient-background has-c-font-size has-text-align-right has-border-color has-d-border-color\"></div>");
    }

    @Test
    void extraAttributesMerged() {
        // BS-G163
        assertThat(block("<!-- wp:qw/extra {\"textColor\":\"a\",\"style\":{\"spacing\":{\"padding\":\"1px\"}}} /-->"))
                .isEqualTo(
                        "<div style=\"padding:1px;color: blue\" class=\"extra qw-x wp-block-qw-extra has-text-color has-a-color\" id=\"given\" data-x=\"5\"></div>");
    }

    @Test
    void colorTrueSupport() {
        // BS-G164
        assertThat(
                        block(
                                "<!-- wp:qw/color-true {\"textColor\":\"a\",\"backgroundColor\":\"b\",\"gradient\":\"g\",\"style\":{\"color\":{\"gradient\":\"linear-gradient(red,blue)\"}}} /-->"))
                .isEqualTo(
                        "<div class=\"wp-block-qw-color-true has-text-color has-a-color has-background has-b-background-color\"></div>");
    }

    @Test
    void colorBackgroundFalse() {
        // BS-G165
        assertThat(block("<!-- wp:qw/color-textonly {\"textColor\":\"a\",\"backgroundColor\":\"b\"} /-->"))
                .isEqualTo("<div class=\"wp-block-qw-color-textonly has-text-color has-a-color\"></div>");
    }

    @Test
    void colorSkipTrue() {
        // BS-G166
        assertThat(
                        block(
                                "<!-- wp:qw/skip-color-all {\"textColor\":\"a\",\"backgroundColor\":\"b\",\"style\":{\"color\":{\"gradient\":\"linear-gradient(red,blue)\"}}} /-->"))
                .isEqualTo("<div class=\"wp-block-qw-skip-color-all\"></div>");
    }

    @Test
    void colorSkipText() {
        // BS-G167
        assertThat(block("<!-- wp:qw/skip-color-text {\"textColor\":\"a\",\"backgroundColor\":\"b\"} /-->"))
                .isEqualTo("<div class=\"wp-block-qw-skip-color-text has-background has-b-background-color\"></div>");
    }

    @Test
    void unprefixedSkipSerializationIsIgnored() {
        // BS-G168
        assertThat(block("<!-- wp:qw/skip-color-plain {\"textColor\":\"a\",\"backgroundColor\":\"b\"} /-->"))
                .isEqualTo(
                        "<div class=\"wp-block-qw-skip-color-plain has-text-color has-a-color has-background has-b-background-color\"></div>");
    }

    @Test
    void spacingSkipPadding() {
        // BS-G169
        assertThat(
                        block(
                                "<!-- wp:qw/skip-spacing {\"style\":{\"spacing\":{\"padding\":\"1px\",\"margin\":\"2px\"}}} /-->"))
                .isEqualTo("<div style=\"margin:2px\" class=\"wp-block-qw-skip-spacing\"></div>");
    }

    @Test
    void marginSidesAreNotEnforced() {
        // BS-G170
        assertThat(
                        block(
                                "<!-- wp:qw/margin-tb {\"style\":{\"spacing\":{\"margin\":{\"left\":\"5px\",\"top\":\"1px\"},\"padding\":\"9px\"}}} /-->"))
                .isEqualTo("<div style=\"margin-left:5px;margin-top:1px\" class=\"wp-block-qw-margin-tb\"></div>");
    }

    @Test
    void spacingSkipTrue() {
        // BS-G171
        assertThat(
                        block(
                                "<!-- wp:qw/skip-spacing-all {\"style\":{\"spacing\":{\"padding\":\"1px\",\"margin\":\"2px\"}}} /-->"))
                .isEqualTo("<div class=\"wp-block-qw-skip-spacing-all\"></div>");
    }

    @Test
    void typographySkipList() {
        // BS-G172
        assertThat(
                        block(
                                "<!-- wp:qw/skip-typo {\"fontSize\":\"big\",\"style\":{\"typography\":{\"lineHeight\":\"1.1\",\"textAlign\":\"center\"}}} /-->"))
                .isEqualTo("<div style=\"line-height:1.1\" class=\"wp-block-qw-skip-typo\"></div>");
    }

    @Test
    void typographySkipTrue() {
        // BS-G173
        assertThat(
                        block(
                                "<!-- wp:qw/skip-typo-all {\"fontSize\":\"big\",\"style\":{\"typography\":{\"lineHeight\":\"1.1\"}}} /-->"))
                .isEqualTo("<div class=\"wp-block-qw-skip-typo-all\"></div>");
    }

    @Test
    void borderSkipList() {
        // BS-G174
        assertThat(
                        block(
                                "<!-- wp:qw/skip-border {\"borderColor\":\"x\",\"style\":{\"border\":{\"radius\":\"3px\",\"width\":\"1px\",\"style\":\"solid\",\"top\":{\"color\":\"red\",\"width\":\"2px\"}}}} /-->"))
                .isEqualTo(
                        "<div style=\"border-style:solid;border-width:1px;border-top-width:2px\" class=\"wp-block-qw-skip-border\"></div>");
    }

    @Test
    void borderSkipTrue() {
        // BS-G175
        assertThat(
                        block(
                                "<!-- wp:qw/skip-border-all {\"borderColor\":\"x\",\"style\":{\"border\":{\"radius\":\"3px\",\"width\":\"1px\"}}} /-->"))
                .isEqualTo("<div class=\"wp-block-qw-skip-border-all\"></div>");
    }

    @Test
    void borderWholeSkipReadsTheBorderKey() {
        // BS-G176
        assertThat(
                        block(
                                "<!-- wp:qw/skip-border-key {\"borderColor\":\"x\",\"style\":{\"border\":{\"radius\":\"3px\"}}} /-->"))
                .isEqualTo("<div class=\"wp-block-qw-skip-border-key\"></div>");
    }

    @Test
    void experimentalBorderTrueEnablesEveryFeature() {
        // BS-G177
        assertThat(
                        block(
                                "<!-- wp:qw/border-true {\"borderColor\":\"x\",\"style\":{\"border\":{\"radius\":\"3px\",\"width\":\"1px\",\"style\":\"dotted\"}}} /-->"))
                .isEqualTo(
                        "<div style=\"border-radius:3px;border-style:dotted;border-width:1px\" class=\"wp-block-qw-border-true has-border-color has-x-border-color\"></div>");
    }

    @Test
    void plainBorderKeyEnablesNothing() {
        // BS-G178
        assertThat(
                        block(
                                "<!-- wp:qw/border-plain {\"borderColor\":\"x\",\"style\":{\"border\":{\"radius\":\"3px\",\"color\":\"#000\"}}} /-->"))
                .isEqualTo("<div class=\"wp-block-qw-border-plain\"></div>");
    }

    @Test
    void textAlignGivesOnlyAClass() {
        // BS-G180
        assertThat(qwAll("{\"style\":{\"typography\":{\"textAlign\":\"justify\"}}}"))
                .isEqualTo("<div class=\"wp-block-qw-all has-text-align-justify\"></div>");
    }

    @Test
    void classicThemeAppliesWhatTheSettingsDisable() {
        // BS-G19, the aspect-ratio filter's "aspect-ratio:unset;" (Task 7) last; no fluid typography in classic
        assertThat(
                        SupportsPipelines.doBlocks(
                                "classic",
                                "<!-- wp:qw/all {\"borderColor\":\"x\",\"style\":{\"border\":{\"radius\":\"3px\"},\"spacing\":{\"padding\":\"1rem\"},\"dimensions\":{\"minHeight\":\"10px\"},\"typography\":{\"fontSize\":\"48px\"}}} /-->"))
                .isEqualTo(
                        "<div style=\"font-size:48px;border-radius:3px;padding:1rem;min-height:10px;aspect-ratio:unset;\" class=\"wp-block-qw-all has-border-color has-x-border-color\"></div>");
    }

    @Test
    void staticBlocksAreNotDecoratedAgain() {
        // BS-G22 (classic) and BS-G183 (block): the saved HTML is trusted
        assertThat(
                        SupportsPipelines.doBlocks(
                                "classic",
                                "<!-- wp:paragraph {\"fontSize\":\"large\"} --><p class=\"has-large-font-size\">L</p><!-- /wp:paragraph -->"))
                .isEqualTo("<p class=\"has-large-font-size wp-block-paragraph\">L</p>");
        assertThat(
                        block(
                                "<!-- wp:paragraph {\"textColor\":\"vivid-red\",\"style\":{\"spacing\":{\"padding\":\"1rem\"}}} --><p class=\"has-vivid-red-color has-text-color\" style=\"padding:1rem\">x</p><!-- /wp:paragraph -->"))
                .isEqualTo(
                        "<p class=\"has-vivid-red-color has-text-color wp-block-paragraph\" style=\"padding:1rem\">x</p>");
    }

    @Test
    void presetInlineValue() {
        // BS-G193
        assertThat(TypographySupport.presetInlineValue("var:preset|text-decoration|underline", "text-decoration"))
                .isEqualTo("var(--wp--preset--text-decoration--underline);");
        assertThat(TypographySupport.presetInlineValue("underline", "text-decoration"))
                .isEqualTo("underline");
        assertThat(TypographySupport.presetInlineValue("var:preset|font-family|myFont", "font-family"))
                .isEqualTo("var(--wp--preset--font-family--my-font);");
        assertThat(TypographySupport.presetInlineValue("var:preset|font-size|x", "font-family"))
                .isEqualTo("var:preset|font-size|x");
        // php: the text after the last bar, kebab-cased; PHP-empty values unchanged
        assertThat(TypographySupport.presetInlineValue("var:preset|font-family|aB|cD", "font-family"))
                .isEqualTo("var(--wp--preset--font-family--c-d);");
        assertThat(TypographySupport.presetInlineValue("", "font-family")).isEmpty();
        assertThat(TypographySupport.presetInlineValue("0", "font-family")).isEqualTo("0");
        assertThat(TypographySupport.presetInlineValue(null, "font-family")).isNull();
    }

    // direct calls of the apply step (no attribute preparation), WordPress's answers from supports_call on theme block

    private static final TypographySupport CLASSIC_TYPOGRAPHY =
            new TypographySupport(new DefaultFluidTypography(new ClassicGlobalSettings()));
    private static final TypographySupport BLOCK_TYPOGRAPHY = new TypographySupport(
            new DefaultFluidTypography(ThemeFixture.load("block").globalSettings()));

    private static Map<String, String> apply(WrapperSupport support, String supports, String attributes) {
        BlockType type = BlockType.builder("qw/unregistered")
                .supports(SupportTestBlocks.object(supports))
                .build();
        ObjectNode attrs = SupportTestBlocks.object(attributes);
        return ScopeAccess.run(() -> support.apply(type, attrs));
    }

    private static Map<String, String> pieces(String... nameValue) {
        Map<String, String> out = new LinkedHashMap<>();
        for (int i = 0; i < nameValue.length; i += 2) {
            out.put(nameValue[i], nameValue[i + 1]);
        }
        return out;
    }

    private static void check(WrapperSupport support, String supports, String attributes, String... expected) {
        assertThat(List.copyOf(apply(support, supports, attributes).entrySet()))
                .as("%s %s %s", support.name(), supports, attributes)
                .containsExactlyElementsOf(List.copyOf(pieces(expected).entrySet()));
    }

    @Test
    void colorsDirectCalls() {
        ColorsSupport colors = new ColorsSupport();
        // a null feature value counts as missing, and a missing key on an array support is support
        check(colors, "{\"color\":{\"text\":null}}", "{\"textColor\":\"a\"}", "class", "has-text-color has-a-color");
        // a present null preset key still wins (an empty slug)
        check(
                colors,
                "{\"color\":true}",
                "{\"textColor\":null,\"style\":{\"color\":{\"text\":\"#f00\"}}}",
                "class",
                "has-text-color");
        check(colors, "{\"color\":true}", "{\"textColor\":5}", "class", "has-text-color has-5-color");
        check(colors, "{\"color\":true}", "{}");
        check(colors, "{\"color\":\"yes\"}", "{\"textColor\":\"a\"}");
        check(
                colors,
                "{\"color\":[\"x\"]}",
                "{\"textColor\":\"a\",\"backgroundColor\":\"b\"}",
                "class",
                "has-text-color has-a-color has-background has-b-background-color");
        check(colors, "{\"color\":[]}", "{\"textColor\":\"a\"}", "class", "has-text-color has-a-color");
        check(
                colors,
                "{\"color\":{\"text\":false,\"background\":0}}",
                "{\"textColor\":\"a\",\"backgroundColor\":\"b\"}");
        check(
                colors,
                "{\"color\":{\"text\":\"no\",\"gradients\":\"yes\"}}",
                "{\"textColor\":\"a\",\"gradient\":\"g\"}",
                "class",
                "has-text-color has-a-color has-background has-g-gradient-background");
        // the background support owns a non-empty background gradient
        check(
                colors,
                "{\"color\":{\"gradients\":true},\"background\":{\"gradient\":true}}",
                "{\"gradient\":\"g\",\"style\":{\"background\":{\"gradient\":\"x\"}}}");
        check(
                colors,
                "{\"color\":{\"gradients\":true},\"background\":{\"gradient\":true}}",
                "{\"gradient\":\"g\",\"style\":{\"background\":{\"gradient\":\"0\"}}}",
                "class",
                "has-background has-g-gradient-background");
        check(
                colors,
                "{\"color\":{\"gradients\":true},\"background\":true}",
                "{\"gradient\":\"g\",\"style\":{\"background\":{\"gradient\":\"x\"}}}",
                "class",
                "has-background has-g-gradient-background");
        check(colors, "{\"color\":{\"__experimentalSkipSerialization\":[null]}}", "{\"textColor\":\"a\"}");
        check(colors, "{\"color\":{\"__experimentalSkipSerialization\":\"text\"}}", "{\"textColor\":\"a\"}");
        check(colors, "{\"color\":true}", "{\"style\":{\"color\":\"abc\"}}");
        check(colors, "{\"color\":true}", "{\"style\":\"abc\"}");
        // the style engine's ';' injection is WordPress's (style engine README, Security notes)
        check(
                colors,
                "{\"color\":true}",
                "{\"style\":{\"color\":{\"background\":\"url(x)\",\"text\":\"red;position:fixed\"}}}",
                "class",
                "has-text-color has-background",
                "style",
                "color:red;position:fixed;");
    }

    @Test
    void typographyDirectCalls() {
        TypographySupport t = BLOCK_TYPOGRAPHY;
        check(t, "{\"typography\":true}", "{\"fontSize\":\"x\",\"style\":{\"typography\":{\"lineHeight\":\"2\"}}}");
        check(t, "{\"typography\":\"abc\"}", "{\"fontSize\":\"x\",\"style\":{\"typography\":{\"lineHeight\":\"2\"}}}");
        check(t, "{\"typography\":[\"fontSize\"]}", "{\"fontSize\":\"x\"}");
        check(
                t,
                "{\"typography\":{\"textAlign\":true}}",
                "{\"style\":{\"typography\":{\"textAlign\":\"\"}}}",
                "class",
                "has-text-align-");
        check(
                t,
                "{\"typography\":{\"textAlign\":true,\"fontSize\":true}}",
                "{\"fontSize\":\"big\",\"style\":{\"typography\":{\"textAlign\":\"left\"}}}",
                "class",
                "has-big-font-size has-text-align-left");
        check(
                t,
                "{\"typography\":{\"fontSize\":true,\"lineHeight\":true}}",
                "{\"fontSize\":\"c\",\"style\":{\"typography\":{\"lineHeight\":\"2\"}}}",
                "class",
                "has-c-font-size",
                "style",
                "line-height:2;");
        check(t, "{\"typography\":{\"textAlign\":true}}", "{\"style\":{\"typography\":{\"textAlign\":null}}}");
        check(
                t,
                "{\"typography\":{\"textAlign\":true}}",
                "{\"style\":{\"typography\":{\"textAlign\":5}}}",
                "class",
                "has-text-align-5");
        check(
                t,
                "{\"typography\":{\"textColumns\":true,\"writingMode\":true,\"__experimentalWritingMode\":true,\"textIndent\":\"x\"}}",
                "{\"style\":{\"typography\":{\"textColumns\":\"3\",\"writingMode\":\"var:preset|writing-mode|x\",\"textIndent\":\"var:preset|text-indent|y\"}}}",
                "style",
                "column-count:3;");
        check(
                t,
                "{\"typography\":{\"__experimentalLetterSpacing\":true,\"lineHeight\":true}}",
                "{\"style\":{\"typography\":{\"letterSpacing\":5,\"lineHeight\":1.5}}}");
        check(
                t,
                "{\"typography\":{\"lineHeight\":true,\"__experimentalSkipSerialization\":[null]}}",
                "{\"style\":{\"typography\":{\"lineHeight\":\"2\"}}}");
        check(
                t,
                "{\"typography\":{\"fontSize\":true}}",
                "{\"style\":{\"typography\":{\"fontSize\":\"0\"}}}",
                "style",
                "font-size:0;");
        check(t, "{\"typography\":{\"fontSize\":true}}", "{\"style\":{\"typography\":{\"fontSize\":{\"a\":1}}}}");
        check(t, "{\"typography\":{\"fontSize\":true}}", "{\"style\":{\"typography\":{\"fontSize\":true}}}");
        check(
                t,
                "{\"typography\":{\"fontSize\":true}}",
                "{\"style\":{\"typography\":{\"fontSize\":24}}}",
                "style",
                "font-size:clamp(15.747px, 0.984rem + ((1vw - 3.2px) * 0.938), 24px);");
        // one trailing line feed after the unit is accepted
        check(
                t,
                "{\"typography\":{\"fontSize\":true}}",
                "{\"style\":{\"typography\":{\"fontSize\":\"28px\\n\"}}}",
                "style",
                "font-size:clamp(17.905px, 1.119rem + ((1vw - 3.2px) * 1.147), 28px);");
        // present null preset keys win
        check(
                t,
                "{\"typography\":{\"fontSize\":true}}",
                "{\"fontSize\":null,\"style\":{\"typography\":{\"fontSize\":\"10px\"}}}");
        check(
                t,
                "{\"typography\":{\"__experimentalFontFamily\":true}}",
                "{\"fontFamily\":null,\"style\":{\"typography\":{\"fontFamily\":\"var:preset|font-family|x\"}}}");
        check(t, "{\"typography\":{\"lineHeight\":true}}", "{\"style\":\"abc\"}");
        check(t, "{\"typography\":{\"lineHeight\":true}}", "{\"style\":[\"a\"]}");
        check(t, "{\"typography\":{\"lineHeight\":true}}", "{\"style\":{\"typography\":\"abc\"}}");
        // classic settings: no fluid typography
        check(
                CLASSIC_TYPOGRAPHY,
                "{\"typography\":{\"fontSize\":true}}",
                "{\"style\":{\"typography\":{\"fontSize\":\"48px\"}}}",
                "style",
                "font-size:48px;");
    }

    @Test
    void typographyArrayTextValuesAreLeftOut() {
        // WordPress stops with a TypeError (str_contains on an array) on these: README D20
        check(
                BLOCK_TYPOGRAPHY,
                "{\"typography\":{\"__experimentalFontStyle\":true}}",
                "{\"style\":{\"typography\":{\"fontStyle\":[\"x\"]}}}");
        check(
                BLOCK_TYPOGRAPHY,
                "{\"typography\":{\"__experimentalFontFamily\":true,\"lineHeight\":true}}",
                "{\"style\":{\"typography\":{\"fontFamily\":{\"a\":1},\"lineHeight\":\"2\"}}}",
                "style",
                "line-height:2;");
    }

    @Test
    void borderDirectCalls() {
        BorderSupport border = new BorderSupport();
        check(
                border,
                "{\"__experimentalBorder\":true}",
                "{\"style\":{\"border\":{\"radius\":1.5,\"width\":\"2\"}}}",
                "style",
                "border-radius:1.5px;border-width:2px;");
        check(
                border,
                "{\"__experimentalBorder\":{\"color\":true,\"width\":true}}",
                "{\"borderColor\":\"x\",\"style\":{\"border\":{\"top\":{\"width\":3,\"color\":\"var:preset|color|p\",\"style\":\"solid\"},\"right\":\"abc\",\"bottom\":{\"radius\":\"1px\"}}}}",
                "class",
                "has-border-color has-x-border-color",
                "style",
                "border-top-color:var(--wp--preset--color--p);border-top-style:solid;");
        check(
                border,
                "{\"__experimentalBorder\":{\"style\":true}}",
                "{\"style\":{\"border\":{\"style\":\"solid\",\"top\":{\"style\":\"dotted\"}}}}",
                "style",
                "border-style:solid;");
        check(
                border,
                "{\"__experimentalBorder\":true}",
                "{\"style\":{\"border\":{\"radius\":\" 2\",\"width\":\"1e2\",\"color\":5}}}",
                "class",
                "has-border-color",
                "style",
                "border-radius:2px;border-width:1e2px;");
        check(border, "{\"__experimentalBorder\":true}", "{\"style\":{\"border\":{\"radius\":{\"topLeft\":4}}}}");
        check(
                border,
                "{\"__experimentalBorder\":{\"color\":true,\"width\":true,\"__experimentalSkipSerialization\":\"x\"}}",
                "{\"style\":{\"border\":{\"width\":\"1px\"}}}");
        check(border, "{\"__experimentalBorder\":true}", "{\"style\":{\"border\":\"abc\"}}");
        check(border, "{\"__experimentalBorder\":true}", "{\"style\":{\"border\":{\"top\":[\"1px\"]}}}");
        check(
                border,
                "{\"__experimentalBorder\":true}",
                "{\"borderColor\":\"x\"}",
                "class",
                "has-border-color has-x-border-color");
        check(
                border,
                "{\"__experimentalBorder\":true}",
                "{\"borderColor\":null,\"style\":{\"border\":{\"color\":\"#000\"}}}",
                "class",
                "has-border-color");
        check(
                border,
                "{\"__experimentalBorder\":{\"color\":true,\"__experimentalSkipSerialization\":[null]}}",
                "{\"borderColor\":\"x\"}",
                "class",
                "has-border-color has-x-border-color");
    }

    @Test
    void spacingAndDimensionsDirectCalls() {
        SpacingSupport spacing = new SpacingSupport();
        check(
                spacing,
                "{\"spacing\":{\"padding\":true,\"__experimentalSkipSerialization\":\"padding\"}}",
                "{\"style\":{\"spacing\":{\"padding\":\"1px\"}}}");
        check(
                spacing,
                "{\"spacing\":{\"padding\":true,\"__experimentalSkipSerialization\":[null]}}",
                "{\"style\":{\"spacing\":{\"padding\":\"1px\"}}}");
        check(
                spacing,
                "{\"spacing\":{\"padding\":[\"top\"]}}",
                "{\"style\":{\"spacing\":{\"padding\":{\"top\":\"1px\",\"left\":\"2px\"}}}}",
                "style",
                "padding-top:1px;padding-left:2px;");
        check(
                spacing,
                "{\"spacing\":{\"padding\":true,\"margin\":true}}",
                "{\"style\":{\"spacing\":{\"padding\":5,\"margin\":{\"top\":0}}}}");
        check(spacing, "{\"spacing\":{\"padding\":true}}", "{\"style\":{\"spacing\":\"abc\"}}");
        check(spacing, "{\"spacing\":{\"padding\":true}}", "{\"style\":\"0\"}");
        check(spacing, "{\"spacing\":{\"padding\":true}}", "{\"style\":{}}");

        DimensionsSupport dimensions = new DimensionsSupport();
        check(
                dimensions,
                "{\"dimensions\":{\"minHeight\":true,\"width\":true,\"__experimentalSkipSerialization\":[\"width\"]}}",
                "{\"style\":{\"dimensions\":{\"minHeight\":\"1px\",\"width\":\"2px\"}}}",
                "style",
                "min-height:1px;");
        check(
                dimensions,
                "{\"dimensions\":{\"minHeight\":true,\"__experimentalSkipSerialization\":[null]}}",
                "{\"style\":{\"dimensions\":{\"minHeight\":\"1px\"}}}");
        check(
                dimensions,
                "{\"dimensions\":{\"minHeight\":true,\"__experimentalSkipSerialization\":\"x\"}}",
                "{\"style\":{\"dimensions\":{\"minHeight\":\"1px\"}}}");
        check(dimensions, "{\"dimensions\":true}", "{\"style\":{\"dimensions\":{\"minHeight\":\"1px\"}}}");
        check(
                dimensions,
                "{\"dimensions\":{\"aspectRatio\":true,\"height\":true}}",
                "{\"style\":{\"dimensions\":{\"aspectRatio\":\"1\",\"height\":\"var:preset|dimension|x\"}}}",
                "style",
                "height:var(--wp--preset--dimension--x);");
        check(dimensions, "{\"dimensions\":{\"minHeight\":true}}", "{\"style\":\"abc\"}");
        check(
                dimensions,
                "{\"dimensions\":{\"minHeight\":true}}",
                "{\"style\":{\"dimensions\":{\"minHeight\":\"0\"}}}",
                "style",
                "min-height:0;");
        check(
                dimensions,
                "{\"dimensions\":{\"minHeight\":true}}",
                "{\"style\":{\"dimensions\":{\"minHeight\":\"1px;color:red\"}}}",
                "style",
                "min-height:1px;color:red;");
    }
}
