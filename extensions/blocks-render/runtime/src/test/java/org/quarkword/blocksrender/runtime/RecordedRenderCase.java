package org.quarkword.blocksrender.runtime;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;
import org.quarkword.testing.wporacle.OracleJson;

/**
 * One entry of {@code render-parity-cases.json}: the request group the driver runs it in (one forked WordPress
 * "request" per group), the function, its JSON input and WordPress's recorded output ({@code null} until
 * recorded). {@code oracle} false marks a case that cannot be sent to php. {@code theme} is the theme the oracle
 * process boots for the case (the optional {@code "theme"} field, by default the harness's {@code qwclassic}); the
 * parity test starts one php process per theme.
 */
record RecordedRenderCase(
        String id, String request, String fn, ObjectNode in, JsonNode out, boolean oracle, String theme) {

    static final String RESOURCE = "/render-parity-cases.json";

    /** The driver's default theme. */
    static final String DEFAULT_THEME = "qwclassic";

    RecordedRenderCase(String id, String request, String fn, ObjectNode in, JsonNode out, boolean oracle) {
        this(id, request, fn, in, out, oracle, DEFAULT_THEME);
    }

    static List<RecordedRenderCase> load() {
        try (InputStream stream = RecordedRenderCase.class.getResourceAsStream(RESOURCE)) {
            if (stream == null) {
                throw new IllegalStateException("missing test resource " + RESOURCE);
            }
            List<RecordedRenderCase> cases = new ArrayList<>();
            for (JsonNode c : OracleJson.MAPPER.readTree(stream)) {
                JsonNode in = c.get("in");
                JsonNode out = c.get("out");
                cases.add(new RecordedRenderCase(
                        c.get("id").asText(),
                        c.get("request").asText(),
                        c.get("fn").asText(),
                        in instanceof ObjectNode o ? o : OracleJson.MAPPER.createObjectNode(),
                        out == null || out.isNull() ? null : out,
                        c.path("oracle").asBoolean(true),
                        c.path("theme").asText(DEFAULT_THEME)));
            }
            return List.copyOf(cases);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
