package org.quarkword.lib.wpthemejson;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * The per-block metadata WordPress derives from a registered block type ({@code get_blocks_metadata}): the block's
 * selector, its feature selectors, the selector of each element inside it, its duotone selector, a selector per style
 * variation and its custom states. Immutable: the trees are copied in and out.
 *
 * @param duotone the duotone selector, or {@code null} when the block has none
 * @param states the block's {@code selectors.states}, or {@code null} when it declares none
 */
public record BlockMetadata(
        String name,
        String selector,
        Map<String, JsonNode> selectors,
        Map<String, String> elements,
        String duotone,
        Map<String, String> styleVariations,
        JsonNode states) {

    /** WordPress's elements in order, each with its selector. */
    static final String[][] ELEMENTS = {
        {"link", "a:where(:not(.wp-element-button))"},
        {"heading", "h1, h2, h3, h4, h5, h6"},
        {"h1", "h1"},
        {"h2", "h2"},
        {"h3", "h3"},
        {"h4", "h4"},
        {"h5", "h5"},
        {"h6", "h6"},
        {"button", ".wp-element-button, .wp-block-button__link"},
        {
            "caption",
            ".wp-element-caption, .wp-block-audio figcaption, .wp-block-embed figcaption, .wp-block-gallery figcaption,"
                    + " .wp-block-image figcaption, .wp-block-table figcaption, .wp-block-video figcaption"
        },
        {"cite", "cite"},
        {
            "textInput",
            "textarea, input:where([type=email],[type=number],[type=password],[type=search],[type=text],[type=tel],"
                    + "[type=url])"
        },
        {"select", "select"}
    };

    /** Block support features whose old {@code __experimentalSelector} gives a feature selector, in order. */
    private static final String[][] FEATURES = {
        {"__experimentalBorder", "border"},
        {"color", "color"},
        {"dimensions", "dimensions"},
        {"spacing", "spacing"},
        {"typography", "typography"}
    };

    public BlockMetadata {
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(selector, "selector");
        Map<String, JsonNode> s = new LinkedHashMap<>();
        Objects.requireNonNull(selectors, "selectors").forEach((k, v) -> s.put(k, PhpArrays.copy(v)));
        selectors = Collections.unmodifiableMap(s);
        elements = Collections.unmodifiableMap(new LinkedHashMap<>(Objects.requireNonNull(elements, "elements")));
        styleVariations = Collections.unmodifiableMap(
                new LinkedHashMap<>(Objects.requireNonNull(styleVariations, "styleVariations")));
        states = states == null ? null : PhpArrays.copy(states);
    }

    /** The feature selectors, copies. */
    @Override
    public Map<String, JsonNode> selectors() {
        Map<String, JsonNode> out = new LinkedHashMap<>();
        selectors.forEach((k, v) -> out.put(k, PhpArrays.copy(v)));
        return Collections.unmodifiableMap(out);
    }

    /** The custom states, a copy, or {@code null}. */
    @Override
    public JsonNode states() {
        return states == null ? null : PhpArrays.copy(states);
    }

    /** The metadata of one block type with the block style registry's style names for it. */
    static BlockMetadata of(BlockTypeData type, List<String> registeredStyles) {
        JsonNode declared = type.selectorsTree();
        JsonNode supports = type.supportsTree();
        boolean hasSelectors = !PhpArrays.isEmpty(declared);
        String root = rootSelector(type.name(), declared, supports, hasSelectors);

        Map<String, JsonNode> selectors = new LinkedHashMap<>();
        if (hasSelectors) {
            PhpArrays.asObject(declared).fields().forEachRemaining(e -> selectors.put(e.getKey(), e.getValue()));
        } else {
            selectors.put("root", PhpArrays.NODES.textNode(root));
            for (String[] feature : FEATURES) {
                JsonNode old = PhpArrays.get(PhpArrays.get(supports, feature[0]), "__experimentalSelector");
                if (old.isTextual()) {
                    ObjectNode node = PhpArrays.NODES.objectNode();
                    node.put("root", scope(root, old.textValue()));
                    selectors.put(feature[1], node);
                }
            }
        }

        Map<String, String> elements = new LinkedHashMap<>();
        List<String> rootParts = explode(root);
        for (String[] element : ELEMENTS) {
            List<String> parts = new ArrayList<>();
            for (String part : rootParts) {
                if (part.equals(element[1])) {
                    parts.clear();
                    parts.add(element[1]);
                    break;
                }
                parts.add(prepend(element[1], part + " "));
            }
            elements.put(element[0], String.join(",", parts));
        }

        String duotone = null;
        JsonNode declaredDuotone = PhpArrays.get(PhpArrays.get(declared, "filter"), "duotone");
        if (hasSelectors && declaredDuotone.isTextual() && !PhpArrays.isEmpty(declaredDuotone)) {
            duotone = declaredDuotone.textValue();
        } else {
            JsonNode old = PhpArrays.get(PhpArrays.get(supports, "color"), "__experimentalDuotone");
            if (old.isTextual() && !PhpArrays.isEmpty(old)) {
                duotone = scope(root, old.textValue());
            }
        }

        Map<String, String> variations = new LinkedHashMap<>();
        for (String style : type.styleNames()) {
            variations.put(style, variationSelector(style, root));
        }
        for (String style : registeredStyles) {
            variations.put(style, variationSelector(style, root));
        }

        JsonNode states = PhpArrays.get(declared, "states");
        return new BlockMetadata(
                type.name(),
                root,
                selectors,
                elements,
                duotone,
                variations,
                hasSelectors && PhpArrays.isArray(states) ? states : null);
    }

    /**
     * {@code wp_get_block_css_selector}: {@code selectors.root}, else a string {@code supports.__experimentalSelector},
     * else {@code .wp-block-} and the name with {@code core/} removed and {@code /} as {@code -}.
     */
    private static String rootSelector(String name, JsonNode declared, JsonNode supports, boolean hasSelectors) {
        JsonNode root = PhpArrays.get(declared, "root");
        if (hasSelectors && root.isTextual()) {
            return root.textValue();
        }
        JsonNode old = PhpArrays.get(supports, "__experimentalSelector");
        if (old.isTextual()) {
            return old.textValue();
        }
        return ".wp-block-" + name.replace("core/", "").replace('/', '-');
    }

    /** PHP's {@code explode(',', $text)}. */
    static List<String> explode(String text) {
        List<String> parts = new ArrayList<>();
        int start = 0;
        for (int i = text.indexOf(','); i >= 0; i = text.indexOf(',', start)) {
            parts.add(text.substring(start, i));
            start = i + 1;
        }
        parts.add(text.substring(start));
        return parts;
    }

    /**
     * {@code split_selector_list}: the parts of a selector list, split at the commas outside parentheses, brackets,
     * quotes and comments, each trimmed of spaces, tabs and line breaks; empty parts are dropped.
     */
    static List<String> split(String selector) {
        List<String> parts = new ArrayList<>();
        for (String part : parts(selector)) {
            if (!part.isEmpty()) {
                parts.add(part);
            }
        }
        return parts;
    }

    /** The trimmed parts of a selector list, empty ones kept (as {@code prepend_to_selector} sees them). */
    static List<String> parts(String selector) {
        List<String> parts = new ArrayList<>();
        int depth = 0;
        char quote = 0;
        int start = 0;
        int n = selector.length();
        for (int i = 0; i < n; i++) {
            char c = selector.charAt(i);
            if (quote != 0) {
                if (c == '\\') {
                    i++;
                } else if (c == quote) {
                    quote = 0;
                }
                continue;
            }
            if (c == '\\') {
                i++;
            } else if (c == '"' || c == '\'') {
                quote = c;
            } else if (c == '/' && i + 1 < n && selector.charAt(i + 1) == '*') {
                int end = selector.indexOf("*/", i + 2);
                i = end < 0 ? n : end + 1;
            } else if (c == '(' || c == '[') {
                depth++;
            } else if ((c == ')' || c == ']') && depth > 0) {
                depth--;
            } else if (c == ',' && depth == 0) {
                parts.add(trim(selector.substring(start, i)));
                start = i + 1;
            }
        }
        parts.add(trim(selector.substring(start)));
        return parts;
    }

    /** {@code prepend_to_selector}: each part of the list prefixed, joined with {@code ", "}. */
    static String prepend(String selector, String prefix) {
        List<String> out = new ArrayList<>();
        for (String part : parts(selector)) {
            out.add(prefix + part);
        }
        return String.join(", ", out);
    }

    /**
     * {@code scope_selector}: every part of the selector inside every part of the scope, joined with {@code ", "}; an
     * empty scope keeps the selector.
     */
    static String scope(String scope, String selector) {
        if (scope.isEmpty()) {
            return selector;
        }
        List<String> out = new ArrayList<>();
        List<String> selectors = split(selector);
        for (String outer : split(scope)) {
            for (String inner : selectors) {
                out.add(outer + " " + inner);
            }
        }
        return String.join(", ", out);
    }

    /**
     * The variation's selector: {@code .is-style-<name>} after the first run of characters other than white space and
     * colons in each part of the block's selector, or the class alone for an empty selector ({@code ""}, {@code "0"}).
     */
    static String variationSelector(String name, String selector) {
        String variation = ".is-style-" + name;
        if (PhpArrays.isEmpty(PhpArrays.NODES.textNode(selector))) {
            return variation;
        }
        List<String> out = new ArrayList<>();
        for (String part : split(selector)) {
            int i = 0;
            while (i < part.length() && (part.charAt(i) == ':' || isSpace(part.charAt(i)))) {
                i++;
            }
            int j = i;
            while (j < part.length() && part.charAt(j) != ':' && !isSpace(part.charAt(j))) {
                j++;
            }
            out.add(j > i ? part.substring(0, j) + variation + part.substring(j) : part);
        }
        return String.join(", ", out);
    }

    private static String trim(String s) {
        int a = 0;
        int b = s.length();
        while (a < b && isTrimmed(s.charAt(a))) {
            a++;
        }
        while (b > a && isTrimmed(s.charAt(b - 1))) {
            b--;
        }
        return s.substring(a, b);
    }

    /** White space as a regular expression's {@code \\s} knows it. */
    private static boolean isSpace(char c) {
        return c == ' ' || c == '\t' || c == '\n' || c == '\r' || c == '\f' || c == 0x0B;
    }

    private static boolean isTrimmed(char c) {
        return c == ' ' || c == '\t' || c == '\n' || c == '\r';
    }
}
