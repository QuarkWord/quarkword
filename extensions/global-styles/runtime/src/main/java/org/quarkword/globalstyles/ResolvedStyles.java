package org.quarkword.globalstyles;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.LongConsumer;
import org.quarkword.core.PostId;
import org.quarkword.globalstyles.runtime.SiteResolution;
import org.quarkword.lib.wpthemejson.CallerFacts;
import org.quarkword.lib.wpthemejson.FontFaces;
import org.quarkword.lib.wpthemejson.FontFamilies;
import org.quarkword.lib.wpthemejson.GlobalStylesheet;
import org.quarkword.lib.wpthemejson.Origin;
import org.quarkword.lib.wpthemejson.StyleVariation;
import org.quarkword.lib.wpthemejson.ThemeFileUris;
import org.quarkword.lib.wpthemejson.ThemeJson;
import org.quarkword.lib.wpthemejson.ThemeJsonEnvironment;

/**
 * One site's resolved global styles at one moment; immutable apart from the front styles it keeps per page address
 * ({@link #front}). The resolver makes one per site and theme and keeps it until the site's styles change, so the
 * front styles go with it; sites never share one. A theme's own styles without user data, which the resolver serves
 * outside a site, keep no front styles ({@link #shared}). Every tree it returns is a copy.
 */
public final class ResolvedStyles {

    /** The most page addresses whose front styles are kept. */
    public static final int FRONT_ADDRESSES = 4;

    /** Told of each front styles build. */
    @FunctionalInterface
    public interface FrontBuilt {

        /**
         * The front styles {@code front} were just built for pages of {@code siteUrl}; {@code keptCharacters} is the
         * characters the kept front styles hold together (an address dropped to make room left out), 0 when the
         * styles keep none. Styles that keep front styles call it while locked, so the calls come in order.
         */
        void built(String siteUrl, FrontStyles front, long keptCharacters);
    }

    private final SiteResolution resolution;
    private final boolean blockTheme;
    private final boolean disableLayoutStyles;
    private final ThemeSourceFiles files;
    private final boolean keepFront;
    private final FrontBuilt frontBuilt;

    /** The front styles by page address, the least recently used first; guarded by itself. */
    private final Map<String, FrontStyles> front = new LinkedHashMap<>(8, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, FrontStyles> eldest) {
            return size() > FRONT_ADDRESSES;
        }
    };

    private ResolvedStyles(
            SiteResolution resolution,
            boolean blockTheme,
            boolean disableLayoutStyles,
            ThemeSourceFiles files,
            boolean keepFront,
            FrontBuilt frontBuilt) {
        this.resolution = Objects.requireNonNull(resolution, "resolution");
        this.blockTheme = blockTheme;
        this.disableLayoutStyles = disableLayoutStyles;
        this.files = Objects.requireNonNull(files, "files");
        this.keepFront = keepFront;
        this.frontBuilt = Objects.requireNonNull(frontBuilt, "frontBuilt");
    }

    /**
     * The styles of {@code resolution}, for a theme that is a block theme when {@code blockTheme} is set, whose file
     * URLs {@code files} gives, and that does not disable layout styles.
     */
    public static ResolvedStyles of(SiteResolution resolution, boolean blockTheme, ThemeSourceFiles files) {
        return of(resolution, blockTheme, false, files, kept -> {});
    }

    /**
     * The styles of {@code resolution}, for a theme that is a block theme when {@code blockTheme} is set, that
     * declares the {@code disable-layout-styles} theme support when {@code disableLayoutStyles} is set, and whose file
     * URLs {@code files} gives.
     */
    public static ResolvedStyles of(
            SiteResolution resolution, boolean blockTheme, boolean disableLayoutStyles, ThemeSourceFiles files) {
        return of(resolution, blockTheme, disableLayoutStyles, files, kept -> {});
    }

    /**
     * As {@link #of(SiteResolution, boolean, boolean, ThemeSourceFiles)}; {@code frontKept} is told the characters
     * the kept front styles hold together each time a page address's front styles are built and kept (an address
     * dropped to make room included), while the styles are locked, so the calls come in order: the resolver weighs
     * its cache entry again with it.
     */
    public static ResolvedStyles of(
            SiteResolution resolution,
            boolean blockTheme,
            boolean disableLayoutStyles,
            ThemeSourceFiles files,
            LongConsumer frontKept) {
        Objects.requireNonNull(frontKept, "frontKept");
        return of(resolution, blockTheme, disableLayoutStyles, files, (siteUrl, front, kept) -> frontKept.accept(kept));
    }

    /**
     * As {@link #of(SiteResolution, boolean, boolean, ThemeSourceFiles)}; {@code frontBuilt} is told of each front
     * styles build, with the characters the kept front styles then hold together: the resolver weighs its cache entry
     * again with them and logs the build's notices.
     */
    public static ResolvedStyles of(
            SiteResolution resolution,
            boolean blockTheme,
            boolean disableLayoutStyles,
            ThemeSourceFiles files,
            FrontBuilt frontBuilt) {
        return new ResolvedStyles(resolution, blockTheme, disableLayoutStyles, files, true, frontBuilt);
    }

    /**
     * Styles the resolver may serve more than one site (a theme's own styles without user data): their front styles
     * are built on each call and never kept, so no site reads front styles a read for another built, and they hold
     * nothing beyond their resolution. {@code frontBuilt} is told of each build, with 0 kept characters.
     */
    public static ResolvedStyles shared(
            SiteResolution resolution,
            boolean blockTheme,
            boolean disableLayoutStyles,
            ThemeSourceFiles files,
            FrontBuilt frontBuilt) {
        return new ResolvedStyles(resolution, blockTheme, disableLayoutStyles, files, false, frontBuilt);
    }

    /** The stylesheet of the theme the styles were resolved for. */
    public String stylesheet() {
        return resolution.bundle().stylesheet();
    }

    /** The environment the documents were built with: the block types, the registered block styles, the caps. */
    public ThemeJsonEnvironment environment() {
        return resolution.bundle().environment();
    }

    /**
     * WordPress's block style registry once the theme has loaded: per block type, the names the theme's code declared,
     * then those its style partials registered, in registration order; never a type's {@code block.json} styles. A
     * copy.
     */
    public Map<String, List<String>> blockStyleRegistry() {
        return Collections.unmodifiableMap(
                new LinkedHashMap<>(resolution.bundle().blockStyleRegistry()));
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

    /**
     * What the stylesheet writer reads of the theme: whether it is a block theme, WordPress's
     * {@code wp_theme_has_theme_json()}, and {@code current_theme_supports('disable-layout-styles')}.
     */
    public CallerFacts callerFacts() {
        return new CallerFacts(blockTheme, themeHasThemeJson(), disableLayoutStyles);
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

    /**
     * WordPress's {@code wp_get_global_stylesheet()} for pages of {@code siteUrl}: the variables, the styles and the
     * preset classes. Computed on each call, never kept.
     */
    public String stylesheet(String siteUrl) {
        return GlobalStylesheet.of(mergedWithThemeFileUris(siteUrl), Set.of(), callerFacts())
                .css();
    }

    /**
     * WordPress's {@code wp_print_font_faces()} for pages of {@code siteUrl}: the faces of the font families of
     * {@link #settings()} (every origin, duplicates kept), each {@code file:./} source resolved to the theme's file URL
     * for that address ({@code get_theme_file_uri}, the child's file when it has one, without a version), with the
     * notices of the faces WordPress leaves out. {@link FontFaces#element(FontFaces.Result)} gives the element.
     * Computed on each call, never kept.
     */
    public FontFaces.Result fontFaces(String siteUrl) {
        Objects.requireNonNull(siteUrl, "siteUrl");
        String stylesheet = stylesheet();
        return FontFaces.write(
                FontFamilies.fromSettings(settings(), path -> files.themeFileUri(stylesheet, siteUrl, path)));
    }

    /**
     * The front styles for pages of {@code siteUrl}, built on first use and kept with these styles: at most
     * {@value #FRONT_ADDRESSES} addresses, the least recently used dropped first. A build holds the styles' lock, so
     * an address is built once however many pages ask for it at the same time. Styles made with {@link #shared}
     * build them on each call and keep none.
     */
    public FrontStyles front(String siteUrl) {
        Objects.requireNonNull(siteUrl, "siteUrl");
        if (!keepFront) {
            FrontStyles built = FrontStyles.of(this, siteUrl);
            frontBuilt.built(siteUrl, built, 0);
            return built;
        }
        synchronized (front) {
            FrontStyles kept = front.get(siteUrl);
            if (kept != null) {
                return kept;
            }
            FrontStyles built = FrontStyles.of(this, siteUrl);
            front.put(siteUrl, built);
            long characters = 0;
            for (FrontStyles styles : front.values()) {
                characters += styles.characters();
            }
            frontBuilt.built(siteUrl, built, characters);
            return built;
        }
    }
}
