package org.quarkword.core.theme;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.List;
import java.util.Objects;

/**
 * The current site's active theme as the block editor shows it, beside its global styles: the editor style sheets the
 * theme gives the editor, the theme's elements of the editor canvas's styles and the block styles the editor
 * registers. Core's default answers as a theme without editor styles, block styles or fonts; a theme module replaces
 * it.
 */
public interface EditorThemeAssets {

    /**
     * WordPress's {@code get_block_editor_theme_styles}: the active theme's existing local editor style files, in
     * declaration order (the theme's, then its parent's), each with its text and its URL under {@code siteUrl}; none
     * unless the theme supports {@code editor-styles}. A declared file that exists in neither theme is left out.
     */
    List<EditorStyleFile> editorStyles(String siteUrl);

    /**
     * The elements of the editor canvas's styles ({@code __unstableResolvedAssets.styles}) that depend on the active
     * theme, for pages of {@code siteUrl}, in WordPress's relative order, each on its own line: the
     * {@code wp-block-library-inline-css} element with the inline CSS of the registered block styles, the
     * {@code wp-block-library-theme-css} link when the theme supports {@code wp-block-styles}, then the two
     * {@code wp-fonts-local} elements (the merged settings' font faces, then the theme style variations'); each left
     * out when it prints nothing. WordPress's core style sheets are not among them. {@code ""} when there is none, as
     * for a theme without block styles, {@code wp-block-styles} or fonts.
     */
    default String iframeStyles(String siteUrl) {
        Objects.requireNonNull(siteUrl, "siteUrl");
        return "";
    }

    /**
     * The {@code wp.blocks.registerBlockStyle} calls of the block editor, in the order of WordPress's block style
     * registry: each block type where its first style was registered, its styles in registration order (the styles
     * the theme and its parent declare, then those the theme's style partials register, a style registered again
     * keeping its first place with the later values); none for a theme without block styles.
     */
    default List<BlockStyleRegistration> declaredBlockStyles() {
        return List.of();
    }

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

    /**
     * One {@code wp.blocks.registerBlockStyle(block, style)} call.
     *
     * @param block the block type's name
     * @param style the style as WordPress passes it: an object with its {@code name} and its {@code label}
     */
    record BlockStyleRegistration(String block, JsonNode style) {
        public BlockStyleRegistration {
            Objects.requireNonNull(block, "block");
            Objects.requireNonNull(style, "style");
        }
    }
}
