package org.quarkword.importwxr.runtime;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.Callable;
import org.quarkword.core.CapabilityDeniedException;
import org.quarkword.core.SiteContext;
import org.quarkword.core.SiteId;
import org.quarkword.core.UserId;
import org.quarkword.importwxr.AuthorChoice;
import org.quarkword.importwxr.AuthorOutcome;
import org.quarkword.importwxr.ImportConfig;
import org.quarkword.importwxr.ImportPhase;
import org.quarkword.importwxr.ImportProblem;
import org.quarkword.lib.wxr.WxrAuthor;
import org.quarkword.security.Capabilities;
import org.quarkword.security.ImportedUser;
import org.quarkword.security.Memberships;
import org.quarkword.security.NewUser;
import org.quarkword.security.PasswordHash;
import org.quarkword.security.RunAs;
import org.quarkword.security.SiteRoles;
import org.quarkword.security.UserImports;
import org.quarkword.security.UserLookups;
import org.quarkword.security.UserProfile;
import org.quarkword.security.UserProfiles;
import org.quarkword.security.UserProvisioner;
import org.quarkword.security.UserProvisioningException;
import org.quarkword.security.runtime.InstallMode;

/**
 * The authors phase: decides, for each author block of the export, who gets that author's content, and records it in
 * the map under the author's login.
 *
 * <p>Per author, in file order: the user an earlier import of the export mapped the author to, while that user
 * exists; else the user the import's author mapping names; else the user who has the login; else, unless the mapping
 * says to create one, the user who has the e-mail address; else a new user, made through the identity provider with
 * the author's names and address, who gets the site's default role. A new user whose login the users CSV lists keeps
 * that password hash; any other must choose a password at the first sign-in. When the identity provider refuses the
 * address as another user's, the author goes to that user, or is created without the address when QuarkWord can name
 * no such user. An author no user can be made for (the importing user may not create users, the identity provider
 * refuses the login or takes no users, the login cannot be a user's) goes to the default author, with a problem; a
 * later import tries such an author again. Only the first {@code quarkword.import.max-authors} authors are handled
 * this way: the content of any further author goes to the default author, and nobody is asked about them.
 *
 * <p>Creating users needs {@code create_users} on a single site and {@code manage_network_users} in a network, as
 * WordPress's importer asks for.
 *
 * <p>The identity provider is asked outside any batch, as the job's user, and what it did cannot be taken back. So
 * the job's claim, a cancel and the user's capability are checked right before every question, and before a user is
 * created the job notes that it is about to: a job that stops between the creation and the batch that records it
 * still shows that user as created, and a run that takes the job up again completes it instead of asking twice. A
 * user found then counts as created by the job only when the profile is not older than the job.
 *
 * <p>The phase's position is 1 once the users CSV was read, plus one per author handled.
 */
@ApplicationScoped
public class AuthorStep implements ImportStep {

    /** The capability a user needs to create users on a single site. */
    static final String CREATE_USERS = "create_users";

    /** The capability a user needs to create users by import in a network. */
    static final String MANAGE_NETWORK_USERS = "manage_network_users";

    /** The problem of an author no user could be made for. */
    static final String CREATE_FAILED = "author_create_failed";

    /** The problem of a user who existed already and so did not get the hash the users CSV has. */
    static final String PASSWORD_NOT_IMPORTED = "author_password_not_imported";

    /** The problem of an author beyond the number of authors an import handles. */
    static final String OVER_LIMIT = "author_over_limit";

    /** The problem of an import that stopped because the identity provider could not be asked. */
    static final String IDENTITY_PROVIDER_FAILED = "author_identity_provider_failed";

    /** Counts: users created, existing users found, authors an earlier import settled, authors without a user. */
    static final String CREATED = "authors_created";

    static final String MATCHED = "authors_matched";

    static final String MAPPED = "authors_mapped";

    static final String UNMAPPED = "authors_unmapped";

    /** Count: authors beyond the limit, whom nobody was asked about. */
    static final String OVER_LIMIT_COUNT = "authors_over_limit";

    /** How many authors beyond the limit get a problem of their own; the rest share one. */
    static final int MAX_NAMED_OVER_LIMIT = 20;

    private static final String DEFAULT_ROLE = "default_role";

    private static final String SUBSCRIBER = "subscriber";

    /** A login or address longer than this is nobody's: the identity provider is not asked about it. */
    private static final int MAX_ASKED = AuthorNames.MAX_KEY;

    @Inject
    ImportMap map;

    @Inject
    UserLookups lookups;

    @Inject
    UserImports userImports;

    @Inject
    UserProvisioner provisioner;

    @Inject
    InstallMode mode;

    @Inject
    UserProfiles profiles;

    @Inject
    Memberships memberships;

    @Inject
    SiteRoles siteRoles;

    @Inject
    Capabilities capabilities;

    @Inject
    RunAs runAs;

    @Inject
    SiteContext siteContext;

    @Override
    public ImportPhase phase() {
        return ImportPhase.AUTHORS;
    }

    @Override
    public void run(ImportContext context) {
        List<WxrAuthor> authors = distinct(context.firstPass().authors());
        Map<String, PasswordHash> hashes = hashes(context, authors);
        Map<String, AuthorOutcome> begun = begun(context);
        Map<String, Known> known = context.batch(context.position(), () -> known(context));
        int limit = Math.max(0, context.config().maxAuthors());
        int handled = Math.min(authors.size(), limit);
        for (int at = (int) (context.position() - 1); at < handled; at++) {
            handle(context, authors.get(at), hashes, begun, known);
        }
        if (authors.size() > handled && context.position() < authors.size() + 1L) {
            beyondTheLimit(context, authors.subList(handled, authors.size()), limit);
        }
    }

    /**
     * Leaves the authors beyond the limit to the default author, in one batch: nobody is asked about them, and they
     * get neither a row nor an outcome, so an export with any number of author blocks costs no more than the limit.
     */
    private static void beyondTheLimit(ImportContext context, List<WxrAuthor> beyond, int limit) {
        context.batch(context.position() + beyond.size(), () -> {
            int named = Math.min(beyond.size(), MAX_NAMED_OVER_LIMIT);
            for (WxrAuthor author : beyond.subList(0, named)) {
                context.problems()
                        .add(ImportProblem.about(
                                OVER_LIMIT,
                                AuthorNames.label(login(author)),
                                "The export lists more than " + limit + " authors, the most an import handles"
                                        + " (quarkword.import.max-authors): no user was looked up or created for"
                                        + " this author, whose content goes to the default author."));
            }
            if (beyond.size() > named) {
                context.problems()
                        .add(ImportProblem.of(
                                OVER_LIMIT,
                                (beyond.size() - named) + " more authors beyond the limit of " + limit
                                        + " go to the default author as well."));
            }
            context.counts().add(OVER_LIMIT_COUNT, beyond.size());
            return null;
        });
    }

    /** The authors by login, in the order their logins first appear; of two blocks with one login the later counts. */
    static List<WxrAuthor> distinct(List<WxrAuthor> authors) {
        Map<String, WxrAuthor> byLogin = new LinkedHashMap<>();
        for (WxrAuthor author : authors) {
            byLogin.put(login(author), author);
        }
        return List.copyOf(byLogin.values());
    }

    private static String login(WxrAuthor author) {
        return author.login() == null ? "" : author.login();
    }

    /**
     * The hashes the users CSV has for the export's authors. The file is read whenever the phase starts or resumes;
     * what it could not give is told once, in the batch whose checkpoint says that it was read.
     */
    private Map<String, PasswordHash> hashes(ImportContext context, List<WxrAuthor> authors) {
        boolean first = context.position() == 0;
        Problems found = Problems.empty(Integer.MAX_VALUE);
        Map<String, PasswordHash> hashes = Map.of();
        Optional<Path> csv = context.usersCsv();
        if (csv.isPresent()) {
            Set<String> logins = new HashSet<>();
            for (WxrAuthor author : authors) {
                logins.add(login(author));
            }
            ImportConfig.UsersCsv limits = context.config().usersCsv();
            hashes = UsersCsv.read(csv.get(), logins, found, limits.maxSize().asLongValue(), limits.maxRows());
        }
        if (first) {
            context.batch(1, () -> {
                found.list().forEach(context.problems()::add);
                return null;
            });
        }
        return hashes;
    }

    /** The users an earlier run of this job was about to create when it stopped, by the author's label. */
    private static Map<String, AuthorOutcome> begun(ImportContext context) {
        Map<String, AuthorOutcome> begun = new HashMap<>();
        for (AuthorOutcome outcome : context.authors()) {
            if (outcome.created() && outcome.user().isEmpty()) {
                begun.put(outcome.login(), outcome);
            }
        }
        return begun;
    }

    /** An author the map holds: its user, whether it stands for "no user", and whether the user still exists. */
    private record Known(UserId user, boolean unmapped, boolean exists) {}

    private Map<String, Known> known(ImportContext context) {
        List<ImportMapEntity> rows = map.list(context.site(), context.source(), ImportMap.Kind.AUTHOR);
        Set<UserId> named = new HashSet<>();
        for (ImportMapEntity row : rows) {
            named.add(UserId.of(row.newId));
        }
        Set<UserId> existing = new HashSet<>();
        for (UserProfile profile : profiles.findAll(named)) {
            existing.add(profile.id());
        }
        Map<String, Known> known = new HashMap<>();
        for (ImportMapEntity row : rows) {
            UserId user = UserId.of(row.newId);
            known.put(row.oldKey, new Known(user, AuthorMap.unmapped(row), existing.contains(user)));
        }
        return known;
    }

    private void handle(
            ImportContext context,
            WxrAuthor author,
            Map<String, PasswordHash> hashes,
            Map<String, AuthorOutcome> begun,
            Map<String, Known> known) {
        String login = login(author);
        String key = AuthorNames.key(login);
        String label = AuthorNames.label(login);
        Optional<PasswordHash> hash = Optional.ofNullable(hashes.get(login));
        long next = context.position() + 1;
        Known mapped = known.get(key);
        if (mapped != null && mapped.exists() && !mapped.unmapped()) {
            // an earlier import of this export gave the author a user who is still there: nobody is asked
            context.batch(next, () -> {
                context.author(new AuthorOutcome(label, Optional.of(mapped.user()), false, false));
                context.counts().add(MAPPED);
                if (hash.isPresent()) {
                    context.problems().add(passwordNotImported(label));
                }
                return null;
            });
            return;
        }
        // an author without a row, one no user could be made for last time, or one whose user is gone
        Resolution resolution = resolve(context, author, login, label, hash, Optional.ofNullable(begun.get(label)));
        known.put(key, context.batch(next, () -> settle(context, author, key, label, hash.isPresent(), resolution)));
    }

    /** What was decided for an author. */
    private sealed interface Resolution {

        /** The author's content goes to a user who existed. */
        record Matched(UserId user) implements Resolution {}

        /** The import created the user; {@code password} says whether the user got the CSV's hash. */
        record Created(UserId user, boolean password) implements Resolution {}

        /** No user could be found or made. */
        record Unmapped() implements Resolution {}
    }

    /** The identity provider takes no users and answers no questions: thrown by a question, caught per author. */
    private static final class NotConfigured extends RuntimeException {

        private static final long serialVersionUID = 1L;

        NotConfigured() {
            super(null, null, false, false);
        }
    }

    private Resolution resolve(
            ImportContext context,
            WxrAuthor author,
            String login,
            String label,
            Optional<PasswordHash> hash,
            Optional<AuthorOutcome> begun) {
        try {
            return decide(context, author, login, label, hash, begun);
        } catch (NotConfigured none) {
            return new Resolution.Unmapped();
        }
    }

    private Resolution decide(
            ImportContext context,
            WxrAuthor author,
            String login,
            String label,
            Optional<PasswordHash> hash,
            Optional<AuthorOutcome> begun) {
        AuthorChoice choice = context.options().authorMapping().get(login);
        if (choice instanceof AuthorChoice.Existing existing
                && profiles.find(existing.user()).isPresent()) {
            return new Resolution.Matched(existing.user());
        }
        // a named user who is gone leaves the author to the automatic rule.
        // The login is asked for in every case, also before a user is created: the identity provider knows the
        // author under the login the user would be created with
        String username = AuthorNames.decoded(author.login());
        if (!username.isBlank() && username.length() <= MAX_ASKED) {
            Optional<UserProfile> byLogin = ask(context, label, () -> lookups.byLogin(username));
            if (byLogin.isPresent()) {
                UserProfile found = byLogin.get();
                // the user this job was about to create when it stopped, when the job can have made the profile;
                // anyone older was there before
                return begun.isPresent() && madeByThisJob(context, found)
                        ? new Resolution.Created(found.id(), begun.get().passwordImported())
                        : new Resolution.Matched(found.id());
            }
        }
        String email = author.email() == null ? "" : author.email();
        if (!(choice instanceof AuthorChoice.Create)
                && begun.isEmpty()
                && !email.isBlank()
                && email.length() <= MAX_ASKED) {
            Optional<UserProfile> byEmail = ask(context, label, () -> lookups.byEmail(email));
            if (byEmail.isPresent()) {
                return new Resolution.Matched(byEmail.get().id());
            }
        }
        return provision(context, author, label, hash, begun);
    }

    /** Whether the profile is not older than the job: only then can the job have created it. */
    private static boolean madeByThisJob(ImportContext context, UserProfile profile) {
        return !profile.createdAt().isBefore(context.createdAt());
    }

    /**
     * Whether the job's user may create users by import, checked outside any site: {@code create_users} on a single
     * site; in a network {@code manage_network_users}, which WordPress's importer asks for there whatever the
     * network's {@code add_new_users} option says.
     */
    private boolean mayCreateUsers(ImportContext context) {
        String capability = mode.multisite() ? MANAGE_NETWORK_USERS : CREATE_USERS;
        return asUser(context, () -> capabilities.can(capability));
    }

    private Resolution provision(
            ImportContext context,
            WxrAuthor author,
            String label,
            Optional<PasswordHash> hash,
            Optional<AuthorOutcome> begun) {
        NewUser user;
        try {
            user = AuthorNames.newUser(author, hash);
        } catch (IllegalArgumentException unusable) {
            return new Resolution.Unmapped();
        }
        if (!mayCreateUsers(context)) {
            return new Resolution.Unmapped();
        }
        // whether the user will get the hash: not when the identity provider already has the username, whose
        // credentials it keeps. A run that takes the job up again goes by what the first one noted.
        boolean sendsPassword = begun.map(AuthorOutcome::passwordImported)
                .orElseGet(() -> hash.isPresent()
                        && ask(context, label, () -> provisioner.subjectByUsername(user.username()))
                                .isEmpty());
        NewUser candidate = user;
        boolean noted = false;
        while (true) {
            NewUser trying = candidate;
            try {
                if (noted) {
                    context.check();
                } else {
                    // the check before the first attempt also notes that the user is about to be created
                    context.batch(context.position(), () -> {
                        context.author(new AuthorOutcome(label, Optional.empty(), true, sendsPassword));
                        return null;
                    });
                    noted = true;
                }
                ImportedUser imported = asUser(context, () -> userImports.importUser(trying));
                boolean made = imported.createdInIdentityProvider()
                        || imported.profileCreated()
                        || (begun.isPresent() && madeByThisJob(context, imported.profile()));
                if (!made) {
                    // the user was there, identity and profile: found, not created
                    return new Resolution.Matched(imported.profile().id());
                }
                boolean password = hash.isPresent()
                        && (imported.createdInIdentityProvider() || (begun.isPresent() && sendsPassword));
                return new Resolution.Created(imported.profile().id(), password);
            } catch (CapabilityDeniedException denied) {
                return new Resolution.Unmapped();
            } catch (UserProvisioningException refused) {
                switch (refused.reason()) {
                    case EMAIL_TAKEN -> {
                        if (trying.email().isEmpty()) {
                            return new Resolution.Unmapped();
                        }
                        String address = trying.email().get();
                        Optional<UserProfile> owner = ask(context, label, () -> lookups.byEmail(address));
                        if (owner.isPresent()) {
                            return new Resolution.Matched(owner.get().id());
                        }
                        // nobody QuarkWord can name has the address: the author is a user of their own, without it
                        candidate = trying.withoutEmail();
                    }
                    case INVALID_USER, NOT_CONFIGURED -> {
                        return new Resolution.Unmapped();
                    }
                    // unreachable, unauthorized, and any reason not known here: never tried again in this loop
                    default -> throw failed(context, label, refused);
                }
            }
        }
    }

    /** Records what was decided, in the batch that moves the phase past the author. */
    private Known settle(
            ImportContext context, WxrAuthor author, String key, String label, boolean hasHash, Resolution resolution) {
        return switch (resolution) {
            case Resolution.Created created -> {
                SiteId site = context.site();
                if (memberships.find(site, created.user()).isEmpty()) {
                    memberships.add(site, created.user(), defaultRole(site));
                }
                record(context, key, created.user(), true, null);
                context.author(new AuthorOutcome(label, Optional.of(created.user()), true, created.password()));
                context.counts().add(CREATED);
                if (hasHash && !created.password()) {
                    context.problems().add(passwordNotImported(label));
                }
                yield new Known(created.user(), false, true);
            }
            case Resolution.Matched matched -> {
                // the user gets the content and nothing else: no role, and never a password
                record(context, key, matched.user(), false, null);
                context.author(new AuthorOutcome(label, Optional.of(matched.user()), false, false));
                context.counts().add(MATCHED);
                if (hasHash) {
                    context.problems().add(passwordNotImported(label));
                }
                yield new Known(matched.user(), false, true);
            }
            case Resolution.Unmapped unmapped -> {
                UserId fallback = AuthorMap.fallback(context, profiles);
                JsonNode data = JsonNodeFactory.instance.objectNode().put(AuthorMap.UNMAPPED, true);
                record(context, key, fallback, false, data);
                context.author(new AuthorOutcome(label, Optional.empty(), false, false));
                context.counts().add(UNMAPPED);
                context.problems()
                        .add(ImportProblem.about(
                                CREATE_FAILED,
                                label,
                                "Failed to create new user for "
                                        + AuthorNames.shortened(AuthorNames.decoded(author.displayName()))
                                        + ". Their posts will be attributed to the current user."));
                yield new Known(fallback, true, true);
            }
        };
    }

    /** Writes the author's row; a row whose user is gone is pointed at the new one. */
    private void record(ImportContext context, String key, UserId user, boolean created, JsonNode data) {
        Optional<ImportMapEntity> row = map.find(context.site(), context.source(), ImportMap.Kind.AUTHOR, key);
        if (row.isPresent()) {
            map.repoint(row.get(), user.value(), context.id(), created, data);
        } else {
            map.record(
                    context.site(),
                    context.source(),
                    ImportMap.Kind.AUTHOR,
                    key,
                    user.value(),
                    context.id(),
                    created,
                    data,
                    null);
        }
    }

    /** The site's {@code default_role} while the site has that role, else subscriber, else no role. */
    private String defaultRole(SiteId site) {
        String role = siteContext.options().string(DEFAULT_ROLE, "");
        if (!role.isEmpty() && siteRoles.role(site, role).isPresent()) {
            return role;
        }
        return siteRoles.role(site, SUBSCRIBER).isPresent() ? SUBSCRIBER : "";
    }

    private static ImportProblem passwordNotImported(String label) {
        return ImportProblem.about(
                PASSWORD_NOT_IMPORTED,
                label,
                "The password of " + label + " was not imported: the user existed already.");
    }

    /** Asks the identity provider a question, right after checking that the job may go on. */
    private <T> T ask(ImportContext context, String label, Callable<T> question) {
        context.check();
        try {
            return asUser(context, question);
        } catch (UserProvisioningException failure) {
            if (failure.reason() == UserProvisioningException.Reason.NOT_CONFIGURED) {
                throw new NotConfigured();
            }
            throw failed(context, label, failure);
        }
    }

    /**
     * Notes why the import stops: an identity provider that cannot be asked must not hand every author's content to
     * the importing user. The exception's text is a fixed one.
     */
    private static UserProvisioningException failed(
            ImportContext context, String label, UserProvisioningException failure) {
        context.problems()
                .add(ImportProblem.about(
                        IDENTITY_PROVIDER_FAILED,
                        label,
                        "The identity provider failed (it could not be reached, or it refused QuarkWord's"
                                + " credentials), so the import stopped at this author. Start it again once the"
                                + " identity provider answers."));
        return failure;
    }

    /** Runs {@code work} as the job's user, outside any site scope and transaction. */
    private <T> T asUser(ImportContext context, Callable<T> work) {
        try {
            return runAs.call(context.user(), work);
        } catch (RunAs.UnknownUserException deleted) {
            throw new ImportStopped(ImportStopped.Reason.FORBIDDEN);
        } catch (RuntimeException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalStateException("the identity provider could not be asked", e);
        }
    }
}
