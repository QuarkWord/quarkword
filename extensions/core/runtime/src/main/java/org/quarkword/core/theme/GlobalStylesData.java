package org.quarkword.core.theme;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.List;
import java.util.Optional;
import org.quarkword.core.PostId;

/**
 * The global styles data of the current site's active theme, as the block editor's REST routes read it. Core's
 * default answers as a site without theme data: two empty objects, no variation, no user post, empty settings. The
 * global styles module replaces it with the resolved data.
 */
public interface GlobalStylesData {

    /**
     * WordPress's {@code get_merged_data('theme')} of the active theme: its {@code get_settings()} and its raw
     * {@code styles}, without the user's global styles.
     */
    ThemeStyles themeStyles();

    /** WordPress's {@code get_style_variations('theme')} of the active theme: each file's raw data, title filled. */
    List<JsonNode> styleVariations();

    /** The active theme's user global styles post, when the site has one. */
    Optional<PostId> userPostId();

    /**
     * A global styles post content as WordPress shows it: content flagged as user global styles is read as data of
     * the user origin; any other content gives two empty objects.
     */
    ThemeStyles userStyles(String postContent);

    /** WordPress's {@code wp_get_global_settings()} of the current site: every origin merged. */
    JsonNode globalSettings();

    /**
     * Settings and styles of one theme.json document.
     *
     * @param settings the document's settings, an object
     * @param styles the document's raw styles, an object
     */
    record ThemeStyles(JsonNode settings, JsonNode styles) {}
}
