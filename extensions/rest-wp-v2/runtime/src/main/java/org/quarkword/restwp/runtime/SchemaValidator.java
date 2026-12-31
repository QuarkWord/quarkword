package org.quarkword.restwp.runtime;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.quarkword.lib.wprestschema.RestSchema;
import org.quarkword.lib.wprestschema.SchemaError;
import org.quarkword.restwp.Arg;
import org.quarkword.restwp.RestError;

/**
 * WordPress's check of a value against an argument's JSON schema, {@code rest_validate_value_from_schema}: delegated
 * to lib-wp-rest-schema, whose answers (valid, or the first error's code, message and data) are WordPress's, and
 * mapped to this module's {@link RestError}.
 *
 * <p>The keywords {@code pattern} and {@code patternProperties} are refused when a schema is registered: WordPress
 * applies them as regular expressions to request input, which this module does not run (lib-wp-rest-schema's D1).
 * Every other keyword is registered as WordPress registers it, {@code anyOf} and {@code oneOf} included. An argument
 * with a check of its own may use them: that check takes the place of its schema's when the argument is checked, so
 * the schema only describes it (in the index and the OPTIONS answer); the controller's check applies the expression.
 * So may the item schema's property of the same name.
 */
public final class SchemaValidator {

    private static final List<String> UNSUPPORTED = List.of("pattern", "patternProperties");

    private SchemaValidator() {}

    /**
     * Throws {@code IllegalArgumentException("unsupported schema keyword: <keyword>")} when the schema, its
     * {@code items}, its {@code properties}, its {@code additionalProperties} or its {@code anyOf} and {@code oneOf}
     * schemas (at any depth) use a keyword this module does not check.
     */
    public static void requireSupported(ObjectNode schema) {
        for (String keyword : UNSUPPORTED) {
            if (schema.has(keyword)) {
                throw new IllegalArgumentException("unsupported schema keyword: " + keyword);
            }
        }
        for (String combining : List.of("anyOf", "oneOf")) {
            if (schema.get(combining) instanceof JsonNode schemas && schemas.isContainerNode()) {
                for (JsonNode entry : schemas) {
                    if (entry instanceof ObjectNode entrySchema) {
                        requireSupported(entrySchema);
                    }
                }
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
     * {@link #requireSupported} for an argument's schema, unless the argument has a check of its own, which takes the
     * place of its schema's.
     */
    public static void requireSupported(Arg arg) {
        if (arg.validate().isEmpty()) {
            requireSupported(arg.schema());
        }
    }

    /**
     * {@link #requireSupported} for an item schema, whose read-only properties are left out: such a property never
     * becomes an argument (WordPress leaves read-only properties out of the arguments it derives from an item schema),
     * so its schema only describes the answer and may use any keyword.
     */
    public static void requireSupportedItem(ObjectNode itemSchema) {
        requireSupportedItem(itemSchema, Set.of());
    }

    /**
     * {@link #requireSupportedItem(ObjectNode)}, leaving out as well the properties named in {@code ownChecks}: the
     * route's arguments of those names check themselves, so the properties only describe them.
     */
    public static void requireSupportedItem(ObjectNode itemSchema, Set<String> ownChecks) {
        if (!(itemSchema.get("properties") instanceof ObjectNode properties)) {
            requireSupported(itemSchema);
            return;
        }
        ObjectNode writable = itemSchema.deepCopy();
        ObjectNode kept = writable.putObject("properties");
        for (Map.Entry<String, JsonNode> property : properties.properties()) {
            JsonNode readonly = property.getValue().get("readonly");
            if (!(readonly != null && readonly.isBoolean() && readonly.booleanValue())
                    && !ownChecks.contains(property.getKey())) {
                kept.set(property.getKey(), property.getValue());
            }
        }
        requireSupported(writable);
    }

    /**
     * The first failure of {@code value} against {@code schema}, named after {@code param}, as WordPress's
     * {@code rest_validate_value_from_schema} answers it (lib-wp-rest-schema); empty when valid.
     */
    public static Optional<RestError> validate(JsonNode value, ObjectNode schema, String param) {
        return RestSchema.validate(value, schema, param).map(SchemaValidator::restError);
    }

    /** WordPress's {@code WP_Error} for a refused value: its code, message and data, without a status. */
    public static RestError restError(SchemaError error) {
        return new RestError(error.code(), error.message(), error.data(), List.of(), List.of());
    }
}
