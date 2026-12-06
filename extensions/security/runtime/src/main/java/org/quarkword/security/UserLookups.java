package org.quarkword.security;

import java.util.Optional;
import org.quarkword.security.runtime.UserNames;

/**
 * Finds the user an imported author names. QuarkWord's importer matches an author to an existing user by login, then
 * by e-mail; that is a QuarkWord rule, as WordPress's importer matches nobody automatically (its authors are mapped by
 * hand, and an existing login falls back to the importing user). Logins live in the identity provider (a profile keeps
 * no login), so {@link #byLogin} asks the {@link UserProvisioner}; e-mails are looked up in the profiles first. A user the identity provider knows but who has
 * no profile yet is not found: importing that user creates the profile.
 *
 * <p>Lookups check no capability, as {@link UserProfiles} does not: the caller decides what it may do with the user
 * found. They may be called inside or outside a transaction; the identity provider is asked within the caller's
 * transaction, if any, which stays open meanwhile. A failure to ask the identity provider throws
 * {@link UserProvisioningException}.
 */
public interface UserLookups {

    /**
     * The local profile of the identity-provider user whose username is {@code login}, compared ignoring case; empty
     * for a blank login, a login the identity provider does not know, or a user without profile.
     */
    Optional<UserProfile> byLogin(String login);

    /**
     * The one local profile whose e-mail address is {@code email} (trimmed as PHP trims), compared ignoring case; when
     * no profile has it, the profile of the one identity-provider user who has it verified. Empty for a blank address,
     * an address several profiles or several identity-provider users share, or a user without profile.
     */
    Optional<UserProfile> byEmail(String email);

    /**
     * WordPress's strict {@code sanitize_user}: tags removed (script and style elements with their content), accents
     * removed, percent-encoded octets and HTML entities removed, then only ASCII letters, digits, space, {@code _},
     * {@code .}, {@code -} and {@code @} kept, trimmed, and runs of spaces made single. Case is kept; the result may
     * be empty.
     */
    static String sanitizeLoginStrict(String raw) {
        return UserNames.sanitizeUserStrict(raw);
    }
}
