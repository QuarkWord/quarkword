package org.quarkword.importwxr.deployment;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import java.util.function.Consumer;
import org.quarkword.posts.PostCreated;

/**
 * Sees every post the application creates, inside the transaction that creates it, and runs what a test set: a hook
 * that throws fails that transaction, as an observer of the application would.
 */
@ApplicationScoped
public class PostProbe {

    private volatile Consumer<PostCreated> hook = created -> {};

    void created(@Observes PostCreated created) {
        hook.accept(created);
    }

    public void whenCreated(Consumer<PostCreated> hook) {
        this.hook = hook;
    }

    public void reset() {
        hook = created -> {};
    }
}
