package org.quarkword.blocksrender;

import java.util.List;

/**
 * Which style handles are registered, as WordPress's {@code wp_styles()->registered} knows them, so that an enqueue
 * of a handle nobody registered is dropped as {@code wp_enqueue_style} drops it. A handle registered without a
 * stylesheet (WordPress's {@code src} {@code false}) is registered: it is queued, and prints only its inline CSS.
 *
 * <p>The default bean counts every handle as registered. The core blocks module replaces it with the handles
 * WordPress registers for its core blocks. Handles that rendering registers itself, through
 * {@link AssetCollector#addInlineStyle}, are known to the request's collector whatever this answers.
 */
public interface StyleRegistry {

    /** Whether {@code handle} is a registered style handle. */
    boolean registered(String handle);

    /** The handle's dependencies, in order; empty for unknown handles. */
    default List<String> dependencies(String handle) {
        return List.of();
    }
}
