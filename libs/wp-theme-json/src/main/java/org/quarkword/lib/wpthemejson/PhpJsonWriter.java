package org.quarkword.lib.wpthemejson;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.Iterator;
import java.util.Map;
import java.util.Optional;

/**
 * PHP's {@code json_encode($value, JSON_UNESCAPED_SLASHES | JSON_HEX_TAG | JSON_HEX_AMP)} as {@code wp_json_encode}
 * gives it: a PHP list as a JSON list and every other array as an object (an empty array is {@code []}); {@code "}
 * and backslash escaped, {@code /} as it is, {@code \b \f \n \r \t} and the other control characters escaped,
 * {@code <}, {@code >} and {@code &} as the six-character escapes of their code points with upper-case hex digits
 * ({@code 003C}, {@code 003E}, {@code 0026}), every character outside ASCII as such an escape with lower-case hex
 * digits (a pair for a character outside the basic plane);
 * integers in decimal and floats as the shortest text that reads back as the same float. PHP fails, and so does this
 * writer, on an infinite or NaN number and on more than 512 nested arrays.
 */
final class PhpJsonWriter {

    /** The most nested arrays {@code json_encode} writes with its default depth. */
    static final int MAX_DEPTH = 512;

    private static final char[] HEX = "0123456789abcdef".toCharArray();

    private PhpJsonWriter() {}

    /** The JSON text, or empty where PHP's {@code json_encode} returns {@code false}. */
    static Optional<String> encode(JsonNode value) {
        StringBuilder out = new StringBuilder();
        return write(value, out, 0) ? Optional.of(out.toString()) : Optional.empty();
    }

    private static boolean write(JsonNode v, StringBuilder out, int depth) {
        if (PhpArrays.isArray(v)) {
            if (depth >= MAX_DEPTH) {
                return false;
            }
            boolean list = PhpArrays.isList(v);
            out.append(list ? '[' : '{');
            boolean first = true;
            for (Iterator<Map.Entry<String, JsonNode>> it =
                            PhpArrays.asObject(v).fields();
                    it.hasNext(); ) {
                Map.Entry<String, JsonNode> e = it.next();
                if (!first) {
                    out.append(',');
                }
                first = false;
                if (!list) {
                    string(e.getKey(), out);
                    out.append(':');
                }
                if (!write(e.getValue(), out, depth + 1)) {
                    return false;
                }
            }
            out.append(list ? ']' : '}');
        } else if (v.isTextual()) {
            string(v.textValue(), out);
        } else if (v.isIntegralNumber() && v.canConvertToLong()) {
            out.append(v.longValue());
        } else if (v.isNumber()) {
            double d = v.doubleValue();
            if (!Double.isFinite(d)) {
                return false;
            }
            out.append(PhpText.json(d));
        } else if (v.isBoolean()) {
            out.append(v.booleanValue());
        } else {
            out.append("null");
        }
        return true;
    }

    private static void string(String s, StringBuilder out) {
        out.append('"');
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"' -> out.append("\\\"");
                case '\\' -> out.append("\\\\");
                case '\b' -> out.append("\\b");
                case '\f' -> out.append("\\f");
                case '\n' -> out.append("\\n");
                case '\r' -> out.append("\\r");
                case '\t' -> out.append("\\t");
                case '<' -> out.append("\\u003C");
                case '>' -> out.append("\\u003E");
                case '&' -> out.append("\\u0026");
                default -> {
                    if (c < 0x20 || c > 0x7f) {
                        out.append("\\u")
                                .append(HEX[(c >> 12) & 0xf])
                                .append(HEX[(c >> 8) & 0xf])
                                .append(HEX[(c >> 4) & 0xf])
                                .append(HEX[c & 0xf]);
                    } else {
                        out.append(c);
                    }
                }
            }
        }
        out.append('"');
    }
}
