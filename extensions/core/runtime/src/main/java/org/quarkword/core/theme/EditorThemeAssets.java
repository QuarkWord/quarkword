package org.quarkword.core.theme;

import java.util.List;
import java.util.Objects;

/**
 * The current site's active theme as the block editor shows it, beside its global styles: the editor style sheets the
 * theme gives the editor. Core's default answers as a theme without editor styles; a theme module replaces it.
 */
public interface EditorThemeAssets {

    /**
     * WordPress's {@code get_block_editor_theme_styles}: the active theme's existing local editor style files, in
     * declaration order (the theme's, then its parent's), each with its text and its URL under {@code siteUrl}; none
     * unless the theme supports {@code editor-styles}. A declared file that exists in neither theme is left out.
     */
    List<EditorStyleFile> editorStyles(String siteUrl);

    /**
     * One editor style file.
     *
     * @param css the file's text
     * @param baseUrl the file's URL, WordPress's {@code get_theme_file_uri}
     */
    record EditorStyleFile(String css, String baseUrl) {
        public EditorStyleFile {
            Objects.requireNonNull(css, "css");
            Objects.requireNonNull(baseUrl, "baseUrl");
        }
    }
}
