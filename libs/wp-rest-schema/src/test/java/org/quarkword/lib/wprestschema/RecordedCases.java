package org.quarkword.lib.wprestschema;

import com.fasterxml.jackson.databind.JsonNode;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;
import org.quarkword.testing.wporacle.OracleJson;

/** Reads the shared case file of both test tiers. */
final class RecordedCases {

    static final String RESOURCE = "/wp-parity-cases.json";

    private RecordedCases() {}

    static List<RecordedCase> load() {
        try (InputStream in = RecordedCases.class.getResourceAsStream(RESOURCE)) {
            if (in == null) {
                throw new IllegalStateException("missing test resource " + RESOURCE);
            }
            List<RecordedCase> cases = new ArrayList<>();
            for (JsonNode c : OracleJson.MAPPER.readTree(in)) {
                JsonNode input = c.get("in");
                JsonNode out = c.get("out");
                cases.add(new RecordedCase(
                        c.get("id").asText(),
                        input.get("value").asText(),
                        input.get("schema").asText(),
                        input.path("param").asText("p"),
                        out == null || out.isNull() ? null : out));
            }
            return List.copyOf(cases);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
