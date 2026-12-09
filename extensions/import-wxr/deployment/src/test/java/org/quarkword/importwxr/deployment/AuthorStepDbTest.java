package org.quarkword.importwxr.deployment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.quarkword.importwxr.deployment.AuthorWorld.HASH;
import static org.quarkword.importwxr.deployment.AuthorWorld.LONG_LOGIN;
import static org.quarkword.importwxr.deployment.AuthorWorld.OTHER_HASH;

import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.arc.Arc;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.logging.LogRecord;
import org.assertj.core.groups.Tuple;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.core.SiteId;
import org.quarkword.core.UserId;
import org.quarkword.importwxr.AuthorChoice;
import org.quarkword.importwxr.AuthorOutcome;
import org.quarkword.importwxr.ImportId;
import org.quarkword.importwxr.ImportOptions;
import org.quarkword.importwxr.ImportPhase;
import org.quarkword.importwxr.ImportProblem;
import org.quarkword.importwxr.ImportState;
import org.quarkword.importwxr.ImportStatus;
import org.quarkword.importwxr.WxrImports;
import org.quarkword.importwxr.runtime.AuthorMap;
import org.quarkword.importwxr.runtime.ImportMap;
import org.quarkword.importwxr.runtime.ImportWorker;
import org.quarkword.security.Capabilities;
import org.quarkword.security.NewUser;
import org.quarkword.security.PasswordHash;
import org.quarkword.security.RequiredAction;
import org.quarkword.security.UserLookups;
import org.quarkword.security.UserProfiles;
import org.quarkword.security.UserProvisioningException;
import org.quarkword.security.runtime.UserNames;

/**
 * The authors phase on the fixture export, in a network: who an author's content goes to, which users are created and
 * how, and what the users CSV adds. A stand-in identity provider records every question and user.
 */
class AuthorStepDbTest {

    /** The text WordPress's importer shows for an author it could not create, with the author's display name. */
    private static final String FAILED =
            "Failed to create new user for %s. Their posts will be attributed to the" + " current user.";

    @RegisterExtension
    static final QuarkusExtensionTest app = ImportWxrApp.multisite(
                    AuthorStepDbTest.class, AuthorPhaseSteps.class, AuthorWorld.class, AuthorWorld.Log.class)
            // nothing the application logs while these tests run, from its start to its stop, holds a hash or names
            // a users CSV
            .setLogRecordPredicate(record -> true)
            .assertLogRecords(records -> {
                for (LogRecord record : records) {
                    String text = record.getMessage() + " " + java.util.Arrays.toString(record.getParameters()) + " "
                            + Failures.messages(record.getThrown());
                    assertThat(text).doesNotContain("$P$").doesNotContain("$H$").doesNotContain(".csv");
                }
            });

    @Inject
    @DataSource("quarkword")
    AgroalDataSource dataSource;

    @Inject
    WxrImports imports;

    @Inject
    ImportWorker worker;

    @Inject
    AuthorPhaseSteps steps;

    @Inject
    FakeUserProvisioner idp;

    SiteId site;

    /** The importing user: a network administrator who also administers the site. */
    UserId importer;

    @BeforeEach
    void aSiteAndItsImporter() throws InterruptedException {
        worker.startForTest();
        AuthorWorld.clean(dataSource);
        idp.reset();
        steps.reset();
        site = TestData.site(dataSource);
        importer = AuthorWorld.profile(dataSource, "importer", null);
        TestData.member(dataSource, site, importer, "[\"administrator\"]");
        AuthorWorld.networkAdmin(dataSource, importer);
    }

    @AfterEach
    void noJobStaysActive() throws InterruptedException {
        idp.reset();
        worker.startForTest();
        AuthorWorld.awaitNoActiveJob(dataSource);
    }

    @Test
    void fixtureAuthors() throws Exception {
        // staged: this stand-in refuses the login as Keycloak may refuse one; WordPress itself strips it down to "ab"
        idp.refuse("a&b <i>", UserProvisioningException.Reason.INVALID_USER);

        ImportId id = run(options());

        // one user per author the identity provider can take, asked for in file order and outside any transaction
        assertThat(idp.calls())
                .extracting(call -> call.user().username())
                .containsExactly("alice", "bob", "carol", "admin", "José Ñ", "o'neil", "a&b <i>");
        assertThat(idp.calls())
                .allSatisfy(call -> assertThat(call.inTransaction()).isFalse());

        // the display name is handed on as the export has it, and stored as WordPress's importer stores it
        NewUser alice = newUser("alice");
        assertThat(alice.displayName()).isEqualTo("Alice &amp; Co <b>bold</b>");
        assertThat(UserNames.storedDisplayName(alice.displayName()))
                .isEqualTo(
                        AuthorWorld.wordpressUser("alice").path("display_name").asText())
                .isEqualTo("Alice &amp; Co bold");
        assertThat(alice.email()).contains("alice@example.test");
        // a backslash in a name is kept (WordPress stores "Alice")
        assertThat(alice.firstName()).contains("Al\\ice");
        assertThat(alice.lastName()).contains("O'Hara");

        // the login goes to the identity provider unchanged; WordPress sanitizes it, as the strict rule does here
        NewUser jose = newUser("José Ñ");
        assertThat(UserLookups.sanitizeLoginStrict(jose.username())).isEqualTo("Jose N");
        assertThat(jose.displayName())
                .isEqualTo(
                        AuthorWorld.wordpressUser("Jose N").path("display_name").asText())
                .isEqualTo("José");
        assertThat(jose.firstName()).contains("José");

        // a quote in the login loses nothing (WordPress creates "oneil" without e-mail or names)
        NewUser oneil = newUser("o'neil");
        assertThat(oneil.email()).contains("oneil@example.test");
        assertThat(oneil.displayName()).isEqualTo("O Neil");
        assertThat(AuthorWorld.wordpressUser("oneil").path("user_email").asText())
                .isEmpty();

        // no hash anywhere: every new user must choose a password, and gets the site's default role
        assertThat(idp.calls()).allSatisfy(call -> {
            assertThat(call.user().password()).isEmpty();
            assertThat(call.user().requiredActions()).containsExactly(RequiredAction.UPDATE_PASSWORD);
        });
        List<String> made = List.of("alice", "bob", "carol", "admin", "José Ñ", "o'neil");
        for (String login : made) {
            assertThat(AuthorWorld.roles(dataSource, site, AuthorWorld.created(dataSource, login)))
                    .as(login)
                    .containsExactly("[\"subscriber\"]");
        }

        // the two authors no user could be made for go to the importing user, each with the line WordPress's
        // importer prints for a user it failed to create
        ImportStatus status = status(id);
        assertThat(status.state()).isEqualTo(ImportState.DONE);
        assertThat(status.problems())
                .extracting(ImportProblem::code, problem -> problem.item().orElse(null), ImportProblem::message)
                .containsExactly(
                        Tuple.tuple("author_create_failed", LONG_LOGIN, String.format(FAILED, "Long")),
                        Tuple.tuple("author_create_failed", "a&amp;b <i>", String.format(FAILED, "")));
        assertThat(AuthorWorld.wordpressRun().path("output").asText().lines()).contains(String.format(FAILED, "Long"));

        assertThat(status.authors())
                .containsExactly(
                        outcome("alice", true),
                        outcome("bob", true),
                        outcome("carol", true),
                        outcome("admin", true),
                        outcome("José Ñ", true),
                        outcome("o'neil", true),
                        new AuthorOutcome(LONG_LOGIN, Optional.empty(), false, false),
                        new AuthorOutcome("a&amp;b <i>", Optional.empty(), false, false));
        assertThat(status.counts()).containsEntry("authors_created", 6L).containsEntry("authors_unmapped", 2L);

        // every author has its row, under the login as the export writes it
        List<String> rows = new ArrayList<>();
        for (String login : made) {
            rows.add(login + " -> " + AuthorWorld.created(dataSource, login).value() + " true");
        }
        rows.add(LONG_LOGIN + " -> " + importer.value() + " false");
        rows.add("a&amp;b <i> -> " + importer.value() + " false");
        assertThat(AuthorWorld.mapRows(dataSource, site)).containsExactlyElementsOf(rows);
    }

    @Test
    void existingByLoginThenEmail() throws Exception {
        // bob exists under his login; another user has the address the export gives bob
        UserId bob = existing("bob", null);
        UserId robert = existing("robert", "bob@example.test");
        // a user whose profile has the address of the author with the unusable login
        UserId amy = existing("amy", "amp@example.test");
        // a user known by a confirmed address in the identity provider only
        UserId carla = existing("carla", null);
        idp.email("idp-carla", "CAROL@example.test");

        ImportId id = run(options());

        // no user is made for the three; the others are
        assertThat(idp.calls())
                .extracting(call -> call.user().username())
                .containsExactly("alice", "admin", "José Ñ", "o'neil");
        // the login decides before the e-mail is asked for; the login is asked for as the user would be created
        assertThat(idp.asked())
                .containsSubsequence("username:bob", "username:carol", "email:carol@example.test")
                .doesNotContain("email:bob@example.test", "provision:bob", "provision:carol")
                .contains("username:a&b <i>")
                .doesNotContain("username:a&amp;b <i>", "provision:a&b <i>");

        assertThat(AuthorWorld.mapRows(dataSource, site))
                .contains(
                        "bob -> " + bob.value() + " false",
                        "carol -> " + carla.value() + " false",
                        "a&amp;b <i> -> " + amy.value() + " false")
                .noneMatch(row -> row.contains(" " + robert.value() + " "));
        assertThat(status(id).authors())
                .contains(
                        new AuthorOutcome("bob", Optional.of(bob), false, false),
                        new AuthorOutcome("carol", Optional.of(carla), false, false),
                        new AuthorOutcome("a&amp;b <i>", Optional.of(amy), false, false));
        assertThat(status(id).counts()).containsEntry("authors_matched", 3L).containsEntry("authors_created", 4L);
        // a matched user gets the content and nothing else: no membership of the site
        for (UserId matched : List.of(bob, carla, amy)) {
            assertThat(AuthorWorld.roles(dataSource, site, matched)).isEmpty();
        }
        assertThat(status(id).problems()).extracting(ImportProblem::item).containsExactly(Optional.of(LONG_LOGIN));
    }

    @Test
    void theAuthorMappingComesFirst() throws Exception {
        UserId bob = existing("bob", null);
        UserId zed = existing("zed", "alice@example.test");
        ImportOptions options = new ImportOptions(
                false,
                false,
                true,
                Map.of(
                        "bob", new AuthorChoice.Existing(zed),
                        "alice", new AuthorChoice.Create(),
                        "carol", new AuthorChoice.Auto(),
                        "not in the file", new AuthorChoice.Existing(zed)),
                Optional.empty(),
                Optional.empty());

        ImportId id = run(options);

        // bob goes to the named user although a user has his login; nobody is asked about him
        assertThat(idp.asked()).doesNotContain("username:bob", "provision:bob");
        assertThat(AuthorWorld.mapRows(dataSource, site)).contains("bob -> " + zed.value() + " false");
        assertThat(AuthorWorld.mapRows(dataSource, site))
                .noneMatch(row -> row.equals("bob -> " + bob.value() + " false"));
        // alice is to be created: her login is asked for, her address is not; the identity provider then refuses the
        // address as another user's, so she maps to that user
        assertThat(idp.asked())
                .containsSubsequence("username:alice", "provision:alice")
                .doesNotContain("email:alice@example.test");
        assertThat(AuthorWorld.mapRows(dataSource, site)).contains("alice -> " + zed.value() + " false");
        assertThat(status(id).authors())
                .contains(
                        new AuthorOutcome("bob", Optional.of(zed), false, false),
                        new AuthorOutcome("alice", Optional.of(zed), false, false),
                        outcome("carol", true));
        assertThat(AuthorWorld.mapRows(dataSource, site)).hasSize(8);

        // once the map holds an author, a later import's mapping for that author is not looked at
        List<String> rows = AuthorWorld.mapRows(dataSource, site);
        ImportId again = run(new ImportOptions(
                false,
                false,
                true,
                Map.of("bob", new AuthorChoice.Existing(bob), "alice", new AuthorChoice.Existing(bob)),
                Optional.empty(),
                Optional.empty()));
        assertThat(AuthorWorld.mapRows(dataSource, site)).isEqualTo(rows);
        assertThat(status(again).authors())
                .contains(
                        new AuthorOutcome("bob", Optional.of(zed), false, false),
                        new AuthorOutcome("alice", Optional.of(zed), false, false));
    }

    @Test
    void aRefusedDuplicateEmailMapsToThatUserOrCreatesWithoutIt() throws Exception {
        // carol is to be created without any lookup, and dora has her address: the identity provider refuses
        UserId dora = AuthorWorld.profile(dataSource, "idp-dora", null);
        idp.existing("dora", "idp-dora");
        idp.unverifiedEmail("idp-dora", "carol@example.test");
        Jdbc.update(dataSource, "update qw_user_profile set email = 'carol@example.test' where id = ?", dora.value());
        ImportOptions options = new ImportOptions(
                false, false, true, Map.of("carol", new AuthorChoice.Create()), Optional.empty(), Optional.empty());
        // someone holds alice's address without having confirmed it: nobody is found by it
        UserId squatter = AuthorWorld.profile(dataSource, "idp-squatter", null);
        idp.existing("squatter", "idp-squatter");
        idp.unverifiedEmail("idp-squatter", "alice@example.test");

        ImportId id = run(options);

        // carol: refused, then mapped to the user who has the address
        assertThat(idp.callsFor("carol")).hasSize(1);
        assertThat(AuthorWorld.mapRows(dataSource, site)).contains("carol -> " + dora.value() + " false");
        // alice: refused, nobody to map to, so she is created without the address and keeps everything else
        assertThat(idp.callsFor("alice")).hasSize(2);
        NewUser first = idp.callsFor("alice").get(0).user();
        NewUser second = idp.callsFor("alice").get(1).user();
        assertThat(first.email()).contains("alice@example.test");
        assertThat(second.email()).isEmpty();
        assertThat(second.displayName()).isEqualTo("Alice &amp; Co <b>bold</b>");
        assertThat(second.firstName()).contains("Al\\ice");
        assertThat(second.requiredActions()).containsExactly(RequiredAction.UPDATE_PASSWORD);
        UserId alice = AuthorWorld.created(dataSource, "alice");
        assertThat(alice).isNotEqualTo(squatter);
        assertThat(AuthorWorld.mapRows(dataSource, site)).contains("alice -> " + alice.value() + " true");
        assertThat(AuthorWorld.roles(dataSource, site, squatter)).isEmpty();
        assertThat(status(id).authors())
                .contains(new AuthorOutcome("carol", Optional.of(dora), false, false), outcome("alice", true));
    }

    @Test
    void networkSiteAdminCannotCreate() throws Exception {
        // an administrator of the site who is no network administrator: in a network, creating users is not theirs
        UserId siteAdmin = AuthorWorld.profile(dataSource, "site-admin", null);
        TestData.member(dataSource, site, siteAdmin, "[\"administrator\"]");
        UserId bob = existing("bob", null);
        // the network lets site administrators add users, so this one holds create_users on the site; an import
        // still creates users only for manage_network_users, as WordPress's importer does in a network
        AuthorWorld.networkOption(dataSource, "add_new_users", "\"1\"");
        // also on the main site, which a check made outside any site may answer for
        TestData.member(dataSource, TestData.MAIN, siteAdmin, "[\"administrator\"]");
        assertThat(Identities.onSite(
                        site,
                        Identities.user(siteAdmin),
                        () -> Arc.container().instance(Capabilities.class).get().can("create_users")))
                .isTrue();

        ImportId id = start(site, siteAdmin, options());
        assertThat(AuthorWorld.awaitEnd(dataSource, id)).isEqualTo("DONE");

        // no user is asked for; an author who exists is still found
        assertThat(idp.calls()).isEmpty();
        ImportStatus status = status(id);
        assertThat(status.authors())
                .extracting(AuthorOutcome::login, AuthorOutcome::user, AuthorOutcome::created)
                .containsExactly(
                        Tuple.tuple("alice", Optional.empty(), false),
                        Tuple.tuple("bob", Optional.of(bob), false),
                        Tuple.tuple("carol", Optional.empty(), false),
                        Tuple.tuple("admin", Optional.empty(), false),
                        Tuple.tuple("José Ñ", Optional.empty(), false),
                        Tuple.tuple("o'neil", Optional.empty(), false),
                        Tuple.tuple(LONG_LOGIN, Optional.empty(), false),
                        Tuple.tuple("a&amp;b <i>", Optional.empty(), false));
        // each with a problem that names the author as the export's display name reads. Its text is the line
        // WordPress's importer prints for a user it failed to create; where creating users is not allowed,
        // WordPress itself prints nothing
        assertThat(status.problems())
                .extracting(ImportProblem::code, problem -> problem.item().orElse(null), ImportProblem::message)
                .containsExactly(
                        Tuple.tuple("author_create_failed", "alice", String.format(FAILED, "Alice & Co <b>bold</b>")),
                        Tuple.tuple("author_create_failed", "carol", String.format(FAILED, "Carol")),
                        Tuple.tuple("author_create_failed", "admin", String.format(FAILED, "Other Admin")),
                        Tuple.tuple("author_create_failed", "José Ñ", String.format(FAILED, "José")),
                        Tuple.tuple("author_create_failed", "o'neil", String.format(FAILED, "O Neil")),
                        Tuple.tuple("author_create_failed", LONG_LOGIN, String.format(FAILED, "Long")),
                        Tuple.tuple("author_create_failed", "a&amp;b <i>", String.format(FAILED, "")));
        assertThat(AuthorWorld.wordpressRun().path("output").asText().lines())
                .contains(String.format(FAILED, "Other Admin"));
        // their content goes to the importing user
        assertThat(AuthorWorld.mapRows(dataSource, site))
                .contains("alice -> " + siteAdmin.value() + " false", "bob -> " + bob.value() + " false")
                .hasSize(8);
        assertThat(Jdbc.count(dataSource, "select count(*) from qw_user_profile"))
                .isEqualTo(3);

        // with a default author, to that user
        SiteId other = TestData.site(dataSource);
        TestData.member(dataSource, other, siteAdmin, "[\"administrator\"]");
        UserId erin = AuthorWorld.profile(dataSource, "erin", null);
        ImportId second = start(
                other, siteAdmin, new ImportOptions(false, false, true, Map.of(), Optional.empty(), Optional.of(erin)));
        assertThat(AuthorWorld.awaitEnd(dataSource, second)).isEqualTo("DONE");
        assertThat(AuthorWorld.mapRows(dataSource, other))
                .contains("alice -> " + erin.value() + " false", "bob -> " + bob.value() + " false");
        assertThat(idp.calls()).isEmpty();
    }

    @Test
    void csvAddsHashesOnlyToListedNewUsers() throws Exception {
        UserId bob = existing("bob", null);
        Path csv = AuthorWorld.csv("ID,user_login,user_email,user_pass\n" + "2,alice,alice@example.test," + HASH + "\n"
                + "9,stranger,stranger@example.test," + OTHER_HASH + "\n"
                + "4,carol,carol@example.test,$H$9abcdefghijklmnopqrstuvwxyz01234\n" + "3,bob,bob@example.test,"
                + OTHER_HASH + "\n");

        ImportId id = run(withCsv(csv));

        // alice keeps her password and is asked for nothing
        NewUser alice = newUser("alice");
        assertThat(alice.password()).map(PasswordHash::value).contains(HASH);
        assertThat(alice.requiredActions()).isEmpty();
        // a login the export does not list is no user
        assertThat(idp.asked()).noneMatch(question -> question.contains("stranger"));
        assertThat(Jdbc.count(dataSource, "select count(*) from qw_user_profile where subject like '%stranger%'"))
                .isZero();
        // carol's hash is of a kind no login could check: she must choose a password
        NewUser carol = newUser("carol");
        assertThat(carol.password()).isEmpty();
        assertThat(carol.requiredActions()).containsExactly(RequiredAction.UPDATE_PASSWORD);
        // an author without a row, too
        assertThat(newUser("admin").requiredActions()).containsExactly(RequiredAction.UPDATE_PASSWORD);
        // bob exists: his credentials are his own, and the report says his password was not imported
        assertThat(idp.callsFor("bob")).isEmpty();

        ImportStatus status = status(id);
        assertThat(status.problems())
                .extracting(ImportProblem::code, problem -> problem.item().orElse(null), ImportProblem::message)
                .contains(
                        Tuple.tuple("users_csv_row", "carol", "row 4 (carol): unsupported password hash"),
                        Tuple.tuple(
                                "author_password_not_imported",
                                "bob",
                                "The password of bob was not imported: the user existed already."));
        assertThat(status.authors())
                .contains(
                        new AuthorOutcome("alice", Optional.of(AuthorWorld.created(dataSource, "alice")), true, true),
                        new AuthorOutcome("carol", Optional.of(AuthorWorld.created(dataSource, "carol")), true, false),
                        new AuthorOutcome("bob", Optional.of(bob), false, false));
        // only alice was sent a hash
        assertThat(idp.calls())
                .filteredOn(call -> call.user().password().isPresent())
                .extracting(call -> call.user().username())
                .containsExactly("alice");
    }

    @Test
    void csvHashesNeverLeaveTheAuthorsPhase() throws Exception {
        try (AuthorWorld.Log log = AuthorWorld.Log.capture()) {
            // 1. an import that ends: the hashes reach the identity provider and nothing else
            existing("bob", null);
            String rows = "ID,user_login,user_email,user_pass\n" + "2,alice,alice@example.test," + HASH + "\n"
                    + "9,stranger,stranger@example.test," + OTHER_HASH + "\n"
                    + "4,carol,carol@example.test,$H$9abcdefghijklmnopqrstuvwxyz01234\n" + "3,bob,bob@example.test,"
                    + OTHER_HASH + "\n" + "5,admin,\"" + OTHER_HASH + "\",not-a-hash-" + HASH + "\n";
            worker.stopForTest();
            ImportId done = start(site, importer, withCsv(AuthorWorld.csv(rows)));
            Path spooled = Path.of(csvFile(done));
            assertThat(spooled).exists();
            assertThat(AuthorWorld.jobRow(dataSource, done)).contains(".csv");
            worker.startForTest();
            assertThat(AuthorWorld.awaitEnd(dataSource, done)).isEqualTo("DONE");

            assertThat(newUser("alice").password()).map(PasswordHash::value).contains(HASH);
            assertThat(spooled).doesNotExist();
            assertNothingLeaked(done, site, spooled, log);
            assertThat(status(done).problems())
                    .extracting(ImportProblem::code)
                    .contains("users_csv_row", "author_password_not_imported");

            // 2. a file that is damaged right where a hash stands: no password, a problem that quotes nothing
            SiteId damaged = anotherSite();
            reset();
            ImportId broken = run(
                    damaged,
                    withCsv(AuthorWorld.csv("ID,user_login,user_email,user_pass\n2,alice,alice@example.test,\"" + HASH
                            + "\n3,carol,carol@example.test," + OTHER_HASH + "\n")));
            assertThat(status(broken).state()).isEqualTo(ImportState.DONE);
            assertThat(status(broken).problems())
                    .extracting(ImportProblem::code)
                    .containsOnlyOnce("users_csv_unreadable");
            assertThat(idp.calls())
                    .isNotEmpty()
                    .allSatisfy(call -> assertThat(call.user().password()).isEmpty());
            assertNothingLeaked(broken, damaged, null, log);

            // 3. the import fails in the phase: the identity provider breaks on the user it was given with a hash
            SiteId failing = anotherSite();
            reset();
            idp.whenCreated(user -> {
                throw new IllegalStateException("the identity provider broke on " + user);
            });
            worker.stopForTest();
            ImportId failed = start(failing, importer, withCsv(AuthorWorld.csv(rows)));
            Path failedCsv = Path.of(csvFile(failed));
            worker.startForTest();
            assertThat(AuthorWorld.awaitEnd(dataSource, failed)).isEqualTo("FAILED");
            assertThat(idp.calls()).hasSize(1);
            assertThat(idp.calls().get(0).user().password()).isPresent();
            assertThat(failedCsv).doesNotExist();
            assertThat(log.text()).contains("the identity provider broke on NewUser[username=alice");
            assertNothingLeaked(failed, failing, failedCsv, log);

            // 4. the spooled file cannot be read when the phase starts: the failure names neither file nor content
            SiteId unreadable = anotherSite();
            reset();
            worker.stopForTest();
            ImportId lost = start(unreadable, importer, withCsv(AuthorWorld.csv(rows)));
            Path lostCsv = Path.of(csvFile(lost));
            Files.delete(lostCsv);
            worker.startForTest();
            assertThat(AuthorWorld.awaitEnd(dataSource, lost)).isEqualTo("FAILED");
            assertThat(idp.asked()).isEmpty();
            assertThat(log.text()).contains("the users CSV could not be read (NoSuchFileException)");
            assertNothingLeaked(lost, unreadable, lostCsv, log);

            // 5. a cancel while the identity provider is asked whether carol exists: the next question is not asked
            SiteId cancelling = anotherSite();
            reset();
            List<ImportId> running = new CopyOnWriteArrayList<>();
            idp.whenAsked(question -> {
                if (question.equals("username:carol")) {
                    cancel(cancelling, running.get(0));
                }
            });
            worker.stopForTest();
            ImportId cancelled = start(cancelling, importer, withCsv(AuthorWorld.csv(rows)));
            running.add(cancelled);
            Path cancelledCsv = Path.of(csvFile(cancelled));
            worker.startForTest();
            assertThat(AuthorWorld.awaitEnd(dataSource, cancelled)).isEqualTo("CANCELLED");
            assertThat(idp.asked()).endsWith("provision:bob", "username:carol");
            assertThat(cancelledCsv).doesNotExist();
            assertNothingLeaked(cancelled, cancelling, cancelledCsv, log);
            assertThat(status(cancelled).authors())
                    .extracting(AuthorOutcome::login, AuthorOutcome::created, AuthorOutcome::passwordImported)
                    .containsExactly(Tuple.tuple("alice", true, true), Tuple.tuple("bob", true, true));
            assertThat(AuthorWorld.mapRows(dataSource, cancelling)).hasSize(2);

            // 6. a cancel while alice is being created: nothing more is asked, and the job says what it had begun
            SiteId creating = anotherSite();
            reset();
            running.clear();
            idp.whenCreated(user -> cancel(creating, running.get(0)));
            worker.stopForTest();
            ImportId begun = start(creating, importer, withCsv(AuthorWorld.csv(rows)));
            running.add(begun);
            Path begunCsv = Path.of(csvFile(begun));
            worker.startForTest();
            assertThat(AuthorWorld.awaitEnd(dataSource, begun)).isEqualTo("CANCELLED");
            assertThat(idp.asked()).endsWith("provision:alice");
            assertThat(begunCsv).doesNotExist();
            assertNothingLeaked(begun, creating, begunCsv, log);
            // the user the identity provider had made by then is told: created, and not yet recorded
            assertThat(status(begun).authors())
                    .containsExactly(new AuthorOutcome("alice", Optional.empty(), true, true));
            assertThat(AuthorWorld.mapRows(dataSource, creating)).isEmpty();
        }
    }

    private void cancel(SiteId where, ImportId id) {
        try {
            Identities.onSite(where, Identities.user(importer), () -> imports.cancel(id));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    /** Neither a hash nor a users CSV's name is in the job's row, its status, the site's map, the spool or the log. */
    private void assertNothingLeaked(ImportId id, SiteId where, Path spooled, AuthorWorld.Log log) throws Exception {
        String row = AuthorWorld.jobRow(dataSource, id);
        assertThat(row).contains("csv_file=null");
        ImportStatus status = status(id);
        List<String> texts = List.of(
                row,
                status.toString(),
                status.problems().toString(),
                status.authors().toString(),
                AuthorWorld.mapData(dataSource, where),
                AuthorWorld.spooled(),
                log.text());
        for (String text : texts) {
            assertThat(text)
                    .doesNotContain("$P$")
                    .doesNotContain("$H$")
                    .doesNotContain(HASH.substring(4))
                    .doesNotContain(OTHER_HASH.substring(4))
                    .doesNotContain(".csv");
            if (spooled != null) {
                assertThat(text).doesNotContain(spooled.getFileName().toString().replace(".csv", ""));
            }
        }
    }

    @Test
    void rerunMapsWithoutProvisioning() throws Exception {
        idp.refuse("a&b <i>", UserProvisioningException.Reason.INVALID_USER);
        run(options());
        List<String> rows = AuthorWorld.mapRows(dataSource, site);
        List<String> asked = idp.asked();
        assertThat(rows).hasSize(8);

        // the same export into the same site again: the map answers for the six users, about whom nobody is asked;
        // the two authors no user could be made for are tried again, and fail again
        ImportId again = run(options());

        assertThat(idp.asked().subList(asked.size(), idp.asked().size()))
                .containsExactly(
                        "username:" + LONG_LOGIN,
                        "email:long@example.test",
                        "username:a&b <i>",
                        "email:amp@example.test",
                        "provision:a&b <i>");
        assertThat(idp.calls()).hasSize(8);
        assertThat(AuthorWorld.mapRows(dataSource, site)).isEqualTo(rows);
        ImportStatus status = status(again);
        assertThat(status.counts())
                .containsEntry("authors_mapped", 6L)
                .containsEntry("authors_unmapped", 2L)
                .doesNotContainKey("authors_created");
        assertThat(status.authors())
                .containsExactly(
                        outcome("alice", false),
                        outcome("bob", false),
                        outcome("carol", false),
                        outcome("admin", false),
                        outcome("José Ñ", false),
                        outcome("o'neil", false),
                        new AuthorOutcome(LONG_LOGIN, Optional.empty(), false, false),
                        new AuthorOutcome("a&amp;b <i>", Optional.empty(), false, false));
        assertThat(status.problems())
                .extracting(ImportProblem::code, problem -> problem.item().orElse(null))
                .containsExactly(
                        Tuple.tuple("author_create_failed", LONG_LOGIN),
                        Tuple.tuple("author_create_failed", "a&amp;b <i>"));

        // into another site of the network: the users exist, so they are found by their logins and get no role there
        SiteId other = anotherSite();
        ImportId elsewhere = run(other, options());
        assertThat(idp.calls().subList(8, idp.calls().size()))
                .extracting(call -> call.user().username())
                .containsExactly("a&b <i>");
        assertThat(status(elsewhere).counts())
                .containsEntry("authors_matched", 6L)
                .containsEntry("authors_unmapped", 2L);
        assertThat(AuthorWorld.roles(dataSource, other, AuthorWorld.created(dataSource, "alice")))
                .isEmpty();
        assertThat(AuthorWorld.mapRows(dataSource, site)).isEqualTo(rows);
    }

    @Test
    void aMappedUserWhoIsGoneIsResolvedAgain() throws Exception {
        run(options());
        UserId alice = AuthorWorld.created(dataSource, "alice");
        Jdbc.update(dataSource, "delete from qw_user_profile where id = ?", alice.value());

        ImportId again = run(options());

        // the identity provider still has alice: her profile is made again and her row follows it
        UserId back = AuthorWorld.created(dataSource, "alice");
        assertThat(back).isNotEqualTo(alice);
        assertThat(AuthorWorld.mapRows(dataSource, site))
                .contains("alice -> " + back.value() + " true")
                .hasSize(8);
        assertThat(status(again).authors()).contains(new AuthorOutcome("alice", Optional.of(back), true, false));
        assertThat(AuthorWorld.roles(dataSource, site, back)).containsExactly("[\"subscriber\"]");
        // the six other users are settled by the map; the author nobody can be made for is tried again
        assertThat(status(again).counts())
                .containsEntry("authors_mapped", 6L)
                .containsEntry("authors_created", 1L)
                .containsEntry("authors_unmapped", 1L);
    }

    @Test
    void newUsersGetTheSitesDefaultRole() throws Exception {
        TestData.siteOption(dataSource, site, "default_role", "\"author\"");
        run(options());
        assertThat(AuthorWorld.roles(dataSource, site, AuthorWorld.created(dataSource, "alice")))
                .containsExactly("[\"author\"]");

        // a default role the site does not have is the subscriber role
        SiteId other = anotherSite();
        reset();
        TestData.siteOption(dataSource, other, "default_role", "\"no-such-role\"");
        run(other, options());
        assertThat(AuthorWorld.roles(dataSource, other, AuthorWorld.created(dataSource, "alice")))
                .containsExactly("[\"subscriber\"]");
    }

    @Test
    void aJobTakenUpAgainKeepsTheUserItHadBegunToCreate() throws Exception {
        // right after the identity provider made bob, another worker takes the job over
        List<ImportId> running = new CopyOnWriteArrayList<>();
        AtomicBoolean taken = new AtomicBoolean();
        idp.whenCreated(user -> {
            if (user.username().equals("bob") && taken.compareAndSet(false, true)) {
                Jdbc.update(
                        dataSource,
                        "update qw_import_job set version = version + 1 where id = ?",
                        running.get(0).value());
            }
        });
        Path csv = AuthorWorld.csv("user_login,user_pass\nbob," + HASH + "\n");
        worker.stopForTest();
        ImportId id = start(site, importer, withCsv(csv));
        running.add(id);
        worker.startForTest();
        awaitAsked("provision:bob");
        // the worker that lost the job records nothing more and asks the identity provider nothing more
        Thread.sleep(1_000);
        assertThat(idp.asked().get(idp.asked().size() - 1)).isEqualTo("provision:bob");
        assertThat(AuthorWorld.state(dataSource, id)).isEqualTo("RUNNING");
        assertThat(AuthorWorld.mapRows(dataSource, site)).hasSize(1).allMatch(row -> row.startsWith("alice -> "));
        // what it had begun is on the job: bob, being created with his password
        assertThat(status(id).authors()).contains(new AuthorOutcome("bob", Optional.empty(), true, true));

        // the job's heartbeat grows old and it is taken up again
        Jdbc.update(
                dataSource,
                "update qw_import_job set heartbeat_at = " + TestDb.instant() + " where id = ?",
                TestDb.instantText("2000-01-01T00:00:00Z"),
                id.value());
        assertThat(AuthorWorld.awaitEnd(dataSource, id)).isEqualTo("DONE");

        // bob is not asked for again; he is the user this import created, with his role and his password
        assertThat(idp.callsFor("bob")).hasSize(1);
        UserId bob = AuthorWorld.created(dataSource, "bob");
        assertThat(status(id).authors())
                .contains(outcome("alice", true), new AuthorOutcome("bob", Optional.of(bob), true, true))
                .hasSize(8);
        assertThat(AuthorWorld.roles(dataSource, site, bob)).containsExactly("[\"subscriber\"]");
        assertThat(AuthorWorld.mapRows(dataSource, site))
                .contains("bob -> " + bob.value() + " true")
                .hasSize(8);
        assertThat(status(id).problems()).extracting(ImportProblem::code).containsOnly("author_create_failed");
        assertThat(idp.callsFor("alice")).hasSize(1);
    }

    @Test
    void aJobTakenUpAgainTakesNoUserWhoWasThereBefore() throws Exception {
        // a user with a profile from long ago, whom the identity provider only names "bob" at the moment the job
        // asks it to create bob; right then another worker takes the job over
        UserId old = AuthorWorld.profile(dataSource, "idp-bob", null);
        Jdbc.update(
                dataSource,
                "update qw_user_profile set created_at = " + TestDb.instant() + " where id = ?",
                TestDb.instantText("2020-01-01T00:00:00Z"),
                old.value());
        List<ImportId> running = new CopyOnWriteArrayList<>();
        idp.whenAsked(question -> {
            if (question.equals("provision:bob") && !running.isEmpty()) {
                idp.existing("bob", "idp-bob");
                Jdbc.update(
                        dataSource,
                        "update qw_import_job set version = version + 1 where id = ?",
                        running.remove(0).value());
            }
        });
        worker.stopForTest();
        ImportId id = start(site, importer, withCsv(AuthorWorld.csv("user_login,user_pass\nbob," + HASH + "\n")));
        running.add(id);
        worker.startForTest();
        awaitAsked("provision:bob");
        Thread.sleep(1_000);
        assertThat(AuthorWorld.state(dataSource, id)).isEqualTo("RUNNING");
        // the job had noted that it was about to create bob
        assertThat(status(id).authors()).contains(new AuthorOutcome("bob", Optional.empty(), true, true));

        Jdbc.update(
                dataSource,
                "update qw_import_job set heartbeat_at = " + TestDb.instant() + " where id = ?",
                TestDb.instantText("2000-01-01T00:00:00Z"),
                id.value());
        assertThat(AuthorWorld.awaitEnd(dataSource, id)).isEqualTo("DONE");

        // the user found under the login is older than the job, so the job did not create it: bob's content goes to
        // that user, who gets no role and no password, and the report says so
        assertThat(idp.callsFor("bob")).hasSize(1);
        assertThat(status(id).authors()).contains(new AuthorOutcome("bob", Optional.of(old), false, false));
        assertThat(AuthorWorld.mapRows(dataSource, site)).contains("bob -> " + old.value() + " false");
        assertThat(AuthorWorld.roles(dataSource, site, old)).isEmpty();
        assertThat(status(id).problems())
                .extracting(ImportProblem::code, problem -> problem.item().orElse(null))
                .contains(Tuple.tuple("author_password_not_imported", "bob"));
    }

    @Test
    void aJobTakenUpAgainClaimsNoPasswordTheIdentityProviderDidNotTake() throws Exception {
        // the identity provider has bob already, without a profile here: creating bob makes the profile only, and
        // bob's credentials stay his own; the job is taken over right when it asks for him
        idp.existing("bob", "idp-bob");
        List<ImportId> running = new CopyOnWriteArrayList<>();
        idp.whenAsked(question -> {
            if (question.equals("provision:bob") && !running.isEmpty()) {
                Jdbc.update(
                        dataSource,
                        "update qw_import_job set version = version + 1 where id = ?",
                        running.remove(0).value());
            }
        });
        worker.stopForTest();
        ImportId id = start(site, importer, withCsv(AuthorWorld.csv("user_login,user_pass\nbob," + HASH + "\n")));
        running.add(id);
        worker.startForTest();
        awaitAsked("provision:bob");
        Thread.sleep(1_000);
        assertThat(AuthorWorld.state(dataSource, id)).isEqualTo("RUNNING");
        assertThat(status(id).authors()).contains(new AuthorOutcome("bob", Optional.empty(), true, false));

        Jdbc.update(
                dataSource,
                "update qw_import_job set heartbeat_at = " + TestDb.instant() + " where id = ?",
                TestDb.instantText("2000-01-01T00:00:00Z"),
                id.value());
        assertThat(AuthorWorld.awaitEnd(dataSource, id)).isEqualTo("DONE");

        // the profile is the job's, so bob counts as created and gets the role; his password was not imported
        UserId bob = UserId.of(Jdbc.count(dataSource, "select id from qw_user_profile where subject = 'idp-bob'"));
        assertThat(idp.callsFor("bob")).hasSize(1);
        assertThat(status(id).authors()).contains(new AuthorOutcome("bob", Optional.of(bob), true, false));
        assertThat(AuthorWorld.roles(dataSource, site, bob)).containsExactly("[\"subscriber\"]");
        assertThat(status(id).problems())
                .extracting(ImportProblem::code, problem -> problem.item().orElse(null))
                .contains(Tuple.tuple("author_password_not_imported", "bob"));
    }

    @Test
    void aLaterImportThatMayCreateUsersTriesTheAuthorsWithoutUserAgain() throws Exception {
        // first an administrator of the site who may not create users: every author goes to that user
        UserId siteAdmin = AuthorWorld.profile(dataSource, "site-admin", null);
        TestData.member(dataSource, site, siteAdmin, "[\"administrator\"]");
        ImportId first = start(site, siteAdmin, options());
        assertThat(AuthorWorld.awaitEnd(dataSource, first)).isEqualTo("DONE");
        assertThat(idp.calls()).isEmpty();
        assertThat(AuthorWorld.mapRows(dataSource, site))
                .hasSize(8)
                .allMatch(row -> row.endsWith(" -> " + siteAdmin.value() + " false"));

        // then a network administrator imports the export again: the users are made and the rows follow them
        ImportId second = run(options());

        List<String> made = List.of("alice", "bob", "carol", "admin", "José Ñ", "o'neil", "a&b <i>");
        assertThat(idp.calls()).extracting(call -> call.user().username()).containsExactlyElementsOf(made);
        ImportStatus status = status(second);
        assertThat(status.counts()).containsEntry("authors_created", 7L).containsEntry("authors_unmapped", 1L);
        assertThat(status.authors()).contains(outcome("alice", true), outcome("o'neil", true));
        assertThat(AuthorWorld.mapRows(dataSource, site))
                .hasSize(8)
                .contains(
                        "alice -> " + AuthorWorld.created(dataSource, "alice").value() + " true",
                        "a&amp;b <i> -> "
                                + AuthorWorld.created(dataSource, "a&b <i>").value() + " true",
                        // the author nobody can be made for now goes to this import's user
                        LONG_LOGIN + " -> " + importer.value() + " false");
        assertThat(AuthorWorld.roles(dataSource, site, AuthorWorld.created(dataSource, "alice")))
                .containsExactly("[\"subscriber\"]");
        assertThat(status.problems())
                .extracting(ImportProblem::code, problem -> problem.item().orElse(null))
                .containsExactly(Tuple.tuple("author_create_failed", LONG_LOGIN));
    }

    @Test
    void aUserWhoLosesImportStopsTheJobBeforeTheNextQuestion() throws Exception {
        // alice is made; then the importing user is no administrator any more
        UserId siteAdmin = AuthorWorld.profile(dataSource, "site-admin", null);
        TestData.member(dataSource, site, siteAdmin, "[\"administrator\"]");
        AuthorWorld.networkAdmin(dataSource, siteAdmin);
        idp.whenAsked(question -> {
            if (question.equals("username:bob")) {
                Jdbc.update(dataSource, "delete from qw_network_admin where user_id = ?", siteAdmin.value());
                TestData.roles(dataSource, site, siteAdmin, "[\"editor\"]");
            }
        });

        ImportId id = start(site, siteAdmin, options());
        assertThat(AuthorWorld.awaitEnd(dataSource, id)).isEqualTo("FAILED");

        // bob's address is not asked for, and bob is not created
        assertThat(idp.asked()).endsWith("provision:alice", "username:bob");
        assertThat(status(id).problems()).extracting(ImportProblem::code).containsExactly("quarkword_import_forbidden");
        assertThat(AuthorWorld.mapRows(dataSource, site)).hasSize(1);
    }

    @Test
    void aTakenOverJobAsksNothingMore() throws Exception {
        // while the identity provider is asked whether bob exists, another worker takes the job over
        List<ImportId> running = new CopyOnWriteArrayList<>();
        idp.whenAsked(question -> {
            if (question.equals("username:bob") && !running.isEmpty()) {
                Jdbc.update(
                        dataSource,
                        "update qw_import_job set version = version + 1 where id = ?",
                        running.remove(0).value());
            }
        });
        worker.stopForTest();
        ImportId id = start(site, importer, options());
        running.add(id);
        worker.startForTest();
        awaitAsked("username:bob");
        Thread.sleep(1_000);

        // the worker that lost the job asks neither for bob's address nor for a user
        assertThat(idp.asked()).endsWith("provision:alice", "username:bob");
        assertThat(AuthorWorld.state(dataSource, id)).isEqualTo("RUNNING");
        assertThat(status(id).authors()).containsExactly(outcome("alice", true));

        // taken up again, the job asks about bob anew and ends with every user asked for once
        Jdbc.update(
                dataSource,
                "update qw_import_job set heartbeat_at = " + TestDb.instant() + " where id = ?",
                TestDb.instantText("2000-01-01T00:00:00Z"),
                id.value());
        assertThat(AuthorWorld.awaitEnd(dataSource, id)).isEqualTo("DONE");
        assertThat(idp.calls())
                .extracting(call -> call.user().username())
                .containsExactly("alice", "bob", "carol", "admin", "José Ñ", "o'neil", "a&b <i>");
        assertThat(AuthorWorld.mapRows(dataSource, site)).hasSize(8);
    }

    @Test
    void anIdentityProviderThatCannotBeAskedFailsTheJob() throws Exception {
        idp.failWith(() -> new UserProvisioningException(
                UserProvisioningException.Reason.UNAVAILABLE, "The identity provider cannot be reached."));

        ImportId id = start(site, importer, options());
        assertThat(AuthorWorld.awaitEnd(dataSource, id)).isEqualTo("FAILED");

        // nobody's content is given to the importing user because of an outage
        assertThat(AuthorWorld.mapRows(dataSource, site)).isEmpty();
        assertThat(status(id).authors()).isEmpty();
        assertThat(status(id).problems())
                .extracting(ImportProblem::code, problem -> problem.item().orElse(null))
                .containsExactly(
                        Tuple.tuple("author_identity_provider_failed", "alice"),
                        Tuple.tuple("quarkword_import_failed", null));

        // once it answers, the same export imports
        idp.stopFailing();
        assertThat(status(run(options())).counts()).containsEntry("authors_created", 7L);

        // one that takes no users at all leaves every author to the importing user, as an install without one does
        SiteId other = anotherSite();
        reset();
        for (String login : List.of("alice", "bob", "carol", "admin", "José Ñ", "o'neil", "a&b <i>")) {
            idp.refuse(login, UserProvisioningException.Reason.NOT_CONFIGURED);
        }
        ImportId without = run(other, options());
        assertThat(status(without).state()).isEqualTo(ImportState.DONE);
        assertThat(status(without).counts()).containsEntry("authors_unmapped", 8L);

        // and so does one that says so when it is asked whether a login exists: nobody is created, nothing fails
        SiteId unasked = anotherSite();
        reset();
        idp.failLookupsWith(() -> new UserProvisioningException(
                UserProvisioningException.Reason.NOT_CONFIGURED, "The identity provider is not set up."));
        ImportId unconfigured = run(unasked, options());
        assertThat(idp.calls()).isEmpty();
        assertThat(status(unconfigured).counts()).containsEntry("authors_unmapped", 8L);
        assertThat(status(unconfigured).problems())
                .hasSize(8)
                .allSatisfy(problem -> assertThat(problem.code()).isEqualTo("author_create_failed"));
        assertThat(AuthorWorld.mapRows(dataSource, unasked))
                .hasSize(8)
                .allMatch(row -> row.endsWith(" -> " + importer.value() + " false"));
    }

    @Test
    void creatorsFollowTheAuthorMap() throws Exception {
        idp.refuse("a&b <i>", UserProvisioningException.Reason.INVALID_USER);
        UserId erin = AuthorWorld.profile(dataSource, "erin", null);
        List<Object> seen = new CopyOnWriteArrayList<>();
        steps.script(
                ImportPhase.TERMS,
                context -> context.batch(context.position(), () -> {
                    AuthorMap authors = AuthorMap.load(
                            context,
                            Arc.container().instance(ImportMap.class).get(),
                            Arc.container().instance(UserProfiles.class).get());
                    for (String creator : List.of(
                            "alice",
                            "o'neil",
                            // no author has these logins as written: the strict form of both sides decides
                            "Jose N",
                            "oneil",
                            "ALICE",
                            // nobody at all
                            "nobody",
                            "",
                            "<>",
                            // authors no user could be made for
                            "a&amp;b <i>",
                            LONG_LOGIN)) {
                        seen.add(authors.userOf(creator));
                    }
                    seen.add(authors.userOf(null));
                    seen.add(authors.byOldId(2));
                    seen.add(authors.byOldId(9));
                    seen.add(authors.byOldId(999));
                    seen.add(authors.byOldId().keySet().stream().sorted().toList());
                    return null;
                }));

        run(new ImportOptions(false, false, true, Map.of(), Optional.empty(), Optional.of(erin)));

        UserId alice = AuthorWorld.created(dataSource, "alice");
        UserId oneil = AuthorWorld.created(dataSource, "o'neil");
        UserId jose = AuthorWorld.created(dataSource, "José Ñ");
        assertThat(seen)
                .containsExactly(
                        alice,
                        oneil,
                        jose,
                        oneil,
                        // a login is not compared ignoring case
                        erin,
                        erin,
                        erin,
                        erin,
                        erin,
                        erin,
                        erin,
                        Optional.of(alice),
                        // the last editor of a post whose author nobody could be made for is the default author
                        Optional.of(erin),
                        Optional.empty(),
                        List.of(2L, 3L, 4L, 5L, 6L, 7L, 8L, 9L));
    }

    private NewUser newUser(String username) {
        assertThat(idp.callsFor(username)).as("users asked for as %s", username).hasSize(1);
        return idp.callsFor(username).get(0).user();
    }

    /** The outcome of an author who got the user the identity provider made under the same login. */
    private AuthorOutcome outcome(String login, boolean created) {
        return new AuthorOutcome(login, Optional.of(AuthorWorld.created(dataSource, login)), created, false);
    }

    /** An existing user: known to the identity provider as {@code login}, with a profile holding {@code email}. */
    private UserId existing(String login, String email) {
        String subject = "idp-" + login;
        idp.existing(login, subject);
        if (email != null) {
            idp.email(subject, email);
        }
        return AuthorWorld.profile(dataSource, subject, email);
    }

    private static ImportOptions options() {
        return new ImportOptions(false, false, true, Map.of(), Optional.empty(), Optional.empty());
    }

    private static ImportOptions withCsv(Path csv) {
        return new ImportOptions(false, false, true, Map.of(), Optional.of(csv), Optional.empty());
    }

    private SiteId anotherSite() {
        SiteId other = TestData.site(dataSource);
        TestData.member(dataSource, other, importer, "[\"administrator\"]");
        return other;
    }

    /** Forgets the users of the stand-in identity provider and the profiles made for them; the importer stays. */
    private void reset() {
        idp.reset();
        Jdbc.update(dataSource, "delete from qw_user_profile where id <> ?", importer.value());
    }

    private ImportId run(ImportOptions options) throws Exception {
        return run(site, options);
    }

    private ImportId run(SiteId where, ImportOptions options) throws Exception {
        ImportId id = start(where, importer, options);
        assertThat(AuthorWorld.awaitEnd(dataSource, id))
                .as("the state of import %s", id.value())
                .isEqualTo("DONE");
        return id;
    }

    private ImportId start(SiteId where, UserId user, ImportOptions options) throws Exception {
        return Identities.onSite(
                where, Identities.user(user), () -> imports.start(where, AuthorWorld.fixture(), options));
    }

    private ImportStatus status(ImportId id) throws Exception {
        Optional<ImportStatus> status = Identities.onSite(site, Identities.user(importer), () -> imports.status(id));
        assertThat(status).isPresent();
        return status.get();
    }

    private String csvFile(ImportId id) {
        return Jdbc.strings(dataSource, "select csv_file from qw_import_job where id = ?", id.value())
                .get(0);
    }

    private void awaitAsked(String question) throws InterruptedException {
        long deadline = System.nanoTime() + AuthorWorld.WAIT.toNanos();
        while (System.nanoTime() < deadline && !idp.asked().contains(question)) {
            Thread.sleep(20);
        }
        assertThat(idp.asked()).contains(question);
    }
}
