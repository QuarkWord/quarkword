package org.quarkword.blocksrender.runtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import com.sun.management.ThreadMXBean;
import java.lang.management.ManagementFactory;
import java.time.Duration;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;
import org.assertj.core.data.Percentage;

/**
 * The bound every hostile-input test puts on a piece of work: it finishes within 10 seconds and allocates at most
 * {@code 200 * size + 10 MB} on the calling thread, where {@code size} is the input's size in the test's own unit
 * (one character of input, one call, one block). Shared by the module's hostile tests and the block-supports ones.
 */
public final class Bounded {

    private static final Duration LIMIT = Duration.ofSeconds(10);
    private static final long BYTES_PER_UNIT = 200L;
    private static final long FIXED_BYTES = 10_000_000L;

    /**
     * The stack of the thread {@link #boundedOnStack} runs its work on. A Java thread's stack comes from glibc, which
     * gives a new thread the stack of an exited one when that stack is at least as large as asked and at most four
     * times larger: a thread asked for 512 KB may run on the 1 MB stack of an exited worker, so the stack of a thread
     * asked for a small size depends on which threads ended before it. No thread here has a larger stack than this
     * one, so a thread asked for it gets exactly this size, a fresh stack or one of the same size.
     */
    private static final long CARRIER = 64L << 20;

    /**
     * The stack of the second thread that measures the padding frame. Less than a quarter of {@link #CARRIER}, so the
     * stack of the carrier that exited just before is never given to it, and larger than any stack a test or the
     * application's threads have.
     */
    private static final long SMALLER_CARRIER = 12L << 20;

    /**
     * How far from a whole number the measured padding frame may be: the two capacities are counted in whole frames,
     * so the measure is off by up to two frames in about a million, far less than this.
     */
    private static final double FRAME_TOLERANCE = 0.01;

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
     * {@link #bounded} for work run with {@code stackBytes} of stack, exactly, whatever stacks glibc keeps: the work
     * finishes within the time, allocates within the bound on its thread, and throws nothing, a
     * {@link StackOverflowError} included.
     */
    public static <T> T boundedOnStack(String label, long size, long stackBytes, Supplier<T> work) {
        return boundedOnStack(label, size, stackBytes, LIMIT, work);
    }

    /**
     * {@link #boundedOnStack} with a time budget of its own, for work that runs in an interpreting JVM; every caller
     * says why its work needs the budget.
     *
     * <p>The work runs on a {@link #CARRIER} thread whose stack is first taken by padding frames down to
     * {@code stackBytes}: the carrier's stack, less the padding, is what a thread of {@code stackBytes} has, guard
     * zones included. The padding frame's size is measured as the work's thread will run it, on two carriers, and the
     * work's carrier is checked to hold as many padding frames as the first.
     *
     * <p>Keep this method, {@code capacityOn} and {@link Padding} in sync with the copy in core-blocks deployment's test {@code Bounded}: no
     * test library both modules use fits them (the generators' library has no assertions, and the WordPress core data
     * is left off one run's class path).
     *
     * <p>The measure holds only while the padding frame keeps one size: the larger carrier is measured again after the
     * smaller one and must hold as many frames, and the frame's size must come out a whole number of bytes (a frame is
     * a whole number of words; a size between two whole numbers means the two carriers ran the padding compiled
     * differently).
     */
    public static <T> T boundedOnStack(String label, long size, long stackBytes, Duration limit, Supplier<T> work) {
        assertThat(stackBytes).as("stack for %s", label).isLessThan(SMALLER_CARRIER);
        long larger = capacityOn(CARRIER);
        long smaller = capacityOn(SMALLER_CARRIER);
        long largerAgain = capacityOn(CARRIER);
        assertThat(larger).as("padding frames of the carriers").isGreaterThan(smaller);
        assertThat(largerAgain)
                .as("padding frames of the larger carrier, measured again")
                .isCloseTo(larger, Percentage.withPercentage(0.1));
        double frameBytes = (double) (CARRIER - SMALLER_CARRIER) / (larger - smaller);
        assertThat(frameBytes).as("bytes of a padding frame").isCloseTo(Math.rint(frameBytes), within(FRAME_TOLERANCE));
        long padding = Math.round((CARRIER - stackBytes) / frameBytes);
        AtomicLong capacity = new AtomicLong();
        AtomicReference<T> result = new AtomicReference<>();
        AtomicReference<Throwable> failure = new AtomicReference<>();
        AtomicLong allocated = new AtomicLong();
        Thread thread = new Thread(
                null,
                () -> {
                    Padding.warm();
                    capacity.set(Padding.capacity());
                    var threads = (ThreadMXBean) ManagementFactory.getThreadMXBean();
                    long before = threads.getCurrentThreadAllocatedBytes();
                    try {
                        Padding.run((int) padding, () -> result.set(work.get()));
                    } catch (Throwable t) {
                        failure.set(t);
                    }
                    allocated.set(threads.getCurrentThreadAllocatedBytes() - before);
                },
                "bounded-" + stackBytes / 1024 + "k",
                CARRIER);
        thread.setDaemon(true);
        thread.start();
        try {
            thread.join(TimeUnit.MILLISECONDS.convert(limit));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
        assertThat(thread.isAlive())
                .as("%s still running after %s", label, limit)
                .isFalse();
        assertThat(capacity.get())
                .as("padding frames of the carrier of %s", label)
                .isCloseTo(larger, Percentage.withPercentage(0.1));
        assertThat(failure.get()).as("what %s threw", label).isNull();
        assertThat(allocated.get())
                .as("bytes allocated for %s (%d units)", label, size)
                .isLessThan(BYTES_PER_UNIT * size + FIXED_BYTES);
        return result.get();
    }

    private static long capacityOn(long stack) {
        AtomicLong capacity = new AtomicLong();
        Thread thread = new Thread(
                null,
                () -> {
                    Padding.warm();
                    capacity.set(Padding.capacity());
                },
                "carrier-" + (stack >> 20) + "m",
                stack);
        thread.start();
        try {
            thread.join();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
        return capacity.get();
    }

    /**
     * Frames of one size that take a thread's stack: a recursion that runs its action at the bottom. The same method
     * is measured and then takes the stack, warmed first on each thread so that it runs compiled as it was measured.
     */
    private static final class Padding {

        private static volatile int last;

        private final Runnable action;

        private Padding(Runnable action) {
            this.action = action;
        }

        static void run(int frames, Runnable action) {
            new Padding(action).down(frames);
        }

        private void down(int frames) {
            last = frames;
            if (frames == 0) {
                action.run();
            } else {
                down(frames - 1);
            }
        }

        /** How many frames fit on this thread's stack. */
        static long capacity() {
            try {
                run(Integer.MAX_VALUE, () -> {});
            } catch (StackOverflowError expected) {
                // the bottom
            }
            return (long) Integer.MAX_VALUE - last;
        }

        /** Runs the recursion until it is compiled as the work's thread will run it. */
        static void warm() {
            for (int i = 0; i < 3; i++) {
                capacity();
            }
        }
    }
}
