package org.quarkword.posts;

import java.util.Optional;
import java.util.function.BooleanSupplier;

/**
 * Posts QuarkWord seeds itself, stored as WordPress stores a save made with kses removed: no save filter runs (the
 * content is kept byte for byte), no capability is checked, the author is the one given or none, and the save events
 * fire as for any insert. The work runs under the site's post lock in the caller's transaction.
 */
public interface SeededPosts {

    /**
     * Inserts {@code changes} on the current site unless {@code exists} answers true, asked once the site's post lock
     * is held, so callers that seed the same post one after the other insert it once; the new post, or empty when
     * {@code exists} answered true. The caller's transaction holds the lock until it ends: the caller adds what belongs
     * to the post (its terms) before then, and a second caller's {@code exists} sees it. Needs a site bound to the
     * request.
     */
    Optional<PostSnapshot> insertUnless(BooleanSupplier exists, PostChanges changes);
}
