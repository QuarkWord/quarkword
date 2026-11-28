package org.quarkword.core;

/**
 * Transforms a post's raw excerpt into the excerpt a page or a REST field shows, before {@link ExcerptFilter} runs on
 * it: WordPress's {@code get_the_excerpt}, where an empty excerpt is generated from the content. Beans run in a
 * chain, higher {@code @Priority} first (no priority counts as 0), equal priorities by fully qualified class name
 * (see {@link Filters#ordered}); this is the opposite of WordPress, where lower numbers run first (see
 * {@link WordPressPriority}). Return a new value; never return null.
 */
@FilterSpi
@FunctionalInterface
public interface GetExcerptFilter {

    String apply(String excerpt, RenderContext ctx);
}
