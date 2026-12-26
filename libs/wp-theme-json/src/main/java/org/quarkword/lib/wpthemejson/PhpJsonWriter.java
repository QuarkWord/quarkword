package org.quarkword.lib.wpthemejson;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.Iterator;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * PHP's {@code json_encode($value, $flags)} for a value as {@code json_decode($text, true)} gives it: a PHP list as a
 * JSON list and every other array as an object (an empty array is {@code []}); {@code "} and backslash escaped,
 * {@code \b \f \n \r \t} and the other control characters escaped, every character outside ASCII as the six-character
 * escape of its code point with lower-case hex digits (a pair for a character outside the basic plane); {@code /} as
 * {@code \/} unless {@code JSON_UNESCAPED_SLASHES}; {@code <} and {@code >} as they are unless {@code JSON_HEX_TAG}
 * and {@code &} unless {@code JSON_HEX_AMP}, which write them as the escapes of their code points with upper-case hex
 * digits ({@code 003C}, {@code 003E}, {@code 0026}); integers in decimal (an integer beyond 64 bits as the float PHP
 * reads it as) and floats as the shortest text that reads back as the same float. PHP fails, and so does this writer,
 * on an infinite or NaN number and on more than 512 nested arrays.
 */
final class PhpJsonWriter {

    /** The most nested arrays {@code json_encode} writes with its default depth. */
    static final int MAX_DEPTH = 512;

    private static final char[] HEX = "0123456789abcdef".toCharArray();

    private PhpJsonWriter() {}

    /**
     * The JSON text, or empty where PHP's {@code json_encode} returns {@code false}.
     *
     * @throws IllegalArgumentException for a node that is not a JSON value (a POJO or binary node)
     */
    static Optional<String> encode(JsonNode value, Set<PhpJson.Flag> flags) {
        Flags f = new Flags(
                flags.contains(PhpJson.Flag.UNESCAPED_SLASHES),
                flags.contains(PhpJson.Flag.HEX_TAG),
                flags.contains(PhpJson.Flag.HEX_AMP));
        StringBuilder out = new StringBuilder();
        return write(value, out, 0, f) ? Optional.of(out.toString()) : Optional.empty();
    }

    private record Flags(boolean unescapedSlashes, boolean hexTag, boolean hexAmp) {}

    private static boolean write(JsonNode v, StringBuilder out, int depth, Flags flags) {
        switch (v.getNodeType()) {
            case ARRAY -> {
                if (depth >= MAX_DEPTH) {
                    return false;
                }
                out.append('[');
                for (int i = 0; i < v.size(); i++) {
                    if (i > 0) {
                        out.append(',');
                    }
                    if (!write(v.get(i), out, depth + 1, flags)) {
                        return false;
                    }
                }
                out.append(']');
            }
            case OBJECT -> {
                if (depth >= MAX_DEPTH) {
                    return false;
                }
                return writeObject(v, out, depth, flags);
            }
            case STRING -> string(v.textValue(), out, flags);
            case NUMBER -> {
                if (v.isIntegralNumber() && v.canConvertToLong()) {
                    out.append(v.longValue());
                } else {
                    double d = v.doubleValue();
                    if (!Double.isFinite(d)) {
                        return false;
                    }
                    out.append(PhpText.json(d));
                }
            }
            case BOOLEAN -> out.append(v.booleanValue());
            case NULL, MISSING -> out.append("null");
            default -> throw new IllegalArgumentException("not a JSON value: " + v.getNodeType());
        }
        return true;
    }

    private static boolean writeObject(JsonNode v, StringBuilder out, int depth, Flags flags) {
        boolean list = PhpArrays.isList(v);
        out.append(list ? '[' : '{');
        boolean first = true;
        for (Iterator<Map.Entry<String, JsonNode>> it = v.fields(); it.hasNext(); ) {
            Map.Entry<String, JsonNode> e = it.next();
            if (!first) {
                out.append(',');
            }
            first = false;
            if (!list) {
                string(e.getKey(), out, flags);
                out.append(':');
            }
            if (!write(e.getValue(), out, depth + 1, flags)) {
                return false;
            }
        }
        out.append(list ? ']' : '}');
        return true;
    }

    private static void string(String s, StringBuilder out, Flags flags) {
        out.append('"');
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"' -> out.append("\\\"");
                case '\\' -> out.append("\\\\");
                case '/' -> out.append(flags.unescapedSlashes() ? "/" : "\\/");
                case '\b' -> out.append("\\b");
                case '\f' -> out.append("\\f");
                case '\n' -> out.append("\\n");
                case '\r' -> out.append("\\r");
                case '\t' -> out.append("\\t");
                case '<' -> out.append(flags.hexTag() ? "\\u003C" : "<");
                case '>' -> out.append(flags.hexTag() ? "\\u003E" : ">");
                case '&' -> out.append(flags.hexAmp() ? "\\u0026" : "&");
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
