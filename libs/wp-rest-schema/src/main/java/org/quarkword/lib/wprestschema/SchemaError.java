package org.quarkword.lib.wprestschema;

import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.Objects;

/**
 * WordPress's answer for a value its schema refuses: the {@code WP_Error} code, its English message and its data
 * ({@code {"param": ...}} for a type error, {@code {"position": n}} or {@code {"positions": [...]}} for {@code anyOf}
 * and {@code oneOf}; null for the others). The data node is shared: callers must not change it.
 *
 * @param code the error code, such as {@code rest_invalid_type}
 * @param message the message, such as {@code p is not of type integer.}
 * @param data the error data, or null
 */
public record SchemaError(String code, String message, ObjectNode data) {

    public SchemaError {
        Objects.requireNonNull(code, "code");
        Objects.requireNonNull(message, "message");
    }
}
