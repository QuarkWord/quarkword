package org.quarkword.lib.wprestschema;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.ArrayList;
import java.util.List;

/** WordPress's English error codes, messages and data for the validator's failures. */
final class Errors {

    private static final JsonNodeFactory NODES = JsonNodeFactory.instance;

    private Errors() {}

    static SchemaError plain(String code, String message) {
        return new SchemaError(code, message, null);
    }

    /**
     * A schema WordPress's validator stops on with a PHP error (a string where a schema belongs, a list inside a type
     * list): QuarkWord refuses the value (README).
     */
    static SchemaError invalidSchema(String param) {
        return plain("rest_invalid_schema", param + " cannot be validated: its schema is not valid.");
    }

    static SchemaError invalidType(String param, String type) {
        ObjectNode data = NODES.objectNode();
        data.put("param", param);
        return new SchemaError("rest_invalid_type", param + " is not of type " + type + ".", data);
    }

    static SchemaError notMultiple(String param, JsonNode multipleOf) {
        return plain("rest_invalid_multiple", param + " must be a multiple of " + Php.text(multipleOf) + ".");
    }

    static SchemaError between(
            String param, JsonNode minimum, boolean exclusiveMinimum, JsonNode maximum, boolean exclusiveMaximum) {
        return plain(
                "rest_out_of_bounds",
                param + " must be between " + Php.intCast(minimum) + " ("
                        + (exclusiveMinimum ? "exclusive" : "inclusive") + ") and " + Php.intCast(maximum) + " ("
                        + (exclusiveMaximum ? "exclusive" : "inclusive") + ")");
    }

    static SchemaError below(String param, JsonNode minimum, boolean exclusive) {
        return plain(
                "rest_out_of_bounds",
                param + " must be greater than " + (exclusive ? "" : "or equal to ") + Php.intCast(minimum));
    }

    static SchemaError above(String param, JsonNode maximum, boolean exclusive) {
        return plain(
                "rest_out_of_bounds",
                param + " must be less than " + (exclusive ? "" : "or equal to ") + Php.intCast(maximum));
    }

    /**
     * A count bound's failure: {@code <param> <phrase> <n> <unit>}, the bound printed by {@code number_format_i18n}
     * and the unit chosen by {@code _n}, then {@code end}. A bound PHP cannot format (an array, a string that is not
     * numeric) stops WordPress with a type error: the validation ends with the bound printed as its integer (README).
     */
    static SchemaError counted(
            String code, String param, String phrase, JsonNode bound, String one, String many, String end) {
        Double number = Php.toFloatParameter(bound);
        String printed = number == null ? Long.toString(Php.intCast(bound)) : Php.numberFormat(number);
        String unit = Php.intCast(bound) == 1 ? one : many;
        SchemaError error = plain(code, param + " " + phrase + " " + printed + " " + unit + end);
        if (number == null) {
            throw new RestSchema.Stop(error);
        }
        return error;
    }

    /**
     * The enum failure: {@code <param> is not <value>.} for a one-value enum, else {@code <param> is not one of
     * <list>.} (without the full stop for an empty list, as WordPress's list placeholder takes it). A value is
     * printed as PHP's string cast, null and arrays as their JSON (the empty string when PHP cannot encode it).
     */
    static SchemaError notInEnum(String param, JsonNode allowed) {
        List<String> printed = new ArrayList<>();
        if (allowed.isContainerNode()) {
            for (JsonNode option : allowed) {
                if (option.isNull() || option.isContainerNode()) {
                    String json = Php.json(option);
                    printed.add(json == null ? "" : json);
                } else {
                    printed.add(Php.text(option));
                }
            }
        }
        if (printed.size() == 1) {
            return plain("rest_not_in_enum", param + " is not " + printed.get(0) + ".");
        }
        return plain(
                "rest_not_in_enum", param + " is not one of " + Php.list(printed) + (printed.isEmpty() ? "" : "."));
    }

    static SchemaError format(String format, String param) {
        return switch (format) {
            case "hex-color" -> plain("rest_invalid_hex_color", "Invalid hex color.");
            case "date-time" -> plain("rest_invalid_date", "Invalid date.");
            case "email" -> plain("rest_invalid_email", "Invalid email address.");
            case "ip" -> plain("rest_invalid_ip", param + " is not a valid IP address.");
            case "uuid" -> plain("rest_invalid_uuid", param + " is not a valid UUID.");
            default -> throw new IllegalArgumentException(format);
        };
    }

    /**
     * {@code rest_format_combining_operation_error}: one sub-schema's failure as the reason, named by the sub-schema's
     * title when it has one, with its position as data.
     */
    static SchemaError combined(String param, SchemaError reason, JsonNode schemaTitle, JsonNode position) {
        ObjectNode data = NODES.objectNode();
        data.set("position", position);
        String message = schemaTitle != null
                ? param + " is not a valid " + Php.text(schemaTitle) + ". Reason: " + reason.message()
                : param + " does not match the expected format. Reason: " + reason.message();
        return new SchemaError("rest_no_matching_schema", message, data);
    }

    /** No sub-schema matched: their titles when every one has one, else a message without titles. */
    static SchemaError noMatchingSchema(String param, List<String> titles) {
        if (titles != null) {
            return plain(
                    "rest_no_matching_schema",
                    param + " is not a valid " + Php.list(titles) + (titles.isEmpty() ? "" : "."));
        }
        return plain("rest_no_matching_schema", param + " does not match any of the expected formats.");
    }

    /** Several oneOf sub-schemas matched: their titles when every one has one, and their positions as data. */
    static SchemaError multipleMatches(String param, List<String> titles, List<JsonNode> positions) {
        ObjectNode data = NODES.objectNode();
        ArrayNode list = data.putArray("positions");
        positions.forEach(list::add);
        String message = titles != null
                ? param + " matches " + Php.list(titles) + ", but should match only one."
                : param + " matches more than one of the expected formats.";
        return new SchemaError("rest_one_of_multiple_matches", message, data);
    }
}
