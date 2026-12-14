package org.quarkword.core;

/**
 * Transforms a term's description for display (WordPress's {@code term_description} filter, which
 * {@code term_description()} runs). Beans run in a chain, higher {@code @Priority} first (no priority counts as 0),
 * equal priorities by fully qualified class name (see {@link Filters#ordered}); this is the opposite of WordPress,
 * where lower numbers run first. Return a new value; never return null.
 */
@FilterSpi
@FunctionalInterface
public interface TermDescriptionFilter {

    String apply(String description, RenderContext ctx);
}
