package org.quarkword.restwp.runtime.wpv2;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.BooleanNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.List;
import java.util.Optional;
import org.quarkword.core.theme.EditorThemeAssets.EditorStyleFile;
import org.quarkword.core.theme.GlobalStylesData.EditorDuotone;
import org.quarkword.core.theme.GlobalStylesData.EditorStyleEntry;
import org.quarkword.core.theme.ThemeSupportSet;
import org.quarkword.restwp.runtime.RestJson;

/**
 * The keys of the block editor's settings that WordPress's {@code get_block_editor_settings} derives from the site's
 * global styles and theme, each placed by {@link EditorSettings} where WordPress puts it:
 *
 * <ul>
 *   <li>the classic preset supports ({@code editor-color-palette}, {@code editor-font-sizes},
 *       {@code editor-gradient-presets}, {@code editor-spacing-sizes}) give {@code colors}, {@code fontSizes},
 *       {@code gradients} and {@code spacingSizes} their early places, before {@code availableTemplates};
 *   <li>{@code styles}: the global styles entries (the variables, the preset classes and the styles, each only when it
 *       holds CSS), the Customizer's entry (always empty: QuarkWord has no Customizer), the global styles custom CSS,
 *       the theme's editor style files, then the duotone filter's SVG filters and preset variables;
 *   <li>{@code __experimentalFeatures}: the merged settings of every origin without the keys moved out of them, and
 *       the preset lists ({@code colors}, {@code gradients}, {@code fontSizes}, {@code spacingSizes}), each the
 *       {@code custom} origin's list, else the {@code theme} origin's, else the {@code default} origin's;
 *   <li>the moved keys: {@code color.custom} as {@code disableCustomColors} (negated), {@code color.customGradient}
 *       as {@code disableCustomGradients} (negated), {@code typography.customFontSize} as
 *       {@code disableCustomFontSizes} (negated), {@code typography.lineHeight} as {@code enableCustomLineHeight},
 *       {@code spacing.units} as {@code enableCustomUnits}, {@code spacing.padding} as {@code enableCustomSpacing},
 *       {@code spacing.customSpacingSize} as {@code disableCustomSpacingSizes} (negated); each only when set;
 *   <li>{@code defaultTemplatePartAreas}: the four template part areas, for a block theme supporting
 *       {@code block-templates}.
 * </ul>
 *
 * <p>Nothing here keeps state: each method builds new nodes from what it is given.
 */
final class EditorThemeSettings {

    /** The classic preset supports and the setting each fills, in the order WordPress sets them. */
    static final List<String[]> CLASSIC_PRESETS = List.of(
            new String[] {"editor-color-palette", "colors"},
            new String[] {"editor-font-sizes", "fontSizes"},
            new String[] {"editor-gradient-presets", "gradients"},
            new String[] {"editor-spacing-sizes", "spacingSizes"});

    /** The merged settings' preset lists: group, key, setting, in the order WordPress sets them. */
    private static final List<String[]> PRESETS = List.of(
            new String[] {"color", "palette", "colors"},
            new String[] {"color", "gradients", "gradients"},
            new String[] {"typography", "fontSizes", "fontSizes"});

    /** The keys moved out of the merged settings: group, key, setting, whether it is negated, in WordPress's order. */
    private static final List<Object[]> MOVED = List.of(
            new Object[] {"color", "custom", "disableCustomColors", true},
            new Object[] {"color", "customGradient", "disableCustomGradients", true},
            new Object[] {"typography", "customFontSize", "disableCustomFontSizes", true},
            new Object[] {"typography", "lineHeight", "enableCustomLineHeight", false},
            new Object[] {"spacing", "units", "enableCustomUnits", false},
            new Object[] {"spacing", "padding", "enableCustomSpacing", false},
            new Object[] {"spacing", "customSpacingSize", "disableCustomSpacingSizes", true});

    /** The four template part areas: area, label, icon, tag and description, as WordPress defines them. */
    private static final List<String[]> AREAS = List.of(
            new String[] {
                "uncategorized",
                "General",
                "layout",
                "div",
                "General templates often perform a specific role like displaying post content, and are not tied to"
                        + " any particular area."
            },
            new String[] {
                "header",
                "Header",
                "header",
                "header",
                "The Header template defines a page area that typically contains a title, logo, and main navigation."
            },
            new String[] {
                "footer",
                "Footer",
                "footer",
                "footer",
                "The Footer template defines a page area that typically contains site credits, social links, or any"
                        + " other combination of blocks."
            },
            new String[] {
                "navigation-overlay",
                "Navigation Overlay",
                "navigation-overlay",
                "div",
                "The Navigation Overlay template defines an overlay area that typically contains navigation links"
                        + " and can be toggled open and closed."
            });

    private EditorThemeSettings() {}

    /**
     * The early places of the classic preset supports the theme declares: each setting set to the support's first
     * argument ({@code true} for a support declared without one); a support whose argument list is empty sets nothing.
     * The merged settings' lists replace these values later, in place.
     */
    static void classicPresets(ObjectNode settings, ThemeSupportSet theme) {
        for (String[] preset : CLASSIC_PRESETS) {
            Optional<JsonNode> stored = theme.get(preset[0]);
            if (stored.isEmpty()) {
                continue;
            }
            JsonNode value = stored.get();
            if (value.isArray()) {
                if (value.isEmpty()) {
                    continue;
                }
                settings.set(preset[1], value.get(0));
            } else {
                settings.set(preset[1], value);
            }
        }
    }

    /**
     * The {@code styles} list: {@code globalStyles} (the global styles entries with the custom CSS entry last), the
     * Customizer's empty entry before that last one, the editor style files, then the two duotone entries.
     */
    static ArrayNode styles(List<EditorStyleEntry> globalStyles, List<EditorStyleFile> files, EditorDuotone duotone) {
        ArrayNode styles = RestJson.NODES.arrayNode();
        for (int i = 0; i < globalStyles.size(); i++) {
            if (i == globalStyles.size() - 1) {
                entry(styles, "", "user", false);
            }
            EditorStyleEntry entry = globalStyles.get(i);
            entry(styles, entry.css(), entry.type(), entry.isGlobalStyles());
        }
        if (globalStyles.isEmpty()) {
            entry(styles, "", "user", false);
        }
        for (EditorStyleFile file : files) {
            ObjectNode style = styles.addObject();
            style.put("css", file.css());
            style.put("baseURL", file.baseUrl());
            style.put("__unstableType", "theme");
            style.put("isGlobalStyles", false);
        }
        ObjectNode svgs = styles.addObject();
        svgs.put("assets", duotone.svgs());
        svgs.put("__unstableType", "svgs");
        svgs.put("isGlobalStyles", false);
        entry(styles, duotone.css(), "presets", false);
        return styles;
    }

    private static void entry(ArrayNode styles, String css, String type, boolean global) {
        ObjectNode style = styles.addObject();
        style.put("css", css);
        style.put("__unstableType", type);
        style.put("isGlobalStyles", global);
    }

    /**
     * Sets {@code __experimentalFeatures} from {@code globalSettings}, then the preset lists and the moved keys, as
     * WordPress sets them: a key the settings already hold keeps its place; a new one goes last.
     */
    static void fromGlobalSettings(ObjectNode settings, JsonNode globalSettings) {
        ObjectNode features = globalSettings != null && globalSettings.isObject()
                ? (ObjectNode) globalSettings.deepCopy()
                : RestJson.NODES.objectNode();
        settings.set("__experimentalFeatures", features);
        for (String[] preset : PRESETS) {
            byOrigin(features.path(preset[0]).get(preset[1])).ifPresent(list -> settings.set(preset[2], list));
        }
        for (Object[] moved : MOVED) {
            JsonNode group = features.get((String) moved[0]);
            if (!(group instanceof ObjectNode object) || !set(object.get((String) moved[1]))) {
                continue;
            }
            JsonNode value = object.remove((String) moved[1]);
            settings.set(
                    (String) moved[2], (Boolean) moved[3] ? BooleanNode.valueOf(!phpTrue(value)) : value.deepCopy());
        }
        byOrigin(features.path("spacing").get("spacingSizes")).ifPresent(list -> settings.set("spacingSizes", list));
    }

    /**
     * A preset list as WordPress picks it from its origins: the {@code custom} origin's, else the {@code theme}
     * origin's, else the {@code default} origin's (null when there is none); nothing when the presets are not set.
     */
    static Optional<JsonNode> byOrigin(JsonNode byOrigin) {
        if (!set(byOrigin)) {
            return Optional.empty();
        }
        for (String origin : List.of("custom", "theme")) {
            JsonNode list = byOrigin.get(origin);
            if (set(list)) {
                return Optional.of(list.deepCopy());
            }
        }
        JsonNode fallback = byOrigin.get("default");
        return Optional.of(fallback == null ? RestJson.NODES.nullNode() : fallback.deepCopy());
    }

    /** The four template part areas WordPress offers a block theme's editor. */
    static ArrayNode templatePartAreas() {
        ArrayNode areas = RestJson.NODES.arrayNode();
        for (String[] area : AREAS) {
            ObjectNode entry = areas.addObject();
            entry.put("area", area[0]);
            entry.put("label", area[1]);
            entry.put("description", area[4]);
            entry.put("icon", area[2]);
            entry.put("area_tag", area[3]);
        }
        return areas;
    }

    /** PHP's {@code isset}: present and not null. */
    private static boolean set(JsonNode value) {
        return value != null && !value.isNull() && !value.isMissingNode();
    }

    /** PHP's truth of a JSON value, for the negated moved keys. */
    private static boolean phpTrue(JsonNode value) {
        if (value.isBoolean()) {
            return value.booleanValue();
        }
        if (value.isNumber()) {
            return value.doubleValue() != 0;
        }
        if (value.isTextual()) {
            return !value.textValue().isEmpty() && !value.textValue().equals("0");
        }
        return !value.isEmpty();
    }
}
