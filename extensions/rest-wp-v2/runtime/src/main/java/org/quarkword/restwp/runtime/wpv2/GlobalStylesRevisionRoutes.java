package org.quarkword.restwp.runtime.wpv2;

import org.quarkword.restwp.RouteRegistry;

/**
 * The global styles revisions routes, from a module that may be absent (the revisions module): the global styles
 * controller reaches them through this type alone, so it loads and serves without that module.
 */
interface GlobalStylesRevisionRoutes {

    /** Registers the two revisions routes below {@code /<namespace>/<base>}, before the global styles routes. */
    void register(RouteRegistry routes, String namespace, String base);
}
