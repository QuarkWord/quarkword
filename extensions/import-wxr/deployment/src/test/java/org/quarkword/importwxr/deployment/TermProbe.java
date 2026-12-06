package org.quarkword.importwxr.deployment;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import java.util.function.Consumer;
import org.quarkword.taxonomy.TermCreated;

/**
 * Sees every term the application creates, inside the transaction that creates it, and runs what a test set: a hook
 * that throws fails that transaction, as an observer of the application would.
 */
@ApplicationScoped
public class TermProbe {

    private volatile Consumer<TermCreated> hook = created -> {};

    void created(@Observes TermCreated created) {
        hook.accept(created);
    }

    public void whenCreated(Consumer<TermCreated> hook) {
        this.hook = hook;
    }

    public void reset() {
        hook = created -> {};
    }
}
