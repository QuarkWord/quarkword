package org.quarkword.importwxr.deployment;

import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Alternative;
import java.util.Optional;
import org.quarkword.importwxr.ImportPhase;
import org.quarkword.importwxr.runtime.ImportStep;
import org.quarkword.importwxr.runtime.ImportSteps;

/**
 * Keeps the module's own steps for the authors, terms and items phases and leaves every later phase empty: the item
 * tests then see what the items phase left, before any fix-up.
 */
@Alternative
@Priority(1)
@ApplicationScoped
public class ItemPhaseSteps extends ImportSteps {

    @Override
    public Optional<ImportStep> of(ImportPhase phase) {
        return switch (phase) {
            case AUTHORS, TERMS, ITEMS -> super.of(phase);
            default -> Optional.empty();
        };
    }
}
