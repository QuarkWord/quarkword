package org.quarkword.lib.wpthemejson;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.Objects;

/**
 * A theme style variation as WordPress lists it: the file constructed as a theme-origin document and returned as raw
 * data, with its title.
 *
 * @param path the file's path below {@code styles/}
 * @param title the variation's title as text (the file's name without {@code .json} when the file has none)
 * @param data the raw data, its {@code title} included; a copy on every read
 * @param blockScope true for a block style partial (the file has {@code blockTypes}), false for a theme variation
 */
public record StyleVariation(String path, String title, JsonNode data, boolean blockScope) {

    public StyleVariation {
        Objects.requireNonNull(path, "path");
        Objects.requireNonNull(title, "title");
        data = PhpArrays.copy(Objects.requireNonNull(data, "data"));
    }

    /** The raw data, a copy. */
    @Override
    public JsonNode data() {
        return PhpArrays.copy(data);
    }

    /** The raw data without copying, for the package. */
    JsonNode tree() {
        return data;
    }
}
