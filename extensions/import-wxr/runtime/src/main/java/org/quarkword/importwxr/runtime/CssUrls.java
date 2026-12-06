package org.quarkword.importwxr.runtime;

import java.util.function.UnaryOperator;

/**
 * The {@code url(…)} values of a CSS declaration list (a {@code style} attribute), read as CSS reads its tokens:
 *
 * <ul>
 *   <li>{@code url(} inside a string or a comment is not a URL;
 *   <li>the function name may be written with escapes ({@code u\72l(}) and in any case; {@code xurl(}, {@code -url(},
 *       {@code 1url(}, {@code #url(} and {@code url (} are other tokens;
 *   <li>the value is an unquoted URL or a string, with its escapes decoded; the end of the text closes an open string,
 *       an open {@code url(} and an open comment;
 *   <li>an unquoted value holding a space, a quote, {@code (} or a control character is no URL, and neither is a string
 *       broken by a line break.
 * </ul>
 *
 * <p>A changed value is written as a double-quoted string in place of the old value, {@code url("…")}, with a backslash
 * as {@code \5C }; everything else is kept, missing closers included. Linear in the text.
 */
final class CssUrls {

    private CssUrls() {}

    /** The text with each URL passed through {@code rewrite} (null keeps it), or null when nothing changed. */
    static String rewrite(String css, UnaryOperator<String> rewrite) {
        Scan scan = new Scan(css, rewrite);
        scan.run();
        return scan.out == null
                ? null
                : scan.out.append(css, scan.copied, css.length()).toString();
    }

    private static final class Scan {
        private final String css;
        private final int n;
        private final UnaryOperator<String> rewrite;
        private final StringBuilder value = new StringBuilder();
        StringBuilder out;
        int copied;

        Scan(String css, UnaryOperator<String> rewrite) {
            this.css = css;
            this.n = css.length();
            this.rewrite = rewrite;
        }

        void run() {
            int i = 0;
            while (i < n) {
                char c = css.charAt(i);
                if (c == '/' && i + 1 < n && css.charAt(i + 1) == '*') {
                    int end = css.indexOf("*/", i + 2);
                    i = end < 0 ? n : end + 2;
                } else if (c == '"' || c == '\'') {
                    i = Math.abs(string(i));
                } else if (isDigit(c) || (c == '.' && i + 1 < n && isDigit(css.charAt(i + 1)))) {
                    // a number takes the name that follows as its unit: 1url( is no function
                    i = name(number(i));
                } else if (c == '#' || c == '@') {
                    i = i + 1 < n && (isNameChar(css.charAt(i + 1)) || validEscape(i + 1)) ? name(i + 1) : i + 1;
                } else if (startsIdentifier(i)) {
                    value.setLength(0);
                    int end = name(i);
                    if (end < n && css.charAt(end) == '(') {
                        i = isUrl(value) ? url(end + 1) : end + 1;
                    } else {
                        i = end;
                    }
                } else {
                    i++;
                }
            }
        }

        /** After {@code url(}: reads the value and rewrites it; returns where scanning goes on. */
        private int url(int from) {
            int p = from;
            while (p < n && isSpace(css.charAt(p))) {
                p++;
            }
            if (p < n && (css.charAt(p) == '"' || css.charAt(p) == '\'')) {
                int end = string(p);
                if (end < 0) {
                    return -end;
                }
                replace(p, end);
                return end;
            }
            value.setLength(0);
            int k = p;
            while (k < n) {
                char c = css.charAt(k);
                if (c == ')') {
                    break;
                }
                if (isSpace(c)) {
                    int after = k;
                    while (after < n && isSpace(css.charAt(after))) {
                        after++;
                    }
                    if (after < n && css.charAt(after) != ')') {
                        return badUrl(after);
                    }
                    break;
                }
                if (c == '"' || c == '\'' || c == '(' || isNonPrintable(c)) {
                    return badUrl(k);
                }
                if (c == '\\') {
                    if (!validEscape(k)) {
                        return badUrl(k);
                    }
                    k = escape(k, value);
                } else {
                    value.append(c);
                    k++;
                }
            }
            replace(p, k);
            return k;
        }

        /** The rest of a value that is no URL, up to its closing parenthesis. */
        private int badUrl(int from) {
            int k = from;
            while (k < n) {
                char c = css.charAt(k);
                if (c == ')') {
                    return k + 1;
                }
                k = c == '\\' && validEscape(k) ? escape(k, null) : k + 1;
            }
            return n;
        }

        /** Passes the value read into {@link #value} through the rewrite and replaces {@code css[start, end)}. */
        private void replace(int start, int end) {
            String old = value.toString();
            String replaced = rewrite.apply(old);
            if (replaced == null || replaced.equals(old)) {
                return;
            }
            if (out == null) {
                out = new StringBuilder(n + 16);
            }
            out.append(css, copied, start).append('"');
            for (int k = 0; k < replaced.length(); k++) {
                char c = replaced.charAt(k);
                if (c == '\\') {
                    out.append("\\5C ");
                } else if (c == '"') {
                    out.append("\\22 ");
                } else if (c == '\n') {
                    out.append("\\A ");
                } else {
                    out.append(c);
                }
            }
            out.append('"');
            copied = end;
        }

        /**
         * Reads the string that opens at {@code at} into {@link #value}. Returns where it ends: after its closing quote,
         * or the end of the text; negated, the offset of the line break that broke it (which is not part of it).
         */
        private int string(int at) {
            char quote = css.charAt(at);
            value.setLength(0);
            int k = at + 1;
            while (k < n) {
                char c = css.charAt(k);
                if (c == quote) {
                    return k + 1;
                }
                if (isNewline(c)) {
                    return -k;
                }
                if (c != '\\') {
                    value.append(c);
                    k++;
                } else if (k + 1 >= n) {
                    // a backslash at the very end reads as U+FFFD, as WordPress reads it
                    value.append('\uFFFD');
                    k++;
                } else if (isNewline(css.charAt(k + 1))) {
                    // an escaped line break continues the string and adds nothing
                    k += css.charAt(k + 1) == '\r' && k + 2 < n && css.charAt(k + 2) == '\n' ? 3 : 2;
                } else {
                    k = escape(k, value);
                }
            }
            return n;
        }

        /** Reads name characters and escapes from {@code at} into {@link #value}; returns where the name ends. */
        private int name(int at) {
            int k = at;
            while (k < n) {
                char c = css.charAt(k);
                if (isNameChar(c)) {
                    value.append(c);
                    k++;
                } else if (c == '\\' && validEscape(k)) {
                    k = escape(k, value);
                } else {
                    break;
                }
            }
            return k;
        }

        /** Skips the digits, fraction and exponent of a number; what follows may be its unit. */
        private int number(int at) {
            int k = at;
            while (k < n && isDigit(css.charAt(k))) {
                k++;
            }
            if (k + 1 < n && css.charAt(k) == '.' && isDigit(css.charAt(k + 1))) {
                k += 2;
                while (k < n && isDigit(css.charAt(k))) {
                    k++;
                }
            }
            if (k + 1 < n && (css.charAt(k) == 'e' || css.charAt(k) == 'E')) {
                int digits = css.charAt(k + 1) == '+' || css.charAt(k + 1) == '-' ? k + 2 : k + 1;
                if (digits < n && isDigit(css.charAt(digits))) {
                    k = digits;
                    while (k < n && isDigit(css.charAt(k))) {
                        k++;
                    }
                }
            }
            return k;
        }

        private boolean startsIdentifier(int at) {
            char c = css.charAt(at);
            if (c == '-') {
                if (at + 1 >= n) {
                    return false;
                }
                char next = css.charAt(at + 1);
                return isNameStart(next) || next == '-' || validEscape(at + 1);
            }
            return isNameStart(c) || (c == '\\' && validEscape(at));
        }

        /** A backslash at {@code at} that is not followed by a line break. */
        private boolean validEscape(int at) {
            return at < n && css.charAt(at) == '\\' && (at + 1 >= n || !isNewline(css.charAt(at + 1)));
        }

        /**
         * Decodes the escape at {@code at} (a backslash) into {@code into} (null to skip it): up to six hex digits and
         * one following whitespace as a code point (zero, a surrogate or past U+10FFFF as U+FFFD), the end of the text
         * as U+FFFD, any other character as itself. Returns where the escape ends.
         */
        private int escape(int at, StringBuilder into) {
            int k = at + 1;
            if (k >= n) {
                if (into != null) {
                    into.append('\uFFFD');
                }
                return n;
            }
            char c = css.charAt(k);
            if (hex(c) < 0) {
                if (into != null) {
                    into.append(c);
                }
                return k + 1;
            }
            int code = 0;
            int digits = 0;
            while (k < n && digits < 6 && hex(css.charAt(k)) >= 0) {
                code = code * 16 + hex(css.charAt(k));
                k++;
                digits++;
            }
            if (k + 1 < n && css.charAt(k) == '\r' && css.charAt(k + 1) == '\n') {
                k += 2;
            } else if (k < n && isSpace(css.charAt(k))) {
                k++;
            }
            if (into != null) {
                boolean invalid = code == 0 || (code >= 0xD800 && code <= 0xDFFF) || code > 0x10FFFF;
                into.appendCodePoint(invalid ? 0xFFFD : code);
            }
            return k;
        }
    }

    private static boolean isUrl(CharSequence name) {
        return name.length() == 3
                && (name.charAt(0) | 0x20) == 'u'
                && (name.charAt(1) | 0x20) == 'r'
                && (name.charAt(2) | 0x20) == 'l';
    }

    private static int hex(char c) {
        return c < 0x80 ? Character.digit(c, 16) : -1;
    }

    private static boolean isDigit(char c) {
        return c >= '0' && c <= '9';
    }

    private static boolean isNameStart(char c) {
        return WebUrl.isAsciiAlpha(c) || c == '_' || c >= 0x80;
    }

    private static boolean isNameChar(char c) {
        return isNameStart(c) || isDigit(c) || c == '-';
    }

    private static boolean isNewline(char c) {
        return c == '\n' || c == '\r' || c == '\f';
    }

    private static boolean isSpace(char c) {
        return c == ' ' || c == '\t' || isNewline(c);
    }

    private static boolean isNonPrintable(char c) {
        return c <= 0x08 || c == 0x0B || (c >= 0x0E && c <= 0x1F) || c == 0x7F;
    }
}
