package org.quarkword.lib.wxr;

/**
 * How invalid bytes travel from the decoder to the values when {@link WxrReadOptions#byteEscapes()} is on. The
 * parser in between only takes chars XML allows, so the decoder writes each invalid byte {@code b} as the
 * private-use char {@code U+F700 + b}, and a genuine char of {@code U+F6FF}..{@code U+F7FF} as {@link #ESCAPE}
 * followed by that char. A value is turned back before it is handed out: the escaped chars become themselves, and
 * each byte becomes {@code U+DC00 + b} (see {@link WxrBytes}).
 */
final class ByteEscapes {

    /** Written before a genuine char of {@link #ESCAPE}..{@code U+F7FF}. */
    static final char ESCAPE = '';

    /** The char of byte 0; byte {@code b} is {@code BYTE + b}. */
    static final char BYTE = '';

    private ByteEscapes() {}

    /** Whether {@code c} is one the decoder escapes when it is genuine. */
    static boolean needsEscape(char c) {
        return c >= ESCAPE && c <= BYTE + 0xFF;
    }

    /** The value {@code text} as handed out: escapes resolved, bytes as {@code U+DC00 + b}. */
    static String resolve(String text) {
        int i = 0;
        int length = text.length();
        while (i < length && !needsEscape(text.charAt(i))) {
            i++;
        }
        if (i == length) {
            return text;
        }
        StringBuilder out = new StringBuilder(length);
        out.append(text, 0, i);
        while (i < length) {
            char c = text.charAt(i++);
            if (c == ESCAPE && i < length) {
                out.append(text.charAt(i++));
            } else if (c > ESCAPE && c <= BYTE + 0xFF) {
                out.append((char) (WxrBytes.FIRST + (c - BYTE)));
            } else {
                out.append(c);
            }
        }
        return out.toString();
    }
}
