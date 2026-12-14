package org.quarkword.front.runtime;

import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.charset.CharsetDecoder;
import java.nio.charset.CoderResult;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;

/**
 * PHP's {@code ltrim}, {@code rtrim} and {@code trim} with one character, two ASCII tests, {@code addslashes}, and the
 * reading of a byte string that may not be UTF-8.
 */
final class PhpStrings {

    private PhpStrings() {}

    static String trim(String text, char c) {
        return rtrim(ltrim(text, c), c);
    }

    static String ltrim(String text, char c) {
        int start = 0;
        while (start < text.length() && text.charAt(start) == c) {
            start++;
        }
        return text.substring(start);
    }

    static String rtrim(String text, char c) {
        int end = text.length();
        while (end > 0 && text.charAt(end - 1) == c) {
            end--;
        }
        return text.substring(0, end);
    }

    /** Whether {@code text} is one or more ASCII digits. */
    static boolean digits(String text) {
        if (text.isEmpty()) {
            return false;
        }
        for (int i = 0; i < text.length(); i++) {
            if (text.charAt(i) < '0' || text.charAt(i) > '9') {
                return false;
            }
        }
        return true;
    }

    /** The value of an ASCII hex digit, or -1. */
    static int hex(char c) {
        if (c >= '0' && c <= '9') {
            return c - '0';
        }
        if (c >= 'a' && c <= 'f') {
            return c - 'a' + 10;
        }
        if (c >= 'A' && c <= 'F') {
            return c - 'A' + 10;
        }
        return -1;
    }

    /**
     * PHP's {@code addslashes}, as WordPress's {@code wp_magic_quotes} applies it to {@code $_GET} and {@code
     * $_SERVER}: a backslash before every {@code '}, {@code "} and backslash, and a NUL byte written {@code \0}.
     */
    static String addslashes(String text) {
        StringBuilder out = null;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '\'' || c == '"' || c == '\\' || c == '\u0000') {
                if (out == null) {
                    out = new StringBuilder(text.length() + 8).append(text, 0, i);
                }
                out.append('\\').append(c == '\u0000' ? '0' : c);
            } else if (out != null) {
                out.append(c);
            }
        }
        return out == null ? text : out.toString();
    }

    /**
     * The byte string {@code bytes} (one byte per {@code char}) read as UTF-8, each byte that is not part of a valid
     * sequence kept as the lone surrogate {@code U+DC00 + byte}, so a value PHP holds as invalid UTF-8 stays
     * recognisable (see {@link #hasInvalidBytes}) and its length in bytes known ({@link #byteLength}).
     */
    static String textKeepingInvalidBytes(String bytes) {
        byte[] raw = new byte[bytes.length()];
        for (int i = 0; i < raw.length; i++) {
            raw[i] = (byte) bytes.charAt(i);
        }
        CharsetDecoder decoder = StandardCharsets.UTF_8
                .newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT);
        ByteBuffer in = ByteBuffer.wrap(raw);
        CharBuffer out = CharBuffer.allocate(raw.length);
        while (true) {
            CoderResult result = decoder.decode(in, out, true);
            if (result.isUnderflow()) {
                break;
            }
            // malformed or unmappable: each byte of the bad sequence kept as an escape
            for (int i = 0; i < result.length(); i++) {
                out.put((char) (INVALID_BYTE_BASE | (in.get() & 0xFF)));
            }
        }
        decoder.flush(out);
        out.flip();
        return out.toString();
    }

    /** Whether {@code text} holds a byte {@link #textKeepingInvalidBytes} kept as not valid UTF-8. */
    static boolean hasInvalidBytes(String text) {
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (Character.isHighSurrogate(c) && i + 1 < text.length() && Character.isLowSurrogate(text.charAt(i + 1))) {
                i++;
            } else if (Character.isSurrogate(c)) {
                return true;
            }
        }
        return false;
    }

    /** The length of {@code text} in bytes as PHP holds it: UTF-8, a byte kept as invalid counting one. */
    static long byteLength(String text) {
        long length = 0;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (Character.isHighSurrogate(c) && i + 1 < text.length() && Character.isLowSurrogate(text.charAt(i + 1))) {
                length += 4;
                i++;
            } else if (Character.isSurrogate(c) || c < 0x80) {
                length += 1;
            } else {
                length += c < 0x800 ? 2 : 3;
            }
        }
        return length;
    }

    /** The first escape {@link #textKeepingInvalidBytes} uses: a byte {@code b} is {@code U+DC00 | b}. */
    private static final int INVALID_BYTE_BASE = 0xDC00;
}
