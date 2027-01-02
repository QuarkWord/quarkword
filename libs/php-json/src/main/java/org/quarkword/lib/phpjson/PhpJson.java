package org.quarkword.lib.phpjson;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.Iterator;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * PHP's {@code json_encode} and {@code json_decode($text, true)} for decoded values, as WordPress calls them
 * ({@code wp_json_encode} and the {@code json_encode} calls of its filters and blocks). A value is taken as {@code
 * json_decode($text, true)} gives it: an object whose keys are {@code "0"}, {@code "1"}, ... in order is a PHP list
 * and is written as a JSON list, an empty object is written as {@code []}, other keys keep their order, an integer
 * beyond 64 bits is the float PHP reads it as.
 */
public final class PhpJson {

    /** The {@code json_encode} flags WordPress passes. */
    public enum Flag {
        /** {@code JSON_UNESCAPED_SLASHES}: {@code /} as it is instead of {@code \/}. */
        UNESCAPED_SLASHES,
        /** {@code JSON_HEX_TAG}: {@code <} and {@code >} as the escapes of code points 003C and 003E. */
        HEX_TAG,
        /** {@code JSON_HEX_AMP}: {@code &} as the escape of code point 0026. */
        HEX_AMP
    }

    /** PHP's {@code json_decode} depth argument; 511 nested containers decode, 512 do not. */
    public static final int DEPTH = 512;

    /**
     * What {@code json_decode} gave: the value, or the message {@code json_last_error_msg} gives when the text is not
     * decodable ({@code "Syntax error"}, {@code "Maximum stack depth exceeded"}, {@code "Single unpaired UTF-16
     * surrogate in unicode escape"}, {@code "Control character error, possibly incorrectly encoded"}, {@code "State
     * mismatch (invalid or malformed JSON)"} for a closing bracket of the other kind). A decoded JSON {@code null} is a
     * present {@code NullNode}.
     */
    public record Decoded(Optional<JsonNode> value, Optional<String> error) {
        public Decoded {
            Objects.requireNonNull(value, "value");
            Objects.requireNonNull(error, "error");
        }
    }

    private PhpJson() {}

    /**
     * The encoded text, or empty where PHP's {@code json_encode} returns {@code false} (NaN, an infinity, 513 nested
     * containers). The default flags (an empty set) are PHP's: {@code /} written as {@code \/}, {@code <}, {@code >}
     * and {@code &} as they are, every character outside ASCII as the six-character escape of its code point with
     * lower-case hex digits (two for a character outside the basic plane), control characters as {@code \b},
     * {@code \f}, {@code \n}, {@code \r}, {@code \t} or such an escape, and a float as PHP prints it with
     * {@code serialize_precision} -1 (the shortest digits that read back the same, {@code 2.0} as {@code 2},
     * {@code -0.0} as {@code -0}, {@code 1e25} as {@code 1.0e+25}). A lone surrogate, which a PHP string cannot hold,
     * is written as its escape.
     *
     * @throws IllegalArgumentException for a node that is not a JSON value (a POJO or binary node)
     */
    public static Optional<String> encode(JsonNode value, Set<Flag> flags) {
        Objects.requireNonNull(value, "value");
        Objects.requireNonNull(flags, "flags");
        return PhpJsonWriter.encode(value, flags);
    }

    /**
     * {@code json_decode($text, true)}: objects keep their first key position and their last value for a repeated key,
     * integers that do not fit in 64 bits and numbers beyond the float range decode as floats ({@code 1e999} is
     * infinity), {@code -0} is the integer 0, top-level scalars and {@code null} decode, keys, strings and numbers of
     * any length decode, and a lone surrogate escape, a byte order mark or more than 511 nested containers are
     * undecodable. The text is read without recursion on its depth.
     */
    public static Decoded decode(String text) {
        Objects.requireNonNull(text, "text");
        return new PhpJsonDecoder(text).decode();
    }

    /** PHP's {@code array_is_list}: an array whose keys are 0 to n-1 in order; false for anything but an array. */
    public static boolean isList(JsonNode v) {
        Objects.requireNonNull(v, "v");
        if (v.isArray()) {
            return true;
        }
        if (!v.isObject()) {
            return false;
        }
        int i = 0;
        for (Iterator<String> names = v.fieldNames(); names.hasNext(); i++) {
            if (!names.next().equals(Integer.toString(i))) {
                return false;
            }
        }
        return true;
    }
}
