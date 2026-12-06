package org.quarkword.importwxr;

import java.util.Objects;
import org.quarkword.core.UserId;

/** What to do with an author of the export. */
public sealed interface AuthorChoice {

    /** Find a user by login, then by e-mail; create one when none matches. */
    record Auto() implements AuthorChoice {}

    /** Create a new user for the author. */
    record Create() implements AuthorChoice {}

    /** Give the author's content to this existing user. */
    record Existing(UserId user) implements AuthorChoice {
        public Existing {
            Objects.requireNonNull(user, "user");
        }
    }
}
