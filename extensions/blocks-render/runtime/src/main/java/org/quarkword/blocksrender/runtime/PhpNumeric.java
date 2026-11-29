package org.quarkword.blocksrender.runtime;

/**
 * PHP's numeric strings: optional white space ({@code space, \t, \n, \r, \v, \f}) around an optional sign, digits with
 * an optional fraction (or a fraction alone) and an optional exponent. Nothing else ({@code 0x1A}, {@code inf},
 * {@code 1_000}, the empty string) is numeric.
 */
final class PhpNumeric {

    private PhpNumeric() {}

    static boolean isNumeric(String text) {
        return numberEnd(text) >= 0;
    }

    /** The value of a numeric string; call only when {@link #isNumeric} holds. */
    static double toDouble(String text) {
        int start = 0;
        while (start < text.length() && isSpace(text.charAt(start))) {
            start++;
        }
        int end = text.length();
        while (end > start && isSpace(text.charAt(end - 1))) {
            end--;
        }
        return Double.parseDouble(text.substring(start, end));
    }

    /** The length of the string when it is numeric, else -1. */
    private static int numberEnd(String text) {
        int i = 0;
        int n = text.length();
        while (i < n && isSpace(text.charAt(i))) {
            i++;
        }
        if (i < n && (text.charAt(i) == '+' || text.charAt(i) == '-')) {
            i++;
        }
        int digits = 0;
        while (i < n && isDigit(text.charAt(i))) {
            i++;
            digits++;
        }
        int fraction = 0;
        if (i < n && text.charAt(i) == '.') {
            i++;
            while (i < n && isDigit(text.charAt(i))) {
                i++;
                fraction++;
            }
        }
        if (digits == 0 && fraction == 0) {
            return -1;
        }
        if (i < n && (text.charAt(i) == 'e' || text.charAt(i) == 'E')) {
            int save = i;
            i++;
            if (i < n && (text.charAt(i) == '+' || text.charAt(i) == '-')) {
                i++;
            }
            int exponent = 0;
            while (i < n && isDigit(text.charAt(i))) {
                i++;
                exponent++;
            }
            if (exponent == 0) {
                i = save;
                return -1;
            }
        }
        while (i < n && isSpace(text.charAt(i))) {
            i++;
        }
        return i == n ? n : -1;
    }

    static boolean isDigit(char c) {
        return c >= '0' && c <= '9';
    }

    static boolean isSpace(char c) {
        return c == ' ' || c == '\t' || c == '\n' || c == '\r' || c == 0x0B || c == '\f';
    }
}
