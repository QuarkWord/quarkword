package org.quarkword.lib.wpthemejson;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * {@code WP_Theme_JSON::merge}: the incoming document replaces the current one recursively (objects key by key, lists
 * index by index, an incoming item deep-merging into the item at its position), then four kinds of values are replaced
 * whole instead: the spacing sizes, recomputed from the spacing scales of all origins flattened in origin order; each
 * preset list per origin at every setting node of the incoming document; {@code spacing.units}; and
 * {@code background.backgroundImage} at the root style and at every block style node and its elements.
 *
 * <p>Incoming theme font and spacing sizes without a {@code name} take the name of the default preset with the same
 * slug. Where the merged {@code default*} gate (read at the setting node, else at the root) is truthy, incoming theme
 * presets whose slug is a default slug, and theme presets without a slug, are dropped.
 */
final class Merge {

    private Merge() {}

    /** A preset kind: its path under a setting node, its gate path (or none) and whether it takes default names. */
    record Preset(String[] path, String[] gate, boolean defaultNames) {}

    /** {@code PRESETS_METADATA}: the preset kinds in WordPress's order. */
    static final List<Preset> PRESETS = List.of(
            new Preset(
                    new String[] {"dimensions", "aspectRatios"},
                    new String[] {"dimensions", "defaultAspectRatios"},
                    false),
            new Preset(new String[] {"color", "palette"}, new String[] {"color", "defaultPalette"}, false),
            new Preset(new String[] {"color", "gradients"}, new String[] {"color", "defaultGradients"}, false),
            new Preset(new String[] {"color", "duotone"}, new String[] {"color", "defaultDuotone"}, false),
            new Preset(new String[] {"typography", "fontSizes"}, new String[] {"typography", "defaultFontSizes"}, true),
            new Preset(new String[] {"typography", "fontFamilies"}, null, false),
            new Preset(new String[] {"spacing", "spacingSizes"}, new String[] {"spacing", "defaultSpacingSizes"}, true),
            new Preset(new String[] {"shadow", "presets"}, new String[] {"shadow", "defaultPresets"}, false),
            new Preset(new String[] {"border", "radiusSizes"}, null, false),
            new Preset(new String[] {"dimensions", "dimensionSizes"}, null, false));

    private static final String[] SETTINGS = {"settings"};

    /**
     * The merge of {@code incoming} into {@code base}, as a new tree; neither argument is changed. Spacing scales
     * above the environment's caps are read as none and reported in {@code warnings}.
     */
    static ObjectNode merge(JsonNode base, JsonNode incoming, ThemeJsonEnvironment environment, List<String> warnings) {
        // the incoming tree is only read; the spacing sizes written into it go into copies of their path
        ObjectNode in = PhpArrays.asObject(incoming);
        ObjectNode result = replaceRecursive(base, in);
        recomputeSpacingSizes(result, in, environment, warnings);

        ObjectNode globalSlugs = defaultSlugs(result, SETTINGS);
        for (String[] node : settingNodes(in)) {
            String[] units = path(node, "spacing", "units");
            JsonNode content = PhpArrays.getPath(in, units);
            if (PhpArrays.isSet(content)) {
                PhpArrays.setPath(result, PhpArrays.copy(content), units);
            }
            for (Preset preset : PRESETS) {
                JsonNode gate = preset.gate() == null ? null : gate(result, node, preset.gate());
                String[] presetPath = path(node, preset.path());
                for (Origin origin : Origin.values()) {
                    String[] originPath = path(presetPath, origin.key());
                    JsonNode value = PhpArrays.getPath(in, originPath);
                    if (!PhpArrays.isSet(value)) {
                        continue;
                    }
                    value = PhpArrays.copy(value);
                    if (origin == Origin.THEME && preset.defaultNames()) {
                        value = withDefaultNames(value, result, presetPath);
                    }
                    if (origin == Origin.THEME && gate != null && !PhpArrays.isEmpty(gate)) {
                        List<JsonNode> slugs = new ArrayList<>(slugsAt(globalSlugs, preset.path()));
                        slugs.addAll(slugsAt(defaultSlugs(result, node), preset.path()));
                        value = withoutSlugs(value, slugs);
                    }
                    PhpArrays.setPath(result, value, originPath);
                }
            }
        }
        replaceBackgroundImages(result, in);
        return listify(result);
    }

    /**
     * The spacing sizes of each origin whose scale the incoming document sets: the scales of the origins up to and
     * including it, flattened key by key over each other (the merged scale of each origin, then the incoming one),
     * give the sizes, which are merged with the incoming document's own sizes of that origin. The result goes into the
     * incoming document, so it replaces the origin's sizes like any preset list.
     */
    private static void recomputeSpacingSizes(
            ObjectNode result, ObjectNode in, ThemeJsonEnvironment environment, List<String> warnings) {
        ObjectNode flattened = PhpArrays.NODES.objectNode();
        for (Origin origin : Origin.values()) {
            String[] scalePath = {"settings", "spacing", "spacingScale", origin.key()};
            // a merged scale that is not an array (WordPress stops with a type error) adds nothing
            replace(flattened, PhpArrays.getPath(result, scalePath));
            JsonNode scale = PhpArrays.getPath(in, scalePath);
            if (!PhpArrays.isSet(scale) || !PhpArrays.isArray(scale)) {
                continue;
            }
            replace(flattened, scale);
            String[] sizesPath = {"settings", "spacing", "spacingSizes", origin.key()};
            JsonNode sizes = PhpArrays.getPath(in, sizesPath);
            if (sizes.isMissingNode()) {
                sizes = PhpArrays.NODES.arrayNode();
            }
            ArrayNode computed =
                    SpacingSizes.compute(flattened, environment.sanitizeTitle(), environment.limits(), warnings);
            ObjectNode settings = PhpArrays.asObject(PhpArrays.get(in, "settings"));
            ObjectNode spacing = PhpArrays.asObject(PhpArrays.get(settings, "spacing"));
            ObjectNode spacingSizes = PhpArrays.asObject(PhpArrays.get(spacing, "spacingSizes"));
            spacingSizes.set(origin.key(), SpacingSizes.merge(computed, sizes));
            spacing.set("spacingSizes", spacingSizes);
            settings.set("spacing", spacing);
            in.set("settings", settings);
        }
    }

    /**
     * {@code array_replace_recursive($base, $incoming)} as a new tree: each incoming key replaces the base's value,
     * except that two arrays under one key are replaced the same way; lists merging into lists stay lists. Neither
     * argument is changed; nothing is shared with {@code incoming}.
     */
    static ObjectNode replaceRecursive(JsonNode base, JsonNode incoming) {
        ObjectNode out = PhpArrays.asObject(PhpArrays.copy(base));
        Deque<JsonNode[]> work = new ArrayDeque<>();
        work.push(new JsonNode[] {out, incoming});
        while (!work.isEmpty()) {
            JsonNode[] pair = work.pop();
            JsonNode source = pair[1];
            if (pair[0].isArray()) {
                ArrayNode target = (ArrayNode) pair[0];
                for (int i = 0; i < source.size(); i++) {
                    JsonNode value = source.get(i);
                    JsonNode merged = i < target.size() ? mergeable(target.get(i), value) : null;
                    if (merged != null) {
                        target.set(i, merged);
                        work.push(new JsonNode[] {merged, value});
                    } else if (i < target.size()) {
                        target.set(i, PhpArrays.copy(value));
                    } else {
                        target.add(PhpArrays.copy(value));
                    }
                }
                continue;
            }
            ObjectNode target = (ObjectNode) pair[0];
            for (String key : keys(source)) {
                JsonNode value = PhpArrays.get(source, key);
                JsonNode old = target.get(key);
                JsonNode merged = old == null ? null : mergeable(old, value);
                if (merged != null) {
                    target.set(key, merged);
                    work.push(new JsonNode[] {merged, value});
                } else {
                    target.set(key, PhpArrays.copy(value));
                }
            }
        }
        return out;
    }

    /**
     * Where an incoming array merges into a copied base value: the value itself (a list into a list, anything into an
     * object), the list as an object (an object into a list), or null when either is not an array.
     */
    private static JsonNode mergeable(JsonNode old, JsonNode value) {
        if (!PhpArrays.isArray(old) || !PhpArrays.isArray(value)) {
            return null;
        }
        return old.isArray() && !value.isArray() ? PhpArrays.asObject(old) : old;
    }

    /** {@code array_replace}: every key of {@code values} set on {@code target}, in order (none for a non-array). */
    private static void replace(ObjectNode target, JsonNode values) {
        PhpArrays.asObject(values).properties().forEach(e -> target.set(e.getKey(), e.getValue()));
    }

    /** {@code get_setting_nodes}: the root settings and each {@code settings.blocks} entry, if settings exist. */
    static List<String[]> settingNodes(JsonNode data) {
        List<String[]> nodes = new ArrayList<>();
        JsonNode settings = PhpArrays.get(data, "settings");
        if (!PhpArrays.isSet(settings)) {
            return nodes;
        }
        nodes.add(SETTINGS);
        JsonNode blocks = PhpArrays.get(settings, "blocks");
        if (!PhpArrays.isSet(blocks)) {
            return nodes;
        }
        for (String name : keys(blocks)) {
            nodes.add(new String[] {"settings", "blocks", name});
        }
        return nodes;
    }

    /** The gate at the setting node when the node has the key (whatever its value), else at the root. */
    private static JsonNode gate(JsonNode data, String[] node, String[] gate) {
        JsonNode atNode = PhpArrays.getPath(data, path(node, gate));
        if (!atNode.isMissingNode()) {
            return atNode;
        }
        return PhpArrays.getPath(PhpArrays.get(data, "settings"), gate);
    }

    /** {@code get_default_slugs}: per preset path, the slugs of the node's default presets that have one. */
    private static ObjectNode defaultSlugs(JsonNode data, String[] node) {
        ObjectNode slugs = PhpArrays.NODES.objectNode();
        for (Preset preset : PRESETS) {
            JsonNode defaults = PhpArrays.getPath(data, path(path(node, preset.path()), "default"));
            if (!PhpArrays.isSet(defaults)) {
                continue;
            }
            ArrayNode list = PhpArrays.NODES.arrayNode();
            for (JsonNode item : PhpArrays.values(defaults)) {
                JsonNode slug = PhpArrays.get(item, "slug");
                if (PhpArrays.isSet(slug)) {
                    list.add(slug);
                }
            }
            PhpArrays.setPath(slugs, list, preset.path());
        }
        return slugs;
    }

    private static List<JsonNode> slugsAt(ObjectNode slugs, String[] presetPath) {
        return PhpArrays.values(PhpArrays.getPath(slugs, presetPath));
    }

    /**
     * {@code filter_slugs}: without slugs the presets as they are; otherwise a list of the presets that have a slug
     * that is none of {@code slugs} (compared with {@code ===}).
     */
    private static JsonNode withoutSlugs(JsonNode presets, List<JsonNode> slugs) {
        if (slugs.isEmpty()) {
            return presets;
        }
        ArrayNode kept = PhpArrays.NODES.arrayNode();
        for (JsonNode item : PhpArrays.values(presets)) {
            JsonNode slug = PhpArrays.get(item, "slug");
            if (PhpArrays.isSet(slug) && slugs.stream().noneMatch(s -> PhpArrays.identical(s, slug))) {
                kept.add(item);
            }
        }
        return kept;
    }

    /**
     * Each preset without a {@code name} takes the name of the first default preset at the same path whose slug is
     * identical to its own (a missing slug is {@code null}). Returns the presets with the names set.
     */
    private static JsonNode withDefaultNames(JsonNode presets, JsonNode data, String[] presetPath) {
        if (!PhpArrays.isArray(presets)) {
            return presets;
        }
        ObjectNode named = PhpArrays.asObject(presets);
        boolean changed = false;
        for (Map.Entry<String, JsonNode> e : List.copyOf(named.properties())) {
            JsonNode item = e.getValue();
            if (PhpArrays.isSet(PhpArrays.get(item, "name"))) {
                continue;
            }
            JsonNode name = defaultName(PhpArrays.get(item, "slug"), data, presetPath);
            if (!PhpArrays.isSet(name)) {
                continue;
            }
            if (PhpArrays.isArray(item)) {
                ObjectNode withName = PhpArrays.asObject(item);
                withName.set("name", name);
                named.set(e.getKey(), withName);
                changed = true;
            } else if (item.isNull() || (item.isBoolean() && !item.booleanValue())) {
                named.set(e.getKey(), PhpArrays.NODES.objectNode().set("name", name));
                changed = true;
            }
            // WordPress stops with an error on a text (reading its slug), a number or true (setting its name): such a
            // preset stays as it is
        }
        return changed ? named : presets;
    }

    /** {@code get_name_from_defaults}: the name of the first default preset whose slug is identical, else absent. */
    private static JsonNode defaultName(JsonNode slug, JsonNode data, String[] presetPath) {
        JsonNode defaults = PhpArrays.getPath(data, path(presetPath, "default"));
        if (PhpArrays.isEmpty(defaults)) {
            return PhpArrays.NODES.missingNode();
        }
        for (JsonNode item : PhpArrays.values(defaults)) {
            if (item.isTextual()) {
                // WordPress stops with a type error on a string default preset; it is skipped
                continue;
            }
            if (PhpArrays.identical(slug, PhpArrays.get(item, "slug"))) {
                return PhpArrays.get(item, "name");
            }
        }
        return PhpArrays.NODES.missingNode();
    }

    /**
     * {@code background.backgroundImage} of the incoming document replaces the merged value whole at the root style,
     * at every block style node and at every element of a block.
     */
    private static void replaceBackgroundImages(ObjectNode result, ObjectNode in) {
        List<String[]> nodes = new ArrayList<>();
        JsonNode blocks = PhpArrays.getPath(result, "styles", "blocks");
        if (PhpArrays.isSet(blocks)) {
            for (String name : keys(blocks)) {
                nodes.add(new String[] {"styles", "blocks", name});
                JsonNode elements = PhpArrays.getPath(blocks, name, "elements");
                if (PhpArrays.isSet(elements)) {
                    for (String element : keys(elements)) {
                        nodes.add(new String[] {"styles", "blocks", name, "elements", element});
                    }
                }
            }
        }
        nodes.add(new String[] {"styles"});
        for (String[] node : nodes) {
            String[] image = path(node, "background", "backgroundImage");
            JsonNode content = PhpArrays.getPath(in, image);
            if (PhpArrays.isSet(content)) {
                PhpArrays.setPath(result, PhpArrays.copy(content), image);
            }
        }
    }

    /** The keys of a PHP array in order (none for anything else). */
    static List<String> keys(JsonNode array) {
        List<String> keys = new ArrayList<>();
        if (array.isObject()) {
            array.fieldNames().forEachRemaining(keys::add);
        } else if (array.isArray()) {
            for (int i = 0; i < array.size(); i++) {
                keys.add(Integer.toString(i));
            }
        }
        return keys;
    }

    static String[] path(String[] head, String... tail) {
        String[] out = new String[head.length + tail.length];
        System.arraycopy(head, 0, out, 0, head.length);
        System.arraycopy(tail, 0, out, head.length, tail.length);
        return out;
    }

    /**
     * The tree with every non-empty object whose keys are 0 to n-1 in order written as a list (the same PHP array),
     * without recursion. Changes and returns {@code root}.
     */
    static ObjectNode listify(ObjectNode root) {
        Deque<JsonNode> work = new ArrayDeque<>();
        work.push(root);
        while (!work.isEmpty()) {
            JsonNode node = work.pop();
            if (node.isObject()) {
                ObjectNode object = (ObjectNode) node;
                for (Iterator<Map.Entry<String, JsonNode>> it = object.fields(); it.hasNext(); ) {
                    Map.Entry<String, JsonNode> e = it.next();
                    JsonNode value = e.getValue();
                    if (value.isObject() && !value.isEmpty() && PhpArrays.isList(value)) {
                        ArrayNode list = PhpArrays.NODES.arrayNode();
                        value.elements().forEachRemaining(list::add);
                        e.setValue(list);
                        value = list;
                    }
                    if (value.isContainerNode()) {
                        work.push(value);
                    }
                }
            } else {
                ArrayNode array = (ArrayNode) node;
                for (int i = 0; i < array.size(); i++) {
                    JsonNode value = array.get(i);
                    if (value.isObject() && !value.isEmpty() && PhpArrays.isList(value)) {
                        ArrayNode list = PhpArrays.NODES.arrayNode();
                        value.elements().forEachRemaining(list::add);
                        array.set(i, list);
                        value = list;
                    }
                    if (value.isContainerNode()) {
                        work.push(value);
                    }
                }
            }
        }
        return root;
    }
}
