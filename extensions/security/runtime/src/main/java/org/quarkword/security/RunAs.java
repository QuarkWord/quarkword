package org.quarkword.security;

import java.util.concurrent.Callable;
import org.quarkword.core.UserId;

/**
 * Runs work as a stored user, for background work a user asked for, such as an import: the work gets the identity a
 * token of that user would get, so capability checks, kses and {@code unfiltered_html} are that user's, as when the
 * user saves the content themselves. A network administrator's work is a network administrator's.
 *
 * <p>The identity's roles are the user's roles on the site in effect when the work starts; capability checks follow
 * the binding in effect at each check, as for a token's identity. Call it <em>inside</em> a {@code SiteScope}: a scope
 * for another site runs on a thread of its own with a fresh request context, which does not see an identity set
 * outside it. Outside any scope the checks are for the request's binding (the main site on a single site; in a
 * network, no site unless a resolver gives one).
 *
 * <p>The identity is put on the current request context for the duration of the work (activating a context when none
 * is active) and the previous identity is restored afterwards, also when the work throws. Running as a user is refused
 * on a Vert.x event-loop thread, inside an HTTP request seen by the current request context, and when an identity
 * other than nobody, the system or a run-as identity of the same user is current. As for {@link SystemIdentity}, these
 * refusals are a tripwire, not a boundary: the caller decides whether the user may have the work done, and checks that
 * on the requesting user's thread before it hops. The user is read when the work starts; a user removed afterwards
 * keeps the identity until the work ends.
 */
public interface RunAs {

    /**
     * Runs {@code work} as {@code user} and returns its result; what the work throws is rethrown unchanged.
     *
     * @throws UnknownUserException when no profile has the id {@code user}; the work does not run
     * @throws IllegalStateException on an event-loop thread, inside an HTTP request, or when another identity is
     *     current
     */
    <T> T call(UserId user, Callable<T> work) throws Exception;

    /** No user profile has the id work was to run as: the user was removed, or never existed. */
    final class UnknownUserException extends IllegalArgumentException {

        private static final long serialVersionUID = 1L;

        private final transient UserId user;

        public UnknownUserException(UserId user) {
            super("no user has the id " + user.value());
            this.user = user;
        }

        /** The id no profile has. */
        public UserId user() {
            return user;
        }
    }
}
