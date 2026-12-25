package org.quarkword.blocksrender.runtime.supports.wrapper;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.quarkword.blocks.BlockType;
import org.quarkword.blocksrender.runtime.supports.Supports;
import org.quarkword.lib.wpstyleengine.StyleEngine;
import org.quarkword.lib.wpstyleengine.StyleResult;

/**
 * Reading a block's style attribute as the supports' PHP reads nested keys, and shaping the style engine's output
 * into a support's answer.
 */
final class StyleValues {

    private StyleValues() {}

    /**
     * The value at {@code keys} below {@code root}, as PHP's {@code $root['a']['b'] ?? null} gives it: each step
     * descends into an object only (a string, a number or a list has no such key), and a JSON null is no value.
     */
    static JsonNode at(JsonNode root, String... keys) {
        JsonNode node = root;
        for (String key : keys) {
            if (node == null || !node.isObject()) {
                return null;
            }
            node = node.get(key);
        }
        return node == null || node.isNull() || node.isMissingNode() ? null : node;
    }

    /** {@code {group: values}}, the block style object the style engine reads. */
    static ObjectNode group(String group, ObjectNode values) {
        ObjectNode styles = JsonNodeFactory.instance.objectNode();
        styles.set(group, values);
        return styles;
    }

    /**
     * The support's answer: {@code class} (the engine's class names) and {@code style} (its CSS), each when non-empty.
     */
    static Map<String, String> classAndStyle(String classes, String css) {
        Map<String, String> out = new LinkedHashMap<>(2);
        if (!classes.isEmpty()) {
            out.put("class", classes);
        }
        if (!css.isEmpty()) {
            out.put("style", css);
        }
        return out;
    }

    /** {@link #classAndStyle} of an engine result. */
    static Map<String, String> of(StyleResult result) {
        return classAndStyle(result.classnames(), result.css());
    }

    /**
     * The shared step of spacing and dimensions: nothing when the group's serialization is skipped as a whole or the
     * style attribute is PHP-empty; otherwise each feature of {@code group} the type supports and does not skip, as
     * the style engine's inline CSS.
     */
    static Map<String, String> inlineGroup(
            BlockType type, ObjectNode preparedAttributes, String group, List<String> features) {
        Optional<BlockType> registered = Optional.of(type);
        if (Supports.skipSerialization(registered, group, null)) {
            return Map.of();
        }
        JsonNode style = preparedAttributes.get("style");
        if (Supports.phpEmpty(style)) {
            return Map.of();
        }
        ObjectNode values = JsonNodeFactory.instance.objectNode();
        for (String feature : features) {
            if (Supports.hasSupport(registered, List.of(group, feature), false)
                    && !Supports.skipSerialization(registered, group, feature)) {
                JsonNode value = at(style, group, feature);
                if (value != null) {
                    values.set(feature, value);
                }
            }
        }
        String css = StyleEngine.getStyles(group(group, values)).css();
        return css.isEmpty() ? Map.of() : Map.of("style", css);
    }
}
