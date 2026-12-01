package org.quarkword.blocksrender.runtime;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import org.quarkword.testing.wporacle.OracleJson;

/**
 * E3 Task 11's parity cases for the states support, answered by WordPress live: the php probes of
 * {@code /supports-cases/states-probes.jsonl} (renders on Twenty Twenty-Five, with the duotone probe types where a
 * case renders one, and the {@code wp_build_state_selector} and {@code wp_normalize_state_preset_vars} calls), and the
 * breakpoint renders on theme {@code viewport} (600px and 1024px).
 */
final class StatesCases {

    static final String RESOURCE = "/supports-cases/states-probes.jsonl";

    private StatesCases() {}

    static List<RecordedRenderCase> load() {
        List<RecordedRenderCase> cases = new ArrayList<>();
        for (JsonNode row : rows()) {
            String id = "e3t11-" + row.path("id").asText();
            ObjectNode input = OracleJson.MAPPER.createObjectNode();
            if (row.has("markup")) {
                input.put("markup", row.path("markup").asText());
                if (row.path("markup").asText().contains("wp:qw/duo")) {
                    input.put("duotoneProbes", true);
                }
                cases.add(new RecordedRenderCase(
                        id,
                        id,
                        ReaderCases.RENDER,
                        input,
                        null,
                        true,
                        row.path("theme").asText()));
            } else {
                input.put("fn", row.path("fn").asText());
                input.set("args", row.path("args"));
                cases.add(new RecordedRenderCase(
                        id,
                        "e3t11-calls",
                        ReaderCases.CALL,
                        input,
                        null,
                        true,
                        row.path("theme").asText()));
            }
        }
        String p = "<p>a</p><!-- /wp:paragraph -->";
        String button =
                "<div class=\"wp-block-button\"><a class=\"wp-block-button__link wp-element-button\">Go</a></div>"
                        + "<!-- /wp:button -->";
        viewport(
                cases,
                "v1",
                "<!-- wp:paragraph {\"style\":{\"@mobile\":{\"color\":{\"text\":\"m\"}},\"@tablet\":{\"color\":"
                        + "{\"text\":\"t\"}}}} -->" + p);
        viewport(
                cases,
                "v2",
                "<!-- wp:button {\"style\":{\"@tablet\":{\":hover\":{\"color\":{\"background\":\"red\"}},"
                        + "\"border\":{\"width\":\"1px\"}},\":focus\":{\"spacing\":{\"padding\":\"var:preset|spacing|30\"}}}} -->"
                        + button);
        viewport(
                cases,
                "v3",
                "<!-- wp:group {\"style\":{\"@desktop\":{\"color\":{\"text\":\"d\"}},\"@mobile\":{\"elements\":"
                        + "{\"h2\":{\"color\":{\"text\":\"h\"}}}}}} --><div class=\"wp-block-group\"><!-- wp:paragraph {\"style\":"
                        + "{\"@mobile\":{\"color\":{\"text\":\"m\"}}}} -->" + p + "</div><!-- /wp:group -->");
        return cases;
    }

    /** The rows of {@link #RESOURCE}. */
    static List<JsonNode> rows() {
        List<JsonNode> rows = new ArrayList<>();
        try (InputStream in = StatesCases.class.getResourceAsStream(RESOURCE);
                BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                if (!line.isBlank()) {
                    rows.add(OracleJson.MAPPER.readTree(line));
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return rows;
    }

    private static void viewport(List<RecordedRenderCase> cases, String id, String markup) {
        ObjectNode input = OracleJson.MAPPER.createObjectNode();
        input.put("markup", markup);
        cases.add(new RecordedRenderCase(
                "e3t11-" + id, "e3t11-" + id, ReaderCases.RENDER, input, null, true, "viewport"));
    }
}
