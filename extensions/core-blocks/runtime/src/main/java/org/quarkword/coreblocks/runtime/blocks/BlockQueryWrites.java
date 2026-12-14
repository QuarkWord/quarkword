package org.quarkword.coreblocks.runtime.blocks;

import jakarta.enterprise.context.RequestScoped;
import jakarta.enterprise.event.Observes;
import jakarta.enterprise.event.Reception;
import jakarta.inject.Inject;
import org.quarkword.blocksrender.BlockRenders;
import org.quarkword.core.OptionChanged;
import org.quarkword.posts.AttachmentAdded;
import org.quarkword.posts.AttachmentEdited;
import org.quarkword.posts.PostDeleted;
import org.quarkword.posts.PostMetaChanged;
import org.quarkword.posts.PostParentChanged;
import org.quarkword.posts.PostRestored;
import org.quarkword.posts.PostSaved;
import org.quarkword.posts.PostTrashed;
import org.quarkword.posts.StickyChanged;
import org.quarkword.security.MembershipChanged;
import org.quarkword.security.SuperAdminChanged;
import org.quarkword.taxonomy.TermCreated;
import org.quarkword.taxonomy.TermDeleted;
import org.quarkword.taxonomy.TermUpdated;
import org.quarkword.taxonomy.TermsAssigned;

/**
 * The writes of a request that make its block query memo ({@link BlockQueryMemo}) forget every page, as WordPress's
 * query cache stops answering once the posts' (or, for a query with term filters, the terms') last change moves on.
 * Created in a request when a block query is kept ({@link #watch}), so a request without one pays nothing. Public
 * like the core renderers' collaborators that inject it; it is not an API.
 */
@RequestScoped
public class BlockQueryWrites {

    @Inject
    BlockRenders renders;

    /** Makes sure the request's observer exists, so the writes that follow are seen. */
    public void watch() {
        // creating the bean is the point
    }

    void postSaved(@Observes(notifyObserver = Reception.IF_EXISTS) PostSaved event) {
        forget();
    }

    void postTrashed(@Observes(notifyObserver = Reception.IF_EXISTS) PostTrashed event) {
        forget();
    }

    void postRestored(@Observes(notifyObserver = Reception.IF_EXISTS) PostRestored event) {
        forget();
    }

    void postDeleted(@Observes(notifyObserver = Reception.IF_EXISTS) PostDeleted event) {
        forget();
    }

    void parentChanged(@Observes(notifyObserver = Reception.IF_EXISTS) PostParentChanged event) {
        forget();
    }

    void attachmentAdded(@Observes(notifyObserver = Reception.IF_EXISTS) AttachmentAdded event) {
        forget();
    }

    void attachmentEdited(@Observes(notifyObserver = Reception.IF_EXISTS) AttachmentEdited event) {
        forget();
    }

    void metaChanged(@Observes(notifyObserver = Reception.IF_EXISTS) PostMetaChanged event) {
        forget();
    }

    void stickyChanged(@Observes(notifyObserver = Reception.IF_EXISTS) StickyChanged event) {
        forget();
    }

    void termsAssigned(@Observes(notifyObserver = Reception.IF_EXISTS) TermsAssigned event) {
        forget();
    }

    void termCreated(@Observes(notifyObserver = Reception.IF_EXISTS) TermCreated event) {
        forget();
    }

    void termUpdated(@Observes(notifyObserver = Reception.IF_EXISTS) TermUpdated event) {
        forget();
    }

    void termDeleted(@Observes(notifyObserver = Reception.IF_EXISTS) TermDeleted event) {
        forget();
    }

    void optionChanged(@Observes(notifyObserver = Reception.IF_EXISTS) OptionChanged event) {
        forget();
    }

    void membershipChanged(@Observes(notifyObserver = Reception.IF_EXISTS) MembershipChanged event) {
        forget();
    }

    void superAdminChanged(@Observes(notifyObserver = Reception.IF_EXISTS) SuperAdminChanged event) {
        forget();
    }

    private void forget() {
        BlockQueryMemo.of(renders.scope()).forget();
    }
}
