package org.quarkword.importwxr.deployment;

import io.quarkus.narayana.jta.QuarkusTransaction;
import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Alternative;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;
import java.util.function.Supplier;
import org.quarkword.security.NewUser;
import org.quarkword.security.ProvisionedIdentity;
import org.quarkword.security.UserProvisioner;
import org.quarkword.security.UserProvisioningException;

/**
 * A stand-in identity provider for the import tests, recording each new user: each new username gets the subject {@code rec-<username>}
 * (or the one {@link #subjectFor} set), a username seen before is found again. It records every call and whether a
 * transaction was active during it, and can be made to fail. Its lookups find a username, and an e-mail of a user it
 * created or was given with {@link #email}, ignoring case as Keycloak does; an e-mail of several users finds none.
 * As Keycloak, it refuses a new user whose e-mail another user has, verified or not ({@link #unverifiedEmail}), and
 * it refuses the usernames a test names with {@link #refuse}.
 */
@Alternative
@Priority(1)
@ApplicationScoped
public class FakeUserProvisioner implements UserProvisioner {

    /** A call: the user it was given and whether a transaction was active. */
    public record Call(NewUser user, boolean inTransaction) {}

    final List<Call> calls = new CopyOnWriteArrayList<>();

    final Map<String, String> known = new ConcurrentHashMap<>();

    final Map<String, String> subjects = new ConcurrentHashMap<>();

    /** The e-mail address of each subject that has one. */
    final Map<String, String> emails = new ConcurrentHashMap<>();

    /** The e-mail address a subject has without having confirmed it: no lookup finds it. */
    final Map<String, String> unverified = new ConcurrentHashMap<>();

    /** The usernames the identity provider refuses, and why. */
    final Map<String, UserProvisioningException.Reason> refused = new ConcurrentHashMap<>();

    /** Everything it was asked, in order: {@code provision:<username>}, {@code username:<x>}, {@code email:<x>}. */
    final List<String> asked = new CopyOnWriteArrayList<>();

    volatile Supplier<RuntimeException> failure;

    volatile Consumer<NewUser> created;

    volatile Consumer<String> question;

    volatile Supplier<RuntimeException> lookupFailure;

    @Override
    public ProvisionedIdentity provision(NewUser user) {
        asked("provision:" + user.username());
        calls.add(new Call(user, QuarkusTransaction.isActive()));
        Supplier<RuntimeException> fail = failure;
        if (fail != null) {
            throw fail.get();
        }
        UserProvisioningException.Reason reason = refused.get(user.username());
        if (reason != null) {
            throw new UserProvisioningException(reason, "The identity provider refused the user.");
        }
        String existing = known.get(user.username());
        if (existing != null) {
            return new ProvisionedIdentity(existing, false);
        }
        if (user.email().isPresent() && taken(user.email().get())) {
            throw new UserProvisioningException(
                    UserProvisioningException.Reason.EMAIL_TAKEN, "Another user has the user's e-mail address.");
        }
        String subject = subjects.getOrDefault(user.username(), subjectOf(user.username()));
        known.put(user.username(), subject);
        user.email().ifPresent(address -> emails.put(subject, address));
        Consumer<NewUser> then = created;
        if (then != null) {
            then.accept(user);
        }
        return new ProvisionedIdentity(subject, true);
    }

    private void asked(String what) {
        asked.add(what);
        Consumer<String> then = question;
        if (then != null) {
            then.accept(what);
        }
    }

    private boolean taken(String email) {
        return emails.values().stream().anyMatch(email::equalsIgnoreCase)
                || unverified.values().stream().anyMatch(email::equalsIgnoreCase);
    }

    @Override
    public Optional<String> subjectByUsername(String username) {
        asked("username:" + username);
        Supplier<RuntimeException> fail = lookupFailure != null ? lookupFailure : failure;
        if (fail != null) {
            throw fail.get();
        }
        return known.entrySet().stream()
                .filter(entry -> entry.getKey().equalsIgnoreCase(username))
                .map(Map.Entry::getValue)
                .findFirst();
    }

    @Override
    public Optional<String> subjectByEmail(String email) {
        asked("email:" + email);
        List<String> found = emails.entrySet().stream()
                .filter(entry -> entry.getValue().equalsIgnoreCase(email))
                .map(Map.Entry::getKey)
                .toList();
        return found.size() == 1 ? Optional.of(found.get(0)) : Optional.empty();
    }

    /** Gives the identity-provider user {@code subject} the e-mail address {@code email}. */
    public void email(String subject, String email) {
        emails.put(subject, email);
    }

    /** Gives the identity-provider user {@code subject} an address it has not confirmed. */
    public void unverifiedEmail(String subject, String email) {
        unverified.put(subject, email);
    }

    /** Makes the identity provider refuse to create {@code username}, for {@code reason}. */
    public void refuse(String username, UserProvisioningException.Reason reason) {
        refused.put(username, reason);
    }

    /** Runs {@code then} each time a user was created, before the creation is answered. */
    public void whenCreated(Consumer<NewUser> then) {
        created = then;
    }

    /** Runs {@code then} with each question, once it is recorded and before it is answered. */
    public void whenAsked(Consumer<String> then) {
        question = then;
    }

    /** What it was asked so far, in order. */
    public List<String> asked() {
        return List.copyOf(asked);
    }

    /** The calls so far, in order. */
    public List<Call> calls() {
        return List.copyOf(calls);
    }

    /** Forgets every user, call and staged answer. */
    public void reset() {
        calls.clear();
        asked.clear();
        known.clear();
        subjects.clear();
        emails.clear();
        unverified.clear();
        refused.clear();
        failure = null;
        lookupFailure = null;
        created = null;
        question = null;
    }

    /** The subject a new user of {@code username} gets unless {@link #subjectFor} set another. */
    public static String subjectOf(String username) {
        return "rec-" + username;
    }

    /** Gives a new user of {@code username} the subject {@code subject}. */
    public void subjectFor(String username, String subject) {
        subjects.put(username, subject);
    }

    /** Makes {@code username} a user the identity provider already has, with {@code subject}. */
    public void existing(String username, String subject) {
        known.put(username, subject);
    }

    /** Makes every lookup by username throw what {@code what} makes; creating users goes on working. */
    public void failLookupsWith(Supplier<RuntimeException> what) {
        lookupFailure = what;
    }

    /** Makes every call throw what {@code what} makes, until {@link #stopFailing}. */
    public void failWith(Supplier<RuntimeException> what) {
        failure = what;
    }

    public void stopFailing() {
        failure = null;
    }

    /** The calls for {@code username}, in order. */
    public List<Call> callsFor(String username) {
        return calls.stream().filter(c -> c.user().username().equals(username)).toList();
    }
}
