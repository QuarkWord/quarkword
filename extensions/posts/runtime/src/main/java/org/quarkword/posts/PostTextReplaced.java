package org.quarkword.posts;

import java.time.Instant;
import java.util.Objects;
import org.quarkword.core.PostId;
import org.quarkword.core.SiteEvent;
import org.quarkword.core.SiteId;

/**
 * An importer's backfill rewrote a post's content or excerpt ({@link PostImports#replaceText}), a write that is not a
 * save: no other save event fires for it and no revision is made. Caches that hold what a post's text gives forget it.
 */
public record PostTextReplaced(SiteId site, Instant at, PostId post, String type) implements SiteEvent {
    public PostTextReplaced {
        Objects.requireNonNull(site, "site");
        Objects.requireNonNull(at, "at");
        Objects.requireNonNull(post, "post");
        Objects.requireNonNull(type, "type");
    }
}
