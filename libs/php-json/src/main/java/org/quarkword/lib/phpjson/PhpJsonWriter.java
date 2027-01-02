package org.quarkword.lib.phpjson;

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

    private PhpJsonWriter() {}

    /**
     * The JSON text, or empty where PHP's {@code json_encode} returns {@code false}.
     *
     * @throws IllegalArgumentException for a node that is not a JSON value (a POJO or binary node)
     */
    static Optional<String> encode(JsonNode value, Set<PhpJson.Flag> flags) {
        StringBuilder out = new StringBuilder();
        return write(value, out, 0, flags) ? Optional.of(out.toString()) : Optional.empty();
    }

    private static boolean write(JsonNode v, StringBuilder out, int depth, Set<PhpJson.Flag> flags) {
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
            case STRING -> PhpJsonText.appendString(out, v.textValue(), flags);
            case NUMBER -> {
                if (v.isIntegralNumber() && v.canConvertToLong()) {
                    out.append(v.longValue());
                } else if (!PhpJsonText.appendFloat(out, v.doubleValue())) {
                    return false;
                }
            }
            case BOOLEAN -> out.append(v.booleanValue());
            case NULL, MISSING -> out.append("null");
            default -> throw new IllegalArgumentException("not a JSON value: " + v.getNodeType());
        }
        return true;
    }

    private static boolean writeObject(JsonNode v, StringBuilder out, int depth, Set<PhpJson.Flag> flags) {
        boolean list = PhpJson.isList(v);
        out.append(list ? '[' : '{');
        boolean first = true;
        for (Iterator<Map.Entry<String, JsonNode>> it = v.fields(); it.hasNext(); ) {
            Map.Entry<String, JsonNode> e = it.next();
            if (!first) {
                out.append(',');
            }
            first = false;
            if (!list) {
                PhpJsonText.appendString(out, e.getKey(), flags);
                out.append(':');
            }
            if (!write(e.getValue(), out, depth + 1, flags)) {
                return false;
            }
        }
        out.append(list ? ']' : '}');
        return true;
    }
}
