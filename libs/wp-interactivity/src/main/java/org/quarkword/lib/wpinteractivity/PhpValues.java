package org.quarkword.lib.wpinteractivity;

import com.fasterxml.jackson.databind.JsonNode;
import org.quarkword.lib.phpjson.PhpJson;
import org.quarkword.lib.phpjson.PhpNumbers;

/**
 * PHP's view of the values the directives read: truthiness, numbers, the string cast and byte lengths. A value is a
 * Jackson node as the store holds it: an object or array node is a PHP array, a {@link DerivedState} node or
 * {@link PhpJson#emptyObject()} a PHP object, Java's {@code null} and a null or missing node PHP's {@code null}.
 */
final class PhpValues {

    private PhpValues() {}

    /** Whether the value is PHP's {@code null}. */
    static boolean isNull(JsonNode value) {
        return value == null || value.isNull() || value.isMissingNode();
    }

    /** Whether the value is a PHP array. */
    static boolean isArray(JsonNode value) {
        return value != null && (value.isObject() || value.isArray());
    }

    /** Whether the value is a PHP object: a derived value (a closure) or the empty object. */
    static boolean isObject(JsonNode value) {
        return value != null && value.isPojo();
    }

    /** Whether the value is a PHP integer: an integral number that fits in 64 bits. */
    static boolean isInt(JsonNode value) {
        return value != null && value.isIntegralNumber() && value.canConvertToLong();
    }

    /** Whether the value is a PHP float: any other number (an integer beyond 64 bits is one in PHP). */
    static boolean isFloat(JsonNode value) {
        return value != null && value.isNumber() && !isInt(value);
    }

    /** PHP's {@code is_numeric} on a value that is not a string: integers and floats, infinities and NaN included. */
    static boolean isNumber(JsonNode value) {
        return value != null && value.isNumber();
    }

    /**
     * PHP's truthiness: {@code null}, {@code false}, {@code 0}, {@code 0.0}, {@code -0.0}, {@code ""}, {@code "0"} and
     * the empty array are false; everything else, objects and NaN included, is true.
     */
    static boolean truthy(JsonNode value) {
        if (isNull(value)) {
            return false;
        }
        if (value.isBoolean()) {
            return value.booleanValue();
        }
        if (isInt(value)) {
            return value.longValue() != 0;
        }
        if (value.isNumber()) {
            double d = value.doubleValue();
            return d != 0 || Double.isNaN(d);
        }
        if (value.isTextual()) {
            String text = value.textValue();
            return !text.isEmpty() && !text.equals("0");
        }
        if (isArray(value)) {
            return !value.isEmpty();
        }
        return true;
    }

    /**
     * PHP's {@code (string)} cast of a scalar: a string as it is, {@code true} as {@code "1"}, {@code false} and
     * {@code null} as {@code ""}, an integer in decimal, a float with 14 significant digits ({@code 1.0E+25},
     * {@code INF}).
     */
    static String string(JsonNode value) {
        if (isNull(value)) {
            return "";
        }
        if (value.isTextual()) {
            return value.textValue();
        }
        if (value.isBoolean()) {
            return value.booleanValue() ? "1" : "";
        }
        if (isInt(value)) {
            return Long.toString(value.longValue());
        }
        if (value.isNumber()) {
            return PhpNumbers.stringCast(value.doubleValue());
        }
        throw new IllegalArgumentException("not a scalar: a " + value.getNodeType() + " node");
    }

    /**
     * PHP 8's {@code $a <=> $b} for two strings (null standing for PHP's {@code null}, compared as {@code ""}): two
     * numeric strings compare by value (as integers when both are integers that fit in 64 bits, else as floats), any
     * other pair byte by byte; -1, 0 or 1.
     */
    static int compareStrings(String a, String b) {
        String x = a == null ? "" : a;
        String y = b == null ? "" : b;
        Numeric nx = Numeric.of(x);
        Numeric ny = nx == null ? null : Numeric.of(y);
        if (nx != null && ny != null) {
            if (nx.overflow != 0 && nx.overflow == ny.overflow && nx.value - ny.value == 0) {
                return compareBytes(x, y);
            }
            if (nx.isFloat || ny.isFloat) {
                if (!nx.isFloat && ny.overflow != 0) {
                    return -ny.overflow;
                }
                if (!ny.isFloat && nx.overflow != 0) {
                    return nx.overflow;
                }
                if (nx.isFloat && ny.isFloat && nx.value == ny.value && !Double.isFinite(nx.value)) {
                    return compareBytes(x, y);
                }
                return Integer.signum(Double.compare(nx.value + 0.0, ny.value + 0.0));
            }
            return Long.compare(nx.integer, ny.integer);
        }
        return compareBytes(x, y);
    }

    /** The texts compared as their UTF-8 bytes, unsigned, a prefix first; -1, 0 or 1. */
    private static int compareBytes(String a, String b) {
        byte[] x = a.getBytes(java.nio.charset.StandardCharsets.UTF_8);
        byte[] y = b.getBytes(java.nio.charset.StandardCharsets.UTF_8);
        return Integer.signum(java.util.Arrays.compareUnsigned(x, y));
    }

    /**
     * A PHP 8 numeric string: optional leading whitespace, an optional sign, digits with an optional decimal point
     * (or a point and digits), an optional exponent, optional trailing whitespace. An integer that does not fit in 64
     * bits is a float whose {@code overflow} is its sign.
     */
    private record Numeric(boolean isFloat, long integer, double value, int overflow) {

        static Numeric of(String text) {
            int n = text.length();
            int i = 0;
            while (i < n && isNumericSpace(text.charAt(i))) {
                i++;
            }
            int start = i;
            if (i < n && (text.charAt(i) == '+' || text.charAt(i) == '-')) {
                i++;
            }
            int digits = 0;
            while (i < n && isDigit(text.charAt(i))) {
                i++;
                digits++;
            }
            boolean isFloat = false;
            if (i < n && text.charAt(i) == '.') {
                isFloat = true;
                i++;
                while (i < n && isDigit(text.charAt(i))) {
                    i++;
                    digits++;
                }
            }
            if (digits == 0) {
                return null;
            }
            if (i < n && (text.charAt(i) == 'e' || text.charAt(i) == 'E')) {
                int e = i + 1;
                if (e < n && (text.charAt(e) == '+' || text.charAt(e) == '-')) {
                    e++;
                }
                if (e < n && isDigit(text.charAt(e))) {
                    isFloat = true;
                    i = e;
                    while (i < n && isDigit(text.charAt(i))) {
                        i++;
                    }
                }
            }
            int end = i;
            while (i < n && isNumericSpace(text.charAt(i))) {
                i++;
            }
            if (i != n) {
                return null;
            }
            String number = text.substring(start, end);
            double value = Double.parseDouble(number);
            if (isFloat) {
                return new Numeric(true, 0, value, 0);
            }
            try {
                return new Numeric(false, Long.parseLong(number), value, 0);
            } catch (NumberFormatException e) {
                return new Numeric(true, 0, value, number.startsWith("-") ? -1 : 1);
            }
        }

        private static boolean isDigit(char c) {
            return c >= '0' && c <= '9';
        }

        private static boolean isNumericSpace(char c) {
            return c == ' ' || c == '\t' || c == '\n' || c == '\r' || c == '\u000B' || c == '\f';
        }
    }

    /** PHP's {@code strlen}: the length of the text in UTF-8 bytes (an unpaired surrogate counts as three). */
    static int utf8Length(String text) {
        int bytes = 0;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c < 0x80) {
                bytes += 1;
            } else if (c < 0x800) {
                bytes += 2;
            } else if (Character.isHighSurrogate(c)
                    && i + 1 < text.length()
                    && Character.isLowSurrogate(text.charAt(i + 1))) {
                bytes += 4;
                i++;
            } else {
                bytes += 3;
            }
        }
        return bytes;
    }

    /** Whether the text holds an unpaired UTF-16 surrogate, which no UTF-8 text can hold. */
    static boolean hasLoneSurrogate(String text) {
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (Character.isHighSurrogate(c) && i + 1 < text.length() && Character.isLowSurrogate(text.charAt(i + 1))) {
                i++;
            } else if (Character.isSurrogate(c)) {
                return true;
            }
        }
        return false;
    }

    /** PHP's {@code trim} with its default characters: space, TAB, LF, CR, NUL and VT. */
    static String trim(String text) {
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

    private static boolean isTrimmed(char c) {
        return c == ' ' || c == '\t' || c == '\n' || c == '\r' || c == '\u0000' || c == '\u000B';
    }
}
