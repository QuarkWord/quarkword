package org.quarkword.lib.wphtml;

/**
 * PHP's rule for array keys: a string that is a canonical decimal integer within the 64-bit range becomes an int key
 * and never equals any string in a strict comparison. WordPress keeps its queued class names as array keys, so such a
 * name behaves differently from every class name written in the document.
 */
final class PhpKeys {

    private static final String LONG_MAX = "9223372036854775807";
    private static final String LONG_MIN_MAGNITUDE = "9223372036854775808";

    private PhpKeys() {}

    /**
     * Whether PHP turns {@code key} into an integer array key: {@code "0"}, or an optional {@code -} followed by digits
     * without a leading zero, within the signed 64-bit range. {@code "-0"}, {@code "007"}, {@code "+1"},
     * {@code "1e3"} and {@code "9223372036854775808"} stay strings.
     */
    static boolean isInteger(String key) {
        int n = key.length();
        int i = 0;
        boolean negative = n > 0 && key.charAt(0) == '-';
        if (negative) {
            i = 1;
        }
        if (i == n) {
            return false;
        }
        if (key.charAt(i) == '0') {
            return n == 1;
        }
        for (int j = i; j < n; j++) {
            char c = key.charAt(j);
            if (c < '0' || c > '9') {
                return false;
            }
        }
        int digits = n - i;
        String limit = negative ? LONG_MIN_MAGNITUDE : LONG_MAX;
        if (digits != limit.length()) {
            return digits < limit.length();
        }
        return key.substring(i).compareTo(limit) <= 0;
    }
}
