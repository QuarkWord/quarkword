package org.quarkword.lib.wpkses;

import java.util.Objects;

/**
 * WordPress's HTML character-reference decoder ({@code WP_HTML_Decoder}), as its HTML API uses it to read attribute
 * values and text: the full HTML5 named-reference table with longest match, numeric references with or without
 * ';', the Windows-1252 remapping of 0x80-0x9F and U+FFFD for zero, surrogates and values past U+10FFFF. Only
 * character references change: carriage returns and NUL are left to the caller.
 */
public final class HtmlDecoder {

    private HtmlDecoder() {}

    /**
     * {@code decode_attribute}: a legacy name without ';' (such as {@code &amp} or {@code &copy}) followed by '=' or
     * an ASCII letter or digit stays as it is.
     */
    public static String decodeAttribute(String text) {
        Objects.requireNonNull(text, "text");
        return CharacterReferences.decodeAttribute(text);
    }

    /** {@code decode_text_node}: as in an attribute, except that a legacy name without ';' is always decoded. */
    public static String decodeText(String text) {
        Objects.requireNonNull(text, "text");
        return CharacterReferences.decodeText(text);
    }
}
