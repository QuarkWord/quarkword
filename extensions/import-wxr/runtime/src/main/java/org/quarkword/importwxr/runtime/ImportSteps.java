package org.quarkword.importwxr.runtime;

import io.quarkus.arc.All;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.quarkword.importwxr.ImportPhase;

/** The step of each phase, from the {@link ImportStep} beans; two steps of one phase fail the start. */
@ApplicationScoped
public class ImportSteps {

    @Inject
    @All
    List<ImportStep> steps;

    private volatile Map<ImportPhase, ImportStep> byPhase;

    /**
     * Checks that no phase has two steps.
     *
     * @throws IllegalStateException naming both steps otherwise
     */
    public void validate() {
        byPhase();
    }

    /** The step of {@code phase}, when there is one. */
    public Optional<ImportStep> of(ImportPhase phase) {
        return Optional.ofNullable(byPhase().get(phase));
    }

    private Map<ImportPhase, ImportStep> byPhase() {
        Map<ImportPhase, ImportStep> map = byPhase;
        if (map == null) {
            map = new EnumMap<>(ImportPhase.class);
            for (ImportStep step : steps) {
                ImportStep other = map.putIfAbsent(step.phase(), step);
                if (other != null) {
                    throw new IllegalStateException("two import steps for the phase " + step.phase() + ": "
                            + other.getClass().getName() + " and "
                            + step.getClass().getName());
                }
            }
            byPhase = map;
        }
        return map;
    }
}
