package org.quarkword.keycloak.provisioner.deployment;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.context.control.ActivateRequestContext;
import jakarta.inject.Inject;
import jakarta.ws.rs.core.Response;
import java.util.List;
import org.keycloak.admin.client.Keycloak;
import org.keycloak.representations.idm.CredentialRepresentation;
import org.keycloak.representations.idm.RealmRepresentation;
import org.keycloak.representations.idm.UserRepresentation;

/**
 * Reads users of the dev realm through the admin client, which is request-scoped, for the tests' checks, and sets up
 * what the provisioner cannot make: unverified addresses, and users sharing an address in a realm of their own.
 */
@ApplicationScoped
public class KeycloakReads {

    @Inject
    Keycloak keycloak;

    @ActivateRequestContext
    public UserRepresentation user(String subject) {
        return keycloak.realm(ProvisionerApp.REALM).users().get(subject).toRepresentation();
    }

    @ActivateRequestContext
    public List<CredentialRepresentation> credentials(String subject) {
        return keycloak.realm(ProvisionerApp.REALM).users().get(subject).credentials();
    }

    @ActivateRequestContext
    public List<UserRepresentation> byUsername(String username) {
        return keycloak.realm(ProvisionerApp.REALM).users().searchByUsername(username, true);
    }

    /**
     * Creates the realm {@code name}, whose users may share an e-mail address, unless it exists; the dev realm is
     * never changed.
     */
    @ActivateRequestContext
    public void realmWithDuplicateEmails(String name) {
        boolean exists = keycloak.realms().findAll().stream().anyMatch(realm -> name.equals(realm.getRealm()));
        if (!exists) {
            RealmRepresentation realm = new RealmRepresentation();
            realm.setRealm(name);
            realm.setEnabled(true);
            realm.setDuplicateEmailsAllowed(true);
            keycloak.realms().create(realm);
        }
    }

    /** Creates an enabled user of {@code username} with {@code email} in {@code realm} and returns its id. */
    @ActivateRequestContext
    public String create(String realm, String username, String email, boolean emailVerified) {
        UserRepresentation user = new UserRepresentation();
        user.setUsername(username);
        user.setEmail(email);
        user.setEmailVerified(emailVerified);
        user.setEnabled(true);
        try (Response response = keycloak.realm(realm).users().create(user)) {
            if (response.getStatus() != 201) {
                throw new IllegalStateException("Keycloak answered " + response.getStatus());
            }
            String path = response.getLocation().getPath();
            return path.substring(path.lastIndexOf('/') + 1);
        }
    }
}
