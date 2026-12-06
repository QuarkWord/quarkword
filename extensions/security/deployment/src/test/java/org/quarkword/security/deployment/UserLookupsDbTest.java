package org.quarkword.security.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.quarkword.core.UserId;
import org.quarkword.security.UserLookups;
import org.quarkword.security.UserProfile;

/**
 * Finding the user of an imported author: by login through the identity provider, by e-mail (trimmed) in the profiles
 * first and then through the identity provider, ignoring case; an ambiguous e-mail finds nobody.
 */
class UserLookupsDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app =
            SecurityApp.with(UserLookupsDbTest.class, RecordingProvisioner.class, TestData.class, Identities.class);

    @Inject
    UserLookups lookups;

    @Inject
    RecordingProvisioner provisioner;

    @Inject
    @DataSource("quarkword")
    AgroalDataSource dataSource;

    /** A word no other test uses. */
    private static String word() {
        return "u" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
    }

    /** A profile of {@code subject} with {@code email} (null: none). */
    private UserId profile(String subject, String email) {
        if (email == null) {
            Jdbc.update(
                    dataSource,
                    "insert into qw_user_profile (subject, display_name, nicename) values (?, ?, ?)",
                    subject,
                    subject,
                    "n-" + word());
        } else {
            Jdbc.update(
                    dataSource,
                    "insert into qw_user_profile (subject, display_name, nicename, email) values (?, ?, ?, ?)",
                    subject,
                    subject,
                    "n-" + word(),
                    email);
        }
        return UserId.of(Jdbc.count(dataSource, "select id from qw_user_profile where subject = ?", subject));
    }

    @Test
    void byLoginFindsTheProfileOfTheIdentityProvidersUserIgnoringCase() {
        String alice = word();
        String subject = "s-" + alice;
        provisioner.existing(alice, subject);
        UserId id = profile(subject, null);

        assertThat(lookups.byLogin(alice.toUpperCase())).map(UserProfile::id).contains(id);
        assertThat(lookups.byLogin(alice)).map(UserProfile::subject).contains(subject);
    }

    @Test
    void byLoginWithoutAProfileOrAnIdentityProviderUserFindsNobody() {
        String noProfile = word();
        provisioner.existing(noProfile, "s-" + noProfile);
        assertThat(lookups.byLogin(noProfile)).isEmpty();
        assertThat(lookups.byLogin(word())).isEmpty();
        assertThat(lookups.byLogin("")).isEmpty();
    }

    @Test
    void byEmailMatchesTheLocalProfileIgnoringCase() {
        String alice = word();
        UserId id = profile("s-" + alice, alice + "@example.test");

        assertThat(lookups.byEmail(alice.toUpperCase() + "@Example.TEST"))
                .map(UserProfile::id)
                .contains(id);
    }

    @Test
    void anEmailKnownOnlyToTheIdentityProviderResolvesThroughIt() {
        String carol = word();
        String subject = "s-" + carol;
        provisioner.existing(carol, subject);
        provisioner.email(subject, carol + "@idp.example.test");
        UserId id = profile(subject, null);

        assertThat(lookups.byEmail(carol + "@IDP.example.test"))
                .map(UserProfile::id)
                .contains(id);
    }

    @Test
    void twoIdentityProviderMatchesGiveNobody() {
        String shared = word() + "@shared.example.test";
        String first = word();
        String second = word();
        provisioner.existing(first, "s-" + first);
        provisioner.existing(second, "s-" + second);
        provisioner.email("s-" + first, shared);
        provisioner.email("s-" + second, shared.toUpperCase());
        profile("s-" + first, null);
        profile("s-" + second, null);

        assertThat(lookups.byEmail(shared)).isEmpty();
    }

    @Test
    void twoLocalMatchesGiveNobodyAndTheIdentityProviderIsNotAsked() {
        String shared = word() + "@local.example.test";
        profile("s-" + word(), shared);
        profile("s-" + word(), shared.toUpperCase());
        String idp = word();
        provisioner.existing(idp, "s-" + idp);
        provisioner.email("s-" + idp, shared);
        profile("s-" + idp, null);

        assertThat(lookups.byEmail(shared)).isEmpty();
    }

    @Test
    void theLocalProfileWinsOverTheIdentityProvider() {
        String address = word() + "@both.example.test";
        UserId local = profile("s-" + word(), address);
        String idp = word();
        provisioner.existing(idp, "s-" + idp);
        provisioner.email("s-" + idp, address);
        profile("s-" + idp, null);

        assertThat(lookups.byEmail(address)).map(UserProfile::id).contains(local);
    }

    @Test
    void aPaddedEmailIsTrimmedOnEveryDatabase() {
        String alice = word();
        UserId id = profile("s-" + alice, alice + "@example.test");
        String carol = word();
        String subject = "s-" + carol;
        provisioner.existing(carol, subject);
        provisioner.email(subject, carol + "@idp.example.test");
        UserId idp = profile(subject, null);

        assertThat(lookups.byEmail(" " + alice + "@example.test \t\n"))
                .map(UserProfile::id)
                .contains(id);
        assertThat(lookups.byEmail(alice + "@example.test   "))
                .map(UserProfile::id)
                .contains(id);
        assertThat(lookups.byEmail("\u000B" + carol + "@idp.example.test "))
                .map(UserProfile::id)
                .contains(idp);
    }

    @Test
    void aBlankEmailFindsNobody() {
        assertThat(lookups.byEmail("")).isEmpty();
        assertThat(lookups.byEmail("  ")).isEmpty();
        assertThat(lookups.byEmail(" \t\n\u0000")).isEmpty();
    }

    /** The logins WordPress 7.1.3's importer created for these WXR author logins. */
    @ParameterizedTest
    @CsvSource(
            delimiter = '|',
            value = {"José Ñ|Jose N", "o'neil|oneil", "a&amp;b <i>|ab", "alice|alice"})
    void loginsAreSanitizedStrictlyAsWordPressSanitizesThem(String raw, String login) {
        assertThat(UserLookups.sanitizeLoginStrict(raw)).isEqualTo(login);
    }
}
