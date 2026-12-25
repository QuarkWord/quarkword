package org.quarkword.lib.wpthemejson;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

/**
 * The theme-origin object of the declared theme supports. Supports are given as {@code get_theme_support} answers them
 * (a flag is {@code true}, arguments come as their list); the expected values are WordPress's answers for the same
 * supports on an own block theme ({@code theme.json} {@code {"version":3}}) and an own classic theme (no
 * {@code theme.json}).
 */
class ThemeSupportsDataTest {

    static final ThemeJsonEnvironment ENV = ThemeJsonEnvironment.of(List.of(), PhpSanitizeTitle.ascii());

    static final String PALETTE = "[{\"name\":\"Classic red\",\"slug\":\"classic-red\",\"color\":\"#c00\"}]";
    static final String SIZES = "[{\"name\":\"Classic\",\"slug\":\"classic\",\"size\":15}]";
    static final String EDITOR_DEFAULTS = "\"disableCustomColors\":false,\"disableCustomFontSizes\":false,"
            + "\"disableCustomGradients\":false,\"disableLayoutStyles\":false,\"enableCustomLineHeight\":false,"
            + "\"enableCustomSpacing\":false,\"enableCustomUnits\":false";

    /** {@code get_theme_support} answers: name, then answer as JSON text. */
    static Map<String, JsonNode> supports(String... nameAndJson) {
        Map<String, JsonNode> out = new LinkedHashMap<>();
        for (int i = 0; i < nameAndJson.length; i += 2) {
            out.put(nameAndJson[i], SanitizerTest.json(nameAndJson[i + 1]));
        }
        return out;
    }

    /** The theme origin as WordPress builds it for a theme whose own document is empty. */
    static String theme(Map<String, JsonNode> supports, boolean hasThemeJson) {
        return ThemeSupportsData.toThemeJson(ENV, supports, hasThemeJson)
                .merge(ENV.create(SanitizerTest.json("{\"version\":3}"), Origin.THEME))
                .rawData()
                .toString();
    }

    @Test
    void ha5BlockThemeWithoutCustomUnitsGetsUnitsFalse() {
        assertThat(ThemeSupportsData.editorSettings(Map.of())).hasToString("{" + EDITOR_DEFAULTS + "}");
        assertThat(theme(Map.of(), true))
                .isEqualTo("{\"version\":3,\"settings\":{\"color\":{\"custom\":true,\"customGradient\":true},"
                        + "\"typography\":{\"customFontSize\":true,\"lineHeight\":false},"
                        + "\"spacing\":{\"units\":false,\"padding\":false}}}");
        // a support given as false is not declared
        assertThat(ThemeSupportsData.editorSettings(supports("editor-color-palette", "false")))
                .hasToString("{" + EDITOR_DEFAULTS + "}");
    }

    @Test
    void ha5ConvertedKeys() {
        Map<String, JsonNode> supports = supports(
                "editor-color-palette", "[" + PALETTE + "]",
                "editor-font-sizes", "[" + SIZES + "]",
                "disable-custom-colors", "true",
                "custom-spacing", "true",
                "custom-units", "true");
        assertThat(ThemeSupportsData.editorSettings(supports))
                .hasToString("{\"disableCustomColors\":true,\"disableCustomFontSizes\":false,"
                        + "\"disableCustomGradients\":false,\"disableLayoutStyles\":false,"
                        + "\"enableCustomLineHeight\":false,\"enableCustomSpacing\":true,\"enableCustomUnits\":true,"
                        + "\"colors\":" + PALETTE + ",\"fontSizes\":" + SIZES + "}");
        assertThat(ThemeSupportsData.fromEditorSettings(ThemeSupportsData.editorSettings(supports)))
                .hasToString("{\"version\":3,\"settings\":{\"color\":{\"custom\":false,\"customGradient\":true,"
                        + "\"palette\":" + PALETTE + "},\"typography\":{\"customFontSize\":true,\"lineHeight\":false,"
                        + "\"fontSizes\":[{\"name\":\"Classic\",\"slug\":\"classic\",\"size\":\"15px\"}]},"
                        + "\"spacing\":{\"units\":[\"px\",\"em\",\"rem\",\"vh\",\"vw\",\"%\"],\"padding\":true}}}");
        assertThat(theme(supports, true))
                .isEqualTo("{\"version\":3,\"settings\":{\"color\":{\"custom\":false,\"customGradient\":true,"
                        + "\"palette\":{\"theme\":" + PALETTE + "}},\"typography\":{\"customFontSize\":true,"
                        + "\"lineHeight\":false,\"fontSizes\":{\"theme\":[{\"name\":\"Classic\",\"slug\":\"classic\","
                        + "\"size\":\"15px\"}]}},\"spacing\":{\"units\":[\"px\",\"em\",\"rem\",\"vh\",\"vw\",\"%\"],"
                        + "\"padding\":true}}}");
    }

    @Test
    void ha5UnitsListAsGiven() {
        // custom-units declared with a list: get_theme_support's list of arguments becomes the units as it is
        assertThat(theme(supports("custom-units", "[[\"px\",\"rem\"]]"), true))
                .isEqualTo("{\"version\":3,\"settings\":{\"color\":{\"custom\":true,\"customGradient\":true},"
                        + "\"typography\":{\"customFontSize\":true,\"lineHeight\":false},"
                        + "\"spacing\":{\"units\":[[\"px\",\"rem\"]],\"padding\":false}}}");
    }

    @Test
    void ha5NumericFontSizesInPixels() {
        Map<String, JsonNode> supports = supports(
                "editor-font-sizes",
                "[[{\"name\":\"A\",\"slug\":\"a\",\"size\":15},{\"name\":\"B\",\"slug\":\"b\",\"size\":\" 7 \"},"
                        + "{\"name\":\"C\",\"slug\":\"c\",\"size\":1.5},{\"name\":\"D\",\"slug\":\"d\",\"size\":\"1.5em"
                        + "\"},"
                        + "{\"name\":\"E\",\"slug\":\"e\",\"size\":true}]]");
        assertThat(theme(supports, true))
                .isEqualTo("{\"version\":3,\"settings\":{\"color\":{\"custom\":true,\"customGradient\":true},"
                        + "\"typography\":{\"customFontSize\":true,\"lineHeight\":false,\"fontSizes\":{\"theme\":["
                        + "{\"name\":\"A\",\"slug\":\"a\",\"size\":\"15px\"},{\"name\":\"B\",\"slug\":\"b\",\"size\":"
                        + "\" 7 px\"},{\"name\":\"C\",\"slug\":\"c\",\"size\":\"1.5px\"},{\"name\":\"D\",\"slug\":\"d\""
                        + ","
                        + "\"size\":\"1.5em\"},{\"name\":\"E\",\"slug\":\"e\",\"size\":true}]}},"
                        + "\"spacing\":{\"units\":false,\"padding\":false}}}");
    }

    @Test
    void ha6ClassicOnlyKeys() {
        assertThat(theme(Map.of(), false))
                .isEqualTo("{\"version\":3,\"settings\":{\"color\":{\"custom\":true,\"customGradient\":true,"
                        + "\"defaultPalette\":true,\"defaultGradients\":true},\"typography\":{\"customFontSize\":true,"
                        + "\"lineHeight\":false,\"defaultFontSizes\":true},\"spacing\":{\"units\":false,"
                        + "\"padding\":false,\"defaultSpacingSizes\":true},\"shadow\":{\"defaultPresets\":false}}}");
        // presets declared: their default switch is off, unless the matching default-* support is declared
        assertThat(theme(
                        supports(
                                "editor-color-palette",
                                "[" + PALETTE + "]",
                                "editor-font-sizes",
                                "[" + SIZES + "]",
                                "editor-gradient-presets",
                                "[[{\"name\":\"CG\",\"slug\":\"cg\",\"gradient\":\"linear-gradient(red,blue)\"}]]",
                                "editor-spacing-sizes",
                                "[[{\"name\":\"CS\",\"slug\":\"cs\",\"size\":\"5px\"}]]"),
                        false))
                .isEqualTo("{\"version\":3,\"settings\":{\"color\":{\"custom\":true,\"customGradient\":true,"
                        + "\"palette\":{\"theme\":" + PALETTE + "},\"gradients\":{\"theme\":[{\"name\":\"CG\","
                        + "\"slug\":\"cg\",\"gradient\":\"linear-gradient(red,blue)\"}]},\"defaultPalette\":false,"
                        + "\"defaultGradients\":false},\"typography\":{\"customFontSize\":true,\"lineHeight\":false,"
                        + "\"fontSizes\":{\"theme\":[{\"name\":\"Classic\",\"slug\":\"classic\",\"size\":\"15px\"}]},"
                        + "\"defaultFontSizes\":false},\"spacing\":{\"units\":false,\"padding\":false,\"spacingSizes\":"
                        + "{\"theme\":[{\"name\":\"CS\",\"slug\":\"cs\",\"size\":\"5px\"}]},\"defaultSpacingSizes\":fal"
                        + "se},"
                        + "\"shadow\":{\"defaultPresets\":false}}}");
        assertThat(theme(supports("editor-color-palette", "[" + PALETTE + "]", "default-color-palette", "true"), false))
                .isEqualTo("{\"version\":3,\"settings\":{\"color\":{\"custom\":true,\"customGradient\":true,"
                        + "\"palette\":{\"theme\":" + PALETTE + "},\"defaultPalette\":true,\"defaultGradients\":true},"
                        + "\"typography\":{\"customFontSize\":true,\"lineHeight\":false,\"defaultFontSizes\":true},"
                        + "\"spacing\":{\"units\":false,\"padding\":false,\"defaultSpacingSizes\":true},"
                        + "\"shadow\":{\"defaultPresets\":false}}}");
        // link colour, border and appearance tools only for a theme without theme.json
        Map<String, JsonNode> tools = supports(
                "appearance-tools", "true",
                "link-color", "true",
                "border", "true",
                "disable-custom-colors", "true",
                "custom-spacing", "true",
                "custom-line-height", "true",
                "custom-units", "true");
        assertThat(theme(tools, false))
                .isEqualTo("{\"version\":3,\"settings\":{\"color\":{\"custom\":false,\"customGradient\":true,"
                        + "\"defaultPalette\":true,\"defaultGradients\":true,\"link\":true,\"heading\":true,"
                        + "\"button\":true,\"caption\":true},\"typography\":{\"customFontSize\":true,\"lineHeight\":tru"
                        + "e,"
                        + "\"defaultFontSizes\":true,\"textColumns\":true},\"spacing\":{\"units\":[\"px\",\"em\",\"rem"
                        + "\","
                        + "\"vh\",\"vw\",\"%\"],\"padding\":true,\"defaultSpacingSizes\":true,\"blockGap\":true,"
                        + "\"margin\":true},\"shadow\":{\"defaultPresets\":false},\"border\":{\"color\":true,"
                        + "\"radius\":true,\"style\":true,\"width\":true},\"background\":{\"backgroundImage\":true,"
                        + "\"backgroundSize\":true,\"gradient\":true},\"dimensions\":{\"aspectRatio\":true,"
                        + "\"height\":true,\"minHeight\":true,\"minWidth\":true,\"width\":true},"
                        + "\"position\":{\"sticky\":true}}}");
        assertThat(theme(tools, true))
                .isEqualTo("{\"version\":3,\"settings\":{\"color\":{\"custom\":false,\"customGradient\":true},"
                        + "\"typography\":{\"customFontSize\":true,\"lineHeight\":true},\"spacing\":{\"units\":[\"px\","
                        + "\"em\",\"rem\",\"vh\",\"vw\",\"%\"],\"padding\":true}}}");
    }

    @Test
    @EnabledIfSystemProperty(named = "wp.version", matches = ".+")
    void ha6ClassicSessionsMatchWordPress() throws Exception {
        JsonNode all = SanitizerTest.json(java.nio.file.Files.readString(ThemeJsonParityTest.ORIGIN_CASES));
        for (String combo : List.of("palette", "palette-default", "tools", "all-presets", "font-sizes")) {
            for (String theme : List.of("qwtj-classic", "qwtj-classic-json", "qwtj-v1")) {
                OriginsParity.assertMatch(OriginsParity.cases(
                        ThemeJsonParityTest.originContext(
                                combo,
                                theme,
                                theme,
                                (com.fasterxml.jackson.databind.node.ObjectNode)
                                        all.path("supports").path(combo),
                                null,
                                null,
                                null,
                                false,
                                false),
                        OriginsParity.calls(
                                "settings", OriginsParity.call("supports_settings"),
                                "theme", OriginsParity.call("theme_origin", "supports", true))));
            }
        }
    }
}
