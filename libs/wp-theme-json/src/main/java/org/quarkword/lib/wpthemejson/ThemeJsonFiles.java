package org.quarkword.lib.wpthemejson;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.List;
import java.util.Objects;

/** Theme files as WordPress's resolver reads them. */
public final class ThemeJsonFiles {

    private ThemeJsonFiles() {}

    /**
     * A theme's {@code theme.json} or a style variation file, decoded as the resolver decodes it: a JSON object as it
     * is; valid JSON that is not an object ({@code [1,2,3]}, {@code null}, {@code "x"}) as {@code {"version":3}}
     * without a warning; undecodable text as {@code {"version":3}} with PHP's JSON error message as the warning
     * ({@code Syntax error}, {@code Maximum stack depth exceeded}, {@code Single unpaired UTF-16 surrogate in unicode
     * escape}, {@code Control character error, possibly incorrectly encoded}, {@code State mismatch (invalid or
     * malformed JSON)}). WordPress reports that warning as
     * {@code Error when decoding a JSON file at path <path>: <message>}; the caller, who knows the path, writes it.
     */
    public static Decoded decode(String text) {
        Objects.requireNonNull(text, "text");
        PhpArrays.Decoded decoded = PhpArrays.decode(text);
        if (decoded.error().isPresent()) {
            return new Decoded(empty(), List.of(decoded.error().get()));
        }
        JsonNode value = decoded.value().orElse(null);
        return new Decoded(value != null && value.isObject() ? value : empty(), List.of());
    }

    private static JsonNode empty() {
        return PhpArrays.NODES.objectNode().put("version", ThemeJsonSchema.LATEST);
    }

    /**
     * A decoded file: its data and the warnings WordPress raises while reading it.
     *
     * @param data the decoded data, a copy on every read
     * @param warnings the JSON error messages, if any
     */
    public record Decoded(JsonNode data, List<String> warnings) {

        public Decoded {
            Objects.requireNonNull(data, "data");
            data = PhpArrays.copy(data);
            warnings = List.copyOf(Objects.requireNonNull(warnings, "warnings"));
        }

        /** The decoded data, a copy. */
        @Override
        public JsonNode data() {
            return PhpArrays.copy(data);
        }
    }
}
