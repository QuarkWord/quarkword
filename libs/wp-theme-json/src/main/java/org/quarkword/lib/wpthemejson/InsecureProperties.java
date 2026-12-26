package org.quarkword.lib.wpthemejson;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.quarkword.lib.wpformatting.Formatting;
import org.quarkword.lib.wpkses.Kses;

/**
 * WordPress's sanitising of theme.json data it does not trust ({@code WP_Theme_JSON::remove_insecure_properties}),
 * which the global styles content filter applies to the user's styles. It keeps what WordPress keeps, its weaknesses
 * included: a value whose first {@code ;}-separated part is safe passes whole, a node holding {@code css} is kept as
 * it is for a user who may edit CSS, and the kept keys are rebuilt in WordPress's order rather than the input's.
 */
public final class InsecureProperties {

    /** The viewport style keys, in WordPress's order. */
    private static final List<String> VIEWPORTS = List.of("@" + Viewports.MOBILE, "@" + Viewports.TABLET);

    /** Properties WordPress checks outside the declaration table: the property, then the value's path. */
    private static final String[][] INDIRECT = {
        {"gap", "spacing", "blockGap"},
        {"column-gap", "spacing", "blockGap", "left"},
        {"row-gap", "spacing", "blockGap", "top"},
        {"max-width", "layout", "contentSize"},
        {"max-width", "layout", "wideSize"},
        {"background-image", "background", "backgroundImage", "url"},
        {"background-image", "background", "gradient"}
    };

    /** The settings that take only a boolean, kept when they hold one. */
    private static final String[][] BOOLEAN_SETTINGS = {
        {"lightbox", "enabled"}, {"lightbox", "allowEditing"}, {"blockVisibility", "allowEditing"}
    };

    /**
     * A preset kind as the check reads it: its path under a settings node, the key holding an item's value
     * ({@code null}: none, or the font size function for font sizes) and the CSS properties the value must be safe
     * for.
     */
    private record PresetKind(String[] path, String valueKey, boolean fontSize, String... properties) {}

    private static final List<PresetKind> PRESET_KINDS = List.of(
            new PresetKind(new String[] {"dimensions", "aspectRatios"}, "ratio", false, "aspect-ratio"),
            new PresetKind(
                    new String[] {"color", "palette"}, "color", false, "color", "background-color", "border-color"),
            new PresetKind(new String[] {"color", "gradients"}, "gradient", false, "background"),
            new PresetKind(new String[] {"color", "duotone"}, null, false, "filter"),
            new PresetKind(new String[] {"typography", "fontSizes"}, null, true, "font-size"),
            new PresetKind(new String[] {"typography", "fontFamilies"}, "fontFamily", false, "font-family"),
            new PresetKind(new String[] {"spacing", "spacingSizes"}, "size", false, "padding", "margin"),
            new PresetKind(new String[] {"shadow", "presets"}, "shadow", false, "box-shadow"),
            new PresetKind(new String[] {"border", "radiusSizes"}, "size", false, "border-radius"),
            new PresetKind(
                    new String[] {"dimensions", "dimensionSizes"}, "size", false, "width", "height", "min-height"));

    private InsecureProperties() {}

    /**
     * {@code WP_Theme_JSON::remove_insecure_properties($data, $origin)}: the data migrated to the latest schema and
     * filtered against it, then rebuilt from what passes the checks:
     *
     * <ul>
     *   <li>styles: per style node (the root, each element and pseudo class, each block with its viewports, pseudo
     *       classes, custom states and elements) only the declarations whose property and value pass
     *       {@link #isSafeDeclaration}, written back in WordPress's property order, and the safe text values of the
     *       gap, content and wide size and background image paths; a node holding {@code css} is kept whole when
     *       {@code canEditCss} (its element pseudo classes and viewports still checked); each block style variation
     *       with its inner blocks, elements and viewports checked the same way;
     *   <li>settings: per settings node only the presets keyed by origin whose name survives HTML escaping, whose slug
     *       survives {@code sanitize_html_class} and whose value is safe for every property of its kind, the safe text
     *       values of the indirect paths, the boolean-only settings that hold a boolean, and the viewport
     *       breakpoints; everything else (flat preset lists, {@code custom} and other settings) is dropped.
     * </ul>
     *
     * Every other top-level key the schema knows is kept as it is. Returns a new tree; {@code data} is not changed. A
     * preset item that is a string, where WordPress stops with a type error, is read as absent.
     *
     * @param canEditCss whether the current user has WordPress's {@code edit_css} capability
     */
    public static JsonNode remove(ThemeJsonEnvironment environment, JsonNode data, Origin origin, boolean canEditCss) {
        Objects.requireNonNull(environment, "environment");
        Objects.requireNonNull(data, "data");
        Objects.requireNonNull(origin, "origin");
        ObjectNode document = environment.sanitize((ObjectNode) ThemeJsonSchema.migrate(data, origin));
        ObjectNode sanitized = PhpArrays.NODES.objectNode();
        for (StyleNode node : StyleNodes.styleNodes(document, environment, true, false)) {
            styleNode(document, sanitized, node, canEditCss);
        }
        for (StyleNode node : StyleNodes.settingNodes(document, environment)) {
            JsonNode input = PhpArrays.getPath(document, node.path().toArray(String[]::new));
            if (PhpArrays.isEmpty(input) || !PhpArrays.isArray(input)) {
                continue;
            }
            ObjectNode output = settings(input);
            if (!output.isEmpty()) {
                PhpArrays.setPath(sanitized, output, node.path().toArray(String[]::new));
            }
        }
        for (String key : List.of("styles", "settings")) {
            JsonNode kept = PhpArrays.get(sanitized, key);
            if (PhpArrays.isEmpty(kept)) {
                document.remove(key);
            } else {
                document.set(key, kept);
            }
        }
        return document;
    }

    /**
     * {@code is_safe_css_declaration}: whether {@code safecss_filter_attr} keeps anything of
     * {@code "<property>: <value>"} once escaped for HTML. The filter keeps the safe parts of a value split at
     * {@code ;}, so a value whose first part is safe passes whole ({@code red;}body{x:y}, {@code </style>}), while a
     * single unsafe part fails ({@code url(javascript:alert(1))}, {@code "A}B", serif}).
     */
    public static boolean isSafeDeclaration(String property, String value) {
        Objects.requireNonNull(property, "property");
        Objects.requireNonNull(value, "value");
        return LayoutRules.isSafeDeclaration(property, value);
    }

    // styles

    /** One style node of the loop: its checked styles, then the block style variations it lists. */
    private static void styleNode(ObjectNode document, ObjectNode sanitized, StyleNode node, boolean canEditCss) {
        String[] path = node.path().toArray(String[]::new);
        JsonNode input = PhpArrays.getPath(document, path);
        if (PhpArrays.isEmpty(input) || !PhpArrays.isArray(input)) {
            return;
        }
        ObjectNode output = PhpArrays.isSet(PhpArrays.get(input, "css")) && canEditCss
                ? PhpArrays.asObject(PhpArrays.copy(input))
                : styles(input);
        String last = path[path.length - 1];
        for (String pseudo : StyleNodes.ELEMENT_PSEUDO.getOrDefault(last, List.of())) {
            JsonNode value = PhpArrays.get(input, pseudo);
            if (PhpArrays.isSet(value)) {
                output.set(pseudo, styles(value));
            }
        }
        List<String> blockPseudo = pseudoOf(node.name());
        for (String viewport : VIEWPORTS) {
            JsonNode value = PhpArrays.get(input, viewport);
            if (PhpArrays.isSet(value)) {
                output.set(viewport, viewport(value, blockPseudo, canEditCss));
            }
        }
        if (!output.isEmpty()) {
            PhpArrays.setPath(sanitized, output, path);
        }
        for (StyleNode variation : node.variations()) {
            String[] variationPath = variation.path().toArray(String[]::new);
            JsonNode variationInput = PhpArrays.getPath(document, variationPath);
            if (PhpArrays.isEmpty(variationInput) || !PhpArrays.isArray(variationInput)) {
                continue;
            }
            ObjectNode variationOutput = variation(variationInput, blockPseudo, canEditCss);
            if (!variationOutput.isEmpty()) {
                PhpArrays.setPath(sanitized, variationOutput, variationPath);
            }
        }
    }

    /**
     * {@code remove_insecure_styles}: the node's declarations (no settings, no {@code ref} resolved) whose property and
     * value are safe, each written back with the node's own value at the property's path unless that value is an
     * array; then the safe text values of the indirect paths.
     */
    private static ObjectNode styles(JsonNode input) {
        ObjectNode output = PhpArrays.NODES.objectNode();
        if (!PhpArrays.isArray(input)) {
            return output;
        }
        ObjectNode none = PhpArrays.NODES.objectNode();
        List<Rulesets.Declaration> declarations = StyleProperties.compute(
                input, none, StyleProperties.PROPERTIES, null, null, false, none, new ArrayList<>());
        for (Rulesets.Declaration declaration : declarations) {
            if (!isSafeDeclaration(declaration.name(), PhpArrays.toPhpString(declaration.value()))) {
                continue;
            }
            String[] path = StyleProperties.PROPERTIES.get(declaration.name()).toArray(String[]::new);
            JsonNode value = PhpArrays.getPath(input, path);
            if (!value.isMissingNode() && !PhpArrays.isArray(value)) {
                PhpArrays.setPath(output, value, path);
            }
        }
        indirect(input, output);
        return output;
    }

    /** The text values of the indirect paths that are safe for their property, written back at their paths. */
    private static void indirect(JsonNode input, ObjectNode output) {
        for (String[] row : INDIRECT) {
            String[] path = Arrays.copyOfRange(row, 1, row.length);
            JsonNode value = PhpArrays.getPath(input, path);
            if (value.isTextual() && isSafeDeclaration(row[0], value.textValue())) {
                PhpArrays.setPath(output, value, path);
            }
        }
    }

    /**
     * A viewport of a block, of a block style variation or of an element: its declarations, then its elements and
     * inner blocks when it has them, then the block's pseudo classes it styles, then its {@code css} as it is for a
     * user who may edit CSS.
     */
    private static ObjectNode viewport(JsonNode input, List<String> pseudo, boolean canEditCss) {
        ObjectNode output = styles(input);
        JsonNode elements = PhpArrays.get(input, "elements");
        if (PhpArrays.isSet(elements)) {
            output.set("elements", elements(elements));
        }
        JsonNode blocks = PhpArrays.get(input, "blocks");
        if (PhpArrays.isSet(blocks)) {
            output.set("blocks", innerBlocks(blocks));
        }
        pseudoClasses(input, output, pseudo);
        JsonNode css = PhpArrays.get(input, "css");
        if (canEditCss && PhpArrays.isSet(css)) {
            output.set("css", PhpArrays.copy(css));
        }
        return output;
    }

    /**
     * A block style variation: its declarations, its inner blocks, its elements, then its viewports ({@code css} only
     * in the viewports).
     */
    private static ObjectNode variation(JsonNode input, List<String> pseudo, boolean canEditCss) {
        ObjectNode output = styles(input);
        JsonNode blocks = PhpArrays.get(input, "blocks");
        if (PhpArrays.isSet(blocks)) {
            output.set("blocks", innerBlocks(blocks));
        }
        JsonNode elements = PhpArrays.get(input, "elements");
        if (PhpArrays.isSet(elements)) {
            output.set("elements", elements(elements));
        }
        for (String viewport : VIEWPORTS) {
            JsonNode value = PhpArrays.get(input, viewport);
            if (PhpArrays.isSet(value)) {
                output.set(viewport, viewport(value, pseudo, canEditCss));
            }
        }
        return output;
    }

    /**
     * The blocks inside a block style variation, each in the given order: its declarations, its elements, then its
     * viewports with their declarations and the block's pseudo classes (a viewport's elements are dropped).
     */
    private static ObjectNode innerBlocks(JsonNode blocks) {
        ObjectNode output = PhpArrays.NODES.objectNode();
        if (!PhpArrays.isArray(blocks)) {
            return output;
        }
        for (Iterator<Map.Entry<String, JsonNode>> it =
                        PhpArrays.asObject(blocks).fields();
                it.hasNext(); ) {
            Map.Entry<String, JsonNode> block = it.next();
            JsonNode input = block.getValue();
            List<String> pseudo = pseudoOf(block.getKey());
            ObjectNode inner = styles(input);
            JsonNode elements = PhpArrays.get(input, "elements");
            if (PhpArrays.isSet(elements)) {
                inner.set("elements", elements(elements));
            }
            for (String viewport : VIEWPORTS) {
                JsonNode value = PhpArrays.get(input, viewport);
                if (PhpArrays.isSet(value)) {
                    ObjectNode checked = styles(value);
                    pseudoClasses(value, checked, pseudo);
                    inner.set(viewport, checked);
                }
            }
            output.set(block.getKey(), inner);
        }
        return output;
    }

    /**
     * The elements of a block style variation, in WordPress's element order, each that is not empty with its
     * declarations, its pseudo classes and its viewports (an element with nothing safe is kept empty).
     */
    private static ObjectNode elements(JsonNode elements) {
        ObjectNode output = PhpArrays.NODES.objectNode();
        if (!PhpArrays.isArray(elements)) {
            return output;
        }
        for (String[] element : BlockMetadata.ELEMENTS) {
            JsonNode input = PhpArrays.get(elements, element[0]);
            if (PhpArrays.isEmpty(input)) {
                continue;
            }
            ObjectNode checked = styles(input);
            pseudoClasses(input, checked, StyleNodes.ELEMENT_PSEUDO.getOrDefault(element[0], List.of()));
            for (String viewport : VIEWPORTS) {
                JsonNode value = PhpArrays.get(input, viewport);
                if (PhpArrays.isSet(value)) {
                    checked.set(viewport, styles(value));
                }
            }
            output.set(element[0], checked);
        }
        return output;
    }

    private static void pseudoClasses(JsonNode input, ObjectNode output, List<String> pseudo) {
        for (String name : pseudo) {
            JsonNode value = PhpArrays.get(input, name);
            if (PhpArrays.isSet(value)) {
                output.set(name, styles(value));
            }
        }
    }

    private static List<String> pseudoOf(String blockName) {
        return blockName == null ? List.of() : StyleNodes.BLOCK_PSEUDO.getOrDefault(blockName, List.of());
    }

    // settings

    /**
     * {@code remove_insecure_settings}: the presets of every kind and origin that pass the checks (a list, items
     * renumbered), then the indirect values, the boolean-only settings and the viewport breakpoints.
     */
    private static ObjectNode settings(JsonNode input) {
        ObjectNode output = PhpArrays.NODES.objectNode();
        for (PresetKind kind : PRESET_KINDS) {
            for (Origin origin : Origin.values()) {
                String[] path = Arrays.copyOf(kind.path(), kind.path().length + 1);
                path[path.length - 1] = origin.key();
                JsonNode presets = PhpArrays.getPath(input, path);
                if (!PhpArrays.isArray(presets)) {
                    continue;
                }
                ArrayNode kept = PhpArrays.NODES.arrayNode();
                for (JsonNode preset : PhpArrays.values(presets)) {
                    if (presetIsSafe(kind, preset)) {
                        kept.add(PhpArrays.copy(preset));
                    }
                }
                if (!kept.isEmpty()) {
                    PhpArrays.setPath(output, kept, path);
                }
            }
        }
        indirect(input, output);
        for (String[] path : BOOLEAN_SETTINGS) {
            JsonNode value = PhpArrays.getPath(input, path);
            if (value.isBoolean()) {
                PhpArrays.setPath(output, value, path);
            }
        }
        JsonNode viewport = PhpArrays.get(input, "viewport");
        if (PhpArrays.isSet(viewport)) {
            output.set("viewport", PhpArrays.copy(viewport));
        }
        return output;
    }

    /**
     * A preset item passes when its name is a text that HTML escaping leaves as it is, its slug passes
     * {@code sanitize_html_class} unchanged and its value is safe for every property of its kind (a missing value
     * reads as the empty text, which is safe).
     */
    private static boolean presetIsSafe(PresetKind kind, JsonNode preset) {
        if (!PhpArrays.isArray(preset)) {
            // a string item stops WordPress with a type error; any other scalar has neither name nor slug
            return false;
        }
        JsonNode name = PhpArrays.get(preset, "name");
        if (!name.isTextual() || !Kses.escAttr(Kses.escAttr(name.textValue())).equals(name.textValue())) {
            return false;
        }
        if (!slugIsClean(PhpArrays.get(preset, "slug"))) {
            return false;
        }
        JsonNode value = PhpArrays.NODES.nullNode();
        if (kind.valueKey() != null && PhpArrays.isSet(PhpArrays.get(preset, kind.valueKey()))) {
            value = PhpArrays.get(preset, kind.valueKey());
        } else if (kind.fontSize()) {
            ObjectNode none = PhpArrays.NODES.objectNode();
            value = FluidTypography.sizeNode(preset, none, none, new ArrayList<>());
        }
        String text = PhpArrays.toPhpString(value);
        for (String property : kind.properties()) {
            if (!isSafeDeclaration(property, text)) {
                return false;
            }
        }
        return true;
    }

    /**
     * {@code sanitize_html_class($slug) === $slug}: a text made only of ASCII letters, digits, {@code _} and
     * {@code -}; an array whose values are all such texts (PHP's replacement maps an array value by value).
     */
    private static boolean slugIsClean(JsonNode slug) {
        if (slug.isTextual()) {
            return Formatting.sanitizeHtmlClass(slug.textValue()).equals(slug.textValue());
        }
        if (!PhpArrays.isArray(slug)) {
            return false;
        }
        for (JsonNode value : PhpArrays.values(slug)) {
            if (!value.isTextual()
                    || !Formatting.sanitizeHtmlClass(value.textValue()).equals(value.textValue())) {
                return false;
            }
        }
        return true;
    }
}
