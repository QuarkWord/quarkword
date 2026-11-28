package org.quarkword.oembed;

import com.fasterxml.jackson.databind.JsonNode;
import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;

/**
 * PHP 8's view of the JSON values a provider answers with, as far as building the embed HTML reads them:
 * {@code empty()}, {@code is_numeric} and the {@code (string)} conversion, and PHP's {@code trim}.
 */
final class PhpJson {

    private static final MathContext PRECISION = new MathContext(14, RoundingMode.HALF_EVEN);

    private PhpJson() {}

    /** PHP's {@code empty()}: absent, null, false, 0, 0.0, {@code ""}, {@code "0"} and an empty array. */
    static boolean isEmpty(JsonNode value) {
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

    /** PHP's {@code is_numeric}: numbers, and numeric strings. */
    static boolean isNumeric(JsonNode value) {
        if (value == null) {
            return false;
        }
        if (value.isNumber()) {
            return true;
        }
        return value.isTextual() && isNumeric(value.textValue());
    }

    /**
     * PHP 8's numeric string: optional leading and trailing whitespace (space, tab, line feed, carriage return,
     * vertical tab, form feed), an optional sign, digits with an optional fraction or a fraction alone, and an optional
     * exponent; nothing else (no hexadecimal, binary or underscores).
     */
    static boolean isNumeric(String text) {
        int i = 0;
        int length = text.length();
        while (i < length && whitespace(text.charAt(i))) {
            i++;
        }
        if (i < length && (text.charAt(i) == '+' || text.charAt(i) == '-')) {
            i++;
        }
        int digits = 0;
        while (i < length && digit(text.charAt(i))) {
            i++;
            digits++;
        }
        if (i < length && text.charAt(i) == '.') {
            int afterDot = i + 1;
            int fraction = 0;
            while (afterDot + fraction < length && digit(text.charAt(afterDot + fraction))) {
                fraction++;
            }
            if (digits + fraction > 0) {
                i = afterDot + fraction;
                digits += fraction;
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
            int exponentStart = j;
            while (j < length && digit(text.charAt(j))) {
                j++;
            }
            if (j > exponentStart) {
                i = j;
            }
        }
        while (i < length && whitespace(text.charAt(i))) {
            i++;
        }
        return i == length;
    }

    /** PHP's {@code (string)}: floats with 14 significant digits, true "1", false and null "", an array "Array". */
    static String toPhpString(JsonNode value) {
        if (value == null || value.isNull()) {
            return "";
        }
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
            return doubleToString(value.doubleValue());
        }
        return "Array";
    }

    /**
     * PHP's {@code (string)} of a float (its {@code precision} setting of 14): at most 14 significant digits, in
     * exponent form ({@code 1.0E+25}, {@code 1.5E-7}) when the exponent is below -4 or at least 14.
     */
    static String doubleToString(double value) {
        if (Double.isNaN(value)) {
            return "NAN";
        }
        if (Double.isInfinite(value)) {
            return value > 0 ? "INF" : "-INF";
        }
        if (value == 0.0) {
            return (1.0 / value) < 0 ? "-0" : "0";
        }
        BigDecimal rounded = new BigDecimal(value).round(PRECISION).stripTrailingZeros();
        String digits = rounded.unscaledValue().abs().toString();
        int exponent = digits.length() - rounded.scale() - 1;
        String sign = rounded.signum() < 0 ? "-" : "";
        if (exponent < -4 || exponent >= 14) {
            String mantissa = digits.length() == 1 ? digits + ".0" : digits.charAt(0) + "." + digits.substring(1);
            return sign + mantissa + "E" + (exponent < 0 ? "-" : "+") + Math.abs(exponent);
        }
        return sign + rounded.abs().toPlainString();
    }

    /** PHP's {@code trim}: spaces, tabs, line feeds, carriage returns, NUL and vertical tabs off both ends. */
    static String trim(String text) {
        int from = 0;
        int to = text.length();
        while (from < to && trimmed(text.charAt(from))) {
            from++;
        }
        while (to > from && trimmed(text.charAt(to - 1))) {
            to--;
        }
        return text.substring(from, to);
    }

    private static boolean trimmed(char c) {
        return c == ' ' || c == '\t' || c == '\n' || c == '\r' || c == '\u0000' || c == '\u000B';
    }

    private static boolean whitespace(char c) {
        return c == ' ' || c == '\t' || c == '\n' || c == '\r' || c == 0x0B || c == '\f';
    }

    private static boolean digit(char c) {
        return c >= '0' && c <= '9';
    }
}
