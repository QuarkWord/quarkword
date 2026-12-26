package org.quarkword.globalstyles.deployment;

import java.time.Duration;
import java.util.function.BooleanSupplier;

/** Waits for work an observer runs on a thread of its own. */
public final class Eventually {

    /** How long a test waits for that work. */
    static final Duration WAIT = Duration.ofSeconds(20);

    /** How long a test watches for a change that must not come. */
    static final Duration QUIET = Duration.ofSeconds(2);

    private Eventually() {}

    /** Waits until {@code condition} holds, at most {@link #WAIT}; whether it held. */
    public static boolean holds(BooleanSupplier condition) {
        long end = System.nanoTime() + WAIT.toNanos();
        while (System.nanoTime() < end) {
            if (condition.getAsBoolean()) {
                return true;
            }
            pause();
        }
        return condition.getAsBoolean();
    }

    /** Whether {@code condition} holds all along {@link #QUIET}. */
    public static boolean stays(BooleanSupplier condition) {
        long end = System.nanoTime() + QUIET.toNanos();
        while (System.nanoTime() < end) {
            if (!condition.getAsBoolean()) {
                return false;
            }
            pause();
        }
        return condition.getAsBoolean();
    }

    private static void pause() {
        try {
            Thread.sleep(50);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }
}
