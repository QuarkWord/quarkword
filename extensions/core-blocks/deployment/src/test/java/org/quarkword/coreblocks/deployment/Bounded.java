package org.quarkword.coreblocks.deployment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import com.sun.management.ThreadMXBean;
import java.lang.management.ManagementFactory;
import java.time.Duration;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;

/**
 * The bound every hostile-input test puts on a piece of work: it finishes within 10 seconds and allocates at most
 * {@code 200 * size + 10 MB} on the calling thread, where {@code size} is the input's size in the test's own unit
 * (one character of input, one call).
 */
public final class Bounded {

    private static final Duration LIMIT = Duration.ofSeconds(10);
    private static final long BYTES_PER_UNIT = 200L;
    private static final long FIXED_BYTES = 10_000_000L;

    private Bounded() {}

    public static <T> T bounded(String label, long size, Supplier<T> work) {
        return bounded(label, size, LIMIT, work);
    }

    /**
     * {@link #bounded} with a time budget of its own, for work whose size makes the common limit too close to what a
     * shared CI runner takes. Every caller says why its work needs the budget; the allocation bound is the common one.
     */
    public static <T> T bounded(String label, long size, Duration limit, Supplier<T> work) {
        return assertTimeoutPreemptively(limit, () -> {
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

    /**
     * {@link #bounded} for work run on a new thread whose stack is {@code stackBytes} (the stack size is a request the
     * JVM may round): the work finishes within the time, allocates within the bound on that thread, and throws nothing,
     * a {@link StackOverflowError} included.
     */
    public static <T> T boundedOnStack(String label, long size, long stackBytes, Supplier<T> work) {
        AtomicReference<T> result = new AtomicReference<>();
        AtomicReference<Throwable> failure = new AtomicReference<>();
        AtomicLong allocated = new AtomicLong();
        Thread thread = new Thread(
                null,
                () -> {
                    var threads = (ThreadMXBean) ManagementFactory.getThreadMXBean();
                    long before = threads.getCurrentThreadAllocatedBytes();
                    try {
                        result.set(work.get());
                    } catch (Throwable t) {
                        failure.set(t);
                    }
                    allocated.set(threads.getCurrentThreadAllocatedBytes() - before);
                },
                "bounded-" + stackBytes / 1024 + "k",
                stackBytes);
        thread.setDaemon(true);
        thread.start();
        try {
            thread.join(TimeUnit.MILLISECONDS.convert(LIMIT));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
        assertThat(thread.isAlive())
                .as("%s still running after %s", label, LIMIT)
                .isFalse();
        assertThat(failure.get()).as("what %s threw", label).isNull();
        assertThat(allocated.get())
                .as("bytes allocated for %s (%d units)", label, size)
                .isLessThan(BYTES_PER_UNIT * size + FIXED_BYTES);
        return result.get();
    }
}
