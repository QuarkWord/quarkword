package org.quarkword.lib.wxr;

/**
 * Values read with {@link WxrReadOptions#byteEscapes()}: each byte {@code b} that was not valid in the file's
 * encoding is the char {@code U+DC00 + b}, an unpaired low surrogate, which no valid text holds. These helpers find
 * such bytes and turn them into text.
 */
public final class WxrBytes {

    /** The char of byte 0. */
    static final char FIRST = '\uDC00';

    private WxrBytes() {}

    /** Whether {@code text} holds a byte that was not valid; false for null. */
    public static boolean invalid(String text) {
        if (text == null) {
            return false;
        }
        for (int i = 0; i < text.length(); i++) {
            if (isByte(text, i)) {
                return true;
            }
        }
        return false;
    }

    /** {@code text} with each invalid byte read as the Latin-1 char of that byte ({@code 0xFF} is {@code ÿ}). */
    public static String latin1(String text) {
        return map(text, false);
    }

    /** {@code text} with each invalid byte replaced by U+FFFD. */
    public static String replaced(String text) {
        return map(text, true);
    }

    private static String map(String text, boolean replace) {
        if (!invalid(text)) {
            return text;
        }
        StringBuilder out = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (isByte(text, i)) {
                out.append(replace ? XmlChars.REPLACEMENT : (char) (c - FIRST));
            } else {
                out.append(c);
            }
        }
        return out.toString();
    }

    /** Whether the char at {@code i} is a byte: a low surrogate of {@code U+DC00}..{@code U+DCFF} without its pair. */
    private static boolean isByte(String text, int i) {
        char c = text.charAt(i);
        return c >= FIRST && c <= FIRST + 0xFF && (i == 0 || !Character.isHighSurrogate(text.charAt(i - 1)));
    }
}
