package org.quarkword.importwxr.runtime;

import org.quarkword.importwxr.ImportPhase;

/**
 * The work of one phase of an import: an {@code @ApplicationScoped} bean, at most one per phase. A phase without a
 * step does nothing.
 *
 * <p>The step runs on the worker's thread, outside any site scope and transaction. It does its writes in batches
 * through {@link ImportContext#batch}, starting from {@link ImportContext#position()}: after a restart the phase runs
 * again from the last batch that committed, so a step must be able to continue from any position it checkpointed. An
 * {@link ImportStopped} thrown by a batch must be let through.
 */
public interface ImportStep {

    /** The phase this step does. */
    ImportPhase phase();

    void run(ImportContext context) throws Exception;
}
