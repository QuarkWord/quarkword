package org.quarkword.coreblocks.runtime.blocks;

import io.quarkus.arc.Arc;
import io.quarkus.security.identity.CurrentIdentityAssociation;
import io.quarkus.security.identity.SecurityIdentity;
import jakarta.enterprise.inject.Instance;
import org.quarkword.security.QuarkWordPrincipal;

/** Who is looking at the page, as WordPress's blocks ask. */
final class Viewers {

    private Viewers() {}

    /**
     * {@code is_user_logged_in()}: the request's identity is a QuarkWord user, not anonymous (on the front end, a
     * preview session). False outside a request, and when the application resolves no identity.
     */
    static boolean loggedIn(Instance<CurrentIdentityAssociation> identities) {
        if (Arc.container() == null || !Arc.container().requestContext().isActive() || !identities.isResolvable()) {
            return false;
        }
        SecurityIdentity identity = identities.get().getIdentity();
        return identity != null
                && !identity.isAnonymous()
                && QuarkWordPrincipal.of(identity).isPresent();
    }
}
