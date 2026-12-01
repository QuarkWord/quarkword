package org.quarkword.blocksrender.runtime.supports;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.NullNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.node.TextNode;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.quarkword.blocks.BlockType;
import org.quarkword.lib.wpstyleengine.StyleEngine;

/**
 * The rules of WordPress's block states support ({@code wp_render_block_states_support}): what a block's
 * {@code style} attribute asks for in its pseudo states and its responsive breakpoints, as raw declarations per
 * selector, before the instance class, the {@code !important} flags and the fallback border styles are applied.
 *
 * <p>The rules, in order:
 *
 * <ol>
 *   <li>for {@code core/button} and {@code core/navigation-link} only, each of {@code :hover}, {@code :focus},
 *       {@code :focus-visible} and {@code :active} whose value is a non-empty array;
 *   <li>for each breakpoint of the theme's viewport media queries ({@code @mobile}, then {@code @tablet}, the ones the
 *       theme's settings keep) whose value is a non-empty array, in that breakpoint's media query: its own styles
 *       (without {@code elements} and the block's pseudo states), then its {@code elements}, then the block's pseudo
 *       states nested under it.
 * </ol>
 *
 * <p>A state object is split into groups by the type's {@code selectors}: a feature whose selector is text goes to
 * it; a feature whose selector is an object and whose value is an array gives each of its sub-features that has a
 * text selector (other than {@code root}) and is present its own group, and the rest, when not empty, goes to the
 * feature's text {@code root} or else the block's; any other feature goes to the block's {@code selectors.root}
 * (which may be missing). Groups with the same selector merge, in first-seen order. Each group drops
 * {@code layout}, has its {@code var:preset|...} texts turned into custom properties
 * ({@link #normalizePresetVars}) and is given to the style engine; a non-blank text
 * {@code typography.textAlign} of the group as written adds {@code text-align}. Groups without declarations are left
 * out.
 *
 * <p>Element styles under a breakpoint use the element selectors of theme.json scoped by the block's root selector
 * ({@link BlockSelectors#root}): its top-level parts, trimmed, each prefixed (with a space) to every top-level part of
 * the element selector, or kept alone when the part is the element selector; the parts are joined with {@code ,}.
 * Each element whose style is a non-empty array gives its style without its pseudo states, then each of its pseudo
 * states (links and buttons only) whose value is a non-empty array, in theme.json's order.
 */
public final class StateRules {

    /** The pseudo states, in the order their rules come. */
    static final List<String> PSEUDO_STATES = List.of(":hover", ":focus", ":focus-visible", ":active");

    /** The block types whose pseudo states apply. */
    static final List<String> PSEUDO_BLOCKS = List.of("core/button", "core/navigation-link");

    /**
     * The element selectors of theme.json ({@code WP_Theme_JSON::ELEMENTS} of WordPress 7.1.3, as php answers
     * {@code constant('WP_Theme_JSON::ELEMENTS')}), in its order.
     */
    static final Map<String, String> ELEMENTS = elements();

    /**
     * The pseudo selectors of the elements that have some ({@code WP_Theme_JSON::VALID_ELEMENT_PSEUDO_SELECTORS} of
     * WordPress 7.1.3, as php answers it), in its order.
     */
    static final Map<String, List<String>> ELEMENT_PSEUDO_STATES = Map.of(
            "link", List.of(":link", ":any-link", ":visited", ":hover", ":focus", ":focus-visible", ":active"),
            "button", List.of(":link", ":any-link", ":visited", ":hover", ":focus", ":focus-visible", ":active"));

    private static final JsonNodeFactory NODES = JsonNodeFactory.instance;
    private static final String PRESET = "var:preset|";

    private StateRules() {}

    /**
     * One rule: the state appended to the selector, the selector the type gives (text, or {@code null} for the
     * block's missing root), the raw declarations of the style engine (plus {@code text-align}) and the media query,
     * {@code null} for a pseudo state of the block itself. {@link #toJson} is the form WordPress hashes.
     */
    public record Rule(String state, JsonNode selector, ObjectNode declarations, String rulesGroup) {

        public Rule {
            Objects.requireNonNull(state, "state");
            Objects.requireNonNull(selector, "selector");
            Objects.requireNonNull(declarations, "declarations");
        }

        /** {@code {"state", "selector", "declarations"[, "rules_group"]}}, in that order. */
        public ObjectNode toJson() {
            ObjectNode json = NODES.objectNode();
            json.put("state", state);
            json.set("selector", selector);
            json.set("declarations", declarations);
            if (rulesGroup != null) {
                json.put("rules_group", rulesGroup);
            }
            return json;
        }
    }

    /**
     * The rules of a block of {@code type} whose {@code style} attribute is {@code style}.
     *
     * @param queries the theme's viewport media queries without the desktop one, keyed {@code "@mobile"} and
     *     {@code "@tablet"}
     */
    public static List<Rule> collect(BlockType type, JsonNode style, LinkedHashMap<String, String> queries) {
        Objects.requireNonNull(type, "type");
        return collect(type.name(), type.selectors(), BlockSelectors.root(type), style, queries);
    }

    /**
     * {@link #collect(BlockType, JsonNode, LinkedHashMap)} on the parts of a type: its name, its {@code selectors} and
     * its root selector ({@code wp_get_block_css_selector}).
     */
    static List<Rule> collect(
            String name, JsonNode selectors, JsonNode root, JsonNode style, LinkedHashMap<String, String> queries) {
        Objects.requireNonNull(queries, "queries");
        List<Rule> rules = new ArrayList<>();
        if (style == null || !style.isObject()) {
            return rules;
        }
        boolean pseudo = PSEUDO_BLOCKS.contains(name);
        if (pseudo) {
            for (String state : PSEUDO_STATES) {
                JsonNode value = style.get(state);
                if (nonEmptyArray(value)) {
                    groupRules(rules, selectors, value, state, null);
                }
            }
        }
        for (Map.Entry<String, String> query : queries.entrySet()) {
            JsonNode breakpoint = style.get(query.getKey());
            if (!nonEmptyArray(breakpoint)) {
                continue;
            }
            String group = query.getValue();
            ObjectNode own = entries(breakpoint);
            own.remove("elements");
            if (pseudo) {
                own.remove(PSEUDO_STATES);
            }
            groupRules(rules, selectors, own, "", group);
            JsonNode elements = breakpoint.isObject() ? breakpoint.get("elements") : null;
            if (elements != null && elements.isObject()) {
                elementRules(rules, root, elements, group);
            }
            if (pseudo && breakpoint.isObject()) {
                for (String state : PSEUDO_STATES) {
                    JsonNode value = breakpoint.get(state);
                    if (nonEmptyArray(value)) {
                        groupRules(rules, selectors, value, state, group);
                    }
                }
            }
        }
        return rules;
    }

    /**
     * WordPress's {@code wp_normalize_state_preset_vars}: a copy of {@code value} in which every text that starts
     * with {@code var:preset|} becomes {@code var(--wp--} plus the rest, {@code |} replaced by {@code --}, plus
     * {@code )}, at any depth; keys and other values are kept. Not recursive, so any depth is safe.
     */
    public static JsonNode normalizePresetVars(JsonNode value) {
        Objects.requireNonNull(value, "value");
        if (!value.isContainerNode()) {
            return normalizeScalar(value);
        }
        JsonNode copy = value.isObject() ? NODES.objectNode() : NODES.arrayNode();
        Deque<JsonNode[]> work = new ArrayDeque<>();
        work.push(new JsonNode[] {value, copy});
        while (!work.isEmpty()) {
            JsonNode[] pair = work.pop();
            JsonNode from = pair[0];
            if (from.isObject()) {
                ObjectNode to = (ObjectNode) pair[1];
                for (Map.Entry<String, JsonNode> e : from.properties()) {
                    to.set(e.getKey(), copyChild(e.getValue(), work));
                }
            } else {
                ArrayNode to = (ArrayNode) pair[1];
                for (JsonNode child : from) {
                    to.add(copyChild(child, work));
                }
            }
        }
        return copy;
    }

    private static JsonNode copyChild(JsonNode child, Deque<JsonNode[]> work) {
        if (!child.isContainerNode()) {
            return normalizeScalar(child);
        }
        JsonNode copy = child.isObject() ? NODES.objectNode() : NODES.arrayNode();
        work.push(new JsonNode[] {child, copy});
        return copy;
    }

    private static JsonNode normalizeScalar(JsonNode value) {
        if (!value.isTextual() || !value.textValue().startsWith(PRESET)) {
            return value;
        }
        String rest = value.textValue().substring(PRESET.length()).replace("|", "--");
        return TextNode.valueOf("var(--wp--preset--" + rest + ")");
    }

    /** Splits {@code state} into selector groups and adds the rule of each group that has declarations. */
    private static void groupRules(List<Rule> rules, JsonNode selectors, JsonNode state, String name, String group) {
        JsonNode blockRoot = selectors != null && selectors.isObject() ? selectors.get("root") : null;
        // the groups by PHP array key (a missing root is the key ""), with the selector they were first given
        Map<String, Group> groups = new LinkedHashMap<>();
        for (Map.Entry<String, JsonNode> feature : properties(state)) {
            String key = feature.getKey();
            JsonNode value = feature.getValue();
            JsonNode featureSelector = selectors != null && selectors.isObject() ? selectors.get(key) : null;
            if (featureSelector != null && featureSelector.isTextual()) {
                add(groups, featureSelector, key, value);
            } else if (featureSelector != null && featureSelector.isObject() && value.isContainerNode()) {
                ObjectNode rest = entries(value);
                for (Map.Entry<String, JsonNode> sub : featureSelector.properties()) {
                    if (!"root".equals(sub.getKey()) && sub.getValue().isTextual() && rest.has(sub.getKey())) {
                        ObjectNode part = NODES.objectNode();
                        part.set(sub.getKey(), rest.remove(sub.getKey()));
                        add(groups, sub.getValue(), key, part);
                    }
                }
                if (!rest.isEmpty()) {
                    JsonNode featureRoot = featureSelector.get("root");
                    add(groups, featureRoot != null && featureRoot.isTextual() ? featureRoot : blockRoot, key, rest);
                }
            } else {
                add(groups, blockRoot, key, value);
            }
        }
        for (Group g : groups.values()) {
            ObjectNode declarations = declarations(g.style);
            if (!declarations.isEmpty()) {
                rules.add(
                        new Rule(name, g.selector == null ? NullNode.getInstance() : g.selector, declarations, group));
            }
        }
    }

    private static final class Group {
        final JsonNode selector;
        final ObjectNode style = NODES.objectNode();

        Group(JsonNode selector) {
            this.selector = selector;
        }
    }

    /** Merges {@code {feature: value}} into the group of {@code selector}. */
    private static void add(Map<String, Group> groups, JsonNode selector, String feature, JsonNode value) {
        String key = selector == null || selector.isNull() ? "" : phpKey(selector);
        Group group =
                groups.computeIfAbsent(key, k -> new Group(selector == null || selector.isNull() ? null : selector));
        JsonNode existing = group.style.get(feature);
        if (existing != null && existing.isObject() && value.isObject()) {
            ObjectNode merged = existing.deepCopy();
            merged.setAll((ObjectNode) value);
            group.style.set(feature, merged);
        } else {
            group.style.set(feature, value);
        }
    }

    /** The PHP array key text of a selector value. */
    private static String phpKey(JsonNode selector) {
        String text = PhpText.scalar(selector);
        return text == null ? selector.toString() : text;
    }

    /** The element rules of a breakpoint's {@code elements} object. */
    private static void elementRules(List<Rule> rules, JsonNode root, JsonNode elements, String group) {
        for (Map.Entry<String, JsonNode> e : elements.properties()) {
            String elementSelector = ELEMENTS.get(e.getKey());
            JsonNode value = e.getValue();
            if (elementSelector == null || !nonEmptyArray(value)) {
                continue;
            }
            TextNode selector = TextNode.valueOf(scoped(root, elementSelector));
            List<String> pseudo = ELEMENT_PSEUDO_STATES.getOrDefault(e.getKey(), List.of());
            ObjectNode own = entries(value);
            own.remove(pseudo);
            ObjectNode declarations = declarations(own);
            if (!declarations.isEmpty()) {
                rules.add(new Rule("", selector, declarations, group));
            }
            if (!value.isObject()) {
                continue;
            }
            for (String state : pseudo) {
                JsonNode stateValue = value.get(state);
                if (nonEmptyArray(stateValue)) {
                    ObjectNode stateDeclarations = declarations(entries(stateValue));
                    if (!stateDeclarations.isEmpty()) {
                        rules.add(new Rule(state, selector, stateDeclarations, group));
                    }
                }
            }
        }
    }

    /** The element selector scoped by the block's root selector. */
    static String scoped(JsonNode root, String elementSelector) {
        String rootText = root == null ? "" : PhpText.scalar(root);
        if (rootText == null) {
            rootText = "";
        }
        List<String> elementParts = StateSelector.topLevelParts(elementSelector);
        StringBuilder out = new StringBuilder();
        for (String raw : StateSelector.topLevelParts(rootText)) {
            String part = CustomCssProcessor.phpTrim(raw);
            if (part.isEmpty()) {
                continue;
            }
            if (part.equals(elementSelector)) {
                append(out, part);
                continue;
            }
            for (String element : elementParts) {
                append(out, part + " " + element);
            }
        }
        return out.toString();
    }

    private static void append(StringBuilder out, String part) {
        if (!out.isEmpty()) {
            out.append(',');
        }
        out.append(part);
    }

    /**
     * The declarations of one group: the style engine's raw declarations of the normalised group (without
     * {@code layout}), plus {@code text-align} from the group's own non-blank text {@code typography.textAlign}.
     */
    private static ObjectNode declarations(ObjectNode style) {
        ObjectNode normalized = (ObjectNode) normalizePresetVars(style);
        normalized.remove("layout");
        ObjectNode declarations = NODES.objectNode();
        StyleEngine.getStyles(normalized).declarations().forEach(declarations::set);
        JsonNode typography = style.get("typography");
        JsonNode textAlign = typography != null && typography.isObject() ? typography.get("textAlign") : null;
        if (textAlign != null
                && textAlign.isTextual()
                && !CustomCssProcessor.phpTrim(textAlign.textValue()).isEmpty()) {
            declarations.set("text-align", textAlign);
        }
        return declarations;
    }

    /** A non-empty array to PHP: a non-empty JSON object or list. */
    private static boolean nonEmptyArray(JsonNode node) {
        return node != null && node.isContainerNode() && !node.isEmpty();
    }

    /** The entries of a PHP array as an object (a list's entries under their index keys); a shallow copy. */
    private static ObjectNode entries(JsonNode array) {
        ObjectNode out = NODES.objectNode();
        for (Map.Entry<String, JsonNode> e : properties(array)) {
            out.set(e.getKey(), e.getValue());
        }
        return out;
    }

    private static Iterable<Map.Entry<String, JsonNode>> properties(JsonNode array) {
        if (array.isObject()) {
            return array.properties();
        }
        List<Map.Entry<String, JsonNode>> out = new ArrayList<>(array.size());
        for (int i = 0; i < array.size(); i++) {
            out.add(Map.entry(Integer.toString(i), array.get(i)));
        }
        return out;
    }

    private static Map<String, String> elements() {
        Map<String, String> table = new LinkedHashMap<>();
        table.put("link", "a:where(:not(.wp-element-button))");
        table.put("heading", "h1, h2, h3, h4, h5, h6");
        table.put("h1", "h1");
        table.put("h2", "h2");
        table.put("h3", "h3");
        table.put("h4", "h4");
        table.put("h5", "h5");
        table.put("h6", "h6");
        table.put("button", ".wp-element-button, .wp-block-button__link");
        table.put(
                "caption",
                ".wp-element-caption, .wp-block-audio figcaption, .wp-block-embed figcaption, .wp-block-gallery"
                        + " figcaption, .wp-block-image figcaption, .wp-block-table figcaption, .wp-block-video"
                        + " figcaption");
        table.put("cite", "cite");
        table.put(
                "textInput",
                "textarea, input:where([type=email],[type=number],[type=password],[type=search],[type=text],"
                        + "[type=tel],[type=url])");
        table.put("select", "select");
        return Collections.unmodifiableMap(table);
    }
}
