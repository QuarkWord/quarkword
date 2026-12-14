package org.quarkword.core;

/**
 * The address a client asked for, kept for a request that a module routes again inside the server (the REST API
 * routes its requests to its own resource): code that reads {@code $_SERVER['REQUEST_URI']}, such as a block's
 * pagination link, reads this one instead of the routed path.
 */
public final class RequestTargets {

    /**
     * The key of the original path and query, as sent ({@code /wp-json/wp/v2/posts/5?w=10}), in the Vert.x routing
     * context's data; absent when the request was not routed again.
     */
    public static final String ORIGINAL = "org.quarkword.core.original-target";

    private RequestTargets() {}
}
