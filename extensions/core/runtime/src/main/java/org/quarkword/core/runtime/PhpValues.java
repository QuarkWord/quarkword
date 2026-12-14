package org.quarkword.core.runtime;

import com.fasterxml.jackson.databind.JsonNode;
import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.util.OptionalDouble;

/**
 * PHP's conversions of option and request values, where WordPress code relies on them: the leading number of a text,
 * the integer and string conversions of a JSON value.
 */
public final class PhpValues {

    /** Longest numeric prefix read; a longer number is treated as no number. */
    static final int MAX_NUMBER_TEXT = 64;

    /** PHP's {@code precision} setting, used when a float becomes a string. */
    private static final int PRECISION = 14;

    private static final double TWO_POW_63 = 0x1p63;
    private static final double TWO_POW_64 = 0x1p64;

    private PhpValues() {}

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
     * A text, number or boolean as PHP's string conversion writes it ({@code true} is "1", {@code false} is "",
     * {@code 5.0} is "5", floats with PHP's default precision of 14 digits); null for other values.
     */
    static String stringOf(JsonNode value) {
        if (value.isTextual()) {
            return value.textValue();
        }
        if (value.isBoolean()) {
            return value.booleanValue() ? "1" : "";
        }
        if (value.isIntegralNumber() && value.canConvertToLong()) {
            return Long.toString(value.longValue());
        }
        if (value.isNumber()) {
            return floatString(value.doubleValue());
        }
        return null;
    }

    /** A float as PHP 8 writes it with {@code precision} 14 ({@code %.14G}, ".0" added to a bare exponent mantissa). */
    public static String floatString(double value) {
        if (Double.isNaN(value)) {
            return "NAN";
        }
        if (Double.isInfinite(value)) {
            return value > 0 ? "INF" : "-INF";
        }
        if (value == 0) {
            return 1 / value < 0 ? "-0" : "0";
        }
        BigDecimal rounded = new BigDecimal(value).round(new MathContext(PRECISION, RoundingMode.HALF_EVEN));
        int exponent = rounded.precision() - rounded.scale() - 1;
        if (exponent < -4 || exponent >= PRECISION) {
            BigDecimal mantissa = rounded.movePointLeft(exponent).stripTrailingZeros();
            String digits = mantissa.toPlainString();
            if (!digits.contains(".")) {
                digits += ".0";
            }
            return digits + "E" + (exponent < 0 ? "-" : "+") + Math.abs(exponent);
        }
        return rounded.stripTrailingZeros().toPlainString();
    }

    /**
     * PHP's {@code (int)}: an integer as it is; a float truncated, 0 when not finite and taken modulo 2^64 beyond the
     * range; a string by its leading numeric part, saturating at the range's ends (a non-finite value gives 0); true
     * 1; null 0; an array 0 when empty, else 1.
     */
    public static long toLong(JsonNode value) {
        if (value == null || value.isNull()) {
            return 0;
        }
        if (value.isIntegralNumber() && value.canConvertToLong()) {
            return value.longValue();
        }
        if (value.isNumber()) {
            return doubleToLong(value.doubleValue());
        }
        if (value.isBoolean()) {
            return value.booleanValue() ? 1 : 0;
        }
        if (value.isTextual()) {
            return stringToLong(value.textValue());
        }
        return value.isEmpty() ? 0 : 1;
    }

    /** PHP's conversion of a float to an integer: 0 when not finite, truncated in range, else modulo 2^64. */
    public static long doubleToLong(double value) {
        if (!Double.isFinite(value)) {
            return 0;
        }
        if (value >= -TWO_POW_63 && value < TWO_POW_63) {
            return (long) value;
        }
        double mod = value % TWO_POW_64;
        if (mod < 0) {
            mod += TWO_POW_64;
        }
        if (mod >= TWO_POW_63) {
            mod -= TWO_POW_64;
        }
        return (long) mod;
    }

    /** PHP's {@code (string)}: floats with 14 significant digits, true "1", false and null "", an array "Array". */
    public static String toPhpString(JsonNode value) {
        if (value == null || value.isNull()) {
            return "";
        }
        String text = stringOf(value);
        return text == null ? "Array" : text;
    }

    /**
     * PHP 8's integer conversion of a numeric string: the leading numeric part after whitespace; an integral one
     * beyond the range is read as a float, as is a fractional or exponent one, which saturates at the range's ends and
     * gives 0 when not finite (more than 308 digits).
     */
    private static long stringToLong(String text) {
        int length = text.length();
        int i = 0;
        while (i < length && isPhpWhitespace(text.charAt(i))) {
            i++;
        }
        int start = i;
        if (i < length && (text.charAt(i) == '+' || text.charAt(i) == '-')) {
            i++;
        }
        int digits = 0;
        while (i < length && isDigit(text.charAt(i))) {
            i++;
            digits++;
        }
        boolean integral = true;
        if (i < length && text.charAt(i) == '.') {
            int afterPoint = i + 1;
            int fraction = 0;
            while (afterPoint + fraction < length && isDigit(text.charAt(afterPoint + fraction))) {
                fraction++;
            }
            if (digits + fraction > 0) {
                i = afterPoint + fraction;
                digits += fraction;
                integral = false;
            }
        }
        if (digits == 0) {
            return 0;
        }
        if (i < length && (text.charAt(i) == 'e' || text.charAt(i) == 'E')) {
            int j = i + 1;
            if (j < length && (text.charAt(j) == '+' || text.charAt(j) == '-')) {
                j++;
            }
            int exponentStart = j;
            while (j < length && isDigit(text.charAt(j))) {
                j++;
            }
            if (j > exponentStart) {
                i = j;
                integral = false;
            }
        }
        String number = text.substring(start, i);
        if (integral) {
            try {
                return Long.parseLong(number.charAt(0) == '+' ? number.substring(1) : number);
            } catch (NumberFormatException overflow) {
                // PHP reads an integer beyond the range as a float: past the largest float it is infinite, so 0
                if (!Double.isFinite(Double.parseDouble(number))) {
                    return 0;
                }
                return number.charAt(0) == '-' ? Long.MIN_VALUE : Long.MAX_VALUE;
            }
        }
        double parsed = Double.parseDouble(number);
        if (!Double.isFinite(parsed)) {
            return 0;
        }
        if (parsed >= TWO_POW_63) {
            return Long.MAX_VALUE;
        }
        if (parsed < -TWO_POW_63) {
            return Long.MIN_VALUE;
        }
        return (long) parsed;
    }

    /**
     * PHP's {@code empty()} of a value: null, false, 0, 0.0, {@code ""}, {@code "0"} and an empty array (a JSON array
     * or object).
     */
    public static boolean isEmpty(JsonNode value) {
        if (value == null || value.isNull() || value.isMissingNode()) {
            return true;
        }
        if (value.isBoolean()) {
            return !value.booleanValue();
        }
        if (value.isNumber()) {
            return value.isIntegralNumber() ? value.bigIntegerValue().signum() == 0 : value.doubleValue() == 0.0;
        }
        if (value.isTextual()) {
            return value.textValue().isEmpty() || value.textValue().equals("0");
        }
        return value.isContainerNode() && value.isEmpty();
    }

    /**
     * PHP 8's numeric string ({@code is_numeric} of a string): optional leading and trailing whitespace (space, tab,
     * line feed, carriage return, vertical tab, form feed), an optional sign, digits with an optional fraction or a
     * fraction alone, and an optional exponent; nothing else (no hexadecimal, binary or underscores).
     */
    public static boolean isNumeric(String text) {
        int length = text.length();
        int i = 0;
        while (i < length && isPhpWhitespace(text.charAt(i))) {
            i++;
        }
        if (i < length && (text.charAt(i) == '+' || text.charAt(i) == '-')) {
            i++;
        }
        int digits = 0;
        while (i < length && isDigit(text.charAt(i))) {
            i++;
            digits++;
        }
        if (i < length && text.charAt(i) == '.') {
            i++;
            while (i < length && isDigit(text.charAt(i))) {
                i++;
                digits++;
            }
        }
        if (digits == 0) {
            return false;
        }
        if (i < length && (text.charAt(i) == 'e' || text.charAt(i) == 'E')) {
            int j = i + 1;
            if (j < length && (text.charAt(j) == '+' || text.charAt(j) == '-')) {
                j++;
            }
            int exponent = j;
            while (j < length && isDigit(text.charAt(j))) {
                j++;
            }
            if (j == exponent) {
                return false;
            }
            i = j;
        }
        while (i < length && isPhpWhitespace(text.charAt(i))) {
            i++;
        }
        return i == length;
    }

    static boolean isPhpWhitespace(char c) {
        return c == ' ' || c == '\t' || c == '\n' || c == '\r' || c == '\u000B' || c == '\f';
    }

    private static boolean isDigit(char c) {
        return c >= '0' && c <= '9';
    }

    /**
     * PHP's {@code addslashes}, as {@code wp_magic_quotes} applies it to {@code $_GET}: a backslash before every
     * {@code '}, {@code "} and backslash, and a NUL written {@code \0}.
     */
    public static String addslashes(String text) {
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
     * PHP's {@code stripslashes}: a backslash goes and the character after it stays, {@code \0} is a NUL, and a
     * backslash at the end goes.
     */
    public static String stripslashes(String text) {
        int first = text.indexOf('\\');
        if (first < 0) {
            return text;
        }
        StringBuilder out = new StringBuilder(text.length()).append(text, 0, first);
        for (int i = first; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c != '\\') {
                out.append(c);
            } else if (i + 1 < text.length()) {
                char next = text.charAt(++i);
                out.append(next == '0' ? '\u0000' : next);
            }
        }
        return out.toString();
    }

    /** {@code text} without its carriage returns and line feeds, as {@code WP_Query} drops them from a search. */
    public static String withoutLineBreaks(String text) {
        if (text.indexOf('\r') < 0 && text.indexOf('\n') < 0) {
            return text;
        }
        StringBuilder out = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c != '\r' && c != '\n') {
                out.append(c);
            }
        }
        return out.toString();
    }
}
