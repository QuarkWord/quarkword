package org.quarkword.importwxr.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.core.UserId;
import org.quarkword.importwxr.AuthorOutcome;
import org.quarkword.importwxr.ImportId;
import org.quarkword.importwxr.ImportOptions;
import org.quarkword.importwxr.ImportStatus;
import org.quarkword.importwxr.WxrImports;
import org.quarkword.security.RequiredAction;

/** The authors phase on a single site, where the site's administrator may create users. */
class AuthorStepSingleSiteDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = ImportWxrApp.with(
            AuthorStepSingleSiteDbTest.class, AuthorPhaseSteps.class, AuthorWorld.class, AuthorWorld.Log.class);

    @Inject
    @DataSource("quarkword")
    AgroalDataSource dataSource;

    @Inject
    WxrImports imports;

    @Inject
    FakeUserProvisioner idp;

    @Test
    void anAdministratorCreatesTheAuthors() throws Exception {
        AuthorWorld.clean(dataSource);
        idp.reset();
        UserId admin = AuthorWorld.profile(dataSource, "site-admin", null);
        TestData.member(dataSource, TestData.MAIN, admin, "[\"administrator\"]");

        ImportId id = Identities.onSite(
                TestData.MAIN,
                Identities.user(admin),
                () -> imports.start(
                        TestData.MAIN,
                        AuthorWorld.fixture(),
                        new ImportOptions(false, false, true, Map.of(), Optional.empty(), Optional.empty())));
        assertThat(AuthorWorld.awaitEnd(dataSource, id)).isEqualTo("DONE");

        // the administrator holds create_users on the only site: every author the identity provider takes is made
        List<String> made = List.of("alice", "bob", "carol", "admin", "José Ñ", "o'neil", "a&b <i>");
        assertThat(idp.calls()).extracting(call -> call.user().username()).containsExactlyElementsOf(made);
        assertThat(idp.calls()).allSatisfy(call -> {
            assertThat(call.inTransaction()).isFalse();
            assertThat(call.user().requiredActions()).containsExactly(RequiredAction.UPDATE_PASSWORD);
        });
        for (String login : made) {
            assertThat(AuthorWorld.roles(dataSource, TestData.MAIN, AuthorWorld.created(dataSource, login)))
                    .as(login)
                    .containsExactly("[\"subscriber\"]");
        }
        Optional<ImportStatus> status =
                Identities.onSite(TestData.MAIN, Identities.user(admin), () -> imports.status(id));
        assertThat(status).isPresent();
        assertThat(status.get().authors())
                .filteredOn(AuthorOutcome::created)
                .hasSize(7)
                .allSatisfy(author -> assertThat(author.user()).isPresent());
        assertThat(status.get().counts()).containsEntry("authors_created", 7L).containsEntry("authors_unmapped", 1L);
        assertThat(AuthorWorld.mapRows(dataSource, TestData.MAIN))
                .hasSize(8)
                .contains(AuthorWorld.LONG_LOGIN + " -> " + admin.value() + " false");
    }
}
