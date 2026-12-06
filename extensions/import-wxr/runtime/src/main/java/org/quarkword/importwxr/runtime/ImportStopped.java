package org.quarkword.importwxr.runtime;

import java.util.Objects;

/**
 * Thrown by {@link ImportContext#batch} when the job must stop before the batch: a step lets it through, and the
 * batch has written nothing.
 */
public final class ImportStopped extends RuntimeException {

    private static final long serialVersionUID = 1L;

    /** Why the job stops. */
    public enum Reason {
        /** Someone cancelled the job. */
        CANCELLED,
        /** The job's user no longer has the {@code import} capability on the site, or was deleted. */
        FORBIDDEN,
        /** This node's worker is stopping; the job stays running or goes back to the queue. */
        WORKER_STOPPING,
        /** Another worker took the job over; this one leaves it alone. */
        LOST
    }

    private final Reason reason;

    public ImportStopped(Reason reason) {
        super("the import stops: " + reason, null, false, false);
        this.reason = Objects.requireNonNull(reason, "reason");
    }

    public Reason reason() {
        return reason;
    }
}
