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
import org.quarkword.blocksrender.runtime.supports.Supports;
import org.quarkword.blocksrender.supports.WrapperSupport;
import org.quarkword.lib.wpstyleengine.StyleEngine;
import org.quarkword.lib.wpstyleengine.StyleOptions;

/**
 * WordPress's {@code colors} support. {@code supports.color} {@code true} gives the text and background colours; an
 * array (even empty) gives each of them unless its key holds a falsy value, and the gradient when {@code gradients}
 * is truthy. A present {@code textColor}, {@code backgroundColor} or {@code gradient} attribute always wins over the
 * custom value in {@code style.color} (an empty slug included); the colour gradient gives way to a non-empty
 * {@code style.background.gradient} when the block supports {@code background.gradient}. Presets become class names
 * only, custom values inline CSS, through the style engine; nothing is stored.
 */
@ApplicationScoped
@Priority(800)
public class ColorsSupport implements WrapperSupport {

    private static final StyleOptions OPTIONS = StyleOptions.defaults().withConvertVarsToClassnames(true);

    @Override
    public String name() {
        return "colors";
    }

    @Override
    public Map<String, String> apply(BlockType type, ObjectNode preparedAttributes) {
        JsonNode color = type.supports().get("color");
        boolean all = color != null && color.isBoolean() && color.booleanValue();
        boolean array = color != null && color.isContainerNode();
        if (!all && !array) {
            return Map.of();
        }
        Optional<BlockType> registered = Optional.of(type);
        if (array && Supports.skipSerialization(registered, "color", null)) {
            return Map.of();
        }
        JsonNode style = preparedAttributes.get("style");
        ObjectNode values = JsonNodeFactory.instance.objectNode();
        if ((all || keyedOn(color, "text")) && !Supports.skipSerialization(registered, "color", "text")) {
            put(values, "text", preset(preparedAttributes, "textColor", StyleValues.at(style, "color", "text")));
        }
        if ((all || keyedOn(color, "background")) && !Supports.skipSerialization(registered, "color", "background")) {
            put(
                    values,
                    "background",
                    preset(preparedAttributes, "backgroundColor", StyleValues.at(style, "color", "background")));
        }
        if (array
                && Supports.truthy(color.get("gradients"))
                && !Supports.skipSerialization(registered, "color", "gradients")
                && !(Supports.hasSupport(registered, List.of("background", "gradient"), false)
                        && !Supports.phpEmpty(StyleValues.at(style, "background", "gradient")))) {
            put(
                    values,
                    "gradient",
                    preset(preparedAttributes, "gradient", StyleValues.at(style, "color", "gradient"), "gradient"));
        }
        return StyleValues.of(StyleEngine.getStyles(StyleValues.group("color", values), OPTIONS));
    }

    /** A feature of an array support: on when its key is missing or null, else when its value is truthy. */
    private static boolean keyedOn(JsonNode color, String key) {
        JsonNode value = color.get(key);
        return !Supports.isSet(value) || Supports.truthy(value);
    }

    private static JsonNode preset(ObjectNode attributes, String name, JsonNode custom) {
        return preset(attributes, name, custom, "color");
    }

    /** {@code var:preset|<kind>|<slug>} when the attribute is present at all, else the custom value. */
    private static JsonNode preset(ObjectNode attributes, String name, JsonNode custom, String kind) {
        if (attributes.has(name)) {
            return JsonNodeFactory.instance.textNode(
                    "var:preset|" + kind + "|" + PhpStrings.concat(attributes.get(name)));
        }
        return custom;
    }

    private static void put(ObjectNode values, String key, JsonNode value) {
        if (value != null) {
            values.set(key, value);
        }
    }
}
