package org.quarkword.keycloak.provisioner.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.keycloak.representations.idm.UserRepresentation;
import org.quarkword.security.NewUser;
import org.quarkword.security.PasswordHash;
import org.quarkword.security.RequiredAction;

/**
 * Only the one user whose verified e-mail address is the one asked for, ignoring case, is found by e-mail; and a user's
 * required actions are sent under Keycloak's names, without a password update for a user who keeps their hash.
 */
class MatchingEmailTest {

    private static UserRepresentation user(String id, String email) {
        return user(id, email, true);
    }

    private static UserRepresentation user(String id, String email, Boolean verified) {
        UserRepresentation user = new UserRepresentation();
        user.setId(id);
        user.setEmail(email);
        user.setEmailVerified(verified);
        return user;
    }

    @Test
    void theOneUserOfTheAddressIsFoundIgnoringCase() {
        assertThat(KeycloakUserProvisioner.onlyByEmail(List.of(user("1", "jdoe@example.com")), "JDoe@Example.COM"))
                .contains("1");
        assertThat(KeycloakUserProvisioner.onlyByEmail(
                        List.of(user("1", "jdoe@example.co"), user("2", "jdoe@example.com")), "jdoe@example.com"))
                .contains("2");
    }

    @Test
    void anAddressSeveralUsersShareFindsNobody() {
        assertThat(KeycloakUserProvisioner.onlyByEmail(
                        List.of(user("1", "jdoe@example.com"), user("2", "JDOE@example.com")), "jdoe@example.com"))
                .isEmpty();
    }

    @Test
    void usersOfOtherAddressesOrNoneAreNotTaken() {
        assertThat(KeycloakUserProvisioner.onlyByEmail(List.of(user("1", "other@example.com")), "jdoe@example.com"))
                .isEmpty();
        assertThat(KeycloakUserProvisioner.onlyByEmail(List.of(user("1", null)), "jdoe@example.com"))
                .isEmpty();
        assertThat(KeycloakUserProvisioner.onlyByEmail(List.of(), "jdoe@example.com"))
                .isEmpty();
    }

    @Test
    void anUnverifiedAddressCountsForNobody() {
        assertThat(KeycloakUserProvisioner.onlyByEmail(
                        List.of(user("1", "jdoe@example.com", false)), "jdoe@example.com"))
                .isEmpty();
        assertThat(KeycloakUserProvisioner.onlyByEmail(
                        List.of(user("1", "jdoe@example.com", null)), "jdoe@example.com"))
                .isEmpty();
        assertThat(KeycloakUserProvisioner.onlyByEmail(
                        List.of(user("1", "jdoe@example.com", false), user("2", "JDoe@example.com", true)),
                        "jdoe@example.com"))
                .contains("2");
    }

    @Test
    void aUserWithAHashIsNotAskedToUpdateThePassword() {
        NewUser hashed = new NewUser(
                        "jdoe",
                        Optional.empty(),
                        "John",
                        Optional.empty(),
                        Optional.empty(),
                        Optional.of(PasswordHash.wordpress("$P$BQbwYReOXihWWJAdvqcXgGXK.RFhzU1")))
                .withRequiredActions(Set.of(RequiredAction.UPDATE_PASSWORD));
        assertThat(KeycloakUserProvisioner.requiredActions(hashed)).isEmpty();
    }

    @Test
    void requiredActionsUseKeycloaksNames() {
        assertThat(KeycloakUserProvisioner.requiredActions(NewUser.of("jdoe", "John")))
                .isEmpty();
        assertThat(KeycloakUserProvisioner.requiredActions(
                        NewUser.of("jdoe", "John").withRequiredActions(Set.of(RequiredAction.UPDATE_PASSWORD))))
                .containsExactly("UPDATE_PASSWORD");
    }
}
