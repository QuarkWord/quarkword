package org.quarkword.keycloak.provisioner.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.security.NewUser;
import org.quarkword.security.PasswordHash;
import org.quarkword.security.ProvisionedIdentity;
import org.quarkword.security.RequiredAction;
import org.quarkword.security.UserProvisioner;

/**
 * Required actions and lookups against Dev Services' Keycloak: a user asked to update their password gets Keycloak's
 * {@code UPDATE_PASSWORD}, a user with a hash gets none, and users are found by username and by verified e-mail
 * ignoring case.
 */
class RequiredActionsDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = ProvisionerApp.app(RequiredActionsDbTest.class, KeycloakReads.class);

    @Inject
    UserProvisioner provisioner;

    @Inject
    KeycloakReads keycloak;

    @Test
    void aUserAskedToUpdateTheirPasswordGetsTheRequiredAction() {
        String name = ProvisionerApp.username();
        ProvisionedIdentity identity = provisioner.provision(
                NewUser.of(name, "Imp").withRequiredActions(Set.of(RequiredAction.UPDATE_PASSWORD)));

        assertThat(identity.created()).isTrue();
        assertThat(keycloak.user(identity.subject()).getRequiredActions()).containsExactly("UPDATE_PASSWORD");
        assertThat(keycloak.credentials(identity.subject())).isEmpty();
    }

    @Test
    void aUserWithAHashAndNoActionsGetsNone() {
        String name = ProvisionerApp.username();
        ProvisionedIdentity identity = provisioner.provision(new NewUser(
                name,
                Optional.empty(),
                "Imp",
                Optional.empty(),
                Optional.empty(),
                Optional.of(PasswordHash.wordpress(ProvisionerApp.PHPASS))));

        assertThat(keycloak.user(identity.subject()).getRequiredActions()).isEmpty();
        assertThat(keycloak.credentials(identity.subject())).hasSize(1);
    }

    @Test
    void anExistingUserKeepsItsRequiredActions() {
        String name = ProvisionerApp.username();
        ProvisionedIdentity first = provisioner.provision(NewUser.of(name, "Imp"));
        ProvisionedIdentity again = provisioner.provision(
                NewUser.of(name, "Imp").withRequiredActions(Set.of(RequiredAction.UPDATE_PASSWORD)));

        assertThat(again.created()).isFalse();
        assertThat(again.subject()).isEqualTo(first.subject());
        assertThat(keycloak.user(first.subject()).getRequiredActions()).isEmpty();
    }

    @Test
    void subjectByUsernameIgnoresCase() {
        String name = ProvisionerApp.username();
        ProvisionedIdentity identity = provisioner.provision(NewUser.of(name, "Imp"));

        assertThat(provisioner.subjectByUsername(name.toUpperCase())).contains(identity.subject());
        assertThat(provisioner.subjectByUsername(name)).contains(identity.subject());
        assertThat(provisioner.subjectByUsername(ProvisionerApp.username())).isEmpty();
        assertThat(provisioner.subjectByUsername("")).isEmpty();
    }

    @Test
    void aUsernameIsMatchedExactlyNotAsAPrefix() {
        String name = ProvisionerApp.username();
        provisioner.provision(NewUser.of(name + "x", "Imp"));

        assertThat(provisioner.subjectByUsername(name)).isEmpty();
        assertThat(provisioner.subjectByUsername(name + "*")).isEmpty();
    }

    @Test
    void subjectByEmailIgnoresCase() {
        String name = ProvisionerApp.username();
        ProvisionedIdentity identity = provisioner.provision(ProvisionerApp.john(name));

        assertThat(provisioner.subjectByEmail(name.toUpperCase() + "@Example.COM"))
                .contains(identity.subject());
        assertThat(provisioner.subjectByEmail(name + "@example.co")).isEmpty();
        assertThat(provisioner.subjectByEmail("")).isEmpty();
    }

    @Test
    void anUnverifiedAddressFindsNobody() {
        String name = ProvisionerApp.username();
        String email = name + "@unverified.example.com";
        keycloak.create(ProvisionerApp.REALM, name, email, false);

        assertThat(provisioner.subjectByUsername(name)).isPresent();
        assertThat(provisioner.subjectByEmail(email)).isEmpty();
    }

    @Test
    void aUserWithAHashIsNotAskedToUpdateThePassword() {
        String name = ProvisionerApp.username();
        ProvisionedIdentity identity = provisioner.provision(ProvisionerApp.john(name, ProvisionerApp.PHPASS)
                .withRequiredActions(Set.of(RequiredAction.UPDATE_PASSWORD)));

        assertThat(keycloak.user(identity.subject()).getRequiredActions()).isEmpty();
        assertThat(keycloak.credentials(identity.subject())).hasSize(1);
    }
}
