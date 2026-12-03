package org.quarkword.lib.wprestschema;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.BooleanNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Optional;
import org.quarkword.lib.phpserialize.PhpFloat;
import org.quarkword.lib.phpserialize.PhpSerialize;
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

    /**
     * The sanitizing answer for a case in the sanitize driver's shape: {@code {"value": [lines]}}, or
     * {@code {"error": [code, message], "data": [lines]}}, the lines describing the PHP value the JSON decodes to.
     */
    static JsonNode oursSanitized(String value, String schema, String param) {
        Sanitized result = RestSchema.sanitize(parse(value), parse(schema), param);
        ObjectNode out = JsonNodeFactory.instance.objectNode();
        if (result.error().isEmpty()) {
            flat(result.value(), 0, "-", out.putArray("value"));
            return out;
        }
        SchemaError error = result.error().get();
        out.putArray("error").add(error.code()).add(error.message());
        ArrayNode data = out.putArray("data");
        if (error.data() != null) {
            flat(error.data(), 0, "-", data);
        }
        return out;
    }

    /** The lines of the sanitize driver for the PHP value a decoded JSON value is. */
    static void flat(JsonNode value, int depth, String key, ArrayNode out) {
        String prefix = depth + " " + key + " ";
        if (value.isNull()) {
            out.add(prefix + "null");
        } else if (value.isBoolean()) {
            out.add(prefix + value.booleanValue());
        } else if (value.isIntegralNumber() && value.canConvertToLong()) {
            out.add(prefix + "int:" + value.longValue());
        } else if (value.isNumber()) {
            String serialized =
                    new String(PhpSerialize.serialize(new PhpFloat(value.doubleValue())), StandardCharsets.US_ASCII);
            out.add(prefix + "float:" + serialized.substring(2, serialized.length() - 1));
        } else if (value.isTextual()) {
            out.add(prefix + "string:" + value.textValue());
        } else if (value.isContainerNode()) {
            out.add(prefix + "array:" + value.size());
            if (value.isArray()) {
                for (int i = 0; i < value.size(); i++) {
                    flat(value.get(i), depth + 1, "i:" + i, out);
                }
            } else {
                for (Map.Entry<String, JsonNode> entry : value.properties()) {
                    String name = entry.getKey();
                    flat(entry.getValue(), depth + 1, (PhpNumeric.isIntegerKey(name) ? "i:" : "s:") + name, out);
                }
            }
        } else {
            out.add(prefix + "object:" + value.getClass().getSimpleName());
        }
    }
}
