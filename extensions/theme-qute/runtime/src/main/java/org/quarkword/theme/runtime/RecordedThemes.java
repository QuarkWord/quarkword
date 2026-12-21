package org.quarkword.theme.runtime;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * The installed themes the build indexed, in discovery order (by the UTF-8 bytes of {@code <stylesheet>/style.css}),
 * and the default theme. The build hands them to the running application as JSON text, which {@link #toJson} writes
 * and {@link #fromJson} reads.
 */
public final class RecordedThemes {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final List<RecordedTheme> all;
    private final String defaultStylesheet;

    public RecordedThemes(List<RecordedTheme> all, String defaultStylesheet) {
        this.all = List.copyOf(all);
        this.defaultStylesheet = defaultStylesheet;
    }

    /** Every installed theme, in discovery order. */
    public List<RecordedTheme> all() {
        return all;
    }

    /** The stylesheet of the default theme ({@code quarkword.theme.default}, or the only installed theme). */
    public String defaultStylesheet() {
        return defaultStylesheet;
    }

    /** The themes as JSON text. */
    public String toJson() {
        ObjectNode root = MAPPER.createObjectNode();
        root.put("default", defaultStylesheet);
        ArrayNode themes = root.putArray("themes");
        for (RecordedTheme theme : all) {
            ObjectNode node = themes.addObject();
            node.put("stylesheet", theme.stylesheet());
            node.put("template", theme.template());
            ObjectNode headers = node.putObject("rawHeaders");
            theme.rawHeaders().forEach(headers::put);
            node.put("jar", theme.jar());
            node.put("location", theme.location());
            ArrayNode files = node.putArray("files");
            theme.files().forEach(files::add);
            ArrayNode sizes = node.putArray("sizes");
            theme.sizes().forEach(sizes::add);
            node.put("templatesFolder", theme.templatesFolder());
            node.put("partsFolder", theme.partsFolder());
            node.put("blockTheme", theme.blockTheme());
            theme.themeJson().ifPresent(text -> node.put("themeJson", text));
            theme.declaration().ifPresent(text -> node.put("declaration", text));
            theme.screenshot().ifPresent(file -> node.put("screenshot", file));
        }
        return root.toString();
    }

    /** The themes from the JSON text {@link #toJson} wrote. */
    public static RecordedThemes fromJson(String json) {
        JsonNode root;
        try {
            root = MAPPER.readTree(json);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("the recorded theme index is not JSON", e);
        }
        List<RecordedTheme> themes = new ArrayList<>();
        for (JsonNode node : root.path("themes")) {
            Map<String, String> headers = new LinkedHashMap<>();
            node.path("rawHeaders")
                    .properties()
                    .forEach(e -> headers.put(e.getKey(), e.getValue().asText()));
            List<String> files = new ArrayList<>();
            node.path("files").forEach(file -> files.add(file.asText()));
            List<Long> sizes = new ArrayList<>();
            node.path("sizes").forEach(size -> sizes.add(size.asLong()));
            themes.add(new RecordedTheme(
                    node.path("stylesheet").asText(),
                    node.path("template").asText(),
                    headers,
                    node.path("jar").asBoolean(),
                    node.path("location").asText(),
                    files,
                    sizes,
                    node.path("templatesFolder").asText(),
                    node.path("partsFolder").asText(),
                    node.path("blockTheme").asBoolean(),
                    text(node, "themeJson"),
                    text(node, "declaration"),
                    text(node, "screenshot")));
        }
        return new RecordedThemes(themes, root.path("default").asText());
    }

    private static Optional<String> text(JsonNode node, String field) {
        JsonNode value = node.get(field);
        return value == null || value.isNull() ? Optional.empty() : Optional.of(value.asText());
    }
}
