package org.quarkword.globalstyles.runtime;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.UnaryOperator;
import org.quarkword.core.theme.ThemeSupportSet;
import org.quarkword.globalstyles.ThemeSourceSet;
import org.quarkword.lib.wpthemejson.BlockTypeData;
import org.quarkword.lib.wpthemejson.Origin;
import org.quarkword.lib.wpthemejson.Partials;
import org.quarkword.lib.wpthemejson.PhpArrays;
import org.quarkword.lib.wpthemejson.StyleVariation;
import org.quarkword.lib.wpthemejson.StyleVariations;
import org.quarkword.lib.wpthemejson.ThemeJson;
import org.quarkword.lib.wpthemejson.ThemeJsonEnvironment;
import org.quarkword.lib.wpthemejson.ThemeJsonFiles;
import org.quarkword.lib.wpthemejson.ThemeJsonOrigins;
import org.quarkword.lib.wpthemejson.ThemeSources;
import org.quarkword.lib.wpthemejson.ThemeSupportsData;
import org.quarkword.lib.wpthemejson.UserDataLimits;
import org.quarkword.lib.wpthemejson.VariationFile;

/**
 * One installed theme's theme.json data, as WordPress builds it before any user data: the environment (block types,
 * the block styles the theme declares plus those its style partials register, the caps), the core, blocks and theme
 * origins, the merged data up to the theme origin and the theme's style variations. Immutable and shared by every site
 * using the theme: it holds no site data.
 */
public final class ThemeBundle {

    /** WordPress's text for a theme file that does not decode; the path and PHP's JSON error message follow. */
    static final String DECODE_WARNING = "Error when decoding a JSON file at path ";

    private static final JsonNodeFactory NODES = JsonNodeFactory.instance;

    private final String stylesheet;
    private final ThemeJsonEnvironment environment;
    private final ThemeJson core;
    private final ThemeJson blocks;
    private final ThemeJson theme;
    private final ThemeJson mergedUpToTheme;
    private final List<StyleVariation> styleVariations;
    private final Partials.Registrations partials;
    private final Map<String, List<String>> blockStyleRegistry;
    private final boolean themeHasThemeJson;
    private final List<String> warnings;

    private ThemeBundle(
            String stylesheet,
            ThemeJsonEnvironment environment,
            ThemeJson core,
            ThemeJson blocks,
            ThemeJson theme,
            ThemeJson mergedUpToTheme,
            List<StyleVariation> styleVariations,
            Partials.Registrations partials,
            Map<String, List<String>> blockStyleRegistry,
            boolean themeHasThemeJson,
            List<String> warnings) {
        this.stylesheet = stylesheet;
        this.environment = environment;
        this.core = core;
        this.blocks = blocks;
        this.theme = theme;
        this.mergedUpToTheme = mergedUpToTheme;
        this.styleVariations = List.copyOf(styleVariations);
        this.partials = partials;
        this.blockStyleRegistry = blockStyleRegistry;
        this.themeHasThemeJson = themeHasThemeJson;
        this.warnings = List.copyOf(warnings);
    }

    /**
     * Builds a theme's data in WordPress's order: the style variation files are listed once, with the block styles the
     * theme declares registered (so a partial's variation of a declared style survives), to find the block style
     * partials, which register their styles after the declared ones; the files are then listed again with that
     * registry (so a variation a partial registered survives in them), and the origins are built with it. The
     * theme origin merges the theme-supports object, the parent's {@code theme.json}, the theme's own and the
     * partials.
     *
     * @param sources what the theme holds
     * @param blocks the registered block types, in registration order
     * @param core the text of WordPress's core {@code theme.json}; without it the default origin is empty
     * @param sanitizeTitle WordPress's {@code sanitize_title}
     * @param limits the caps documents are read with ({@link UserDataLimits#none()} reads them as WordPress does)
     */
    public static ThemeBundle build(
            ThemeSourceSet sources,
            List<BlockTypeData> blocks,
            Optional<String> core,
            UnaryOperator<String> sanitizeTitle,
            UserDataLimits limits) {
        Objects.requireNonNull(sources, "sources");
        Objects.requireNonNull(blocks, "blocks");
        Objects.requireNonNull(core, "core");
        Objects.requireNonNull(sanitizeTitle, "sanitizeTitle");
        Objects.requireNonNull(limits, "limits");
        String childPrefix = "themes/" + sources.stylesheet();
        String parentPrefix = "themes/" + sources.template();
        Map<String, List<String>> declared = sources.declaredBlockStyles();

        ThemeJsonEnvironment bare =
                ThemeJsonEnvironment.of(blocks, sanitizeTitle).withLimits(limits);
        // WordPress's first listing already sees the styles the theme's code registered
        ThemeJsonEnvironment first = bare.withRegisteredStyles(declared);
        List<StyleVariation> firstListing =
                StyleVariations.list(first, sources.styles(), sources.parentStyles(), childPrefix, parentPrefix);
        Partials.Registrations registrations = Partials.registrations(firstListing, declared);
        Map<String, List<String>> registry = registrations.registry(declared);
        ThemeJsonEnvironment environment = bare.withRegisteredStyles(registry);
        List<StyleVariation> variations =
                StyleVariations.list(environment, sources.styles(), sources.parentStyles(), childPrefix, parentPrefix);

        ThemeJson supports =
                ThemeSupportsData.toThemeJson(environment, supportValues(sources.supports()), sources.hasThemeJson());
        ThemeJson coreOrigin = ThemeJsonOrigins.core(environment, core);
        ThemeJson blocksOrigin = ThemeJsonOrigins.blocks(environment);
        ThemeJson themeOrigin = ThemeJsonOrigins.theme(
                environment,
                new ThemeSources(
                        sources.themeJson(), sources.parentThemeJson(), Optional.of(supports), variations, Map.of()));
        ThemeJson merged = ThemeJsonOrigins.merged(
                coreOrigin,
                blocksOrigin,
                themeOrigin,
                environment.create(NODES.objectNode(), Origin.CUSTOM),
                Origin.THEME);

        Set<String> warnings = new LinkedHashSet<>();
        themeFileWarnings(sources, childPrefix, parentPrefix, warnings);
        variationFileWarnings(sources, childPrefix, parentPrefix, warnings);
        warnings.addAll(registrations.warnings());
        warnings.addAll(merged.warnings());
        return new ThemeBundle(
                sources.stylesheet(),
                environment,
                coreOrigin,
                blocksOrigin,
                themeOrigin,
                merged,
                variations,
                registrations,
                registry,
                sources.hasThemeJson(),
                new ArrayList<>(warnings));
    }

    /** {@code get_theme_support} of each supported feature, as {@link ThemeSupportsData} reads them. */
    private static Map<String, JsonNode> supportValues(ThemeSupportSet supports) {
        Map<String, JsonNode> values = new LinkedHashMap<>();
        for (String feature : supports.features()) {
            supports.get(feature).ifPresent(value -> values.put(feature, value));
        }
        return values;
    }

    /**
     * The theme's {@code theme.json} texts: a text that does not decode gives WordPress's warning, an object without
     * {@code version} (read as having no data) one of QuarkWord's. Each line names the file the text came from: a
     * child theme without a file of its own reads its parent's.
     */
    private static void themeFileWarnings(
            ThemeSourceSet sources, String childPrefix, String parentPrefix, Set<String> warnings) {
        String themeJsonPrefix = sources.themeJsonFromParent() ? parentPrefix : childPrefix;
        sources.themeJson().ifPresent(text -> fileWarnings(themeJsonPrefix + "/theme.json", text, warnings));
        sources.parentThemeJson().ifPresent(text -> fileWarnings(parentPrefix + "/theme.json", text, warnings));
    }

    /**
     * The style variation files WordPress reads, in its order: the theme's, then the parent's whose name no file of
     * the theme has, sorted by their full path.
     */
    private static void variationFileWarnings(
            ThemeSourceSet sources, String childPrefix, String parentPrefix, Set<String> warnings) {
        Set<String> childNames = new HashSet<>();
        List<String[]> files = new ArrayList<>();
        for (VariationFile file : sources.styles()) {
            childNames.add(lastPart(file.path()));
            files.add(new String[] {childPrefix + "/styles/" + file.path(), file.text()});
        }
        for (VariationFile file : sources.parentStyles()) {
            if (!childNames.contains(lastPart(file.path()))) {
                files.add(new String[] {parentPrefix + "/styles/" + file.path(), file.text()});
            }
        }
        files.sort(Comparator.comparing(file -> file[0]));
        for (String[] file : files) {
            fileWarnings(file[0], file[1], warnings);
        }
    }

    private static void fileWarnings(String path, String text, Set<String> warnings) {
        ThemeJsonFiles.Decoded decoded = ThemeJsonFiles.decode(text);
        for (String message : decoded.warnings()) {
            warnings.add(DECODE_WARNING + path + ": " + message);
        }
        if (!decoded.warnings().isEmpty()) {
            return;
        }
        JsonNode data = decoded.data();
        if (data.isObject() && !PhpArrays.isSet(data.path("version"))) {
            warnings.add(noVersion("The file " + path));
        }
    }

    /** QuarkWord's line for data without {@code version}, which WordPress reads as holding nothing. */
    static String noVersion(String subject) {
        return subject + " has no \"version\" and is read as holding no data";
    }

    private static String lastPart(String path) {
        return path.substring(path.lastIndexOf('/') + 1);
    }

    /** The theme's stylesheet. */
    public String stylesheet() {
        return stylesheet;
    }

    /** The environment every document of the theme is built through: block types, block style registry, caps. */
    public ThemeJsonEnvironment environment() {
        return environment;
    }

    /** The default origin: WordPress's core {@code theme.json}; {@code {"version":3}} without its text. */
    public ThemeJson core() {
        return core;
    }

    /** The blocks origin: the registered block types' default styles. */
    public ThemeJson blocks() {
        return blocks;
    }

    /** The theme origin: the theme-supports object, the parent's file, the theme's own and the style partials. */
    public ThemeJson theme() {
        return theme;
    }

    /** {@code get_merged_data('theme')}: the default, blocks and theme origins merged. */
    public ThemeJson mergedUpToTheme() {
        return mergedUpToTheme;
    }

    /** {@code get_style_variations()} of both scopes, listed with the partials registered. */
    public List<StyleVariation> styleVariations() {
        return styleVariations;
    }

    /** The block styles the theme's style partials register. */
    public Partials.Registrations partials() {
        return partials;
    }

    /**
     * WordPress's block style registry once the theme has loaded: per block type, the names the theme's code declared,
     * then those its style partials registered, in registration order; never a type's {@code block.json} styles.
     * Unmodifiable.
     */
    public Map<String, List<String>> blockStyleRegistry() {
        return blockStyleRegistry;
    }

    /** {@code wp_theme_has_theme_json()}: the theme or its parent has a {@code theme.json}, decodable or not. */
    public boolean themeHasThemeJson() {
        return themeHasThemeJson;
    }

    /**
     * What building the theme's data raised: WordPress's warnings for files that do not decode (with their path below
     * the themes folder) and for block styles the registry refused, QuarkWord's for files without {@code version}
     * and for data the caps read as absent. No content of any file.
     */
    public List<String> warnings() {
        return warnings;
    }
}
