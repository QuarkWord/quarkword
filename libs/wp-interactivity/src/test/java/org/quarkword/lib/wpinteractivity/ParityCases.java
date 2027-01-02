package org.quarkword.lib.wpinteractivity;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.util.RawValue;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import org.quarkword.testing.wporacle.OracleJson;

/**
 * Runs parity cases through {@code src/test/php/interactivity-driver.php}, each case in a php process of its own
 * booting the pinned release (two minutes at most), so WordPress's interactivity singleton, its router flag and the
 * root block slot start empty for every case.
 */
final class ParityCases {

    static final Path DRIVER = Path.of("src/test/php/interactivity-driver.php");
    static final Path WORK = Path.of("target/interactivity-cases");

    private ParityCases() {}

    /** WordPress's answer to each case (the driver's JSON object), by case id, in case order. */
    static Map<String, JsonNode> run(List<ObjectNode> cases) throws IOException, InterruptedException {
        Path tree = ReleaseTree.ensure();
        Files.createDirectories(WORK);
        Map<String, JsonNode> answers = new LinkedHashMap<>();
        int n = 0;
        for (ObjectNode c : cases) {
            String id = c.path("id").asText();
            if (id.isEmpty() || answers.containsKey(id)) {
                throw new IllegalArgumentException("case id missing or used twice: " + id);
            }
            n++;
            Path input = WORK.resolve("case-" + n + ".json").toAbsolutePath();
            Path log = WORK.resolve("case-" + n + ".log").toAbsolutePath();
            Path answer = WORK.resolve("case-" + n + ".out.json").toAbsolutePath();
            Files.writeString(input, OracleJson.MAPPER.writeValueAsString(forPhp(c)), StandardCharsets.UTF_8);
            Process process = new ProcessBuilder(
                            System.getProperty("wp.php", "php"),
                            "-d",
                            "memory_limit=2G",
                            DRIVER.toAbsolutePath().toString(),
                            tree.toString(),
                            input.toString())
                    .redirectOutput(answer.toFile())
                    .redirectError(log.toFile())
                    .start();
            if (!process.waitFor(2, TimeUnit.MINUTES)) {
                process.destroyForcibly();
                throw new IOException("php timed out on " + id + "; see " + log);
            }
            if (process.exitValue() != 0) {
                throw new IOException("php exited with " + process.exitValue() + " on " + id + "; see " + log);
            }
            answers.put(id, OracleJson.MAPPER.readTree(answer.toFile()));
        }
        return answers;
    }

    /**
     * The case as the driver reads it: an infinite number, which JSON cannot write, as {@code 1e400} or
     * {@code -1e400}, which PHP's {@code json_decode} reads as an infinity (a harness rule).
     */
    static JsonNode forPhp(JsonNode value) {
        if (value.isNumber() && !value.isIntegralNumber() && Double.isInfinite(value.doubleValue())) {
            return JsonNodeFactory.instance.rawValueNode(new RawValue(value.doubleValue() > 0 ? "1e400" : "-1e400"));
        }
        if (value.isArray()) {
            ArrayNode out = JsonNodeFactory.instance.arrayNode();
            value.forEach(v -> out.add(forPhp(v)));
            return out;
        }
        if (value.isObject()) {
            ObjectNode out = JsonNodeFactory.instance.objectNode();
            value.properties().forEach(e -> out.set(e.getKey(), forPhp(e.getValue())));
            return out;
        }
        return value;
    }
}
