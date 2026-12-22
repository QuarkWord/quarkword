package org.quarkword.front;

import java.util.Optional;

/**
 * The links WordPress derives from a front-end request: the REST route of what it is about, its canonical URL and its
 * shortlink. The page's head prints them and the answer's {@code Link} header carries the route and the shortlink.
 * Each URL is absolute, built on the current site's {@link FrontUrls} for the request, and not escaped.
 */
public interface FrontLinks {

    /**
     * WordPress's {@code rest_get_queried_resource_route}: {@code /wp/v2/<rest base>/<id>} of a singular request's post
     * whose type is in the REST API (the static front page and a preview included), of a category, tag or custom
     * taxonomy archive's term whose taxonomy is in the REST API, and {@code /wp/v2/users/<id>} of an author archive;
     * empty for anything else and on a 404.
     */
    Optional<String> restRoute(FrontRequest request);

    /**
     * WordPress's {@code wp_get_canonical_url} of a singular request: the permalink of the queried post when its
     * status reads as {@code publish} (an attachment's as WordPress's {@code get_post_status} reads it), the home for
     * the static front page; for content page 2 or more, the {@code page} query argument on it in plain mode, else
     * the page number as a path segment. Query arguments of the request are not kept. Empty for any other request.
     */
    Optional<String> canonical(FrontRequest request);

    /**
     * WordPress's {@code wp_get_shortlink} for the request: the home for the static front page, else the home with
     * {@code ?p=ID} for a singular request's post of a public type (a draft preview included); empty otherwise.
     */
    Optional<String> shortlink(FrontRequest request);
}
