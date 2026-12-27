package org.quarkword.globalstyles.runtime;

import java.time.Instant;
import java.util.HashSet;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import org.jboss.logging.Logger;
import org.quarkword.core.SiteId;

/**
 * Logs what building a theme's data and resolving a site raised, at WARN: a theme's warnings once per theme, a site's
 * once per (site, theme, user post, post version), leaving out those its theme already logged. At most
 * {@value #WARNED_LIMIT} keys are remembered; past that nothing more is logged. Never logs a post's content.
 */
public final class ResolutionLog {

    /** The most keys remembered; past it no warning is logged. */
    public static final int WARNED_LIMIT = 10_000;

    private static final Logger LOG = Logger.getLogger(ResolutionLog.class);

    private final Consumer<String> sink;
    private final Set<String> warned = ConcurrentHashMap.newKeySet();
    private final AtomicInteger keys = new AtomicInteger();

    /** A log writing to this class's logger. */
    public ResolutionLog() {
        this(LOG::warn);
    }

    /** A log writing each line to {@code sink}. */
    ResolutionLog(Consumer<String> sink) {
        this.sink = Objects.requireNonNull(sink, "sink");
    }

    /** Logs the theme's warnings, the first time this theme is seen. */
    public void bundle(ThemeBundle bundle) {
        Objects.requireNonNull(bundle, "bundle");
        if (bundle.warnings().isEmpty() || !first("theme|" + bundle.stylesheet())) {
            return;
        }
        for (String warning : bundle.warnings()) {
            sink.accept("Theme " + bundle.stylesheet() + ": " + warning);
        }
    }

    /** Logs the site's own warnings, the first time this site, theme, user post and post version are seen. */
    public void site(SiteId site, SiteResolution resolution) {
        Objects.requireNonNull(site, "site");
        Objects.requireNonNull(resolution, "resolution");
        Set<String> themes = new HashSet<>(resolution.bundle().warnings());
        if (themes.containsAll(resolution.warnings())) {
            return;
        }
        String stylesheet = resolution.bundle().stylesheet();
        String post = resolution
                .userPost()
                .map(p -> p.id().value() + "|" + p.modified())
                .orElse("none|" + Instant.EPOCH);
        if (!first("site|" + site.value() + "|" + stylesheet + "|" + post)) {
            return;
        }
        for (String warning : resolution.warnings()) {
            if (!themes.contains(warning)) {
                sink.accept("Site " + site.value() + ", theme " + stylesheet + ": " + warning);
            }
        }
    }

    /**
     * Logs that a theme's data could not be built and the theme is read as holding no files, the first time for this
     * theme. The failure is described by its type and message only.
     */
    public void themeFailed(String stylesheet, RuntimeException failure) {
        Objects.requireNonNull(stylesheet, "stylesheet");
        Objects.requireNonNull(failure, "failure");
        if (first("theme-failed|" + stylesheet)) {
            sink.accept("Theme " + stylesheet + ": its data could not be read and it is read as holding no files: "
                    + failure);
        }
    }

    /**
     * Logs that a site's user global styles could not be read and the site is served its theme's styles alone (the
     * next read tries again), the first time for this site, theme and failure type. The failure is described by its
     * type and message only.
     */
    public void siteFailed(SiteId site, String stylesheet, RuntimeException failure) {
        Objects.requireNonNull(site, "site");
        Objects.requireNonNull(stylesheet, "stylesheet");
        Objects.requireNonNull(failure, "failure");
        if (first("site-failed|" + site.value() + "|" + stylesheet + "|"
                + failure.getClass().getName())) {
            sink.accept("Site " + site.value() + ", theme " + stylesheet + ": the user global styles could not be"
                    + " read; the theme's styles are served alone and the next read tries again: " + failure);
        }
    }

    /** Whether the key is new within the bound; records it. Takes no lock. */
    private boolean first(String key) {
        if (keys.get() >= WARNED_LIMIT || warned.contains(key)) {
            return false;
        }
        if (keys.incrementAndGet() > WARNED_LIMIT) {
            keys.decrementAndGet();
            return false;
        }
        if (!warned.add(key)) {
            keys.decrementAndGet();
            return false;
        }
        return true;
    }
}
