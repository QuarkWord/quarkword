package org.quarkword.security;

import java.time.Instant;
import java.util.Objects;
import org.quarkword.core.UserId;

/**
 * A profile's display name or nicename changed (WordPress's {@code profile_update}): a profile the bootstrap created
 * is named at its first login. Caches that hold the profile for author links and author blocks forget it, as
 * WordPress's {@code clean_user_cache} does. Profiles belong to the network, so the event carries no site.
 */
public record UserProfileChanged(Instant at, UserId user) {

    public UserProfileChanged {
        Objects.requireNonNull(at, "at");
        Objects.requireNonNull(user, "user");
    }
}
