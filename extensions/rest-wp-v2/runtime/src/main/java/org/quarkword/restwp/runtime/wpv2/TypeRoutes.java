package org.quarkword.restwp.runtime.wpv2;

import java.util.Set;
import org.quarkword.restwp.RouteRegistry;

/**
 * The routes of post types that WordPress serves with controllers of their own (templates, template parts, global
 * styles): the posts controller calls such a bean at the type's turn in its pass over the post types shown in REST, in
 * place of the generic posts routes, so each type's routes sit where WordPress lists them in the index. A type the
 * posts controller leaves to its own controller and that no bean names gets no route.
 */
interface TypeRoutes {

    /** The keys of the post types whose routes this bean registers. */
    Set<String> postTypes();

    /** Registers the routes of {@code postType} (one of {@link #postTypes()}), its sub-routes first. */
    void register(RouteRegistry routes, String postType);
}
