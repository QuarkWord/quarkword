package org.quarkword.lib.wprestschema;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.Objects;
import java.util.Optional;

/**
 * WordPress's answer of {@code rest_sanitize_value_from_schema}: the sanitized value, or the {@code WP_Error} it
 * returns instead.
 *
 * @param value the sanitized value; for an error answer, the error as WordPress's JSON encoder writes a
 *     {@code WP_Error} ({@code {"errors": {code: [message]}, "error_data": {code: data}}}, {@code []} without data), as
 *     a WordPress caller that keeps the answer as a value would print it. An error WordPress leaves inside a list or
 *     a map (a nested {@code uniqueItems} failure) is written the same way in its place.
 * @param error the error when WordPress answers one ({@code rest_duplicate_items}, the {@code anyOf} and
 *     {@code oneOf} failures), else empty
 */
public record Sanitized(JsonNode value, Optional<SchemaError> error) {

    public Sanitized {
        Objects.requireNonNull(value, "value");
        Objects.requireNonNull(error, "error");
    }

    /** Whether WordPress answers an error. */
    public boolean isError() {
        return error.isPresent();
    }
}
