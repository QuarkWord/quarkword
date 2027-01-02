package org.quarkword.blocksrender;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.EnumSet;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import org.quarkword.lib.phpjson.PhpJson;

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
 *
 * <p>The writer is the shared PHP JSON library's {@link PhpJson}, which the theme.json library's global styles content
 * filter uses too.
 */
public final class PhpJsonEncode {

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
        Set<PhpJson.Flag> flags = EnumSet.noneOf(PhpJson.Flag.class);
        if (hexTag) {
            flags.add(PhpJson.Flag.HEX_TAG);
        }
        if (unescapedSlashes) {
            flags.add(PhpJson.Flag.UNESCAPED_SLASHES);
        }
        return PhpJson.encode(node, flags);
    }
}
