package org.quarkword.posts.runtime;

import java.util.function.Supplier;

/**
 * Whether the saves of the calling thread are filtered whatever the caller may save unfiltered: a flag an import sets
 * for its work ({@link org.quarkword.posts.PostImports#filtered}), as WordPress forces its filters on an import in a
 * network. Nothing a request carries sets it.
 */
final class ForcedSaveFilters {

    private static final ThreadLocal<Boolean> FORCED = new ThreadLocal<>();

    private ForcedSaveFilters() {}

    /** Whether the flag is set on the calling thread. */
    static boolean active() {
        return Boolean.TRUE.equals(FORCED.get());
    }

    /** Runs {@code work} with the flag set; it is as it was once the work ends, also when the work throws. */
    static <T> T run(Supplier<T> work) {
        if (active()) {
            return work.get();
        }
        FORCED.set(Boolean.TRUE);
        try {
            return work.get();
        } finally {
            FORCED.remove();
        }
    }
}
