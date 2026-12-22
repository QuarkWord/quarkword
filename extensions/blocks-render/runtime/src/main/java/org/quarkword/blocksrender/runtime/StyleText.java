package org.quarkword.blocksrender.runtime;

import java.util.Objects;

/**
 * The text of a {@code <style>} element as WordPress writes it: a {@code </style} inside the CSS, in any ASCII case,
 * would end the element early, so its {@code <} and {@code /} are written as the CSS escapes {@code \3c} and
 * {@code \2f}. Everything else, the letters of the matched closer included, is kept as it is.
 */
public final class StyleText {

    private static final String CLOSER = "</style";
    private static final String ESCAPED = "\\3c\\2f";

    private StyleText() {}

    /** {@code css} with every {@code </style}, in any ASCII case, written as {@code \3c\2f} and the rest of it. */
    public static String escape(String css) {
        Objects.requireNonNull(css, "css");
        int first = indexOfCloser(css, 0);
        if (first < 0) {
            return css;
        }
        StringBuilder out = new StringBuilder(css.length() + 16);
        int from = 0;
        int at = first;
        while (at >= 0) {
            out.append(css, from, at).append(ESCAPED);
            from = at + 2;
            at = indexOfCloser(css, at + CLOSER.length());
        }
        out.append(css, from, css.length());
        return out.toString();
    }

    private static int indexOfCloser(String css, int from) {
        int last = css.length() - CLOSER.length();
        for (int i = css.indexOf('<', from); i >= 0 && i <= last; i = css.indexOf('<', i + 1)) {
            if (matchesCloser(css, i)) {
                return i;
            }
        }
        return -1;
    }

    private static boolean matchesCloser(String css, int at) {
        for (int k = 0; k < CLOSER.length(); k++) {
            char c = css.charAt(at + k);
            if (c >= 'A' && c <= 'Z') {
                c = (char) (c + ('a' - 'A'));
            }
            if (c != CLOSER.charAt(k)) {
                return false;
            }
        }
        return true;
    }
}
