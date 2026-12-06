package org.quarkword.importwxr;

import java.util.Objects;
import java.util.Optional;
import org.quarkword.core.UserId;

/**
 * What became of an author of the export.
 *
 * @param login the author's login in the export
 * @param user the user who got the author's content; empty when none could be found or made
 * @param created whether that user was created by the import
 * @param passwordImported whether the user got a password hash from the users CSV
 */
public record AuthorOutcome(String login, Optional<UserId> user, boolean created, boolean passwordImported) {

    public AuthorOutcome {
        Objects.requireNonNull(login, "login");
        Objects.requireNonNull(user, "user");
    }
}
