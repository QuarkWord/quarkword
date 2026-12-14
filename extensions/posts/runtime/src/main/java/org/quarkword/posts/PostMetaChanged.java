package org.quarkword.posts;

import java.time.Instant;
import java.util.Objects;
import org.quarkword.core.PostId;
import org.quarkword.core.SiteEvent;
import org.quarkword.core.SiteId;

/**
 * A meta value of a post was added, updated or deleted (WordPress's {@code added_post_meta}, {@code updated_post_meta}
 * and {@code deleted_post_meta}): through {@link PostMeta}, a featured image set or removed ({@link FeaturedImages}),
 * or the module's own keys (edit locks, page templates, internal keys such as the embed cache's). Not a save: no
 * {@link PostSaved} or revision. Caches that hold the post's meta (a request's reads of the post, a request's kept
 * block queries) forget it, as WordPress's meta writes clean the post's meta cache and move the posts' last change.
 */
public record PostMetaChanged(SiteId site, Instant at, PostId post, String key) implements SiteEvent {
    public PostMetaChanged {
        Objects.requireNonNull(site, "site");
        Objects.requireNonNull(at, "at");
        Objects.requireNonNull(post, "post");
        Objects.requireNonNull(key, "key");
    }
}
