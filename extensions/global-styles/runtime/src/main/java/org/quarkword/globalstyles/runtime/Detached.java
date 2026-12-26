package org.quarkword.globalstyles.runtime;

import java.util.function.Supplier;
import org.jboss.logging.Logger;

/**
 * Work an observer hands to a virtual thread of its own, with no context of the observing thread: a site scope opened
 * there is never joined to the caller's request, identity or transaction. What the work throws is logged, never
 * rethrown.
 */
final class Detached {

    private static final Logger LOG = Logger.getLogger(Detached.class);

    private Detached() {}

    /** Starts {@code work} on a new virtual thread named {@code name}; a failure is logged with {@code failure}. */
    static void start(String name, Runnable work, Supplier<String> failure) {
        try {
            Thread.ofVirtual().name(name).start(() -> {
                try {
                    work.run();
                } catch (Throwable thrown) {
                    LOG.warn(failure.get(), thrown);
                }
            });
        } catch (RuntimeException | Error thrown) {
            LOG.warn(failure.get(), thrown);
        }
    }
}
