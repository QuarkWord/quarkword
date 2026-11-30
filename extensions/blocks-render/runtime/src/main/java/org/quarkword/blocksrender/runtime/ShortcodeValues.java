package org.quarkword.blocksrender.runtime;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * The PHP and WordPress value rules the core shortcodes read their attributes with: PHP's integer cast of a string,
 * {@code absint}, {@code wp_parse_id_list}, {@code sanitize_html_class}, {@code tag_escape} and PHP's {@code empty}.
 * Linear scanners, ASCII only.
 */
final class ShortcodeValues {

    private static final BigInteger LONG_MIN = BigInteger.valueOf(Long.MIN_VALUE);
    private static final BigInteger LONG_MAX = BigInteger.valueOf(Long.MAX_VALUE);

    private ShortcodeValues() {}

    /**
     * PHP's {@code (int)} of a string: leading white space ({@code space, \t, \n, \r, \v, \f}), then the longest
     * numeric prefix (sign, digits, fraction, exponent). Digits alone saturate to the 64-bit range; a fraction or an
     * exponent goes through a double as in PHP (so {@code 0.99999999999999999} is 1), which is truncated toward zero
     * and saturated, an infinite one giving 0. 0 when there is no prefix.
     */
    static long intval(String text) {
        int n = text.length();
        int i = 0;
        while (i < n && isPhpSpace(text.charAt(i))) {
            i++;
        }
        boolean negative = false;
        if (i < n && (text.charAt(i) == '+' || text.charAt(i) == '-')) {
            negative = text.charAt(i) == '-';
            i++;
        }
        int intStart = i;
        while (i < n && isDigit(text.charAt(i))) {
            i++;
        }
        String whole = text.substring(intStart, i);
        String fraction = null;
        if (i < n && text.charAt(i) == '.') {
            int j = i + 1;
            while (j < n && isDigit(text.charAt(j))) {
                j++;
            }
            if (!whole.isEmpty() || j > i + 1) {
                fraction = text.substring(i + 1, j);
                i = j;
            }
        }
        if (whole.isEmpty() && (fraction == null || fraction.isEmpty())) {
            return 0;
        }
        String exponent = null;
        if (i < n && (text.charAt(i) == 'e' || text.charAt(i) == 'E')) {
            int j = i + 1;
            if (j < n && (text.charAt(j) == '+' || text.charAt(j) == '-')) {
                j++;
            }
            int expStart = j;
            while (j < n && isDigit(text.charAt(j))) {
                j++;
            }
            if (j > expStart) {
                exponent = text.substring(i + 1, j);
            }
        }
        if (fraction == null && exponent == null) {
            BigInteger value = new BigInteger(whole);
            return saturate(negative ? value.negate() : value);
        }
        // PHP reads a fraction or an exponent as a double, then casts it: infinity is 0, the rest truncate and saturate
        double value = Double.parseDouble((negative ? "-" : "") + (whole.isEmpty() ? "0" : whole) + "."
                + (fraction == null || fraction.isEmpty() ? "0" : fraction) + (exponent == null ? "" : "e" + exponent));
        return Double.isInfinite(value) || Double.isNaN(value) ? 0 : (long) value;
    }

    /** WordPress's {@code absint}: the absolute value of the integer cast; -2^63 has none and gives -1 here. */
    static long absint(String text) {
        long value = intval(text);
        return value == Long.MIN_VALUE ? -1 : Math.abs(value);
    }

    /**
     * WordPress's {@code wp_parse_id_list}: the pieces between runs of commas and PHP white space, each through
     * {@code absint}, duplicates dropped, in first-seen order. An id beyond the 64-bit range is -1 (no post has it).
     */
    static List<Long> idList(String text) {
        Set<Long> ids = new LinkedHashSet<>();
        int n = text.length();
        int i = 0;
        while (i < n) {
            while (i < n && isListSeparator(text.charAt(i))) {
                i++;
            }
            int start = i;
            while (i < n && !isListSeparator(text.charAt(i))) {
                i++;
            }
            if (i > start) {
                ids.add(absint(text.substring(start, i)));
            }
        }
        return new ArrayList<>(ids);
    }

    /**
     * WordPress's {@code sanitize_html_class} without a fallback: every percent-encoded octet ({@code %} and two hex
     * digits) removed, then every character outside {@code A-Z a-z 0-9 _ -}.
     */
    static String sanitizeHtmlClass(String text) {
        StringBuilder out = new StringBuilder(text.length());
        int n = text.length();
        int i = 0;
        while (i < n) {
            char c = text.charAt(i);
            if (c == '%' && i + 2 < n && isHex(text.charAt(i + 1)) && isHex(text.charAt(i + 2))) {
                i += 3;
                continue;
            }
            if ((c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z') || isDigit(c) || c == '_' || c == '-') {
                out.append(c);
            }
            i++;
        }
        return out.toString();
    }

    /** WordPress's {@code tag_escape}: every character outside {@code a-z A-Z 0-9 - _ :} removed, then lower case. */
    static String tagEscape(String text) {
        StringBuilder out = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c >= 'A' && c <= 'Z') {
                out.append((char) (c + ('a' - 'A')));
            } else if ((c >= 'a' && c <= 'z') || isDigit(c) || c == '-' || c == '_' || c == ':') {
                out.append(c);
            }
        }
        return out.toString();
    }

    /** PHP's {@code empty()} of a string: {@code ""} or {@code "0"}. */
    static boolean phpEmpty(String text) {
        return text == null || text.isEmpty() || text.equals("0");
    }

    private static long saturate(BigInteger value) {
        if (value.compareTo(LONG_MAX) > 0) {
            return Long.MAX_VALUE;
        }
        if (value.compareTo(LONG_MIN) < 0) {
            return Long.MIN_VALUE;
        }
        return value.longValue();
    }

    private static boolean isListSeparator(char c) {
        return c == ',' || isPcreSpace(c);
    }

    /** PCRE's {@code \s} without Unicode: space, tab, line feed, vertical tab, form feed, carriage return. */
    static boolean isPcreSpace(char c) {
        return c == ' ' || c == '\t' || c == '\n' || c == 0x0B || c == '\f' || c == '\r';
    }

    private static boolean isPhpSpace(char c) {
        return c == ' ' || c == '\t' || c == '\n' || c == '\r' || c == 0x0B || c == '\f';
    }

    private static boolean isDigit(char c) {
        return c >= '0' && c <= '9';
    }

    private static boolean isHex(char c) {
        return isDigit(c) || (c >= 'a' && c <= 'f') || (c >= 'A' && c <= 'F');
    }
}
