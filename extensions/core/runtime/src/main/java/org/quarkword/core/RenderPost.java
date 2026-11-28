package org.quarkword.core;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * The post a rendering filter chain runs for: WordPress's global {@code $post} while the chain runs. {@code meta}
 * maps each key to its values in stored order; the values handed out are the record's own, so callers must not
 * change them.
 */
public record RenderPost(
        PostId id,
        String type,
        String status,
        Optional<PostId> parent,
        String content,
        String excerpt,
        String password,
        Map<String, List<JsonNode>> meta) {

    public RenderPost {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(type, "type");
        Objects.requireNonNull(status, "status");
        Objects.requireNonNull(parent, "parent");
        Objects.requireNonNull(content, "content");
        Objects.requireNonNull(excerpt, "excerpt");
        Objects.requireNonNull(password, "password");
        Map<String, List<JsonNode>> copy = new LinkedHashMap<>();
        Objects.requireNonNull(meta, "meta")
                .forEach((key, values) -> copy.put(
                        Objects.requireNonNull(key, "meta key"),
                        List.copyOf(Objects.requireNonNull(values, "meta values"))));
        meta = Collections.unmodifiableMap(copy);
    }

    /** The values of one meta key, in order; empty when the key is absent. */
    public List<JsonNode> meta(String key) {
        return meta.getOrDefault(key, List.of());
    }
}
