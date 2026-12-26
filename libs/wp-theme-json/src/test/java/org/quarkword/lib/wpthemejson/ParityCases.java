package org.quarkword.lib.wpthemejson;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.TimeUnit;
import java.util.function.UnaryOperator;
import org.quarkword.testing.wporacle.OracleJson;

/**
 * Runs parity cases through {@code src/test/php/theme-json-driver.php}: the cases are grouped by session, and each
 * session is one php process booting the pinned release on the session's theme (two minutes at most). The block types
 * a session registers (its {@code blocks} answer) are kept per session, and the library's side always takes its block
 * metadata from them.
 */
final class ParityCases {

    static final Path DRIVER = Path.of("src/test/php/theme-json-driver.php");
    static final Path WORK = Path.of("target/theme-json-sessions");
    static final String BLOCKS_CASE = "__blocks";
    private static final JsonNodeFactory NODES = JsonNodeFactory.instance;

    /** The session answers per session key, so a session's blocks are read once. */
    private static final Map<String, JsonNode> BLOCKS = new HashMap<>();

    /** The driver's answer key of a case whose function threw. */
    static final String THROWABLE = "__throwable";

    /** What WordPress threw while listing a session's block types (reading block metadata), per session key. */
    private static final Map<String, String> BLOCKS_STOPPED = new HashMap<>();

    private static int runs;

    private ParityCases() {}

    /**
     * What the php process is booted with: the theme (and template), theme supports, the user's global styles post
     * content (null: no post), the customizer CSS (null: none), own block types and block style registrations.
     */
    record Session(
            String theme,
            String template,
            ObjectNode supports,
            String userContent,
            String customizerCss,
            ArrayNode blockTypes,
            ObjectNode blockStyles) {

        Session {
            Objects.requireNonNull(theme, "theme");
        }

        static Session of(String theme) {
            return new Session(theme, null, null, null, null, null, null);
        }

        Session withTemplate(String template) {
            return new Session(theme, template, supports, userContent, customizerCss, blockTypes, blockStyles);
        }

        Session withUserContent(String content) {
            return new Session(theme, template, supports, content, customizerCss, blockTypes, blockStyles);
        }

        Session withBlockTypes(ArrayNode types) {
            return new Session(theme, template, supports, userContent, customizerCss, types, blockStyles);
        }

        Session withBlockStyles(ObjectNode styles) {
            return new Session(theme, template, supports, userContent, customizerCss, blockTypes, styles);
        }

        ObjectNode toJson() {
            ObjectNode out = NODES.objectNode();
            out.put("theme", theme);
            if (template != null) {
                out.put("template", template);
            }
            if (supports != null) {
                out.set("supports", supports.deepCopy());
            }
            out.put("userContent", userContent);
            out.put("customizerCss", customizerCss);
            out.set("blockTypes", blockTypes == null ? NODES.nullNode() : blockTypes.deepCopy());
            out.set("blockStyles", blockStyles == null ? NODES.nullNode() : blockStyles.deepCopy());
            return out;
        }

        String key() {
            return toJson().toString();
        }
    }

    /** One call of a driver function: {@code in} holds its arguments. */
    record ParityCase(String id, String fn, ObjectNode in, Session session) {

        ParityCase {
            Objects.requireNonNull(id, "id");
            Objects.requireNonNull(fn, "fn");
            Objects.requireNonNull(in, "in");
            Objects.requireNonNull(session, "session");
        }
    }

    /** WordPress's answer to one case, with the notices WordPress raised while computing it. */
    record Answer(JsonNode value, List<String> notices) {}

    /** Runs every case, one php process per session, and returns WordPress's answers by case id. */
    static Map<String, Answer> run(List<ParityCase> cases) throws IOException, InterruptedException {
        Map<String, List<ParityCase>> bySession = new LinkedHashMap<>();
        for (ParityCase c : cases) {
            bySession.computeIfAbsent(c.session().key(), k -> new ArrayList<>()).add(c);
        }
        Map<String, Answer> answers = new LinkedHashMap<>();
        for (List<ParityCase> group : bySession.values()) {
            Session session = group.get(0).session();
            ObjectNode request = session.toJson();
            ArrayNode list = request.putArray("cases");
            list.addObject().put("id", BLOCKS_CASE).put("fn", "blocks");
            for (ParityCase c : group) {
                if (answers.containsKey(c.id()) || c.id().equals(BLOCKS_CASE)) {
                    throw new IllegalArgumentException("case id used twice: " + c.id());
                }
                ObjectNode entry = c.in().deepCopy();
                entry.put("id", c.id());
                entry.put("fn", c.fn());
                list.add(entry);
                answers.put(c.id(), null);
            }
            JsonNode out = runPhp(request);
            remember(session, out.path("results").path(BLOCKS_CASE));
            for (ParityCase c : group) {
                JsonNode value = out.path("results").get(c.id());
                if (value == null) {
                    throw new IOException("php gave no answer for " + c.id());
                }
                List<String> notices = new ArrayList<>();
                out.path("notices").path(c.id()).forEach(n -> notices.add(n.asText()));
                answers.put(c.id(), new Answer(value, notices));
            }
        }
        return answers;
    }

    /**
     * Runs each case in a php process of its own, for the driver functions that change the request's state for good
     * (the front-end callers), and returns WordPress's answers by case id.
     */
    static Map<String, Answer> runEach(List<ParityCase> cases) throws IOException, InterruptedException {
        Map<String, Answer> answers = new LinkedHashMap<>();
        for (ParityCase c : cases) {
            if (answers.containsKey(c.id())) {
                throw new IllegalArgumentException("case id used twice: " + c.id());
            }
            answers.putAll(run(List.of(c)));
        }
        return answers;
    }

    /** The session's registered block types and block style registry, as the driver's {@code blocks} gives them. */
    static synchronized JsonNode blocks(Session session) throws IOException, InterruptedException {
        if (!BLOCKS.containsKey(session.key()) && !BLOCKS_STOPPED.containsKey(session.key())) {
            ObjectNode request = session.toJson();
            request.putArray("cases").addObject().put("id", BLOCKS_CASE).put("fn", "blocks");
            remember(session, runPhp(request).path("results").path(BLOCKS_CASE));
        }
        String stopped = BLOCKS_STOPPED.get(session.key());
        if (stopped != null) {
            throw new IOException(
                    "WordPress stopped listing the block types of the session " + session.key() + ": " + stopped);
        }
        return BLOCKS.get(session.key());
    }

    /**
     * What WordPress threw while listing the session's block types, once a run of the session has asked: a block type
     * WordPress stops reading the metadata of stops every later case of the session too.
     */
    static synchronized java.util.Optional<String> blocksStopped(Session session) {
        return java.util.Optional.ofNullable(BLOCKS_STOPPED.get(session.key()));
    }

    /** The library's environment for the session: its block types and registry, and {@code sanitize_title}. */
    static ThemeJsonEnvironment environment(Session session, UnaryOperator<String> sanitizeTitle)
            throws IOException, InterruptedException {
        JsonNode blocks = blocks(session);
        List<BlockTypeData> types = new ArrayList<>();
        for (JsonNode type : blocks.path("types")) {
            List<String> styles = new ArrayList<>();
            type.path("styles").forEach(s -> {
                if (!s.isNull()) {
                    styles.add(s.asText());
                }
            });
            types.add(new BlockTypeData(
                    type.path("name").asText(), type.path("selectors"), type.path("supports"), styles));
        }
        Map<String, List<String>> registry = new LinkedHashMap<>();
        blocks.path("registry").properties().forEach(e -> {
            List<String> names = new ArrayList<>();
            e.getValue().forEach(n -> names.add(n.asText()));
            registry.put(e.getKey(), names);
        });
        return ThemeJsonEnvironment.of(types, sanitizeTitle).withRegisteredStyles(registry);
    }

    private static synchronized void remember(Session session, JsonNode blocks) throws IOException {
        if (blocks.has(THROWABLE)) {
            BLOCKS_STOPPED.put(session.key(), blocks.get(THROWABLE).asText());
            return;
        }
        if (!blocks.isObject() || !blocks.has("types")) {
            throw new IOException("php gave no block types for the session " + session.key());
        }
        BLOCKS.put(session.key(), blocks);
    }

    private static synchronized JsonNode runPhp(ObjectNode request) throws IOException, InterruptedException {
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

    static String sha256(String text) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(text.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
