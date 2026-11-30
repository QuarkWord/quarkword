package org.quarkword.media.markup;

/** PHP's reading of numbers in strings, as the markup's attribute values need it. */
final class PhpNumbers {

    private PhpNumbers() {}

    /**
     * PHP 8's {@code is_numeric} of a string: optional leading and trailing white space (space, tab, line feed,
     * carriage return, vertical tab, form feed), an optional sign, digits with an optional decimal point (or a point
     * followed by digits), and an optional exponent.
     */
    static boolean isNumeric(String text) {
        int i = 0;
        int end = text.length();
        while (i < end && space(text.charAt(i))) {
            i++;
        }
        while (end > i && space(text.charAt(end - 1))) {
            end--;
        }
        if (i < end && (text.charAt(i) == '+' || text.charAt(i) == '-')) {
            i++;
        }
        int digits = 0;
        while (i < end && digit(text.charAt(i))) {
            i++;
            digits++;
        }
        if (i < end && text.charAt(i) == '.') {
            i++;
            while (i < end && digit(text.charAt(i))) {
                i++;
                digits++;
            }
        }
        if (digits == 0) {
            return false;
        }
        if (i < end && (text.charAt(i) == 'e' || text.charAt(i) == 'E')) {
            int mark = i;
            i++;
            if (i < end && (text.charAt(i) == '+' || text.charAt(i) == '-')) {
                i++;
            }
            int exponent = 0;
            while (i < end && digit(text.charAt(i))) {
                i++;
                exponent++;
            }
            if (exponent == 0) {
                i = mark;
            }
        }
        return i == end;
    }

    /**
     * PHP's {@code (int)} of a numeric string: its value truncated toward zero, saturated to the 64-bit range (an
     * infinity is 0).
     *
     * @throws IllegalArgumentException when {@code text} is not numeric
     */
    static long toInt(String text) {
        if (!isNumeric(text)) {
            throw new IllegalArgumentException("not numeric: " + text);
        }
        int from = 0;
        int to = text.length();
        while (from < to && space(text.charAt(from))) {
            from++;
        }
        while (to > from && space(text.charAt(to - 1))) {
            to--;
        }
        String number = text.substring(from, to);
        int at = number.startsWith("+") || number.startsWith("-") ? 1 : 0;
        boolean integer = at < number.length();
        for (int i = at; i < number.length() && integer; i++) {
            integer = digit(number.charAt(i));
        }
        boolean negative = number.startsWith("-");
        if (integer) {
            long value = 0;
            for (int i = at; i < number.length(); i++) {
                int d = number.charAt(i) - '0';
                if (value > (Long.MAX_VALUE - d) / 10) {
                    return negative ? Long.MIN_VALUE : Long.MAX_VALUE;
                }
                value = value * 10 + d;
            }
            return negative ? -value : value;
        }
        double value = Double.parseDouble(number);
        if (Double.isNaN(value) || Double.isInfinite(value)) {
            return 0;
        }
        return (long) value;
    }

    /** WordPress's {@code absint} of a numeric string: the absolute value of {@link #toInt}. */
    static long absInt(String text) {
        long value = toInt(text);
        return value == Long.MIN_VALUE ? Long.MAX_VALUE : Math.abs(value);
    }

    /**
     * The numeric prefix of {@code text} as PHP's string-to-number conversion reads it: leading white space, a sign,
     * digits with an optional fraction, and an exponent when digits follow it; empty when there is no digit.
     */
    static String numericPrefix(String text) {
        int n = text.length();
        int i = 0;
        while (i < n && space(text.charAt(i))) {
            i++;
        }
        int start = i;
        if (i < n && (text.charAt(i) == '+' || text.charAt(i) == '-')) {
            i++;
        }
        int digits = 0;
        while (i < n && digit(text.charAt(i))) {
            i++;
            digits++;
        }
        if (i < n && text.charAt(i) == '.') {
            int j = i + 1;
            int fraction = 0;
            while (j < n && digit(text.charAt(j))) {
                j++;
                fraction++;
            }
            if (digits > 0 || fraction > 0) {
                i = j;
                digits += fraction;
            }
        }
        if (digits == 0) {
            return "";
        }
        if (i < n && (text.charAt(i) == 'e' || text.charAt(i) == 'E')) {
            int j = i + 1;
            if (j < n && (text.charAt(j) == '+' || text.charAt(j) == '-')) {
                j++;
            }
            int exponent = j;
            while (j < n && digit(text.charAt(j))) {
                j++;
            }
            if (j > exponent) {
                i = j;
            }
        }
        return text.substring(start, i);
    }

    /**
     * PHP's {@code (int)} of any string: its numeric prefix through {@link #toInt} (digits alone saturate, a
     * fraction or an exponent goes through a double, an infinite one giving 0); 0 without a prefix.
     */
    static long intval(String text) {
        String prefix = numericPrefix(text);
        return prefix.isEmpty() ? 0 : toInt(prefix);
    }

    /**
     * The number PHP's arithmetic reads from a string: a {@link Long} for an integer within the 64-bit range, else a
     * {@link Double}, from the whole string when it is numeric and from its numeric prefix otherwise; null when it
     * has none, where PHP's arithmetic stops with a type error.
     */
    static Number arithmetic(String text) {
        String number = isNumeric(text) ? text : numericPrefix(text);
        if (number.isEmpty()) {
            return null;
        }
        int from = 0;
        int to = number.length();
        while (from < to && space(number.charAt(from))) {
            from++;
        }
        while (to > from && space(number.charAt(to - 1))) {
            to--;
        }
        number = number.substring(from, to);
        int at = number.startsWith("+") || number.startsWith("-") ? 1 : 0;
        boolean integer = at < number.length();
        for (int i = at; i < number.length() && integer; i++) {
            integer = digit(number.charAt(i));
        }
        if (integer) {
            try {
                return Long.parseLong(number.startsWith("+") ? number.substring(1) : number);
            } catch (NumberFormatException overflow) {
                return Double.parseDouble(number);
            }
        }
        return Double.parseDouble(number);
    }

    /**
     * PHP's {@code (int)} of a float on a 64-bit platform: NaN and the infinities are 0, values in range truncate
     * toward zero, others wrap modulo 2^64.
     */
    static long floatToInt(double value) {
        if (Double.isNaN(value) || Double.isInfinite(value)) {
            return 0;
        }
        if (value >= -0x1p63 && value < 0x1p63) {
            return (long) value;
        }
        double twoPow64 = 0x1p64;
        double mod = value % twoPow64;
        if (mod < 0) {
            mod += twoPow64;
        }
        if (mod >= 0x1p63) {
            mod -= twoPow64;
        }
        return (long) mod;
    }

    /** PHP 8.4's {@code round} of a float to an integer value: halves away from zero. */
    static double round(double value) {
        if (Double.isNaN(value) || Double.isInfinite(value) || value == 0.0) {
            return value;
        }
        double integral = value < 0 ? Math.ceil(value) : Math.floor(value);
        double fraction = value - integral;
        if (Math.abs(fraction) >= 0.5) {
            return integral + Math.copySign(1.0, value);
        }
        return integral;
    }

    private static boolean space(char c) {
        return c == ' ' || c == '\t' || c == '\n' || c == '\r' || c == '\u000B' || c == '\f';
    }

    private static boolean digit(char c) {
        return c >= '0' && c <= '9';
    }
}
