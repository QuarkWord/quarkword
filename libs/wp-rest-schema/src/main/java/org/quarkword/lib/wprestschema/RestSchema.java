package org.quarkword.lib.wprestschema;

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
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import org.quarkword.lib.wpkses.Kses;
import org.quarkword.lib.wpkses.TextFields;

/**
 * WordPress's {@code rest_validate_value_from_schema}: a JSON value checked against a JSON schema as WordPress's REST
 * API checks request arguments and block attributes, with WordPress's answer, valid or the first error with its code,
 * English message and data. The value is never changed. Stateless and thread-safe.
 *
 * <p>In WordPress's order: {@code anyOf} picks the first sub-schema the value fits and {@code oneOf} the only one (each
 * sub-schema inherits the parent's {@code type} when it has none, and a parent without a type takes the match's type);
 * the type decides the check (a list of types takes the first one the value fits; when none fits, a listed name that
 * is not built in accepts the value and a list of built-in names only refuses it); the seven built-in types refuse
 * what does not fit them (a numeric string fits {@code integer} and {@code number}, the strings {@code true},
 * {@code false}, {@code 1} and {@code 0} in any case and the integers 0 and 1 fit {@code boolean}, any list or map and
 * the empty string fit {@code object}, a list, a map whose keys are all PHP integer keys and any scalar read as a comma
 * or white-space separated list fit {@code array}); any other type name, and no type at all, accepts everything. Then
 * {@code enum}, when it is not PHP-empty, compares the value converted to the type, and sanitised by its format, with
 * each listed value. Last, for a string or for a value without a built-in type, the formats {@code hex-color},
 * {@code date-time}, {@code uuid}, {@code ip} and {@code email} are checked. Bound keywords compare as PHP compares.
 *
 * <p>Two deliberate differences (README): regular-expression keywords ({@code pattern}, {@code patternProperties})
 * are not evaluated, and a value WordPress's helpers stop on with a PHP error gets a defined error instead.
 */
public final class RestSchema {

    private static final Set<String> BUILT_IN =
            Set.of("array", "object", "string", "number", "integer", "boolean", "null");

    /** The type WordPress ends up with when the schema names none it knows: every value fits it. */
    private static final String ANY = "";

    private static final JsonNodeFactory NODES = JsonNodeFactory.instance;

    private static final Kses KSES = Kses.wordPress();

    private RestSchema() {}

    /**
     * {@code rest_validate_value_from_schema($value, $schema, $param)}: empty when the value is valid, else WordPress's
     * error. A schema that is not a JSON object accepts every value. {@code param} names the value in messages, as
     * {@code p}, {@code p[0]} and {@code p[key]} for the value, a list item and a property.
     */
    public static Optional<SchemaError> validate(JsonNode value, JsonNode schema, String param) {
        Objects.requireNonNull(value, "value");
        Objects.requireNonNull(schema, "schema");
        Objects.requireNonNull(param, "param");
        try {
            return Optional.ofNullable(checkAny(value, schema, param));
        } catch (Stop stop) {
            return Optional.of(stop.error);
        }
    }

    /** Whether {@code value} is valid for {@code schema}. */
    public static boolean isValid(JsonNode value, JsonNode schema) {
        return validate(value, schema, "").isEmpty();
    }

    /**
     * WordPress's choice among a list of types ({@code rest_handle_multi_type_schema}): the first listed type the
     * value fits ({@code string} first for the empty string when it is listed); else the empty string when the list has
     * a name that is not built in (the value is then accepted as it is); else empty.
     */
    public static Optional<String> matchingType(JsonNode value, List<String> types) {
        return Optional.ofNullable(bestType(value, types));
    }

    /**
     * The items of a value that fits {@code array} ({@code rest_sanitize_array}): a list's elements, a map's values,
     * a scalar's pieces between commas and white space ({@code wp_parse_list}) as strings.
     */
    public static List<JsonNode> arrayItems(JsonNode value) {
        List<JsonNode> items = new ArrayList<>();
        if (value.isArray()) {
            value.forEach(items::add);
        } else if (value.isObject()) {
            value.properties().forEach(e -> items.add(e.getValue()));
        } else {
            for (String part : PhpList.parse(Php.text(value))) {
                items.add(NODES.textNode(part));
            }
        }
        return items;
    }

    /**
     * {@code rest_validate_array_contains_unique_items}: whether no two items serialise alike once their keys are
     * sorted (same kind and value, lists and maps key by key regardless of order, a PHP integer never a float and
     * {@code -0.0} not {@code 0.0}).
     */
    public static boolean hasUniqueItems(List<JsonNode> items) {
        Set<String> seen = new HashSet<>();
        StringBuilder key = new StringBuilder();
        for (JsonNode item : items) {
            key.setLength(0);
            stabilizedKey(item, key);
            if (!seen.add(key.toString())) {
                return false;
            }
        }
        return true;
    }

    /**
     * A text that two values share exactly when {@link #sameStabilized} holds for them: the kind and value, a PHP
     * integer apart from a float, a float by its bits ({@code -0.0} apart from {@code 0.0}), and a list or map as its
     * entries sorted by key (a list's keys are its indices).
     */
    private static void stabilizedKey(JsonNode value, StringBuilder key) {
        if (value.isNull()) {
            key.append('n');
        } else if (value.isBoolean()) {
            key.append(value.booleanValue() ? "b1" : "b0");
        } else if (Php.isInt(value)) {
            key.append('i').append(value.longValue()).append(';');
        } else if (value.isNumber()) {
            key.append('d')
                    .append(Long.toHexString(Double.doubleToLongBits(value.doubleValue())))
                    .append(';');
        } else if (value.isTextual()) {
            String text = value.textValue();
            key.append('s').append(text.length()).append(':').append(text);
        } else {
            List<Map.Entry<String, JsonNode>> entries =
                    new ArrayList<>(asObject(value).properties());
            entries.sort(Map.Entry.comparingByKey());
            key.append('a').append(entries.size()).append('{');
            for (Map.Entry<String, JsonNode> entry : entries) {
                String name = entry.getKey();
                key.append(name.length()).append(':').append(name);
                stabilizedKey(entry.getValue(), key);
            }
            key.append('}');
        }
    }

    // --- the check ---------------------------------------------------------------------------------------------

    /**
     * The check against any JSON schema node: an object is a schema; a string stops WordPress with a PHP error, and
     * is refused here (README); anything else (a number, a boolean, null, a list) accepts every value, as PHP finds no
     * keyword in it.
     */
    private static SchemaError checkAny(JsonNode value, JsonNode schema, String param) {
        if (schema instanceof ObjectNode definition) {
            return check(value, definition, param);
        }
        if (schema.isTextual()) {
            throw new Stop(Errors.invalidSchema(param));
        }
        return null;
    }

    private static SchemaError check(JsonNode value, ObjectNode schema, String param) {
        ObjectNode args = schema;
        if (Php.isSet(args, "anyOf")) {
            Combined match = anyOf(value, args, param);
            if (match.error() != null) {
                return match.error();
            }
            args = withTypeOf(args, match.schema());
        }
        if (Php.isSet(args, "oneOf")) {
            Combined match = oneOf(value, args, param);
            if (match.error() != null) {
                return match.error();
            }
            args = withTypeOf(args, match.schema());
        }
        if (args.get("type") instanceof ArrayNode types) {
            for (JsonNode t : types) {
                if (t.isContainerNode()) {
                    // WordPress stops with a PHP error on a list or a map inside a type list
                    throw new Stop(Errors.invalidSchema(param));
                }
            }
        }
        String type = resolveType(value, args);
        if (type == null) {
            return Errors.invalidType(param, typeList(args.get("type")));
        }
        SchemaError error = switch (type) {
            case "null" -> value.isNull() ? null : Errors.invalidType(param, "null");
            case "boolean" -> isBoolean(value) ? null : Errors.invalidType(param, "boolean");
            case "integer" -> integer(value, args, param);
            case "number" ->
                isNumeric(value) ? numberKeywords(value, args, param) : Errors.invalidType(param, "number");
            case "string" ->
                value.isTextual()
                        ? stringKeywords(value.textValue(), args, param)
                        : Errors.invalidType(param, "string");
            case "array" -> isArray(value) ? arrayKeywords(value, args, param) : Errors.invalidType(param, "array");
            case "object" -> isObject(value) ? objectKeywords(value, args, param) : Errors.invalidType(param, "object");
            default -> null;
        };
        if (error != null) {
            return error;
        }
        error = enumError(value, args, type, param);
        if (error != null) {
            return error;
        }
        return formatError(value, args, type, param);
    }

    private static SchemaError integer(JsonNode value, ObjectNode args, String param) {
        if (!isNumeric(value)) {
            return Errors.invalidType(param, "integer");
        }
        SchemaError error = numberKeywords(value, args, param);
        if (error != null) {
            return error;
        }
        return isInteger(value) ? null : Errors.invalidType(param, "integer");
    }

    private static String typeList(JsonNode types) {
        List<String> names = new ArrayList<>();
        for (JsonNode t : types) {
            names.add(Php.text(t));
        }
        return String.join(",", names);
    }

    // --- combining schemas ---------------------------------------------------------------------------------------

    /** The sub-schema a combining keyword matched, or the error when none (or, for oneOf, several) did. */
    private record Combined(ObjectNode schema, SchemaError error) {}

    /** A sub-schema that refused the value: its error, the schema (with the inherited type) and its key. */
    private record Failure(SchemaError error, ObjectNode schema, JsonNode position) {}

    /** The sub-schema, given the parent's type when it has none of its own (as WordPress passes it on). */
    private static ObjectNode inheriting(JsonNode sub, ObjectNode parent) {
        ObjectNode schema = sub instanceof ObjectNode o ? o : NODES.objectNode();
        if (!Php.isSet(schema, "type") && Php.isSet(parent, "type")) {
            ObjectNode copy = schema.deepCopy();
            copy.set("type", parent.get("type"));
            return copy;
        }
        return schema;
    }

    /**
     * Whether WordPress stops with a PHP error on a combining keyword's entry: a string, or a number or {@code true}
     * when the parent's type must be copied into it.
     */
    private static boolean stopsWordPress(JsonNode sub, ObjectNode parent) {
        if (sub.isTextual()) {
            return true;
        }
        boolean scalar = sub.isNumber() || (sub.isBoolean() && sub.booleanValue());
        return scalar && Php.isSet(parent, "type");
    }

    /** The sub-schemas of a combining keyword with their PHP keys: a list's indices, a map's keys. */
    private static List<Map.Entry<JsonNode, JsonNode>> entries(JsonNode keyword) {
        List<Map.Entry<JsonNode, JsonNode>> entries = new ArrayList<>();
        if (keyword.isArray()) {
            for (int i = 0; i < keyword.size(); i++) {
                entries.add(Map.entry(LongNode.valueOf(i), keyword.get(i)));
            }
        } else if (keyword.isObject()) {
            for (Map.Entry<String, JsonNode> entry : keyword.properties()) {
                String key = entry.getKey();
                JsonNode position =
                        PhpNumeric.isIntegerKey(key) ? LongNode.valueOf(Long.parseLong(key)) : TextNode.valueOf(key);
                entries.add(Map.entry(position, entry.getValue()));
            }
        }
        return entries;
    }

    /** {@code rest_find_any_matching_schema}: the first sub-schema the value is valid for. */
    private static Combined anyOf(JsonNode value, ObjectNode parent, String param) {
        List<Failure> failures = new ArrayList<>();
        for (Map.Entry<JsonNode, JsonNode> entry : entries(parent.get("anyOf"))) {
            if (stopsWordPress(entry.getValue(), parent)) {
                throw new Stop(Errors.invalidSchema(param));
            }
            ObjectNode schema = inheriting(entry.getValue(), parent);
            SchemaError error = check(value, schema, param);
            if (error == null) {
                return new Combined(schema, null);
            }
            failures.add(new Failure(error, schema, entry.getKey()));
        }
        return new Combined(null, combiningError(value, param, failures));
    }

    /** {@code rest_find_one_matching_schema}: the one sub-schema the value is valid for. */
    private static Combined oneOf(JsonNode value, ObjectNode parent, String param) {
        List<Failure> failures = new ArrayList<>();
        List<ObjectNode> matches = new ArrayList<>();
        List<JsonNode> positions = new ArrayList<>();
        for (Map.Entry<JsonNode, JsonNode> entry : entries(parent.get("oneOf"))) {
            if (stopsWordPress(entry.getValue(), parent)) {
                throw new Stop(Errors.invalidSchema(param));
            }
            ObjectNode schema = inheriting(entry.getValue(), parent);
            SchemaError error = check(value, schema, param);
            if (error == null) {
                matches.add(schema);
                positions.add(entry.getKey());
            } else {
                failures.add(new Failure(error, schema, entry.getKey()));
            }
        }
        if (matches.isEmpty()) {
            return new Combined(null, combiningError(value, param, failures));
        }
        if (matches.size() > 1) {
            List<String> titles = titles(matches);
            return new Combined(
                    null, Errors.multipleMatches(param, titles.size() == matches.size() ? titles : null, positions));
        }
        return new Combined(matches.get(0), null);
    }

    private static List<String> titles(List<ObjectNode> schemas) {
        List<String> titles = new ArrayList<>();
        for (ObjectNode schema : schemas) {
            if (Php.isSet(schema, "title")) {
                titles.add(Php.text(schema.get("title")));
            }
        }
        return titles;
    }

    /**
     * {@code rest_get_combining_operation_error}: the only failure; else the only one that is not the value's own
     * type error; else, when those are object failures, the one whose schema declares most of the value's keys; else
     * every sub-schema's title, or a message without titles when one has none.
     */
    private static SchemaError combiningError(JsonNode value, String param, List<Failure> failures) {
        if (failures.size() == 1) {
            return combined(param, failures.get(0));
        }
        List<Failure> explaining = new ArrayList<>();
        for (Failure failure : failures) {
            SchemaError error = failure.error();
            boolean ownType = error.code().equals("rest_invalid_type")
                    && !(error.data() != null
                            && Php.isSet(error.data(), "param")
                            && !error.data().get("param").asText().equals(param));
            if (!ownType) {
                explaining.add(failure);
            }
        }
        if (explaining.size() == 1) {
            return combined(param, explaining.get(0));
        }
        if (explaining.size() > 1 && isObjectType(explaining.get(0).schema())) {
            Failure best = null;
            int most = 0;
            for (Failure failure : explaining) {
                if (Php.isSet(failure.schema(), "properties")) {
                    int declared = declaredKeys(failure.schema().get("properties"), value);
                    if (declared > most) {
                        best = failure;
                        most = declared;
                    }
                }
            }
            if (best != null) {
                return combined(param, best);
            }
        }
        List<ObjectNode> schemas = new ArrayList<>();
        failures.forEach(f -> schemas.add(f.schema()));
        List<String> titles = titles(schemas);
        return Errors.noMatchingSchema(param, titles.size() == failures.size() ? titles : null);
    }

    private static SchemaError combined(String param, Failure failure) {
        JsonNode title = Php.isSet(failure.schema(), "title") ? failure.schema().get("title") : null;
        return Errors.combined(param, failure.error(), title, failure.position());
    }

    private static boolean isObjectType(ObjectNode schema) {
        JsonNode type = schema.get("type");
        return type != null && type.isTextual() && type.textValue().equals("object");
    }

    /** How many of the value's keys the {@code properties} declare ({@code array_intersect_key}). */
    private static int declaredKeys(JsonNode properties, JsonNode value) {
        if (!properties.isContainerNode()) {
            return 0;
        }
        ObjectNode declared = asObject(properties);
        ObjectNode object = asObject(value);
        int count = 0;
        for (Map.Entry<String, JsonNode> entry : declared.properties()) {
            if (object.has(entry.getKey())) {
                count++;
            }
        }
        return count;
    }

    /** The parent with the match's type when the parent has none. */
    private static ObjectNode withTypeOf(ObjectNode parent, ObjectNode match) {
        if (Php.isSet(parent, "type") || !Php.isSet(match, "type")) {
            return parent;
        }
        ObjectNode copy = parent.deepCopy();
        copy.set("type", match.get("type"));
        return copy;
    }

    // --- the type -----------------------------------------------------------------------------------------------

    /**
     * The type to validate against: the schema's one, the first matching type of a list, or {@link #ANY} for a
     * missing type, a type name that is not built in, or a list in which nothing fits but a name that is not built
     * in. Null when nothing in a list of built-in names fits.
     */
    private static String resolveType(JsonNode value, ObjectNode schema) {
        if (!Php.isSet(schema, "type")) {
            return ANY;
        }
        JsonNode type = schema.get("type");
        if (type instanceof ArrayNode types) {
            List<String> names = new ArrayList<>();
            for (JsonNode t : types) {
                names.add(t.asText());
            }
            return bestType(value, names);
        }
        if (type.isBoolean()) {
            // PHP's loose switch: true equals the first case WordPress lists, "null"; false equals none
            return type.booleanValue() ? "null" : ANY;
        }
        String single = type.asText();
        return type.isTextual() && BUILT_IN.contains(single) ? single : ANY;
    }

    private static String bestType(JsonNode value, List<String> names) {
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
        if (Php.isInt(value)) {
            return value.longValue() == 0 || value.longValue() == 1;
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
            for (Map.Entry<String, JsonNode> entry : value.properties()) {
                if (!PhpNumeric.isIntegerKey(entry.getKey())) {
                    return false;
                }
            }
            return true;
        }
        return value.isTextual() || value.isNumber() || value.isBoolean();
    }

    /** {@code rest_is_object}: a list or a map (both PHP arrays), or the empty string. */
    static boolean isObject(JsonNode value) {
        return value.isContainerNode()
                || (value.isTextual() && value.textValue().isEmpty());
    }

    // --- keywords ----------------------------------------------------------------------------------------------

    /** {@code rest_validate_number_value_from_schema} after the numeric check: multipleOf, then the bounds. */
    private static SchemaError numberKeywords(JsonNode value, ObjectNode schema, String param) {
        if (Php.isSet(schema, "multipleOf")) {
            JsonNode multipleOf = schema.get("multipleOf");
            // PHP's fmod, as WordPress tests it: 1.0 is not a multiple of 0.1 in binary floating point, and nothing
            // is a multiple of 0 (fmod gives NAN); a divisor PHP cannot pass as a float refuses every number
            Double divisor = Php.toFloatParameter(multipleOf);
            if (divisor == null) {
                // fmod takes no array and no string that is not numeric: WordPress stops with a type error
                throw new Stop(Errors.notMultiple(param, multipleOf));
            }
            if (Php.number(value) % divisor != 0) {
                return Errors.notMultiple(param, multipleOf);
            }
        }
        boolean hasMinimum = Php.isSet(schema, "minimum");
        boolean hasMaximum = Php.isSet(schema, "maximum");
        if (!hasMinimum && !hasMaximum) {
            return null;
        }
        JsonNode minimum = schema.get("minimum");
        JsonNode maximum = schema.get("maximum");
        boolean exclusiveMinimum = Php.isTruthy(schema.get("exclusiveMinimum"));
        boolean exclusiveMaximum = Php.isTruthy(schema.get("exclusiveMaximum"));
        boolean belowMinimum =
                hasMinimum && (exclusiveMinimum ? Php.compare(value, minimum) <= 0 : Php.compare(value, minimum) < 0);
        boolean aboveMaximum =
                hasMaximum && (exclusiveMaximum ? Php.compare(value, maximum) >= 0 : Php.compare(value, maximum) > 0);
        if (hasMinimum && hasMaximum) {
            return belowMinimum || aboveMaximum
                    ? Errors.between(param, minimum, exclusiveMinimum, maximum, exclusiveMaximum)
                    : null;
        }
        if (belowMinimum) {
            return Errors.below(param, minimum, exclusiveMinimum);
        }
        if (aboveMaximum) {
            return Errors.above(param, maximum, exclusiveMaximum);
        }
        return null;
    }

    /** Whether {@code count} is below ({@code below}) or above the bound keyword, as PHP compares. */
    private static boolean beyond(long count, ObjectNode schema, String keyword, boolean below) {
        if (!Php.isSet(schema, keyword)) {
            return false;
        }
        int order = Php.compare(LongNode.valueOf(count), schema.get(keyword));
        return below ? order < 0 : order > 0;
    }

    private static SchemaError stringKeywords(String text, ObjectNode schema, String param) {
        long length = text.codePointCount(0, text.length());
        if (beyond(length, schema, "minLength", true)) {
            return Errors.counted(
                    "rest_too_short",
                    param,
                    "must be at least",
                    schema.get("minLength"),
                    "character",
                    "characters",
                    " long.");
        }
        if (beyond(length, schema, "maxLength", false)) {
            return Errors.counted(
                    "rest_too_long",
                    param,
                    "must be at most",
                    schema.get("maxLength"),
                    "character",
                    "characters",
                    " long.");
        }
        return null;
    }

    private static SchemaError arrayKeywords(JsonNode value, ObjectNode schema, String param) {
        List<JsonNode> items = arrayItems(value);
        if (Php.isSet(schema, "items")) {
            JsonNode each = schema.get("items");
            for (int i = 0; i < items.size(); i++) {
                SchemaError error = checkAny(items.get(i), each, param + "[" + i + "]");
                if (error != null) {
                    return error;
                }
            }
        }
        if (beyond(items.size(), schema, "minItems", true)) {
            return Errors.counted(
                    "rest_too_few_items", param, "must contain at least", schema.get("minItems"), "item", "items", ".");
        }
        if (beyond(items.size(), schema, "maxItems", false)) {
            return Errors.counted(
                    "rest_too_many_items", param, "must contain at most", schema.get("maxItems"), "item", "items", ".");
        }
        if (Php.isTruthy(schema.get("uniqueItems")) && !hasUniqueItems(items)) {
            return Errors.plain("rest_duplicate_items", param + " has duplicate items.");
        }
        return null;
    }

    private static SchemaError objectKeywords(JsonNode value, ObjectNode schema, String param) {
        ObjectNode object = asObject(value);
        JsonNode required = schema.get("required");
        // a list of property schemas is a PHP array keyed 0, 1, ...
        ObjectNode declared =
                schema.get("properties") instanceof JsonNode d && d.isContainerNode() ? asObject(d) : null;
        if (required != null && required.isContainerNode()) {
            // schema version 4: the list of required names (a map's values count, as a PHP array's do)
            for (JsonNode n : required) {
                if (!object.has(Php.text(n))) {
                    return Errors.plain(
                            "rest_property_required", Php.text(n) + " is a required property of " + param + ".");
                }
            }
        } else if (declared != null) {
            // schema version 3: required: true on the property, honoured only without the list
            for (Map.Entry<String, JsonNode> property : declared.properties()) {
                JsonNode flag = property.getValue().get("required");
                if (flag != null && flag.isBoolean() && flag.booleanValue() && !object.has(property.getKey())) {
                    return Errors.plain(
                            "rest_property_required", property.getKey() + " is a required property of " + param + ".");
                }
            }
        }
        boolean hasPatterns = schema.get("patternProperties") instanceof ObjectNode patterns && !patterns.isEmpty();
        JsonNode additional = schema.get("additionalProperties");
        for (Map.Entry<String, JsonNode> property : object.properties()) {
            String key = property.getKey();
            String name = param + "[" + key + "]";
            if (declared != null && Php.isSet(declared, key)) {
                SchemaError error = checkAny(property.getValue(), declared.get(key), name);
                if (error != null) {
                    return error;
                }
                continue;
            }
            if (hasPatterns || additional == null || additional.isNull()) {
                continue;
            }
            if (additional.isBoolean()) {
                if (!additional.booleanValue()) {
                    return Errors.plain(
                            "rest_additional_properties_forbidden", key + " is not a valid property of Object.");
                }
            } else if (additional.isContainerNode()) {
                SchemaError error = checkAny(property.getValue(), additional, name);
                if (error != null) {
                    return error;
                }
            }
        }
        if (beyond(object.size(), schema, "minProperties", true)) {
            return Errors.counted(
                    "rest_too_few_properties",
                    param,
                    "must contain at least",
                    schema.get("minProperties"),
                    "property",
                    "properties",
                    ".");
        }
        if (beyond(object.size(), schema, "maxProperties", false)) {
            return Errors.counted(
                    "rest_too_many_properties",
                    param,
                    "must contain at most",
                    schema.get("maxProperties"),
                    "property",
                    "properties",
                    ".");
        }
        return null;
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
    private static SchemaError enumError(JsonNode value, ObjectNode schema, String type, String param) {
        JsonNode allowed = schema.get("enum");
        if (!Php.isTruthy(allowed)) {
            return null;
        }
        if (allowed.isContainerNode()) {
            JsonNode sanitized;
            try {
                sanitized = sanitize(value, schema, type);
            } catch (PhpTypeError e) {
                throw new Stop(Errors.notInEnum(param, allowed));
            }
            if (sanitized != null) {
                for (JsonNode option : allowed) {
                    if (valuesEqual(sanitized, option)) {
                        return null;
                    }
                }
            }
        }
        return Errors.notInEnum(param, allowed);
    }

    // --- formats -----------------------------------------------------------------------------------------------

    /**
     * The format check, run when the type is a string or not built in. WordPress checks the five formats with
     * string functions, so a list or a map (and for {@code ip} any value that is not a string) fails with a type
     * error there; QuarkWord refuses such a value with the format's error (README).
     */
    private static SchemaError formatError(JsonNode value, ObjectNode schema, String type, String param) {
        boolean builtInType = !(schema.get("type") instanceof JsonNode raw && raw.isBoolean());
        if (builtInType && !type.equals("string") && !type.equals(ANY)) {
            return null;
        }
        JsonNode format = schema.get("format");
        if (format == null || !format.isTextual() || !StringFormats.isChecked(format.textValue())) {
            return null;
        }
        if (value.isTextual() && StringFormats.accepts(format.textValue(), value.textValue())) {
            return null;
        }
        String name = format.textValue();
        boolean stops = name.equals("ip") ? !value.isTextual() : value.isContainerNode() && !name.equals("uuid");
        if (stops) {
            // WordPress's string functions take no array (and its IPv6 check nothing but a string): a type error
            throw new Stop(Errors.format(name, param));
        }
        return Errors.format(name, param);
    }

    // --- sanitizing for the enum comparison ---------------------------------------------------------------------

    /**
     * Where WordPress stops with a PHP error: the whole validation ends, wherever it was (inside {@code anyOf} too),
     * with the defined error (README).
     */
    static final class Stop extends RuntimeException {
        private static final long serialVersionUID = 1L;

        final transient SchemaError error;

        Stop(SchemaError error) {
            super(null, null, false, false);
            this.error = error;
        }
    }

    /** Where WordPress's sanitising would stop with a PHP type error: a format's string function on a list or a map. */
    private static final class PhpTypeError extends RuntimeException {
        private static final long serialVersionUID = 1L;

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
    private static JsonNode sanitize(JsonNode value, ObjectNode schema, String type) {
        JsonNode current = value;
        if (Php.isSet(schema, "anyOf")) {
            Combined match = anyOf(current, schema, "");
            if (match.error() != null) {
                return NullNode.getInstance();
            }
            current = sanitizeWithin(current, match.schema());
        }
        if (Php.isSet(schema, "oneOf")) {
            Combined match = oneOf(current, schema, "");
            if (match.error() != null) {
                return NullNode.getInstance();
            }
            current = sanitizeWithin(current, match.schema());
        }
        return switch (type) {
            case "integer" -> LongNode.valueOf(integerCast(current));
            case "number" -> DoubleNode.valueOf(Php.floatCast(current));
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
                    if (declared != null && Php.isSet(declared, key)) {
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
                yield formatted != null ? formatted : TextNode.valueOf(Php.text(current));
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
                String text = Php.text(value);
                boolean kept = text.isEmpty() || StringFormats.hexColor(StringFormats.withoutFinalNewline(text));
                yield TextNode.valueOf(kept ? text : "");
            }
            case "date-time", "email", "ip", "uuid", "text-field" ->
                TextNode.valueOf(container ? "" : TextFields.textField(Php.text(value)));
            case "textarea-field" -> TextNode.valueOf(container ? "" : TextFields.textareaField(Php.text(value)));
            case "uri" -> {
                if (container) {
                    throw new PhpTypeError();
                }
                yield TextNode.valueOf(KSES.escUrlRaw(Php.text(value)));
            }
            default -> null;
        };
    }

    /**
     * Sanitising a nested value: its schema's type is resolved as the validation resolves it; WordPress gives null
     * for a value that fits none of a list of built-in types.
     */
    private static JsonNode sanitizeWithin(JsonNode value, ObjectNode schema) {
        String type = resolveType(value, schema);
        return type == null ? NullNode.getInstance() : sanitize(value, schema, type);
    }

    /**
     * PHP 8's {@code (int)} cast of a value that passed the number checks: an integer string saturates at the 64-bit
     * limits, a float is truncated and wrapped when out of range, infinity is 0.
     */
    private static long integerCast(JsonNode value) {
        if (value.isTextual() && PhpNumeric.isCanonicalInteger(value.textValue())) {
            return Php.saturated(Php.trimmed(value.textValue()));
        }
        if (value.isTextual()) {
            return Php.floatToInt(PhpNumeric.toDouble(value.textValue()));
        }
        return Php.intCast(value);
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

    /** Equality for {@code uniqueItems}: see {@link #hasUniqueItems}. */
    static boolean sameStabilized(JsonNode a, JsonNode b) {
        if (a.isNumber() && b.isNumber()) {
            if (Php.isInt(a) && Php.isInt(b)) {
                return a.longValue() == b.longValue();
            }
            // two PHP floats serialise alike only when they are the same float; -0.0 is not 0.0
            return !Php.isInt(a)
                    && !Php.isInt(b)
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
