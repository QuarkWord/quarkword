package org.quarkword.blocksrender.runtime.supports;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Reader C's recorded items ({@code /supports-cases/bs-<theme>.jsonl}, WordPress 7.1.3's answers verbatim) by theme
 * and position, for unit tests that pin a behaviour document's verification item to WordPress's recorded output.
 */
final class ReaderItems {

    /** One recorded render: the markup given to {@code do_blocks}, its HTML and the stored CSS after it. */
    record Item(String theme, int index, String desc, String in, String html, String css) {}

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Map<String, List<JsonNode>> FILES = new ConcurrentHashMap<>();

    private ReaderItems() {}

    /** The {@code index}-th (from 1) line of the theme's file, which must be a render. */
    static Item render(String theme, int index) {
        JsonNode rec = lines(theme).get(index - 1);
        if (!"render".equals(rec.path("kind").asText())) {
            throw new IllegalArgumentException("bs-" + theme + "-" + index + " is not a render item");
        }
        return new Item(
                theme,
                index,
                rec.path("desc").asText(),
                rec.path("in").asText(),
                rec.path("out").asText(),
                rec.path("css").asText());
    }

    /** The recorded result of the {@code index}-th line, a call. */
    static JsonNode callResult(String theme, int index) {
        return lines(theme).get(index - 1).path("result");
    }

    /**
     * Task 8: reader D's verification item {@code G<g>} ({@code /supports-cases/bt.jsonl}): its markup, recorded HTML,
     * stored CSS, inline styles and, for a call, its result.
     */
    static JsonNode readerD(int g) {
        for (JsonNode rec : lines("bt")) {
            if (rec.path("g").asInt() == g) {
                return rec;
            }
        }
        throw new IllegalArgumentException("no reader D item G" + g);
    }

    private static List<JsonNode> lines(String theme) {
        return FILES.computeIfAbsent(theme, t -> {
            String resource = "bt".equals(t) ? "/supports-cases/bt.jsonl" : "/supports-cases/bs-" + t + ".jsonl";
            try (InputStream in = ReaderItems.class.getResourceAsStream(resource)) {
                if (in == null) {
                    throw new IllegalArgumentException("no reader file " + resource);
                }
                List<JsonNode> out = new ArrayList<>();
                BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
                String line;
                while ((line = reader.readLine()) != null) {
                    if (!line.isBlank()) {
                        out.add(JSON.readTree(line));
                    }
                }
                return out;
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        });
    }
}
