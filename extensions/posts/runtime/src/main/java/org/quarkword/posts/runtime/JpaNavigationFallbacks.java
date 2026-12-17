package org.quarkword.posts.runtime;

import io.quarkus.security.ForbiddenException;
import io.quarkus.security.UnauthorizedException;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import org.quarkword.core.SiteContext;
import org.quarkword.core.SiteId;
import org.quarkword.core.UserId;
import org.quarkword.posts.NavigationFallbacks;
import org.quarkword.posts.OrderKey;
import org.quarkword.posts.PostChanges;
import org.quarkword.posts.PostException;
import org.quarkword.posts.PostQuery;
import org.quarkword.posts.PostSnapshot;
import org.quarkword.posts.PostTypes;
import org.quarkword.posts.Posts;
import org.quarkword.security.PostTypeCapabilities;

/**
 * {@link NavigationFallbacks} over the posts service: the newest published menu is one query of the published
 * {@code wp_navigation} posts, newest first; the menu is created through {@link Posts#create}, so it is saved by every
 * rule of a save, under the site's post lock taken before the second read.
 *
 * <p>The second read sees a menu a concurrent call committed while this one waited for the lock because QuarkWord's
 * datasource reads committed data at each statement:
 * {@code quarkus.datasource."quarkword".jdbc.transaction-isolation-level=read-committed}, which the persistence
 * extension sets. An application that raises the isolation level (MySQL's REPEATABLE READ keeps the first read's
 * snapshot for the whole transaction) could create a second menu.
 */
@ApplicationScoped
public class JpaNavigationFallbacks implements NavigationFallbacks {

    /** The newest published menu: by date, then by id, one row, no count. */
    private static final PostQuery NEWEST = PostQuery.builder()
            .types(TYPE)
            .statuses("publish")
            .orderBy(OrderKey.DATE, false)
            .orderBy(OrderKey.ID, false)
            .perPage(1)
            .noFoundRows(true)
            .build();

    @Inject
    SiteContext site;

    @Inject
    Posts posts;

    @Inject
    PostTypes types;

    @Inject
    Acting acting;

    @Inject
    PostLocks locks;

    @Override
    public Optional<PostSnapshot> mostRecentPublished() {
        List<PostSnapshot> newest = posts.query(NEWEST).posts();
        return newest.isEmpty() ? Optional.empty() : Optional.of(newest.get(0));
    }

    @Override
    @Transactional(
            dontRollbackOn = {IllegalArgumentException.class, ForbiddenException.class, UnauthorizedException.class})
    public PostSnapshot ensure(Optional<UserId> author) {
        Objects.requireNonNull(author, "author");
        Optional<PostSnapshot> found = mostRecentPublished();
        if (found.isPresent()) {
            return found.get();
        }
        SiteId siteId = site.siteId();
        // the checks of the create, before any lock is taken: a caller who may not create never waits
        PostTypeCapabilities names = types.capabilitiesOrPost(TYPE);
        acting.require(siteId, names.createPosts(), Optional.empty());
        acting.require(siteId, names.publishPosts(), Optional.empty());
        boolean self = author.isPresent() && acting.user().equals(author);
        if (!self) {
            acting.require(siteId, names.editOthersPosts(), Optional.empty());
        }
        // the lock order: the author's profile, then the site's post lock
        if (author.isPresent() && !locks.lockProfile(author.get())) {
            throw new PostException(
                    "invalid_author", "Invalid author ID: " + author.get().value());
        }
        locks.lock(siteId);
        // read again under the lock: a call that took the lock first may have created the menu meanwhile
        found = mostRecentPublished();
        if (found.isPresent()) {
            return found.get();
        }
        return posts.create(PostChanges.builder()
                .type(TYPE)
                .status("publish")
                .title(TITLE)
                .slug(SLUG)
                .content(CONTENT)
                .author(author.map(UserId::value).orElse(0L))
                .build());
    }
}
