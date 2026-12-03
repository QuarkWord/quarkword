package org.quarkword.restwp.runtime;

import org.quarkword.lib.wpkses.Emails;

/**
 * The string format this module's option sanitisers test outside the schema checks (lib-wp-rest-schema's):
 * {@code sanitize_email}'s address check.
 */
public final class Formats {

    private Formats() {}

    /** WordPress's e-mail check ({@code is_email}); see {@link Emails#isEmail}. */
    public static boolean email(String text) {
        return Emails.isEmail(text);
    }
}
