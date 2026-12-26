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
                    node.put("root", Selectors.scope(root, old.textValue()));
                    selectors.put(feature[1], node);
                }
            }
        }

        Map<String, String> elements = new LinkedHashMap<>();
        List<String> rootParts = Selectors.explode(root);
        for (String[] element : ELEMENTS) {
            List<String> parts = new ArrayList<>();
            for (String part : rootParts) {
                if (part.equals(element[1])) {
                    parts.clear();
                    parts.add(element[1]);
                    break;
                }
                parts.add(Selectors.prepend(element[1], part + " "));
            }
            elements.put(element[0], String.join(",", parts));
        }

        String duotone = null;
        JsonNode declaredDuotone = PhpArrays.get(PhpArrays.get(declared, "filter"), "duotone");
        if (hasSelectors && declaredDuotone.isTextual() && !PhpArrays.isEmpty(declaredDuotone)) {
            duotone = declaredDuotone.textValue();
        } else {
            // a number or true is the selector's text, as PHP's string functions read it
            JsonNode old = PhpArrays.get(PhpArrays.get(supports, "color"), "__experimentalDuotone");
            if (old.isValueNode() && !PhpArrays.isEmpty(old)) {
                duotone = Selectors.scope(root, PhpArrays.toPhpString(old));
            }
        }

        Map<String, String> variations = new LinkedHashMap<>();
        for (String style : type.styleNames()) {
            variations.put(style, Selectors.variation(style, root));
        }
        for (String style : registeredStyles) {
            variations.put(style, Selectors.variation(style, root));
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
     * {@code wp_get_block_css_selector}: {@code selectors.root} (a number or boolean as its text), else a string
     * {@code supports.__experimentalSelector}, else {@code .wp-block-} and the name with {@code core/} removed and
     * {@code /} as {@code -}.
     */
    private static String rootSelector(String name, JsonNode declared, JsonNode supports, boolean hasSelectors) {
        JsonNode root = PhpArrays.get(declared, "root");
        if (hasSelectors && root.isValueNode() && !root.isNull()) {
            return PhpArrays.toPhpString(root);
        }
        JsonNode old = PhpArrays.get(supports, "__experimentalSelector");
        if (old.isTextual()) {
            return old.textValue();
        }
        return ".wp-block-" + name.replace("core/", "").replace('/', '-');
    }
}
