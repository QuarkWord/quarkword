package org.quarkword.keycloak.provisioner.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import io.quarkus.arc.Arc;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.security.UserProvisioner;

/**
 * An e-mail address several users share finds nobody. The users live in a realm of their own that allows shared
 * addresses, so the dev realm is never changed.
 */
class SharedEmailDbTest {

    static final String REALM = "quarkword-shared-emails";

    @RegisterExtension
    static final QuarkusExtensionTest app = ProvisionerApp.app(SharedEmailDbTest.class, KeycloakReads.class)
            .overrideRuntimeConfigKey("quarkword.keycloak-provisioner.realm", REALM);

    @Inject
    UserProvisioner provisioner;

    @Inject
    KeycloakReads keycloak;

    @BeforeAll
    static void realm() {
        Arc.container().instance(KeycloakReads.class).get().realmWithDuplicateEmails(REALM);
    }

    @Test
    void anEmailSeveralUsersShareFindsNobody() {
        String email = ProvisionerApp.username() + "@shared.example.com";
        keycloak.create(REALM, ProvisionerApp.username(), email, true);
        keycloak.create(REALM, ProvisionerApp.username(), email, true);

        assertThat(provisioner.subjectByEmail(email)).isEmpty();
    }

    @Test
    void anEmailOneUserHasVerifiedIsFoundAmongUnverifiedCopies() {
        String email = ProvisionerApp.username() + "@shared.example.com";
        keycloak.create(REALM, ProvisionerApp.username(), email, false);
        String verified = keycloak.create(REALM, ProvisionerApp.username(), email, true);

        assertThat(provisioner.subjectByEmail(email.toUpperCase())).contains(verified);
    }
}
