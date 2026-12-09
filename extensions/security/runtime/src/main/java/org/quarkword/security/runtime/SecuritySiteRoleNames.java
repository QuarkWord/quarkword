package org.quarkword.security.runtime;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import org.quarkword.core.SiteId;
import org.quarkword.persistence.SiteRoleNames;
import org.quarkword.security.SiteRoles;

/** The roles of a site's role table, for the persistence module's {@code default_role} check. */
@ApplicationScoped
public class SecuritySiteRoleNames implements SiteRoleNames {

    @Inject
    SiteRoles roles;

    @Override
    public boolean exists(SiteId site, String role) {
        return roles.role(site, role).isPresent();
    }
}
