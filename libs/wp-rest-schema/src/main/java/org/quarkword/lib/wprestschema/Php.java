package org.quarkword.lib.wprestschema;

import com.fasterxml.jackson.databind.JsonNode;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import org.quarkword.lib.phpserialize.PhpFloat;
import org.quarkword.lib.phpserialize.PhpSerialize;

/**
 * PHP's conversions and comparisons of a JSON-decoded value, as WordPress's validator meets them: a JSON object is a
 * PHP array, a JSON integer beyond 64 bits a float.
 */
final class Php {

    private Php() {}

    /** A JSON integer that PHP decodes as an integer: one that fits 64 bits (beyond, PHP decodes a float). */
    static boolean isInt(JsonNode value) {
        return value.isIntegralNumber() && value.canConvertToLong();
    }

    /** A PHP array: a JSON list or object. */
    static boolean isArray(JsonNode value) {
        return value.isContainerNode();
    }

    /** PHP's {@code isset} on an array key: present and not null. */
    static boolean isSet(JsonNode map, String key) {
        JsonNode node = map.get(key);
        return node != null && !node.isNull();
    }

    /** PHP's {@code ! empty()} of a value; a missing one is empty. */
    static boolean isTruthy(JsonNode node) {
        if (node == null || node.isNull()) {
            return false;
        }
        if (node.isBoolean()) {
            return node.booleanValue();
        }
        if (node.isNumber()) {
            return node.doubleValue() != 0;
        }
        if (node.isTextual()) {
            String text = node.textValue();
            return !text.isEmpty() && !text.equals("0");
        }
        return !node.isEmpty();
    }

    /**
     * PHP's string cast of a scalar: booleans {@code 1} / {@code ""}, integers as digits, floats as PHP prints them,
     * null the empty string; an array gives {@code Array}.
     */
    static String text(JsonNode value) {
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
            return PhpFloat.castToString(value.doubleValue());
        }
        if (value.isContainerNode()) {
            return "Array";
        }
        return "";
    }

    /** WordPress's {@code %l} list in English: {@code a}; {@code a and b}; {@code a, b, and c}. */
    static String list(List<String> items) {
        int size = items.size();
        if (size == 0) {
            return "";
        }
        if (size == 1) {
            return items.get(0);
        }
        if (size == 2) {
            return items.get(0) + " and " + items.get(1);
        }
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < size - 1; i++) {
            text.append(items.get(i)).append(", ");
        }
        return text.append("and ").append(items.get(size - 1)).toString();
    }

    // --- numbers ---------------------------------------------------------------------------------------------------

    /**
     * The value as PHP passes it to a {@code float} parameter of a built-in function (in WordPress's non-strict
     * files): a number, a numeric string, a boolean, null as 0; null when PHP throws a type error (an array, a string
     * that is not numeric, even one with a numeric start).
     */
    static Double toFloatParameter(JsonNode value) {
        if (value.isNumber()) {
            return value.doubleValue();
        }
        if (value.isBoolean()) {
            return value.booleanValue() ? 1.0 : 0.0;
        }
        if (value.isNull()) {
            return 0.0;
        }
        if (value.isTextual() && PhpNumeric.isNumeric(value.textValue())) {
            return PhpNumeric.toDouble(value.textValue());
        }
        return null;
    }

    /** PHP's {@code (float)} cast: a string's numeric start (0 without one), 0 or 1 for an empty or other array. */
    static double floatCast(JsonNode value) {
        if (value.isContainerNode()) {
            return value.isEmpty() ? 0 : 1;
        }
        if (value.isTextual()) {
            Double d = leadingNumber(value.textValue());
            return d == null ? 0 : d;
        }
        Double d = toFloatParameter(value);
        return d == null ? 0 : d;
    }

    /** The value of the longest numeric start of {@code text} (white space before it allowed), or null when none. */
    static Double leadingNumber(String text) {
        int n = text.length();
        int i = 0;
        while (i < n && PhpNumeric.isSpace(text.charAt(i))) {
            i++;
        }
        int start = i;
        if (i < n && (text.charAt(i) == '+' || text.charAt(i) == '-')) {
            i++;
        }
        int digits = 0;
        while (i < n && PhpNumeric.isDigit(text.charAt(i))) {
            i++;
            digits++;
        }
        if (i < n && text.charAt(i) == '.') {
            int j = i + 1;
            int fraction = 0;
            while (j < n && PhpNumeric.isDigit(text.charAt(j))) {
                j++;
                fraction++;
            }
            if (digits > 0 || fraction > 0) {
                i = j;
                digits += fraction;
            }
        }
        if (digits == 0) {
            return null;
        }
        if (i < n && (text.charAt(i) == 'e' || text.charAt(i) == 'E')) {
            int j = i + 1;
            if (j < n && (text.charAt(j) == '+' || text.charAt(j) == '-')) {
                j++;
            }
            int exponentStart = j;
            while (j < n && PhpNumeric.isDigit(text.charAt(j))) {
                j++;
            }
            if (j > exponentStart) {
                i = j;
            }
        }
        return Double.parseDouble(text.substring(start, i));
    }

    /**
     * PHP 8's {@code (int)} cast: an integer string saturates at the 64-bit limits, a float is truncated and wrapped
     * modulo 2<sup>64</sup> when out of range, infinity and NAN are 0; a string's leading number counts, an array is 1
     * when not empty.
     */
    static long intCast(JsonNode value) {
        if (value.isBoolean()) {
            return value.booleanValue() ? 1 : 0;
        }
        if (isInt(value)) {
            return value.longValue();
        }
        if (value.isNumber()) {
            return floatToInt(value.doubleValue());
        }
        if (value.isTextual()) {
            return stringToInt(value.textValue());
        }
        if (value.isContainerNode()) {
            return value.isEmpty() ? 0 : 1;
        }
        return 0;
    }

    static long floatToInt(double d) {
        if (Double.isNaN(d) || Double.isInfinite(d)) {
            return 0;
        }
        if (d >= Long.MIN_VALUE && d < 0x1p63) {
            return (long) d;
        }
        return new BigDecimal(d).toBigInteger().longValue();
    }

    /** PHP's {@code (int)} of a string: its leading integer (saturated), or its leading float truncated. */
    private static long stringToInt(String text) {
        int i = 0;
        int n = text.length();
        while (i < n && PhpNumeric.isSpace(text.charAt(i))) {
            i++;
        }
        int start = i;
        if (i < n && (text.charAt(i) == '+' || text.charAt(i) == '-')) {
            i++;
        }
        int digitsStart = i;
        while (i < n && PhpNumeric.isDigit(text.charAt(i))) {
            i++;
        }
        int integerEnd = i;
        int fraction = 0;
        if (i < n && text.charAt(i) == '.') {
            int j = i + 1;
            while (j < n && PhpNumeric.isDigit(text.charAt(j))) {
                j++;
            }
            fraction = j - i - 1;
            if (integerEnd > digitsStart || fraction > 0) {
                i = j;
            }
        }
        if (integerEnd == digitsStart && fraction == 0) {
            return 0;
        }
        boolean floatLike = i > integerEnd;
        if (i < n && (text.charAt(i) == 'e' || text.charAt(i) == 'E')) {
            int j = i + 1;
            if (j < n && (text.charAt(j) == '+' || text.charAt(j) == '-')) {
                j++;
            }
            int exponentStart = j;
            while (j < n && PhpNumeric.isDigit(text.charAt(j))) {
                j++;
            }
            if (j > exponentStart) {
                i = j;
                floatLike = true;
            }
        }
        if (floatLike) {
            double d = Double.parseDouble(text.substring(start, i));
            if (Double.isInfinite(d)) {
                return 0;
            }
            if (d >= 0x1p63) {
                return Long.MAX_VALUE;
            }
            if (d < -0x1p63) {
                return Long.MIN_VALUE;
            }
            return (long) d;
        }
        return saturated(text.substring(start, integerEnd));
    }

    /**
     * {@code number_format_i18n} without a locale: the number rounded half away from zero to an integer, with
     * {@code ,} between thousands.
     */
    static String numberFormat(double number) {
        if (Double.isNaN(number)) {
            return "nan";
        }
        if (Double.isInfinite(number)) {
            return number > 0 ? "inf" : "-inf";
        }
        BigInteger whole =
                new BigDecimal(number).setScale(0, RoundingMode.HALF_UP).toBigInteger();
        String digits = whole.abs().toString();
        StringBuilder out = new StringBuilder();
        if (whole.signum() < 0) {
            out.append('-');
        }
        int lead = digits.length() % 3;
        if (lead == 0) {
            lead = 3;
        }
        out.append(digits, 0, lead);
        for (int i = lead; i < digits.length(); i += 3) {
            out.append(',').append(digits, i, i + 3);
        }
        return out.toString();
    }

    // --- comparison ------------------------------------------------------------------------------------------------

    /**
     * PHP 8's loose comparison {@code a <=> b} of a number, a numeric string or a count ({@code a}) with a schema
     * keyword's value ({@code b}): a boolean or null side compares both as booleans, an array is greater than
     * anything else, a string that is not numeric compares as a string with the other side's string form, and
     * numbers by value.
     */
    static int compare(JsonNode a, JsonNode b) {
        if (b.isBoolean() || b.isNull() || a.isBoolean() || a.isNull()) {
            return Boolean.compare(isTruthy(a), isTruthy(b));
        }
        if (b.isContainerNode()) {
            return a.isContainerNode() ? 0 : -1;
        }
        boolean aNumeric = a.isNumber() || PhpNumeric.isNumeric(a.textValue());
        boolean bNumeric = b.isNumber() || PhpNumeric.isNumeric(b.textValue());
        if (aNumeric && bNumeric) {
            if (isInt(a) && isInt(b)) {
                return Long.compare(a.longValue(), b.longValue());
            }
            if (isInt(a) && b.isTextual() && fitsLong(b.textValue())) {
                return Long.compare(a.longValue(), Long.parseLong(trimmed(b.textValue())));
            }
            double x = number(a);
            double y = number(b);
            if (x == y && a.isTextual() && b.isTextual() && (Double.isInfinite(x) || (overflows(a) && overflows(b)))) {
                // two numeric strings beyond what PHP holds exactly, read as the same float: compared as strings
                int order = a.textValue().compareTo(b.textValue());
                return Integer.signum(order);
            }
            return x < y ? -1 : x > y ? 1 : 0;
        }
        int order = text(a).compareTo(text(b));
        return Integer.signum(order);
    }

    /**
     * PHP's integer of a signed decimal integer string ({@code [+-]?digits}): exact within 64 bits; beyond, PHP reads
     * a float, which saturates at the limits, and is 0 when it overflows to infinity. Linear in its length.
     */
    static long saturated(String digits) {
        boolean negative = digits.startsWith("-");
        int i = digits.startsWith("-") || digits.startsWith("+") ? 1 : 0;
        while (i < digits.length() - 1 && digits.charAt(i) == '0') {
            i++;
        }
        String magnitude = digits.substring(i);
        if (magnitude.length() > 19) {
            return magnitude.length() > 309 && Double.isInfinite(Double.parseDouble(magnitude))
                    ? 0
                    : negative ? Long.MIN_VALUE : Long.MAX_VALUE;
        }
        BigInteger exact = new BigInteger(magnitude);
        if (negative) {
            exact = exact.negate();
        }
        if (exact.bitLength() > 63) {
            return negative ? Long.MIN_VALUE : Long.MAX_VALUE;
        }
        return exact.longValue();
    }

    /** Whether a numeric string is an integer within 64 bits. */
    private static boolean fitsLong(String text) {
        if (!PhpNumeric.isCanonicalInteger(text)) {
            return false;
        }
        String digits = trimmed(text);
        String magnitude = digits.startsWith("-") ? digits.substring(1) : digits;
        if (magnitude.length() < 19) {
            return true;
        }
        if (magnitude.length() > 19) {
            return false;
        }
        return magnitude.compareTo(digits.startsWith("-") ? "9223372036854775808" : "9223372036854775807") <= 0;
    }

    /** Whether a numeric string starts with an integer part too long for 64 bits (PHP then reads a float). */
    private static boolean overflows(JsonNode value) {
        String text = trimmed(value.textValue());
        int i = text.startsWith("-") ? 1 : 0;
        int digits = 0;
        while (i < text.length() && PhpNumeric.isDigit(text.charAt(i))) {
            i++;
            digits++;
        }
        return digits >= 20;
    }

    /** The text without PHP's white space around it and without a leading {@code +}. */
    static String trimmed(String text) {
        int from = 0;
        int to = text.length();
        while (from < to && PhpNumeric.isSpace(text.charAt(from))) {
            from++;
        }
        while (to > from && PhpNumeric.isSpace(text.charAt(to - 1))) {
            to--;
        }
        String core = text.substring(from, to);
        return core.startsWith("+") ? core.substring(1) : core;
    }

    /** The value of a number or numeric string. */
    static double number(JsonNode value) {
        return value.isNumber() ? value.doubleValue() : PhpNumeric.toDouble(value.textValue());
    }

    // --- JSON ------------------------------------------------------------------------------------------------------

    /**
     * {@code wp_json_encode} of a decoded value with PHP's default flags: slashes and every character beyond ASCII
     * escaped, a PHP array with the keys 0, 1, ... in order as a list and any other as an object, floats as PHP writes
     * them; null when PHP's encoder fails (a value holds INF or NAN).
     */
    static String json(JsonNode value) {
        StringBuilder out = new StringBuilder();
        return json(value, out) ? out.toString() : null;
    }

    private static boolean json(JsonNode value, StringBuilder out) {
        if (value.isNull()) {
            out.append("null");
        } else if (value.isBoolean()) {
            out.append(value.booleanValue() ? "true" : "false");
        } else if (isInt(value)) {
            out.append(value.longValue());
        } else if (value.isNumber()) {
            double d = value.doubleValue();
            if (!Double.isFinite(d)) {
                return false;
            }
            out.append(jsonFloat(d));
        } else if (value.isTextual()) {
            jsonString(value.textValue(), out);
        } else if (isList(value)) {
            out.append('[');
            boolean first = true;
            for (JsonNode item : value) {
                if (!first) {
                    out.append(',');
                }
                first = false;
                if (!json(item, out)) {
                    return false;
                }
            }
            out.append(']');
        } else {
            out.append('{');
            boolean first = true;
            for (Map.Entry<String, JsonNode> entry : value.properties()) {
                if (!first) {
                    out.append(',');
                }
                first = false;
                jsonString(entry.getKey(), out);
                out.append(':');
                if (!json(entry.getValue(), out)) {
                    return false;
                }
            }
            out.append('}');
        }
        return true;
    }

    /** A PHP array PHP's encoder writes as a list: a JSON list, or an object keyed 0, 1, ... in order. */
    private static boolean isList(JsonNode value) {
        if (value.isArray()) {
            return true;
        }
        int expected = 0;
        for (Map.Entry<String, JsonNode> entry : value.properties()) {
            if (!entry.getKey().equals(Integer.toString(expected))) {
                return false;
            }
            expected++;
        }
        return true;
    }

    /** A float as PHP's {@code json_encode} writes it: the shortest round-trip digits, {@code e} exponents. */
    private static String jsonFloat(double d) {
        String serialized = new String(PhpSerialize.serialize(new PhpFloat(d)), StandardCharsets.US_ASCII);
        return serialized.substring(2, serialized.length() - 1).replace('E', 'e');
    }

    private static void jsonString(String text, StringBuilder out) {
        out.append('"');
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            switch (c) {
                case '"' -> out.append("\\\"");
                case '\\' -> out.append("\\\\");
                case '/' -> out.append("\\/");
                case '\b' -> out.append("\\b");
                case '\f' -> out.append("\\f");
                case '\n' -> out.append("\\n");
                case '\r' -> out.append("\\r");
                case '\t' -> out.append("\\t");
                default -> {
                    if (c < 0x20 || c >= 0x80) {
                        out.append("\\u");
                        String hex = Integer.toHexString(c);
                        out.append("0".repeat(4 - hex.length())).append(hex);
                    } else {
                        out.append(c);
                    }
                }
            }
        }
        out.append('"');
    }
}
