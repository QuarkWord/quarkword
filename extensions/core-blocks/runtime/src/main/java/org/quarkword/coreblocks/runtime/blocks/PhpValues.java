package org.quarkword.coreblocks.runtime.blocks;

import com.fasterxml.jackson.databind.JsonNode;

/** PHP's reading of saved block attribute values, where the core renderers rely on it. */
public final class PhpValues {

    private PhpValues() {}

    /**
     * PHP's truthiness of a decoded JSON value: false for absent, null, false, 0, 0.0, {@code ""}, {@code "0"} and an
     * empty array or object; true otherwise ({@code "false"}, {@code "0.0"} and {@code " "} among them).
     */
    public static boolean truthy(JsonNode value) {
        return !org.quarkword.core.runtime.PhpValues.isEmpty(value);
    }

    /**
     * PHP's {@code is_int} of a decoded JSON value: an integer that fits in 64 bits ({@code json_decode} gives a float
     * for a larger one, and for {@code 1.0} and {@code 1e2}).
     */
    public static boolean isInt(JsonNode value) {
        return value != null && value.isIntegralNumber() && value.canConvertToLong();
    }

    /**
     * The post or attachment id a saved or context value names: an integer above 0, or a text of 1 to 18 ASCII digits
     * whose value is above 0 ({@code "7"}, {@code "07"}); 0 for anything else (absent, null, negative, a fraction, a
     * text with a sign, white space or other characters, a boolean, a list or an object).
     */
    public static long positiveId(JsonNode value) {
        if (value == null) {
            return 0;
        }
        if (isInt(value)) {
            return Math.max(value.longValue(), 0);
        }
        if (!value.isTextual()
                || value.textValue().isEmpty()
                || value.textValue().length() > 18) {
            return 0;
        }
        String text = value.textValue();
        for (int i = 0; i < text.length(); i++) {
            if (!isDigit(text.charAt(i))) {
                return 0;
            }
        }
        return Long.parseLong(text);
    }

    /**
     * PHP's {@code (int)} of a decoded JSON value: an integer as it is; a float truncated, taken modulo 2^64 beyond the
     * range and 0 when not finite; a numeric text by its leading number, saturating at the range's ends (0 when
     * infinite); true 1; null, false and an empty list or object 0, any other list or object 1.
     */
    public static long toLong(JsonNode value) {
        return org.quarkword.core.runtime.PhpValues.toLong(value);
    }

    /**
     * The integer PHP makes of {@code key} as an array key, or null when it stays a text: an optional minus sign and
     * decimal digits without a leading zero ({@code "0"} alone is one, {@code "-0"} is not), within the 64-bit range.
     */
    public static Long integerKey(String key) {
        int n = key.length();
        boolean negative = n > 0 && key.charAt(0) == '-';
        int first = negative ? 1 : 0;
        if (n == first || n > 20) {
            return null;
        }
        if (key.charAt(first) == '0') {
            return n == 1 ? 0L : null;
        }
        long accumulated = 0; // kept negative so that Long.MIN_VALUE fits
        for (int i = first; i < n; i++) {
            int digit = key.charAt(i) - '0';
            if (digit < 0 || digit > 9 || accumulated < (Long.MIN_VALUE + digit) / 10) {
                return null;
            }
            accumulated = accumulated * 10 - digit;
        }
        if (!negative && accumulated == Long.MIN_VALUE) {
            return null;
        }
        return negative ? accumulated : -accumulated;
    }

    /**
     * PHP's {@code (string)} of a decoded JSON scalar: a text as it is, an integer in decimal, a float with
     * {@link #floatString}, {@code true} "1", {@code false} and null "". Null for an array or object, which PHP cannot
     * use as a string.
     */
    public static String scalarString(JsonNode value) {
        if (value == null || value.isContainerNode()) {
            return null;
        }
        return org.quarkword.core.runtime.PhpValues.toPhpString(value);
    }

    /**
     * PHP's {@code (string)} of a decoded JSON value: {@link #scalarString} for a scalar, {@code ""} for a missing
     * value, and {@code "Array"} for a list or an object (where PHP warns about the conversion).
     */
    public static String phpString(JsonNode value) {
        return org.quarkword.core.runtime.PhpValues.toPhpString(value);
    }

    /** PHP's {@code is_numeric} of a decoded JSON value: a number, or a numeric text. */
    public static boolean isNumeric(JsonNode value) {
        return value != null
                && (value.isNumber()
                        || (value.isTextual() && org.quarkword.core.runtime.PhpValues.isNumeric(value.textValue())));
    }

    /**
     * PHP's {@code (float)} of a string: its leading number after white space (space, tab, line feed, carriage
     * return, vertical tab, form feed), an optional sign, digits with an optional fraction and an optional exponent;
     * 0 when it starts with none. A number too large for a double is infinite, as in PHP.
     */
    public static double toDouble(String text) {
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
        if (i < length && text.charAt(i) == '.') {
            int afterPoint = i + 1;
            int fraction = 0;
            while (afterPoint < length && isDigit(text.charAt(afterPoint))) {
                afterPoint++;
                fraction++;
            }
            if (digits + fraction > 0) {
                i = afterPoint;
                digits += fraction;
            }
        }
        if (digits == 0) {
            return 0;
        }
        if (i < length && (text.charAt(i) == 'e' || text.charAt(i) == 'E')) {
            int exponent = i + 1;
            if (exponent < length && (text.charAt(exponent) == '+' || text.charAt(exponent) == '-')) {
                exponent++;
            }
            int exponentDigits = exponent;
            while (exponent < length && isDigit(text.charAt(exponent))) {
                exponent++;
            }
            if (exponent > exponentDigits) {
                i = exponent;
            }
        }
        String number = text.substring(start, i);
        return Double.parseDouble(number);
    }

    /** PHP's {@code trim} without a character list: space, tab, line feed, carriage return, NUL and vertical tab. */
    public static String trim(String text) {
        int start = 0;
        int end = text.length();
        while (start < end && isTrimmed(text.charAt(start))) {
            start++;
        }
        while (end > start && isTrimmed(text.charAt(end - 1))) {
            end--;
        }
        return text.substring(start, end);
    }

    /**
     * WordPress's {@code sanitize_html_class} without a fallback: every percent-encoded octet ({@code %} and two hex
     * digits) removed, then every character outside {@code A-Z a-z 0-9 _ -}.
     */
    public static String sanitizeHtmlClass(String text) {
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

    private static boolean isHex(char c) {
        return isDigit(c) || (c >= 'a' && c <= 'f') || (c >= 'A' && c <= 'F');
    }

    private static boolean isTrimmed(char c) {
        return c == ' ' || c == '\t' || c == '\n' || c == '\r' || c == '\u0000' || c == '\u000B';
    }

    private static boolean isPhpWhitespace(char c) {
        return c == ' ' || c == '\t' || c == '\n' || c == '\r' || c == '\u000B' || c == '\f';
    }

    private static boolean isDigit(char c) {
        return c >= '0' && c <= '9';
    }

    /** PHP 8's {@code (string)} of a float, with the default {@code precision} of 14 digits: {@code 1.5}, {@code 2}, {@code 1.0E+25}. */
    public static String floatString(double value) {
        return org.quarkword.core.runtime.PhpValues.floatString(value);
    }
}
