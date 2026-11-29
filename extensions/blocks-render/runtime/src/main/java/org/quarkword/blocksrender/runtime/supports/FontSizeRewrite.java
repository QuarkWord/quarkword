package org.quarkword.blocksrender.runtime.supports;

import java.util.Objects;
import org.quarkword.lib.wpkses.Kses;

/**
 * The font-size rewrite of {@code wp_render_typography_support}: the first place anywhere in the block's HTML that
 * reads {@code font-size}, optional white space, {@code :}, optional white space, the custom size exactly, optional
 * white space and an optional {@code ;} becomes {@code font-size:} + the attribute-escaped fluid value + {@code ;}.
 * The match is case-sensitive, is not limited to a style attribute, and leaves the rest of the content as it is. A hand
 * scanner with the regular expression's meaning: PCRE's {@code \s} (space, tab, line feed, vertical tab, form feed,
 * carriage return), the greedy white space before the custom value giving back characters when the value starts
 * with white space.
 */
final class FontSizeRewrite {

    private static final String PROPERTY = "font-size";

    private FontSizeRewrite() {}

    /**
     * @param content the block's HTML
     * @param custom the custom size as PHP writes it ({@code 32} for the number 32)
     * @param fluid the fluid value that replaces it
     * @return the content with the first match replaced, or the content itself when nothing matches
     */
    static String rewriteFirst(String content, String custom, String fluid) {
        Objects.requireNonNull(content, "content");
        Objects.requireNonNull(custom, "custom");
        Objects.requireNonNull(fluid, "fluid");
        int n = content.length();
        int from = 0;
        int at;
        while ((at = content.indexOf(PROPERTY, from)) >= 0) {
            int end = matchEnd(content, at + PROPERTY.length(), custom);
            if (end >= 0) {
                return content.substring(0, at) + PROPERTY + ":" + Kses.escAttr(fluid) + ";" + content.substring(end);
            }
            from = at + 1;
            if (from >= n) {
                break;
            }
        }
        return content;
    }

    /** The end of a match starting right after the property name at {@code i}, or -1. */
    private static int matchEnd(String content, int i, String custom) {
        int n = content.length();
        int colon = skipSpace(content, i);
        if (colon >= n || content.charAt(colon) != ':') {
            return -1;
        }
        int valueStart = colon + 1;
        int spaceEnd = skipSpace(content, valueStart);
        // greedy white space, then back off until the custom value fits: only as far as the value's own leading
        // white space reaches, since every character given back is white space the value must start with
        int lowest = Math.max(valueStart, spaceEnd - leadingSpace(custom));
        for (int start = spaceEnd; start >= lowest; start--) {
            if (content.startsWith(custom, start)) {
                int end = skipSpace(content, start + custom.length());
                if (end < n && content.charAt(end) == ';') {
                    end++;
                }
                return end;
            }
        }
        return -1;
    }

    private static int leadingSpace(String text) {
        return skipSpace(text, 0);
    }

    private static int skipSpace(String content, int i) {
        int n = content.length();
        while (i < n && isSpace(content.charAt(i))) {
            i++;
        }
        return i;
    }

    private static boolean isSpace(char c) {
        return c == ' ' || c == '\t' || c == '\n' || c == 0x0B || c == '\f' || c == '\r';
    }
}
