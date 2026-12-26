package org.quarkword.posts.runtime;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;
import java.util.Objects;
import java.util.Optional;
import java.util.function.BooleanSupplier;
import org.quarkword.core.SiteContext;
import org.quarkword.core.SiteId;
import org.quarkword.posts.PostChanges;
import org.quarkword.posts.PostSnapshot;
import org.quarkword.posts.SaveFilters;
import org.quarkword.posts.SeededPosts;

/**
 * {@link SeededPosts} on the post save: the site's post lock first, then the caller's check, then the insert without
 * save filters and without capability checks. A post given no author gets none, whoever the caller is.
 */
@ApplicationScoped
public class JpaSeededPosts implements SeededPosts {

    @Inject
    SiteContext site;

    @Inject
    PostLocks locks;

    @Inject
    PostWrites writes;

    @Override
    @Transactional
    public Optional<PostSnapshot> insertUnless(BooleanSupplier exists, PostChanges changes) {
        Objects.requireNonNull(exists, "exists");
        Objects.requireNonNull(changes, "changes");
        SiteId siteId = site.siteId();
        locks.lock(siteId);
        if (exists.getAsBoolean()) {
            return Optional.empty();
        }
        PostChanges given = changes.author().isPresent()
                ? changes
                : changes.toBuilder().author(0).build();
        return Optional.of(writes.insert(siteId, given, SaveFilters.NONE));
    }
}
