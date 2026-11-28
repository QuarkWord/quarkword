package org.quarkword.restwp.runtime;

import org.quarkword.lib.wpkses.Kses;

/**
 * WordPress's sanitizing of text and URLs from requests, in work linear in the input: text-field and textarea-field
 * sanitizing (lib-wp-kses's {@code TextFields}) and URL sanitizing for storage (lib-wp-kses's esc_url_raw).
 */
public final class TextFields {

    private static final Kses KSES = Kses.wordPress();

    private TextFields() {}

    /** WordPress's text-field sanitizing (lib-wp-kses's {@code TextFields.textField}). */
    public static String textField(String text) {
        return org.quarkword.lib.wpkses.TextFields.textField(text);
    }

    /** WordPress's textarea-field sanitizing (lib-wp-kses's {@code TextFields.textareaField}). */
    public static String textareaField(String text) {
        return org.quarkword.lib.wpkses.TextFields.textareaField(text);
    }

    /**
     * WordPress's URL sanitizing for storage (esc_url_raw, lib-wp-kses's {@code Kses.escUrlRaw} with WordPress's
     * protocols).
     */
    public static String url(String text) {
        return KSES.escUrlRaw(text);
    }
}
