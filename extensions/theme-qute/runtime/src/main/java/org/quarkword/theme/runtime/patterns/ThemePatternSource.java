package org.quarkword.theme.runtime.patterns;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.function.Supplier;
import org.jboss.logging.Logger;
import org.quarkword.blocks.BlockPattern;
import org.quarkword.blocks.BlockPatternCategory;
import org.quarkword.blocks.SitePatternSource;
import org.quarkword.blocksrender.BlockRenders;
import org.quarkword.theme.ActiveThemeView;
import org.quarkword.theme.InstalledTheme;
import org.quarkword.theme.ThemeFile;
import org.quarkword.theme.ThemeRegistry;
import org.quarkword.theme.runtime.QuteFiles;
import org.quarkword.theme.runtime.qute.PageApi;
import org.quarkword.theme.runtime.qute.QutePage;

/**
 * The patterns and pattern categories of the current site's active theme, as WordPress registers a theme's pattern
 * files and its {@code functions.php} categories:
 *
 * <ul>
 *   <li>the active theme's pattern files ({@link PatternFiles}), then its parent's, each theme's in WordPress's order
 *       ({@link PatternFiles#ORDER}: by name within each folder, a folder's files where its name sorts); a slug
 *       already taken is skipped, so the first file of a slug in a theme wins and a child's file hides its parent's
 *       file of the same slug; no {@code source};
 *   <li>each pattern's markup is made when it is read: a plain file's markup, or a Qute file rendered by the theme
 *       engine with the {@code site} of the current site, then the block-hooks pass of WordPress's pattern registry
 *       ({@link BlockRenders#applyBlockHooksToPattern}: the active stylesheet stamped on template parts);
 *   <li>the categories of {@link ThemePatternCategories}.
 * </ul>
 *
 * The active theme is read on every call. What is kept is computed once per installed theme (its files' patterns) or
 * per active theme (the merged list, whose markup is made per call): never per site. A pattern file that cannot be
 * read, or whose header lost its Title or Slug after the application was built, is skipped with one warning.
 */
@ApplicationScoped
public class ThemePatternSource implements SitePatternSource {

    /** After the core patterns, as WordPress registers a theme's patterns after core's. */
    public static final int ORDER = 100;

    private static final Logger LOG = Logger.getLogger(ThemePatternSource.class);

    /** One theme's pattern file and its pattern. */
    private record PatternFile(ThemeFile file, PatternFiles.Pattern pattern) {}

    /** The patterns of one active theme in order, the same by name, and its categories. */
    private record Registered(
            List<BlockPattern> patterns, Map<String, BlockPattern> byName, List<BlockPatternCategory> categories) {}

    private final ThemeRegistry registry;
    private final BlockRenders renders;
    private final QuteFiles qute;
    private final PageApi api;

    /** Each installed theme's pattern files, by stylesheet. */
    private final ConcurrentMap<String, List<PatternFile>> files = new ConcurrentHashMap<>();

    /** Each active theme's patterns and categories, by stylesheet. */
    private final ConcurrentMap<String, Registered> registered = new ConcurrentHashMap<>();

    @Inject
    public ThemePatternSource(ThemeRegistry registry, BlockRenders renders, QuteFiles qute, PageApi api) {
        this.registry = registry;
        this.renders = renders;
        this.qute = qute;
        this.api = api;
    }

    @Override
    public List<BlockPattern> patterns() {
        return active().patterns();
    }

    /** The active theme's pattern named {@code name}, from the index kept with the list: no scan. */
    @Override
    public Optional<BlockPattern> find(String name) {
        return name == null
                ? Optional.empty()
                : Optional.ofNullable(active().byName().get(name));
    }

    @Override
    public List<BlockPatternCategory> categories() {
        return active().categories();
    }

    @Override
    public int order() {
        return ORDER;
    }

    private Registered active() {
        ActiveThemeView view = registry.active();
        return registered.computeIfAbsent(view.theme().stylesheet(), ignored -> register(view));
    }

    private Registered register(ActiveThemeView view) {
        Map<String, BlockPattern> bySlug = new LinkedHashMap<>();
        for (InstalledTheme theme : view.chain()) {
            for (PatternFile file : files(theme)) {
                PatternFiles.Pattern pattern = file.pattern();
                if (!bySlug.containsKey(pattern.slug())) {
                    bySlug.put(pattern.slug(), pattern.blockPattern(content(theme, file)));
                }
            }
        }
        return new Registered(
                List.copyOf(bySlug.values()), Collections.unmodifiableMap(bySlug), ThemePatternCategories.of(view));
    }

    /** The markup of a pattern each time it is read. */
    private Supplier<String> content(InstalledTheme theme, PatternFile file) {
        if (!file.pattern().qute()) {
            String body = file.pattern().body();
            return () -> renders.applyBlockHooksToPattern(body);
        }
        return () -> {
            QutePage page = QutePage.builder().root("site", api::site).build(QutePage.Kind.PATTERN);
            String rendered = qute.render(theme, file.file(), page).orElse("");
            return renders.applyBlockHooksToPattern(rendered);
        };
    }

    private List<PatternFile> files(InstalledTheme theme) {
        return files.computeIfAbsent(theme.stylesheet(), ignored -> read(theme));
    }

    private static List<PatternFile> read(InstalledTheme theme) {
        List<PatternFile> patterns = new ArrayList<>();
        List<ThemeFile> files = new ArrayList<>();
        for (ThemeFile file : theme.files(PatternFiles.FOLDER)) {
            if (PatternFiles.isPatternFile(file.path())) {
                files.add(file);
            }
        }
        files.sort(Comparator.comparing(ThemeFile::path, PatternFiles.ORDER));
        for (ThemeFile file : files) {
            Optional<byte[]> bytes = file.read();
            if (bytes.isEmpty()) {
                LOG.warnf(
                        "Theme %s: the pattern file %s cannot be read; it is skipped", theme.stylesheet(), file.path());
                continue;
            }
            PatternFiles.Parsed parsed = PatternFiles.parse(file.path(), bytes.get());
            if (parsed.pattern().isEmpty()) {
                LOG.warnf(
                        "Theme %s: the pattern file %s is skipped: %s",
                        theme.stylesheet(), file.path(), parsed.problem().orElse("it is not a pattern"));
                continue;
            }
            patterns.add(new PatternFile(file, parsed.pattern().get()));
        }
        return List.copyOf(patterns);
    }
}
