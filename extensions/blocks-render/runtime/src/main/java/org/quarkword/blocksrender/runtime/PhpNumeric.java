package org.quarkword.blocksrender.runtime;

/**
 * PHP's numeric strings: optional white space ({@code space, \t, \n, \r, \v, \f}) around an optional sign, digits with
 * an optional fraction (or a fraction alone) and an optional exponent. Nothing else ({@code 0x1A}, {@code inf},
 * {@code 1_000}, the empty string) is numeric. Public for the block supports, which read sizes the way PHP does;
 * no compatibility promise.
 */
public final class PhpNumeric {

    private PhpNumeric() {}

    public static boolean isNumeric(String text) {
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

    /**
     * Whether a map key is one PHP stores as an integer key: {@code 0} or an optional minus and digits without a
     * leading zero, within the signed 64-bit range. {@code "01"}, {@code "-0"}, {@code " 1"}, {@code "1.0"} and
     * {@code "9223372036854775808"} stay string keys.
     */
    static boolean isIntegerKey(String key) {
        int n = key.length();
        int i = 0;
        if (n > 0 && key.charAt(0) == '-') {
            i = 1;
        }
        if (i == n) {
            return false;
        }
        if (key.charAt(i) == '0') {
            return n == 1;
        }
        for (int j = i; j < n; j++) {
            if (!isDigit(key.charAt(j))) {
                return false;
            }
        }
        int digits = n - i;
        if (digits < 19) {
            return true;
        }
        if (digits > 19) {
            return false;
        }
        String limit = i == 1 ? "9223372036854775808" : "9223372036854775807";
        return key.substring(i).compareTo(limit) <= 0;
    }

    /**
     * Whether the string is an integer in PHP's canonical form, white space allowed around it: an optional sign and
     * digits only, of any length ({@code rest_is_integer} accepts these without converting them to a float).
     */
    static boolean isCanonicalInteger(String text) {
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
        while (i < n && isSpace(text.charAt(i))) {
            i++;
        }
        return digits > 0 && i == n;
    }

    static boolean isDigit(char c) {
        return c >= '0' && c <= '9';
    }

    static boolean isSpace(char c) {
        return c == ' ' || c == '\t' || c == '\n' || c == '\r' || c == 0x0B || c == '\f';
    }
}
