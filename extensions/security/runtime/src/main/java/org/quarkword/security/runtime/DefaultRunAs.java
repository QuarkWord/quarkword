package org.quarkword.security.runtime;

import io.quarkus.arc.Arc;
import io.quarkus.arc.ManagedContext;
import io.quarkus.security.identity.CurrentIdentityAssociation;
import io.quarkus.security.identity.SecurityIdentity;
import io.quarkus.vertx.http.runtime.CurrentVertxRequest;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.Callable;
import org.quarkword.core.SiteId;
import org.quarkword.core.UserId;
import org.quarkword.security.QuarkWordPrincipal;
import org.quarkword.security.RunAs;
import org.quarkword.security.SystemIdentity;
import org.quarkword.security.UserProfile;
import org.quarkword.security.UserProfiles;

/**
 * Runs work as a stored user with the identity QuarkWord's augmentor gives that user's token, marked as a run-as
 * identity so that work running as the same user can nest. Modelled on {@link SystemIdentity#call}.
 */
@ApplicationScoped
public class DefaultRunAs implements RunAs {

    /** The name of the attribute that marks a run-as identity. */
    private static final String ATTRIBUTE = "org.quarkword.security.run-as";

    /** The mark: obtainable outside this class only from a run-as identity itself. */
    private static final Object MARK = new Object() {
        @Override
        public String toString() {
            return "a QuarkWord run-as identity";
        }
    };

    @Inject
    UserProfiles profiles;

    @Inject
    QuarkWordIdentityAugmentor augmentor;

    @Inject
    CheckSite checkSite;

    @Override
    public <T> T call(UserId user, Callable<T> work) throws Exception {
        Objects.requireNonNull(user, "user");
        Objects.requireNonNull(work, "work");
        if (io.vertx.core.Context.isOnEventLoopThread()) {
            throw new IllegalStateException("work cannot run as a user on an event-loop thread");
        }
        ManagedContext requests = Arc.container().requestContext();
        boolean activated = !requests.isActive();
        if (activated) {
            requests.activate();
        }
        try {
            CurrentVertxRequest http =
                    Arc.container().instance(CurrentVertxRequest.class).get();
            if (http.getCurrent() != null) {
                throw new IllegalStateException("work cannot run as a user inside an HTTP request");
            }
            CurrentIdentityAssociation association =
                    Arc.container().instance(CurrentIdentityAssociation.class).get();
            SecurityIdentity previous = association.getIdentity();
            if (!previous.isAnonymous() && !SystemIdentity.isSystem(previous) && !runningAs(previous, user)) {
                throw new IllegalStateException(
                        "work runs as a user only where nobody or the system is" + " authenticated; the identity is "
                                + previous.getPrincipal().getName());
            }
            UserProfile profile = profiles.find(user).orElseThrow(() -> new UnknownUserException(user));
            Optional<SiteId> site = checkSite.current();
            SecurityIdentity identity = augmentor
                    .storedUser(profile, site)
                    .addAttribute(ATTRIBUTE, MARK)
                    .build();
            association.setIdentity(identity);
            try {
                return work.call();
            } finally {
                association.setIdentity(previous);
            }
        } finally {
            if (activated) {
                requests.terminate();
            }
        }
    }

    /** Whether {@code identity} is a run-as identity of {@code user}. */
    private static boolean runningAs(SecurityIdentity identity, UserId user) {
        return identity.getAttribute(ATTRIBUTE) == MARK
                && QuarkWordPrincipal.of(identity)
                        .map(principal -> principal.user().equals(user))
                        .orElse(false);
    }
}
