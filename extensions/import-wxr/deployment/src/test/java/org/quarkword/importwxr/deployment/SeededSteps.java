package org.quarkword.importwxr.deployment;

import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Alternative;
import java.util.Optional;
import org.quarkword.importwxr.ImportPhase;
import org.quarkword.importwxr.runtime.ImportContext;
import org.quarkword.importwxr.runtime.ImportStep;
import org.quarkword.importwxr.runtime.ImportSteps;

/**
 * Keeps the module's own step of every phase, unless a test gives the items phase a script: the script then stands
 * for the items of a large export, written straight into the tables, and every later phase works on what it left.
 */
@Alternative
@Priority(1)
@ApplicationScoped
public class SeededSteps extends ImportSteps {

    /** What a test makes the items phase do. */
    @FunctionalInterface
    public interface Script {
        void run(ImportContext context) throws Exception;
    }

    private volatile Script items;

    public void items(Script script) {
        items = script;
    }

    public void reset() {
        items = null;
    }

    @Override
    public Optional<ImportStep> of(ImportPhase phase) {
        Script script = items;
        if (phase != ImportPhase.ITEMS || script == null) {
            return super.of(phase);
        }
        return Optional.of(new ImportStep() {
            @Override
            public ImportPhase phase() {
                return phase;
            }

            @Override
            public void run(ImportContext context) throws Exception {
                script.run(context);
            }
        });
    }
}
