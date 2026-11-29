package org.quarkword.blocksrender.runtime.supports.wrapper;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.quarkword.blocks.BlockType;
import org.quarkword.blocksrender.runtime.PhpNumeric;
import org.quarkword.blocksrender.runtime.supports.Supports;
import org.quarkword.blocksrender.supports.WrapperSupport;
import org.quarkword.lib.wpstyleengine.StyleEngine;

/**
 * WordPress's {@code border} support. The features (color, radius, style, width) are read from
 * {@code supports.__experimentalBorder}, which {@code true} turns on as a whole, and so are their serialization skips;
 * the whole support is skipped by {@code supports.border.__experimentalSkipSerialization}, the only thing the plain
 * {@code border} key does. A numeric radius or width gets {@code px}; a present {@code borderColor} attribute wins
 * over {@code style.border.color}; the four sides are read (width, color and style, each unless its feature is
 * skipped) when colour or width is supported. The CSS and the border colour classes come from the style engine;
 * nothing is stored.
 */
@ApplicationScoped
@Priority(600)
public class BorderSupport implements WrapperSupport {

    private static final String FEATURES = "__experimentalBorder";
    private static final List<String> SIDES = List.of("top", "right", "bottom", "left");

    @Override
    public String name() {
        return "border";
    }

    @Override
    public Map<String, String> apply(BlockType type, ObjectNode preparedAttributes) {
        Optional<BlockType> registered = Optional.of(type);
        if (Supports.skipSerialization(registered, "border", null)) {
            return Map.of();
        }
        JsonNode border = StyleValues.at(preparedAttributes.get("style"), "border");
        ObjectNode values = JsonNodeFactory.instance.objectNode();
        if (has(type, "radius") && !skipped(registered, "radius")) {
            put(values, "radius", withPx(StyleValues.at(border, "radius")));
        }
        if (has(type, "style") && !skipped(registered, "style")) {
            put(values, "style", StyleValues.at(border, "style"));
        }
        if (has(type, "width") && !skipped(registered, "width")) {
            put(values, "width", withPx(StyleValues.at(border, "width")));
        }
        boolean color = has(type, "color");
        if (color && !skipped(registered, "color")) {
            if (preparedAttributes.has("borderColor")) {
                values.put("color", "var:preset|color|" + PhpStrings.concat(preparedAttributes.get("borderColor")));
            } else {
                put(values, "color", StyleValues.at(border, "color"));
            }
        }
        if (color || has(type, "width")) {
            for (String side : SIDES) {
                ObjectNode sideValues = JsonNodeFactory.instance.objectNode();
                for (String key : List.of("width", "color", "style")) {
                    if (!skipped(registered, key)) {
                        put(sideValues, key, StyleValues.at(border, side, key));
                    }
                }
                values.set(side, sideValues);
            }
        }
        return StyleValues.of(StyleEngine.getStyles(StyleValues.group("border", values)));
    }

    /** {@code wp_has_border_feature_support}: {@code __experimentalBorder} is {@code true}, or holds the feature. */
    private static boolean has(BlockType type, String feature) {
        JsonNode features = type.supports().get(FEATURES);
        return (features != null && features.isBoolean() && features.booleanValue())
                || Supports.hasSupport(Optional.of(type), List.of(FEATURES, feature), false);
    }

    private static boolean skipped(Optional<BlockType> type, String feature) {
        return Supports.skipSerialization(type, FEATURES, feature);
    }

    /** A numeric value (a number, or text PHP's {@code is_numeric} accepts) with {@code px} appended. */
    private static JsonNode withPx(JsonNode value) {
        if (value == null) {
            return null;
        }
        boolean numeric = value.isNumber() || (value.isTextual() && PhpNumeric.isNumeric(value.textValue()));
        return numeric ? JsonNodeFactory.instance.textNode(PhpStrings.concat(value) + "px") : value;
    }

    private static void put(ObjectNode values, String key, JsonNode value) {
        if (value != null) {
            values.set(key, value);
        }
    }
}
