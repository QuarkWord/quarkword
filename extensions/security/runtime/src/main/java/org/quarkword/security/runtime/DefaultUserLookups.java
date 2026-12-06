package org.quarkword.security.runtime;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import org.quarkword.security.UserLookups;
import org.quarkword.security.UserProfile;
import org.quarkword.security.UserProvisioner;

/** Looks users up in the profiles and through the {@link UserProvisioner}. */
@ApplicationScoped
public class DefaultUserLookups implements UserLookups {

    @Inject
    UserProvisioner provisioner;

    @Inject
    JpaUserProfiles profiles;

    @Override
    public Optional<UserProfile> byLogin(String login) {
        Objects.requireNonNull(login, "login");
        if (login.isBlank()) {
            return Optional.empty();
        }
        return provisioner.subjectByUsername(login).flatMap(profiles::findBySubject);
    }

    @Override
    public Optional<UserProfile> byEmail(String email) {
        Objects.requireNonNull(email, "email");
        // trimmed as WordPress's get_user_by trims; MySQL's collation would ignore trailing spaces, PostgreSQL not
        String address = phpTrim(email);
        if (address.isEmpty()) {
            return Optional.empty();
        }
        List<UserProfile> local = profiles.findByEmailIgnoringCase(address, 2);
        if (local.size() == 1) {
            return Optional.of(local.get(0));
        }
        if (local.size() > 1) {
            // ambiguous: attributing content to either user would be a guess
            return Optional.empty();
        }
        return provisioner.subjectByEmail(address).flatMap(profiles::findBySubject);
    }

    /** PHP's trim: space, tab, line feed, carriage return, NUL and vertical tab from both ends. */
    static String phpTrim(String text) {
        int start = 0;
        int end = text.length();
        while (start < end && phpTrimmed(text.charAt(start))) {
            start++;
        }
        while (end > start && phpTrimmed(text.charAt(end - 1))) {
            end--;
        }
        return text.substring(start, end);
    }

    private static boolean phpTrimmed(char c) {
        return c == ' ' || c == '\t' || c == '\n' || c == '\r' || c == '\0' || c == '\u000B';
    }
}
