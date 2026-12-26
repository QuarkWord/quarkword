package org.quarkword.globalstyles;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.List;
import java.util.Optional;
import org.quarkword.core.PostId;
import org.quarkword.lib.wpthemejson.Origin;
import org.quarkword.lib.wpthemejson.StyleVariation;
import org.quarkword.lib.wpthemejson.ThemeJson;
import org.quarkword.lib.wpthemejson.ThemeJsonEnvironment;

/**
 * One site's resolved global styles at one moment; immutable. Only the resolver makes one: until it exists no
 * instance can be made, and the methods below describe what each answers.
 */
public final class ResolvedStyles {

    private ResolvedStyles() {}

    /** The stylesheet of the theme the styles were resolved for. */
    public String stylesheet() {
        throw unresolved();
    }

    /** The environment the documents were built with: the block types, the registered block styles, the caps. */
    public ThemeJsonEnvironment environment() {
        throw unresolved();
    }

    /** WordPress's {@code get_merged_data()}: every origin merged. */
    public ThemeJson merged() {
        throw unresolved();
    }

    /** WordPress's {@code get_merged_data(upTo)}: the origins up to {@code upTo} merged. */
    public ThemeJson merged(Origin upTo) {
        throw unresolved();
    }

    /** WordPress's {@code wp_get_global_settings()}, a copy. */
    public JsonNode settings() {
        throw unresolved();
    }

    /** WordPress's {@code wp_get_global_styles()}, a copy. */
    public JsonNode styles() {
        throw unresolved();
    }

    /** WordPress's {@code wp_theme_has_theme_json()}. */
    public boolean themeHasThemeJson() {
        throw unresolved();
    }

    /** WordPress's {@code wp_is_block_theme()}. */
    public boolean blockTheme() {
        throw unresolved();
    }

    /** WordPress's {@code get_style_variations('theme')}. */
    public List<StyleVariation> styleVariations() {
        throw unresolved();
    }

    /** The user global styles post the styles were resolved with, when the site has one. */
    public Optional<PostId> userPostId() {
        throw unresolved();
    }

    /** The merged document with {@code file:./} background images resolved for {@code siteUrl}, for the stylesheet. */
    public ThemeJson mergedWithThemeFileUris(String siteUrl) {
        throw unresolved();
    }

    private static UnsupportedOperationException unresolved() {
        return new UnsupportedOperationException("global styles are not resolved yet");
    }
}
