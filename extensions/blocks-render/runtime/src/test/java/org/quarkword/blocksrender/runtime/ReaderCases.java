package org.quarkword.blocksrender.runtime;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.quarkword.blocksrender.runtime.supports.ThemeFixture;
import org.quarkword.testing.wporacle.OracleJson;

/**
 * The block-supports readers' recorded items as parity cases (the {@code reader-cases} family): reader C's
 * {@code /supports-cases/bs-<theme>.jsonl} (verbatim copies of its {@code out-<theme>.jsonl}, one WordPress process
 * per theme, so one request group per file) and reader D's {@code /supports-cases/bt.jsonl} (recorded by
 * {@code src/test/php/reader-d-json.php}, one process per case, so one request group per case), plus one
 * {@code dump_theme} case per theme fixture. Each case's {@code out} holds the recorded fields in the driver's shape,
 * so the parity test checks WordPress still answers what the readers recorded, and the Java side against both. A call
 * the driver cannot express ({@code oracle} false) keeps its recorded answer for the Java side alone.
 */
final class ReaderCases {

    /** Reader C's output files, in its run-all.sh order ({@code tagproc} ran on theme {@code block}). */
    static final List<String> READER_C_FILES = List.of(
            "classic",
            "classicsup",
            "nolayout",
            "tjmin",
            "gapfalse",
            "block",
            "tagproc",
            "fluid2",
            "fluidwide",
            "viewport");

    static final String RENDER = "supports_render";
    static final String CALL = "supports_call";
    static final String DUMP_THEME = "dump_theme";

    private ReaderCases() {}

    static List<RecordedRenderCase> load() {
        List<RecordedRenderCase> cases = new ArrayList<>();
        for (String file : READER_C_FILES) {
            cases.addAll(readerC(file));
        }
        cases.addAll(readerD());
        for (String theme : ThemeFixture.THEMES) {
            cases.add(new RecordedRenderCase(
                    "theme-" + theme,
                    "theme-" + theme,
                    DUMP_THEME,
                    OracleJson.MAPPER.createObjectNode(),
                    ThemeFixture.load(theme).json(),
                    true,
                    theme));
        }
        return List.copyOf(cases);
    }

    /** Whether {@code fn} is one of this family's functions. */
    static boolean isReaderFn(String fn) {
        return RENDER.equals(fn) || CALL.equals(fn) || DUMP_THEME.equals(fn);
    }

    static List<RecordedRenderCase> readerC(String file) {
        List<RecordedRenderCase> cases = new ArrayList<>();
        int n = 0;
        for (JsonNode rec : lines("/supports-cases/bs-" + file + ".jsonl")) {
            n++;
            String id = "bs-" + file + "-" + n;
            String request = "bs-" + file;
            String theme = rec.path("theme").asText();
            ObjectNode out = OracleJson.MAPPER.createObjectNode();
            if ("render".equals(rec.path("kind").asText())) {
                ObjectNode in = OracleJson.MAPPER.createObjectNode();
                in.set("markup", rec.get("in"));
                out.set("html", rec.get("out"));
                out.set("css", rec.get("css"));
                cases.add(new RecordedRenderCase(id, request, RENDER, in, out, true, theme));
            } else {
                out.set("result", rec.get("result"));
                out.set("echo", rec.get("echo"));
                out.set("css", rec.get("css"));
                String call = rec.path("call").asText();
                Optional<ObjectNode> replay = parseCall(call);
                ObjectNode in = replay.orElseGet(() -> {
                    ObjectNode o = OracleJson.MAPPER.createObjectNode();
                    o.put("call", call);
                    return o;
                });
                cases.add(new RecordedRenderCase(id, request, CALL, in, out, replay.isPresent(), theme));
            }
        }
        return cases;
    }

    static List<RecordedRenderCase> readerD() {
        List<RecordedRenderCase> cases = new ArrayList<>();
        for (JsonNode rec : lines("/supports-cases/bt.jsonl")) {
            String id = "bt-" + rec.get("g").asInt();
            String theme = rec.path("theme").asText();
            ObjectNode out = OracleJson.MAPPER.createObjectNode();
            if (rec.hasNonNull("markup")) {
                ObjectNode in = OracleJson.MAPPER.createObjectNode();
                in.set("markup", rec.get("markup"));
                JsonNode setup = rec.get("setup");
                if (setup != null && setup.isObject()) {
                    setup.properties().forEach(e -> in.set(e.getKey(), e.getValue()));
                }
                if (rec.hasNonNull("after")) {
                    in.set("after", rec.get("after"));
                }
                for (String field : List.of("html", "css", "inline", "duotone")) {
                    out.set(field, rec.get(field));
                }
                out.set("after", rec.get("after_out"));
                out.set("notes", rec.get("notes"));
                cases.add(new RecordedRenderCase(id, id, RENDER, in, out, true, theme));
            } else {
                out.set("result", rec.get("result"));
                out.set("css", rec.get("css"));
                JsonNode replay = rec.get("replay");
                boolean oracle = replay != null && replay.isObject();
                ObjectNode in;
                if (oracle) {
                    in = (ObjectNode) replay;
                } else {
                    in = OracleJson.MAPPER.createObjectNode();
                    in.set("call", rec.get("call"));
                }
                cases.add(new RecordedRenderCase(id, id, CALL, in, out, oracle, theme));
            }
        }
        return cases;
    }

    /**
     * Reader C's call text as a {@code supports_call} input when it is {@code name(json, json, ...)}: a function or
     * {@code Class::method} name followed by JSON arguments in parentheses. Anything else (PHP array syntax, prose)
     * is not replayable.
     */
    static Optional<ObjectNode> parseCall(String call) {
        int open = call.indexOf('(');
        if (open <= 0 || !call.endsWith(")")) {
            return Optional.empty();
        }
        String name = call.substring(0, open);
        for (int i = 0; i < name.length(); i++) {
            char ch = name.charAt(i);
            boolean ok = (ch >= 'a' && ch <= 'z')
                    || (ch >= 'A' && ch <= 'Z')
                    || (ch >= '0' && ch <= '9')
                    || ch == '_'
                    || ch == ':'
                    || ch == '\\';
            if (!ok) {
                return Optional.empty();
            }
        }
        String inner = call.substring(open + 1, call.length() - 1);
        JsonNode args;
        try {
            args = OracleJson.MAPPER.readTree("[" + inner + "]");
        } catch (IOException e) {
            return Optional.empty();
        }
        if (!(args instanceof ArrayNode)) {
            return Optional.empty();
        }
        ObjectNode in = OracleJson.MAPPER.createObjectNode();
        in.put("fn", name);
        in.set("args", args);
        return Optional.of(in);
    }

    private static List<JsonNode> lines(String resource) {
        try (InputStream stream = ReaderCases.class.getResourceAsStream(resource)) {
            if (stream == null) {
                throw new IllegalStateException("missing test resource " + resource);
            }
            List<JsonNode> out = new ArrayList<>();
            BufferedReader reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8));
            String line;
            while ((line = reader.readLine()) != null) {
                if (!line.isBlank()) {
                    out.add(OracleJson.MAPPER.readTree(line));
                }
            }
            return out;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
