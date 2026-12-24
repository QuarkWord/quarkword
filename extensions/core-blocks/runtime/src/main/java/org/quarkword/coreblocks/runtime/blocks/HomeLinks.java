package org.quarkword.coreblocks.runtime.blocks;

import org.quarkword.blocksrender.MainQuery;
import org.quarkword.blocksrender.RenderScope;
import org.quarkword.blocksrender.runtime.SiteCustomLogo;
import org.quarkword.core.SiteOptions;

/**
 * When a link to the site's home marks itself as the current page, as WordPress's site and home link blocks decide:
 * the rule blocks-render's custom logo follows ({@link SiteCustomLogo#currentHome}).
 */
final class HomeLinks {

    private HomeLinks() {}

    /**
     * The rule the site title and the home link share (the site logo too): the request is not paged, and it shows the
     * front page ({@code is_front_page()}), or the blog home ({@code is_home()}) while the queried object's id differs
     * from the posts page option ({@code page_for_posts} read as PHP's {@code (int)}). So the posts page itself is not
     * current, and neither is a blog home that queries nothing on a site with no posts page set (both ids 0). False
     * without a main query, as in a REST render.
     */
    static boolean current(RenderScope scope, SiteOptions options) {
        return current(scope, options, false);
    }

    /**
     * The home link block's rule: {@link #current(RenderScope, SiteOptions)} on any page of the request, so a later
     * page of the front page or of the blog home is current too.
     */
    static boolean currentOnAnyPage(RenderScope scope, SiteOptions options) {
        return current(scope, options, true);
    }

    private static boolean current(RenderScope scope, SiteOptions options, boolean anyPage) {
        return SiteCustomLogo.currentHome(scope, options, anyPage);
    }

    /** {@code get_queried_object_id()}: the queried post's, term's or user's id, 0 for a post type or none. */
    static long queriedId(MainQuery query) {
        return SiteCustomLogo.queriedId(query);
    }
}
