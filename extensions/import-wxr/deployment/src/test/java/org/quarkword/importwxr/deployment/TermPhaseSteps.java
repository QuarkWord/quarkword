package org.quarkword.importwxr.deployment;

import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Alternative;
import java.util.Optional;
import org.quarkword.importwxr.ImportPhase;
import org.quarkword.importwxr.runtime.ImportStep;
import org.quarkword.importwxr.runtime.ImportSteps;

/**
 * Keeps the module's own step for the terms phase and leaves every other phase empty: the term tests then see what
 * the terms phase did, whatever the other phases' steps do, and need no identity provider.
 */
@Alternative
@Priority(1)
@ApplicationScoped
public class TermPhaseSteps extends ImportSteps {

    @Override
    public Optional<ImportStep> of(ImportPhase phase) {
        return phase == ImportPhase.TERMS ? super.of(phase) : Optional.empty();
    }
}
