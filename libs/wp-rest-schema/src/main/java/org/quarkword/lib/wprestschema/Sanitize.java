package org.quarkword.lib.wprestschema;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.BooleanNode;
import com.fasterxml.jackson.databind.node.DoubleNode;
import com.fasterxml.jackson.databind.node.IntNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.LongNode;
import com.fasterxml.jackson.databind.node.NullNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.node.POJONode;
import com.fasterxml.jackson.databind.node.TextNode;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.quarkword.lib.wpkses.Kses;
import org.quarkword.lib.wpkses.TextFields;

/**
 * WordPress's {@code rest_sanitize_value_from_schema}, in WordPress's order: {@code anyOf}, then {@code oneOf} (the
 * matching sub-schema sanitizes the value first, and gives the parent its type when the parent has none; no match is
 * the error), then the type: a list of types takes the first one the value fits (none: null; only names that are not
 * built in: the value is kept); {@code array} re-indexes the items (a scalar is split as a list, anything else is
 * empty), sanitizes each by a non-empty {@code items} and fails on duplicates under {@code uniqueItems};
 * {@code object} sanitizes each declared property and each other one by an {@code additionalProperties} schema, and
 * drops the others under {@code additionalProperties: false}; {@code null}, {@code integer}, {@code number} and
 * {@code boolean} cast as PHP casts. For a string, a missing type or one that is not built in, the format sanitizes
 * the value ({@code hex-color}, the text formats, {@code uri}); then a string is PHP's string cast and anything else
 * is kept.
 *
 * <p>An error WordPress returns from a nested call stays in the value, as a {@code WP_Error} object does in WordPress:
 * the casts then treat it as PHP treats an object, and the answer writes it as WordPress's JSON encoder does.
 */
final class Sanitize {

    private static final JsonNodeFactory NODES = JsonNodeFactory.instance;

    private static final Kses KSES = Kses.wordPress();

    /** A type that is missing, not a string, or not one of the seven built-in names. */
    private static final String OTHER = "";

    /** A type list's entry that is not a string: never a built-in name. */
    private static final String NOT_A_NAME = "\u0000";

    private Sanitize() {}

    /** WordPress's {@code WP_Error} object while the sanitizing carries it on as a value. */
    static final class ErrorValue extends POJONode {
        private static final long serialVersionUID = 1L;

        final transient SchemaError error;

        ErrorValue(SchemaError error) {
            super(error.code());
            this.error = error;
        }
    }

    /**
     * Where WordPress's sanitizing itself stops with a PHP error (a string where a schema belongs, the colour or URL
     * sanitizer given a list or a map, an error object cast to a string), with the defined error (README).
     */
    static final class Fatal extends RuntimeException {
        private static final long serialVersionUID = 1L;

        final transient SchemaError error;

        Fatal(SchemaError error) {
            super(null, null, false, false);
            this.error = error;
        }
    }

    /** The public answer: the value with its nested errors encoded, or the error WordPress returns. */
    static Sanitized answer(JsonNode value, JsonNode schema, String param) {
        JsonNode result;
        try {
            result = node(value, schema, param);
        } catch (Fatal fatal) {
            return error(fatal.error);
        } catch (RestSchema.Stop stop) {
            return error(stop.error);
        }
        if (result instanceof ErrorValue error) {
            return error(error.error);
        }
        return new Sanitized(encoded(result), Optional.empty());
    }

    private static Sanitized error(SchemaError error) {
        return new Sanitized(wpErrorJson(error), Optional.of(error));
    }

    /**
     * The sanitized value, an {@link ErrorValue} where WordPress returns an error.
     *
     * @throws Fatal where WordPress's sanitizing stops with a PHP error
     * @throws RestSchema.Stop where the validation of an {@code anyOf} or {@code oneOf} sub-schema stops
     */
    static JsonNode node(JsonNode value, JsonNode schema, String param) {
        if (!(schema instanceof ObjectNode definition)) {
            if (schema.isTextual()) {
                // PHP cannot read a keyword of a string
                throw new Fatal(Errors.invalidSchema(param));
            }
            return value;
        }
        ObjectNode args = definition;
        JsonNode current = value;
        if (Php.isSet(args, "anyOf")) {
            RestSchema.Combined match = RestSchema.anyOf(current, args, param);
            if (match.error() != null) {
                return new ErrorValue(match.error());
            }
            args = RestSchema.withTypeOf(args, match.schema());
            current = node(current, match.schema(), param);
        }
        if (Php.isSet(args, "oneOf")) {
            RestSchema.Combined match = RestSchema.oneOf(current, args, param);
            if (match.error() != null) {
                return new ErrorValue(match.error());
            }
            args = RestSchema.withTypeOf(args, match.schema());
            current = node(current, match.schema(), param);
        }
        String type = type(current, args.get("type"), param);
        if (type == null) {
            return NullNode.getInstance();
        }
        switch (type) {
            case "array":
                return array(current, args, param);
            case "object":
                return object(current, args, param);
            case "null":
                return NullNode.getInstance();
            case "integer":
                return integer(current instanceof ErrorValue ? 1 : Php.intCast(current));
            case "number":
                return DoubleNode.valueOf(current instanceof ErrorValue ? 1 : Php.floatCast(current));
            case "boolean":
                return BooleanNode.valueOf(current instanceof ErrorValue || toBoolean(current));
            default:
                break;
        }
        JsonNode formatted = format(current, args.get("format"), param);
        if (formatted != null) {
            return formatted;
        }
        if (type.equals("string")) {
            if (current instanceof ErrorValue) {
                throw new Fatal(Errors.invalidType(param, "string"));
            }
            return TextNode.valueOf(Php.text(current));
        }
        return current;
    }

    /**
     * The type to sanitize as: a built-in name, {@link #OTHER}, or null for a list of built-in names the value fits
     * none of. A list (or a map, which PHP also holds as an array) takes the first entry the value fits.
     */
    private static String type(JsonNode value, JsonNode type, String param) {
        if (type == null || type.isNull()) {
            return OTHER;
        }
        if (type.isContainerNode()) {
            List<String> names = new ArrayList<>();
            for (JsonNode entry : type) {
                if (entry.isContainerNode()) {
                    // WordPress stops with a PHP error on a list or a map inside a type list
                    throw new Fatal(Errors.invalidSchema(param));
                }
                names.add(entry.isTextual() ? entry.textValue() : NOT_A_NAME);
            }
            String best = RestSchema.bestType(value, names);
            return best == null ? null : RestSchema.BUILT_IN.contains(best) ? best : OTHER;
        }
        return type.isTextual() && RestSchema.BUILT_IN.contains(type.textValue()) ? type.textValue() : OTHER;
    }

    private static JsonNode array(JsonNode value, ObjectNode args, String param) {
        ArrayNode list = NODES.arrayNode();
        List<JsonNode> items = value instanceof ErrorValue ? List.of() : RestSchema.arrayItems(value);
        JsonNode each = args.get("items");
        boolean sanitizeItems = Php.isTruthy(each);
        for (int i = 0; i < items.size(); i++) {
            list.add(sanitizeItems ? node(items.get(i), each, param + "[" + i + "]") : items.get(i));
        }
        if (Php.isTruthy(args.get("uniqueItems"))) {
            List<JsonNode> sanitized = new ArrayList<>(list.size());
            list.forEach(sanitized::add);
            if (!RestSchema.hasUniqueItems(sanitized)) {
                return new ErrorValue(Errors.plain("rest_duplicate_items", param + " has duplicate items."));
            }
        }
        return list;
    }

    private static JsonNode object(JsonNode value, ObjectNode args, String param) {
        ObjectNode result = NODES.objectNode();
        if (!value.isContainerNode()) {
            // the empty string, any other scalar and an error object all give an empty array
            return result;
        }
        ObjectNode object = RestSchema.asObject(value);
        ObjectNode declared =
                args.get("properties") instanceof JsonNode d && d.isContainerNode() ? RestSchema.asObject(d) : null;
        boolean hasPatterns = args.get("patternProperties") instanceof ObjectNode patterns && !patterns.isEmpty();
        JsonNode additional = args.get("additionalProperties");
        for (Map.Entry<String, JsonNode> property : object.properties()) {
            String key = property.getKey();
            String name = param + "[" + key + "]";
            if (declared != null && Php.isSet(declared, key)) {
                result.set(key, node(property.getValue(), declared.get(key), name));
            } else if (hasPatterns || additional == null || additional.isNull()) {
                // patterns are not evaluated (README): the property is kept as it is
                result.set(key, property.getValue());
            } else if (additional.isBoolean() && !additional.booleanValue()) {
                continue;
            } else if (additional.isContainerNode()) {
                result.set(key, node(property.getValue(), additional, name));
            } else {
                result.set(key, property.getValue());
            }
        }
        return result;
    }

    private static JsonNode integer(long value) {
        return value == (int) value ? IntNode.valueOf((int) value) : LongNode.valueOf(value);
    }

    /** {@code rest_sanitize_boolean}: the strings {@code false} and {@code 0} in any case are false, else PHP's cast. */
    private static boolean toBoolean(JsonNode value) {
        if (value.isBoolean()) {
            return value.booleanValue();
        }
        if (value.isNumber()) {
            return value.doubleValue() != 0;
        }
        if (value.isTextual()) {
            String text = RestSchema.asciiLower(value.textValue());
            return !(text.equals("false") || text.equals("0") || text.isEmpty());
        }
        return !value.isNull() && !value.isEmpty();
    }

    /**
     * The format's sanitizing ({@code sanitize_hex_color}, {@code sanitize_text_field},
     * {@code sanitize_textarea_field}, {@code sanitize_url}), or null when the format has none ({@code true} is
     * {@code hex-color}, see {@link RestSchema#formatName}).
     *
     * @throws Fatal for a list, a map or an error object given to the colour or the URL sanitizer
     */
    private static JsonNode format(JsonNode value, JsonNode format, String param) {
        String name = RestSchema.formatName(format);
        if (name == null) {
            return null;
        }
        boolean notScalar = value.isContainerNode() || value instanceof ErrorValue;
        return switch (name) {
            case "hex-color" -> {
                if (notScalar) {
                    throw new Fatal(Errors.invalidType(param, "string"));
                }
                String text = Php.text(value);
                boolean kept = text.isEmpty() || StringFormats.hexColor(StringFormats.withoutFinalNewline(text));
                yield TextNode.valueOf(kept ? text : "");
            }
            case "date-time", "email", "ip", "uuid", "text-field" ->
                TextNode.valueOf(notScalar ? "" : TextFields.textField(Php.text(value)));
            case "textarea-field" -> TextNode.valueOf(notScalar ? "" : TextFields.textareaField(Php.text(value)));
            case "uri" -> {
                if (notScalar) {
                    throw new Fatal(Errors.invalidType(param, "string"));
                }
                yield TextNode.valueOf(KSES.escUrlRaw(Php.text(value)));
            }
            default -> null;
        };
    }

    /** The value with every error object in it written as WordPress's JSON encoder writes a {@code WP_Error}. */
    private static JsonNode encoded(JsonNode value) {
        if (value instanceof ArrayNode list) {
            for (int i = 0; i < list.size(); i++) {
                JsonNode item = list.get(i);
                if (item instanceof ErrorValue error) {
                    list.set(i, wpErrorJson(error.error));
                } else if (item.isContainerNode()) {
                    encoded(item);
                }
            }
        } else if (value instanceof ObjectNode object) {
            for (Map.Entry<String, JsonNode> entry : object.properties()) {
                if (entry.getValue() instanceof ErrorValue error) {
                    entry.setValue(wpErrorJson(error.error));
                } else if (entry.getValue().isContainerNode()) {
                    encoded(entry.getValue());
                }
            }
        }
        return value;
    }

    /** A {@code WP_Error} as {@code json_encode} writes it: its public {@code errors} and {@code error_data}. */
    static ObjectNode wpErrorJson(SchemaError error) {
        ObjectNode json = NODES.objectNode();
        json.putObject("errors").putArray(error.code()).add(error.message());
        if (error.data() != null && !error.data().isEmpty()) {
            json.putObject("error_data").set(error.code(), error.data());
        } else {
            json.putArray("error_data");
        }
        return json;
    }
}
