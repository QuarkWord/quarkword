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
import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.jboss.logging.Logger;
import org.quarkword.lib.phpserialize.PhpFloat;
import org.quarkword.lib.wpkses.Kses;
import org.quarkword.lib.wpkses.TextFields;

/**
 * Validates a block attribute value against its schema as WordPress's REST schema validator does when a block's
 * attributes are prepared for rendering: the value is accepted or refused, never changed.
 *
 * <p>In WordPress's order: {@code anyOf} picks the first sub-schema the value fits and {@code oneOf} the only one
 * (each sub-schema inherits the parent's {@code type} when it has none, and a parent without a type takes the match's
 * type); the type decides the check (a list of types takes the first one the value fits; when none fits, a listed
 * name that is not built in accepts the value and a list of built-in names only refuses it); the seven built-in types
 * refuse what does not fit them (a numeric string fits {@code integer} and {@code number}, the strings {@code true},
 * {@code false}, {@code 1} and {@code 0} in any case and the integers 0 and 1 fit {@code boolean}, any list or map and
 * the empty string fit {@code object}, a list, a map whose keys are all PHP integer keys and any scalar read as a
 * comma or white-space separated list fit {@code array}); any other type name, and no type at all, accepts
 * everything. Then {@code enum}, when it is a non-empty list (or map, whose values count), compares the value
 * converted to the type, and sanitised by its format, with each listed value; a non-empty {@code enum} that is not a
 * list refuses everything. Last, for a string or for a value without a built-in type, the formats {@code hex-color},
 * {@code date-time}, {@code uuid}, {@code ip} and {@code email} are checked. Strings honour {@code minLength} and
 * {@code maxLength}; numbers {@code minimum}, {@code maximum}, their exclusive variants and {@code multipleOf}
 * ({@code 0} refuses every number, as PHP's {@code fmod} gives {@code NAN}); arrays {@code items}, {@code minItems},
 * {@code maxItems} and {@code uniqueItems}; objects {@code properties}, {@code required} (the list, or the
 * per-property {@code required: true} only when there is no list), {@code additionalProperties}, {@code minProperties}
 * and {@code maxProperties}. Regular-expression keywords ({@code pattern}, {@code patternProperties}) are not
 * evaluated, and a format check on a value that is not a string refuses it where WordPress fails with a type error
 * (README).
 */
public final class AttributeValidator {

    private static final Logger LOG = Logger.getLogger(AttributeValidator.class);

    private static final Set<String> BUILT_IN =
            Set.of("array", "object", "string", "number", "integer", "boolean", "null");

    /** The type WordPress ends up with when the schema names none it knows: every value fits it. */
    private static final String ANY = "";

    private static final JsonNodeFactory NODES = JsonNodeFactory.instance;

    private static final Kses KSES = Kses.wordPress();

    private AttributeValidator() {}

    /** Whether {@code value} is valid for {@code schema}; {@code name} names the attribute in debug logs. */
    public static boolean valid(JsonNode value, JsonNode schema, String name) {
        if (!(schema instanceof ObjectNode definition)) {
            return true;
        }
        return validate(value, definition, name);
    }

    private static boolean validate(JsonNode value, ObjectNode schema, String name) {
        ObjectNode args = schema;
        if (isSet(args, "anyOf")) {
            ObjectNode match = firstMatch(value, args, "anyOf", name);
            if (match == null) {
                return false;
            }
            args = withTypeOf(args, match);
        }
        if (isSet(args, "oneOf")) {
            ObjectNode match = onlyMatch(value, args, name);
            if (match == null) {
                return false;
            }
            args = withTypeOf(args, match);
        }
        String type = resolveType(value, args, name);
        if (type == null) {
            return false;
        }
        boolean ok = switch (type) {
            case "null" -> value.isNull();
            case "boolean" -> isBoolean(value);
            case "integer" -> isNumeric(value) && numberKeywords(value, args) && isInteger(value);
            case "number" -> isNumeric(value) && numberKeywords(value, args);
            case "string" -> value.isTextual() && stringKeywords(value.textValue(), args, name);
            case "array" -> isArray(value) && arrayKeywords(value, args, name);
            case "object" -> isObject(value) && objectKeywords(value, args, name);
            default -> true;
        };
        if (!ok) {
            return false;
        }
        if (!inEnum(value, args, type, name)) {
            return false;
        }
        return formatAccepts(value, args, type);
    }

    // --- combining schemas ---------------------------------------------------------------------------------------

    /** The sub-schema, given the parent's type when it has none of its own (as WordPress passes it on). */
    private static ObjectNode inheriting(JsonNode sub, ObjectNode parent) {
        ObjectNode schema = sub instanceof ObjectNode o ? o : NODES.objectNode();
        if (!isSet(schema, "type") && isSet(parent, "type")) {
            ObjectNode copy = schema.deepCopy();
            copy.set("type", parent.get("type"));
            return copy;
        }
        return schema;
    }

    /** {@code rest_find_any_matching_schema}: the first sub-schema the value is valid for, else null. */
    private static ObjectNode firstMatch(JsonNode value, ObjectNode parent, String keyword, String name) {
        for (JsonNode sub : parent.get(keyword)) {
            ObjectNode schema = inheriting(sub, parent);
            if (validate(value, schema, name)) {
                return schema;
            }
        }
        return null;
    }

    /** {@code rest_find_one_matching_schema}: the one sub-schema the value is valid for; null for none or several. */
    private static ObjectNode onlyMatch(JsonNode value, ObjectNode parent, String name) {
        ObjectNode found = null;
        for (JsonNode sub : parent.get("oneOf")) {
            ObjectNode schema = inheriting(sub, parent);
            if (validate(value, schema, name)) {
                if (found != null) {
                    return null;
                }
                found = schema;
            }
        }
        return found;
    }

    /** The parent with the match's type when the parent has none. */
    private static ObjectNode withTypeOf(ObjectNode parent, ObjectNode match) {
        if (isSet(parent, "type") || !isSet(match, "type")) {
            return parent;
        }
        ObjectNode copy = parent.deepCopy();
        copy.set("type", match.get("type"));
        return copy;
    }

    /** PHP's {@code isset} on a schema keyword: present and not null. */
    private static boolean isSet(ObjectNode schema, String keyword) {
        JsonNode node = schema.get(keyword);
        return node != null && !node.isNull();
    }

    // --- the type -----------------------------------------------------------------------------------------------

    /**
     * The type to validate against: the schema's one, the first matching type of a list, or {@link #ANY} for a
     * missing type, a type name that is not built in, or a list in which nothing fits but a name that is not built
     * in. Null when nothing in a list of built-in names fits.
     */
    private static String resolveType(JsonNode value, ObjectNode schema, String name) {
        if (!isSet(schema, "type")) {
            LOG.debugf("the attribute %s has no type in its schema; its value is accepted as it is", name);
            return ANY;
        }
        JsonNode type = schema.get("type");
        if (type instanceof ArrayNode types) {
            return bestType(value, types);
        }
        String single = type.asText();
        if (!BUILT_IN.contains(single)) {
            LOG.debugf(
                    "the attribute %s has the type %s, which is not a built-in type; its value is accepted",
                    name, single);
            return ANY;
        }
        return single;
    }

    /**
     * WordPress's choice among a list of types ({@code rest_handle_multi_type_schema}): the first whose check the
     * value passes; else {@link #ANY} when the list has a name that is not built in (the value is accepted, a
     * backward-compatibility rule), else null.
     */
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
                case "integer" -> isInteger(value);
                case "number" -> isNumeric(value);
                case "boolean" -> isBoolean(value);
                case "string" -> value.isTextual();
                case "null" -> value.isNull();
                default -> false;
            };
            if (fits) {
                return candidate;
            }
        }
        for (String candidate : names) {
            if (!BUILT_IN.contains(candidate)) {
                return ANY;
            }
        }
        return null;
    }

    // --- type checks -------------------------------------------------------------------------------------------

    /** {@code rest_is_boolean}: a boolean, the integers 0 and 1, the strings true/false/1/0 in any case. */
    static boolean isBoolean(JsonNode value) {
        if (value.isBoolean()) {
            return true;
        }
        if (isPhpInt(value)) {
            return value.longValue() == 0 || value.longValue() == 1;
        }
        if (value.isTextual()) {
            String text = asciiLower(value.textValue());
            return text.equals("true") || text.equals("false") || text.equals("1") || text.equals("0");
        }
        return false;
    }

    /** A JSON integer that PHP decodes as an integer: one that fits 64 bits (beyond, PHP decodes a float). */
    static boolean isPhpInt(JsonNode value) {
        return value.isIntegralNumber() && value.canConvertToLong();
    }

    static boolean isNumeric(JsonNode value) {
        if (value.isNumber()) {
            return true;
        }
        return value.isTextual() && PhpNumeric.isNumeric(value.textValue());
    }

    /**
     * {@code rest_is_integer}: an integer, a canonical integer string of any length, or a numeric value whose float
     * has no fraction (infinity included, as PHP's {@code floor} keeps it).
     */
    static boolean isInteger(JsonNode value) {
        if (value.isIntegralNumber()) {
            return true;
        }
        if (value.isFloatingPointNumber()) {
            double d = value.doubleValue();
            return !Double.isNaN(d) && d == Math.rint(d);
        }
        if (value.isTextual()) {
            String text = value.textValue();
            if (PhpNumeric.isCanonicalInteger(text)) {
                return true;
            }
            if (PhpNumeric.isNumeric(text)) {
                double d = PhpNumeric.toDouble(text);
                return d == Math.rint(d);
            }
        }
        return false;
    }

    /** {@code rest_is_array}: a list, a map whose keys are all PHP integer keys, or a scalar (read as a list). */
    static boolean isArray(JsonNode value) {
        if (value.isArray()) {
            return true;
        }
        if (value.isObject()) {
            return hasIntegerKeysOnly(value);
        }
        return value.isTextual() || value.isNumber() || value.isBoolean();
    }

    private static boolean hasIntegerKeysOnly(JsonNode map) {
        for (Map.Entry<String, JsonNode> entry : map.properties()) {
            if (!PhpNumeric.isIntegerKey(entry.getKey())) {
                return false;
            }
        }
        return true;
    }

    static boolean isObject(JsonNode value) {
        return value.isObject()
                || value.isArray()
                || (value.isTextual() && value.textValue().isEmpty());
    }

    // --- keywords ----------------------------------------------------------------------------------------------

    /** {@code rest_validate_number_value_from_schema} after the numeric check. */
    private static boolean numberKeywords(JsonNode value, ObjectNode schema) {
        double number = numberValue(value);
        if (isSet(schema, "multipleOf")) {
            // PHP's fmod, as WordPress tests it: 1.0 is not a multiple of 0.1 in binary floating point, and nothing
            // is a multiple of 0 (fmod gives NAN)
            Double divisor = phpNumber(schema.get("multipleOf"));
            if (divisor == null || number % divisor != 0) {
                return false;
            }
        }
        Double minimum = limit(schema, "minimum");
        Double maximum = limit(schema, "maximum");
        if (minimum != null) {
            boolean exclusive = isTruthy(schema.get("exclusiveMinimum"));
            if (exclusive ? number <= minimum : number < minimum) {
                return false;
            }
        }
        if (maximum != null) {
            boolean exclusive = isTruthy(schema.get("exclusiveMaximum"));
            if (exclusive ? number >= maximum : number > maximum) {
                return false;
            }
        }
        return true;
    }

    private static double numberValue(JsonNode value) {
        return value.isNumber() ? value.doubleValue() : PhpNumeric.toDouble(value.textValue());
    }

    /** A keyword's value as PHP reads it in arithmetic: a number, a numeric string or a boolean; null otherwise. */
    private static Double phpNumber(JsonNode node) {
        if (node.isNumber()) {
            return node.doubleValue();
        }
        if (node.isBoolean()) {
            return node.booleanValue() ? 1.0 : 0.0;
        }
        if (node.isTextual() && PhpNumeric.isNumeric(node.textValue())) {
            return PhpNumeric.toDouble(node.textValue());
        }
        return null;
    }

    /** PHP's {@code ! empty()} of a keyword's value. */
    private static boolean isTruthy(JsonNode node) {
        if (node == null || node.isNull()) {
            return false;
        }
        if (node.isBoolean()) {
            return node.booleanValue();
        }
        if (node.isNumber()) {
            return node.doubleValue() != 0;
        }
        if (node.isTextual()) {
            String text = node.textValue();
            return !text.isEmpty() && !text.equals("0");
        }
        return !node.isEmpty();
    }

    /**
     * A bound keyword's value ({@code minimum}, {@code maxLength}, {@code minItems}, ...), or null when it is absent
     * or not a number PHP would compare numerically with (a boolean bound compares as a boolean and is skipped).
     */
    private static Double limit(ObjectNode schema, String keyword) {
        if (!isSet(schema, keyword) || schema.get(keyword).isBoolean()) {
            return null;
        }
        return phpNumber(schema.get(keyword));
    }

    private static boolean stringKeywords(String text, ObjectNode schema, String name) {
        int length = text.codePointCount(0, text.length());
        Double min = limit(schema, "minLength");
        if (min != null && length < min) {
            return false;
        }
        Double max = limit(schema, "maxLength");
        if (max != null && length > max) {
            return false;
        }
        if (schema.has("pattern")) {
            LOG.debugf("the attribute %s has a pattern, which is not checked", name);
        }
        return true;
    }

    private static boolean arrayKeywords(JsonNode value, ObjectNode schema, String name) {
        List<JsonNode> items = arrayItems(value);
        if (schema.get("items") instanceof ObjectNode each) {
            for (JsonNode item : items) {
                if (!validate(item, each, name + "[]")) {
                    return false;
                }
            }
        }
        Double min = limit(schema, "minItems");
        if (min != null && items.size() < min) {
            return false;
        }
        Double max = limit(schema, "maxItems");
        if (max != null && items.size() > max) {
            return false;
        }
        if (isTruthy(schema.get("uniqueItems"))) {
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

    /** The items of a value that fits {@code array}: a list's elements, an integer-keyed map's values, a scalar's list. */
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
        JsonNode required = schema.get("required");
        ObjectNode declared = schema.get("properties") instanceof ObjectNode d ? d : null;
        if (required != null && required.isContainerNode()) {
            // schema version 4: the list of required names (a map's values count, as a PHP array's do)
            for (JsonNode n : required) {
                if (!object.has(n.asText())) {
                    return false;
                }
            }
        } else if (declared != null) {
            // schema version 3: required: true on the property, honoured only without the list
            for (Map.Entry<String, JsonNode> property : declared.properties()) {
                JsonNode flag = property.getValue().get("required");
                if (flag != null && flag.isBoolean() && flag.booleanValue() && !object.has(property.getKey())) {
                    return false;
                }
            }
        }
        boolean hasPatterns = schema.get("patternProperties") instanceof ObjectNode patterns && !patterns.isEmpty();
        JsonNode additional = schema.get("additionalProperties");
        for (Map.Entry<String, JsonNode> property : object.properties()) {
            String key = property.getKey();
            if (declared != null && isSet(declared, key)) {
                if (!validate(property.getValue(), asSchema(declared.get(key)), name + "." + key)) {
                    return false;
                }
                continue;
            }
            if (hasPatterns) {
                LOG.debugf("the attribute %s has patternProperties, which are not checked", name);
                continue;
            }
            if (additional == null || additional.isNull()) {
                continue;
            }
            if (additional.isBoolean()) {
                if (!additional.booleanValue()) {
                    return false;
                }
            } else if (additional instanceof ObjectNode each
                    && !validate(property.getValue(), each, name + "." + key)) {
                return false;
            }
        }
        Double min = limit(schema, "minProperties");
        if (min != null && object.size() < min) {
            return false;
        }
        Double max = limit(schema, "maxProperties");
        if (max != null && object.size() > max) {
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

    // --- enum --------------------------------------------------------------------------------------------------

    /**
     * WordPress's enum check: skipped when the keyword is PHP-empty (missing, null, false, 0, "", "0", an empty
     * list); a non-empty list or map compares the sanitised value with each of its values; anything else matches
     * nothing. Where the sanitising would fail in WordPress with a type error, the value is refused (README).
     */
    private static boolean inEnum(JsonNode value, ObjectNode schema, String type, String name) {
        JsonNode allowed = schema.get("enum");
        if (!isTruthy(allowed)) {
            return true;
        }
        if (!allowed.isContainerNode()) {
            return false;
        }
        JsonNode sanitized;
        try {
            sanitized = sanitize(value, schema, type);
        } catch (PhpTypeError e) {
            LOG.debugf("the attribute %s has a format whose sanitising fails in WordPress for a list or a map", name);
            return false;
        }
        for (JsonNode option : allowed) {
            if (valuesEqual(sanitized, option)) {
                return true;
            }
        }
        return false;
    }

    // --- formats -----------------------------------------------------------------------------------------------

    /**
     * The format check, run when the type is a string or not built in: WordPress checks the five formats with
     * string functions, so a list or a map (and for {@code ip} any value that is not a string) fails with a type
     * error there; QuarkWord refuses such a value (README).
     */
    private static boolean formatAccepts(JsonNode value, ObjectNode schema, String type) {
        if (!type.equals("string") && !type.equals(ANY)) {
            return true;
        }
        JsonNode format = schema.get("format");
        if (format == null || !format.isTextual() || !StringFormats.isChecked(format.textValue())) {
            return true;
        }
        return value.isTextual() && StringFormats.accepts(format.textValue(), value.textValue());
    }

    // --- sanitizing for the enum comparison ---------------------------------------------------------------------

    /** Where WordPress's sanitising would stop with a PHP type error: a format's string function on a list or a map. */
    private static final class PhpTypeError extends RuntimeException {
        PhpTypeError() {
            super(null, null, false, false);
        }
    }

    /**
     * {@code rest_sanitize_value_from_schema} for the enum comparison only: the value converted to {@code type} (the
     * one the validation resolved), its format's sanitising applied for a string or a value without a built-in type.
     *
     * @throws PhpTypeError where WordPress fails with a type error
     */
    static JsonNode sanitize(JsonNode value, ObjectNode schema, String type) {
        JsonNode current = value;
        if (isSet(schema, "anyOf")) {
            ObjectNode match = firstMatch(current, schema, "anyOf", "");
            if (match == null) {
                return NullNode.getInstance();
            }
            current = sanitizeWithin(current, match);
        }
        if (isSet(schema, "oneOf")) {
            ObjectNode match = onlyMatch(current, schema, "");
            if (match == null) {
                return NullNode.getInstance();
            }
            current = sanitizeWithin(current, match);
        }
        return switch (type) {
            case "integer" -> LongNode.valueOf(phpIntCast(current));
            case "number" -> DoubleNode.valueOf(numberValue(current));
            case "boolean" -> BooleanNode.valueOf(toBoolean(current));
            case "null" -> NullNode.getInstance();
            case "array" -> {
                ArrayNode list = NODES.arrayNode();
                ObjectNode itemSchema = schema.get("items") instanceof ObjectNode each && !each.isEmpty() ? each : null;
                for (JsonNode item : arrayItems(current)) {
                    list.add(itemSchema == null ? item : sanitizeWithin(item, itemSchema));
                }
                yield list;
            }
            case "object" -> {
                ObjectNode object = asObject(current).deepCopy();
                ObjectNode declared = schema.get("properties") instanceof ObjectNode d ? d : null;
                JsonNode additional = schema.get("additionalProperties");
                List<String> dropped = new ArrayList<>();
                for (Map.Entry<String, JsonNode> property : object.properties()) {
                    String key = property.getKey();
                    if (declared != null && isSet(declared, key)) {
                        property.setValue(sanitizeWithin(property.getValue(), asSchema(declared.get(key))));
                    } else if (additional != null && additional.isBoolean() && !additional.booleanValue()) {
                        dropped.add(key);
                    } else if (additional instanceof ObjectNode each) {
                        property.setValue(sanitizeWithin(property.getValue(), each));
                    }
                }
                dropped.forEach(object::remove);
                yield object;
            }
            case "string" -> {
                JsonNode formatted = sanitizeByFormat(current, schema);
                yield formatted != null ? formatted : TextNode.valueOf(scalarText(current));
            }
            default -> {
                JsonNode formatted = sanitizeByFormat(current, schema);
                yield formatted != null ? formatted : current;
            }
        };
    }

    /**
     * The format's sanitising of the value for the enum comparison ({@code sanitize_hex_color},
     * {@code sanitize_text_field}, {@code sanitize_textarea_field}, {@code sanitize_url}), or null when the format
     * has none.
     *
     * @throws PhpTypeError for a list or a map where WordPress's function takes only a string
     */
    private static JsonNode sanitizeByFormat(JsonNode value, ObjectNode schema) {
        JsonNode format = schema.get("format");
        if (format == null || !format.isTextual()) {
            return null;
        }
        boolean container = value.isContainerNode();
        return switch (format.textValue()) {
            case "hex-color" -> {
                if (container) {
                    throw new PhpTypeError();
                }
                String text = scalarText(value);
                boolean kept = text.isEmpty() || StringFormats.hexColor(StringFormats.withoutFinalNewline(text));
                yield TextNode.valueOf(kept ? text : "");
            }
            case "date-time", "email", "ip", "uuid", "text-field" ->
                TextNode.valueOf(container ? "" : TextFields.textField(scalarText(value)));
            case "textarea-field" -> TextNode.valueOf(container ? "" : TextFields.textareaField(scalarText(value)));
            case "uri" -> {
                if (container) {
                    throw new PhpTypeError();
                }
                yield TextNode.valueOf(KSES.escUrlRaw(scalarText(value)));
            }
            default -> null;
        };
    }

    /**
     * Sanitising a nested value: its schema's type is resolved as the validation resolves it; WordPress gives null
     * for a value that fits none of a list of built-in types.
     */
    private static JsonNode sanitizeWithin(JsonNode value, ObjectNode schema) {
        String type = resolveType(value, schema, "");
        return type == null ? NullNode.getInstance() : sanitize(value, schema, type);
    }

    /**
     * PHP 8's {@code (int)} cast of a value that passed the number checks: an integer string saturates at the 64-bit
     * limits, a float is truncated and wrapped when out of range, infinity is 0.
     */
    private static long phpIntCast(JsonNode value) {
        if (value.isBoolean()) {
            return value.booleanValue() ? 1 : 0;
        }
        if (isPhpInt(value)) {
            return value.longValue();
        }
        if (value.isTextual() && PhpNumeric.isCanonicalInteger(value.textValue())) {
            String text = value.textValue();
            int from = 0;
            while (PhpNumeric.isSpace(text.charAt(from))) {
                from++;
            }
            int to = text.length();
            while (PhpNumeric.isSpace(text.charAt(to - 1))) {
                to--;
            }
            BigInteger exact = new BigInteger(text.substring(from, to));
            if (exact.bitLength() > 63) {
                return exact.signum() < 0 ? Long.MIN_VALUE : Long.MAX_VALUE;
            }
            return exact.longValue();
        }
        double d = value.isNumber() ? value.doubleValue() : PhpNumeric.toDouble(value.textValue());
        if (Double.isNaN(d) || Double.isInfinite(d)) {
            return 0;
        }
        if (d >= Long.MIN_VALUE && d < 0x1p63) {
            return (long) d;
        }
        return new BigDecimal(d).toBigInteger().longValue();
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
        return !value.isNull() && !value.isEmpty();
    }

    /**
     * PHP's string cast of a scalar: booleans {@code 1} / {@code ""}, integers as digits, floats as PHP prints them
     * (an integer beyond 64 bits is a float in PHP), null the empty string.
     */
    static String scalarText(JsonNode value) {
        if (value.isTextual()) {
            return value.textValue();
        }
        if (value.isBoolean()) {
            return value.booleanValue() ? "1" : "";
        }
        if (isPhpInt(value)) {
            return Long.toString(value.longValue());
        }
        if (value.isNumber()) {
            return PhpFloat.castToString(value.doubleValue());
        }
        return "";
    }

    /**
     * WordPress's {@code rest_are_values_equal}: two numbers by value, two lists or maps key by key (a list's keys are
     * its indices), anything else only when of the same kind and equal.
     */
    static boolean valuesEqual(JsonNode a, JsonNode b) {
        if (a.isNumber() && b.isNumber()) {
            return a.doubleValue() == b.doubleValue();
        }
        if (a.isContainerNode() && b.isContainerNode()) {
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

    /**
     * Equality for {@code uniqueItems} (WordPress serialises the values with their keys sorted): same kind and value,
     * lists and maps key by key regardless of order (a list's keys are its indices), a PHP integer never a float\n     * and {@code -0.0} not {@code 0.0}.
     */
    static boolean sameStabilized(JsonNode a, JsonNode b) {
        if (a.isNumber() && b.isNumber()) {
            if (isPhpInt(a) && isPhpInt(b)) {
                return a.longValue() == b.longValue();
            }
            // two PHP floats serialise alike only when they are the same float; -0.0 is not 0.0
            return !isPhpInt(a)
                    && !isPhpInt(b)
                    && Double.doubleToLongBits(a.doubleValue()) == Double.doubleToLongBits(b.doubleValue());
        }
        if (a.isContainerNode() && b.isContainerNode()) {
            ObjectNode left = asObject(a);
            ObjectNode right = asObject(b);
            if (left.size() != right.size()) {
                return false;
            }
            for (Map.Entry<String, JsonNode> entry : left.properties()) {
                JsonNode other = right.get(entry.getKey());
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
