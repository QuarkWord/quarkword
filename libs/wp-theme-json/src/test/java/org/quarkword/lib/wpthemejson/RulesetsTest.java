package org.quarkword.lib.wpthemejson;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.quarkword.lib.wpstyleengine.StyleEngine;

/**
 * Declarations and rules: {@code to_ruleset}, the style properties of a node, {@code ref} values and the custom
 * variables. Expected values are WordPress's answers for the same input.
 */
class RulesetsTest {

    private static final JsonNode NONE = PhpArrays.NODES.objectNode();

    /** Declarations from names and JSON values. */
    private static List<Rulesets.Declaration> declarations(String... nameValues) {
        List<Rulesets.Declaration> out = new ArrayList<>();
        for (int i = 0; i < nameValues.length; i += 2) {
            out.add(new Rulesets.Declaration(nameValues[i], SanitizerTest.json(nameValues[i + 1])));
        }
        return out;
    }

    /** The declarations as {@code name: value} texts, a value as PHP's string cast writes it. */
    private static List<String> texts(List<Rulesets.Declaration> declarations) {
        List<String> out = new ArrayList<>();
        for (Rulesets.Declaration d : declarations) {
            out.add(d.name() + ": "
                    + (d.value().isTextual() ? d.value().textValue() : d.value().toString()));
        }
        return out;
    }

    private static List<Rulesets.Declaration> compute(String styles, String settings, String selector, boolean root) {
        return StyleProperties.compute(
                SanitizerTest.json(styles),
                SanitizerTest.json(settings),
                StyleProperties.PROPERTIES,
                null,
                selector,
                root,
                NONE,
                new ArrayList<>());
    }

    @Test
    void ha45ToRuleset() {
        assertThat(Rulesets.toRuleset(
                        ".x",
                        declarations(
                                "a",
                                "0",
                                "b",
                                "1.50",
                                "c",
                                "true",
                                "d",
                                "null",
                                "e",
                                "[\"x\"]",
                                "f",
                                "\"\"",
                                "g",
                                "\" sp \"",
                                "h",
                                "\"1e3\"")))
                .isEqualTo(".x{a: 0;b: 1.5;f: ;g:  sp ;h: 1e3;}");
        assertThat(Rulesets.toRuleset(".y", List.of())).isEmpty();
        // declarations that are all left out still give the braces
        assertThat(Rulesets.toRuleset(".x", declarations("a", "true"))).isEqualTo(".x{}");
        assertThat(Rulesets.toRuleset(
                        ".x", declarations("a", "1e25", "b", "0.30000000000000004", "c", "-0.0", "d", "false")))
                .isEqualTo(".x{a: 1.0E+25;b: 0.3;c: -0;}");
        assertThat(Rulesets.toRuleset("", declarations("a", "\"1\""))).isEqualTo("{a: 1;}");
        assertThat(Rulesets.toRuleset("a, b", declarations("--x", "9223372036854775807", "y", "1e15", "z", "0.1")))
                .isEqualTo("a, b{--x: 9223372036854775807;y: 1.0E+15;z: 0.1;}");
    }

    @Test
    void ha46RootPaddingVariablesOnlyFromObject() {
        assertThat(texts(compute(
                        "{\"spacing\":{\"padding\":{\"top\":\"1px\",\"right\":\"2px\",\"bottom\":\"3px\","
                                + "\"left\":\"4px\"}}}",
                        "{}",
                        "body",
                        true)))
                .containsExactly(
                        "--wp--style--root--padding-top: 1px",
                        "--wp--style--root--padding-right: 2px",
                        "--wp--style--root--padding-bottom: 3px",
                        "--wp--style--root--padding-left: 4px");
        // a string padding keeps its property and gives no variables
        assertThat(texts(compute("{\"spacing\":{\"padding\":\"10px\",\"blockGap\":\"1px\"}}", "{}", "body", true)))
                .containsExactly("padding: 10px");
        // without root padding alignment, and on any other node, the properties stay
        assertThat(texts(compute("{\"spacing\":{\"padding\":{\"top\":\"1px\",\"left\":\"0\"}}}", "{}", "body", false)))
                .containsExactly("padding-top: 1px", "padding-left: 0");
        assertThat(texts(compute("{\"spacing\":{\"padding\":{\"top\":\"1px\"}}}", "{}", ".x", true)))
                .containsExactly("padding-top: 1px");
    }

    @Test
    void ha46AspectRatioAfterMinHeightUnset() {
        assertThat(texts(compute(
                        "{\"dimensions\":{\"aspectRatio\":\"16/9\",\"minHeight\":\"10px\",\"height\":\"5px\",\"width\":"
                                + "\"50%\",\"minWidth\":\"1px\"}}",
                        "{}", "body", true)))
                .containsExactly(
                        "min-height: unset",
                        "aspect-ratio: 16/9",
                        "min-height: 10px",
                        "min-width: 1px",
                        "height: 5px",
                        "width: 50%");
        assertThat(texts(compute(
                        "{\"spacing\":{\"padding\":{\"top\":\"1px\",\"left\":\"0\"},\"margin\":\"0\"},\"dimensions\":"
                                + "{\"aspectRatio\":\"4/3\"},\"typography\":{\"fontSize\":\"2rem\","
                                + "\"lineHeight\":1.5}}",
                        "{\"typography\":{\"fluid\":true}}",
                        "body",
                        true)))
                .containsExactly(
                        "min-height: unset",
                        "aspect-ratio: 4/3",
                        "font-size: clamp(1.25rem, 1.25rem + ((1vw - 0.2rem) * 0.938), 2rem)",
                        "line-height: 1.5",
                        "margin: 0",
                        "--wp--style--root--padding-top: 1px",
                        "--wp--style--root--padding-left: 0");
    }

    @Test
    void ha46EmptyValuesSkippedUnlessNumeric() {
        assertThat(texts(compute(
                        "{\"typography\":{\"lineHeight\":0,\"fontWeight\":\"0\",\"letterSpacing\":0.0,\"fontSize\":0},"
                                + "\"spacing\":{\"margin\":{\"top\":\"0\",\"left\":0}}}",
                        "{}",
                        "body",
                        true)))
                .containsExactly(
                        "font-size: 0",
                        "font-weight: 0",
                        "letter-spacing: 0.0",
                        "line-height: 0",
                        "margin-top: 0",
                        "margin-left: 0");
        assertThat(compute("{}", "{}", "body", true)).isEmpty();
        assertThat(compute("\"text\"", "{}", "body", true)).isEmpty();
    }

    @Test
    void ha46BackgroundImageThroughStyleEngine() {
        assertThat(texts(compute(
                        "{\"background\":{\"gradient\":\"linear-gradient(red,blue)\",\"backgroundImage\":{\"url\":"
                                + "\"a.png\"}}}",
                        "{}",
                        "body",
                        true)))
                .containsExactly("background-image: linear-gradient(red,blue), url('a.png')");
        assertThat(texts(compute("{\"background\":{\"gradient\":\"linear-gradient(red,blue)\"}}", "{}", "body", true)))
                .containsExactly("background-image: linear-gradient(red,blue)");
        assertThat(texts(compute("{\"background\":{\"backgroundImage\":\"url(a.png)\"}}", "{}", "body", true)))
                .containsExactly("background-image: url(a.png)");
        // an uploaded image (an id) on a node other than the root: cover, and centred when contained
        assertThat(texts(compute(
                        "{\"background\":{\"backgroundImage\":{\"url\":\"a.png\",\"id\":5},\"backgroundSize\":"
                                + "\"contain\"}}",
                        "{}",
                        ".x",
                        true)))
                .containsExactly(
                        "background-image: url('a.png')", "background-position: 50% 50%", "background-size: contain");
        assertThat(texts(compute(
                        "{\"background\":{\"backgroundImage\":{\"url\":\"a.png\",\"id\":5}}}", "{}", ".x", true)))
                .containsExactly("background-image: url('a.png')", "background-size: cover");
        assertThat(texts(compute(
                        "{\"background\":{\"backgroundImage\":{\"url\":\"a.png\",\"id\":5},\"backgroundSize\":"
                                + "\"contain\"}}",
                        "{}",
                        "body",
                        true)))
                .containsExactly("background-image: url('a.png')", "background-size: contain");
        // an empty position ("0" too) of an uploaded image is dropped unless the image is contained
        assertThat(texts(compute(
                        "{\"background\":{\"backgroundImage\":{\"url\":\"a.png\",\"id\":5},"
                                + "\"backgroundPosition\":\"0\"}}",
                        "{}",
                        ".x",
                        true)))
                .containsExactly("background-image: url('a.png')", "background-size: cover");
        assertThat(texts(compute(
                        "{\"background\":{\"backgroundImage\":{\"url\":\"a.png\",\"id\":5},"
                                + "\"backgroundPosition\":\"0\"}}",
                        "{}",
                        "body",
                        true)))
                .containsExactly("background-image: url('a.png')", "background-position: 0");
        assertThat(texts(compute(
                        "{\"background\":{\"backgroundImage\":{\"url\":\"a.png\"},\"backgroundPosition\":\"0\"}}",
                        "{}",
                        ".x",
                        true)))
                .containsExactly("background-image: url('a.png')", "background-position: 0");
    }

    /** An environment registering the block the own theme styles, without any of WordPress's block data. */
    private static ThemeJsonEnvironment groupEnvironment() {
        return ThemeJsonEnvironment.of(
                List.of(new BlockTypeData("core/group", null, null, List.of())), PhpSanitizeTitle.ascii());
    }

    @Test
    void ha47RefLookup() throws Exception {
        ThemeJson refs = groupEnvironment()
                .create(
                        SanitizerTest.json(Files.readString(
                                TestThemes.DIR.resolve("qwtj-refs").resolve("theme.json"))),
                        Origin.THEME);
        JsonNode tree = refs.rawData();
        List<String> warnings = new ArrayList<>();
        assertThat(texts(StyleProperties.compute(
                        tree.get("styles"), NONE, StyleProperties.PROPERTIES, tree, "body", false, NONE, warnings)))
                .containsExactly("background-color: #abc", "color: #abc");
        // a ref to a list is no value
        assertThat(texts(StyleProperties.compute(
                        tree.at("/styles/blocks/core~1group"),
                        NONE,
                        StyleProperties.PROPERTIES,
                        tree,
                        ".g",
                        false,
                        NONE,
                        warnings)))
                .containsExactly("color: #abc");
        assertThat(warnings).isEmpty();
        // a background image ref takes the object holding the url
        assertThat(texts(StyleProperties.compute(
                        SanitizerTest.json("{\"background\":{\"backgroundImage\":{\"ref\":\"styles.bg\"}}}"),
                        NONE,
                        StyleProperties.PROPERTIES,
                        SanitizerTest.json("{\"styles\":{\"bg\":{\"url\":\"x.png\"}}}"),
                        "body",
                        true,
                        NONE,
                        warnings)))
                .containsExactly("background-image: url('x.png')");
        assertThat(texts(StyleProperties.compute(
                        SanitizerTest.json("{\"color\":{\"background\":{\"ref\":5}}}"),
                        NONE,
                        StyleProperties.PROPERTIES,
                        SanitizerTest.json("{\"5\":\"#5\"}"),
                        "body",
                        true,
                        NONE,
                        warnings)))
                .containsExactly("background-color: #5");
    }

    @Test
    void ha47RefToRefSkippedWithWarning() throws Exception {
        ThemeJson refs = groupEnvironment()
                .create(
                        SanitizerTest.json(Files.readString(
                                TestThemes.DIR.resolve("qwtj-refs").resolve("theme.json"))),
                        Origin.THEME);
        JsonNode tree = refs.rawData();
        List<String> warnings = new ArrayList<>();
        assertThat(StyleProperties.compute(
                        tree.at("/styles/elements/button"),
                        NONE,
                        StyleProperties.PROPERTIES,
                        tree,
                        ".b",
                        false,
                        NONE,
                        warnings))
                .isEmpty();
        assertThat(warnings)
                .containsExactly("Your theme.json file uses a dynamic value ({\"ref\":\"styles.color.text\"}) for the"
                        + " path at [\"color\",\"text\"]. However, the value at [\"color\",\"text\"] is also a dynamic"
                        + " value (pointing to styles.color.text) and pointing to another dynamic value is not"
                        + " supported. Please update [\"color\",\"text\"] to point directly to styles.color.text.");
    }

    @Test
    void ha41CustomVariables() {
        JsonNode settings = SanitizerTest.json("{\"custom\":{\"lineHeight\":{\"body\":1.6,\"tight\":\"1.1\"},"
                + "\"fooBar\":{\"bazQux\":\"1px\"},\"a/b\":\"slash\",\"num\":0}}");
        assertThat(Rulesets.toRuleset(":root", PresetCss.themeVariables(settings)))
                .isEqualTo(":root{--wp--custom--line-height--body: 1.6;--wp--custom--line-height--tight: 1.1;"
                        + "--wp--custom--foo-bar--baz-qux: 1px;--wp--custom--a-b: slash;--wp--custom--num: 0;}");
        // a later key of the same name keeps the first position; lists are flattened by index
        assertThat(texts(PresetCss.themeVariables(
                        SanitizerTest.json("{\"custom\":{\"a\":{\"b\":1},\"a--b\":2,\"A\":{\"B\":3}}}"))))
                .containsExactly("--wp--custom--a--b: 3", "--wp--custom--a-b: 2");
        assertThat(texts(PresetCss.themeVariables(
                        SanitizerTest.json("{\"custom\":{\"deep\":{\"l1\":{\"l2\":{\"l3\":{\"l4\":"
                                + "\"v\"}}}},\"list\":[\"x\",[\"y\",\"z\"]]}}"))))
                .containsExactly(
                        "--wp--custom--deep--l-1--l-2--l-3--l-4: v",
                        "--wp--custom--list--0: x",
                        "--wp--custom--list--1--0: y",
                        "--wp--custom--list--1--1: z");
        assertThat(PresetCss.themeVariables(SanitizerTest.json("{\"custom\":\"text\"}")))
                .isEmpty();
    }

    @Test
    void ha41KebabCases() {
        assertThat(StyleEngine.toKebabCase("p1")).isEqualTo("p-1");
        assertThat(StyleEngine.toKebabCase("h1")).isEqualTo("h-1");
        assertThat(StyleEngine.toKebabCase("2XL")).isEqualTo("2-xl");
        assertThat(StyleEngine.toKebabCase("a_b")).isEqualTo("a-b");
        assertThat(StyleEngine.toKebabCase("fooBar2X")).isEqualTo("foo-bar-2-x");
        // letters outside ASCII are left alone, in a key too, where only ASCII is lowered
        assertThat(StyleEngine.toKebabCase("\u00c4\u00d6")).isEqualTo("\u00c4\u00d6");
        assertThat(texts(PresetCss.themeVariables(
                        SanitizerTest.json("{\"custom\":{\"\u00c4\u00d6\":1.5,\"Upper Case\":\"u\",\"2XL\":\"x\"}}"))))
                .containsExactly(
                        "--wp--custom--\u00c4\u00d6: 1.5", "--wp--custom--upper-case: u", "--wp--custom--2-xl: x");
    }
}
