package org.quarkword.globalstyles;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import org.quarkword.core.PostId;
import org.quarkword.lib.wpthemejson.CallerFacts;
import org.quarkword.lib.wpthemejson.EditorStyle;
import org.quarkword.lib.wpthemejson.FontFaces;
import org.quarkword.lib.wpthemejson.GlobalStylesheet;
import org.quarkword.lib.wpthemejson.Origin;
import org.quarkword.lib.wpthemejson.StyleVariation;
import org.quarkword.lib.wpthemejson.ThemeJson;
import org.quarkword.lib.wpthemejson.ThemeJsonEnvironment;

/**
 * One site's resolved global styles at one moment; immutable apart from the front styles it keeps per page address
 * ({@link #front}) and the block editor entries it keeps per editor address ({@link #editorEntries}). The resolver
 * makes one per site and theme and keeps it until the site's styles change, so what it keeps goes with it; sites never
 * share one. A theme's own styles without user data, which the resolver serves outside a site, keep nothing: they
 * build on each call. Every tree it returns is a copy.
 */
public interface ResolvedStyles {

    /**
     * A block style a theme's style partial registers, with its label ({@code wp.blocks.registerBlockStyle}'s
     * {@code name} and {@code label}).
     *
     * @param name the style name
     * @param label the partial's title
     */
    record BlockStyleLabel(String name, String label) {

        public BlockStyleLabel {
            Objects.requireNonNull(name, "name");
            Objects.requireNonNull(label, "label");
        }
    }

    /** The stylesheet of the theme the styles were resolved for. */
    String stylesheet();

    /** The environment the documents were built with: the block types, the registered block styles, the caps. */
    ThemeJsonEnvironment environment();

    /**
     * WordPress's block style registry once the theme has loaded: per block type, the names the theme's code declared,
     * then those its style partials registered, in registration order; never a type's {@code block.json} styles. A
     * copy.
     */
    Map<String, List<String>> blockStyleRegistry();

    /**
     * Whether {@link #blockStyleRegistry()} lists the style {@code name} for the block type {@code block}, without
     * copying the registry.
     */
    boolean hasBlockStyle(String block, String name);

    /**
     * The block styles the theme's style partials register, per block type in registration order, each with its
     * label; the theme's declared styles are not among them. Unmodifiable.
     */
    Map<String, List<BlockStyleLabel>> blockStylePartials();

    /** WordPress's {@code get_merged_data()}: every origin merged. */
    ThemeJson merged();

    /** WordPress's {@code get_merged_data(upTo)}: the origins up to {@code upTo} merged. */
    ThemeJson merged(Origin upTo);

    /** WordPress's {@code wp_get_global_settings()}, a copy. */
    JsonNode settings();

    /** WordPress's {@code wp_get_global_styles()}, a copy. */
    JsonNode styles();

    /** WordPress's {@code wp_theme_has_theme_json()}. */
    boolean themeHasThemeJson();

    /** WordPress's {@code wp_is_block_theme()}. */
    boolean blockTheme();

    /**
     * What the stylesheet writer reads of the theme: whether it is a block theme, WordPress's
     * {@code wp_theme_has_theme_json()}, and {@code current_theme_supports('disable-layout-styles')}.
     */
    CallerFacts callerFacts();

    /** WordPress's {@code get_style_variations('theme')}. */
    List<StyleVariation> styleVariations();

    /** The user global styles post the styles were resolved with, when the site has one. */
    Optional<PostId> userPostId();

    /** The merged document with {@code file:./} background images resolved for {@code siteUrl}, for the stylesheet. */
    ThemeJson mergedWithThemeFileUris(String siteUrl);

    /**
     * WordPress's {@code wp_get_global_stylesheet()} for pages of {@code siteUrl}: the variables, the styles and the
     * preset classes. Computed on each call, never kept.
     */
    String stylesheet(String siteUrl);

    /**
     * WordPress's {@code wp_print_font_faces()} for pages of {@code siteUrl}: the faces of the font families of
     * {@link #settings()} (every origin, duplicates kept), each {@code file:./} source resolved to the theme's file URL
     * for that address ({@code get_theme_file_uri}, the child's file when it has one, without a version), with the
     * notices of the faces WordPress leaves out. {@link FontFaces#element(FontFaces.Result)} gives the element.
     * Computed on each call, never kept.
     */
    FontFaces.Result fontFaces(String siteUrl);

    /**
     * WordPress's {@code wp_print_font_faces_from_style_variations()} for {@code siteUrl}: the {@code wp-fonts-local}
     * element of the font faces of every theme style variation's families (block style partials left out, no
     * de-duplication), each {@code file:./} source resolved as {@link #fontFaces} resolves it; {@code ""} when no face
     * prints. Computed on each call, never kept.
     */
    String variationFontFaces(String siteUrl);

    /**
     * The front styles for pages of {@code siteUrl}, built on first use and kept with these styles: at most four
     * addresses, the least recently used dropped first. A build holds the styles' lock, so an address is built once
     * however many pages ask for it at the same time. A theme's own styles without user data build them on each call
     * and keep none.
     */
    FrontStyles front(String siteUrl);

    /**
     * The block editor's global styles entries for {@code siteUrl} ({@link GlobalStylesheet#editorEntries} of
     * {@link #mergedWithThemeFileUris}), built on first use and kept with these styles apart from the front styles: at
     * most four editor addresses, the least recently used dropped first, never a page address's front styles. A
     * theme's own styles without user data build them on each call and keep none.
     */
    List<EditorStyle> editorEntries(String siteUrl);
}
