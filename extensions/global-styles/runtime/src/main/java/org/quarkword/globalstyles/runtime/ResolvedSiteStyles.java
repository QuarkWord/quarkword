package org.quarkword.globalstyles.runtime;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.LongConsumer;
import java.util.function.UnaryOperator;
import org.quarkword.core.PostId;
import org.quarkword.globalstyles.FrontStyles;
import org.quarkword.globalstyles.ResolvedStyles;
import org.quarkword.globalstyles.ThemeSourceFiles;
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
 * The resolver's {@link ResolvedStyles}: one site's resolution with the front styles it keeps per page address. The
 * resolver is told of each build and of the characters the kept front styles then hold, so it weighs its cache entry
 * again and logs the build's notices once.
 */
public final class ResolvedSiteStyles implements ResolvedStyles {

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
    private final boolean keep;
    private final FrontBuilt frontBuilt;

    /** The front styles by page address, the least recently used first; guarded by itself. */
    private final Map<String, FrontStyles> front = new LinkedHashMap<>(8, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, FrontStyles> eldest) {
            return size() > FRONT_ADDRESSES;
        }
    };

    private ResolvedSiteStyles(
            SiteResolution resolution,
            boolean blockTheme,
            boolean disableLayoutStyles,
            ThemeSourceFiles files,
            boolean keep,
            FrontBuilt frontBuilt) {
        this.resolution = Objects.requireNonNull(resolution, "resolution");
        this.blockTheme = blockTheme;
        this.disableLayoutStyles = disableLayoutStyles;
        this.files = Objects.requireNonNull(files, "files");
        this.keep = keep;
        this.frontBuilt = Objects.requireNonNull(frontBuilt, "frontBuilt");
    }

    /**
     * The styles of {@code resolution}, for a theme that is a block theme when {@code blockTheme} is set, whose file
     * URLs {@code files} gives, and that does not disable layout styles.
     */
    public static ResolvedSiteStyles of(SiteResolution resolution, boolean blockTheme, ThemeSourceFiles files) {
        return of(resolution, blockTheme, false, files, kept -> {});
    }

    /**
     * The styles of {@code resolution}, for a theme that is a block theme when {@code blockTheme} is set, that
     * declares the {@code disable-layout-styles} theme support when {@code disableLayoutStyles} is set, and whose file
     * URLs {@code files} gives.
     */
    public static ResolvedSiteStyles of(
            SiteResolution resolution, boolean blockTheme, boolean disableLayoutStyles, ThemeSourceFiles files) {
        return of(resolution, blockTheme, disableLayoutStyles, files, kept -> {});
    }

    /**
     * As {@link #of(SiteResolution, boolean, boolean, ThemeSourceFiles)}; {@code kept} is told the characters the kept
     * front styles hold together each time a page address's front styles are built and kept (an address dropped to
     * make room included), while the styles are locked, so the calls come in order: the resolver weighs its cache
     * entry again with it.
     */
    public static ResolvedSiteStyles of(
            SiteResolution resolution,
            boolean blockTheme,
            boolean disableLayoutStyles,
            ThemeSourceFiles files,
            LongConsumer kept) {
        Objects.requireNonNull(kept, "kept");
        return of(
                resolution,
                blockTheme,
                disableLayoutStyles,
                files,
                (siteUrl, front, characters) -> kept.accept(characters));
    }

    /**
     * As {@link #of(SiteResolution, boolean, boolean, ThemeSourceFiles)}; {@code frontBuilt} is told of each front
     * styles build, with the characters the kept front styles then hold together: the resolver weighs its cache entry
     * again with them and logs the build's notices.
     */
    public static ResolvedSiteStyles of(
            SiteResolution resolution,
            boolean blockTheme,
            boolean disableLayoutStyles,
            ThemeSourceFiles files,
            FrontBuilt frontBuilt) {
        return new ResolvedSiteStyles(resolution, blockTheme, disableLayoutStyles, files, true, frontBuilt);
    }

    /**
     * Styles the resolver may serve more than one site (a theme's own styles without user data): their front styles
     * are built on each call and never kept, so no site reads front styles a read for another built, and they hold
     * nothing beyond their resolution. {@code frontBuilt} is told of each build, with 0 kept characters.
     */
    public static ResolvedSiteStyles shared(
            SiteResolution resolution,
            boolean blockTheme,
            boolean disableLayoutStyles,
            ThemeSourceFiles files,
            FrontBuilt frontBuilt) {
        return new ResolvedSiteStyles(resolution, blockTheme, disableLayoutStyles, files, false, frontBuilt);
    }

    @Override
    public String stylesheet() {
        return resolution.bundle().stylesheet();
    }

    @Override
    public ThemeJsonEnvironment environment() {
        return resolution.bundle().environment();
    }

    @Override
    public Map<String, List<String>> blockStyleRegistry() {
        return Collections.unmodifiableMap(
                new LinkedHashMap<>(resolution.bundle().blockStyleRegistry()));
    }

    @Override
    public ThemeJson merged() {
        return resolution.merged();
    }

    @Override
    public ThemeJson merged(Origin upTo) {
        return resolution.merged(upTo);
    }

    @Override
    public JsonNode settings() {
        return resolution.settings();
    }

    @Override
    public JsonNode styles() {
        return resolution.styles();
    }

    @Override
    public boolean themeHasThemeJson() {
        return resolution.bundle().themeHasThemeJson();
    }

    @Override
    public boolean blockTheme() {
        return blockTheme;
    }

    @Override
    public CallerFacts callerFacts() {
        return new CallerFacts(blockTheme, themeHasThemeJson(), disableLayoutStyles);
    }

    @Override
    public List<StyleVariation> styleVariations() {
        return resolution.bundle().styleVariations();
    }

    @Override
    public Optional<PostId> userPostId() {
        return resolution.userPostId();
    }

    @Override
    public ThemeJson mergedWithThemeFileUris(String siteUrl) {
        return ThemeFileUris.resolve(merged(), themeFileUri(siteUrl));
    }

    @Override
    public String stylesheet(String siteUrl) {
        return GlobalStylesheet.of(mergedWithThemeFileUris(siteUrl), Set.of(), callerFacts())
                .css();
    }

    @Override
    public FontFaces.Result fontFaces(String siteUrl) {
        return FontFaces.write(FontFamilies.fromSettings(settings(), themeFileUri(siteUrl)));
    }

    @Override
    public FrontStyles front(String siteUrl) {
        Objects.requireNonNull(siteUrl, "siteUrl");
        if (!keep) {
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
            frontBuilt.built(siteUrl, built, keptCharacters());
            return built;
        }
    }

    /** The characters the kept front styles hold together; called while locked. */
    private long keptCharacters() {
        long characters = 0;
        for (FrontStyles styles : front.values()) {
            characters += styles.characters();
        }
        return characters;
    }

    /** {@code get_theme_file_uri} of the styles' theme for {@code siteUrl}. */
    private UnaryOperator<String> themeFileUri(String siteUrl) {
        Objects.requireNonNull(siteUrl, "siteUrl");
        String stylesheet = stylesheet();
        return path -> files.themeFileUri(stylesheet, siteUrl, path);
    }
}
