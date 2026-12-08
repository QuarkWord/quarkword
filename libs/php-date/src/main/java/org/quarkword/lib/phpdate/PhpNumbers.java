package org.quarkword.lib.phpdate;

import java.util.OptionalDouble;

/** PHP's numeric conversions where WordPress's date functions rely on them. */
final class PhpNumbers {

    /** Longest numeric prefix read; a longer number is treated as no number. */
    static final int MAX_NUMBER_TEXT = 64;

    private static final double LONG_RANGE = 9.223372036854775808E18;
    private static final double TWO_POW_64 = 1.8446744073709551616E19;

    private PhpNumbers() {}

    /**
     * The leading number of {@code text} as PHP's {@code (float)} cast reads it: optional whitespace (space, tab, line
     * feed, carriage return, vertical tab, form feed), an optional sign, digits with an optional fraction (at least one
     * digit), an optional exponent; the rest is ignored. Empty when the text starts with no number (PHP then gives 0)
     * or the number is longer than {@value #MAX_NUMBER_TEXT} characters.
     */
    static OptionalDouble leadingFloat(String text) {
        int length = text.length();
        int i = 0;
        while (i < length && isPhpWhitespace(text.charAt(i))) {
            i++;
        }
        int start = i;
        // room for one character past the bound plus an exponent's "e" and sign that are not followed by a digit
        int limit = Math.min(length, start + MAX_NUMBER_TEXT + 3);
        if (i < limit && (text.charAt(i) == '+' || text.charAt(i) == '-')) {
            i++;
        }
        int digits = 0;
        while (i < limit && isDigit(text.charAt(i))) {
            i++;
            digits++;
        }
        if (i < limit && text.charAt(i) == '.') {
            int afterPoint = i + 1;
            int fraction = 0;
            while (afterPoint < limit && isDigit(text.charAt(afterPoint))) {
                afterPoint++;
                fraction++;
            }
            if (digits + fraction > 0) {
                i = afterPoint;
                digits += fraction;
            }
        }
        if (digits == 0) {
            return OptionalDouble.empty();
        }
        if (i < limit && (text.charAt(i) == 'e' || text.charAt(i) == 'E')) {
            int exponent = i + 1;
            if (exponent < limit && (text.charAt(exponent) == '+' || text.charAt(exponent) == '-')) {
                exponent++;
            }
            int exponentDigits = 0;
            while (exponent < limit && isDigit(text.charAt(exponent))) {
                exponent++;
                exponentDigits++;
            }
            if (exponentDigits > 0) {
                i = exponent;
            }
        }
        if (i - start > MAX_NUMBER_TEXT) {
            return OptionalDouble.empty();
        }
        return OptionalDouble.of(Double.parseDouble(text.substring(start, i)));
    }

    /**
     * PHP 8.4's {@code (int)} cast of a float on a 64-bit build: truncated toward zero; out of range, taken modulo
     * 2<sup>64</sup> into the signed range; 0 for infinities and NaN.
     */
    static long intCast(double value) {
        if (Double.isNaN(value) || Double.isInfinite(value)) {
            return 0;
        }
        if (value >= -LONG_RANGE && value < LONG_RANGE) {
            return (long) value;
        }
        double modulo = value % TWO_POW_64;
        if (modulo < 0) {
            if (modulo == -LONG_RANGE) {
                return Long.MIN_VALUE;
            }
            modulo += TWO_POW_64;
        }
        if (modulo >= LONG_RANGE) {
            modulo -= TWO_POW_64;
        }
        return (long) modulo;
    }

    static boolean isPhpWhitespace(char c) {
        return c == ' ' || c == '\t' || c == '\n' || c == '\r' || c == '\u000B' || c == '\f';
    }

    static boolean isDigit(char c) {
        return c >= '0' && c <= '9';
    }
}
