package org.quarkword.blocksrender.runtime.supports;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.TextNode;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import org.quarkword.blocks.BlockType;

/**
 * WordPress's {@code wp_get_block_css_selector(block_type, target, fallback)}: the CSS selector a block type's
 * {@code selectors} (or its legacy {@code __experimentalSelector} supports) give a feature. Values are returned as
 * the type holds them, so a selector that is not text comes back as that JSON value. Internal to blocks-render, no
 * compatibility promise.
 *
 * <ul>
 *   <li>The root selector ({@link #root}): {@code selectors.root} when set (not null), else a text
 *       {@code supports.__experimentalSelector}, else {@code .wp-block-} plus the name with {@code core/} dropped and
 *       {@code /} as {@code -}.
 *   <li>A one-step path {@code [feature]}: when the type has selectors (a non-empty object), a text
 *       {@code selectors[feature]}, or the truthy {@code root} of an array {@code selectors[feature]}; without
 *       selectors, a set {@code supports[feature].__experimentalSelector}: scoped under the root selector (as text)
 *       when truthy, as it is otherwise. Otherwise the root selector with {@code fallback}, else none. A list
 *       {@code ["root"]} is the feature {@code root}.
 *   <li>A longer path: the truthy value at the path in {@code selectors}; otherwise, with {@code fallback}, the
 *       selector of the dotted text of the first step (as {@link #of(BlockType, String, boolean)}), else none.
 * </ul>
 */
public final class BlockSelectors {

    private BlockSelectors() {}

    /** The root selector ({@code wp_get_block_css_selector(type)}). */
    public static JsonNode root(BlockType type) {
        Objects.requireNonNull(type, "type");
        return root(type.selectors(), type.supports(), type.name());
    }

    /** The selector for the feature path {@code target}; empty for none (PHP's null). */
    public static Optional<JsonNode> of(BlockType type, List<String> target, boolean fallback) {
        Objects.requireNonNull(type, "type");
        Objects.requireNonNull(target, "target");
        return Optional.ofNullable(path(type.selectors(), type.supports(), type.name(), target, fallback));
    }

    /**
     * The selector for a target written as text: {@code ""} and {@code "0"} give none, {@code "root"} the root
     * selector, anything else the path of its {@code .}-separated parts.
     */
    public static Optional<JsonNode> of(BlockType type, String target, boolean fallback) {
        Objects.requireNonNull(type, "type");
        Objects.requireNonNull(target, "target");
        return Optional.ofNullable(text(type.selectors(), type.supports(), type.name(), target, fallback));
    }

    private static JsonNode text(JsonNode selectors, JsonNode supports, String name, String target, boolean fallback) {
        if (target.isEmpty() || "0".equals(target)) {
            return null;
        }
        if ("root".equals(target)) {
            return root(selectors, supports, name);
        }
        List<String> path = new ArrayList<>();
        int from = 0;
        int dot;
        while ((dot = target.indexOf('.', from)) >= 0) {
            path.add(target.substring(from, dot));
            from = dot + 1;
        }
        path.add(target.substring(from));
        return path(selectors, supports, name, path, fallback);
    }

    private static JsonNode path(
            JsonNode selectors, JsonNode supports, String name, List<String> path, boolean fallback) {
        if (path.isEmpty()) {
            return null;
        }
        boolean hasSelectors = Supports.truthy(selectors);
        if (path.size() == 1) {
            JsonNode feature = feature(selectors, supports, name, path.get(0), hasSelectors);
            if (feature != null) {
                return feature;
            }
            return fallback ? root(selectors, supports, name) : null;
        }
        if (hasSelectors) {
            JsonNode node = selectors;
            for (String step : path) {
                node = step(node, step);
                if (node == null) {
                    break;
                }
            }
            if (Supports.truthy(node)) {
                return node;
            }
        }
        if (!fallback) {
            return null;
        }
        return text(selectors, supports, name, path.get(0), true);
    }

    private static JsonNode feature(
            JsonNode selectors, JsonNode supports, String name, String feature, boolean hasSelectors) {
        if (hasSelectors) {
            JsonNode value = step(selectors, feature);
            if (value != null && value.isContainerNode()) {
                JsonNode root = step(value, "root");
                return Supports.truthy(root) ? root : null;
            }
            return value != null && value.isTextual() ? value : null;
        }
        JsonNode legacy = step(step(supports, feature), "__experimentalSelector");
        if (legacy == null || !Supports.truthy(legacy)) {
            return legacy;
        }
        String text = PhpText.scalar(legacy);
        if (text == null) {
            // WordPress stops with a type error on an array here
            return null;
        }
        String root = PhpText.scalar(root(selectors, supports, name));
        return TextNode.valueOf(CustomCssProcessor.scope(root == null ? "" : root, text));
    }

    private static JsonNode root(JsonNode selectors, JsonNode supports, String name) {
        if (Supports.truthy(selectors)) {
            JsonNode root = step(selectors, "root");
            if (Supports.isSet(root)) {
                return root;
            }
        }
        JsonNode legacy = step(supports, "__experimentalSelector");
        if (legacy != null && legacy.isTextual()) {
            return legacy;
        }
        return TextNode.valueOf(defaultRoot(name));
    }

    /** {@code .wp-block-} plus the name with {@code core/} dropped and {@code /} as {@code -}. */
    static String defaultRoot(String name) {
        return ".wp-block-" + name.replace("core/", "").replace('/', '-');
    }

    /** One step of PHP array access: an object member, or a list entry by its canonical index; null when missing. */
    private static JsonNode step(JsonNode node, String key) {
        if (node == null) {
            return null;
        }
        if (node.isObject()) {
            JsonNode value = node.get(key);
            return value == null || value.isNull() ? null : value;
        }
        if (node.isArray()) {
            int index = canonicalIndex(key);
            return index >= 0 && index < node.size() && !node.get(index).isNull() ? node.get(index) : null;
        }
        return null;
    }

    private static int canonicalIndex(String key) {
        if (key.isEmpty() || key.length() > 9 || (key.length() > 1 && key.charAt(0) == '0')) {
            return -1;
        }
        int value = 0;
        for (int i = 0; i < key.length(); i++) {
            char c = key.charAt(i);
            if (c < '0' || c > '9') {
                return -1;
            }
            value = value * 10 + (c - '0');
        }
        return value;
    }
}
