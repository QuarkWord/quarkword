package org.quarkword.front.runtime;

/** PHP's {@code ltrim}, {@code rtrim} and {@code trim} with one character, and two ASCII tests, for byte strings. */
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
}
