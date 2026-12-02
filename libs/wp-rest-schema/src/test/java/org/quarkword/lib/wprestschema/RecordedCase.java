package org.quarkword.lib.wprestschema;

import com.fasterxml.jackson.databind.JsonNode;

/**
 * One entry of {@code wp-parity-cases.json}: a value and a schema as JSON texts (decoded as WordPress decodes a JSON
 * request body; the texts keep numbers such as {@code 1e400} that a JSON tree cannot carry to php), the param name,
 * and WordPress's answer ({@code null} until recorded): {@code true}, the error as {@code {"code", "message",
 * "data"}}, or {@code {"fatal": ...}} where WordPress stops with a PHP error.
 */
record RecordedCase(String id, String value, String schema, String param, JsonNode out) {

    boolean fatal() {
        return out != null && out.has("fatal");
    }
}
