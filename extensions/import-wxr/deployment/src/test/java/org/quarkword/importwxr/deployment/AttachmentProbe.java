package org.quarkword.importwxr.deployment;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import java.util.function.Consumer;
import org.quarkword.posts.AttachmentAdded;

/**
 * Sees every attachment post the application creates, inside the transaction that creates it, after its file was
 * stored, and runs what a test set: a hook that throws fails that transaction, as an observer of the application
 * would.
 */
@ApplicationScoped
public class AttachmentProbe {

    private volatile Consumer<AttachmentAdded> hook = added -> {};

    void added(@Observes AttachmentAdded added) {
        hook.accept(added);
    }

    public void whenAdded(Consumer<AttachmentAdded> hook) {
        this.hook = hook;
    }

    public void reset() {
        hook = added -> {};
    }
}
