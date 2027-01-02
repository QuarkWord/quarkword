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
     * Appends {@code s} as a JSON string as {@code json_encode} writes it with {@code flags}: backslash escaped,
     * {@code \b \f \n \r \t} and the other control characters escaped; {@code "} as a backslash and the quote unless
     * {@code JSON_HEX_QUOT}; {@code /} as {@code \/} unless {@code JSON_UNESCAPED_SLASHES}; {@code <} and {@code >} as
     * they are unless {@code JSON_HEX_TAG}, {@code &} unless {@code JSON_HEX_AMP} and {@code '} unless
     * {@code JSON_HEX_APOS}, which write them as the escapes of their code points with upper-case hex digits
     * ({@code 003C}, {@code 003E}, {@code 0026}, {@code 0027}, {@code 0022}); every character outside ASCII as the
     * six-character escape of its code point with lower-case hex digits (a pair for a character outside the basic
     * plane) unless {@code JSON_UNESCAPED_UNICODE}, which writes them as they are but for U+2028 and U+2029, written
     * as they are only with {@code JSON_UNESCAPED_LINE_TERMINATORS} too. A lone surrogate, which a PHP string cannot
     * hold, is written as its own escape under every flag.
     */
    public static void appendString(StringBuilder out, CharSequence s, Set<PhpJson.Flag> flags) {
        Objects.requireNonNull(out, "out");
        Objects.requireNonNull(s, "s");
        Objects.requireNonNull(flags, "flags");
        boolean unescapedSlashes = flags.contains(PhpJson.Flag.UNESCAPED_SLASHES);
        boolean hexTag = flags.contains(PhpJson.Flag.HEX_TAG);
        boolean hexAmp = flags.contains(PhpJson.Flag.HEX_AMP);
        boolean hexApos = flags.contains(PhpJson.Flag.HEX_APOS);
        boolean hexQuot = flags.contains(PhpJson.Flag.HEX_QUOT);
        boolean unescapedUnicode = flags.contains(PhpJson.Flag.UNESCAPED_UNICODE);
        boolean unescapedTerminators = unescapedUnicode && flags.contains(PhpJson.Flag.UNESCAPED_LINE_TERMINATORS);
        out.append('"');
        int n = s.length();
        for (int i = 0; i < n; i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"' -> out.append(hexQuot ? "\\u0022" : "\\\"");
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
                case '\'' -> out.append(hexApos ? "\\u0027" : "'");
                default -> {
                    if (c < 0x20) {
                        escape(out, c);
                    } else if (c <= 0x7f) {
                        out.append(c);
                    } else if (!unescapedUnicode) {
                        escape(out, c);
                    } else if (Character.isHighSurrogate(c) && i + 1 < n && Character.isLowSurrogate(s.charAt(i + 1))) {
                        out.append(c).append(s.charAt(++i));
                    } else if (Character.isSurrogate(c)) {
                        escape(out, c);
                    } else if ((c == '\u2028' || c == '\u2029') && !unescapedTerminators) {
                        escape(out, c);
                    } else {
                        out.append(c);
                    }
                }
            }
        }
        out.append('"');
    }

    private static void escape(StringBuilder out, char c) {
        out.append("\\u")
                .append(HEX[(c >> 12) & 0xf])
                .append(HEX[(c >> 8) & 0xf])
                .append(HEX[(c >> 4) & 0xf])
                .append(HEX[c & 0xf]);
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
