package org.quarkword.lib.wpthemejson;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * PHP's {@code json_encode} for a decoded value, as WordPress calls it ({@code wp_json_encode} and the
 * {@code json_encode} calls of its filters and blocks). The value is taken as {@code json_decode($text, true)} gives
 * it: an object whose keys are {@code "0"}, {@code "1"}, ... in order is a PHP list and is written as a JSON list, an
 * empty object is written as {@code []}, other keys keep their order, an integer beyond 64 bits is the float PHP reads
 * it as.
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
}
