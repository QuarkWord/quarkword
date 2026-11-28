package org.quarkword.blocksrender;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.Optional;

/**
 * The merged theme.json data the block supports read: WordPress's {@code wp_get_global_settings()} and
 * {@code wp_get_global_styles()}. The default bean answers for a classic theme without theme.json; a theme module
 * replaces it with a bean built from the active theme's theme.json.
 */
public interface GlobalSettings {

    /** A read-only copy of the merged settings tree. */
    JsonNode settings();

    /** A read-only copy of the merged styles tree. */
    JsonNode styles();

    /**
     * The settings node at {@code path}; empty when any step is missing, a JSON null when the tree holds null
     * there (a setting that is present but unset).
     */
    default Optional<JsonNode> setting(String... path) {
        return at(settings(), path);
    }

    /** The styles node at {@code path}, as {@link #setting}. */
    default Optional<JsonNode> style(String... path) {
        return at(styles(), path);
    }

    /** WordPress's {@code wp_theme_has_theme_json()} for the active theme. */
    boolean themeHasThemeJson();

    private static Optional<JsonNode> at(JsonNode tree, String... path) {
        JsonNode node = tree;
        for (String step : path) {
            if (node == null || !node.isObject()) {
                return Optional.empty();
            }
            node = node.get(step);
        }
        return Optional.ofNullable(node);
    }
}
