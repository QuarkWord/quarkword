package org.quarkword.coreblocks.runtime.blocks;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.node.TextNode;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import org.quarkword.blocksrender.supports.FluidTypography;
import org.quarkword.lib.wpkses.Kses;
import org.quarkword.lib.wpstyleengine.StyleEngine;

/**
 * The classes and inline styles the search block writes on its inner elements, as WordPress builds them: its colour,
 * typography and border supports skip the wrapper, so the renderer writes them on the label, the input, the button
 * and the inside wrapper itself.
 *
 * <ul>
 *   <li>Each element's declarations are joined, passed through {@code safecss_filter_attr} and attribute-escaped into
 *       {@code style="…"}; an element with no declaration gets no {@code style}, and one whose declarations safecss
 *       drops entirely gets {@code style=""}.
 *   <li>Every value counts only when it is not empty as PHP reads it; a list or an object prints as {@code Array}, as
 *       PHP's string conversion does.
 *   <li>Border values, radius values, the width and the text decoration are attribute-escaped before safecss sees
 *       them, the typography declarations together; colour values are written as saved.
 * </ul>
 */
final class SearchStyles {

    /** The inside wrapper's extra padding added to a radius when the button sits inside the field. */
    private static final String DEFAULT_PADDING = "4px";

    private static final String COLOR_PRESET = "var:preset|color|";

    private static final String RADIUS_PRESET = "var:preset|border-radius|";

    /** The variable a radius preset becomes; a corner holding it counts for the wrapper whatever its integer value. */
    private static final String PRESET_VARIABLE = "var(--wp--preset--border-radius--";

    private static final List<String> SIDES = List.of("top", "right", "bottom", "left");

    /** The {@code style} attribute of each element, each {@code ""} or {@code " style=\"…\""}. */
    record Styles(String wrapper, String input, String button, String label) {}

    private SearchStyles() {}

    /**
     * The styles of each element.
     *
     * @param buttonInside whether {@code buttonPosition} is {@code button-inside}: the border goes on the wrapper
     * @param showButton whether a button is written: the colours go on it, else on the input
     * @param decorateLabel whether the label gets the text decoration: unless {@code showLabel} is exactly
     *     {@code false} (a {@code 0} or {@code "0"} that hides the label still decorates it)
     */
    static Styles styles(
            ObjectNode attributes,
            boolean buttonInside,
            boolean showButton,
            boolean decorateLabel,
            FluidTypography fluid,
            Kses kses) {
        List<String> wrapper = new ArrayList<>();
        List<String> input = new ArrayList<>();
        List<String> button = new ArrayList<>();
        List<String> label = new ArrayList<>();
        JsonNode width = attributes.get("width");
        JsonNode unit = attributes.get("widthUnit");
        if (PhpValues.truthy(width) && PhpValues.truthy(unit)) {
            // sprintf's %d of the escaped width, so a float is cut and a number beyond the range saturates
            long whole = PhpValues.toLong(TextNode.valueOf(Kses.escAttr(PhpValues.phpString(width))));
            wrapper.add("width: " + whole + Kses.escAttr(PhpValues.phpString(unit)) + ";");
        }
        for (String property : List.of("width", "color", "style")) {
            border(attributes, property, null, buttonInside, wrapper, button, input);
            for (String side : SIDES) {
                border(attributes, property, side, buttonInside, wrapper, button, input);
            }
        }
        radius(attributes, buttonInside, wrapper, button, input);
        List<String> colours = showButton ? button : input;
        JsonNode color = arrayGet(attributes, "style", "color");
        add(colours, "color", arrayGet(color, "text"));
        add(colours, "background-color", arrayGet(color, "background"));
        add(colours, "background", arrayGet(color, "gradient"));
        String typography = Kses.escAttr(typography(arrayGet(attributes, "style", "typography"), fluid));
        if (!typography.isEmpty()) {
            label.add(typography);
            button.add(typography);
            input.add(typography);
        }
        JsonNode decoration = arrayGet(attributes, "style", "typography", "textDecoration");
        if (PhpValues.truthy(decoration)) {
            String declaration = "text-decoration: " + Kses.escAttr(PhpValues.phpString(decoration)) + ";";
            button.add(declaration);
            if (decorateLabel) {
                label.add(declaration);
            }
        }
        return new Styles(
                attribute(wrapper, kses), attribute(input, kses), attribute(button, kses), attribute(label, kses));
    }

    /**
     * The colour classes: {@code has-text-color} with {@code has-<textColor>-color} for a named text colour (as
     * saved), or alone for a custom one; {@code has-background} for any named or custom background or gradient, then
     * {@code has-<backgroundColor>-background-color} and {@code has-<gradient>-gradient-background}.
     */
    static String colorClasses(ObjectNode attributes) {
        List<String> classes = new ArrayList<>();
        JsonNode color = arrayGet(attributes, "style", "color");
        JsonNode textColor = attributes.get("textColor");
        if (PhpValues.truthy(textColor)) {
            classes.add("has-text-color has-" + PhpValues.phpString(textColor) + "-color");
        } else if (PhpValues.truthy(arrayGet(color, "text"))) {
            classes.add("has-text-color");
        }
        JsonNode backgroundColor = attributes.get("backgroundColor");
        JsonNode gradient = attributes.get("gradient");
        if (PhpValues.truthy(backgroundColor)
                || PhpValues.truthy(arrayGet(color, "background"))
                || PhpValues.truthy(gradient)
                || PhpValues.truthy(arrayGet(color, "gradient"))) {
            classes.add("has-background");
        }
        if (PhpValues.truthy(backgroundColor)) {
            classes.add("has-" + PhpValues.phpString(backgroundColor) + "-background-color");
        }
        if (PhpValues.truthy(gradient)) {
            classes.add("has-" + PhpValues.phpString(gradient) + "-gradient-background");
        }
        return String.join(" ", classes);
    }

    /** The typography classes: {@code has-<fontSize>-font-size}, then {@code has-<fontFamily>-font-family}, escaped. */
    static String typographyClasses(ObjectNode attributes) {
        List<String> classes = new ArrayList<>();
        JsonNode fontSize = attributes.get("fontSize");
        if (PhpValues.truthy(fontSize)) {
            classes.add("has-" + Kses.escAttr(PhpValues.phpString(fontSize)) + "-font-size");
        }
        JsonNode fontFamily = attributes.get("fontFamily");
        if (PhpValues.truthy(fontFamily)) {
            classes.add("has-" + Kses.escAttr(PhpValues.phpString(fontFamily)) + "-font-family");
        }
        return String.join(" ", classes);
    }

    /**
     * The border colour classes: {@code has-border-color} for a named {@code borderColor} or a whole-border
     * {@code style.border.color} (a side's colour does not count), then {@code has-<borderColor>-border-color},
     * escaped.
     */
    static String borderClasses(ObjectNode attributes) {
        List<String> classes = new ArrayList<>();
        JsonNode named = attributes.get("borderColor");
        if (PhpValues.truthy(named) || PhpValues.truthy(arrayGet(attributes, "style", "border", "color"))) {
            classes.add("has-border-color");
        }
        if (PhpValues.truthy(named)) {
            classes.add("has-" + Kses.escAttr(PhpValues.phpString(named)) + "-border-color");
        }
        return String.join(" ", classes);
    }

    /**
     * One border property of the whole border or of one side: on the wrapper when the button is inside, else on the
     * button and the input. A side's colour preset {@code …var:preset|color|<slug>} becomes the preset's variable,
     * the slug being what follows the last {@code |}; a side's colour that is a list or an object is left out, where
     * WordPress stops the page with a type error.
     */
    private static void border(
            ObjectNode attributes,
            String property,
            String side,
            boolean buttonInside,
            List<String> wrapper,
            List<String> button,
            List<String> input) {
        JsonNode value = side == null
                ? arrayGet(attributes, "style", "border", property)
                : arrayGet(attributes, "style", "border", side, property);
        if (!PhpValues.truthy(value)) {
            return;
        }
        String text;
        if ("color".equals(property) && side != null) {
            if (value.isContainerNode()) {
                return;
            }
            text = PhpValues.phpString(value);
            if (text.contains(COLOR_PRESET)) {
                text = "var(--wp--preset--color--" + text.substring(text.lastIndexOf('|') + 1) + ")";
            }
        } else {
            text = PhpValues.phpString(value);
        }
        String declaration =
                "border-" + (side == null ? property : side + "-" + property) + ": " + Kses.escAttr(text) + ";";
        if (buttonInside) {
            wrapper.add(declaration);
        } else {
            button.add(declaration);
            input.add(declaration);
        }
    }

    /**
     * The border radius on the input and the button: one value (a number or a numeric text gets {@code px}), or a
     * value per corner key of a list or an object (the
     * key's capitals after the first character get a {@code -} before them and the key is lower-cased, so any key
     * prints and safecss keeps the real corners). A radius preset becomes the preset's variable, its slug in kebab
     * case. With the button inside, the wrapper gets the radius plus the padding in a {@code calc()}: a single radius
     * when its integer value is not 0, a corner's when its integer value is not 0 or it holds a radius preset variable
     * ({@code var(--wp--preset--border-radius--…)}, saved so or converted from a preset). The corner's name is
     * attribute-escaped, as its value is. With the button inside, a corner saved as an empty list or object is left out
     * (D82).
     */
    private static void radius(
            ObjectNode attributes,
            boolean buttonInside,
            List<String> wrapper,
            List<String> button,
            List<String> input) {
        JsonNode radius = arrayGet(attributes, "style", "border", "radius");
        if (!PhpValues.truthy(radius)) {
            return;
        }
        if (radius.isContainerNode()) {
            Iterator<Map.Entry<String, JsonNode>> corners = corners(radius);
            while (corners.hasNext()) {
                Map.Entry<String, JsonNode> corner = corners.next();
                JsonNode value = corner.getValue();
                if (value.isNull()) {
                    continue;
                }
                if (buttonInside && value.isContainerNode() && value.isEmpty()) {
                    // WordPress's wrapper check reaches str_contains with the array and stops the page (D82)
                    continue;
                }
                String text = value.isTextual() ? preset(value.textValue()) : PhpValues.phpString(value);
                String name = Kses.escAttr(cornerName(corner.getKey()));
                String escaped = Kses.escAttr(text);
                String declaration = "border-" + name + "-radius: " + escaped + ";";
                input.add(declaration);
                button.add(declaration);
                long whole = value.isTextual() ? PhpValues.toLong(TextNode.valueOf(text)) : PhpValues.toLong(value);
                if (buttonInside && (whole != 0 || text.contains(PRESET_VARIABLE))) {
                    wrapper.add("border-" + name + "-radius: calc(" + escaped + " + " + DEFAULT_PADDING + ");");
                }
            }
            return;
        }
        String text = preset(PhpValues.phpString(radius));
        if (PhpValues.isNumeric(radius)) {
            text = text + "px";
        }
        String escaped = Kses.escAttr(text);
        String declaration = "border-radius: " + escaped + ";";
        input.add(declaration);
        button.add(declaration);
        if (buttonInside && PhpValues.toLong(TextNode.valueOf(text)) != 0) {
            wrapper.add("border-radius: calc(" + escaped + " + " + DEFAULT_PADDING + ");");
        }
    }

    /** A radius value as written: a preset {@code …var:preset|border-radius|<slug>} as its variable. */
    private static String preset(String value) {
        if (!value.contains(RADIUS_PRESET)) {
            return value;
        }
        String slug = StyleEngine.toKebabCase(value.substring(value.lastIndexOf('|') + 1));
        return "var(--wp--preset--border-radius--" + slug + ")";
    }

    /** The corners of a list (keys 0, 1, …) or an object, in order. */
    private static Iterator<Map.Entry<String, JsonNode>> corners(JsonNode radius) {
        if (radius.isObject()) {
            return radius.fields();
        }
        List<Map.Entry<String, JsonNode>> entries = new ArrayList<>();
        for (int i = 0; i < radius.size(); i++) {
            entries.add(Map.entry(Integer.toString(i), radius.get(i)));
        }
        return entries.iterator();
    }

    /** A corner key in kebab form: {@code topLeft} is {@code top-left}; only ASCII capitals count. */
    private static String cornerName(String key) {
        StringBuilder out = new StringBuilder(key.length() + 4);
        for (int i = 0; i < key.length(); i++) {
            char c = key.charAt(i);
            if (c >= 'A' && c <= 'Z') {
                if (i > 0) {
                    out.append('-');
                }
                out.append((char) (c + ('a' - 'A')));
            } else {
                out.append(c);
            }
        }
        return out.toString();
    }

    /**
     * The shared typography declarations, unescaped: the font size (through fluid typography), the font family, the
     * letter spacing, the font weight, the font style, the line height and the text transform.
     */
    private static String typography(JsonNode typography, FluidTypography fluid) {
        StringBuilder out = new StringBuilder();
        JsonNode fontSize = arrayGet(typography, "fontSize");
        if (PhpValues.truthy(fontSize)) {
            String size;
            if (fontSize.isContainerNode()) {
                size = "Array";
            } else {
                ObjectNode preset = JsonNodeFactory.instance.objectNode();
                preset.set("size", fontSize);
                size = fluid.fontSizeValue(preset, null).orElse("");
            }
            out.append("font-size: ").append(size).append(';');
        }
        declaration(out, "font-family", arrayGet(typography, "fontFamily"));
        declaration(out, "letter-spacing", arrayGet(typography, "letterSpacing"));
        declaration(out, "font-weight", arrayGet(typography, "fontWeight"));
        declaration(out, "font-style", arrayGet(typography, "fontStyle"));
        declaration(out, "line-height", arrayGet(typography, "lineHeight"));
        declaration(out, "text-transform", arrayGet(typography, "textTransform"));
        return out.toString();
    }

    private static void declaration(StringBuilder out, String property, JsonNode value) {
        if (PhpValues.truthy(value)) {
            out.append(property).append(": ").append(PhpValues.phpString(value)).append(';');
        }
    }

    private static void add(List<String> declarations, String property, JsonNode value) {
        if (PhpValues.truthy(value)) {
            declarations.add(property + ": " + PhpValues.phpString(value) + ";");
        }
    }

    /** {@code style="…"} from the declarations through safecss and esc_attr; {@code ""} for none. */
    private static String attribute(List<String> declarations, Kses kses) {
        if (declarations.isEmpty()) {
            return "";
        }
        return " style=\"" + Kses.escAttr(kses.safeCss(String.join(" ", declarations))) + "\"";
    }

    /**
     * WordPress's {@code _wp_array_get}: the value at {@code path} through objects, or null when a step is missing or
     * is not an object.
     */
    static JsonNode arrayGet(JsonNode node, String... path) {
        JsonNode current = node;
        for (String key : path) {
            if (current == null || !current.isObject()) {
                return null;
            }
            current = current.get(key);
        }
        return current;
    }
}
