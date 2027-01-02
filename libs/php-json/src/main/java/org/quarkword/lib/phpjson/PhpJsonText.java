package org.quarkword.lib.phpjson;

import java.util.Objects;
import java.util.Set;

/**
 * The string and float texts of PHP's {@code json_encode}, for writers that build their own JSON from values other
 * than Jackson trees. No Jackson type appears here, so a caller needs no Jackson on its class path.
 */
public final class PhpJsonText {

    private static final char[] HEX = "0123456789abcdef".toCharArray();

    private PhpJsonText() {}

    /**
     * Appends {@code s} as a JSON string as {@code json_encode} writes it with {@code flags}: {@code "} and backslash
     * escaped, {@code \b \f \n \r \t} and the other control characters escaped, every character outside ASCII as the
     * six-character escape of its code point with lower-case hex digits (a pair for a character outside the basic
     * plane, a lone surrogate as its own escape); {@code /} as {@code \/} unless {@code JSON_UNESCAPED_SLASHES};
     * {@code <} and {@code >} as they are unless {@code JSON_HEX_TAG} and {@code &} unless {@code JSON_HEX_AMP}, which
     * write them as the escapes of their code points with upper-case hex digits ({@code 003C}, {@code 003E},
     * {@code 0026}).
     */
    public static void appendString(StringBuilder out, CharSequence s, Set<PhpJson.Flag> flags) {
        Objects.requireNonNull(out, "out");
        Objects.requireNonNull(s, "s");
        Objects.requireNonNull(flags, "flags");
        boolean unescapedSlashes = flags.contains(PhpJson.Flag.UNESCAPED_SLASHES);
        boolean hexTag = flags.contains(PhpJson.Flag.HEX_TAG);
        boolean hexAmp = flags.contains(PhpJson.Flag.HEX_AMP);
        out.append('"');
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"' -> out.append("\\\"");
                case '\\' -> out.append("\\\\");
                case '/' -> out.append(unescapedSlashes ? "/" : "\\/");
                case '\b' -> out.append("\\b");
                case '\f' -> out.append("\\f");
                case '\n' -> out.append("\\n");
                case '\r' -> out.append("\\r");
                case '\t' -> out.append("\\t");
                case '<' -> out.append(hexTag ? "\\u003C" : "<");
                case '>' -> out.append(hexTag ? "\\u003E" : ">");
                case '&' -> out.append(hexAmp ? "\\u0026" : "&");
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

    /**
     * Appends a float as {@code json_encode} writes it ({@link PhpNumbers#jsonFloat}) and returns true, or appends
     * nothing and returns false for NaN and the infinities, on which {@code json_encode} fails.
     */
    public static boolean appendFloat(StringBuilder out, double d) {
        Objects.requireNonNull(out, "out");
        if (!Double.isFinite(d)) {
            return false;
        }
        out.append(PhpNumbers.jsonFloat(d));
        return true;
    }
}
