package org.quarkword.globalstyles.runtime;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.runtime.StartupEvent;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.context.ContextNotActiveException;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Inject;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.locks.ReentrantLock;
import org.quarkword.blocks.BlockTypeRegistry;
import org.quarkword.core.SiteContext;
import org.quarkword.core.SiteId;
import org.quarkword.core.theme.ThemeSupportSet;
import org.quarkword.globalstyles.FrontStyles;
import org.quarkword.globalstyles.GlobalStyles;
import org.quarkword.globalstyles.ResolvedStyles;
import org.quarkword.globalstyles.ThemeSourceFiles;
import org.quarkword.globalstyles.ThemeSourceSet;
import org.quarkword.lib.wpthemejson.UserDataLimits;
import org.quarkword.posts.SanitizeTitle;

/**
 * Resolves each site's global styles and keeps them in memory. A theme's data, which no site changes, is built once
 * per installed theme on first use; a site's resolution (its theme's data and its user global styles post) is kept in a
 * cache keyed by the site and its theme's stylesheet, until a change to the site's styles drops it
 * ({@link StylesCacheObserver}). The cache is bounded by the size of what its entries hold
 * ({@code quarkword.global-styles.cache.max-bytes}) and by their number
 * ({@code quarkword.global-styles.cache.max-sites}); an entry whose user origin reads as empty shares its theme's
 * resolution without a user post, so it holds little more than its post; the front styles a site's styles keep per
 * page address and the block editor entries they keep per editor address count toward its entry's size as they are
 * built, and the notices of each build are logged once. The theme's own styles without user data, served outside a
 * site and to a site whose user post cannot be read, keep neither: those are built on each read. The user post is read
 * in a transaction of its own, so what is kept is committed data, never a caller's uncommitted change (a caller
 * therefore reads its own change to the post once it has committed). A read racing a change never leaves the styles
 * from before the change in the cache: a read keeps what it resolved only in the entry it found before reading, and the
 * change removes that entry once it is committed. A site whose user post cannot be read is served its theme's styles
 * alone, logged once, and kept out of the cache, so the next read tries again.
 */
@ApplicationScoped
public class GlobalStylesResolver implements GlobalStyles {

    /** A cache key: one site with one theme. */
    record Key(SiteId site, String stylesheet) {}

    /** A theme's data with what the resolver reads of the theme besides. */
    record Installed(
            ThemeBundle bundle,
            boolean blockTheme,
            boolean disableLayoutStyles,
            Optional<String> compatibleWith,
            SiteStyles withoutUser) {}

    /**
     * A site's resolution and the styles the API hands out for it, with the number the resolver gave them (0 for a
     * theme's own styles without user data).
     */
    record SiteStyles(SiteResolution resolution, ResolvedStyles styles, long version) {}

    /**
     * A cache entry: empty until its first reader resolves the site; one reader resolves at a time. Its weight is the
     * least an entry counts until it is filled, then the size of what it holds.
     */
    static final class Slot {
        final ReentrantLock lock = new ReentrantLock();
        volatile SiteStyles value;
        volatile int weight;

        Slot(int weight) {
            this.weight = weight;
        }
    }

    private final ThemeSourceFiles sources;
    private final BlockTypeRegistry registry;
    private final CoreThemeJson core;
    private final UserStylesPosts posts;
    private final SiteContext site;
    private final boolean guard;
    private final UserDataLimits limits;
    /**
     * The heap a resolved document keeps per character of its JSON text, as measured: a site of WordPress's current
     * default theme with styles of its own retained about 551 KB for a merged document of 38,870 characters (300
     * entries kept, heap compared after garbage collection), about 14.5 bytes per character, taken as 14.
     */
    public static final int HEAP_BYTES_PER_CHARACTER = 14;

    /**
     * The heap the kept front styles and block editor entries keep per character of their text: a Java string keeps
     * one byte per character of Latin-1 text and two otherwise, so two is taken.
     */
    public static final int FRONT_HEAP_BYTES_PER_CHARACTER = 2;

    private final Cache<Key, Slot> cache;
    private final int leastWeight;
    private final Map<String, Installed> themes = new ConcurrentHashMap<>();
    private final ResolutionLog log = new ResolutionLog();
    /** The number the next site's styles get: their front styles' notices are logged once per number and address. */
    private final AtomicLong versions = new AtomicLong();

    private volatile String defaultStylesheet;

    @Inject
    public GlobalStylesResolver(
            ThemeSourceFiles sources,
            BlockTypeRegistry registry,
            CoreThemeJson core,
            UserStylesPosts posts,
            SiteContext site,
            GlobalStylesConfig config) {
        this.sources = sources;
        this.registry = registry;
        this.core = core;
        this.posts = posts;
        this.site = site;
        this.guard = config.userData().guard();
        this.limits = limits(config.userData());
        int maxSites = config.cache().maxSites();
        if (maxSites < 0) {
            throw new IllegalArgumentException(
                    "quarkword.global-styles.cache.max-sites must be 0 or more, not " + maxSites);
        }
        long maxBytes = config.cache().maxBytes().asLongValue();
        if (maxBytes < 0) {
            throw new IllegalArgumentException(
                    "quarkword.global-styles.cache.max-bytes must be 0 or more, not " + maxBytes);
        }
        this.leastWeight = leastWeight(maxBytes, maxSites);
        this.cache = Caffeine.newBuilder()
                .maximumWeight(weightBound(maxBytes, maxSites, leastWeight))
                .weigher((Key key, Slot slot) -> slot.weight)
                .executor(Runnable::run)
                .build();
    }

    /**
     * The least weight an entry counts: the byte bound shared by the most entries allowed, rounded up, so that the
     * weight bound ({@link #weightBound}) also keeps the number of entries at {@code maxSites} or fewer (Caffeine takes
     * one bound only).
     */
    static int leastWeight(long maxBytes, int maxSites) {
        if (maxSites == 0) {
            return 1;
        }
        long least = (maxBytes + maxSites - 1) / maxSites;
        return (int) Math.max(1, Math.min(Integer.MAX_VALUE, least));
    }

    /**
     * The cache's weight bound: {@code maxBytes}, raised to {@code maxSites} entries of the least weight so that
     * exactly {@code maxSites} of them fit (by less than {@code maxSites} characters); 0 when either bound is 0.
     */
    static long weightBound(long maxBytes, int maxSites, int least) {
        if (maxBytes == 0 || maxSites == 0) {
            return 0;
        }
        return Math.max(maxBytes, (long) least * maxSites);
    }

    /**
     * What a site's entry holds of its own, as an estimate of the heap it keeps: the characters of the user post's
     * content and, unless the entry shares its theme's resolution, of the merged document's JSON text, times
     * {@link #HEAP_BYTES_PER_CHARACTER}; never less than {@code least}.
     */
    static int weight(SiteResolution resolution, SiteResolution withoutUser, int least) {
        return weight(resolution, withoutUser, 0, least);
    }

    /**
     * {@link #weight(SiteResolution, SiteResolution, int)} with the front styles and block editor entries the entry's
     * styles keep: {@code frontCharacters} characters of text at {@link #FRONT_HEAP_BYTES_PER_CHARACTER}.
     */
    static int weight(SiteResolution resolution, SiteResolution withoutUser, long frontCharacters, int least) {
        long characters = resolution
                .userPost()
                .map(post -> (long) post.content().length())
                .orElse(0L);
        if (resolution.merged() != withoutUser.merged()) {
            characters += resolution.merged().rawData().toString().length();
        }
        return weight(characters, frontCharacters, least);
    }

    /** The heap estimate of {@code characters} of held JSON text, never less than {@code least}. */
    static int weight(long characters, int least) {
        return weight(characters, 0, least);
    }

    /**
     * The heap estimate of {@code characters} of held JSON text and {@code frontCharacters} of kept front styles,
     * never less than {@code least}.
     */
    static int weight(long characters, long frontCharacters, int least) {
        long bytes = Math.min(Integer.MAX_VALUE, Math.max(0, characters)) * HEAP_BYTES_PER_CHARACTER
                + Math.min(Integer.MAX_VALUE, Math.max(0, frontCharacters)) * FRONT_HEAP_BYTES_PER_CHARACTER;
        return (int) Math.max(least, Math.min(Integer.MAX_VALUE, bytes));
    }

    /** The caps of the configuration; a key without a value takes the theme.json library's default. */
    static UserDataLimits limits(GlobalStylesConfig.UserData config) {
        return new UserDataLimits(
                config.maxSpacingScaleSteps().orElse(UserDataLimits.DEFAULT_MAX_SPACING_SCALE_STEPS),
                config.maxPresetsPerList().orElse(UserDataLimits.DEFAULT_MAX_PRESETS_PER_LIST),
                config.maxDepth().orElse(UserDataLimits.DEFAULT_MAX_DEPTH));
    }

    /** At start-up, without a site: notes the default theme, which a stylesheet no installed theme has reads. */
    void start(@Observes StartupEvent started) {
        if (siteId().isEmpty()) {
            defaultStylesheet = sources.activeStylesheet();
        }
    }

    @Override
    public ResolvedStyles current() {
        return currentSite().styles();
    }

    /**
     * The data of the installed theme {@code stylesheet}, built on first use; a stylesheet no installed theme has
     * gives the default theme's.
     */
    public ThemeBundle bundle(String stylesheet) {
        Objects.requireNonNull(stylesheet, "stylesheet");
        return installed(stylesheet).bundle();
    }

    /** The data of the current site's active theme. */
    public ThemeBundle activeBundle() {
        return installed(sources.activeStylesheet()).bundle();
    }

    /** Drops what the cache holds for {@code site}: its next read resolves it again. */
    public void drop(SiteId site) {
        Objects.requireNonNull(site, "site");
        cache.asMap().keySet().removeIf(key -> key.site().equals(site));
    }

    /** Whether the cache holds resolved styles for {@code site}. */
    public boolean cached(SiteId site) {
        Objects.requireNonNull(site, "site");
        return cache.asMap().entrySet().stream()
                .anyMatch(entry -> entry.getKey().site().equals(site) && entry.getValue().value != null);
    }

    /** How many site and theme entries the cache holds. */
    public long cachedEntries() {
        cache.cleanUp();
        return cache.estimatedSize();
    }

    /** The weight of the cache's entries together: the heap they are estimated to keep, each at least its share. */
    public long cachedWeight() {
        cache.cleanUp();
        return cache.policy()
                .eviction()
                .map(eviction -> eviction.weightedSize().orElse(0L))
                .orElse(0L);
    }

    /**
     * The weight the cache counts for {@code site}'s entries: the heap they are estimated to keep, as the cache last
     * weighed them.
     */
    public long cachedWeight(SiteId site) {
        Objects.requireNonNull(site, "site");
        cache.cleanUp();
        return cache.policy()
                .eviction()
                .map(eviction -> cache.asMap().keySet().stream()
                        .filter(key -> key.site().equals(site))
                        .mapToLong(key -> eviction.weightOf(key).orElse(0))
                        .sum())
                .orElse(0L);
    }

    /** The current site's resolution: from the cache, else resolved and kept; without a site, no user data. */
    SiteStyles currentSite() {
        Optional<SiteId> id = siteId();
        Installed installed = installed(sources.activeStylesheet());
        if (id.isEmpty()) {
            return installed.withoutUser();
        }
        Key key = new Key(id.get(), installed.bundle().stylesheet());
        Slot slot = cache.get(key, unused -> new Slot(leastWeight));
        SiteStyles held = slot.value;
        if (held != null) {
            return held;
        }
        slot.lock.lock();
        try {
            held = slot.value;
            if (held != null) {
                return held;
            }
            Optional<SiteResolution> resolved = resolve(id.get(), installed);
            if (resolved.isEmpty()) {
                return installed.withoutUser();
            }
            SiteResolution resolution = resolved.get();
            SiteResolution bare = installed.withoutUser().resolution();
            long version = versions.incrementAndGet();
            SiteStyles styles = new SiteStyles(
                    resolution,
                    ResolvedSiteStyles.of(
                            resolution,
                            installed.blockTheme(),
                            installed.disableLayoutStyles(),
                            sources,
                            (siteUrl, front, kept) -> {
                                reweigh(key, slot, weight(resolution, bare, kept, leastWeight));
                                frontBuilt(key, version, siteUrl, front);
                            },
                            (siteUrl, warnings, kept) -> {
                                reweigh(key, slot, weight(resolution, bare, kept, leastWeight));
                                log.editor(key.site(), key.stylesheet(), version, siteUrl, warnings);
                            }),
                    version);
            slot.weight = weight(resolution, bare, 0, leastWeight);
            slot.value = styles;
            // weighed again now that it holds its styles; a slot the cache dropped meanwhile stays out of it
            cache.asMap().replace(key, slot, slot);
            return styles;
        } finally {
            slot.lock.unlock();
        }
    }

    /**
     * Gives {@code slot} its new {@code weight} and has the cache weigh it again: the front styles its styles keep
     * have grown. A slot the cache dropped meanwhile stays out of it.
     */
    private void reweigh(Key key, Slot slot, int weight) {
        slot.weight = weight;
        cache.asMap().replace(key, slot, slot);
    }

    /**
     * The front styles of the site and theme {@code key}, of the site's styles numbered {@code version}, were built
     * for pages of {@code siteUrl}: their notices are logged, once per version and address.
     */
    void frontBuilt(Key key, long version, String siteUrl, FrontStyles front) {
        log.front(key.site(), key.stylesheet(), version, siteUrl, front.warnings());
    }

    /** The front styles of a theme's own styles without user data were built: their notices are logged once. */
    void themeFrontBuilt(String stylesheet, String siteUrl, FrontStyles front) {
        log.themeFront(stylesheet, siteUrl, front.warnings());
    }

    /**
     * Logs the notices raised while writing the stylesheet of an instance of the block style variation
     * {@code variation} of {@code blockName} from {@code styles}: once per version of the current site's styles, block
     * type and variation, within the budget the notices of front styles share; styles the cache does not hold for the
     * current site (a theme's own styles without user data) log once per theme, block type and variation.
     */
    public void variationNotices(ResolvedStyles styles, String blockName, String variation, List<String> notices) {
        Objects.requireNonNull(styles, "styles");
        Objects.requireNonNull(blockName, "blockName");
        Objects.requireNonNull(variation, "variation");
        Objects.requireNonNull(notices, "notices");
        if (notices.isEmpty()) {
            return;
        }
        String stylesheet = styles.stylesheet();
        Optional<SiteId> id = siteId();
        if (id.isPresent()) {
            Slot slot = cache.getIfPresent(new Key(id.get(), stylesheet));
            SiteStyles held = slot == null ? null : slot.value;
            if (held != null && held.styles() == styles) {
                log.variation(id.get(), stylesheet, held.version(), blockName, variation, notices);
                return;
            }
        }
        log.themeVariation(stylesheet, blockName, variation, notices);
    }

    private Optional<SiteResolution> resolve(SiteId id, Installed installed) {
        String stylesheet = installed.bundle().stylesheet();
        try {
            // a transaction of its own: the caller's may hold the post as it was before a change committed since (its
            // persistence context) or a change of its own that may still roll back; what is kept is committed data
            Optional<SiteResolution.UserPost> post =
                    QuarkusTransaction.requiringNew().call(() -> posts.find(stylesheet, installed.compatibleWith()));
            SiteResolution resolution =
                    SiteResolution.sharing(installed.withoutUser().resolution(), post, guard);
            log.site(id, resolution);
            return Optional.of(resolution);
        } catch (RuntimeException e) {
            log.siteFailed(id, stylesheet, e);
            return Optional.empty();
        }
    }

    private Optional<SiteId> siteId() {
        try {
            return site.isResolved() ? Optional.of(site.siteId()) : Optional.empty();
        } catch (ContextNotActiveException e) {
            return Optional.empty();
        }
    }

    /**
     * The installed theme {@code stylesheet}, built on first use and kept: only installed themes are kept, so the map
     * holds at most one entry per installed theme and one for the default theme.
     */
    private Installed installed(String stylesheet) {
        Installed known = themes.get(stylesheet);
        if (known != null) {
            return known;
        }
        Optional<ThemeSourceSet> read;
        try {
            read = sources.read(stylesheet);
        } catch (RuntimeException e) {
            // an installed theme whose files cannot be read is kept as holding none; any other name reads the default
            if (sources.installed().containsKey(stylesheet)) {
                log.themeFailed(stylesheet, e);
                read = Optional.of(noFiles(stylesheet));
            } else {
                read = Optional.empty();
            }
        }
        if (read.isEmpty()) {
            String fallback = defaultStylesheet();
            if (!fallback.equals(stylesheet)) {
                return installed(fallback);
            }
            read = Optional.of(noFiles(stylesheet));
        }
        ThemeSourceSet set = read.get();
        return themes.computeIfAbsent(stylesheet, unused -> build(set));
    }

    private Installed build(ThemeSourceSet set) {
        ThemeBundle bundle;
        try {
            bundle = ThemeBundle.build(set, BlockTypesData.of(registry.all()), core.text(), SanitizeTitle::of, limits);
        } catch (RuntimeException e) {
            log.themeFailed(set.stylesheet(), e);
            bundle = ThemeBundle.build(
                    noFiles(set.stylesheet()),
                    BlockTypesData.of(registry.all()),
                    core.text(),
                    SanitizeTitle::of,
                    limits);
        }
        log.bundle(bundle);
        SiteResolution bare = SiteResolution.of(bundle, Optional.empty(), guard);
        boolean disableLayoutStyles = set.supports().has("disable-layout-styles");
        String stylesheet = bundle.stylesheet();
        return new Installed(
                bundle,
                set.blockTheme(),
                disableLayoutStyles,
                set.compatibleWith(),
                new SiteStyles(
                        bare,
                        ResolvedSiteStyles.shared(
                                bare,
                                set.blockTheme(),
                                disableLayoutStyles,
                                sources,
                                (siteUrl, front, kept) -> themeFrontBuilt(stylesheet, siteUrl, front),
                                (siteUrl, warnings, kept) -> log.themeEditor(stylesheet, siteUrl, warnings)),
                        0));
    }

    /** The default theme: the one the sources name without a site, else the first installed theme. */
    private String defaultStylesheet() {
        String known = defaultStylesheet;
        if (known != null) {
            return known;
        }
        if (siteId().isEmpty()) {
            return sources.activeStylesheet();
        }
        return sources.installed().keySet().stream().findFirst().orElse("");
    }

    /** A theme read as holding no files and declaring no supports. */
    private static ThemeSourceSet noFiles(String stylesheet) {
        return new ThemeSourceSet(
                stylesheet,
                stylesheet,
                false,
                false,
                Optional.empty(),
                ThemeSupportSet.builder().build(),
                Optional.empty(),
                false,
                Optional.empty(),
                List.of(),
                List.of(),
                Map.of());
    }
}
