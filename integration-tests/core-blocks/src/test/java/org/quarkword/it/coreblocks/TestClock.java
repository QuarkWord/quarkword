package org.quarkword.it.coreblocks;

import jakarta.enterprise.context.ApplicationScoped;
import java.time.Instant;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import org.quarkword.core.QuarkWordClock;

/**
 * The application's clock in the tests: the system clock, or a pinned instant while a render case runs, so that the
 * render sees the second WordPress's render of the same case started at.
 */
@ApplicationScoped
public class TestClock implements QuarkWordClock {

    private final AtomicReference<Optional<Instant>> pinned = new AtomicReference<>(Optional.empty());

    @Override
    public Instant now() {
        return pinned.get().orElseGet(Instant::now);
    }

    /** Pins the clock to {@code instant}. */
    public void pin(Instant instant) {
        pinned.set(Optional.of(instant));
    }

    /** Back to the system clock. */
    public void release() {
        pinned.set(Optional.empty());
    }
}
