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
}
