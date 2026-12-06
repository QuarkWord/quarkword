package org.quarkword.importwxr.deployment;

import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Alternative;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import org.quarkword.importwxr.ImportPhase;
import org.quarkword.importwxr.runtime.ImportContext;
import org.quarkword.importwxr.runtime.ImportStep;
import org.quarkword.importwxr.runtime.ImportSteps;

/**
 * Replaces every phase's step with a probe that records the phase and the position it starts from, then runs the
 * script a test set for that phase.
 */
@Alternative
@Priority(1)
@ApplicationScoped
public class TestSteps extends ImportSteps {

    /** A phase's run as a probe saw it. */
    public record Seen(long job, ImportPhase phase, long position) {}

    /** What a test makes a phase do. */
    @FunctionalInterface
    public interface Script {
        void run(ImportContext context) throws Exception;
    }

    private final List<Seen> seen = new CopyOnWriteArrayList<>();

    private final Map<ImportPhase, Script> scripts = new ConcurrentHashMap<>();

    /** Makes {@code phase} run {@code script} after the probe. */
    public void script(ImportPhase phase, Script script) {
        scripts.put(phase, script);
    }

    @Override
    public Optional<ImportStep> of(ImportPhase phase) {
        return Optional.of(new ImportStep() {
            @Override
            public ImportPhase phase() {
                return phase;
            }

            @Override
            public void run(ImportContext context) throws Exception {
                seen.add(new Seen(context.id().value(), phase, context.position()));
                Script script = scripts.get(phase);
                if (script != null) {
                    script.run(context);
                }
            }
        });
    }

    /** The phases job {@code job} ran, in order, with their starting positions. */
    public List<Seen> ofJob(long job) {
        return seen.stream().filter(s -> s.job() == job).toList();
    }

    public void reset() {
        scripts.clear();
    }
}
