package org.quarkword.blocksrender.runtime.supports;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import org.jboss.logging.Logger;
import org.quarkword.blocks.BlockType;
import org.quarkword.blocksrender.supports.FluidTypography;
import org.quarkword.lib.wpkses.Kses;
import org.quarkword.lib.wpstyleengine.StyleEngine;

/**
 * The stylesheet of a block's own presets ({@code settings} attribute of a block whose type supports
 * {@code __experimentalSettings}): the variables part and the presets part WordPress 7.1.3 prints for it, scoped to the
 * block's presets class. Both parts are scoped as a descendant {@code :root}, as WordPress scopes them, so they match
 * no element.
 *
 * <p>The kinds, in the order their variables print: aspect ratios, colour palette, gradients, font sizes (the value of
 * {@link FluidTypography#fontSizeValue}, where only a preset's own {@code fluid} turns fluid sizes on), font families,
 * spacing sizes, shadows, border radius sizes and dimension sizes. Duotone presets print nothing. Each kind's presets
 * are read from the origins {@code default}, {@code blocks}, {@code theme} and {@code custom}, in that order (a list or
 * a map of entries each); a later entry with the same kebab-case slug replaces an earlier one in place. An entry is
 * kept when it is an object whose {@code name} is text that HTML escaping leaves unchanged, whose {@code slug} is text
 * of ASCII letters, digits, {@code _} and {@code -} only, and whose value passes {@code safecss_filter_attr} as a
 * declaration of each CSS property the kind styles (the entry is dropped when the filter leaves nothing). The presets
 * of a registered block under {@code settings.blocks} are scoped to that block's selector inside the scope, except the
 * variables of a kind whose feature has a selector on the block type, which print unscoped under that selector.
 *
 * <p>Deliberate difference: an entry whose value or slug holds <code>{</code>, <code>}</code> or {@code ;} is dropped
 * as well, so a preset value cannot end the rule and add rules of its own; WordPress prints it. A CSS escape of one of
 * them is dropped too, as defence in depth (WordPress passes such escapes only inside {@code var()}, {@code calc()} or
 * {@code url()}, where they are inert).
 */
public final class PresetStylesheet {

    private static final Logger LOG = Logger.getLogger(PresetStylesheet.class);

    private static final List<String> ORIGINS = List.of("default", "blocks", "theme", "custom");

    /** One kind of preset: where it sits, how its value is read, the variable it defines and the classes it adds. */
    private record Kind(
            String group,
            String key,
            String valueKey,
            String variable,
            List<String> properties,
            List<String[]> classes,
            boolean indexedOnly) {

        Kind(
                String group,
                String key,
                String valueKey,
                String variable,
                List<String> properties,
                List<String[]> classes) {
            this(group, key, valueKey, variable, properties, classes, false);
        }
    }

    private static final List<Kind> KINDS = List.of(
            new Kind("dimensions", "aspectRatios", "ratio", "aspect-ratio", List.of("aspect-ratio"), List.of()),
            new Kind(
                    "color",
                    "palette",
                    "color",
                    "color",
                    List.of("color", "background-color", "border-color"),
                    List.of(
                            new String[] {"color", "color"},
                            new String[] {"background-color", "background-color"},
                            new String[] {"border-color", "border-color"})),
            new Kind(
                    "color",
                    "gradients",
                    "gradient",
                    "gradient",
                    List.of("background"),
                    List.<String[]>of(new String[] {"gradient-background", "background"})),
            new Kind(
                    "typography", "fontSizes", null, "font-size", List.of("font-size"), List.<String[]>of(new String[] {
                        "font-size", "font-size"
                    })),
            new Kind(
                    "typography",
                    "fontFamilies",
                    "fontFamily",
                    "font-family",
                    List.of("font-family"),
                    List.<String[]>of(new String[] {"font-family", "font-family"}),
                    true),
            new Kind("spacing", "spacingSizes", "size", "spacing", List.of("padding"), List.of()),
            new Kind("shadow", "presets", "shadow", "shadow", List.of("box-shadow"), List.of()),
            new Kind("border", "radiusSizes", "size", "border-radius", List.of("border-radius"), List.of()),
            new Kind("dimensions", "dimensionSizes", "size", "dimension", List.of("width"), List.of()));

    /**
     * A kept preset's value: whether it declares the variable, and its text ({@code null} for a value that declares
     * the variable but prints nothing).
     */
    private record Value(boolean declared, String text) {}

    /** The value of an entry whose value key is missing or null: no variable, the classes still added. */
    private static final Value ABSENT = new Value(false, null);

    /** A boolean, a list or a map (or a font size without one): the variable is declared and prints nothing. */
    private static final Value UNPRINTED = new Value(true, null);

    /**
     * The settings the font sizes are computed with: the block's kept settings, which hold presets only, replace the
     * theme's {@code typography} (so the theme's fluid switch and limits do not apply, a preset's own {@code fluid}
     * does) and leave the rest of the theme's settings, such as {@code layout.wideSize}.
     */
    private static final JsonNode KEPT_SETTINGS = keptSettings();

    private final FluidTypography fluid;
    private final Function<String, Optional<BlockType>> types;
    private final Kses kses = Kses.wordPress();

    /**
     * @param fluid computes the font sizes
     * @param types the registered type of a block name, for the presets of {@code settings.blocks}
     */
    public PresetStylesheet(FluidTypography fluid, Function<String, Optional<BlockType>> types) {
        this.fluid = Objects.requireNonNull(fluid, "fluid");
        this.types = Objects.requireNonNull(types, "types");
    }

    /** One variables rule: its selector and the kinds whose variables it declares. */
    private record Rule(String selector, List<Merged> kinds) {

        boolean declared() {
            for (Merged merged : kinds) {
                if (!merged.values().isEmpty()) {
                    return true;
                }
            }
            return false;
        }
    }

    /**
     * The presets of one settings node: the selector its classes (and the variables of its kinds without a feature
     * selector) are scoped to, every kind it holds, and its variables rules.
     */
    private record Node(String selector, List<Merged> kinds, List<Rule> rules) {}

    /**
     * The CSS of {@code settings} scoped to {@code scope} (a class selector such as {@code .wp-settings-<md5>}). The
     * nodes are the settings themselves, scoped as {@code <scope> :root}, then each registered block of
     * {@code settings.blocks}, scoped as {@code <scope> <block selector>}. First the variables rules of every node
     * ({@code <selector>{--wp--preset--\u2026: \u2026;}}, each when a kept preset declares a variable in it): a block
     * node's scoped rule, then, for the kinds whose feature has a selector on the block type
     * ({@code selectors.<feature>}, text or a map's {@code root}), one rule per distinct selector text, unscoped, in
     * the order the kinds first use it. Then every node's class rules on its scoped selector
     * ({@code :where(<selector>).has-<slug>-<suffix>{<property>: var(\u2026) !important;}}); empty when nothing is
     * kept.
     */
    public String css(String scope, JsonNode settings) {
        Objects.requireNonNull(scope, "scope");
        if (settings == null || !settings.isObject()) {
            return "";
        }
        List<Node> nodes = new ArrayList<>();
        nodes.add(node(scope + " :root", settings, null));
        JsonNode blocks = settings.get("blocks");
        if (blocks != null && blocks.isObject()) {
            for (Map.Entry<String, JsonNode> block : blocks.properties()) {
                Optional<BlockType> type = types.apply(block.getKey());
                if (type.isEmpty() || !block.getValue().isObject()) {
                    continue;
                }
                String selector = PhpText.scalar(BlockSelectors.root(type.get()));
                nodes.add(node(
                        CustomCssProcessor.scope(scope, selector == null ? "" : selector),
                        block.getValue(),
                        type.get().selectors()));
            }
        }
        // the exact length first, so the stylesheet is written once into one buffer
        long length = 0;
        for (Node node : nodes) {
            for (Rule rule : node.rules()) {
                if (rule.declared()) {
                    length += rule.selector().length() + 2;
                }
            }
            for (Merged merged : node.kinds()) {
                String variable = merged.kind().variable();
                for (Map.Entry<String, Value> e : merged.values().entrySet()) {
                    if (e.getValue().text() != null) {
                        length += 19
                                + variable.length()
                                + e.getKey().length()
                                + e.getValue().text().length();
                    }
                }
                for (String[] cls : merged.kind().classes()) {
                    for (String slug : merged.slugs()) {
                        length += 51
                                + node.selector().length()
                                + 2L * slug.length()
                                + cls[0].length()
                                + cls[1].length()
                                + variable.length();
                    }
                }
            }
        }
        StringBuilder out = new StringBuilder((int) Math.min(length, Integer.MAX_VALUE - 16));
        for (Node node : nodes) {
            for (Rule rule : node.rules()) {
                if (!rule.declared()) {
                    continue;
                }
                out.append(rule.selector()).append('{');
                for (Merged merged : rule.kinds()) {
                    for (Map.Entry<String, Value> e : merged.values().entrySet()) {
                        if (e.getValue().text() != null) {
                            out.append("--wp--preset--")
                                    .append(merged.kind().variable())
                                    .append("--")
                                    .append(e.getKey())
                                    .append(": ")
                                    .append(e.getValue().text())
                                    .append(';');
                        }
                    }
                }
                out.append('}');
            }
        }
        for (Node node : nodes) {
            for (Merged merged : node.kinds()) {
                for (String[] cls : merged.kind().classes()) {
                    for (String slug : merged.slugs()) {
                        out.append(":where(")
                                .append(node.selector())
                                .append(").has-")
                                .append(slug)
                                .append('-')
                                .append(cls[0])
                                .append('{')
                                .append(cls[1])
                                .append(": var(--wp--preset--")
                                .append(merged.kind().variable())
                                .append("--")
                                .append(slug)
                                .append(") !important;}");
                    }
                }
            }
        }
        return out.toString();
    }

    /**
     * The node of {@code settings} scoped as {@code selector}; {@code selectors} is a block type's {@code selectors}
     * (null for the root node), whose feature selectors take the variables of their kinds out of the scoped rule.
     */
    private Node node(String selector, JsonNode settings, JsonNode selectors) {
        List<Merged> kinds = new ArrayList<>(KINDS.size());
        List<Merged> scoped = new ArrayList<>(KINDS.size());
        Map<String, List<Merged>> features = new LinkedHashMap<>();
        for (Kind kind : KINDS) {
            Merged merged = merged(kind, settings);
            if (merged == null) {
                continue;
            }
            kinds.add(merged);
            String feature = selectors == null ? null : featureSelector(selectors.get(kind.group()));
            if (feature == null) {
                scoped.add(merged);
            } else if (!merged.values().isEmpty()) {
                features.computeIfAbsent(feature, k -> new ArrayList<>()).add(merged);
            }
        }
        List<Rule> rules = new ArrayList<>(1 + features.size());
        rules.add(new Rule(selector, scoped));
        features.forEach((text, list) -> rules.add(new Rule(text, list)));
        return new Node(selector, kinds, rules);
    }

    /** A block type's selector of one feature: the text, or a map's text {@code root}; null when it has none. */
    private static String featureSelector(JsonNode feature) {
        if (feature != null && feature.isObject()) {
            feature = feature.get("root");
        }
        if (feature == null || !feature.isTextual() || feature.textValue().isEmpty()) {
            return null;
        }
        return feature.textValue();
    }

    /** One kind's kept presets: the values by kebab-case slug, and every kept slug in first-seen order. */
    private record Merged(Kind kind, Map<String, Value> values, Set<String> slugs) {}

    /** The kind's kept presets of {@code settings}, merged over the origins; null when the kind is not there. */
    private Merged merged(Kind kind, JsonNode settings) {
        JsonNode group = settings.get(kind.group());
        JsonNode presets = group != null && group.isObject() ? group.get(kind.key()) : null;
        if (presets == null || !presets.isObject()) {
            return null;
        }
        Map<String, Value> values = new LinkedHashMap<>();
        Set<String> slugs = new LinkedHashSet<>();
        for (String origin : ORIGINS) {
            JsonNode entries = presets.get(origin);
            if (entries == null || !entries.isContainerNode()) {
                continue;
            }
            Iterable<JsonNode> kept = entries;
            if (kind.indexedOnly() && entries.isObject() && !allIntegerKeys(entries)) {
                // a font-family origin map with any other key keeps only its entry at key 0
                JsonNode zero = entries.get("0");
                kept = zero == null ? List.of() : List.of(zero);
            }
            for (JsonNode entry : kept) {
                Value value = kept(kind, entry);
                if (value == null) {
                    continue;
                }
                String slug = StyleEngine.toKebabCase(entry.get("slug").textValue());
                slugs.add(slug);
                if (value.declared()) {
                    values.put(slug, value);
                }
            }
        }
        return new Merged(kind, values, slugs);
    }

    /**
     * The entry's value when the entry is kept: {@link #ABSENT}, a value without text (a boolean, a list or a map,
     * which declares the variable without printing it) or the value's text; {@code null} when the entry is dropped.
     */
    private Value kept(Kind kind, JsonNode entry) {
        if (entry.isTextual() || !entry.isObject()) {
            if (entry.isTextual()) {
                // WordPress stops with a PHP type error on a text entry
                LOG.debugf("preset entry of %s.%s is text; left out", kind.group(), kind.key());
            }
            return null;
        }
        JsonNode name = entry.get("name");
        if (name == null || !name.isTextual()) {
            return null;
        }
        String nameText = name.textValue();
        if (!Kses.escAttr(Kses.escAttr(nameText)).equals(nameText)) {
            return null;
        }
        JsonNode slug = entry.get("slug");
        if (slug != null && slug.isContainerNode()) {
            // WordPress stops with a PHP type error on a list or map slug
            LOG.debugf("preset slug of %s.%s is an array; left out", kind.group(), kind.key());
            return null;
        }
        if (slug == null || !slug.isTextual() || !classSafe(slug.textValue())) {
            return null;
        }
        Value value;
        String checked;
        if (kind.valueKey() == null) {
            JsonNode size = entry.get("size");
            if (!Supports.isSet(size)) {
                value = UNPRINTED;
                checked = "";
            } else if (size.isBoolean() || size.isContainerNode()) {
                value = UNPRINTED;
                checked = castText(size);
            } else {
                String text = fluid.fontSizeValue(entry, KEPT_SETTINGS).orElse(null);
                value = text == null ? UNPRINTED : new Value(true, text);
                checked = text == null ? "" : text;
            }
        } else {
            JsonNode raw = entry.get(kind.valueKey());
            if (!Supports.isSet(raw)) {
                value = ABSENT;
                checked = "";
            } else if (raw.isBoolean() || raw.isContainerNode()) {
                value = UNPRINTED;
                checked = castText(raw);
            } else {
                String text = castText(raw);
                value = new Value(true, text);
                checked = text;
            }
        }
        for (String property : kind.properties()) {
            if (CustomCssProcessor.phpTrim(kses.safeCss(property + ": " + checked))
                    .isEmpty()) {
                return null;
            }
        }
        if (value.text() != null && breaksOut(value.text())) {
            LOG.debugf(
                    "preset %s of %s.%s holds a brace, a semicolon or an escape of one; left out",
                    slug.textValue(), kind.group(), kind.key());
            return null;
        }
        return value;
    }

    private static JsonNode keptSettings() {
        ObjectNode settings = JsonNodeFactory.instance.objectNode();
        settings.putObject("typography");
        return settings;
    }

    /** PHP's string cast of a set JSON value: an array is {@code Array}. */
    private static String castText(JsonNode node) {
        if (node.isContainerNode()) {
            return "Array";
        }
        return PhpText.scalar(node);
    }

    /** {@code sanitize_html_class(slug) === slug}: only ASCII letters, digits, {@code _} and {@code -}. */
    private static boolean classSafe(String slug) {
        for (int i = 0; i < slug.length(); i++) {
            char ch = slug.charAt(i);
            if (!((ch >= 'a' && ch <= 'z')
                    || (ch >= 'A' && ch <= 'Z')
                    || (ch >= '0' && ch <= '9')
                    || ch == '_'
                    || ch == '-')) {
                return false;
            }
        }
        return true;
    }

    /**
     * Whether {@code text} holds <code>{</code>, <code>}</code> or {@code ;}, or a CSS escape that decodes to one: a
     * backslash and one to six hex digits whose value is 0x7B, 0x7D or 0x3B (any case, any leading zeros).
     */
    static boolean breaksOut(String text) {
        int n = text.length();
        for (int i = 0; i < n; i++) {
            char ch = text.charAt(i);
            if (ch == '{' || ch == '}' || ch == ';') {
                return true;
            }
            if (ch == '\\') {
                int value = 0;
                int digits = 0;
                int j = i + 1;
                while (j < n && digits < 6) {
                    int digit = hexDigit(text.charAt(j));
                    if (digit < 0) {
                        break;
                    }
                    value = value * 16 + digit;
                    digits++;
                    j++;
                }
                if (digits > 0 && (value == 0x7B || value == 0x7D || value == 0x3B)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static int hexDigit(char ch) {
        if (ch >= '0' && ch <= '9') {
            return ch - '0';
        }
        if (ch >= 'a' && ch <= 'f') {
            return ch - 'a' + 10;
        }
        if (ch >= 'A' && ch <= 'F') {
            return ch - 'A' + 10;
        }
        return -1;
    }

    /** Whether every key of an origin map is a PHP integer key. */
    private static boolean allIntegerKeys(JsonNode map) {
        for (Map.Entry<String, JsonNode> e : map.properties()) {
            if (!phpIntegerKey(e.getKey())) {
                return false;
            }
        }
        return true;
    }

    /** Whether PHP reads an array key as an integer: canonical decimal text ({@code 0}, {@code -1}) in 64 bits. */
    static boolean phpIntegerKey(String key) {
        int n = key.length();
        int start = n > 0 && key.charAt(0) == '-' ? 1 : 0;
        if (n == start || n - start > 19) {
            return false;
        }
        if (key.charAt(start) == '0' && (n - start > 1 || start == 1)) {
            return false;
        }
        for (int i = start; i < n; i++) {
            char ch = key.charAt(i);
            if (ch < '0' || ch > '9') {
                return false;
            }
        }
        if (n - start == 19) {
            String limit = start == 1 ? "9223372036854775808" : "9223372036854775807";
            return key.substring(start).compareTo(limit) <= 0;
        }
        return true;
    }
}
