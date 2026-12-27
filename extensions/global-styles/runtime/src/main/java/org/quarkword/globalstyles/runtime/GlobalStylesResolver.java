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
import java.util.concurrent.locks.ReentrantLock;
import org.quarkword.blocks.BlockTypeRegistry;
import org.quarkword.core.SiteContext;
import org.quarkword.core.SiteId;
import org.quarkword.core.theme.ThemeSupportSet;
import org.quarkword.globalstyles.GlobalStyles;
import org.quarkword.globalstyles.ResolvedStyles;
import org.quarkword.globalstyles.ThemeSourceFiles;
import org.quarkword.globalstyles.ThemeSourceSet;
import org.quarkword.lib.wpthemejson.UserDataLimits;
import org.quarkword.posts.SanitizeTitle;

/**
 * Resolves each site's global styles and keeps them in memory. A theme's data, which no site changes, is built once
 * per installed theme on first use; a site's resolution (its theme's data and its user global styles post) is kept in a
 * cache of at most {@code quarkword.global-styles.cache.max-sites} entries, keyed by the site and its theme's
 * stylesheet, until a change to the site's styles drops it ({@link StylesCacheObserver}). The user post is read in a
 * transaction of its own, so what is kept is committed data, never a caller's uncommitted change (a caller therefore
 * reads its own change to the post once it has committed). A read racing a change never leaves the styles from before
 * the change in the cache: a read keeps what it resolved only in the entry it found before reading, and the change
 * removes that entry once it is committed. A site whose user post cannot be read is served its theme's styles alone,
 * logged once, and kept out of the cache, so the next read tries again.
 */
@ApplicationScoped
public class GlobalStylesResolver implements GlobalStyles {

    /** A cache key: one site with one theme. */
    record Key(SiteId site, String stylesheet) {}

    /** A theme's data with what the resolver reads of the theme besides. */
    record Installed(ThemeBundle bundle, boolean blockTheme, Optional<String> compatibleWith, SiteStyles withoutUser) {}

    /** A site's resolution and the styles the API hands out for it. */
    record SiteStyles(SiteResolution resolution, ResolvedStyles styles) {}

    /** A cache entry: empty until its first reader resolves the site; one reader resolves at a time. */
    static final class Slot {
        final ReentrantLock lock = new ReentrantLock();
        volatile SiteStyles value;
    }

    private final ThemeSourceFiles sources;
    private final BlockTypeRegistry registry;
    private final CoreThemeJson core;
    private final UserStylesPosts posts;
    private final SiteContext site;
    private final boolean guard;
    private final UserDataLimits limits;
    private final Cache<Key, Slot> cache;
    private final Map<String, Installed> themes = new ConcurrentHashMap<>();
    private final ResolutionLog log = new ResolutionLog();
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
        this.cache = Caffeine.newBuilder()
                .maximumSize(maxSites)
                .executor(Runnable::run)
                .build();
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

    /** The current site's resolution: from the cache, else resolved and kept; without a site, no user data. */
    SiteStyles currentSite() {
        Optional<SiteId> id = siteId();
        Installed installed = installed(sources.activeStylesheet());
        if (id.isEmpty()) {
            return installed.withoutUser();
        }
        Key key = new Key(id.get(), installed.bundle().stylesheet());
        Slot slot = cache.get(key, unused -> new Slot());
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
            Optional<SiteStyles> resolved = resolve(id.get(), installed);
            if (resolved.isEmpty()) {
                return installed.withoutUser();
            }
            slot.value = resolved.get();
            return resolved.get();
        } finally {
            slot.lock.unlock();
        }
    }

    private Optional<SiteStyles> resolve(SiteId id, Installed installed) {
        String stylesheet = installed.bundle().stylesheet();
        try {
            // a transaction of its own: the caller's may hold the post as it was before a change committed since (its
            // persistence context) or a change of its own that may still roll back; what is kept is committed data
            Optional<SiteResolution.UserPost> post =
                    QuarkusTransaction.requiringNew().call(() -> posts.find(stylesheet, installed.compatibleWith()));
            SiteResolution resolution = SiteResolution.of(installed.bundle(), post, guard);
            log.site(id, resolution);
            return Optional.of(styles(resolution, installed.blockTheme()));
        } catch (RuntimeException e) {
            log.siteFailed(id, stylesheet, e);
            return Optional.empty();
        }
    }

    private SiteStyles styles(SiteResolution resolution, boolean blockTheme) {
        return new SiteStyles(resolution, ResolvedStyles.of(resolution, blockTheme, sources));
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
        return new Installed(bundle, set.blockTheme(), set.compatibleWith(), styles(bare, set.blockTheme()));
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
