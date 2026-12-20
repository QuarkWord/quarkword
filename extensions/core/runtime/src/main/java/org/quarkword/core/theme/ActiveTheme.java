package org.quarkword.core.theme;

import java.util.Optional;
import java.util.OptionalInt;

/**
 * The current site's theme with what WordPress derives from it: its parent, its theme supports and its content
 * width. It stores no URI: the URI methods take the caller's site URL (its {@code LinkBuilder.siteUrl()}), so the
 * request's scheme is followed, as WordPress's {@code content_url()} does.
 *
 * @param theme the active theme (WordPress's {@code stylesheet})
 * @param parent its parent theme (WordPress's {@code template}) when it is a child theme
 * @param supports the theme supports, as {@code $_wp_theme_features} holds them once WordPress has loaded
 * @param contentWidth the theme's {@code $content_width}, when it sets one
 */
public record ActiveTheme(
        ThemeInfo theme, Optional<ThemeInfo> parent, ThemeSupportSet supports, OptionalInt contentWidth) {

    /** Fills absent parts with their empty values; the theme itself is required. */
    public ActiveTheme {
        if (theme == null) {
            throw new IllegalArgumentException("An active theme needs its theme");
        }
        parent = parent == null ? Optional.empty() : parent;
        supports = supports == null ? ThemeSupportSet.builder().build() : supports;
        contentWidth = contentWidth == null ? OptionalInt.empty() : contentWidth;
    }

    /** WordPress's {@code get_stylesheet()}. */
    public String stylesheet() {
        return theme.stylesheet();
    }

    /** WordPress's {@code get_template()}. */
    public String template() {
        return theme.template();
    }

    /** WordPress's {@code wp_is_block_theme()}. */
    public boolean blockTheme() {
        return theme.blockTheme();
    }

    /** Whether the active theme or its parent has a {@code theme.json}. */
    public boolean hasThemeJson() {
        return theme.hasThemeJson();
    }

    /** WordPress's {@code get_stylesheet_directory_uri()} under the given site URL. */
    public String stylesheetDirectoryUri(String siteUrl) {
        return ThemeUrls.directory(siteUrl, stylesheet());
    }

    /** WordPress's {@code get_template_directory_uri()} under the given site URL. */
    public String templateDirectoryUri(String siteUrl) {
        return ThemeUrls.directory(siteUrl, template());
    }
}
