package org.quarkword.security;

/**
 * Something a user created through a {@link UserProvisioner} must do at their first sign-in, before they are signed
 * in. The identity provider module maps each to its own action.
 */
public enum RequiredAction {

    /** Choose a new password: for a user created without the password they had in WordPress. */
    UPDATE_PASSWORD
}
