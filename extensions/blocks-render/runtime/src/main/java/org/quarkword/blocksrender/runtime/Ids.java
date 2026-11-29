package org.quarkword.blocksrender.runtime;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

/**
 * The id counters WordPress keeps in statics for one PHP request: the one counter {@code wp_unique_id} shares between
 * every prefix, the counter per prefix of {@code wp_unique_prefixed_id}, and the gallery instance number. They start
 * at 1, count every call and are never reset while the scope lives. Not thread-safe.
 */
final class Ids {

    private final Map<String, Long> prefixed = new HashMap<>();
    private long shared;
    private int galleryInstances;

    /** {@code prefix} followed by the next value of the shared counter. */
    String uniqueId(String prefix) {
        Objects.requireNonNull(prefix, "prefix");
        shared++;
        return prefix + shared;
    }

    /** {@code prefix} followed by the next value of that prefix's own counter. */
    String uniquePrefixedId(String prefix) {
        Objects.requireNonNull(prefix, "prefix");
        long next = prefixed.merge(prefix, 1L, Long::sum);
        return prefix + next;
    }

    /** The next gallery instance number. */
    int nextGalleryInstance() {
        galleryInstances++;
        return galleryInstances;
    }
}
