package org.quarkword.blocksrender.runtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import com.sun.management.ThreadMXBean;
import java.lang.management.ManagementFactory;
import java.time.Duration;
import java.util.function.Supplier;

/**
 * The bound every hostile-input test puts on a piece of work: it finishes within 10 seconds and allocates at most
 * {@code 200 * size + 10 MB} on the calling thread, where {@code size} is the input's size in the test's own unit
 * (one character of input, one call, one block). Shared by the module's hostile tests and the block-supports ones.
 */
public final class Bounded {

    private static final Duration LIMIT = Duration.ofSeconds(10);
    private static final long BYTES_PER_UNIT = 200L;
    private static final long FIXED_BYTES = 10_000_000L;

    private Bounded() {}

    public static <T> T bounded(String label, long size, Supplier<T> work) {
        return assertTimeoutPreemptively(LIMIT, () -> {
            var threads = (ThreadMXBean) ManagementFactory.getThreadMXBean();
            long before = threads.getCurrentThreadAllocatedBytes();
            T result = work.get();
            long allocated = threads.getCurrentThreadAllocatedBytes() - before;
            assertThat(allocated)
                    .as("bytes allocated for %s (%d units)", label, size)
                    .isLessThan(BYTES_PER_UNIT * size + FIXED_BYTES);
            return result;
        });
    }
}
