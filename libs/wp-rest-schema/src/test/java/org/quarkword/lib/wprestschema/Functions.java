package org.quarkword.lib.wprestschema;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.fasterxml.jackson.databind.node.BooleanNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Optional;
import org.quarkword.testing.wporacle.OracleJson;

/** QuarkWord's answers in the oracle's shape, for both test tiers. */
final class Functions {

    /** Decodes JSON as a REST request body is decoded: big integers exact, floats as doubles. */
    static final JsonMapper JSON = OracleJson.MAPPER;

    private Functions() {}

    static JsonNode parse(String json) {
        try {
            return JSON.readTree(json);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** The answer for a case: {@code true}, or {@code {"code", "message", "data"}} ("data" left out when null). */
    static JsonNode ours(String value, String schema, String param) {
        return answer(RestSchema.validate(parse(value), parse(schema), param));
    }

    static JsonNode answer(Optional<SchemaError> result) {
        if (result.isEmpty()) {
            return BooleanNode.TRUE;
        }
        SchemaError error = result.get();
        ObjectNode out = JsonNodeFactory.instance.objectNode();
        out.put("code", error.code());
        out.put("message", error.message());
        if (error.data() != null) {
            out.set("data", error.data());
        }
        return out;
    }
}
