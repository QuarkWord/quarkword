package org.quarkword.importwxr.deployment;

import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Alternative;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import org.quarkword.importwxr.ImportPhase;
import org.quarkword.importwxr.runtime.ImportContext;
import org.quarkword.importwxr.runtime.ImportStep;
import org.quarkword.importwxr.runtime.ImportSteps;

/**
 * Keeps the module's own step for the authors phase and leaves every other phase empty, unless a test gives it a
 * script: the author tests then see what the authors phase did, whatever the other phases' steps do.
 */
@Alternative
@Priority(1)
@ApplicationScoped
public class AuthorPhaseSteps extends ImportSteps {

    /** What a test makes a phase do. */
    @FunctionalInterface
    public interface Script {
        void run(ImportContext context) throws Exception;
    }

    private final Map<ImportPhase, Script> scripts = new ConcurrentHashMap<>();

    /** Makes {@code phase}, any but the authors phase, run {@code script}. */
    public void script(ImportPhase phase, Script script) {
        if (phase == ImportPhase.AUTHORS) {
            throw new IllegalArgumentException("the authors phase keeps its own step");
        }
        scripts.put(phase, script);
    }

    @Override
    public Optional<ImportStep> of(ImportPhase phase) {
        if (phase == ImportPhase.AUTHORS) {
            return super.of(phase);
        }
        Script script = scripts.get(phase);
        if (script == null) {
            return Optional.empty();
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

    public void reset() {
        scripts.clear();
    }
}
