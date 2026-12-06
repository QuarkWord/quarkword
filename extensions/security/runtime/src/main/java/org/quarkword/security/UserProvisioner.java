package org.quarkword.security;

import java.util.Optional;

/**
 * Creates a user in the identity provider, and finds one by username or e-mail; QuarkWord's profile of that user is
 * created by {@link UserImports}, not here. Implement it with an {@code @ApplicationScoped} bean in an IdP module;
 * QuarkWord calls {@link #provision} outside any transaction and creates the profile itself, and {@link UserLookups}
 * may call the lookups inside one. Not to be confused with {@link UserProfileProvisioner}, which shapes the profile at
 * login.
 *
 * <p>Without an IdP module the default bean refuses every user with
 * {@link UserProvisioningException.Reason#NOT_CONFIGURED}, and its lookups find nobody.
 */
public interface UserProvisioner {

    /**
     * Creates the user, or finds the identity-provider user of that username. Idempotent by username: an existing
     * user of that username is returned unchanged ({@link ProvisionedIdentity#created()} false), whatever the other
     * fields say, and its credentials are left as they are.
     *
     * @throws UserProvisioningException when the identity provider refuses the user or cannot be reached; its message
     *     is a fixed text that never carries the request or the password hash
     */
    ProvisionedIdentity provision(NewUser user);

    /**
     * The subject of the identity-provider user whose username is {@code username}, compared exactly but ignoring
     * case; empty when there is none, when {@code username} is blank, or when the module does not look users up (the
     * default).
     *
     * @throws UserProvisioningException when the identity provider cannot be asked; its message is a fixed text
     */
    default Optional<String> subjectByUsername(String username) {
        return Optional.empty();
    }

    /**
     * The subject of the one identity-provider user whose verified e-mail address is {@code email}, compared exactly
     * but ignoring case; empty when no user or more than one has it verified, when {@code email} is blank, or when the
     * module does not look users up (the default). An unverified address never counts: anyone may claim one.
     *
     * @throws UserProvisioningException when the identity provider cannot be asked; its message is a fixed text
     */
    default Optional<String> subjectByEmail(String email) {
        return Optional.empty();
    }
}
