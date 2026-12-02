package org.quarkword.restwp.runtime;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.quarkword.lib.wprestschema.RestSchema;
import org.quarkword.lib.wprestschema.SchemaError;
import org.quarkword.restwp.RestError;

/**
 * WordPress's check of a value against an argument's JSON schema, {@code rest_validate_value_from_schema}: delegated
 * to lib-wp-rest-schema, whose answers (valid, or the first error's code, message and data) are WordPress's, and
 * mapped to this module's {@link RestError}.
 *
 * <p>The {@code pattern} keyword is refused when a schema is registered: WordPress applies it as a regular expression
 * to request input, which this module does not run. So are {@code patternProperties}, {@code anyOf} and a
 * {@code oneOf} that is not a list of schemas each with a title, which no route of this module declares.
 */
public final class SchemaValidator {

    private static final List<String> UNSUPPORTED = List.of("pattern", "patternProperties", "anyOf");

    private static final String ONE_OF = "oneOf";

    private SchemaValidator() {}

    /**
     * Throws {@code IllegalArgumentException("unsupported schema keyword: <keyword>")} when the schema, its
     * {@code items}, its {@code properties}, its {@code additionalProperties} or its {@code oneOf} schemas (at any
     * depth) use a keyword this module does not check, or a {@code oneOf} that is not a list of titled schemas.
     */
    public static void requireSupported(ObjectNode schema) {
        for (String keyword : UNSUPPORTED) {
            if (schema.has(keyword)) {
                throw new IllegalArgumentException("unsupported schema keyword: " + keyword);
            }
        }
        if (schema.has(ONE_OF)) {
            if (!(schema.get(ONE_OF) instanceof ArrayNode schemas) || schemas.isEmpty()) {
                throw untitled();
            }
            for (JsonNode entry : schemas) {
                if (!(entry instanceof ObjectNode entrySchema)
                        || !(entrySchema.get("title") instanceof JsonNode title)
                        || !title.isTextual()) {
                    throw untitled();
                }
                requireSupported(entrySchema);
            }
        }
        if (schema.get("items") instanceof ObjectNode items) {
            requireSupported(items);
        }
        if (schema.get("properties") instanceof ObjectNode properties) {
            for (JsonNode property : properties) {
                if (property instanceof ObjectNode propertySchema) {
                    requireSupported(propertySchema);
                }
            }
        }
        if (schema.get("additionalProperties") instanceof ObjectNode additional) {
            requireSupported(additional);
        }
    }

    /**
     * {@link #requireSupported} for an item schema, whose read-only properties are left out: such a property never
     * becomes an argument (WordPress leaves read-only properties out of the arguments it derives from an item schema),
     * so its schema only describes the answer and may use any keyword.
     */
    public static void requireSupportedItem(ObjectNode itemSchema) {
        if (!(itemSchema.get("properties") instanceof ObjectNode properties)) {
            requireSupported(itemSchema);
            return;
        }
        ObjectNode writable = itemSchema.deepCopy();
        ObjectNode kept = writable.putObject("properties");
        for (Map.Entry<String, JsonNode> property : properties.properties()) {
            JsonNode readonly = property.getValue().get("readonly");
            if (!(readonly != null && readonly.isBoolean() && readonly.booleanValue())) {
                kept.set(property.getKey(), property.getValue());
            }
        }
        requireSupported(writable);
    }

    private static IllegalArgumentException untitled() {
        return new IllegalArgumentException("unsupported schema keyword: oneOf without a list of titled schemas");
    }

    /**
     * The first failure of {@code value} against {@code schema}, named after {@code param}, as WordPress's
     * {@code rest_validate_value_from_schema} answers it (lib-wp-rest-schema); empty when valid.
     */
    public static Optional<RestError> validate(JsonNode value, ObjectNode schema, String param) {
        return RestSchema.validate(value, schema, param).map(SchemaValidator::restError);
    }

    /** WordPress's {@code WP_Error} for a refused value: its code, message and data, without a status. */
    static RestError restError(SchemaError error) {
        return new RestError(error.code(), error.message(), error.data(), List.of(), List.of());
    }
}
