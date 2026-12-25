package org.quarkword.lib.wpthemejson;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.Objects;

/**
 * One theme.json document of one origin, as {@code WP_Theme_JSON} holds it after construction. Immutable and
 * thread-safe: every tree it returns is a copy. Documents are made by {@link ThemeJsonEnvironment#create}.
 */
public final class ThemeJson {

    private final ThemeJsonEnvironment environment;
    private final Origin origin;
    private final JsonNode data;

    ThemeJson(ThemeJsonEnvironment environment, Origin origin, JsonNode data) {
        this.environment = Objects.requireNonNull(environment, "environment");
        this.origin = Objects.requireNonNull(origin, "origin");
        this.data = Objects.requireNonNull(data, "data");
    }

    /** The origin the document was built for. */
    public Origin origin() {
        return origin;
    }

    /** {@code get_raw_data()}: the document's data, a copy. */
    public JsonNode rawData() {
        return PhpArrays.copy(data);
    }

    ThemeJsonEnvironment environment() {
        return environment;
    }
}
