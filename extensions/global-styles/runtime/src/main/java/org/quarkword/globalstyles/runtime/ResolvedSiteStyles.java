package org.quarkword.globalstyles.runtime;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.ArrayList;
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
import org.quarkword.lib.wpthemejson.EditorStyle;
import org.quarkword.lib.wpthemejson.FontFaces;
import org.quarkword.lib.wpthemejson.FontFamilies;
import org.quarkword.lib.wpthemejson.GlobalStylesheet;
import org.quarkword.lib.wpthemejson.Origin;
import org.quarkword.lib.wpthemejson.Partials;
import org.quarkword.lib.wpthemejson.StyleVariation;
import org.quarkword.lib.wpthemejson.ThemeFileUris;
import org.quarkword.lib.wpthemejson.ThemeJson;
import org.quarkword.lib.wpthemejson.ThemeJsonEnvironment;

/**
 * The resolver's {@link ResolvedStyles}: one site's resolution with the front styles it keeps per page address and the
 * block editor entries it keeps per editor address, each in a bound of its own. The resolver is told of each build and
 * of the characters both kinds then hold together, so it weighs its cache entry again and logs the build's notices
 * once.
 */
public final class ResolvedSiteStyles implements ResolvedStyles {

    /** The most page addresses whose front styles are kept. */
    public static final int FRONT_ADDRESSES = 4;

    /** The most editor addresses whose block editor entries are kept, apart from the page addresses. */
    public static final int EDITOR_ADDRESSES = 4;

    /** Told of each front styles build. */
    @FunctionalInterface
    public interface FrontBuilt {

        /**
         * The front styles {@code front} were just built for pages of {@code siteUrl}; {@code keptCharacters} is the
         * characters the kept front styles and editor entries hold together (an address dropped to make room left
         * out), 0 when the styles keep none. Styles that keep them call it while locked, so the calls come in order.
         */
        void built(String siteUrl, FrontStyles front, long keptCharacters);
    }

    /** Told of each build of the block editor entries. */
    @FunctionalInterface
    public interface EditorBuilt {

        /**
         * The block editor entries for {@code siteUrl} were just built, raising {@code warnings};
         * {@code keptCharacters} is as for {@link FrontBuilt#built}.
         */
        void built(String siteUrl, List<String> warnings, long keptCharacters);
    }

    private final SiteResolution resolution;
    private final boolean blockTheme;
    private final boolean disableLayoutStyles;
    private final ThemeSourceFiles files;
    private final boolean keep;
    private final FrontBuilt frontBuilt;
    private final EditorBuilt editorBuilt;

    /** Guards {@link #front} and {@link #editor}. */
    private final Object lock = new Object();

    /** The front styles by page address, the least recently used first. */
    private final Map<String, FrontStyles> front = new LinkedHashMap<>(8, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, FrontStyles> eldest) {
            return size() > FRONT_ADDRESSES;
        }
    };

    /** The block editor entries by editor address, the least recently used first. */
    private final Map<String, List<EditorStyle>> editor = new LinkedHashMap<>(8, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, List<EditorStyle>> eldest) {
            return size() > EDITOR_ADDRESSES;
        }
    };

    private ResolvedSiteStyles(
            SiteResolution resolution,
            boolean blockTheme,
            boolean disableLayoutStyles,
            ThemeSourceFiles files,
            boolean keep,
            FrontBuilt frontBuilt,
            EditorBuilt editorBuilt) {
        this.resolution = Objects.requireNonNull(resolution, "resolution");
        this.blockTheme = blockTheme;
        this.disableLayoutStyles = disableLayoutStyles;
        this.files = Objects.requireNonNull(files, "files");
        this.keep = keep;
        this.frontBuilt = Objects.requireNonNull(frontBuilt, "frontBuilt");
        this.editorBuilt = Objects.requireNonNull(editorBuilt, "editorBuilt");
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
     * front styles and editor entries hold together each time either is built and kept (an address dropped to make
     * room included), while the styles are locked, so the calls come in order.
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
                (siteUrl, built, characters) -> kept.accept(characters),
                (siteUrl, warnings, characters) -> kept.accept(characters));
    }

    /**
     * As {@link #of(SiteResolution, boolean, boolean, ThemeSourceFiles)}; {@code frontBuilt} is told of each front
     * styles build, with the characters the kept front styles and editor entries then hold together; editor builds are
     * counted but not told.
     */
    public static ResolvedSiteStyles of(
            SiteResolution resolution,
            boolean blockTheme,
            boolean disableLayoutStyles,
            ThemeSourceFiles files,
            FrontBuilt frontBuilt) {
        return of(resolution, blockTheme, disableLayoutStyles, files, frontBuilt, (siteUrl, warnings, kept) -> {});
    }

    /**
     * As {@link #of(SiteResolution, boolean, boolean, ThemeSourceFiles)}; {@code frontBuilt} and {@code editorBuilt}
     * are told of each build, with the characters the kept front styles and editor entries then hold together: the
     * resolver weighs its cache entry again with them and logs the build's notices.
     */
    public static ResolvedSiteStyles of(
            SiteResolution resolution,
            boolean blockTheme,
            boolean disableLayoutStyles,
            ThemeSourceFiles files,
            FrontBuilt frontBuilt,
            EditorBuilt editorBuilt) {
        return new ResolvedSiteStyles(
                resolution, blockTheme, disableLayoutStyles, files, true, frontBuilt, editorBuilt);
    }

    /**
     * Styles the resolver may serve more than one site (a theme's own styles without user data): their front styles
     * and editor entries are built on each call and never kept, so no site reads what a read for another built, and
     * they hold nothing beyond their resolution. {@code frontBuilt} is told of each front build, with 0 kept
     * characters.
     */
    public static ResolvedSiteStyles shared(
            SiteResolution resolution,
            boolean blockTheme,
            boolean disableLayoutStyles,
            ThemeSourceFiles files,
            FrontBuilt frontBuilt) {
        return shared(resolution, blockTheme, disableLayoutStyles, files, frontBuilt, (siteUrl, warnings, kept) -> {});
    }

    /**
     * As {@link #shared(SiteResolution, boolean, boolean, ThemeSourceFiles, FrontBuilt)}; {@code editorBuilt} is told
     * of each editor build, with 0 kept characters.
     */
    public static ResolvedSiteStyles shared(
            SiteResolution resolution,
            boolean blockTheme,
            boolean disableLayoutStyles,
            ThemeSourceFiles files,
            FrontBuilt frontBuilt,
            EditorBuilt editorBuilt) {
        return new ResolvedSiteStyles(
                resolution, blockTheme, disableLayoutStyles, files, false, frontBuilt, editorBuilt);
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
    public boolean hasBlockStyle(String block, String name) {
        if (block == null || name == null) {
            return false;
        }
        List<String> names = resolution.bundle().blockStyleRegistry().get(block);
        return names != null && names.contains(name);
    }

    @Override
    public Map<String, List<BlockStyleLabel>> blockStylePartials() {
        Map<String, List<BlockStyleLabel>> out = new LinkedHashMap<>();
        resolution.bundle().partials().byBlock().forEach((block, styles) -> {
            List<BlockStyleLabel> labels = new ArrayList<>(styles.size());
            for (Partials.PartialStyle style : styles) {
                labels.add(new BlockStyleLabel(style.name(), style.label()));
            }
            out.put(block, List.copyOf(labels));
        });
        return Collections.unmodifiableMap(out);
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
    public String variationFontFaces(String siteUrl) {
        return FontFaces.element(FontFamilies.fromVariations(styleVariations(), themeFileUri(siteUrl)));
    }

    @Override
    public FrontStyles front(String siteUrl) {
        Objects.requireNonNull(siteUrl, "siteUrl");
        if (!keep) {
            FrontStyles built = FrontStyles.of(this, siteUrl);
            frontBuilt.built(siteUrl, built, 0);
            return built;
        }
        synchronized (lock) {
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

    @Override
    public List<EditorStyle> editorEntries(String siteUrl) {
        Objects.requireNonNull(siteUrl, "siteUrl");
        if (!keep) {
            GlobalStylesheet.EditorEntries built = buildEditor(siteUrl);
            editorBuilt.built(siteUrl, built.warnings(), 0);
            return built.entries();
        }
        synchronized (lock) {
            List<EditorStyle> kept = editor.get(siteUrl);
            if (kept != null) {
                return kept;
            }
            GlobalStylesheet.EditorEntries built = buildEditor(siteUrl);
            editor.put(siteUrl, built.entries());
            editorBuilt.built(siteUrl, built.warnings(), keptCharacters());
            return built.entries();
        }
    }

    private GlobalStylesheet.EditorEntries buildEditor(String siteUrl) {
        return GlobalStylesheet.editorEntries(mergedWithThemeFileUris(siteUrl), callerFacts());
    }

    /** The characters the kept front styles and editor entries hold together; called while locked. */
    private long keptCharacters() {
        long characters = 0;
        for (FrontStyles styles : front.values()) {
            characters += styles.characters();
        }
        for (List<EditorStyle> entries : editor.values()) {
            for (EditorStyle entry : entries) {
                characters += entry.css().length() + entry.type().length();
            }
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
