package org.quarkword.posts.runtime;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.quarkus.security.ForbiddenException;
import io.quarkus.security.UnauthorizedException;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Supplier;
import org.quarkword.core.PostId;
import org.quarkword.core.QuarkWordClock;
import org.quarkword.core.SiteContext;
import org.quarkword.core.SiteId;
import org.quarkword.persistence.runtime.JsonValues;
import org.quarkword.posts.MetaKeyDefinition;
import org.quarkword.posts.PostException;
import org.quarkword.posts.PostImports;
import org.quarkword.posts.PostParentChanged;
import org.quarkword.posts.PostSnapshot;
import org.quarkword.posts.RegisteredMeta;
import org.quarkword.posts.SaveFilters;

/**
 * The importer's writes. Each checks the {@code import} capability and the post first, then takes the site's post
 * lock and the post's row lock and reads the row again under it, as every writer of the meta column must. Fields are
 * written on the managed row: meta, parent and text move the version, so an editor's save based on an older read is
 * refused, but the modification date stays and no save event fires. Setting a parent fires {@link PostParentChanged}
 * alone, so caches of the post's parent (its permalink's path) forget it.
 */
@ApplicationScoped
public class JpaPostImports implements PostImports {

    @Inject
    SiteContext site;

    @Inject
    PostRepository posts;

    @Inject
    PostLocks locks;

    @Inject
    Acting acting;

    @Inject
    PostWrites writes;

    @Inject
    RegisteredMeta registered;

    @Inject
    PostEvents events;

    @Inject
    QuarkWordClock clock;

    @Override
    public <T> T filtered(Supplier<T> work) {
        Objects.requireNonNull(work, "work");
        acting.require(site.siteId(), "import", Optional.empty());
        return ForcedSaveFilters.run(work);
    }

    @Override
    public SaveFilters saveFilters() {
        SiteId siteId = site.siteId();
        acting.require(siteId, "import", Optional.empty());
        return acting.saveFilters(siteId);
    }

    @Override
    @Transactional(
            dontRollbackOn = {IllegalArgumentException.class, ForbiddenException.class, UnauthorizedException.class})
    public int addMeta(PostId post, List<MetaEntry> entries, boolean skipIdentical) {
        Objects.requireNonNull(entries, "entries");
        List<MetaEntry> stored = new ArrayList<>(entries.size());
        for (MetaEntry entry : entries) {
            Objects.requireNonNull(entry, "entry");
            stored.add(new MetaEntry(entry.key(), JsonValues.requireStorable(entry.value())));
        }
        SiteId siteId = allowed(post);
        PostSnapshot unlocked = snapshot(siteId, post);
        List<MetaEntry> sanitized = new ArrayList<>(stored.size());
        for (MetaEntry entry : stored) {
            if (MetaRows.validKey(entry.key())) {
                sanitized.add(new MetaEntry(entry.key(), sanitize(unlocked, entry.key(), entry.value())));
            }
        }
        PostEntity row = locked(siteId, post);
        ObjectNode meta = MetaRows.copy(row.meta);
        int added = 0;
        for (MetaEntry entry : sanitized) {
            if (skipIdentical && holds(row.meta, entry.key(), entry.value())) {
                continue;
            }
            MetaRows.add(meta, entry.key(), entry.value(), false);
            added++;
        }
        if (added > 0) {
            writes.written(() -> {
                row.meta = meta;
                posts.flush();
                return null;
            });
        }
        return added;
    }

    @Override
    @Transactional(
            dontRollbackOn = {IllegalArgumentException.class, ForbiddenException.class, UnauthorizedException.class})
    public void replaceMeta(PostId post, String key, List<JsonNode> values) {
        Objects.requireNonNull(key, "key");
        Objects.requireNonNull(values, "values");
        List<JsonNode> given = values.stream().map(JsonValues::requireStorable).toList();
        SiteId siteId = allowed(post);
        if (!MetaRows.validKey(key)) {
            return;
        }
        PostSnapshot unlocked = snapshot(siteId, post);
        List<JsonNode> stored =
                given.stream().map(value -> sanitize(unlocked, key, value)).toList();
        PostEntity row = locked(siteId, post);
        ObjectNode meta = MetaRows.copy(row.meta);
        if (stored.isEmpty()) {
            if (meta.remove(key) == null) {
                return;
            }
        } else {
            ArrayNode array = meta.putArray(key);
            stored.forEach(array::add);
        }
        writes.written(() -> {
            row.meta = meta;
            posts.flush();
            return null;
        });
    }

    @Override
    @Transactional(
            dontRollbackOn = {IllegalArgumentException.class, ForbiddenException.class, UnauthorizedException.class})
    public void stick(PostId post) {
        SiteId siteId = allowed(post);
        PostEntity row = locked(siteId, post);
        if (!row.sticky) {
            writes.setSticky(siteId, row, true);
        }
    }

    @Override
    @Transactional(
            dontRollbackOn = {IllegalArgumentException.class, ForbiddenException.class, UnauthorizedException.class})
    public void setParent(PostId post, PostId parent) {
        Objects.requireNonNull(parent, "parent");
        SiteId siteId = allowed(post);
        if (posts.findPost(siteId, parent).isEmpty()) {
            throw new PostException("invalid_parent", "Invalid post parent ID: " + parent.value());
        }
        PostEntity row = locked(siteId, post);
        writes.written(() -> {
            row.parentId = parent.value();
            posts.flush();
            return null;
        });
        events.parentChanged(siteId, PostDates.now(clock), post, parent);
    }

    @Override
    @Transactional(
            dontRollbackOn = {IllegalArgumentException.class, ForbiddenException.class, UnauthorizedException.class})
    public void replaceText(PostId post, String content, String excerpt) {
        Objects.requireNonNull(content, "content");
        Objects.requireNonNull(excerpt, "excerpt");
        SiteId siteId = allowed(post);
        PostEntity row = locked(siteId, post);
        boolean changed = !row.content.equals(content) || !row.excerpt.equals(excerpt);
        writes.written(() -> {
            row.content = content;
            row.excerpt = excerpt;
            posts.flush();
            return null;
        });
        if (changed) {
            events.textReplaced(siteId, PostDates.now(clock), post, row.type);
        }
    }

    /** The current site, once the caller may import there and the post is one of its posts. */
    private SiteId allowed(PostId post) {
        Objects.requireNonNull(post, "post");
        SiteId siteId = site.siteId();
        acting.require(siteId, "import", Optional.empty());
        if (posts.findPost(siteId, post).isEmpty()) {
            throw PostException.invalidPost(post);
        }
        return siteId;
    }

    /** The stored post, read without locks: what a registered key's sanitizer is told. */
    private PostSnapshot snapshot(SiteId siteId, PostId post) {
        return posts.findPost(siteId, post)
                .map(PostEntity::toSnapshot)
                .orElseThrow(() -> PostException.invalidPost(post));
    }

    /**
     * A value as {@code add_post_meta} stores it: a key registered for the post's type (its own registration, else
     * the one for every type) runs through its sanitizer with the caller's identity, as WordPress's
     * {@code sanitize_meta} does; any other key is stored as given.
     */
    private JsonNode sanitize(PostSnapshot post, String key, JsonNode value) {
        List<MetaKeyDefinition> keys = registered.keys(post.type());
        for (int i = keys.size() - 1; i >= 0; i--) {
            if (keys.get(i).key().equals(key)) {
                return registered.sanitize(post, keys.get(i), value);
            }
        }
        return value;
    }

    /** The post under the site's post lock and its row lock, read again. */
    private PostEntity locked(SiteId siteId, PostId post) {
        locks.lock(siteId);
        return posts.lockPost(siteId, post).orElseThrow(() -> PostException.invalidPost(post));
    }

    private static boolean holds(JsonNode meta, String key, JsonNode value) {
        JsonNode list = meta == null ? null : meta.get(key);
        if (list == null || !list.isArray()) {
            return false;
        }
        for (JsonNode existing : list) {
            if (JpaRegisteredMeta.sameStored(existing, value)) {
                return true;
            }
        }
        return false;
    }
}
