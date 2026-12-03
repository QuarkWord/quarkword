package org.quarkword.lib.wprestschema;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** The README example, exactly as printed there, with its answers (WordPress's, checked with php). */
class ReadmeExampleTest {

    @Test
    void usageExample() throws Exception {
        ObjectMapper json = new ObjectMapper();
        JsonNode schema = json.readTree("""
                {"type": "object", "properties": {
                    "per_page": {"type": "integer", "minimum": 1, "maximum": 100},
                    "status": {"type": "array", "items": {"type": "string", "enum": ["publish", "draft"]}}}}""");

        Optional<SchemaError> error = RestSchema.validate(json.readTree("{\"per_page\": \"0\"}"), schema, "query");
        assertThat(error.get().code()).isEqualTo("rest_out_of_bounds");
        assertThat(error.get().message())
                .isEqualTo("query[per_page] must be between 1 (inclusive) and 100 (inclusive)");

        error = RestSchema.validate(json.readTree("{\"status\": \"publish,trash\"}"), schema, "query");
        assertThat(error.get().message()).isEqualTo("query[status][1] is not one of publish and draft.");

        assertThat(RestSchema.isValid(json.readTree("\"7\""), json.readTree("{\"type\": \"integer\"}")))
                .isTrue();

        Sanitized sanitized =
                RestSchema.sanitize(json.readTree("{\"per_page\": \"20\", \"status\": \"publish,draft\"}"), schema);
        assertThat(sanitized.value().toString()).isEqualTo("{\"per_page\":20,\"status\":[\"publish\",\"draft\"]}");
        sanitized = RestSchema.sanitize(
                json.readTree("[\"1\", \"01\"]"),
                json.readTree("{\"type\": \"array\", \"items\": {\"type\": \"integer\"}, \"uniqueItems\": true}"),
                "ids");
        assertThat(sanitized.error().get().message()).isEqualTo("ids has duplicate items.");
    }
}
