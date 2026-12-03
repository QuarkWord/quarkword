package org.quarkword.restwp.runtime;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.quarkword.lib.wprestschema.RestSchema;
import org.quarkword.lib.wprestschema.Sanitized;

/**
 * WordPress's sanitizing of a value by an argument's JSON schema, {@code rest_sanitize_value_from_schema}: delegated
 * to lib-wp-rest-schema, whose answers (the converted value, or WordPress's error such as
 * {@code rest_duplicate_items} or an {@code anyOf}/{@code oneOf} failure) are WordPress's.
 */
public final class SchemaSanitizer {

    private SchemaSanitizer() {}

    /**
     * WordPress's answer for {@code value}: the sanitized value, or the error; {@code param} names the value in
     * messages, as the checks do.
     */
    public static Sanitized answer(JsonNode value, ObjectNode schema, String param) {
        return RestSchema.sanitize(value, schema, param);
    }

    /**
     * {@code value} sanitized by {@code schema}, for a caller that keeps WordPress's answer as a value whatever it is
     * (an error answer, and an error WordPress leaves inside a list or a map, as WordPress's JSON of a
     * {@code WP_Error}); see {@link #answer} for the error itself.
     */
    public static JsonNode sanitize(JsonNode value, ObjectNode schema, String param) {
        return answer(value, schema, param).value();
    }
}
