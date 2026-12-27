package org.quarkword.globalstyles.runtime;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.enterprise.event.TransactionPhase;
import jakarta.inject.Inject;
import org.quarkword.core.OptionChanged;
import org.quarkword.core.SiteDeleted;
import org.quarkword.core.SiteId;
import org.quarkword.posts.PostCreated;
import org.quarkword.posts.PostDeleted;
import org.quarkword.posts.PostRestored;
import org.quarkword.posts.PostSaved;
import org.quarkword.posts.PostStatusChanged;
import org.quarkword.posts.PostTextReplaced;
import org.quarkword.posts.PostTrashed;
import org.quarkword.posts.PostUpdated;
import org.quarkword.taxonomy.TermDeleted;
import org.quarkword.taxonomy.TermUpdated;
import org.quarkword.taxonomy.TermsAssigned;

/**
 * Drops a site's resolved global styles once a change that can move them has been committed: any write of a global
 * styles post (created, saved, updated, its status changed, trashed, restored, deleted, its text rewritten by an
 * import), any change of a post's {@code wp_theme} terms or of a {@code wp_theme} term, a change of the
 * {@code stylesheet} or {@code template} option, and the site's deletion. Nothing else is kept per site.
 */
@ApplicationScoped
public class StylesCacheObserver {

    private final GlobalStylesResolver resolver;

    @Inject
    public StylesCacheObserver(GlobalStylesResolver resolver) {
        this.resolver = resolver;
    }

    void created(@Observes(during = TransactionPhase.AFTER_SUCCESS) PostCreated event) {
        dropFor(event.site(), event.post().type());
    }

    void saved(@Observes(during = TransactionPhase.AFTER_SUCCESS) PostSaved event) {
        dropFor(event.site(), event.post().type());
    }

    void updated(@Observes(during = TransactionPhase.AFTER_SUCCESS) PostUpdated event) {
        if (styles(event.before().type()) || styles(event.after().type())) {
            resolver.drop(event.site());
        }
    }

    void statusChanged(@Observes(during = TransactionPhase.AFTER_SUCCESS) PostStatusChanged event) {
        dropFor(event.site(), event.post().type());
    }

    void trashed(@Observes(during = TransactionPhase.AFTER_SUCCESS) PostTrashed event) {
        dropFor(event.site(), event.post().type());
    }

    void restored(@Observes(during = TransactionPhase.AFTER_SUCCESS) PostRestored event) {
        dropFor(event.site(), event.post().type());
    }

    void deleted(@Observes(during = TransactionPhase.AFTER_SUCCESS) PostDeleted event) {
        dropFor(event.site(), event.type());
    }

    void textReplaced(@Observes(during = TransactionPhase.AFTER_SUCCESS) PostTextReplaced event) {
        dropFor(event.site(), event.type());
    }

    void termsAssigned(@Observes(during = TransactionPhase.AFTER_SUCCESS) TermsAssigned event) {
        if (event.taxonomy().equals(UserStylesPosts.TAXONOMY)) {
            resolver.drop(event.site());
        }
    }

    void termUpdated(@Observes(during = TransactionPhase.AFTER_SUCCESS) TermUpdated event) {
        if (event.before().taxonomy().equals(UserStylesPosts.TAXONOMY)
                || event.after().taxonomy().equals(UserStylesPosts.TAXONOMY)) {
            resolver.drop(event.site());
        }
    }

    void termDeleted(@Observes(during = TransactionPhase.AFTER_SUCCESS) TermDeleted event) {
        if (event.term().taxonomy().equals(UserStylesPosts.TAXONOMY)) {
            resolver.drop(event.site());
        }
    }

    void optionChanged(@Observes(during = TransactionPhase.AFTER_SUCCESS) OptionChanged event) {
        if (event.name().equals("stylesheet") || event.name().equals("template")) {
            resolver.drop(event.site());
        }
    }

    void siteDeleted(@Observes(during = TransactionPhase.AFTER_SUCCESS) SiteDeleted event) {
        resolver.drop(event.site());
    }

    private void dropFor(SiteId site, String type) {
        if (styles(type)) {
            resolver.drop(site);
        }
    }

    private static boolean styles(String type) {
        return UserStylesPosts.TYPE.equals(type);
    }
}
