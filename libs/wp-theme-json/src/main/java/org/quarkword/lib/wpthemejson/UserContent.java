package org.quarkword.lib.wpthemejson;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.List;
import java.util.Objects;

/** The user origin: the content of the user's global styles post. */
public final class UserContent {

    /** The content WordPress writes into the user's global styles post it creates, byte for byte. */
    public static final String SEEDED_CONTENT = "{\"version\": 3, \"isGlobalStylesUserThemeJSON\": true }";

    static final String FLAG = "isGlobalStylesUserThemeJSON";
    static final String DECODE_WARNING = "Error when decoding a theme.json schema for user data. ";

    private UserContent() {}

    /**
     * {@code WP_Theme_JSON_Resolver::get_user_data()} for a post with this content: the decoded object without
     * {@code isGlobalStylesUserThemeJSON}, constructed for the custom origin, when that key holds a truthy value;
     * otherwise an empty document. Content PHP cannot decode also gives the warning
     * {@code Error when decoding a theme.json schema for user data. <PHP's JSON error message>}.
     */
    public static Read read(ThemeJsonEnvironment environment, String postContent) {
        Objects.requireNonNull(environment, "environment");
        Objects.requireNonNull(postContent, "postContent");
        PhpArrays.Decoded decoded = PhpArrays.decode(postContent);
        if (decoded.error().isPresent()) {
            return new Read(
                    empty(environment), List.of(DECODE_WARNING + decoded.error().get()));
        }
        JsonNode value = decoded.value().orElse(null);
        if (value == null || !value.isObject() || PhpArrays.isEmpty(PhpArrays.get(value, FLAG))) {
            return new Read(empty(environment), List.of());
        }
        ObjectNode data = (ObjectNode) value;
        data.remove(FLAG);
        return new Read(environment.create(data, Origin.CUSTOM), List.of());
    }

    private static ThemeJson empty(ThemeJsonEnvironment environment) {
        return environment.create(PhpArrays.NODES.objectNode(), Origin.CUSTOM);
    }

    /**
     * The user origin and the warnings WordPress raised while reading it.
     *
     * @param data the user origin
     * @param warnings the decode warning, if any
     */
    public record Read(ThemeJson data, List<String> warnings) {

        public Read {
            Objects.requireNonNull(data, "data");
            warnings = List.copyOf(Objects.requireNonNull(warnings, "warnings"));
        }
    }
}
