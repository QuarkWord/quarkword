package org.quarkword.importwxr.deployment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.quarkword.importwxr.deployment.AuthorWorld.LONG_LOGIN;

import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.arc.Arc;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;
import org.assertj.core.groups.Tuple;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.core.SiteId;
import org.quarkword.core.UserId;
import org.quarkword.importwxr.AuthorOutcome;
import org.quarkword.importwxr.ImportId;
import org.quarkword.importwxr.ImportOptions;
import org.quarkword.importwxr.ImportPhase;
import org.quarkword.importwxr.ImportProblem;
import org.quarkword.importwxr.ImportSource;
import org.quarkword.importwxr.ImportStatus;
import org.quarkword.importwxr.WxrImports;
import org.quarkword.importwxr.runtime.AuthorMap;
import org.quarkword.importwxr.runtime.ImportMap;
import org.quarkword.security.UserProfiles;

/**
 * An export with more author blocks than {@code quarkword.import.max-authors}, here 5: the authors beyond the limit
 * go to the default author, and the identity provider is never asked about them. An export that lists more authors
 * and term definitions than {@code quarkword.import.max-definitions}, here 5,100, is refused before anything is
 * written.
 */
class AuthorLimitDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = ImportWxrApp.multisite(
                    AuthorLimitDbTest.class, AuthorPhaseSteps.class, AuthorWorld.class, AuthorWorld.Log.class)
            .overrideConfigKey("quarkword.import.max-authors", "5")
            .overrideConfigKey("quarkword.import.max-definitions", "5100");

    @Inject
    @DataSource("quarkword")
    AgroalDataSource dataSource;

    @Inject
    WxrImports imports;

    @Inject
    AuthorPhaseSteps steps;

    @Inject
    FakeUserProvisioner idp;

    SiteId site;

    UserId importer;

    @BeforeEach
    void aSiteAndItsImporter() throws InterruptedException {
        AuthorWorld.clean(dataSource);
        idp.reset();
        steps.reset();
        site = TestData.site(dataSource);
        importer = AuthorWorld.profile(dataSource, "importer", null);
        TestData.member(dataSource, site, importer, "[\"administrator\"]");
        AuthorWorld.networkAdmin(dataSource, importer);
    }

    @Test
    void authorsBeyondTheLimitGoToTheDefaultAuthor() throws Exception {
        UserId erin = AuthorWorld.profile(dataSource, "erin", null);
        List<Object> seen = new CopyOnWriteArrayList<>();
        steps.script(
                ImportPhase.TERMS,
                context -> context.batch(context.position(), () -> {
                    AuthorMap authors = AuthorMap.load(
                            context,
                            Arc.container().instance(ImportMap.class).get(),
                            Arc.container().instance(UserProfiles.class).get());
                    seen.add(authors.userOf("alice"));
                    seen.add(authors.userOf("o'neil"));
                    seen.add(authors.userOf("a&amp;b <i>"));
                    seen.add(authors.byOldId(2));
                    seen.add(authors.byOldId(7));
                    return null;
                }));

        ImportId id = run(
                AuthorWorld.fixture(),
                new ImportOptions(false, false, true, Map.of(), Optional.empty(), Optional.of(erin)));

        // the fixture's first five authors are made
        assertThat(idp.calls())
                .extracting(call -> call.user().username())
                .containsExactly("alice", "bob", "carol", "admin", "Jos\u00e9 \u00d1");
        // nobody is asked about the other three, by login, by address or for a user
        assertThat(idp.asked())
                .noneMatch(question -> question.contains("neil")
                        || question.contains("xxxx")
                        || question.contains("a&b")
                        || question.contains("long@")
                        || question.contains("amp@"));
        ImportStatus status = status(id);
        assertThat(status.authors())
                .extracting(AuthorOutcome::login)
                .containsExactly("alice", "bob", "carol", "admin", "Jos\u00e9 \u00d1");
        assertThat(status.counts()).containsEntry("authors_created", 5L).containsEntry("authors_over_limit", 3L);
        assertThat(status.problems())
                .extracting(ImportProblem::code, problem -> problem.item().orElse(null))
                .containsExactly(
                        Tuple.tuple("author_over_limit", "o'neil"),
                        Tuple.tuple("author_over_limit", LONG_LOGIN),
                        Tuple.tuple("author_over_limit", "a&amp;b <i>"));
        assertThat(status.problems().get(0).message())
                .isEqualTo("The export lists more than 5 authors, the most an import handles"
                        + " (quarkword.import.max-authors): no user was looked up or created for this author, whose"
                        + " content goes to the default author.");
        assertThat(AuthorWorld.mapRows(dataSource, site)).hasSize(5);

        // their content, and what names them as last editor, goes to the default author
        UserId alice = AuthorWorld.created(dataSource, "alice");
        assertThat(seen).containsExactly(alice, erin, erin, Optional.of(alice), Optional.of(erin));
    }

    @Test
    void anExportWithThousandsOfAuthorsAsksAboutFiveOfThem() throws Exception {
        long started = System.nanoTime();
        ImportId id = run(
                AuthorWorld.manyAuthors(5_005),
                new ImportOptions(false, false, true, Map.of(), Optional.empty(), Optional.empty()));
        assertThat(System.nanoTime() - started).isLessThan(AuthorWorld.WAIT.toNanos());

        // five users, and three questions each: the login, the address, the user
        assertThat(idp.calls())
                .extracting(call -> call.user().username())
                .containsExactly("author-1", "author-2", "author-3", "author-4", "author-5");
        assertThat(idp.asked()).hasSize(15).noneMatch(question -> question.contains("author-6"));
        ImportStatus status = status(id);
        assertThat(status.authors()).hasSize(5);
        assertThat(status.counts()).containsEntry("authors_created", 5L).containsEntry("authors_over_limit", 5_000L);
        assertThat(AuthorWorld.mapRows(dataSource, site)).hasSize(5);
        // twenty of them are named, the others counted in one line
        assertThat(status.problems())
                .hasSize(21)
                .allSatisfy(problem -> assertThat(problem.code()).isEqualTo("author_over_limit"));
        assertThat(status.problems().get(0).item()).contains("author-6");
        assertThat(status.problems().get(19).item()).contains("author-25");
        assertThat(status.problems().get(20).item()).isEmpty();
        assertThat(status.problems().get(20).message())
                .isEqualTo("4980 more authors beyond the limit of 5 go to the default author as well.");
        // the job's row stays small
        assertThat(AuthorWorld.jobRow(dataSource, id).length()).isLessThan(20_000);
    }

    @Test
    void anExportOverTheDefinitionLimitIsRefusedBeforeAnyWrite() throws Exception {
        ImportId id = Identities.onSite(
                site,
                Identities.user(importer),
                () -> imports.start(site, AuthorWorld.manyAuthors(5_101), ImportOptions.defaults()));
        assertThat(AuthorWorld.awaitEnd(dataSource, id)).isEqualTo("FAILED");

        ImportStatus status = status(id);
        assertThat(status.problems())
                .extracting(ImportProblem::code, ImportProblem::message)
                .containsExactly(Tuple.tuple(
                        "quarkword_import_too_many_definitions",
                        "The export lists more than 5100 authors and term definitions, the most an import reads"
                                + " (quarkword.import.max-definitions): nothing was imported."));
        assertThat(status.authors()).isEmpty();
        assertThat(idp.calls()).isEmpty();
        assertThat(idp.asked()).isEmpty();
        assertThat(AuthorWorld.mapRows(dataSource, site)).isEmpty();
        // one fewer is read and imported
        run(
                AuthorWorld.manyAuthors(5_100),
                new ImportOptions(false, false, true, Map.of(), Optional.empty(), Optional.empty()));
    }

    private ImportId run(ImportSource export, ImportOptions options) throws Exception {
        ImportId id = Identities.onSite(site, Identities.user(importer), () -> imports.start(site, export, options));
        assertThat(AuthorWorld.awaitEnd(dataSource, id)).isEqualTo("DONE");
        return id;
    }

    private ImportStatus status(ImportId id) throws Exception {
        Optional<ImportStatus> status = Identities.onSite(site, Identities.user(importer), () -> imports.status(id));
        assertThat(status).isPresent();
        return status.get();
    }
}
