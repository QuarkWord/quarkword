package org.quarkword.blocksrender;

import com.fasterxml.jackson.databind.JsonNode;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.math.MathContext;
import java.math.RoundingMode;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * The text WordPress's {@code wp_json_encode} writes for a value with the default flags, for the hashes that are
 * built from it: {@code /} is written as {@code \/}, every character outside ASCII as a lower-case {@code \\uXXXX}
 * escape (a surrogate pair as two), control characters as {@code \b}, {@code \f}, {@code \n}, {@code \r}, {@code \t}
 * or {@code \\u00XX}, and a double as PHP prints it with {@code serialize_precision} -1: the shortest digits that read
 * back as the same number, plain while the decimal point sits within 17 digits of the first digit and at most three
 * zeros after it, otherwise {@code D.De\u00b1N}, and no fraction on an integral value ({@code 2.0} is {@code 2},
 * {@code -0.0} is {@code -0}).
 *
 * <p>The value is taken as WordPress holds it after {@code json_decode(..., true)}: an object is a PHP array, so a
 * map whose keys are {@code "0"}, {@code "1"}, \u2026 in order is written as a list and an empty map as {@code []}; the
 * key order is kept; an integer beyond 64 bits is a float. A container nested 512 levels deep, a NaN or an infinity
 * cannot be encoded by PHP, and {@link #tryEncode} is then empty where WordPress gets {@code false}.
 *
 * <p>{@link #tryEncode(JsonNode, boolean, boolean)} adds two of PHP's flags: {@code JSON_HEX_TAG} writes {@code <} as
 * {@code \u003C} and {@code >} as {@code \u003E} (upper-case digits, as PHP writes them), and
 * {@code JSON_UNESCAPED_SLASHES} writes {@code /} as it is.
 */
public final class PhpJsonEncode {

    /** PHP's default {@code json_encode} depth: a container nested inside this many containers fails. */
    private static final int MAX_DEPTH = 512;

    private static final int PLAIN_POINT_LIMIT = 17;
    private static final char[] HEX = "0123456789abcdef".toCharArray();

    private PhpJsonEncode() {}

    /**
     * The encoded text.
     *
     * @throws IllegalArgumentException when PHP's {@code json_encode} fails on the value (see {@link #tryEncode})
     */
    public static String encode(JsonNode node) {
        return tryEncode(node)
                .orElseThrow(
                        () -> new IllegalArgumentException("the value cannot be encoded as PHP's json_encode would"));
    }

    /** The encoded text, or empty where PHP's {@code json_encode} returns {@code false}: too deep, NaN or infinite. */
    public static Optional<String> tryEncode(JsonNode node) {
        return tryEncode(node, false, false);
    }

    /**
     * The encoded text with PHP's {@code JSON_HEX_TAG} when {@code hexTag} and {@code JSON_UNESCAPED_SLASHES} when
     * {@code unescapedSlashes}, or empty where PHP's {@code json_encode} returns {@code false}.
     */
    public static Optional<String> tryEncode(JsonNode node, boolean hexTag, boolean unescapedSlashes) {
        Objects.requireNonNull(node, "node");
        StringBuilder out = new StringBuilder();
        Flags flags = new Flags(hexTag, unescapedSlashes);
        return append(out, node, 0, flags) ? Optional.of(out.toString()) : Optional.empty();
    }

    /** The flags beyond the default ones. */
    private record Flags(boolean hexTag, boolean unescapedSlashes) {}

    private static boolean append(StringBuilder out, JsonNode node, int depth, Flags flags) {
        if (depth >= MAX_DEPTH && node.isContainerNode()) {
            return false;
        }
        switch (node.getNodeType()) {
            case NULL, MISSING -> out.append("null");
            case BOOLEAN -> out.append(node.booleanValue());
            case STRING -> appendString(out, node.textValue(), flags);
            case NUMBER -> {
                return appendNumber(out, node);
            }
            case ARRAY -> {
                out.append('[');
                for (int i = 0; i < node.size(); i++) {
                    if (i > 0) {
                        out.append(',');
                    }
                    if (!append(out, node.get(i), depth + 1, flags)) {
                        return false;
                    }
                }
                out.append(']');
            }
            case OBJECT -> {
                return appendObject(out, node, depth, flags);
            }
            default -> throw new IllegalArgumentException("not a JSON value: " + node.getNodeType());
        }
        return true;
    }

    private static boolean appendObject(StringBuilder out, JsonNode node, int depth, Flags flags) {
        boolean list = isList(node);
        out.append(list ? '[' : '{');
        boolean first = true;
        for (Map.Entry<String, JsonNode> e : node.properties()) {
            if (!first) {
                out.append(',');
            }
            first = false;
            if (!list) {
                appendString(out, e.getKey(), flags);
                out.append(':');
            }
            if (!append(out, e.getValue(), depth + 1, flags)) {
                return false;
            }
        }
        out.append(list ? ']' : '}');
        return true;
    }

    /** A PHP array is a list when its keys are 0, 1, \u2026 in order; an empty array is one. */
    private static boolean isList(JsonNode object) {
        int expected = 0;
        for (Map.Entry<String, JsonNode> e : object.properties()) {
            if (!e.getKey().equals(Integer.toString(expected))) {
                return false;
            }
            expected++;
        }
        return true;
    }

    private static boolean appendNumber(StringBuilder out, JsonNode node) {
        if (node.isIntegralNumber()) {
            BigInteger value = node.bigIntegerValue();
            if (value.bitLength() < 64) {
                out.append(value);
                return true;
            }
            // beyond PHP's integers, json_decode made it a float
            return appendDouble(out, value.doubleValue());
        }
        return appendDouble(out, node.doubleValue());
    }

    private static boolean appendDouble(StringBuilder out, double value) {
        if (!Double.isFinite(value)) {
            return false;
        }
        if (value < 0 || (value == 0 && 1 / value < 0)) {
            out.append('-');
        }
        BigDecimal stripped = shortestDigits(Math.abs(value)).stripTrailingZeros();
        String digits;
        int point;
        if (stripped.signum() == 0) {
            digits = "0";
            point = 1;
        } else {
            digits = stripped.unscaledValue().toString();
            point = digits.length() - stripped.scale();
        }
        if (point < -3 || point > PLAIN_POINT_LIMIT) {
            int exponent = point - 1;
            out.append(digits.charAt(0))
                    .append('.')
                    .append(digits.length() > 1 ? digits.substring(1) : "0")
                    .append('e')
                    .append(exponent < 0 ? '-' : '+')
                    .append(Math.abs(exponent));
        } else if (point <= 0) {
            out.append("0.").append("0".repeat(-point)).append(digits);
        } else if (point >= digits.length()) {
            out.append(digits).append("0".repeat(point - digits.length()));
        } else {
            out.append(digits, 0, point).append('.').append(digits, point, digits.length());
        }
        return true;
    }

    /**
     * The shortest decimal that reads back as {@code magnitude}; Double.toString never prints fewer than two digits.
     */
    private static BigDecimal shortestDigits(double magnitude) {
        BigDecimal printed = new BigDecimal(Double.toString(magnitude));
        if (printed.stripTrailingZeros().precision() == 2) {
            BigDecimal one = new BigDecimal(magnitude).round(new MathContext(1, RoundingMode.HALF_EVEN));
            if (Double.parseDouble(one.toString()) == magnitude) {
                return one;
            }
        }
        return printed;
    }

    private static void appendString(StringBuilder out, String s, Flags flags) {
        out.append('"');
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"' -> out.append("\\\"");
                case '\\' -> out.append("\\\\");
                case '/' -> out.append(flags.unescapedSlashes() ? "/" : "\\/");
                case '<' -> out.append(flags.hexTag() ? "\\u003C" : "<");
                case '>' -> out.append(flags.hexTag() ? "\\u003E" : ">");
                case '\b' -> out.append("\\b");
                case '\f' -> out.append("\\f");
                case '\n' -> out.append("\\n");
                case '\r' -> out.append("\\r");
                case '\t' -> out.append("\\t");
                default -> {
                    if (c < 0x20 || c >= 0x80) {
                        out.append("\\u")
                                .append(HEX[(c >> 12) & 0xF])
                                .append(HEX[(c >> 8) & 0xF])
                                .append(HEX[(c >> 4) & 0xF])
                                .append(HEX[c & 0xF]);
                    } else {
                        out.append(c);
                    }
                }
            }
        }
        out.append('"');
    }
}
