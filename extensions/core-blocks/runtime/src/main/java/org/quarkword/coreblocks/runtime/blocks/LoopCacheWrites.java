package org.quarkword.coreblocks.runtime.blocks;

import jakarta.enterprise.context.RequestScoped;
import jakarta.enterprise.event.Observes;
import jakarta.enterprise.event.Reception;
import jakarta.inject.Inject;
import org.quarkword.blocksrender.BlockRenders;
import org.quarkword.security.UserProfileChanged;
import org.quarkword.security.UserProfileCreated;
import org.quarkword.taxonomy.TermDeleted;
import org.quarkword.taxonomy.TermUpdated;
import org.quarkword.taxonomy.TermsAssigned;

/**
 * The term and profile writes of a request that its loop caches must forget, as WordPress's
 * {@code clean_object_term_cache}, {@code clean_term_cache} and {@code clean_user_cache} do: a post's new terms, a
 * renamed or deleted term, a renamed profile, and a new profile (an author a list found missing exists now). Created in
 * a request when a loop primes its caches ({@link #watch}), so a request that never primes pays nothing; the writes of
 * the posts themselves are seen through the request's post cache. Public like the core renderers that inject it; it is
 * not an API.
 */
@RequestScoped
public class LoopCacheWrites {

    @Inject
    BlockRenders renders;

    /** Makes sure the request's observer exists, so the writes that follow are seen. */
    public void watch() {
        // creating the bean is the point
    }

    void termsAssigned(@Observes(notifyObserver = Reception.IF_EXISTS) TermsAssigned event) {
        LoopCaches.of(renders.scope()).forget(event.post());
    }

    void termUpdated(@Observes(notifyObserver = Reception.IF_EXISTS) TermUpdated event) {
        LoopCaches.of(renders.scope()).forgetTerms();
    }

    void termDeleted(@Observes(notifyObserver = Reception.IF_EXISTS) TermDeleted event) {
        LoopCaches.of(renders.scope()).forgetTerms();
    }

    void profileChanged(@Observes(notifyObserver = Reception.IF_EXISTS) UserProfileChanged event) {
        LoopCaches.of(renders.scope()).forgetAuthor(event.user());
    }

    void profileCreated(@Observes(notifyObserver = Reception.IF_EXISTS) UserProfileCreated event) {
        LoopCaches.of(renders.scope()).forgetAuthor(event.profile().id());
    }
}
