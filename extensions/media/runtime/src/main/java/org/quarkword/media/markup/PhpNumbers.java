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

    private static boolean space(char c) {
        return c == ' ' || c == '\t' || c == '\n' || c == '\r' || c == '\u000B' || c == '\f';
    }

    private static boolean digit(char c) {
        return c >= '0' && c <= '9';
    }
}
