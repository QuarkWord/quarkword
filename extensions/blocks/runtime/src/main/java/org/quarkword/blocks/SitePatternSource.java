package org.quarkword.blocks;

import java.util.List;
import java.util.Optional;

/**
 * A CDI bean whose block patterns and pattern categories depend on the current site, such as its active theme's. The
 * registries ask every source on each call ({@link BlockPatternRegistry}, {@link BlockPatternCategoryRegistry}), by
 * {@link #order()}, then by bean class name, so each site sees its own. A source keeps nothing of a site: what it
 * keeps is computed per installed theme and never changes, and it answers for the current site of the caller.
 */
public interface SitePatternSource {

    /**
     * The patterns of the current site, each name once, in registration order; an immutable list. A pattern's markup
     * may be computed when it is read ({@link BlockPattern#builder(String, String, java.util.function.Supplier)}).
     */
    List<BlockPattern> patterns();

    /**
     * The pattern of the current site named exactly {@code name}, as {@link #patterns()} lists it; empty for a null
     * name or one it does not list. This default scans {@link #patterns()} and is the fallback: a source that keeps an
     * index of its patterns by name answers from it instead, since the registry asks every source's {@code find} on
     * each lookup ({@link BlockPatternRegistry#find}).
     */
    default Optional<BlockPattern> find(String name) {
        if (name == null) {
            return Optional.empty();
        }
        for (BlockPattern pattern : patterns()) {
            if (name.equals(pattern.name())) {
                return Optional.of(pattern);
            }
        }
        return Optional.empty();
    }

    /** The pattern categories of the current site, in registration order; an immutable list. */
    List<BlockPatternCategory> categories();

    /** Lower orders register first: the core patterns 0, a theme's patterns 100. */
    int order();
}
