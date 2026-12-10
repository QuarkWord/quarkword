package org.quarkword.security.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.security.ImportedUser;
import org.quarkword.security.NewUser;
import org.quarkword.security.ProfileClaims;
import org.quarkword.security.SystemIdentity;
import org.quarkword.security.UserImports;
import org.quarkword.security.UserProfile;
import org.quarkword.security.UserProfileProvisioner;
import org.quarkword.security.UserProfiles;

/**
 * An imported user's biography is stored as WordPress's {@code pre_user_description} save filter stores it: kses with
 * the basic tags, and a link's {@code rel} and {@code target}. The stored values are what WordPress 7.1.3 stored for
 * the same texts.
 */
class NewUserDescriptionDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = SecurityApp.with(
            NewUserDescriptionDbTest.class,
            ImportUsers.class,
            RecordingProvisioner.class,
            ImportEvents.class,
            TestData.class,
            Identities.class);

    @Inject
    UserImports imports;

    @Inject
    SystemIdentity system;

    @Inject
    UserProfiles profiles;

    @Inject
    UserProfileProvisioner logins;

    private UserProfile imported(String description) throws Exception {
        String name = ImportUsers.word();
        NewUser user = new NewUser(
                name,
                Optional.of(name + "@example.com"),
                "Bob Writer",
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Set.of(),
                description);
        ImportedUser done = system.call(() -> imports.importUser(user));
        // read back from the database, not from what the import returned
        return profiles.findBySubject(done.profile().subject()).orElseThrow();
    }

    @Test
    void descriptionIsStoredThroughTheSaveFilter() throws Exception {
        assertThat(imported("Bio <em>line</em> one\n\nPara <script>x()</script> two")
                        .bio())
                .contains("Bio <em>line</em> one\n\nPara x() two");
        assertThat(imported("<a href=\"x\" rel=\"me\" target=\"_blank\" onclick=\"y\">me</a>")
                        .bio())
                .contains("<a href=\"x\" rel=\"me\" target=\"_blank\">me</a>");
        assertThat(imported("Tom & Jerry <b>bold</b> <img src=\"x\"> <p>para</p> 5 < 6")
                        .bio())
                .contains("Tom &amp; Jerry <b>bold</b>  para 5 &lt; 6");
        // backslashes and quotes are kept, as a correctly slashed call keeps them
        assertThat(imported("\\ back \\\"slash").bio()).contains("\\ back \\\"slash");
    }

    @Test
    void noDescriptionStoresNone() throws Exception {
        assertThat(imported("").bio()).isEmpty();
        // PHP's empty(): WordPress stores "0" as an empty description
        assertThat(imported("0").bio()).isEmpty();
        // the six-argument form has no description
        String name = ImportUsers.word();
        ImportedUser plain = system.call(() -> imports.importUser(ImportUsers.john(name)));
        assertThat(profiles.findBySubject(plain.profile().subject())
                        .orElseThrow()
                        .bio())
                .isEmpty();
    }

    @Test
    void aLongDescriptionIsStoredWhole() throws Exception {
        // past MySQL's 65,535-byte text column: WordPress keeps a description of any length
        String description = "été ".repeat(20_000);
        assertThat(imported(description).bio()).contains(description);
    }

    @Test
    void aLoginWritesNoBiographyAndAnImportOfAnExistingSubjectKeepsIt() throws Exception {
        String subject = "login-" + UUID.randomUUID();
        UserProfile loggedIn = logins.provision(
                new ProfileClaims(subject, Optional.of(ImportUsers.word()), Optional.empty(), Optional.empty()));
        assertThat(loggedIn.bio()).isEmpty();
        UserProfile first = imported("First <em>bio</em>");
        String name = first.nicename();
        // the same username again: the profile that exists is kept, biography included
        ImportedUser again = system.call(() -> imports.importUser(new NewUser(
                name,
                Optional.empty(),
                "Other",
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Set.of(),
                "Second")));
        assertThat(again.profileCreated()).isFalse();
        assertThat(profiles.findBySubject(first.subject()).orElseThrow().bio()).contains("First <em>bio</em>");
    }
}
