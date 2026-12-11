package org.quarkword.coreblocks.deployment;

import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Alternative;
import java.time.Instant;
import java.util.concurrent.atomic.AtomicReference;
import org.quarkword.core.QuarkWordClock;

/**
 * A clock the test sets; it replaces the system clock in the applications whose archive holds it. It starts at
 * {@link #START}.
 */
@Alternative
@Priority(1)
@ApplicationScoped
public class PinnedClock implements QuarkWordClock {

    /** The time the clock shows until a test sets another. */
    public static final Instant START = Instant.parse("2026-12-08T00:00:00Z");

    private final AtomicReference<Instant> now = new AtomicReference<>(START);

    @Override
    public Instant now() {
        return now.get();
    }

    /** Pins the clock at {@code instant}. */
    public void set(Instant instant) {
        now.set(instant);
    }
}
