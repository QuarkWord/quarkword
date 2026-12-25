package org.quarkword.lib.wpthemejson;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Deque;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.quarkword.lib.wpstyleengine.StyleEngine;

/**
 * The preset part of the global stylesheet: the CSS variables of every setting node ({@code get_css_variables}: the
 * presets of the given origins, then {@code settings.custom} flattened) and the preset classes
 * ({@code get_preset_classes}: {@code .has-<slug>-color} and the like, each with {@code !important}).
 */
final class PresetCss {

    private PresetCss() {}

    /** The prefix of the custom variables. */
    static final String CUSTOM_PREFIX = "--wp--custom--";

    /**
     * A preset kind of WordPress's preset table: its path under a setting node, the key holding an item's value
     * ({@code null}: font sizes, computed by the fluid function), its variable pattern ({@code null}: none) and its
     * classes (pattern, property).
     */
    record Kind(String[] path, String valueKey, String cssVar, String[][] classes) {}

    /** WordPress's preset kinds in order. */
    static final List<Kind> KINDS = List.of(
            new Kind(
                    new String[] {"dimensions", "aspectRatios"},
                    "ratio",
                    "--wp--preset--aspect-ratio--$slug",
                    new String[0][]),
            new Kind(new String[] {"color", "palette"}, "color", "--wp--preset--color--$slug", new String[][] {
                {".has-$slug-color", "color"},
                {".has-$slug-background-color", "background-color"},
                {".has-$slug-border-color", "border-color"}
            }),
            new Kind(new String[] {"color", "gradients"}, "gradient", "--wp--preset--gradient--$slug", new String[][] {
                {".has-$slug-gradient-background", "background"}
            }),
            new Kind(new String[] {"color", "duotone"}, null, null, new String[0][]),
            new Kind(new String[] {"typography", "fontSizes"}, null, "--wp--preset--font-size--$slug", new String[][] {
                {".has-$slug-font-size", "font-size"}
            }),
            new Kind(
                    new String[] {"typography", "fontFamilies"},
                    "fontFamily",
                    "--wp--preset--font-family--$slug",
                    new String[][] {{".has-$slug-font-family", "font-family"}}),
            new Kind(new String[] {"spacing", "spacingSizes"}, "size", "--wp--preset--spacing--$slug", new String[0][]),
            new Kind(new String[] {"shadow", "presets"}, "shadow", "--wp--preset--shadow--$slug", new String[0][]),
            new Kind(
                    new String[] {"border", "radiusSizes"},
                    "size",
                    "--wp--preset--border-radius--$slug",
                    new String[0][]),
            new Kind(
                    new String[] {"dimensions", "dimensionSizes"},
                    "size",
                    "--wp--preset--dimension--$slug",
                    new String[0][]));

    /**
     * {@code get_css_variables}: per setting node with a selector, one rule on the node's selector and one per other
     * feature selector its presets go to (the node's rule first), holding the preset variables of the origins in the
     * order given and then the custom variables.
     */
    static String variables(
            JsonNode data,
            List<StyleNode> settingNodes,
            Collection<Origin> origins,
            JsonNode siteSettings,
            List<String> warnings) {
        StringBuilder out = new StringBuilder();
        for (StyleNode node : settingNodes) {
            if (node.selector() == null) {
                continue;
            }
            JsonNode settings = PhpArrays.getPath(data, node.path().toArray(String[]::new));
            JsonNode selectors = node.selectors();
            Map<String, List<Rulesets.Declaration>> rules = new LinkedHashMap<>();
            rules.put(node.selector(), new ArrayList<>());
            for (Kind kind : KINDS) {
                if (kind.cssVar() == null) {
                    continue;
                }
                String target = featureSelector(selectors, kind.path()[0], node.selector());
                for (Map.Entry<String, JsonNode> e : valuesBySlug(settings, kind, origins, siteSettings, warnings)
                        .entrySet()) {
                    rules.computeIfAbsent(target, k -> new ArrayList<>())
                            .add(new Rulesets.Declaration(kind.cssVar().replace("$slug", e.getKey()), e.getValue()));
                }
            }
            rules.get(node.selector()).addAll(themeVariables(settings));
            rules.forEach((selector, declarations) -> out.append(Rulesets.toRuleset(selector, declarations)));
        }
        return out.toString();
    }

    /**
     * {@code get_preset_classes}: per setting node with a selector, per preset kind with classes, per class, per slug
     * of the origins (each slug once, at its first position): {@code <class>{<property>: var(<variable>)
     * !important;}}, the class alone on the root, on {@code body} (and for an empty selector) and after
     * {@code :where(<selector>)} on a block.
     */
    static String classes(JsonNode data, List<StyleNode> settingNodes, Collection<Origin> origins) {
        StringBuilder out = new StringBuilder();
        for (StyleNode node : settingNodes) {
            if (node.selector() == null) {
                continue;
            }
            JsonNode settings = PhpArrays.getPath(data, node.path().toArray(String[]::new));
            String selector = StyleNodes.ROOT_SETTINGS_SELECTOR.equals(node.selector())
                            || StyleProperties.ROOT_SELECTOR.equals(node.selector())
                            || node.selector().isEmpty()
                    ? ""
                    : ":where(" + node.selector() + ")";
            for (Kind kind : KINDS) {
                if (kind.classes().length == 0) {
                    continue;
                }
                Set<String> slugs = slugs(settings, kind, origins);
                for (String[] cssClass : kind.classes()) {
                    for (String slug : slugs) {
                        String className = cssClass[0].replace("$slug", slug);
                        String variable = kind.cssVar().replace("$slug", slug);
                        String rule = selector.isEmpty() ? className : Selectors.append(selector, className);
                        out.append(Rulesets.toRuleset(
                                rule,
                                List.of(Rulesets.Declaration.of(cssClass[1], "var(" + variable + ") !important"))));
                    }
                }
            }
        }
        return out.toString();
    }

    /**
     * {@code get_settings_values_by_slug}: each preset's value by its kebab-case slug, the origins in the order given;
     * a later preset with the same slug replaces the value at the earlier position. An item without its value is left
     * out; a font size is the fluid function's answer for the node's settings over the site's.
     */
    static Map<String, JsonNode> valuesBySlug(
            JsonNode settings, Kind kind, Collection<Origin> origins, JsonNode siteSettings, List<String> warnings) {
        Map<String, JsonNode> out = new LinkedHashMap<>();
        JsonNode perOrigin = PhpArrays.getPath(settings, kind.path());
        for (Origin origin : origins) {
            JsonNode presets = PhpArrays.get(perOrigin, origin.key());
            if (!PhpArrays.isSet(presets)) {
                continue;
            }
            for (JsonNode preset : PhpArrays.values(presets)) {
                String slug = slug(preset);
                if (slug == null) {
                    continue;
                }
                JsonNode value;
                if (kind.valueKey() != null) {
                    value = PhpArrays.get(preset, kind.valueKey());
                    if (!PhpArrays.isSet(value)) {
                        continue;
                    }
                } else {
                    value = FluidTypography.sizeNode(preset, settings, siteSettings, warnings);
                }
                out.put(slug, value);
            }
        }
        return out;
    }

    /** {@code get_settings_slugs}: the kebab-case slugs of the origins in the order given, each once. */
    static Set<String> slugs(JsonNode settings, Kind kind, Collection<Origin> origins) {
        Set<String> out = new LinkedHashSet<>();
        JsonNode perOrigin = PhpArrays.getPath(settings, kind.path());
        for (Origin origin : origins) {
            JsonNode presets = PhpArrays.get(perOrigin, origin.key());
            if (!PhpArrays.isSet(presets)) {
                continue;
            }
            for (JsonNode preset : PhpArrays.values(presets)) {
                String slug = slug(preset);
                if (slug != null) {
                    out.add(slug);
                }
            }
        }
        return out;
    }

    /**
     * An item's slug in kebab case; {@code null} for an item WordPress cannot read (a text item or a list slug stop
     * PHP), which is left out.
     */
    private static String slug(JsonNode preset) {
        if (preset.isTextual()) {
            return null;
        }
        JsonNode slug = PhpArrays.get(preset, "slug");
        if (PhpArrays.isArray(slug)) {
            return null;
        }
        return StyleEngine.toKebabCase(PhpArrays.toPhpString(slug));
    }

    /**
     * {@code compute_preset_vars}: the preset variables of one setting node in one list, for every kind with a
     * variable.
     */
    static List<Rulesets.Declaration> presetVariables(
            JsonNode settings, Collection<Origin> origins, JsonNode siteSettings, List<String> warnings) {
        List<Rulesets.Declaration> out = new ArrayList<>();
        for (Kind kind : KINDS) {
            if (kind.cssVar() == null) {
                continue;
            }
            valuesBySlug(settings, kind, origins, siteSettings, warnings)
                    .forEach((slug, value) ->
                            out.add(new Rulesets.Declaration(kind.cssVar().replace("$slug", slug), value)));
        }
        return out;
    }

    /**
     * {@code compute_theme_vars}: {@code settings.custom} flattened, each key in kebab case, lower case and with
     * {@code /} as {@code -}, nested keys joined with {@code --}, after {@code --wp--custom--}; a later key with the
     * same name replaces the value at the earlier position.
     */
    static List<Rulesets.Declaration> themeVariables(JsonNode settings) {
        Map<String, JsonNode> flat = new LinkedHashMap<>();
        JsonNode custom = PhpArrays.get(settings, "custom");
        if (PhpArrays.isArray(custom)) {
            // one prefix buffer cut back to each level's length keeps deep trees linear
            StringBuilder prefix = new StringBuilder();
            Deque<Iterator<Map.Entry<String, JsonNode>>> entries = new ArrayDeque<>();
            Deque<Integer> lengths = new ArrayDeque<>();
            entries.push(PhpArrays.asObject(custom).properties().iterator());
            lengths.push(0);
            while (!entries.isEmpty()) {
                Iterator<Map.Entry<String, JsonNode>> it = entries.peek();
                if (!it.hasNext()) {
                    entries.pop();
                    lengths.pop();
                    continue;
                }
                Map.Entry<String, JsonNode> e = it.next();
                prefix.setLength(lengths.peek());
                prefix.append(customKey(e.getKey()));
                if (PhpArrays.isArray(e.getValue())) {
                    entries.push(PhpArrays.asObject(e.getValue()).properties().iterator());
                    lengths.push(prefix.append("--").length());
                } else {
                    flat.put(prefix.toString(), e.getValue());
                }
            }
        }
        List<Rulesets.Declaration> out = new ArrayList<>();
        flat.forEach((key, value) -> out.add(new Rulesets.Declaration(CUSTOM_PREFIX + key, value)));
        return out;
    }

    private static String customKey(String key) {
        String kebab = StyleEngine.toKebabCase(key);
        StringBuilder out = new StringBuilder(kebab.length());
        for (int i = 0; i < kebab.length(); i++) {
            char c = kebab.charAt(i);
            // PHP's strtolower changes ASCII letters only
            out.append(c >= 'A' && c <= 'Z' ? (char) (c + ('a' - 'A')) : c == '/' ? '-' : c);
        }
        return out.toString();
    }

    /**
     * {@code get_feature_selector}: the block's selector for a feature (a text, or a feature object's {@code root}),
     * else the default.
     */
    static String featureSelector(JsonNode selectors, String feature, String defaultSelector) {
        if (selectors == null) {
            return defaultSelector;
        }
        JsonNode value = PhpArrays.get(selectors, feature);
        if (value.isTextual()) {
            return value.textValue();
        }
        JsonNode root = PhpArrays.get(value, "root");
        if (root.isTextual()) {
            return root.textValue();
        }
        return defaultSelector;
    }
}
