package org.quarkword.globalstyles.runtime;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.TimeUnit;
import org.quarkword.testing.wporacle.OracleJson;

/**
 * Runs sessions through {@code src/test/php/global-styles-driver.php}: each session is one php process booting the
 * pinned release on the session's theme (two minutes at most) and answering its cases in order.
 */
final class ParitySessions {

    static final Path DRIVER = Path.of("src/test/php/global-styles-driver.php");
    static final Path WORK = Path.of("target/global-styles-sessions");
    private static final JsonNodeFactory NODES = JsonNodeFactory.instance;

    private static int runs;

    private ParitySessions() {}

    /**
     * What the php process is booted with: the theme and its template, the theme supports it declares (null: none
     * added), the content of the user's global styles post (null: no post) and the block styles its code declares
     * ({@code {block: [names]}}; null: none).
     */
    record Session(
            String id, String theme, String template, ObjectNode supports, String userContent, ObjectNode blockStyles) {

        Session {
            Objects.requireNonNull(id, "id");
            Objects.requireNonNull(theme, "theme");
            template = template == null ? theme : template;
        }

        /** A session whose theme's code declares no block style. */
        Session(String id, String theme, String template, ObjectNode supports, String userContent) {
            this(id, theme, template, supports, userContent, null);
        }

        ObjectNode toJson() {
            ObjectNode out = NODES.objectNode();
            out.put("theme", theme);
            out.put("template", template);
            out.set("supports", supports == null ? NODES.nullNode() : supports.deepCopy());
            out.put("userContent", userContent);
            if (blockStyles != null) {
                out.set("blockStyles", blockStyles.deepCopy());
            }
            return out;
        }
    }

    /** One call of a driver function: {@code in} holds its arguments, {@code fn} among them. */
    record Case(String id, ObjectNode in) {

        static Case of(String id, String fn) {
            return new Case(id, NODES.objectNode().put("fn", fn));
        }
    }

    /** WordPress's answers to one session: by case id, with the notices raised while computing each. */
    record Answers(Map<String, JsonNode> values, Map<String, List<String>> notices) {

        JsonNode value(String id) throws IOException {
            JsonNode value = values.get(id);
            if (value == null) {
                throw new IOException("php gave no answer for " + id);
            }
            return value;
        }
    }

    /** Runs the session's cases in one php process. */
    static synchronized Answers run(Session session, List<Case> cases) throws IOException, InterruptedException {
        ObjectNode request = session.toJson();
        ArrayNode list = request.putArray("cases");
        for (Case c : cases) {
            ObjectNode entry = c.in().deepCopy();
            entry.put("id", c.id());
            list.add(entry);
        }
        JsonNode out = runPhp(request);
        Map<String, JsonNode> values = new LinkedHashMap<>();
        out.path("results").properties().forEach(e -> values.put(e.getKey(), e.getValue()));
        Map<String, List<String>> notices = new LinkedHashMap<>();
        out.path("notices").properties().forEach(e -> {
            List<String> texts = new ArrayList<>();
            e.getValue().forEach(t -> texts.add(t.asText()));
            notices.put(e.getKey(), texts);
        });
        return new Answers(values, notices);
    }

    private static JsonNode runPhp(ObjectNode request) throws IOException, InterruptedException {
        Path tree = ReleaseTree.ensure();
        Files.createDirectories(WORK);
        int n = ++runs;
        Path session = WORK.resolve("session-" + n + ".json").toAbsolutePath();
        Path log = WORK.resolve("session-" + n + ".log").toAbsolutePath();
        Path answer = WORK.resolve("session-" + n + ".out.json").toAbsolutePath();
        Files.writeString(session, OracleJson.MAPPER.writeValueAsString(request), StandardCharsets.UTF_8);
        Process process = new ProcessBuilder(
                        System.getProperty("wp.php", "php"),
                        "-d",
                        "memory_limit=2G",
                        DRIVER.toAbsolutePath().toString(),
                        tree.toString(),
                        session.toString())
                .redirectOutput(answer.toFile())
                .redirectError(log.toFile())
                .start();
        if (!process.waitFor(2, TimeUnit.MINUTES)) {
            process.destroyForcibly();
            throw new IOException("php timed out; see " + log);
        }
        if (process.exitValue() != 0) {
            throw new IOException("php exited with " + process.exitValue() + "; see " + log);
        }
        return OracleJson.MAPPER.readTree(answer.toFile());
    }
}
