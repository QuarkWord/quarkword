package org.quarkword.security.runtime;

import io.quarkus.arc.DefaultBean;
import jakarta.enterprise.context.ApplicationScoped;
import java.util.Optional;
import org.quarkword.security.NewUser;
import org.quarkword.security.ProvisionedIdentity;
import org.quarkword.security.UserProvisioner;
import org.quarkword.security.UserProvisioningException;

/**
 * The provisioner when no identity-provider module provides one: it refuses every user, and its lookups find nobody, so
 * that an importer goes on to {@link #provision} and reports the missing module there.
 */
@DefaultBean
@ApplicationScoped
public class NoUserProvisioner implements UserProvisioner {

    static final String MESSAGE =
            "No identity provider module provisions users; install quarkword-keycloak-provisioner.";

    @Override
    public ProvisionedIdentity provision(NewUser user) {
        throw new UserProvisioningException(UserProvisioningException.Reason.NOT_CONFIGURED, MESSAGE);
    }

    @Override
    public Optional<String> subjectByUsername(String username) {
        return Optional.empty();
    }

    @Override
    public Optional<String> subjectByEmail(String email) {
        return Optional.empty();
    }
}
