package org.quarkword.posts;

import java.time.Instant;
import java.util.Objects;
import org.quarkword.core.PostId;
import org.quarkword.core.SiteEvent;
import org.quarkword.core.SiteId;

/**
 * An import set a post's parent ({@link PostImports#setParent}), a write that is not a save: no {@link PostSaved} or
 * revision. Caches that hold a post's parent (its permalink's path) forget it.
 */
public record PostParentChanged(SiteId site, Instant at, PostId id, PostId parent) implements SiteEvent {
    public PostParentChanged {
        Objects.requireNonNull(site, "site");
        Objects.requireNonNull(at, "at");
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(parent, "parent");
    }
}
