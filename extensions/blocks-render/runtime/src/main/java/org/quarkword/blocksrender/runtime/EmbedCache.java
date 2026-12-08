package org.quarkword.blocksrender.runtime;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.LongNode;
import com.fasterxml.jackson.databind.node.TextNode;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.jboss.logging.Logger;
import org.quarkword.core.PostId;
import org.quarkword.lib.phpserialize.PhpArray;
import org.quarkword.lib.phpserialize.PhpSerialize;
import org.quarkword.lib.phpserialize.PhpValue;
import org.quarkword.posts.InternalPostMeta;

/**
 * WordPress's oEmbed cache on a post: the HTML under {@code _oembed_<key>} with the time of the fetch under
 * {@code _oembed_time_<key>}, or {@code {{unknown}}} without a time when the fetch gave nothing. The key is the md5 of
 * the URL followed by the PHP serialization of the embed attributes, so rows WordPress wrote (imported content) are
 * found. A cached value is used whatever its age; nothing refreshes it on render. A post's {@code _oembed_*} meta is
 * read once per render scope (as WordPress's meta cache holds it for one request) and the writes are collected there
 * and stored by {@link #flush} in one write per post, so content with many URLs costs one read and one locked write.
 */
@ApplicationScoped
public class EmbedCache {

    /** The value WordPress caches for a URL that gave no HTML. */
    public static final String UNKNOWN = "{{unknown}}";

    private static final Logger LOG = Logger.getLogger(EmbedCache.class);

    private final InternalPostMeta meta;

    @Inject
    public EmbedCache(InternalPostMeta meta) {
        this.meta = Objects.requireNonNull(meta, "meta");
    }

    /** A cache lookup: the first stored value, and whether the key had any value at all. */
    public record Cached(boolean present, String value) {

        public Cached {
            Objects.requireNonNull(value, "value");
        }

        static final Cached NONE = new Cached(false, "");

        /** Whether the value counts as cached HTML: PHP's {@code empty} is false for it. */
        public boolean usable() {
            return !ShortcodeValues.phpEmpty(value);
        }
    }

    /**
     * The cache key suffix: the md5 (lower-case hex) of {@code url} (UTF-8) followed by the PHP serialization of
     * {@code attrs} as a PHP array in map order, each name the array key PHP makes of it (integer text becomes an
     * integer key) and each value with its own PHP type.
     */
    public static String key(String url, Map<String, PhpValue> attrs) {
        Objects.requireNonNull(url, "url");
        Objects.requireNonNull(attrs, "attrs");
        PhpArray.Builder array = PhpArray.builder();
        attrs.forEach(array::put);
        byte[] serialized = PhpSerialize.serialize(array.build());
        MessageDigest md5 = MD5.get();
        md5.reset();
        md5.update(url.getBytes(StandardCharsets.UTF_8));
        md5.update(serialized);
        return HexFormat.of().formatHex(md5.digest());
    }

    /** One digest per thread: looking one up for every URL of a long post is costly. */
    private static final ThreadLocal<MessageDigest> MD5 = ThreadLocal.withInitial(() -> {
        try {
            return MessageDigest.getInstance("MD5");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("MD5 is not available", e);
        }
    });

    /** The cached value of {@code key} on {@code post}. */
    public Cached lookup(PostId post, String key) {
        Objects.requireNonNull(post, "post");
        Objects.requireNonNull(key, "key");
        List<JsonNode> values = rows(post).rows.get("_oembed_" + key);
        return values == null || values.isEmpty() ? Cached.NONE : new Cached(true, text(values.get(0)));
    }

    /** Stores fetched HTML and the time of the fetch, replacing what the key held (at the next {@link #flush}). */
    public void store(PostId post, String key, String html) {
        Objects.requireNonNull(html, "html");
        PostRows rows = rows(post);
        rows.change(new InternalPostMeta.Change("_oembed_" + key, TextNode.valueOf(html), false));
        rows.change(new InternalPostMeta.Change(
                "_oembed_time_" + key, LongNode.valueOf(System.currentTimeMillis() / 1000), false));
    }

    /**
     * Stores {@code {{unknown}}} after a fetch that gave nothing, without a time (at the next {@link #flush}): added
     * when the key had no value (so a concurrent render's HTML is not replaced), replacing a value PHP counts as empty
     * otherwise.
     */
    public void storeUnknown(PostId post, String key, Cached before) {
        Objects.requireNonNull(before, "before");
        rows(post).change(new InternalPostMeta.Change("_oembed_" + key, TextNode.valueOf(UNKNOWN), !before.present()));
    }

    /** Writes the changes this render scope has collected, one write per post. */
    public void flush() {
        for (Map.Entry<Long, PostRows> entry : posts().entrySet()) {
            PostRows rows = entry.getValue();
            if (rows.pending.isEmpty()) {
                continue;
            }
            List<InternalPostMeta.Change> changes = List.copyOf(rows.pending);
            rows.pending.clear();
            meta.apply(PostId.of(entry.getKey()), changes);
            // the post's meta changed: the render scope's cached read of it is stale
            RequestRenderScope scope = ScopeAccess.currentImplOrNull();
            if (scope != null) {
                scope.forgetPost(entry.getKey());
            }
        }
    }

    /** A stored value as PHP reads it back as a string. */
    private static String text(JsonNode value) {
        return value.isTextual() ? value.textValue() : value.isValueNode() ? value.asText() : "";
    }

    /** The post's {@code _oembed_*} rows as this render scope sees them, read on first use. */
    private PostRows rows(PostId post) {
        Map<Long, PostRows> posts = posts();
        PostRows rows = posts.get(post.value());
        if (rows == null) {
            Map<String, List<JsonNode>> read;
            try {
                read = meta.withPrefix(post, "_oembed_");
            } catch (RuntimeException e) {
                LOG.warnf("the oEmbed cache of post %d could not be read: %s", post.value(), e.toString());
                read = Map.of();
            }
            rows = new PostRows(new HashMap<>(read));
            posts.put(post.value(), rows);
        }
        return rows;
    }

    private static Map<Long, PostRows> posts() {
        return ScopeAccess.current().slot(Posts.class, Posts::new).posts;
    }

    private static final class Posts {
        final Map<Long, PostRows> posts = new LinkedHashMap<>();
    }

    /** One post's rows as read, with this scope's changes applied, and the changes not written yet. */
    private static final class PostRows {
        final Map<String, List<JsonNode>> rows;
        final List<InternalPostMeta.Change> pending = new ArrayList<>();

        PostRows(Map<String, List<JsonNode>> rows) {
            this.rows = rows;
        }

        void change(InternalPostMeta.Change change) {
            pending.add(change);
            List<JsonNode> values = rows.get(change.key());
            if (change.addUnique()) {
                if (values == null || values.isEmpty()) {
                    rows.put(change.key(), List.of(change.value()));
                }
            } else {
                rows.put(change.key(), List.of(change.value()));
            }
        }
    }
}
