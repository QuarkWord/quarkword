package org.quarkword.globalstyles;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.quarkword.core.PostId;
import org.quarkword.lib.wpthemejson.CallerFacts;
import org.quarkword.lib.wpthemejson.FontFaces;
import org.quarkword.lib.wpthemejson.Origin;
import org.quarkword.lib.wpthemejson.StyleVariation;
import org.quarkword.lib.wpthemejson.ThemeJson;
import org.quarkword.lib.wpthemejson.ThemeJsonEnvironment;

/**
 * One site's resolved global styles at one moment; immutable apart from the front styles it keeps per page address
 * ({@link #front}). The resolver makes one per site and theme and keeps it until the site's styles change, so the
 * front styles go with it; sites never share one. A theme's own styles without user data, which the resolver serves
 * outside a site, keep no front styles. Every tree it returns is a copy.
 */
public interface ResolvedStyles {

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
     * The front styles for pages of {@code siteUrl}, built on first use and kept with these styles: at most four
     * addresses, the least recently used dropped first. A build holds the styles' lock, so an address is built once
     * however many pages ask for it at the same time. A theme's own styles without user data build them on each call
     * and keep none.
     */
    FrontStyles front(String siteUrl);
}
