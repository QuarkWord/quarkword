package org.quarkword.blocksrender.runtime;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.BooleanNode;
import com.fasterxml.jackson.databind.node.DoubleNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.LongNode;
import com.fasterxml.jackson.databind.node.NullNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.node.TextNode;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.jboss.logging.Logger;

/**
 * Validates a block attribute value against its schema as WordPress's REST schema validator does when a block's
 * attributes are prepared for rendering: the value is accepted or refused, never changed. The seven built-in types
 * refuse what does not fit them (a numeric string fits {@code integer} and {@code number}, the strings {@code true},
 * {@code false}, {@code 1} and {@code 0} in any case and the integers 0 and 1 fit {@code boolean}, any list or map
 * and the empty string fit {@code object}, a list, a map with numeric keys and any scalar read as a comma or
 * white-space separated list fit {@code array}); any other type name, and no type at all, accepts everything.
 * {@code enum} compares the value, converted to the schema's type, with each listed value. Strings also honour
 * {@code minLength}, {@code maxLength} and the formats {@code hex-color}, {@code date-time}, {@code uuid},
 * {@code ip} and {@code email}; numbers {@code minimum}, {@code maximum}, their exclusive variants and
 * {@code multipleOf}; arrays {@code items}, {@code minItems}, {@code maxItems} and {@code uniqueItems}; objects
 * {@code properties}, {@code required}, {@code additionalProperties}, {@code minProperties} and
 * {@code maxProperties}; {@code anyOf} and {@code oneOf} pick among sub-schemas. Regular-expression keywords
 * ({@code pattern}, {@code patternProperties}) are not evaluated (README).
 */
public final class AttributeValidator {

    private static final Logger LOG = Logger.getLogger(AttributeValidator.class);

    private static final Set<String> BUILT_IN =
            Set.of("array", "object", "string", "number", "integer", "boolean", "null");

    private static final JsonNodeFactory NODES = JsonNodeFactory.instance;

    private AttributeValidator() {}

    /** Whether {@code value} is valid for {@code schema}; {@code name} names the attribute in debug logs. */
    public static boolean valid(JsonNode value, JsonNode schema, String name) {
        if (!(schema instanceof ObjectNode definition)) {
            return true;
        }
        return validate(value, definition, name);
    }

    private static boolean validate(JsonNode value, ObjectNode schema, String name) {
        if (schema.has("anyOf")) {
            return matchingSchemas(value, schema, "anyOf", name) >= 1;
        }
        if (schema.has("oneOf")) {
            return matchingSchemas(value, schema, "oneOf", name) == 1;
        }
        String type = resolveType(value, schema, name);
        if (type == null) {
            return false;
        }
        boolean ok = switch (type) {
            case "null" -> value.isNull();
            case "boolean" -> isBoolean(value);
            case "integer" -> isInteger(value) && numberKeywords(value, schema);
            case "number" -> isNumeric(value) && numberKeywords(value, schema);
            case "string" -> value.isTextual() && stringKeywords(value.textValue(), schema, name);
            case "array" -> isArray(value) && arrayKeywords(value, schema, name);
            case "object" -> isObject(value) && objectKeywords(value, schema, name);
            default -> true;
        };
        if (!ok) {
            return false;
        }
        JsonNode allowed = schema.get("enum");
        if (allowed instanceof ArrayNode options) {
            JsonNode sanitized = sanitize(value, schema, type);
            for (JsonNode option : options) {
                if (valuesEqual(sanitized, option)) {
                    return true;
                }
            }
            return false;
        }
        return true;
    }

    /** How many of the sub-schemas, each merged over the parent, accept the value. */
    private static int matchingSchemas(JsonNode value, ObjectNode schema, String keyword, String name) {
        ObjectNode parent = schema.deepCopy();
        parent.remove("anyOf");
        parent.remove("oneOf");
        int matches = 0;
        for (JsonNode sub : schema.get(keyword)) {
            if (!(sub instanceof ObjectNode subSchema)) {
                continue;
            }
            ObjectNode merged = parent.deepCopy();
            merged.setAll(subSchema);
            if (validate(value, merged, name)) {
                matches++;
            }
        }
        return matches;
    }

    /**
     * The type to validate against: the schema's one, the first matching type of a list, or {@code ""} for an
     * unknown or missing type (accept anything). Null for an empty type list.
     */
    private static String resolveType(JsonNode value, ObjectNode schema, String name) {
        JsonNode type = schema.get("type");
        if (type == null) {
            LOG.debugf("the attribute %s has no type in its schema; its value is accepted as it is", name);
            return "";
        }
        if (type instanceof ArrayNode types) {
            if (types.isEmpty()) {
                return null;
            }
            return bestType(value, types);
        }
        String single = type.asText();
        if (!BUILT_IN.contains(single)) {
            LOG.debugf(
                    "the attribute %s has the type %s, which is not a built-in type; its value is accepted",
                    name, single);
            return "";
        }
        return single;
    }

    /** WordPress's choice among a list of types: the first whose check the value passes, else the first listed. */
    private static String bestType(JsonNode value, ArrayNode types) {
        List<String> names = new ArrayList<>();
        for (JsonNode t : types) {
            names.add(t.asText());
        }
        if (value.isTextual() && value.textValue().isEmpty() && names.contains("string")) {
            return "string";
        }
        for (String candidate : names) {
            boolean fits = switch (candidate) {
                case "array" -> isArray(value);
                case "object" -> isObject(value);
                case "boolean" -> isBoolean(value);
                case "integer" -> isInteger(value);
                case "number" -> isNumeric(value);
                case "string" -> value.isTextual();
                case "null" -> value.isNull();
                default -> false;
            };
            if (fits) {
                return candidate;
            }
        }
        String first = names.get(0);
        return BUILT_IN.contains(first) ? first : "";
    }

    // --- type checks -------------------------------------------------------------------------------------------

    static boolean isBoolean(JsonNode value) {
        if (value.isBoolean()) {
            return true;
        }
        if (value.isIntegralNumber()) {
            return value.asLong() == 0 || value.asLong() == 1;
        }
        if (value.isTextual()) {
            String text = asciiLower(value.textValue());
            return text.equals("true") || text.equals("false") || text.equals("1") || text.equals("0");
        }
        return false;
    }

    static boolean isNumeric(JsonNode value) {
        if (value.isNumber()) {
            return true;
        }
        return value.isTextual() && PhpNumeric.isNumeric(value.textValue());
    }

    static boolean isInteger(JsonNode value) {
        if (value.isIntegralNumber()) {
            return true;
        }
        if (value.isFloatingPointNumber()) {
            double d = value.doubleValue();
            return !Double.isNaN(d) && !Double.isInfinite(d) && d == Math.rint(d);
        }
        if (value.isTextual() && PhpNumeric.isNumeric(value.textValue())) {
            double d = PhpNumeric.toDouble(value.textValue());
            return d == Math.rint(d);
        }
        return false;
    }

    /** A list, a map whose keys are all numeric, or a scalar (read as a list). */
    static boolean isArray(JsonNode value) {
        if (value.isArray()) {
            return true;
        }
        if (value.isObject()) {
            for (Map.Entry<String, JsonNode> entry : value.properties()) {
                if (!PhpNumeric.isNumeric(entry.getKey())) {
                    return false;
                }
            }
            return true;
        }
        return value.isTextual() || value.isNumber() || value.isBoolean();
    }

    static boolean isObject(JsonNode value) {
        return value.isObject()
                || value.isArray()
                || (value.isTextual() && value.textValue().isEmpty());
    }

    // --- keywords ----------------------------------------------------------------------------------------------

    private static boolean numberKeywords(JsonNode value, ObjectNode schema) {
        double number = numberValue(value);
        JsonNode minimum = schema.get("minimum");
        if (minimum != null && minimum.isNumber()) {
            boolean exclusive = schema.path("exclusiveMinimum").asBoolean(false);
            if (exclusive ? number <= minimum.doubleValue() : number < minimum.doubleValue()) {
                return false;
            }
        }
        JsonNode maximum = schema.get("maximum");
        if (maximum != null && maximum.isNumber()) {
            boolean exclusive = schema.path("exclusiveMaximum").asBoolean(false);
            if (exclusive ? number >= maximum.doubleValue() : number > maximum.doubleValue()) {
                return false;
            }
        }
        JsonNode multipleOf = schema.get("multipleOf");
        if (multipleOf != null && multipleOf.isNumber() && multipleOf.doubleValue() != 0) {
            // PHP's fmod, as WordPress tests it: 1.0 is not a multiple of 0.1 in binary floating point
            if (number % multipleOf.doubleValue() != 0) {
                return false;
            }
        }
        return true;
    }

    private static double numberValue(JsonNode value) {
        return value.isNumber() ? value.doubleValue() : PhpNumeric.toDouble(value.textValue());
    }

    private static boolean stringKeywords(String text, ObjectNode schema, String name) {
        int length = text.codePointCount(0, text.length());
        JsonNode min = schema.get("minLength");
        if (min != null && min.isNumber() && length < min.intValue()) {
            return false;
        }
        JsonNode max = schema.get("maxLength");
        if (max != null && max.isNumber() && length > max.intValue()) {
            return false;
        }
        if (schema.has("pattern")) {
            LOG.debugf("the attribute %s has a pattern, which is not checked", name);
        }
        JsonNode format = schema.get("format");
        if (format != null && format.isTextual()) {
            return StringFormats.accepts(format.textValue(), text);
        }
        return true;
    }

    private static boolean arrayKeywords(JsonNode value, ObjectNode schema, String name) {
        List<JsonNode> items = arrayItems(value);
        JsonNode itemSchema = schema.get("items");
        if (itemSchema instanceof ObjectNode each) {
            for (JsonNode item : items) {
                if (!validate(item, each, name + "[]")) {
                    return false;
                }
            }
        }
        JsonNode min = schema.get("minItems");
        if (min != null && min.isNumber() && items.size() < min.intValue()) {
            return false;
        }
        JsonNode max = schema.get("maxItems");
        if (max != null && max.isNumber() && items.size() > max.intValue()) {
            return false;
        }
        if (schema.path("uniqueItems").asBoolean(false)) {
            for (int i = 0; i < items.size(); i++) {
                for (int j = i + 1; j < items.size(); j++) {
                    if (sameStabilized(items.get(i), items.get(j))) {
                        return false;
                    }
                }
            }
        }
        return true;
    }

    /** The items of a value that fits {@code array}: a list's elements, a numeric map's values, a scalar's list. */
    static List<JsonNode> arrayItems(JsonNode value) {
        List<JsonNode> items = new ArrayList<>();
        if (value.isArray()) {
            value.forEach(items::add);
        } else if (value.isObject()) {
            value.properties().forEach(e -> items.add(e.getValue()));
        } else {
            for (String part : PhpList.parse(scalarText(value))) {
                items.add(NODES.textNode(part));
            }
        }
        return items;
    }

    private static boolean objectKeywords(JsonNode value, ObjectNode schema, String name) {
        ObjectNode object = asObject(value);
        JsonNode properties = schema.get("properties");
        if (properties instanceof ObjectNode declared) {
            for (Map.Entry<String, JsonNode> property : declared.properties()) {
                JsonNode given = object.get(property.getKey());
                if (given == null) {
                    if (property.getValue().path("required").asBoolean(false)) {
                        return false;
                    }
                    continue;
                }
                if (!validate(given, asSchema(property.getValue()), name + "." + property.getKey())) {
                    return false;
                }
            }
        }
        JsonNode required = schema.get("required");
        if (required instanceof ArrayNode names) {
            for (JsonNode n : names) {
                if (!object.has(n.asText())) {
                    return false;
                }
            }
        }
        boolean hasPatterns = schema.get("patternProperties") instanceof ObjectNode patterns && !patterns.isEmpty();
        JsonNode additional = schema.get("additionalProperties");
        for (Map.Entry<String, JsonNode> property : object.properties()) {
            if (properties instanceof ObjectNode declared && declared.has(property.getKey())) {
                continue;
            }
            if (hasPatterns) {
                LOG.debugf("the attribute %s has patternProperties, which are not checked", name);
                continue;
            }
            if (additional == null) {
                continue;
            }
            if (additional.isBoolean()) {
                if (!additional.booleanValue()) {
                    return false;
                }
            } else if (additional instanceof ObjectNode each
                    && !validate(property.getValue(), each, name + "." + property.getKey())) {
                return false;
            }
        }
        JsonNode min = schema.get("minProperties");
        if (min != null && min.isNumber() && object.size() < min.intValue()) {
            return false;
        }
        JsonNode max = schema.get("maxProperties");
        if (max != null && max.isNumber() && object.size() > max.intValue()) {
            return false;
        }
        return true;
    }

    private static ObjectNode asSchema(JsonNode node) {
        return node instanceof ObjectNode o ? o : NODES.objectNode();
    }

    /** A value that fits {@code object} as a map: a list gets the keys {@code 0}, {@code 1}, ...; {@code ""} is empty. */
    static ObjectNode asObject(JsonNode value) {
        if (value instanceof ObjectNode o) {
            return o;
        }
        ObjectNode object = NODES.objectNode();
        if (value.isArray()) {
            int i = 0;
            for (JsonNode item : value) {
                object.set(Integer.toString(i++), item);
            }
        }
        return object;
    }

    // --- sanitizing for the enum comparison ---------------------------------------------------------------------

    /** The value converted to {@code type} as WordPress's REST sanitizer does, for the enum comparison only. */
    static JsonNode sanitize(JsonNode value, ObjectNode schema, String type) {
        return switch (type) {
            case "integer" -> LongNode.valueOf((long) numberValue(value));
            case "number" -> DoubleNode.valueOf(numberValue(value));
            case "boolean" -> BooleanNode.valueOf(toBoolean(value));
            case "string" -> TextNode.valueOf(scalarText(value));
            case "null" -> NullNode.getInstance();
            case "array" -> {
                ArrayNode list = NODES.arrayNode();
                JsonNode itemSchema = schema.get("items");
                for (JsonNode item : arrayItems(value)) {
                    list.add(itemSchema instanceof ObjectNode each ? sanitizeWithin(item, each) : item);
                }
                yield list;
            }
            case "object" -> {
                ObjectNode object = asObject(value).deepCopy();
                JsonNode properties = schema.get("properties");
                JsonNode additional = schema.get("additionalProperties");
                for (Map.Entry<String, JsonNode> property : object.properties()) {
                    JsonNode sub = properties instanceof ObjectNode declared ? declared.get(property.getKey()) : null;
                    if (sub == null && additional instanceof ObjectNode) {
                        sub = additional;
                    }
                    if (sub instanceof ObjectNode each) {
                        property.setValue(sanitizeWithin(property.getValue(), each));
                    }
                }
                yield object;
            }
            default -> value;
        };
    }

    private static JsonNode sanitizeWithin(JsonNode value, ObjectNode schema) {
        JsonNode type = schema.get("type");
        String chosen;
        if (type == null) {
            chosen = "";
        } else if (type instanceof ArrayNode types) {
            chosen = types.isEmpty() ? "" : bestType(value, types);
        } else {
            chosen = BUILT_IN.contains(type.asText()) ? type.asText() : "";
        }
        return sanitize(value, schema, chosen);
    }

    private static boolean toBoolean(JsonNode value) {
        if (value.isBoolean()) {
            return value.booleanValue();
        }
        if (value.isNumber()) {
            return value.doubleValue() != 0;
        }
        if (value.isTextual()) {
            String text = asciiLower(value.textValue());
            return !(text.equals("false") || text.equals("0") || text.isEmpty());
        }
        return !value.isNull();
    }

    /** PHP's string cast of a scalar: booleans {@code 1} / {@code ""}, integers as digits, floats as PHP prints them. */
    static String scalarText(JsonNode value) {
        if (value.isTextual()) {
            return value.textValue();
        }
        if (value.isBoolean()) {
            return value.booleanValue() ? "1" : "";
        }
        if (value.isIntegralNumber()) {
            return value.bigIntegerValue().toString();
        }
        if (value.isNumber()) {
            double d = value.doubleValue();
            if (d == Math.rint(d) && Math.abs(d) < 1e15) {
                return Long.toString((long) d);
            }
            return Double.toString(d);
        }
        return "";
    }

    /**
     * WordPress's {@code rest_are_values_equal}: two numbers by value, two lists element by element in order, two
     * maps key by key, anything else only when of the same kind and equal.
     */
    static boolean valuesEqual(JsonNode a, JsonNode b) {
        if (a.isNumber() && b.isNumber()) {
            return a.doubleValue() == b.doubleValue();
        }
        if ((a.isArray() || a.isObject()) && (b.isArray() || b.isObject())) {
            ObjectNode left = asObject(a);
            ObjectNode right = asObject(b);
            if (left.size() != right.size()) {
                return false;
            }
            for (Map.Entry<String, JsonNode> entry : left.properties()) {
                JsonNode other = right.get(entry.getKey());
                if (other == null || !valuesEqual(entry.getValue(), other)) {
                    return false;
                }
            }
            return true;
        }
        if (a.isTextual() && b.isTextual()) {
            return a.textValue().equals(b.textValue());
        }
        if (a.isBoolean() && b.isBoolean()) {
            return a.booleanValue() == b.booleanValue();
        }
        return a.isNull() && b.isNull();
    }

    /** Equality for {@code uniqueItems}: same kind and value, maps regardless of key order, an integer never a float. */
    static boolean sameStabilized(JsonNode a, JsonNode b) {
        if (a.isNumber() && b.isNumber()) {
            return a.isIntegralNumber() == b.isIntegralNumber() && a.doubleValue() == b.doubleValue();
        }
        if (a.isArray() && b.isArray()) {
            if (a.size() != b.size()) {
                return false;
            }
            for (int i = 0; i < a.size(); i++) {
                if (!sameStabilized(a.get(i), b.get(i))) {
                    return false;
                }
            }
            return true;
        }
        if (a.isObject() && b.isObject()) {
            if (a.size() != b.size()) {
                return false;
            }
            for (Map.Entry<String, JsonNode> entry : a.properties()) {
                JsonNode other = b.get(entry.getKey());
                if (other == null || !sameStabilized(entry.getValue(), other)) {
                    return false;
                }
            }
            return true;
        }
        if (a.isTextual() && b.isTextual()) {
            return a.textValue().equals(b.textValue());
        }
        if (a.isBoolean() && b.isBoolean()) {
            return a.booleanValue() == b.booleanValue();
        }
        return a.isNull() && b.isNull();
    }

    static String asciiLower(String text) {
        StringBuilder out = null;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c >= 'A' && c <= 'Z') {
                if (out == null) {
                    out = new StringBuilder(text);
                }
                out.setCharAt(i, (char) (c + 32));
            }
        }
        return out == null ? text : out.toString();
    }
}
