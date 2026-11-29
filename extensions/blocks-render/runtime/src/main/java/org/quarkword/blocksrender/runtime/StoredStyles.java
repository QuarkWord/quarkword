package org.quarkword.blocksrender.runtime;

import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import org.quarkword.lib.wpformatting.Formatting;
import org.quarkword.lib.wpstyleengine.StyleEngine;
import org.quarkword.lib.wpstyleengine.StyleStore;
import org.quarkword.lib.wpstyleengine.StyleStores;
import org.quarkword.lib.wpstyleengine.StylesheetOptions;

/**
 * The CSS WordPress's {@code wp_enqueue_stored_styles} takes out of the style stores, and the markup an inline-only
 * style handle prints with. The {@code block-supports} store is the core store: its CSS goes to the handle
 * {@code core-block-supports}, with a banner comment first when prettified ({@code SCRIPT_DEBUG}); every other store
 * prints, in creation order, as {@code wp-style-engine-{store}} when it has CSS. Nothing is optimized. The stores are
 * read, never created, here.
 */
final class StoredStyles {

    static final String CORE_STORE = "block-supports";
    static final String CORE_HANDLE = "core-block-supports";
    static final String STORE_HANDLE_PREFIX = "wp-style-engine-";
    private static final String CORE_BANNER = "/**\n * Core styles: " + CORE_STORE + "\n */\n";
    private static final String STYLE_OPENER = "<style";
    private static final String STYLE_CLOSER = "</style>";
    private static final char[] HEX = "0123456789ABCDEF".toCharArray();

    private StoredStyles() {}

    /** The core handle's CSS: the banner when prettified, then the store's stylesheet; empty when neither is there. */
    static Optional<String> coreCss(StyleStores stores, boolean prettify) {
        String css = stores.find(CORE_STORE)
                .map(store -> stylesheet(store, prettify))
                .orElse("");
        if (prettify) {
            css = CORE_BANNER + css;
        }
        return css.isEmpty() ? Optional.empty() : Optional.of(css);
    }

    /** Every other store with CSS, handle to stylesheet, in store creation order. */
    static Map<String, String> otherStores(StyleStores stores, boolean prettify) {
        Map<String, String> out = new LinkedHashMap<>();
        for (String name : stores.names()) {
            if (name.equals(CORE_STORE)) {
                continue;
            }
            Optional<StyleStore> store = stores.find(name);
            if (store.isEmpty()) {
                continue;
            }
            String css = stylesheet(store.get(), prettify);
            if (!css.isEmpty()) {
                out.put(STORE_HANDLE_PREFIX + name, css);
            }
        }
        return out;
    }

    private static String stylesheet(StyleStore store, boolean prettify) {
        return StyleEngine.stylesheetFromStore(
                store, StylesheetOptions.defaults().withPrettify(prettify));
    }

    /**
     * The markup of an inline-only style: the tag with the id {@code {handle}-inline-css}, the inline CSS strings
     * joined with newlines, the {@code sourceURL} comment naming the handle rawurlencoded, and the closing tag; each
     * on its own line. Nothing when there is no CSS.
     */
    static String inlineStyleTag(String handle, List<String> css) {
        Objects.requireNonNull(handle, "handle");
        if (css.isEmpty()) {
            return "";
        }
        String id = handle + "-inline-css";
        StringBuilder out = new StringBuilder();
        out.append("<style id=\"").append(escapeAttribute(id)).append("\">\n");
        out.append(StyleText.escape(String.join("\n", css)));
        out.append("\n/*# sourceURL=").append(rawUrlEncode(handle)).append("-inline-css */\n</style>\n");
        return out.toString();
    }

    /**
     * The data {@code wp_add_inline_style} keeps of {@code css}: text that holds {@code </style>} (any ASCII case)
     * loses a wrapping style tag, from the first {@code <style…>} to the last {@code </style>}, and is trimmed as
     * PHP trims; {@code ""} and {@code "0"} are nothing.
     */
    static Optional<String> inlineData(String css) {
        String data = css;
        int lastCloser = lastIndexIgnoreCase(css, STYLE_CLOSER);
        if (lastCloser >= 0) {
            data = Formatting.phpTrim(withoutStyleTag(css, lastCloser));
        }
        return data.isEmpty() || data.equals("0") ? Optional.empty() : Optional.of(data);
    }

    /** Whether {@code css} holds a {@code </style>}, which WordPress reports as a misuse of inline styles. */
    static boolean hasStyleCloser(String css) {
        return lastIndexIgnoreCase(css, STYLE_CLOSER) >= 0;
    }

    /** {@code css} without the first {@code <style…>} and the closer at {@code lastCloser}, as the regex would cut. */
    private static String withoutStyleTag(String css, int lastCloser) {
        int from = 0;
        while (true) {
            int open = indexIgnoreCase(css, STYLE_OPENER, from);
            if (open < 0) {
                return css;
            }
            int end = css.indexOf('>', open + STYLE_OPENER.length());
            if (end < 0) {
                return css;
            }
            if (end < lastCloser) {
                return css.substring(0, open)
                        + css.substring(end + 1, lastCloser)
                        + css.substring(lastCloser + STYLE_CLOSER.length());
            }
            from = open + 1;
        }
    }

    private static int indexIgnoreCase(String text, String ascii, int from) {
        int last = text.length() - ascii.length();
        for (int i = from; i <= last; i++) {
            if (regionMatchesIgnoreCase(text, i, ascii)) {
                return i;
            }
        }
        return -1;
    }

    private static int lastIndexIgnoreCase(String text, String ascii) {
        for (int i = text.length() - ascii.length(); i >= 0; i--) {
            if (regionMatchesIgnoreCase(text, i, ascii)) {
                return i;
            }
        }
        return -1;
    }

    private static boolean regionMatchesIgnoreCase(String text, int at, String ascii) {
        for (int k = 0; k < ascii.length(); k++) {
            char c = text.charAt(at + k);
            if (c >= 'A' && c <= 'Z') {
                c = (char) (c + ('a' - 'A'));
            }
            if (c != ascii.charAt(k)) {
                return false;
            }
        }
        return true;
    }

    /** The bare tag {@code wp_enqueue_block_support_styles} prints: no id, the CSS escaped, a newline after. */
    static String supportStyleTag(String css) {
        return "<style>" + StyleText.escape(css) + "</style>\n";
    }

    /** The five characters the HTML API escapes in an attribute value it writes. */
    static String escapeAttribute(String value) {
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
