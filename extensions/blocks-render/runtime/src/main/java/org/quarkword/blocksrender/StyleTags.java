package org.quarkword.blocksrender;

import java.nio.charset.StandardCharsets;
import java.util.List;
import org.quarkword.blocksrender.runtime.StyleText;

/**
 * The style elements WordPress prints for inline CSS: a handle's inline style element and the bare tag of a block
 * support style. A {@code </style} inside the CSS, in any ASCII case, is written with the CSS escapes {@code \3c\2f}.
 */
public final class StyleTags {

    private static final char[] HEX = "0123456789ABCDEF".toCharArray();

    private StyleTags() {}

    /**
     * The inline style element of {@code handle}: {@code <style id="{handle}-inline-css">}, the CSS strings joined with
     * newlines, the {@code sourceURL} comment naming {@code {handle}-inline-css} (the handle rawurlencoded) and the
     * closing tag, each on its own line, a newline after; {@code ""} when there is no CSS.
     */
    public static String inline(String handle, List<String> css) {
        String name = handle == null ? "" : handle;
        if (css == null || css.isEmpty()) {
            return "";
        }
        return inline(name, css, rawUrlEncode(name) + "-inline-css");
    }

    /**
     * The inline style element of {@code handle} with {@code sourceUrl} in its {@code sourceURL} comment, as an inlined
     * stylesheet prints with its address; {@code ""} when there is no CSS.
     */
    public static String inline(String handle, List<String> css, String sourceUrl) {
        String name = handle == null ? "" : handle;
        if (css == null || css.isEmpty()) {
            return "";
        }
        return "<style id=\"" + attribute(name + "-inline-css") + "\">\n" + StyleText.escape(String.join("\n", css))
                + "\n/*# sourceURL=" + StyleText.escape(sourceUrl == null ? "" : sourceUrl) + " */\n</style>\n";
    }

    /** The bare tag of a block support style: no id, the CSS, a newline after. */
    public static String support(String css) {
        return "<style>" + StyleText.escape(css == null ? "" : css) + "</style>\n";
    }

    /** The five characters the HTML API escapes in an attribute value it writes. */
    static String attribute(String value) {
        StringBuilder out = null;
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            String replacement = switch (c) {
                case '<' -> "&lt;";
                case '>' -> "&gt;";
                case '&' -> "&amp;";
                case '"' -> "&quot;";
                case '\'' -> "&apos;";
                default -> null;
            };
            if (replacement == null) {
                if (out != null) {
                    out.append(c);
                }
                continue;
            }
            if (out == null) {
                out = new StringBuilder(value.length() + 16).append(value, 0, i);
            }
            out.append(replacement);
        }
        return out == null ? value : out.toString();
    }

    /** PHP's {@code rawurlencode}: every byte of the UTF-8 text but the unreserved characters as {@code %XX}. */
    static String rawUrlEncode(String text) {
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        StringBuilder out = new StringBuilder(bytes.length + 16);
        for (byte b : bytes) {
            int c = b & 0xFF;
            if ((c >= 'A' && c <= 'Z')
                    || (c >= 'a' && c <= 'z')
                    || (c >= '0' && c <= '9')
                    || c == '-'
                    || c == '_'
                    || c == '.'
                    || c == '~') {
                out.append((char) c);
            } else {
                out.append('%').append(HEX[c >> 4]).append(HEX[c & 0xF]);
            }
        }
        return out.toString();
    }
}
