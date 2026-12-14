package org.quarkword.core;

import java.util.Optional;
import java.util.OptionalInt;

/** What rendering filters know about the rendering in progress. Later versions add methods with defaults. */
public interface RenderContext {

    SiteId site();

    /** The post being rendered, WordPress's global {@code $post}; empty when the content belongs to no post. */
    default Optional<RenderPost> post() {
        return Optional.empty();
    }

    /**
     * Whether the rendering is in the loop of the main query, as a front page's singular view is; a REST field or a
     * generated excerpt is not.
     */
    default boolean mainLoop() {
        return false;
    }

    /** The number of words a generated excerpt keeps, when the caller overrides WordPress's 55 (REST's parameter). */
    default OptionalInt excerptLength() {
        return OptionalInt.empty();
    }

    /**
     * Whether the visitor has given {@code post}'s password, as WordPress reads it from the password cookie (or REST
     * from its {@code password} parameter): false unless the caller knows. A post without a password needs none.
     */
    default boolean passwordGiven(PostId post) {
        return false;
    }

    /**
     * Whether the page or answer being rendered is served over HTTPS, as WordPress's {@code is_ssl()} answers: the
     * attachment URLs WordPress writes then use {@code https}. False unless the caller knows.
     */
    default boolean secure() {
        return false;
    }

    /**
     * The host the request named, as PHP's {@code $_SERVER['HTTP_HOST']} holds it (its {@code Host} header, a port
     * included): on a secure request WordPress writes a srcset's uploads folder with {@code https} only when that
     * folder's host is this one. Empty unless the caller knows.
     */
    default Optional<String> requestHost() {
        return Optional.empty();
    }

    /**
     * Whether a REST request is being answered, as WordPress's {@code wp_is_serving_rest_request()} answers: a block
     * may then write what the editor shows in place of nothing. False unless the caller knows.
     */
    default boolean servingRest() {
        return false;
    }

    /**
     * A parameter of the request's query string as PHP's {@code $_GET} holds it: a {@code String} slashed as
     * {@code wp_magic_quotes} slashes it ({@code a'b} is {@code a\'b}), or for {@code a[]=1} and {@code a[k]=1} a
     * {@code Map<String, Object>} of the same kind; empty when the query string has none or the caller does not know
     * it. The REST renders give it (the block renderer endpoint, and the rendered content of posts and revisions:
     * WordPress's blocks read {@code $_GET} there too); a front-end page gives its query string through the main query
     * instead, slashed the same way.
     */
    default Optional<Object> queryParameter(String name) {
        return Optional.empty();
    }
}
