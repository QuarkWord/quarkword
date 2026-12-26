package org.quarkword.lib.wpthemejson;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.quarkword.lib.wpstyleengine.StyleEngine;

/**
 * The declarations of one style node ({@code compute_style_properties}): each CSS property of WordPress's property
 * table, in its order, with the node's value at the property's path; {@code ref} values looked up in the whole tree;
 * background images through the style engine; font sizes made fluid; the root padding variables in place of the root
 * padding properties.
 */
final class StyleProperties {

    private StyleProperties() {}

    /** The prefix of the root padding variables. */
    static final String ROOT_STYLE = "--wp--style--root--";

    /** The selector of the root style node. */
    static final String ROOT_SELECTOR = "body";

    /** WordPress's notice for a {@code ref} pointing at another {@code ref}, with the three parts to fill in. */
    static final String REF_TO_REF_WARNING = "Your theme.json file uses a dynamic value (%1$s) for the path at %2$s."
            + " However, the value at %2$s is also a dynamic value (pointing to %3$s) and pointing to another dynamic"
            + " value is not supported. Please update %2$s to point directly to %3$s.";

    /** The CSS properties WordPress writes, in order, each with the path of its value in a style node. */
    static final Map<String, List<String>> PROPERTIES = table(new String[][] {
        {"aspect-ratio", "dimensions", "aspectRatio"},
        {"background", "color", "gradient"},
        {"background-color", "color", "background"},
        {"background-image", "background", "backgroundImage"},
        {"background-position", "background", "backgroundPosition"},
        {"background-repeat", "background", "backgroundRepeat"},
        {"background-size", "background", "backgroundSize"},
        {"background-attachment", "background", "backgroundAttachment"},
        {"border-radius", "border", "radius"},
        {"border-top-left-radius", "border", "radius", "topLeft"},
        {"border-top-right-radius", "border", "radius", "topRight"},
        {"border-bottom-left-radius", "border", "radius", "bottomLeft"},
        {"border-bottom-right-radius", "border", "radius", "bottomRight"},
        {"border-color", "border", "color"},
        {"border-width", "border", "width"},
        {"border-style", "border", "style"},
        {"border-top-color", "border", "top", "color"},
        {"border-top-width", "border", "top", "width"},
        {"border-top-style", "border", "top", "style"},
        {"border-right-color", "border", "right", "color"},
        {"border-right-width", "border", "right", "width"},
        {"border-right-style", "border", "right", "style"},
        {"border-bottom-color", "border", "bottom", "color"},
        {"border-bottom-width", "border", "bottom", "width"},
        {"border-bottom-style", "border", "bottom", "style"},
        {"border-left-color", "border", "left", "color"},
        {"border-left-width", "border", "left", "width"},
        {"border-left-style", "border", "left", "style"},
        {"color", "color", "text"},
        {"text-align", "typography", "textAlign"},
        {"column-count", "typography", "textColumns"},
        {"font-family", "typography", "fontFamily"},
        {"font-size", "typography", "fontSize"},
        {"font-style", "typography", "fontStyle"},
        {"font-weight", "typography", "fontWeight"},
        {"letter-spacing", "typography", "letterSpacing"},
        {"line-height", "typography", "lineHeight"},
        {"margin", "spacing", "margin"},
        {"margin-top", "spacing", "margin", "top"},
        {"margin-right", "spacing", "margin", "right"},
        {"margin-bottom", "spacing", "margin", "bottom"},
        {"margin-left", "spacing", "margin", "left"},
        {"min-height", "dimensions", "minHeight"},
        {"min-width", "dimensions", "minWidth"},
        {"outline-color", "outline", "color"},
        {"outline-offset", "outline", "offset"},
        {"outline-style", "outline", "style"},
        {"outline-width", "outline", "width"},
        {"padding", "spacing", "padding"},
        {"padding-top", "spacing", "padding", "top"},
        {"padding-right", "spacing", "padding", "right"},
        {"padding-bottom", "spacing", "padding", "bottom"},
        {"padding-left", "spacing", "padding", "left"},
        {ROOT_STYLE + "padding", "spacing", "padding"},
        {ROOT_STYLE + "padding-top", "spacing", "padding", "top"},
        {ROOT_STYLE + "padding-right", "spacing", "padding", "right"},
        {ROOT_STYLE + "padding-bottom", "spacing", "padding", "bottom"},
        {ROOT_STYLE + "padding-left", "spacing", "padding", "left"},
        {"text-decoration", "typography", "textDecoration"},
        {"text-shadow", "typography", "textShadow"},
        {"text-transform", "typography", "textTransform"},
        {"text-indent", "typography", "textIndent"},
        {"filter", "filter", "duotone"},
        {"box-shadow", "shadow"},
        {"height", "dimensions", "height"},
        {"width", "dimensions", "width"},
        {"writing-mode", "typography", "writingMode"}
    });

    /**
     * The declarations of {@code styles}.
     *
     * @param settings the settings passed to the font size function (WordPress passes the document's settings)
     * @param properties the properties to write, each with its value path; {@link #PROPERTIES} for every one
     * @param themeJson the whole tree {@code ref} values are looked up in (absent: none resolves)
     * @param selector the node's selector; the root padding variables print only on {@code body}
     * @param useRootPadding whether the root padding variables replace the root padding properties
     * @param siteSettings the site's merged settings, under the given settings for font sizes
     * @param warnings receives WordPress's notices
     */
    static List<Rulesets.Declaration> compute(
            JsonNode styles,
            JsonNode settings,
            Map<String, List<String>> properties,
            JsonNode themeJson,
            String selector,
            boolean useRootPadding,
            JsonNode siteSettings,
            List<String> warnings) {
        List<Rulesets.Declaration> declarations = new ArrayList<>();
        if (PhpArrays.isEmpty(styles)) {
            return declarations;
        }
        List<String> rootDuplicates = new ArrayList<>();
        for (Map.Entry<String, List<String>> property : properties.entrySet()) {
            String name = property.getKey();
            List<String> path = property.getValue();
            boolean rootStyle = name.startsWith(ROOT_STYLE);
            if (rootStyle && (!ROOT_SELECTOR.equals(selector) || !useRootPadding)) {
                continue;
            }
            JsonNode value = propertyValue(styles, path, themeJson, warnings);
            if ((ROOT_STYLE + "padding").equals(name) && value.isTextual()) {
                continue;
            }
            if (rootStyle) {
                rootDuplicates.add(name.substring(ROOT_STYLE.length()));
            }
            if ("background-image".equals(name)) {
                JsonNode gradient = PhpArrays.getPath(styles, "background", "gradient");
                if (!PhpArrays.isEmpty(value) || !PhpArrays.isEmpty(gradient)) {
                    value = backgroundImage(value, gradient);
                }
            }
            if (PhpArrays.isEmpty(value)
                    && !ROOT_SELECTOR.equals(selector)
                    && !PhpArrays.isEmpty(PhpArrays.getPath(styles, "background", "backgroundImage", "id"))) {
                if ("background-size".equals(name)) {
                    value = PhpArrays.NODES.textNode("cover");
                }
                if ("background-position".equals(name)) {
                    // an empty position ("0" included) is centred for a contained image and dropped otherwise
                    JsonNode size = PhpArrays.getPath(styles, "background", "backgroundSize");
                    boolean contain = size.isTextual() && "contain".equals(size.textValue());
                    value = PhpArrays.NODES.textNode(contain ? "50% 50%" : "");
                }
            }
            if ((PhpArrays.isEmpty(value) && !SpacingSizes.isNumeric(value)) || PhpArrays.isArray(value)) {
                continue;
            }
            if ("font-size".equals(name)) {
                ObjectNode preset = PhpArrays.NODES.objectNode();
                preset.set("size", value);
                value = FluidTypography.sizeNode(preset, settings, siteSettings, warnings);
            }
            if ("aspect-ratio".equals(name)) {
                declarations.add(Rulesets.Declaration.of("min-height", "unset"));
            }
            declarations.add(new Rulesets.Declaration(name, value));
        }
        for (String duplicate : rootDuplicates) {
            for (int i = 0; i < declarations.size(); i++) {
                if (declarations.get(i).name().equals(duplicate)) {
                    declarations.remove(i);
                    break;
                }
            }
        }
        return declarations;
    }

    /**
     * {@code get_property_value}: the value at the path ({@code ""} when absent or {@code null}); an object with a
     * {@code ref} takes what the ref points to when that is a non-empty text or an object with a {@code url}, and a ref
     * pointing at another ref raises WordPress's notice.
     */
    static JsonNode propertyValue(JsonNode styles, List<String> path, JsonNode themeJson, List<String> warnings) {
        JsonNode value = PhpArrays.getPath(styles, path.toArray(String[]::new));
        if (value.isMissingNode()
                || value.isNull()
                || (value.isTextual() && value.textValue().isEmpty())) {
            return PhpArrays.NODES.textNode("");
        }
        JsonNode ref = PhpArrays.get(value, "ref");
        if (PhpArrays.isArray(value) && PhpArrays.isSet(ref)) {
            String refText = PhpArrays.toPhpString(ref);
            JsonNode target = themeJson == null
                    ? PhpArrays.NODES.missingNode()
                    : PhpArrays.getPath(
                            themeJson, Selectors.explodeOn('.', refText).toArray(String[]::new));
            if (PhpArrays.isSet(PhpArrays.get(target, "url")) || (!PhpArrays.isEmpty(target) && target.isTextual())) {
                // a background image may point at an object holding its url, which the style engine reads
                value = target;
            }
            JsonNode targetRef = PhpArrays.get(target, "ref");
            if (PhpArrays.isArray(target) && PhpArrays.isSet(targetRef)) {
                warnings.add(String.format(
                        REF_TO_REF_WARNING,
                        jsonEncode(target),
                        jsonEncode(pathNode(path)),
                        PhpArrays.toPhpString(targetRef)));
            }
        }
        return value;
    }

    /**
     * The style engine's {@code background-image} declaration for the image and the background gradient, or
     * {@code null} when it gives none.
     */
    private static JsonNode backgroundImage(JsonNode value, JsonNode gradient) {
        ObjectNode style = PhpArrays.NODES.objectNode();
        ObjectNode background = style.putObject("background");
        if (!PhpArrays.isEmpty(value)) {
            background.set("backgroundImage", value);
        }
        if (!PhpArrays.isEmpty(gradient)) {
            background.set("gradient", gradient);
        }
        JsonNode declaration = StyleEngine.getStyles(style).declarations().get("background-image");
        return declaration == null ? PhpArrays.NODES.nullNode() : declaration;
    }

    private static JsonNode pathNode(List<String> path) {
        com.fasterxml.jackson.databind.node.ArrayNode out = PhpArrays.NODES.arrayNode();
        path.forEach(out::add);
        return out;
    }

    /**
     * PHP's {@code json_encode} without flags, for the notice: slashes and every character outside ASCII escaped, a
     * PHP list as a JSON list; {@code ""} where PHP gives {@code false} (an infinite number, nesting deeper than 512).
     */
    static String jsonEncode(JsonNode value) {
        StringBuilder out = new StringBuilder();
        return encode(value, out, 0) ? out.toString() : "";
    }

    private static boolean encode(JsonNode v, StringBuilder out, int depth) {
        if (PhpArrays.isArray(v)) {
            if (depth >= PhpArrays.JSON_DEPTH) {
                return false;
            }
            boolean list = PhpArrays.isList(v);
            out.append(list ? '[' : '{');
            boolean first = true;
            for (Map.Entry<String, JsonNode> e : PhpArrays.asObject(v).properties()) {
                if (!first) {
                    out.append(',');
                }
                first = false;
                if (!list) {
                    string(e.getKey(), out);
                    out.append(':');
                }
                if (!encode(e.getValue(), out, depth + 1)) {
                    return false;
                }
            }
            out.append(list ? ']' : '}');
        } else if (v.isTextual()) {
            string(v.textValue(), out);
        } else if (v.isIntegralNumber() && v.canConvertToLong()) {
            out.append(v.longValue());
        } else if (v.isNumber()) {
            if (!Double.isFinite(v.doubleValue())) {
                return false;
            }
            out.append(PhpText.json(v.doubleValue()));
        } else if (v.isBoolean()) {
            out.append(v.booleanValue());
        } else {
            out.append("null");
        }
        return true;
    }

    private static void string(String s, StringBuilder out) {
        out.append('"');
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"' -> out.append("\\\"");
                case '\\' -> out.append("\\\\");
                case '/' -> out.append("\\/");
                case '\b' -> out.append("\\b");
                case '\f' -> out.append("\\f");
                case '\n' -> out.append("\\n");
                case '\r' -> out.append("\\r");
                case '\t' -> out.append("\\t");
                default -> {
                    if (c < 0x20 || c > 0x7f) {
                        out.append(String.format("\\u%04x", (int) c));
                    } else {
                        out.append(c);
                    }
                }
            }
        }
        out.append('"');
    }

    private static Map<String, List<String>> table(String[][] rows) {
        Map<String, List<String>> out = new LinkedHashMap<>();
        for (String[] row : rows) {
            List<String> path = new ArrayList<>();
            for (int i = 1; i < row.length; i++) {
                path.add(row[i]);
            }
            out.put(row[0], List.copyOf(path));
        }
        return Collections.unmodifiableMap(out);
    }
}
