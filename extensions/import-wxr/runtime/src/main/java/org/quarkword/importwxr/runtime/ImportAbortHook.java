package org.quarkword.importwxr.runtime;

/**
 * Work that must still be done when a job ends without finishing, failed or cancelled, such as recounting the terms
 * that its committed batches changed: an {@code @ApplicationScoped} bean. Hooks run on the worker's thread after the
 * last batch and before the job is marked ended and its files are deleted; their writes go through
 * {@link AbortContext#asSystem}, since the job's user may be the reason it stopped (steps get no such way). A hook
 * that throws is logged and the others still run. When the application stops during the hooks, the job is taken up
 * again later and stops again, so the hooks run again: they must be repeatable. They also run for a job whose stored
 * state could not be read, so they rely only on what {@link AbortContext} gives.
 */
public interface ImportAbortHook {

    void aborted(AbortContext context) throws Exception;
}
