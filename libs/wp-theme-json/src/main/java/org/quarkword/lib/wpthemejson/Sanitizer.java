package org.quarkword.lib.wpthemejson;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.ArrayDeque;
import java.util.Collections;
import java.util.Deque;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiFunction;

/**
 * The constructor's cleaning steps after migration: block style variations shared at the top level are copied to the
 * blocks that register them; the document is filtered against the theme.json schema ({@code var:} values rewritten as
 * custom properties, the viewport breakpoints checked); {@code appearanceTools} turns on its settings; preset lists
 * are keyed by the document's origin. The schema depends on the registered blocks, their style variation names and
 * WordPress's elements, so an environment builds it once.
 */
final class Sanitizer {

    /** The keys a document keeps at the top level. */
    static final List<String> TOP_LEVEL_KEYS = List.of(
            "blockTypes",
            "customTemplates",
            "description",
            "patterns",
            "settings",
            "slug",
            "styles",
            "templateParts",
            "title",
            "version");

    /** The settings {@code appearanceTools} turns on where they are not set, in order. */
    static final String[][] APPEARANCE_TOOLS = {
        {"background", "backgroundImage"},
        {"background", "backgroundSize"},
        {"background", "gradient"},
        {"border", "color"},
        {"border", "radius"},
        {"border", "style"},
        {"border", "width"},
        {"color", "link"},
        {"color", "heading"},
        {"color", "button"},
        {"color", "caption"},
        {"dimensions", "aspectRatio"},
        {"dimensions", "height"},
        {"dimensions", "minHeight"},
        {"dimensions", "minWidth"},
        {"dimensions", "width"},
        {"position", "sticky"},
        {"spacing", "blockGap"},
        {"spacing", "margin"},
        {"spacing", "padding"},
        {"typography", "lineHeight"},
        {"typography", "textColumns"}
    };

    /** The preset kinds, each a path under a settings node, in WordPress's order. */
    static final String[][] PRESETS = {
        {"dimensions", "aspectRatios"},
        {"color", "palette"},
        {"color", "gradients"},
        {"color", "duotone"},
        {"typography", "fontSizes"},
        {"typography", "fontFamilies"},
        {"spacing", "spacingSizes"},
        {"shadow", "presets"},
        {"border", "radiusSizes"},
        {"dimensions", "dimensionSizes"}
    };

    /** The style properties of any style node: groups with their keys, or {@code null} for a value of any shape. */
    private static final Object[][] STYLES = {
        {
            "background",
            List.of(
                    "backgroundImage",
                    "backgroundPosition",
                    "backgroundRepeat",
                    "backgroundSize",
                    "backgroundAttachment",
                    "gradient")
        },
        {"border", List.of("color", "radius", "style", "width", "top", "right", "bottom", "left")},
        {"color", List.of("background", "gradient", "text")},
        {"dimensions", List.of("aspectRatio", "height", "minHeight", "minWidth", "width")},
        {"filter", List.of("duotone")},
        {"outline", List.of("color", "offset", "style", "width")},
        {"shadow", null},
        {"spacing", List.of("margin", "padding", "blockGap")},
        {
            "typography",
            List.of(
                    "fontFamily",
                    "fontSize",
                    "fontStyle",
                    "fontWeight",
                    "letterSpacing",
                    "lineHeight",
                    "textAlign",
                    "textColumns",
                    "textDecoration",
                    "textIndent",
                    "textShadow",
                    "textTransform",
                    "writingMode")
        },
        {"css", null}
    };

    /** The settings of the root and of each block; {@code true} marks a setting that only takes a boolean. */
    private static final Object[][] SETTINGS = {
        {"appearanceTools", null},
        {"useRootPaddingAwareAlignments", null},
        {"background", List.of("backgroundImage", "backgroundSize", "gradient")},
        {"border", List.of("color", "radius", "radiusSizes", "style", "width")},
        {
            "color",
            List.of(
                    "background",
                    "custom",
                    "customDuotone",
                    "customGradient",
                    "defaultDuotone",
                    "defaultGradients",
                    "defaultPalette",
                    "duotone",
                    "gradients",
                    "link",
                    "heading",
                    "button",
                    "caption",
                    "palette",
                    "text")
        },
        {"custom", null},
        {
            "dimensions",
            List.of(
                    "aspectRatio",
                    "aspectRatios",
                    "defaultAspectRatios",
                    "dimensionSizes",
                    "height",
                    "minHeight",
                    "minWidth",
                    "width")
        },
        {"layout", List.of("contentSize", "wideSize", "allowEditing", "allowCustomContentAndWideSize")},
        {"lightbox", Map.of("enabled", true, "allowEditing", true)},
        {"position", List.of("fixed", "sticky")},
        {"blockVisibility", Map.of("allowEditing", true)},
        {
            "spacing",
            List.of(
                    "customSpacingSize",
                    "defaultSpacingSizes",
                    "spacingSizes",
                    "spacingScale",
                    "blockGap",
                    "margin",
                    "padding",
                    "units")
        },
        {"shadow", List.of("presets", "defaultPresets")},
        {
            "typography",
            List.of(
                    "fluid",
                    "customFontSize",
                    "defaultFontSizes",
                    "dropCap",
                    "fontFamilies",
                    "fontSizes",
                    "fontStyle",
                    "fontWeight",
                    "letterSpacing",
                    "lineHeight",
                    "textAlign",
                    "textColumns",
                    "textDecoration",
                    "textIndent",
                    "textTransform",
                    "writingMode")
        },
        {"viewport", List.of("mobile", "tablet")}
    };

    /** The keys of a font family and of one of its faces in the root settings. */
    private static final List<String> FONT_FAMILY = List.of("fontFamily", "name", "slug", "fontFace");

    private static final List<String> FONT_FACE = List.of(
            "ascentOverride",
            "descentOverride",
            "fontDisplay",
            "fontFamily",
            "fontFeatureSettings",
            "fontStyle",
            "fontStretch",
            "fontVariationSettings",
            "fontWeight",
            "lineGapOverride",
            "sizeAdjust",
            "src",
            "unicodeRange");

    /** Pseudo selectors per element and per block, and the custom states per block. */
    private static final List<String> ELEMENT_PSEUDO =
            List.of(":link", ":any-link", ":visited", ":hover", ":focus", ":focus-visible", ":active");

    private static final Map<String, List<String>> ELEMENT_PSEUDO_BY_ELEMENT =
            Map.of("link", ELEMENT_PSEUDO, "button", ELEMENT_PSEUDO);
    private static final List<String> BLOCK_PSEUDO = List.of(":hover", ":focus", ":focus-visible", ":active");
    private static final Map<String, List<String>> BLOCK_PSEUDO_BY_BLOCK =
            Map.of("core/button", BLOCK_PSEUDO, "core/navigation-link", BLOCK_PSEUDO);
    private static final Map<String, List<String>> STATES_BY_BLOCK =
            Map.of("core/navigation-link", List.of("-current"));

    private Sanitizer() {}

    /** A schema node: a value of any shape, a boolean, or an array whose keys each have a schema. */
    static final class Schema {

        static final Schema ANY = new Schema(Map.of());
        static final Schema BOOLEAN = new Schema(Map.of());

        private final Map<String, Schema> keys;

        private Schema(Map<String, Schema> keys) {
            this.keys = keys;
        }

        static Schema of(Map<String, Schema> keys) {
            return new Schema(Collections.unmodifiableMap(new LinkedHashMap<>(keys)));
        }

        boolean isArray() {
            return this != ANY && this != BOOLEAN;
        }

        Schema key(String key) {
            return keys.get(key);
        }
    }

    /** The schemas of a document's {@code settings} and {@code styles} for one set of registered blocks. */
    record Schemas(Schema settings, Schema styles) {}

    /**
     * Builds the schemas for the registered blocks, in order, and the viewport style keys a document may use: one
     * {@code @<name>} per breakpoint its {@code settings.viewport} keeps (both by default), and the variation names
     * it gives under each block ({@code styles.blocks.<block>.variations}).
     */
    static Schemas schemas(
            List<BlockMetadata> blocks, List<String> viewportKeys, Map<String, Set<String>> variationNames) {
        Schema style = Schema.of(groups(STYLES));
        Map<String, Schema> elements = new LinkedHashMap<>();
        for (String[] element : BlockMetadata.ELEMENTS) {
            Map<String, Schema> e = new LinkedHashMap<>(style.keys);
            put(e, ELEMENT_PSEUDO_BY_ELEMENT.getOrDefault(element[0], List.of()), style);
            put(e, viewportKeys, style);
            elements.put(element[0], Schema.of(e));
        }
        Schema elementsSchema = Schema.of(elements);

        Map<String, Schema> inner = new LinkedHashMap<>();
        Map<String, Map<String, Schema>> innerByBlock = new LinkedHashMap<>();
        for (BlockMetadata block : blocks) {
            List<String> pseudo = BLOCK_PSEUDO_BY_BLOCK.getOrDefault(block.name(), List.of());
            Map<String, Schema> viewport = new LinkedHashMap<>(style.keys);
            viewport.put("elements", elementsSchema);
            put(viewport, pseudo, style);
            Map<String, Schema> state = new LinkedHashMap<>(style.keys);
            put(state, pseudo, style);
            Map<String, Schema> b = new LinkedHashMap<>(style.keys);
            b.put("elements", elementsSchema);
            put(b, pseudo, style);
            put(b, STATES_BY_BLOCK.getOrDefault(block.name(), List.of()), Schema.of(state));
            put(b, viewportKeys, Schema.of(viewport));
            innerByBlock.put(block.name(), b);
            inner.put(block.name(), Schema.of(b));
        }
        Schema innerBlocks = Schema.of(inner);

        // Each block's variations take the names the document gives under that block (and the block registers). A
        // variation's viewport sees the blocks as they stand when its own block comes in registration order: the blocks
        // before it already carry their variations, this one and those after it do not.
        Map<String, Schema> styleBlocks = new LinkedHashMap<>();
        Map<String, Schema> seen = new LinkedHashMap<>(inner);
        for (BlockMetadata block : blocks) {
            List<String> pseudo = BLOCK_PSEUDO_BY_BLOCK.getOrDefault(block.name(), List.of());
            Map<String, Schema> variationViewport = new LinkedHashMap<>(style.keys);
            variationViewport.put("elements", elementsSchema);
            variationViewport.put("blocks", Schema.of(seen));
            put(variationViewport, pseudo, style);
            Map<String, Schema> variation = new LinkedHashMap<>(style.keys);
            variation.put("elements", elementsSchema);
            variation.put("blocks", innerBlocks);
            put(variation, pseudo, style);
            put(variation, viewportKeys, Schema.of(variationViewport));
            Schema variationSchema = Schema.of(variation);
            Map<String, Schema> variations = new LinkedHashMap<>();
            for (String name : variationNames.getOrDefault(block.name(), Set.of())) {
                if (block.styleVariations().containsKey(name)) {
                    variations.put(name, variationSchema);
                }
            }
            Map<String, Schema> b = new LinkedHashMap<>(innerByBlock.get(block.name()));
            b.put("variations", Schema.of(variations));
            Schema blockSchema = Schema.of(b);
            styleBlocks.put(block.name(), blockSchema);
            seen.put(block.name(), blockSchema);
        }
        Map<String, Schema> styles = new LinkedHashMap<>(style.keys);
        styles.put("elements", elementsSchema);
        styles.put("blocks", Schema.of(styleBlocks));

        Map<String, Schema> blockSettings = groups(SETTINGS);
        blockSettings.remove("viewport");
        blockSettings.remove("blockVisibility");
        Schema blockSettingsSchema = Schema.of(blockSettings);
        Map<String, Schema> settingsBlocks = new LinkedHashMap<>();
        for (BlockMetadata block : blocks) {
            settingsBlocks.put(block.name(), blockSettingsSchema);
        }
        Map<String, Schema> settings = groups(SETTINGS);
        Map<String, Schema> typography = new LinkedHashMap<>(settings.get("typography").keys);
        typography.put("fontFamilies", fontFamilies());
        settings.put("typography", Schema.of(typography));
        settings.put("blocks", Schema.of(settingsBlocks));
        return new Schemas(Schema.of(settings), Schema.of(styles));
    }

    /** The root {@code fontFamilies}: a list of families, or lists keyed by origin. */
    private static Schema fontFamilies() {
        Map<String, Schema> face = new LinkedHashMap<>();
        put(face, FONT_FACE, Schema.ANY);
        Map<String, Schema> family = new LinkedHashMap<>();
        put(family, FONT_FAMILY, Schema.ANY);
        family.put("fontFace", Schema.of(Map.of("0", Schema.of(face))));
        Schema familySchema = Schema.of(family);
        Map<String, Schema> out = new LinkedHashMap<>();
        out.put("0", familySchema);
        for (Origin origin : Origin.values()) {
            out.put(origin.key(), Schema.of(Map.of("0", familySchema)));
        }
        return Schema.of(out);
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Schema> groups(Object[][] table) {
        Map<String, Schema> out = new LinkedHashMap<>();
        for (Object[] row : table) {
            Object keys = row[1];
            if (keys == null) {
                out.put((String) row[0], Schema.ANY);
            } else if (keys instanceof List<?> list) {
                Map<String, Schema> group = new LinkedHashMap<>();
                put(group, (List<String>) list, Schema.ANY);
                out.put((String) row[0], Schema.of(group));
            } else {
                Map<String, Schema> group = new LinkedHashMap<>();
                ((Map<String, Boolean>) keys).keySet().stream().sorted().forEach(k -> group.put(k, Schema.BOOLEAN));
                out.put((String) row[0], Schema.of(group));
            }
        }
        return out;
    }

    private static void put(Map<String, Schema> map, List<String> keys, Schema schema) {
        for (String key : keys) {
            map.put(key, schema);
        }
    }

    // the constructor's steps

    /**
     * Copies each {@code styles.variations.<name>} to {@code styles.blocks.<block>.variations.<name>} of every block
     * registering that style, under the block's own data for it (which wins key by key), and removes
     * {@code styles.variations}. Data that is not an array is read as none (WordPress stops with a type error).
     */
    static void unwrapSharedVariations(ObjectNode data, List<BlockMetadata> blocks) {
        JsonNode styles = data.get("styles");
        if (styles == null || !styles.isObject()) {
            return;
        }
        JsonNode shared = styles.get("variations");
        if (shared == null || PhpArrays.isEmpty(shared)) {
            return;
        }
        for (BlockMetadata block : blocks) {
            for (String name : block.styleVariations().keySet()) {
                JsonNode own = PhpArrays.getPath(styles, "blocks", block.name(), "variations", name);
                JsonNode top = PhpArrays.get(shared, name);
                ObjectNode merged = PhpArrays.replaceRecursive(arrayOrNone(top), arrayOrNone(own));
                if (!merged.isEmpty()) {
                    PhpArrays.setPath(
                            (ObjectNode) data.get("styles"), merged, "blocks", block.name(), "variations", name);
                }
            }
        }
        ((ObjectNode) data.get("styles")).remove("variations");
    }

    private static JsonNode arrayOrNone(JsonNode v) {
        return PhpArrays.isArray(v) ? v : PhpArrays.NODES.objectNode();
    }

    /**
     * {@code sanitize}: the top-level keys WordPress knows; {@code settings} and {@code styles} filtered against
     * their schemas (dropped when nothing is left or when not an array) with {@code var:} values rewritten; a
     * {@code settings.viewport} key replaced by its valid breakpoints, whose names are the viewport style keys the
     * styles may use. Returns a new document.
     */
    static ObjectNode sanitize(
            ObjectNode input, BiFunction<List<String>, Map<String, Set<String>>, Schemas> schemasFor) {
        JsonNode settings = input.get("settings");
        ObjectNode viewport = settings != null && settings.isObject() && settings.has("viewport")
                ? Viewports.sanitize(settings.get("viewport"))
                : null;
        List<String> viewportKeys = new java.util.ArrayList<>();
        (viewport != null ? viewport : Viewports.sanitize(PhpArrays.NODES.nullNode()))
                .fieldNames()
                .forEachRemaining(name -> viewportKeys.add("@" + name));
        Schemas schemas = schemasFor.apply(List.copyOf(viewportKeys), variationNames(input));
        ObjectNode output = PhpArrays.NODES.objectNode();
        for (Iterator<Map.Entry<String, JsonNode>> it = input.fields(); it.hasNext(); ) {
            Map.Entry<String, JsonNode> e = it.next();
            if (TOP_LEVEL_KEYS.contains(e.getKey())) {
                output.set(e.getKey(), e.getValue());
            }
        }
        for (String subtree : List.of("styles", "settings")) {
            JsonNode value = input.get(subtree);
            if (value == null || value.isNull()) {
                continue;
            }
            if (!PhpArrays.isArray(value)) {
                output.remove(subtree);
                continue;
            }
            JsonNode result = filter(value, subtree.equals("styles") ? schemas.styles() : schemas.settings());
            if (subtree.equals("settings") && viewport != null) {
                // the breakpoints replace the viewport (appended when the filter dropped it) before the empty check
                ((ObjectNode) result).set("viewport", viewport);
            }
            if (PhpArrays.isEmpty(result)) {
                output.remove(subtree);
            } else {
                output.set(subtree, rewriteVariables(result));
            }
        }
        return output;
    }

    /** The keys of each non-empty {@code styles.blocks.<block>.variations} array of the document. */
    static Map<String, Set<String>> variationNames(JsonNode input) {
        Map<String, Set<String>> names = new LinkedHashMap<>();
        JsonNode blocks = PhpArrays.getPath(input, "styles", "blocks");
        if (!PhpArrays.isArray(blocks)) {
            return names;
        }
        for (Map.Entry<String, JsonNode> block : PhpArrays.asObject(blocks).properties()) {
            JsonNode variations = PhpArrays.get(block.getValue(), "variations");
            if (PhpArrays.isArray(variations) && !variations.isEmpty()) {
                Set<String> keys = new java.util.LinkedHashSet<>();
                PhpArrays.asObject(variations).fieldNames().forEachRemaining(keys::add);
                names.put(block.getKey(), keys);
            }
        }
        return names;
    }

    /** {@code remove_keys_not_in_schema}: a new array holding the tree's keys the schema knows, filtered by it. */
    static JsonNode filter(JsonNode tree, Schema schema) {
        if (!PhpArrays.isArray(tree)) {
            return tree;
        }
        ObjectNode out = PhpArrays.NODES.objectNode();
        for (Map.Entry<String, JsonNode> e : entries(tree)) {
            Schema s = schema.key(e.getKey());
            JsonNode value = e.getValue();
            if (s == null) {
                continue;
            }
            if (s == Schema.ANY) {
                out.set(e.getKey(), value);
            } else if (s == Schema.BOOLEAN) {
                if (value.isBoolean()) {
                    out.set(e.getKey(), value);
                }
            } else if (PhpArrays.isArray(value)) {
                if (PhpArrays.isNumericArray(value)) {
                    Schema item = s.key("0");
                    out.set(e.getKey(), item != null && item.isArray() ? filterItems(value, item) : value);
                } else {
                    JsonNode result = filter(value, s);
                    if (!PhpArrays.isEmpty(result)) {
                        out.set(e.getKey(), result);
                    }
                }
            }
        }
        return out;
    }

    /** Each item of a numeric array filtered by the item schema, keys kept. */
    private static JsonNode filterItems(JsonNode list, Schema item) {
        if (list.isArray()) {
            ArrayNode out = PhpArrays.NODES.arrayNode();
            list.forEach(v -> out.add(filter(v, item)));
            return out;
        }
        ObjectNode out = PhpArrays.NODES.objectNode();
        list.fields().forEachRemaining(e -> out.set(e.getKey(), filter(e.getValue(), item)));
        return out;
    }

    private static Iterable<Map.Entry<String, JsonNode>> entries(JsonNode array) {
        return () -> PhpArrays.asObject(array).fields();
    }

    /**
     * Every string value starting with {@code var:} becomes {@code var(--wp--...)}, each {@code |} written as
     * {@code --}. Changes the tree in place, without recursion; returns it.
     */
    static JsonNode rewriteVariables(JsonNode tree) {
        Deque<JsonNode> work = new ArrayDeque<>();
        work.push(tree);
        while (!work.isEmpty()) {
            JsonNode node = work.pop();
            if (node.isObject()) {
                ObjectNode object = (ObjectNode) node;
                for (Iterator<Map.Entry<String, JsonNode>> it = object.fields(); it.hasNext(); ) {
                    Map.Entry<String, JsonNode> e = it.next();
                    JsonNode v = e.getValue();
                    if (isVariable(v)) {
                        e.setValue(PhpArrays.NODES.textNode(variable(v.textValue())));
                    } else if (PhpArrays.isArray(v)) {
                        work.push(v);
                    }
                }
            } else if (node.isArray()) {
                ArrayNode list = (ArrayNode) node;
                for (int i = 0; i < list.size(); i++) {
                    JsonNode v = list.get(i);
                    if (isVariable(v)) {
                        list.set(i, PhpArrays.NODES.textNode(variable(v.textValue())));
                    } else if (PhpArrays.isArray(v)) {
                        work.push(v);
                    }
                }
            }
        }
        return tree;
    }

    private static boolean isVariable(JsonNode v) {
        return v.isTextual() && v.textValue().startsWith("var:");
    }

    private static String variable(String value) {
        return "var(--wp--" + value.substring(4).replace("|", "--") + ")";
    }

    /**
     * {@code appearanceTools}: where the root's or a block's {@code appearanceTools} is {@code true}, every setting
     * it covers that is not present becomes {@code true} and the key goes.
     */
    static void optInAppearanceTools(ObjectNode data) {
        JsonNode settings = data.get("settings");
        if (settings == null || !settings.isObject()) {
            return;
        }
        if (isTrue(settings.get("appearanceTools"))) {
            optIn((ObjectNode) settings);
        }
        JsonNode blocks = settings.get("blocks");
        if (blocks == null || !PhpArrays.isArray(blocks)) {
            return;
        }
        if (blocks.isArray()) {
            ArrayNode list = (ArrayNode) blocks;
            for (int i = 0; i < list.size(); i++) {
                JsonNode block = list.get(i);
                if (block.isObject() && isTrue(block.get("appearanceTools"))) {
                    optIn((ObjectNode) block);
                }
            }
        } else {
            for (Iterator<JsonNode> it = blocks.elements(); it.hasNext(); ) {
                JsonNode block = it.next();
                if (block.isObject() && isTrue(block.get("appearanceTools"))) {
                    optIn((ObjectNode) block);
                }
            }
        }
    }

    private static boolean isTrue(JsonNode v) {
        return v != null && v.isBoolean() && v.booleanValue();
    }

    private static void optIn(ObjectNode context) {
        for (String[] path : APPEARANCE_TOOLS) {
            if (PhpArrays.getPath(context, path).isMissingNode()) {
                PhpArrays.setPath(context, PhpArrays.NODES.booleanNode(true), path);
            }
        }
        context.remove("appearanceTools");
    }

    /**
     * Presets are keyed by origin: in the root settings and in each {@code settings.blocks} entry, a preset value that
     * has an index 0 or is empty (a list, an empty array, a string, 0, {@code false}) becomes
     * {@code {"<origin>": value}}; a value already keyed, {@code null} or another scalar stays.
     */
    static void keyPresetsByOrigin(ObjectNode data, Origin origin) {
        JsonNode settings = data.get("settings");
        if (settings == null || settings.isNull()) {
            return;
        }
        keyPresets(data, origin, "settings");
        JsonNode blocks = PhpArrays.get(settings, "blocks");
        if (!PhpArrays.isSet(blocks) || !PhpArrays.isArray(blocks)) {
            return;
        }
        for (String name : PhpArrays.asObject(blocks).properties().stream()
                .map(Map.Entry::getKey)
                .toList()) {
            keyPresets(data, origin, "settings", "blocks", name);
        }
    }

    private static void keyPresets(ObjectNode data, Origin origin, String... node) {
        for (String[] preset : PRESETS) {
            String[] path = new String[node.length + 2];
            System.arraycopy(node, 0, path, 0, node.length);
            path[node.length] = preset[0];
            path[node.length + 1] = preset[1];
            JsonNode value = PhpArrays.getPath(data, path);
            if (PhpArrays.isSet(value) && PhpArrays.hasIndexZero(value)) {
                ObjectNode keyed = PhpArrays.NODES.objectNode();
                keyed.set(origin.key(), value);
                PhpArrays.setPath(data, keyed, path);
            }
        }
    }
}
