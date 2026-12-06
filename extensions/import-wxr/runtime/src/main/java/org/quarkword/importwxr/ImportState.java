package org.quarkword.importwxr;

/** Where a job is in its life. QUEUED and RUNNING jobs are active: a site has at most one. */
public enum ImportState {
    QUEUED,
    RUNNING,
    DONE,
    FAILED,
    CANCELLED;

    /** Whether the job has ended. */
    public boolean finished() {
        return this == DONE || this == FAILED || this == CANCELLED;
    }
}
