package org.quarkword.theme;

import java.util.List;
import java.util.Optional;
import org.quarkword.core.theme.ActiveTheme;
import org.quarkword.core.theme.ThemeUrls;

/**
 * A site's active theme with its installed files: the theme, its parent when it is a child theme, and core's
 * {@link ActiveTheme} for them. The URI methods take the caller's site URL (its {@code LinkBuilder.siteUrl()}), so
 * they follow the request's scheme as WordPress's {@code content_url()} does.
 *
 * @param theme the active theme (WordPress's stylesheet)
 * @param parent its parent theme (WordPress's template) when it is a child theme
 * @param active the active theme as core's theme interface gives it
 * @param themeJsonLists the lists of the theme's {@code theme.json} merged over its parent's, made once per theme
 */
public record ActiveThemeView(
        InstalledTheme theme, Optional<InstalledTheme> parent, ActiveTheme active, ThemeJsonLists themeJsonLists) {

    /**
     * Fills an absent parent with empty and absent lists with {@link ThemeJsonLists#NONE}; the theme and its active
     * form are required.
     */
    public ActiveThemeView {
        if (theme == null || active == null) {
            throw new IllegalArgumentException("An active theme view needs its theme");
        }
        parent = parent == null ? Optional.empty() : parent;
        themeJsonLists = themeJsonLists == null ? ThemeJsonLists.NONE : themeJsonLists;
    }

    /**
     * The indexed file at {@code path} of the theme, else of its parent: WordPress's {@code get_file_path} for files
     * that exist.
     */
    public Optional<ThemeFile> file(String path) {
        Optional<ThemeFile> own = theme.file(path);
        if (own.isPresent()) {
            return own;
        }
        return parent.flatMap(p -> p.file(path));
    }

    /**
     * The file WordPress's {@code get_theme_file_path(path)} names, when it is an indexed file: every leading {@code /}
     * dropped, the theme's own path when the theme has the name (a file or a directory, so a directory gives none),
     * else the parent's.
     */
    public Optional<ThemeFile> themeFilePath(String path) {
        String name = path == null ? "" : InstalledTheme.withoutLeadingSlashes(path);
        if (parent.isEmpty() || theme.exists(name)) {
            return theme.file(name);
        }
        return parent.get().file(name);
    }

    /**
     * WordPress's {@code get_theme_file_uri(path)} under {@code siteUrl}: every leading {@code /} is dropped; a name
     * that is then empty or {@code 0} gives the theme's directory URL; a name the theme has (a file or a directory)
     * gives the theme's URL, any other the parent's, whether the parent has it or not. The name is not normalised.
     */
    public String fileUri(String siteUrl, String path) {
        String name = path == null ? "" : InstalledTheme.withoutLeadingSlashes(path);
        if (name.isEmpty() || name.equals("0") || parent.isEmpty() || theme.exists(name)) {
            return ThemeUrls.file(active.stylesheetDirectoryUri(siteUrl), name);
        }
        return ThemeUrls.file(active.templateDirectoryUri(siteUrl), name);
    }

    /**
     * WordPress's {@code get_parent_theme_file_uri(path)} under {@code siteUrl}: always the parent's URL (the theme's
     * own without a parent); a name that is empty or {@code 0} after the leading {@code /} gives the directory URL.
     */
    public String parentFileUri(String siteUrl, String path) {
        return ThemeUrls.file(active.templateDirectoryUri(siteUrl), path);
    }

    /** The theme, then its parent when it has one. */
    public List<InstalledTheme> chain() {
        return parent.map(p -> List.of(theme, p)).orElseGet(() -> List.of(theme));
    }
}
