package org.quarkword.testing.wprenderparity;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Strict reading of one JSON object of a fixture or case file: every key must be read, a missing required key, a
 * value of the wrong type and an unknown key are each refused with the path of the value. Absent optional keys take
 * the default the caller gives; an explicit {@code null} is the same as absent unless the caller asks otherwise.
 */
final class FixtureJson {

    private static final ObjectMapper JSON = new ObjectMapper();

    private final JsonNode node;
    private final String where;
    private final Set<String> read = new HashSet<>();

    private FixtureJson(JsonNode node, String where) {
        this.node = node;
        this.where = where;
    }

    static FixtureJson object(JsonNode node, String where) {
        if (node == null || !node.isObject()) {
            throw fail(where, "must be a JSON object");
        }
        return new FixtureJson(node, where);
    }

    /** Parses {@code text}, naming {@code source} in errors. */
    static JsonNode parse(String text, String source) {
        try {
            return JSON.readTree(text);
        } catch (IOException e) {
            throw new IllegalArgumentException(source + ": not valid JSON: " + e.getMessage(), e);
        }
    }

    /** Reads a classpath resource as UTF-8 text, or fails naming it. */
    static String resource(String path) {
        try (InputStream in = FixtureJson.class.getClassLoader().getResourceAsStream(path)) {
            if (in == null) {
                throw new IllegalArgumentException("no such resource: " + path);
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(path, e);
        }
    }

    static IllegalArgumentException fail(String where, String message) {
        return new IllegalArgumentException(where + ": " + message);
    }

    String where() {
        return where;
    }

    String where(String key) {
        return where + "." + key;
    }

    /** A refusal of the value at {@code key} of this object, naming its path. */
    IllegalArgumentException failAt(String key, String message) {
        return fail(where(key), message);
    }

    private JsonNode value(String key) {
        read.add(key);
        JsonNode v = node.get(key);
        return v == null || v.isNull() ? null : v;
    }

    /** The value at {@code key} as it is, a copy; absent or {@code null} is empty. */
    Optional<JsonNode> optValue(String key) {
        JsonNode v = value(key);
        return v == null ? Optional.empty() : Optional.of(v.deepCopy());
    }

    boolean has(String key) {
        return node.has(key);
    }

    boolean isExplicitNull(String key) {
        return node.has(key) && node.get(key).isNull();
    }

    String text(String key) {
        JsonNode v = value(key);
        if (v == null) {
            throw failAt(key, "is required");
        }
        return textOf(key, v);
    }

    String text(String key, String fallback) {
        JsonNode v = value(key);
        return v == null ? fallback : textOf(key, v);
    }

    Optional<String> optText(String key) {
        JsonNode v = value(key);
        return v == null ? Optional.empty() : Optional.of(textOf(key, v));
    }

    private String textOf(String key, JsonNode v) {
        if (!v.isTextual()) {
            throw failAt(key, "must be a string");
        }
        return v.textValue();
    }

    long integer(String key) {
        JsonNode v = value(key);
        if (v == null) {
            throw failAt(key, "is required");
        }
        return integerOf(key, v);
    }

    int integer(String key, int fallback) {
        JsonNode v = value(key);
        if (v == null) {
            return fallback;
        }
        long l = integerOf(key, v);
        if (l < Integer.MIN_VALUE || l > Integer.MAX_VALUE) {
            throw failAt(key, "is out of range");
        }
        return (int) l;
    }

    private long integerOf(String key, JsonNode v) {
        if (!v.isIntegralNumber() || !v.canConvertToLong()) {
            throw failAt(key, "must be an integer");
        }
        return v.longValue();
    }

    boolean bool(String key, boolean fallback) {
        JsonNode v = value(key);
        if (v == null) {
            return fallback;
        }
        if (!v.isBoolean()) {
            throw failAt(key, "must be true or false");
        }
        return v.booleanValue();
    }

    List<String> texts(String key) {
        JsonNode v = value(key);
        if (v == null) {
            return List.of();
        }
        if (!v.isArray()) {
            throw failAt(key, "must be an array of strings");
        }
        List<String> out = new ArrayList<>();
        for (int i = 0; i < v.size(); i++) {
            if (!v.get(i).isTextual()) {
                throw failAt(key + "[" + i + "]", "must be a string");
            }
            out.add(v.get(i).textValue());
        }
        return List.copyOf(out);
    }

    /** An object of JSON values, in file order. */
    Map<String, JsonNode> values(String key) {
        JsonNode v = value(key);
        if (v == null) {
            return Map.of();
        }
        if (!v.isObject()) {
            throw failAt(key, "must be an object");
        }
        Map<String, JsonNode> out = new LinkedHashMap<>();
        for (Iterator<Map.Entry<String, JsonNode>> it = v.fields(); it.hasNext(); ) {
            Map.Entry<String, JsonNode> e = it.next();
            out.put(e.getKey(), e.getValue().deepCopy());
        }
        return Collections.unmodifiableMap(out);
    }

    /** An object of strings, in file order. */
    Map<String, String> strings(String key) {
        Map<String, String> out = new LinkedHashMap<>();
        values(key).forEach((k, v) -> {
            if (!v.isTextual()) {
                throw failAt(key + "." + k, "must be a string");
            }
            out.put(k, v.textValue());
        });
        return Collections.unmodifiableMap(out);
    }

    List<FixtureJson> objects(String key) {
        JsonNode v = value(key);
        if (v == null) {
            return List.of();
        }
        if (!v.isArray()) {
            throw failAt(key, "must be an array of objects");
        }
        List<FixtureJson> out = new ArrayList<>();
        for (int i = 0; i < v.size(); i++) {
            out.add(object(v.get(i), where(key) + "[" + i + "]"));
        }
        return out;
    }

    Optional<FixtureJson> optObject(String key) {
        JsonNode v = value(key);
        return v == null ? Optional.empty() : Optional.of(object(v, where(key)));
    }

    /** Refuses any key that was not read. */
    void end() {
        for (Iterator<String> it = node.fieldNames(); it.hasNext(); ) {
            String key = it.next();
            if (!read.contains(key)) {
                throw fail(where, "unknown key " + key);
            }
        }
    }
}
