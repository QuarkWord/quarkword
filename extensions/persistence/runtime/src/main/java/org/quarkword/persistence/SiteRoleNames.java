package org.quarkword.persistence;

import org.quarkword.core.SiteId;

/**
 * The roles a site has, which WordPress's {@code sanitize_option} asks for when {@code default_role} is written: a role
 * the site does not have is refused, unless the site has no {@code subscriber} role either. The security module
 * provides it; without a provider every value is accepted, as on a WordPress site without roles.
 */
public interface SiteRoleNames {

    /** Whether {@code site} has the role {@code role}. */
    boolean exists(SiteId site, String role);
}
