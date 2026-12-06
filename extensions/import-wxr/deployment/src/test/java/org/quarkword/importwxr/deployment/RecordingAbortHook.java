package org.quarkword.importwxr.deployment;

import io.quarkus.arc.Arc;
import io.quarkus.security.identity.CurrentIdentityAssociation;
import jakarta.enterprise.context.ApplicationScoped;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import org.quarkword.importwxr.ImportState;
import org.quarkword.importwxr.runtime.AbortContext;
import org.quarkword.importwxr.runtime.ImportAbortHook;
import org.quarkword.security.SystemIdentity;

/** Records each abort, and whether the hook's work ran as the system. */
@ApplicationScoped
public class RecordingAbortHook implements ImportAbortHook {

    /** An abort the hook saw. */
    public record Abort(long job, ImportState state, boolean ranAsSystem) {}

    private final List<Abort> aborts = new CopyOnWriteArrayList<>();

    /** The aborts seen so far. */
    public List<Abort> aborts() {
        return List.copyOf(aborts);
    }

    @Override
    public void aborted(AbortContext context) {
        boolean system = context.asSystem(() -> SystemIdentity.isSystem(
                Arc.container().instance(CurrentIdentityAssociation.class).get().getIdentity()));
        aborts.add(new Abort(context.id().value(), context.state(), system));
    }
}
