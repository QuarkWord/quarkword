package org.quarkword.posts.runtime;

import io.quarkus.narayana.jta.QuarkusTransaction;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import org.jboss.logging.Logger;
import org.quarkword.core.PostId;
import org.quarkword.core.SiteContext;
import org.quarkword.core.SiteId;
import org.quarkword.core.UserId;
import org.quarkword.persistence.runtime.TenantIds;
import org.quarkword.posts.OEmbedCachePosts;
import org.quarkword.posts.PostChanges;
import org.quarkword.posts.SaveFilters;

/**
 * {@link OEmbedCachePosts} on the posts table, written through the post save without capability checks and without
 * save filters. A write takes the current user's profile lock (when the user has a profile), then the site's post
 * lock, and only then reads the post named by the key, so two writers of one key leave one post: the second sees the
 * first's post once it holds the lock, because QuarkWord's datasource reads committed data at each statement (as for
 * {@link JpaNavigationFallbacks}).
 */
@ApplicationScoped
public class JpaOEmbedCachePosts implements OEmbedCachePosts {

    private static final Logger LOG = Logger.getLogger(JpaOEmbedCachePosts.class);

    /** The longest key: the slug column's length. */
    private static final int MAX_KEY = 200;

    @Inject
    SiteContext site;

    @Inject
    PostRepository posts;

    @Inject
    PostLocks locks;

    @Inject
    PostWrites writes;

    @Inject
    Acting acting;

    @Override
    @Transactional
    public Optional<String> find(String key) {
        Objects.requireNonNull(key, "key");
        if (!validKey(key)) {
            return Optional.empty();
        }
        try {
            return newest(site.siteId(), key).map(row -> row.content);
        } catch (RuntimeException e) {
            LOG.warnf("the oEmbed cache post %s could not be read: %s", key, e.toString());
            return Optional.empty();
        }
    }

    @Override
    public boolean store(String key, String html) {
        Objects.requireNonNull(key, "key");
        Objects.requireNonNull(html, "html");
        return write(key, Optional.of(html));
    }

    @Override
    public boolean storeUnknown(String key) {
        Objects.requireNonNull(key, "key");
        return write(key, Optional.empty());
    }

    /**
     * Stores {@code html} (updating or creating the post), or {@link #UNKNOWN} when no post exists for empty; whether
     * it wrote.
     */
    private boolean write(String key, Optional<String> html) {
        if (!validKey(key)) {
            LOG.debugf("the oEmbed cache post %s not written: not a cache key", key);
            return false;
        }
        try {
            return QuarkusTransaction.requiringNew().call(() -> {
                SiteId siteId = site.siteId();
                // the lock order: the author's profile, then the site's post lock
                Optional<UserId> user = acting.user();
                long author = user.isPresent() && locks.lockProfile(user.get())
                        ? user.get().value()
                        : 0L;
                locks.lock(siteId);
                // read again under the lock: a writer that took it first may have created the post meanwhile
                Optional<PostEntity> found =
                        newest(siteId, key).flatMap(row -> posts.lockPost(siteId, PostId.of(row.id)));
                if (found.isPresent()) {
                    if (html.isPresent()) {
                        writes.update(
                                siteId,
                                found.get(),
                                PostChanges.builder().content(html.get()).build(),
                                SaveFilters.NONE);
                        return true;
                    }
                    return false;
                }
                // an unpublished post holds the key's name: a new post would be named <key>-2, -3, ... on every
                // render and never found, so nothing is written
                if (named(siteId, key)) {
                    LOG.debugf("the oEmbed cache post %s not written: an unpublished post holds its name", key);
                    return false;
                }
                writes.insert(
                        siteId,
                        PostChanges.builder()
                                .type(TYPE)
                                .status("publish")
                                .slug(key)
                                .content(html.orElse(UNKNOWN))
                                .author(author)
                                .build(),
                        SaveFilters.NONE);
                return true;
            });
        } catch (IllegalStateException e) {
            // the post lock is held by a transaction that waits for this one (a render inside a post write)
            LOG.debugf("the oEmbed cache post %s not written: %s", key, e.getMessage());
        } catch (RuntimeException e) {
            LOG.warnf("the oEmbed cache post %s not written: %s", key, e.toString());
        }
        return false;
    }

    /** The site's published cache post named {@code key}: the newest by date, then by id. */
    private Optional<PostEntity> newest(SiteId siteId, String key) {
        List<PostEntity> rows = posts.find(
                        "siteId = ?1 and type = ?2 and status = 'publish' and slug = ?3"
                                + " order by publishedAt desc, id desc",
                        TenantIds.param(siteId),
                        TYPE,
                        key)
                .page(0, 1)
                .list();
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.get(0));
    }

    /** Whether the site has a cache post named {@code key}, whatever its status. */
    private boolean named(SiteId siteId, String key) {
        return posts.count("siteId = ?1 and type = ?2 and slug = ?3", TenantIds.param(siteId), TYPE, key) > 0;
    }

    /** 1 to {@value #MAX_KEY} lower-case ASCII letters, digits, {@code -} or {@code _}: a slug kept as it is. */
    static boolean validKey(String key) {
        if (key.isEmpty() || key.length() > MAX_KEY) {
            return false;
        }
        for (int i = 0; i < key.length(); i++) {
            char c = key.charAt(i);
            if (!((c >= 'a' && c <= 'z') || (c >= '0' && c <= '9') || c == '-' || c == '_')) {
                return false;
            }
        }
        return true;
    }
}
