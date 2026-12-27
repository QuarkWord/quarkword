package org.quarkword.globalstyles;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import org.quarkword.core.PostId;
import org.quarkword.globalstyles.runtime.SiteResolution;
import org.quarkword.lib.wpthemejson.Origin;
import org.quarkword.lib.wpthemejson.StyleVariation;
import org.quarkword.lib.wpthemejson.ThemeFileUris;
import org.quarkword.lib.wpthemejson.ThemeJson;
import org.quarkword.lib.wpthemejson.ThemeJsonEnvironment;

/**
 * One site's resolved global styles at one moment; immutable. The resolver makes one per site and theme and keeps it
 * until the site's styles change; every tree it returns is a copy.
 */
public final class ResolvedStyles {

    private final SiteResolution resolution;
    private final boolean blockTheme;
    private final ThemeSourceFiles files;

    private ResolvedStyles(SiteResolution resolution, boolean blockTheme, ThemeSourceFiles files) {
        this.resolution = resolution;
        this.blockTheme = blockTheme;
        this.files = files;
    }

    /**
     * The styles of {@code resolution}, for a theme that is a block theme when {@code blockTheme} is set, whose file
     * URLs {@code files} gives.
     */
    public static ResolvedStyles of(SiteResolution resolution, boolean blockTheme, ThemeSourceFiles files) {
        Objects.requireNonNull(resolution, "resolution");
        Objects.requireNonNull(files, "files");
        return new ResolvedStyles(resolution, blockTheme, files);
    }

    /** The stylesheet of the theme the styles were resolved for. */
    public String stylesheet() {
        return resolution.bundle().stylesheet();
    }

    /** The environment the documents were built with: the block types, the registered block styles, the caps. */
    public ThemeJsonEnvironment environment() {
        return resolution.bundle().environment();
    }

    /** WordPress's {@code get_merged_data()}: every origin merged. */
    public ThemeJson merged() {
        return resolution.merged();
    }

    /** WordPress's {@code get_merged_data(upTo)}: the origins up to {@code upTo} merged. */
    public ThemeJson merged(Origin upTo) {
        return resolution.merged(upTo);
    }

    /** WordPress's {@code wp_get_global_settings()}, a copy. */
    public JsonNode settings() {
        return resolution.settings();
    }

    /** WordPress's {@code wp_get_global_styles()}, a copy. */
    public JsonNode styles() {
        return resolution.styles();
    }

    /** WordPress's {@code wp_theme_has_theme_json()}. */
    public boolean themeHasThemeJson() {
        return resolution.bundle().themeHasThemeJson();
    }

    /** WordPress's {@code wp_is_block_theme()}. */
    public boolean blockTheme() {
        return blockTheme;
    }

    /** WordPress's {@code get_style_variations('theme')}. */
    public List<StyleVariation> styleVariations() {
        return resolution.bundle().styleVariations();
    }

    /** The user global styles post the styles were resolved with, when the site has one. */
    public Optional<PostId> userPostId() {
        return resolution.userPostId();
    }

    /** The merged document with {@code file:./} background images resolved for {@code siteUrl}, for the stylesheet. */
    public ThemeJson mergedWithThemeFileUris(String siteUrl) {
        Objects.requireNonNull(siteUrl, "siteUrl");
        String stylesheet = stylesheet();
        return ThemeFileUris.resolve(merged(), path -> files.themeFileUri(stylesheet, siteUrl, path));
    }
}
