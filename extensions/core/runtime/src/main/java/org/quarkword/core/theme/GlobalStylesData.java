package org.quarkword.core.theme;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.List;
import java.util.Optional;
import org.quarkword.core.PostId;

/**
 * The global styles data of the current site's active theme, as the block editor's REST routes and the editor read it.
 * Core's default answers as a site without theme data: two empty objects, no variation, no user post, empty settings,
 * no theme file link, no editor entry, no duotone entry and no font. The global styles module replaces it with the
 * resolved data.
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

    /** Whether a module resolves the data; false for core's empty default. */
    boolean resolved();

    /**
     * WordPress's {@code get_resolved_theme_uris} of {@code data} (a theme.json-shaped object with styles, such as a
     * theme's data, a style variation's or a user's) against the active theme, for pages of {@code siteUrl}: one link
     * per {@code file:./} background image, the root's, then each block's in the data's order. Anything that is not
     * an object has none.
     */
    List<ThemeFileLink> themeFileLinks(JsonNode data, String siteUrl);

    /**
     * The block editor settings' global styles entries for {@code siteUrl}: the variables, the preset classes and the
     * styles (each left out when empty), then the global styles custom CSS entry, always last.
     */
    List<EditorStyleEntry> editorGlobalStyles(String siteUrl);

    /**
     * The duotone filter's two block editor entries over every duotone preset of the merged settings, used or not:
     * the SVG filters and the {@code :root} variables; {@code ("", "")} for core's empty default.
     */
    EditorDuotone editorDuotone();

    /**
     * The block editor iframe's two {@code wp-fonts-local} elements for {@code siteUrl}: the merged settings' font
     * faces, then those of every theme style variation; each {@code ""} when it prints nothing.
     */
    FontElements iframeFontElements(String siteUrl);

    /**
     * One theme file a resolution resolves.
     *
     * @param name the reference as written, {@code file:./} included
     * @param target the path it was found at, its keys joined by dots
     * @param href the URL it resolves to
     */
    record ThemeFileLink(String name, String target, String href) {}

    /**
     * One global styles entry of the block editor settings' {@code styles}.
     *
     * @param css the style sheet
     * @param type WordPress's {@code __unstableType}: {@code presets}, {@code theme} or {@code user}
     * @param isGlobalStyles WordPress's {@code isGlobalStyles}
     */
    record EditorStyleEntry(String css, String type, boolean isGlobalStyles) {}

    /**
     * The duotone filter's block editor entries.
     *
     * @param svgs the SVG filters of every preset, WordPress's {@code svgs} entry's {@code assets}
     * @param css the {@code :root} variables of every preset, WordPress's second {@code presets} entry
     */
    record EditorDuotone(String svgs, String css) {}

    /**
     * The block editor iframe's font elements.
     *
     * @param merged the element of the merged settings' font faces, or {@code ""}
     * @param variations the element of the theme style variations' font faces, or {@code ""}
     */
    record FontElements(String merged, String variations) {}

    /**
     * Settings and styles of one theme.json document.
     *
     * @param settings the document's settings, an object
     * @param styles the document's raw styles, an object
     */
    record ThemeStyles(JsonNode settings, JsonNode styles) {}
}
