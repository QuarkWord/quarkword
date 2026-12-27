package org.quarkword.globalstyles.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.BooleanNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.quarkword.core.theme.ThemeSupportSet;
import org.quarkword.globalstyles.ThemeSourceSet;
import org.quarkword.lib.wpthemejson.PhpArrays;
import org.quarkword.lib.wpthemejson.UserDataLimits;
import org.quarkword.posts.SanitizeTitle;

/**
 * The resolved settings of a classic theme without theme.json and with no theme supports of its own, built from the
 * class path's core data, are the classic global settings blocks-render ships, and the editor settings defaults of
 * the REST module derive from them: both resources follow from the core data.
 */
class ClassicDataDerivationTest {

    private static final ObjectMapper JSON = new ObjectMapper();

    static SiteResolution classic() {
        ThemeSourceSet sources = new ThemeSourceSet(
                "qwgs-classic",
                "qwgs-classic",
                false,
                false,
                Optional.empty(),
                ThemeSupportSet.builder().base().build(),
                Optional.empty(),
                false,
                Optional.empty(),
                List.of(),
                List.of(),
                Map.of());
        ThemeBundle bundle = ThemeBundle.build(
                sources,
                CoreData.blockTypeData(),
                Optional.of(CoreData.themeJson()),
                SanitizeTitle::of,
                UserDataLimits.defaults());
        return SiteResolution.of(bundle, Optional.empty(), true);
    }

    @Test
    void classicGlobalSettingsFollowFromTheCoreData() throws IOException {
        JsonNode recorded;
        try (InputStream in = getClass()
                .getClassLoader()
                .getResourceAsStream("org/quarkword/blocksrender/classic-global-settings.json")) {
            assertThat(in).as("blocks-render's classic global settings").isNotNull();
            recorded = JSON.readTree(in);
        }
        SiteResolution classic = classic();
        assertThat(PhpArrays.canonical(classic.settings())).isEqualTo(PhpArrays.canonical(recorded.get("settings")));
        assertThat(PhpArrays.canonical(classic.styles())).isEqualTo(PhpArrays.canonical(recorded.get("styles")));
        assertThat(classic.bundle().themeHasThemeJson())
                .isEqualTo(recorded.get("theme_has_theme_json").asBoolean());
    }

    @Test
    void editorSettingsDefaultsFollowFromTheClassicSettings() throws IOException {
        JsonNode recorded = JSON.readTree(Path.of(
                        System.getProperty("quarkword.reactor.root", "../../.."),
                        "extensions/rest-wp-v2/runtime/src/main/resources/org/quarkword/restwp",
                        "editor-settings-defaults.json")
                .toFile());
        JsonNode derived = editorSettings(classic().settings());
        assertThat(recorded.properties()).hasSize(13);
        assertThat(PhpArrays.canonical(derived)).isEqualTo(PhpArrays.canonical(recorded));
    }

    /**
     * The editor settings WordPress derives from the global settings of a theme without supports: the keys moved out
     * of the features (custom colours, gradients, font sizes, line height, units, padding, custom spacing sizes), the
     * features without them, and each preset list of the custom origin, else the theme's, else the default's.
     */
    static JsonNode editorSettings(JsonNode settings) {
        ObjectNode out = JSON.createObjectNode();
        out.put("disableCustomColors", !settings.at("/color/custom").asBoolean());
        out.put(
                "disableCustomFontSizes",
                !settings.at("/typography/customFontSize").asBoolean());
        out.put("disableCustomGradients", !settings.at("/color/customGradient").asBoolean());
        out.put("disableLayoutStyles", false);
        out.set("enableCustomLineHeight", settings.at("/typography/lineHeight").deepCopy());
        out.set("enableCustomSpacing", settings.at("/spacing/padding").deepCopy());
        out.set("enableCustomUnits", settings.at("/spacing/units").deepCopy());
        ObjectNode features = settings.deepCopy();
        remove(features, "color", "custom");
        remove(features, "color", "customGradient");
        remove(features, "typography", "customFontSize");
        remove(features, "typography", "lineHeight");
        remove(features, "spacing", "units");
        remove(features, "spacing", "padding");
        remove(features, "spacing", "customSpacingSize");
        out.set("__experimentalFeatures", features);
        out.set("colors", presets(settings.at("/color/palette")));
        out.set("gradients", presets(settings.at("/color/gradients")));
        out.set("fontSizes", presets(settings.at("/typography/fontSizes")));
        out.put(
                "disableCustomSpacingSizes",
                !settings.at("/spacing/customSpacingSize").asBoolean());
        out.set("spacingSizes", presets(settings.at("/spacing/spacingSizes")));
        return out;
    }

    private static void remove(ObjectNode features, String group, String key) {
        if (features.get(group) instanceof ObjectNode node) {
            node.remove(key);
        }
    }

    private static JsonNode presets(JsonNode byOrigin) {
        for (String origin : List.of("custom", "theme", "default")) {
            if (byOrigin.has(origin)) {
                return byOrigin.get(origin).deepCopy();
            }
        }
        return BooleanNode.FALSE;
    }
}
