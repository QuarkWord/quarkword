package org.quarkword.restwp.runtime.wpv2;

import org.quarkword.restwp.RouteRegistry;

/**
 * Routes WordPress registers below a template base before the base's own routes (the revisions, then the autosaves):
 * the templates controller calls every such bean, lowest {@link #order()} first, at the start of each base's turn.
 */
interface TemplateSubRoutes {

    /** Registers the routes below {@code base} ({@code templates} or {@code template-parts}) of {@code postType}. */
    void register(RouteRegistry routes, String base, String postType);

    /** Where this bean's routes come among the others': lower first. */
    default int order() {
        return 0;
    }
}
