package org.quarkword.lib.wphtml;

/**
 * The ASCII rules of WordPress's HTML API: whitespace is exactly space, TAB, LF, FF and CR, and case folding changes
 * only A-Z and a-z. Never Unicode- or locale-aware.
 */
final class Ascii {

    private Ascii() {}

    /** Space, TAB, LF, FF or CR; not VT, NBSP or any other Unicode space. */
    static boolean isWhitespace(char c) {
        return c == ' ' || c == '\t' || c == '\n' || c == '\f' || c == '\r';
    }

    static boolean isLetter(char c) {
        return (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z');
    }

    static char toUpper(char c) {
        return c >= 'a' && c <= 'z' ? (char) (c - ('a' - 'A')) : c;
    }

    static char toLower(char c) {
        return c >= 'A' && c <= 'Z' ? (char) (c + ('a' - 'A')) : c;
    }

    /** {@code s} with a-z uppercased; every other character as it is. */
    static String upper(String s) {
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c >= 'a' && c <= 'z') {
                char[] chars = s.toCharArray();
                for (int j = i; j < chars.length; j++) {
                    chars[j] = toUpper(chars[j]);
                }
                return new String(chars);
            }
        }
        return s;
    }

    /** {@code s} with A-Z lowercased; every other character as it is. */
    static String lower(String s) {
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c >= 'A' && c <= 'Z') {
                char[] chars = s.toCharArray();
                for (int j = i; j < chars.length; j++) {
                    chars[j] = toLower(chars[j]);
                }
                return new String(chars);
            }
        }
        return s;
    }

    /**
     * Whether {@code s} holds {@code part} at {@code offset}, ASCII letters compared without case and every other
     * character exactly.
     */
    static boolean regionMatchesIgnoreCase(CharSequence s, int offset, String part) {
        if (offset < 0 || offset > s.length() - part.length()) {
            return false;
        }
        for (int i = 0; i < part.length(); i++) {
            if (toLower(s.charAt(offset + i)) != toLower(part.charAt(i))) {
                return false;
            }
        }
        return true;
    }
}
