package org.quarkword.restwp.runtime;

import org.quarkword.lib.wpkses.Emails;

/**
 * The two string formats this module's sanitisers test outside validation (validation itself is lib-wp-rest-schema's):
 * {@code sanitize_hex_color}'s colour and {@code sanitize_email}'s address check.
 */
public final class Formats {

    private Formats() {}

    /** WordPress's e-mail check ({@code is_email}); see {@link Emails#isEmail}. */
    public static boolean email(String text) {
        return Emails.isEmail(text);
    }

    /** {@code #} and three or six hexadecimal digits; one line feed at the very end is accepted, as WordPress does. */
    static boolean hexColor(String text) {
        int length = text.length();
        int end = length > 0 && text.charAt(length - 1) == '\n' ? length - 1 : length;
        if ((end != 4 && end != 7) || text.charAt(0) != '#') {
            return false;
        }
        for (int i = 1; i < end; i++) {
            char c = text.charAt(i);
            if (!((c >= '0' && c <= '9') || (c >= 'a' && c <= 'f') || (c >= 'A' && c <= 'F'))) {
                return false;
            }
        }
        return true;
    }
}
