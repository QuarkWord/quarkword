package org.quarkword.blocksrender.runtime.supports;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.NullNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.node.TextNode;
import java.util.Map;
import org.quarkword.lib.wpstyleengine.StyleEngine;

/**
 * The block gap values of the layout support: WordPress's {@code wp_sanitize_block_gap_value} and the conversion of a
 * spacing preset reference into its custom property. Internal to blocks-render, no compatibility promise.
 */
public final class GapValues {

    private static final String PRESET = "var:preset|spacing|";

    private GapValues() {}

    /**
     * {@code wp_sanitize_block_gap_value(value)}: a text that is not PHP-empty and holds a backslash, {@code (},
     * {@code &}, {@code =}, <code>}</code> or {@code /*} is refused. A map or a list keeps its keys, each entry that is
     * not a scalar or is refused becoming null; a refused scalar becomes null; every other value (numbers, booleans,
     * null, accepted text) comes back as it is. A missing value is {@code null}.
     */
    public static JsonNode sanitize(JsonNode value) {
        if (value == null || value.isMissingNode()) {
            return null;
        }
        if (value.isObject()) {
            ObjectNode out = JsonNodeFactory.instance.objectNode();
            for (Map.Entry<String, JsonNode> entry : value.properties()) {
                out.set(entry.getKey(), entry(entry.getValue()));
            }
            return out;
        }
        if (value.isArray()) {
            ArrayNode out = JsonNodeFactory.instance.arrayNode();
            for (JsonNode element : value) {
                out.add(entry(element));
            }
            return out;
        }
        return refused(value) ? NullNode.getInstance() : value;
    }

    private static JsonNode entry(JsonNode value) {
        if (value.isContainerNode() || value.isNull() || refused(value)) {
            return NullNode.getInstance();
        }
        return value;
    }

    private static boolean refused(JsonNode value) {
        if (!value.isTextual()) {
            return false;
        }
        String text = value.textValue();
        if (text.isEmpty() || "0".equals(text)) {
            return false;
        }
        for (int i = 0; i < text.length(); i++) {
            char ch = text.charAt(i);
            if (ch == '\\' || ch == '(' || ch == '&' || ch == '=' || ch == '}') {
                return true;
            }
            if (ch == '/' && i + 1 < text.length() && text.charAt(i + 1) == '*') {
                return true;
            }
        }
        return false;
    }

    /**
     * A gap text as CSS: text holding {@code var:preset|spacing|} becomes
     * {@code var(--wp--preset--spacing--<slug>)}, the slug being the kebab-cased text after the last {@code |};
     * anything else comes back as it is.
     */
    public static String toCss(String value) {
        if (!value.contains(PRESET)) {
            return value;
        }
        String slug = value.substring(value.lastIndexOf('|') + 1);
        return "var(--wp--preset--spacing--" + StyleEngine.toKebabCase(slug) + ")";
    }

    /** {@link #toCss(String)} on a text node; any other value unchanged. */
    static JsonNode toCss(JsonNode value) {
        return value != null && value.isTextual() ? TextNode.valueOf(toCss(value.textValue())) : value;
    }
}
