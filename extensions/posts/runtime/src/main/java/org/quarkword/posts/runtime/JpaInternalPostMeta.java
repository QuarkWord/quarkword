package org.quarkword.posts.runtime;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.quarkus.narayana.jta.QuarkusTransaction;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Predicate;
import org.jboss.logging.Logger;
import org.quarkword.core.PostId;
import org.quarkword.core.QuarkWordClock;
import org.quarkword.core.SiteContext;
import org.quarkword.core.SiteId;
import org.quarkword.persistence.runtime.JsonValues;
import org.quarkword.posts.InternalPostMeta;

/**
 * Internal post meta on the post row's meta object. Reads join the caller's transaction (or run in one of their own);
 * writes run in a new transaction under the site's post lock and the row lock, as {@link JpaPostMeta}'s do, so they
 * commit whatever the caller's transaction does and never mark it for rollback. A failed write is logged.
 */
@ApplicationScoped
public class JpaInternalPostMeta implements InternalPostMeta {

    private static final Logger LOG = Logger.getLogger(JpaInternalPostMeta.class);

    @Inject
    SiteContext site;

    @Inject
    PostRepository posts;

    @Inject
    PostLocks locks;

    @Inject
    PostEvents events;

    @Inject
    QuarkWordClock clock;

    @Override
    @Transactional
    public List<JsonNode> get(PostId post, String key) {
        Objects.requireNonNull(post, "post");
        Objects.requireNonNull(key, "key");
        Optional<PostEntity> row = posts.findPost(site.siteId(), post);
        return row.isEmpty() ? List.of() : MetaRows.values(row.get().meta, key);
    }

    @Override
    @Transactional
    public Map<String, List<JsonNode>> withPrefix(PostId post, String prefix) {
        Objects.requireNonNull(post, "post");
        Objects.requireNonNull(prefix, "prefix");
        Optional<PostEntity> row = posts.findPost(site.siteId(), post);
        Map<String, List<JsonNode>> found = new LinkedHashMap<>();
        if (row.isPresent() && row.get().meta != null && row.get().meta.isObject()) {
            row.get().meta.properties().forEach(entry -> {
                if (entry.getKey().startsWith(prefix)) {
                    found.put(entry.getKey(), MetaRows.values(row.get().meta, entry.getKey()));
                }
            });
        }
        return found;
    }

    @Override
    public boolean addUnique(PostId post, String key, JsonNode value) {
        JsonNode stored = JsonValues.requireStorable(Objects.requireNonNull(value, "value"));
        return write(post, List.of(key), meta -> MetaRows.add(meta, key, stored, true));
    }

    @Override
    public void update(PostId post, String key, JsonNode value) {
        JsonNode stored = JsonValues.requireStorable(Objects.requireNonNull(value, "value"));
        write(post, List.of(key), meta -> MetaRows.update(meta, key, stored));
    }

    @Override
    public void apply(PostId post, List<Change> changes) {
        Objects.requireNonNull(changes, "changes");
        List<Change> valid = new ArrayList<>();
        List<String> keys = new ArrayList<>();
        for (Change change : changes) {
            if (MetaRows.validKey(change.key())) {
                valid.add(new Change(change.key(), JsonValues.requireStorable(change.value()), change.addUnique()));
                keys.add(change.key());
            }
        }
        if (valid.isEmpty()) {
            return;
        }
        write(post, keys, meta -> {
            boolean changed = false;
            for (Change change : valid) {
                changed |= change.addUnique()
                        ? MetaRows.add(meta, change.key(), change.value(), true)
                        : MetaRows.update(meta, change.key(), change.value());
            }
            return changed;
        });
    }

    private boolean write(PostId post, List<String> keys, Predicate<ObjectNode> change) {
        Objects.requireNonNull(post, "post");
        for (String key : keys) {
            if (!MetaRows.validKey(Objects.requireNonNull(key, "key"))) {
                return false;
            }
        }
        try {
            return QuarkusTransaction.requiringNew().call(() -> {
                SiteId siteId = site.siteId();
                if (posts.findPost(siteId, post).isEmpty()) {
                    return false;
                }
                locks.lock(siteId);
                Optional<PostEntity> row = posts.lockPost(siteId, post);
                if (row.isEmpty()) {
                    return false;
                }
                ObjectNode meta = MetaRows.copy(row.get().meta);
                if (!change.test(meta)) {
                    return false;
                }
                row.get().meta = meta;
                for (String key : keys) {
                    events.metaChanged(siteId, clock.now(), post, key);
                }
                return true;
            });
        } catch (IllegalStateException e) {
            // the post lock is held by a transaction that waits for this one (a render inside a post write)
            LOG.debugf("%d internal meta keys of post %d not written: %s", keys.size(), post.value(), e.getMessage());
            return false;
        } catch (RuntimeException e) {
            LOG.warnf("%d internal meta keys of post %d not written: %s", keys.size(), post.value(), e.toString());
            return false;
        }
    }
}
