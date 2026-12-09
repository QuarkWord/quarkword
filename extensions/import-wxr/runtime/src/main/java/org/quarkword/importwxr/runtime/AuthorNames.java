package org.quarkword.importwxr.runtime;

import java.util.Optional;
import java.util.Set;
import org.quarkword.lib.wpkses.Kses;
import org.quarkword.lib.wxr.WxrAuthor;
import org.quarkword.security.NewUser;
import org.quarkword.security.PasswordHash;
import org.quarkword.security.RequiredAction;

/**
 * Turns an export's author into the user to create, and names authors in the import's map, outcomes and problems.
 *
 * <p>WordPress stores a user's names HTML-escaped and exports them as stored. The display name is handed on as the
 * export has it, and the profile stores it as WordPress's save filters store it, as WordPress's importer does. The
 * login, first and last name, which go to the identity provider, are decoded first ({@code &amp; &lt; &gt; &quot;
 * &#039;}, each once); {@link NewUser} then makes the first and last name plain text. Nothing else is changed: a
 * backslash stays, and the login goes to the identity provider as it is.
 */
final class AuthorNames {

    /** The longest login a map row holds as its key, and that outcomes and problems show whole. */
    static final int MAX_KEY = 255;

    /** The marker of a key that stands for a login the key column cannot hold as it is. */
    private static final String HASHED = "sha256:";

    /** How much of a login or name a problem or outcome shows before it is cut. */
    private static final int SHOWN = 80;

    private AuthorNames() {}

    /**
     * The user to create for {@code author}: with {@code hash} the user keeps their WordPress password; without one
     * they must choose a password at their first sign-in. An e-mail that is not a valid address is left out, as
     * WordPress empties what it cannot keep.
     *
     * @throws IllegalArgumentException when the login or a name cannot be a user's (an empty or padded login, one
     *     longer than {@value NewUser#MAX_USERNAME} characters, a display name longer than
     *     {@value NewUser#MAX_DISPLAY_NAME}); the message carries no field
     */
    static NewUser newUser(WxrAuthor author, Optional<PasswordHash> hash) {
        String login = decoded(author.login());
        String display = author.displayName() == null ? "" : author.displayName();
        Optional<String> first = Optional.of(decoded(author.firstName()));
        Optional<String> last = Optional.of(decoded(author.lastName()));
        Optional<String> email = Optional.ofNullable(author.email());
        NewUser user;
        try {
            user = new NewUser(login, email, display, first, last, hash);
        } catch (IllegalArgumentException refused) {
            if (email.isEmpty()) {
                throw refused;
            }
            // when the address was the reason, the user is made without it; any other reason throws again
            user = new NewUser(login, Optional.empty(), display, first, last, hash);
        }
        return hash.isPresent() ? user : user.withRequiredActions(Set.of(RequiredAction.UPDATE_PASSWORD));
    }

    /** The text with WordPress's stored entities decoded; an absent field is empty. */
    static String decoded(String field) {
        return field == null ? "" : Kses.specialCharsDecode(field);
    }

    /**
     * The key of an author's map row: the login as the export has it, or the SHA-256 of a login the key column cannot
     * tell from another (longer than {@value #MAX_KEY} characters, ending in a space, which MySQL's comparison
     * ignores, or looking like such a hash itself).
     */
    static String key(String login) {
        if (login.length() <= MAX_KEY && !login.endsWith(" ") && !login.startsWith(HASHED)) {
            return login;
        }
        return HASHED + ImportMap.hash(login);
    }

    /** The login as outcomes and problems show it: whole up to {@value #MAX_KEY} characters, else cut and marked. */
    static String label(String login) {
        if (login.length() <= MAX_KEY) {
            return login;
        }
        return shortened(login) + " (" + HASHED + ImportMap.hash(login).substring(0, 16) + ")";
    }

    /** At most {@value #SHOWN} characters of {@code text}, with an ellipsis when it was cut; no surrogate is split. */
    static String shortened(String text) {
        if (text.length() <= SHOWN) {
            return text;
        }
        int end = Character.isHighSurrogate(text.charAt(SHOWN - 1)) ? SHOWN - 1 : SHOWN;
        return text.substring(0, end) + "\u2026";
    }
}
