package org.quarkword.lib.wpthemejson;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.BooleanNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.Iterator;
import java.util.Map;
import java.util.Objects;

/**
 * The theme-origin object WordPress builds from a theme's declared theme supports, for every theme: classic editor
 * settings converted to theme.json settings, plus, for a theme without a {@code theme.json}, the {@code default*}
 * switches, the link colour, border and appearance tools.
 */
public final class ThemeSupportsData {

    /** The units a theme declaring {@code custom-units} without a list allows. */
    private static final String[] DEFAULT_UNITS = {"px", "em", "rem", "vh", "vw", "%"};

    private ThemeSupportsData() {}

    /**
     * {@code get_classic_theme_supports_block_editor_settings()}: the editor settings the declared theme supports give.
     * Each entry maps a theme support name to what {@code get_theme_support} answers for it (a support declared
     * without arguments is {@code true}, one declared with arguments is the list of them); a missing name or
     * {@code false} is a support the theme does not declare. Returns a new tree.
     */
    public static JsonNode editorSettings(Map<String, JsonNode> supports) {
        Objects.requireNonNull(supports, "supports");
        ObjectNode out = PhpArrays.NODES.objectNode();
        out.set("disableCustomColors", support(supports, "disable-custom-colors"));
        out.set("disableCustomFontSizes", support(supports, "disable-custom-font-sizes"));
        out.set("disableCustomGradients", support(supports, "disable-custom-gradients"));
        out.set("disableLayoutStyles", support(supports, "disable-layout-styles"));
        out.set("enableCustomLineHeight", support(supports, "custom-line-height"));
        out.set("enableCustomSpacing", support(supports, "custom-spacing"));
        out.set("enableCustomUnits", support(supports, "custom-units"));
        presets(out, "colors", supports, "editor-color-palette");
        presets(out, "fontSizes", supports, "editor-font-sizes");
        presets(out, "gradients", supports, "editor-gradient-presets");
        presets(out, "spacingSizes", supports, "editor-spacing-sizes");
        return out;
    }

    /**
     * The theme-origin document WordPress builds from the declared theme supports ({@link #editorSettings} converted
     * by {@code WP_Theme_JSON::get_from_editor_settings}). Without a {@code theme.json} in the theme or its parent
     * ({@code hasThemeJson} false) it also holds {@code defaultPalette}, {@code defaultGradients},
     * {@code defaultFontSizes} and {@code defaultSpacingSizes} (true unless the theme declares such presets without
     * the matching {@code default-*} support), {@code shadow.defaultPresets: false}, the link colour
     * ({@code link-color}), the four border settings ({@code border}) and {@code appearanceTools}
     * ({@code appearance-tools}). Supports use the form of {@link #editorSettings}.
     */
    public static ThemeJson toThemeJson(
            ThemeJsonEnvironment environment, Map<String, JsonNode> supports, boolean hasThemeJson) {
        Objects.requireNonNull(environment, "environment");
        ObjectNode data = fromEditorSettings(editorSettings(supports));
        if (!hasThemeJson) {
            ObjectNode settings = (ObjectNode) data.get("settings");
            ObjectNode color = (ObjectNode) settings.get("color");
            ObjectNode typography = (ObjectNode) settings.get("typography");
            ObjectNode spacing = (ObjectNode) settings.get("spacing");
            color.put("defaultPalette", defaults(color, "palette", supports, "default-color-palette"));
            color.put("defaultGradients", defaults(color, "gradients", supports, "default-gradient-presets"));
            typography.put("defaultFontSizes", defaults(typography, "fontSizes", supports, "default-font-sizes"));
            spacing.put("defaultSpacingSizes", defaults(spacing, "spacingSizes", supports, "default-spacing-sizes"));
            settings.putObject("shadow").put("defaultPresets", false);
            if (declared(supports, "link-color")) {
                color.put("link", true);
            }
            if (declared(supports, "border")) {
                settings.putObject("border")
                        .put("color", true)
                        .put("radius", true)
                        .put("style", true)
                        .put("width", true);
            }
            if (declared(supports, "appearance-tools")) {
                settings.put("appearanceTools", true);
            }
        }
        return environment.create(data, Origin.THEME);
    }

    /** {@code WP_Theme_JSON::get_from_editor_settings}: classic editor settings as a theme.json document. */
    static ObjectNode fromEditorSettings(JsonNode editor) {
        ObjectNode out = PhpArrays.NODES.objectNode();
        out.put("version", ThemeJsonSchema.LATEST);
        ObjectNode settings = out.putObject("settings");
        ObjectNode color = settings.putObject("color");
        ObjectNode typography = settings.putObject("typography");
        ObjectNode spacing = settings.putObject("spacing");
        color.put("custom", PhpArrays.isEmpty(PhpArrays.get(editor, "disableCustomColors")));
        color.put("customGradient", PhpArrays.isEmpty(PhpArrays.get(editor, "disableCustomGradients")));
        copyIfSet(editor, "colors", color, "palette");
        copyIfSet(editor, "gradients", color, "gradients");
        typography.put("customFontSize", PhpArrays.isEmpty(PhpArrays.get(editor, "disableCustomFontSizes")));
        typography.set("lineHeight", orNull(PhpArrays.get(editor, "enableCustomLineHeight")));
        JsonNode fontSizes = PhpArrays.get(editor, "fontSizes");
        if (PhpArrays.isSet(fontSizes)) {
            typography.set("fontSizes", pixelSizes(fontSizes));
        }
        JsonNode units = PhpArrays.get(editor, "enableCustomUnits");
        if (units.isBoolean() && units.booleanValue()) {
            ArrayNode list = spacing.putArray("units");
            for (String unit : DEFAULT_UNITS) {
                list.add(unit);
            }
        } else {
            spacing.set("units", orNull(units));
        }
        spacing.set("padding", orNull(PhpArrays.get(editor, "enableCustomSpacing")));
        copyIfSet(editor, "spacingSizes", spacing, "spacingSizes");
        return out;
    }

    /** Font sizes with a numeric size written in pixels ({@code 15} becomes {@code "15px"}). */
    private static JsonNode pixelSizes(JsonNode fontSizes) {
        JsonNode out = PhpArrays.copy(fontSizes);
        if (!PhpArrays.isArray(out)) {
            return out;
        }
        for (Iterator<Map.Entry<String, JsonNode>> it = entries(out); it.hasNext(); ) {
            JsonNode item = it.next().getValue();
            // a text item stops WordPress (read as is here); other scalars have no size
            if (item.isObject()) {
                JsonNode size = item.get("size");
                if (size != null && SpacingSizes.isNumeric(size)) {
                    ((ObjectNode) item).put("size", PhpArrays.toPhpString(size) + "px");
                }
            }
        }
        return out;
    }

    private static Iterator<Map.Entry<String, JsonNode>> entries(JsonNode array) {
        return PhpArrays.asObject(array).fields();
    }

    /** {@code get_theme_support($name)}: false when the theme does not declare it. */
    private static JsonNode support(Map<String, JsonNode> supports, String name) {
        JsonNode value = supports.get(name);
        return value == null ? BooleanNode.FALSE : PhpArrays.copy(value);
    }

    /** {@code current_theme_supports($name)}. */
    private static boolean declared(Map<String, JsonNode> supports, String name) {
        JsonNode value = supports.get(name);
        return value != null && !(value.isBoolean() && !value.booleanValue());
    }

    /** {@code current( (array) get_theme_support( $name ) )}, set unless it is {@code false}. */
    private static void presets(ObjectNode out, String key, Map<String, JsonNode> supports, String name) {
        JsonNode value = support(supports, name);
        JsonNode first;
        if (PhpArrays.isArray(value)) {
            first = value.isEmpty() ? BooleanNode.FALSE : value.elements().next();
        } else {
            // (array) null is an empty array
            first = value.isNull() ? BooleanNode.FALSE : value;
        }
        if (!(first.isBoolean() && !first.booleanValue())) {
            out.set(key, PhpArrays.copy(first));
        }
    }

    private static boolean defaults(ObjectNode group, String presetKey, Map<String, JsonNode> supports, String name) {
        return !PhpArrays.isSet(PhpArrays.get(group, presetKey)) || declared(supports, name);
    }

    private static void copyIfSet(JsonNode from, String fromKey, ObjectNode to, String toKey) {
        JsonNode value = PhpArrays.get(from, fromKey);
        if (PhpArrays.isSet(value)) {
            to.set(toKey, PhpArrays.copy(value));
        }
    }

    private static JsonNode orNull(JsonNode value) {
        return value.isMissingNode() ? PhpArrays.NODES.nullNode() : PhpArrays.copy(value);
    }
}
