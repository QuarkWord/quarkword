package org.quarkword.posts;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.quarkword.core.PostId;

/**
 * Post meta of the current site with no capability or protected-key check: for QuarkWord's own services that keep data
 * on a post (the content renderer's oEmbed cache). Never exposed to REST. A missing post, or a post of another site,
 * has no values and takes no writes. Each write runs in its own transaction under the site's post lock and the row
 * lock, so concurrent writers of one key leave one consistent list; a write that fails (a refused lock, a database
 * error) is logged and answers as if nothing changed, and never fails the caller.
 */
public interface InternalPostMeta {

    /** The values of {@code key}, in order (copies); empty when the post or the key has none. */
    List<JsonNode> get(PostId post, String key);

    /** {@code add_post_meta} with {@code unique}: appends {@code value}; false when the key already has a value. */
    boolean addUnique(PostId post, String key, JsonNode value);

    /** {@code update_post_meta}: every value of {@code key} becomes {@code value}, added when it has none. */
    void update(PostId post, String key, JsonNode value);

    /** Every key of the post starting with {@code prefix}, with its values (copies), in stored order. */
    Map<String, List<JsonNode>> withPrefix(PostId post, String prefix);

    /** One change of {@link #apply}: {@code add_post_meta} with {@code unique} when {@code addUnique}, else an update. */
    record Change(String key, JsonNode value, boolean addUnique) {

        public Change {
            Objects.requireNonNull(key, "key");
            Objects.requireNonNull(value, "value");
        }
    }

    /**
     * The changes in order, as one write: one transaction under the site's post lock and the row lock, the meta
     * object copied and stored once. A refused or failed write is logged and changes nothing.
     */
    void apply(PostId post, List<Change> changes);
}
