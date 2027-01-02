package org.quarkword.lib.wpthemejson;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.EnumSet;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import org.quarkword.lib.phpjson.PhpJson;

/**
 * WordPress's content filter for global styles ({@code wp_filter_global_styles_post}), which WordPress runs on every
 * post content saved by a user without {@code unfiltered_html}, whatever the post type. It works on the content as it
 * is stored (WordPress's slashing and unslashing around it cancel out).
 */
public final class GlobalStylesFilter {

    /** The flags WordPress's filter encodes with. */
    static final Set<PhpJson.Flag> FLAGS =
            EnumSet.of(PhpJson.Flag.UNESCAPED_SLASHES, PhpJson.Flag.HEX_TAG, PhpJson.Flag.HEX_AMP);

    private GlobalStylesFilter() {}

    /**
     * {@code wp_filter_global_styles_post} on unslashed content: content that does not decode as PHP decodes JSON to
     * an array with a truthy {@code isGlobalStylesUserThemeJSON} (plain text, invalid JSON, the flag {@code false} or
     * missing) comes back unchanged; flagged content loses the flag, goes through
     * {@link InsecureProperties#remove} for the custom origin (content without a {@code version} is emptied, as
     * migration reads it), gets the flag back as its last key and is re-encoded as PHP's {@code json_encode} with
     * {@code JSON_UNESCAPED_SLASHES}, {@code JSON_HEX_TAG} and {@code JSON_HEX_AMP} writes it. Empty where WordPress's
     * filter returns {@code false}: the encoding fails on an infinite number, such as a {@code 1e999} that PHP decodes
     * as {@code INF}; a post saved through the filter then stores empty content.
     *
     * @param canEditCss whether the saving user has WordPress's {@code edit_css} capability
     */
    public static Optional<String> filter(ThemeJsonEnvironment environment, String content, boolean canEditCss) {
        Objects.requireNonNull(environment, "environment");
        Objects.requireNonNull(content, "content");
        PhpArrays.Decoded decoded = PhpArrays.decode(content);
        if (decoded.error().isPresent() || decoded.value().isEmpty()) {
            return Optional.of(content);
        }
        JsonNode value = decoded.value().get();
        if (!PhpArrays.isArray(value) || PhpArrays.isEmpty(PhpArrays.get(value, UserContent.FLAG))) {
            return Optional.of(content);
        }
        ObjectNode data = PhpArrays.asObject(value);
        data.remove(UserContent.FLAG);
        ObjectNode filtered = (ObjectNode) InsecureProperties.remove(environment, data, Origin.CUSTOM, canEditCss);
        filtered.put(UserContent.FLAG, true);
        return PhpJson.encode(filtered, FLAGS);
    }
}
