package org.quarkword.globalstyles.runtime;

import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import org.jboss.logging.Logger;
import org.quarkword.core.SiteId;

/**
 * Logs what building a theme's data, resolving a site and building front styles raised, at WARN: a theme's warnings
 * once per theme, a site's once per (site, theme, user post, post version), leaving out those its theme already
 * logged, the notices of front styles once per front styles built (per site, theme, version of the site's styles
 * and page address; for a theme's own styles without a site, per theme and page address), the notices of the block
 * editor entries likewise per editor address, and the notices of writing
 * a block style variation instance's stylesheet once per site, theme, version of the site's styles, block type and
 * variation (for a theme's own styles, per theme, block type and variation). At most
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
     * Logs the notices raised while building the front styles of a site's styles for pages of {@code siteUrl}, the
     * first time for this site, theme, version and address; {@code version} is the number the resolver gave the site's
     * styles when it made them, so a site's changed styles log again.
     */
    public void front(SiteId site, String stylesheet, long version, String siteUrl, List<String> warnings) {
        Objects.requireNonNull(site, "site");
        Objects.requireNonNull(stylesheet, "stylesheet");
        Objects.requireNonNull(siteUrl, "siteUrl");
        Objects.requireNonNull(warnings, "warnings");
        if (warnings.isEmpty() || !first("front|" + site.value() + "|" + stylesheet + "|" + version + "|" + siteUrl)) {
            return;
        }
        for (String warning : warnings) {
            sink.accept("Site " + site.value() + ", theme " + stylesheet + ", pages of " + siteUrl + ": " + warning);
        }
    }

    /**
     * Logs the notices raised while building the front styles of a theme's own styles, without user data, for pages
     * of {@code siteUrl}, the first time for this theme and address: those styles are built on each read.
     */
    public void themeFront(String stylesheet, String siteUrl, List<String> warnings) {
        Objects.requireNonNull(stylesheet, "stylesheet");
        Objects.requireNonNull(siteUrl, "siteUrl");
        Objects.requireNonNull(warnings, "warnings");
        if (warnings.isEmpty() || !first("theme-front|" + stylesheet + "|" + siteUrl)) {
            return;
        }
        for (String warning : warnings) {
            sink.accept("Theme " + stylesheet + ", pages of " + siteUrl + ": " + warning);
        }
    }

    /**
     * Logs the notices raised while building the block editor entries of a site's styles for {@code siteUrl}, the
     * first time for this site, theme, version and address, as {@link #front} logs a page address's.
     */
    public void editor(SiteId site, String stylesheet, long version, String siteUrl, List<String> warnings) {
        Objects.requireNonNull(site, "site");
        Objects.requireNonNull(stylesheet, "stylesheet");
        Objects.requireNonNull(siteUrl, "siteUrl");
        Objects.requireNonNull(warnings, "warnings");
        if (warnings.isEmpty() || !first("editor|" + site.value() + "|" + stylesheet + "|" + version + "|" + siteUrl)) {
            return;
        }
        for (String warning : warnings) {
            sink.accept("Site " + site.value() + ", theme " + stylesheet + ", editor of " + siteUrl + ": " + warning);
        }
    }

    /**
     * Logs the notices raised while building the block editor entries of a theme's own styles, without user data, for
     * {@code siteUrl}, the first time for this theme and address: those entries are built on each read.
     */
    public void themeEditor(String stylesheet, String siteUrl, List<String> warnings) {
        Objects.requireNonNull(stylesheet, "stylesheet");
        Objects.requireNonNull(siteUrl, "siteUrl");
        Objects.requireNonNull(warnings, "warnings");
        if (warnings.isEmpty() || !first("theme-editor|" + stylesheet + "|" + siteUrl)) {
            return;
        }
        for (String warning : warnings) {
            sink.accept("Theme " + stylesheet + ", editor of " + siteUrl + ": " + warning);
        }
    }

    /**
     * Logs the notices raised while writing the stylesheet of an instance of the block style variation
     * {@code variation} of {@code blockName}, the first time for this site, theme, version of the site's styles, block
     * type and variation.
     */
    public void variation(
            SiteId site, String stylesheet, long version, String blockName, String variation, List<String> warnings) {
        Objects.requireNonNull(site, "site");
        Objects.requireNonNull(stylesheet, "stylesheet");
        Objects.requireNonNull(blockName, "blockName");
        Objects.requireNonNull(variation, "variation");
        Objects.requireNonNull(warnings, "warnings");
        if (warnings.isEmpty()
                || !first("variation|" + site.value() + "|" + stylesheet + "|" + version + "|" + blockName + "|"
                        + variation)) {
            return;
        }
        for (String warning : warnings) {
            sink.accept("Site " + site.value() + ", theme " + stylesheet + ", block style variation " + variation
                    + " of " + blockName + ": " + warning);
        }
    }

    /**
     * Logs the notices raised while writing the stylesheet of an instance of the block style variation
     * {@code variation} of {@code blockName} from a theme's own styles, without user data, the first time for this
     * theme, block type and variation.
     */
    public void themeVariation(String stylesheet, String blockName, String variation, List<String> warnings) {
        Objects.requireNonNull(stylesheet, "stylesheet");
        Objects.requireNonNull(blockName, "blockName");
        Objects.requireNonNull(variation, "variation");
        Objects.requireNonNull(warnings, "warnings");
        if (warnings.isEmpty() || !first("theme-variation|" + stylesheet + "|" + blockName + "|" + variation)) {
            return;
        }
        for (String warning : warnings) {
            sink.accept("Theme " + stylesheet + ", block style variation " + variation + " of " + blockName + ": "
                    + warning);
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
