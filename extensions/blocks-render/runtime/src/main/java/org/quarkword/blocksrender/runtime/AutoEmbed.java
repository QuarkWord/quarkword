package org.quarkword.blocksrender.runtime;

import java.util.Map;
import java.util.Objects;
import java.util.function.UnaryOperator;
import org.quarkword.lib.wpformatting.Formatting;

/**
 * WordPress's {@code WP_Embed::autoembed}: URLs that stand alone become embeds. Line feeds inside markup (tags,
 * comments) are first hidden behind a placeholder so that they cannot end a line. Then, only when the text has
 * {@code http://} or {@code https://} (any case) at its start or after white space or {@code >}:
 *
 * <ol>
 *   <li>every line made of optional white space, an {@code http(s)://} URL (a run of characters other than white
 *       space, {@code <}, {@code >} and {@code "}) and optional white space has its URL replaced, the white space
 *       kept (the white space before the URL may span lines; the one after it reaches the last line end it holds);
 *   <li>every {@code <p>} or {@code <p ...>} (any case) holding only optional white space, such a URL and optional
 *       white space before {@code </p>} has its URL replaced.
 * </ol>
 *
 * Every placeholder becomes a line feed again, whatever put it there. White space is ASCII's (space, tab, line feed,
 * vertical tab, form feed, carriage return). The scans are linear.
 */
final class AutoEmbed {

    /** WordPress's stand-in for a line feed inside markup. */
    static final String LINE_BREAK = "<!-- wp-line-break -->";

    private AutoEmbed() {}

    /** {@code autoembed(content)}, each URL found replaced by {@code embed.apply(url)}. */
    static String apply(String content, UnaryOperator<String> embed) {
        Objects.requireNonNull(content, "content");
        Objects.requireNonNull(embed, "embed");
        String text = Formatting.replaceInHtmlTags(content, Map.of("\n", LINE_BREAK));
        if (hasCandidate(text)) {
            text = ownLines(text, embed);
            text = ownParagraphs(text, embed);
        }
        return text.indexOf(LINE_BREAK) < 0 ? text : text.replace(LINE_BREAK, "\n");
    }

    /** Whether {@code http://} or {@code https://} (any case) starts the text or follows white space or {@code >}. */
    static boolean hasCandidate(String text) {
        int n = text.length();
        for (int i = 0; i < n; i++) {
            char c = text.charAt(i);
            if ((c == 'h' || c == 'H') && (i == 0 || space(text.charAt(i - 1)) || text.charAt(i - 1) == '>')) {
                if (schemeEnd(text, i) > 0) {
                    return true;
                }
            }
        }
        return false;
    }

    /** The URLs alone on their lines. */
    private static String ownLines(String text, UnaryOperator<String> embed) {
        int n = text.length();
        StringBuilder out = null;
        int copied = 0;
        int p = 0;
        while (p < n) {
            int q = p;
            while (q < n && space(text.charAt(q))) {
                q++;
            }
            int urlEnd = urlEnd(text, q);
            if (urlEnd > 0) {
                int w = urlEnd;
                while (w < n && space(text.charAt(w))) {
                    w++;
                }
                int k = -1;
                if (w == n) {
                    k = n;
                } else {
                    for (int j = w - 1; j >= urlEnd; j--) {
                        if (text.charAt(j) == '\n') {
                            k = j;
                            break;
                        }
                    }
                }
                if (k >= 0) {
                    if (out == null) {
                        out = new StringBuilder(n + 64);
                    }
                    out.append(text, copied, q)
                            .append(embed.apply(text.substring(q, urlEnd)))
                            .append(text, urlEnd, k);
                    copied = k;
                    if (k == n) {
                        break;
                    }
                    // the next match may start where this one ended when a line feed precedes it
                    p = text.charAt(k - 1) == '\n' ? k : k + 1;
                    continue;
                }
            }
            // every line start up to q leads to the same URL and fails the same way
            int feed = text.indexOf('\n', q);
            if (feed < 0) {
                break;
            }
            p = feed + 1;
        }
        if (out == null) {
            return text;
        }
        return out.append(text, copied, n).toString();
    }

    /** The URLs alone in a paragraph. */
    private static String ownParagraphs(String text, UnaryOperator<String> embed) {
        int n = text.length();
        StringBuilder out = null;
        int copied = 0;
        int from = 0;
        int nextGt = -1;
        int checkedGt = -1;
        boolean checkedMatch = false;
        int at;
        while ((at = indexOfP(text, from)) >= 0) {
            int i = at + 2;
            int gt;
            if (i < n && text.charAt(i) == '>') {
                gt = i;
            } else if (i < n && text.charAt(i) == ' ') {
                if (nextGt < i) {
                    nextGt = text.indexOf('>', i);
                    if (nextGt < 0) {
                        break;
                    }
                }
                gt = nextGt;
            } else {
                from = at + 1;
                continue;
            }
            if (gt == checkedGt && !checkedMatch) {
                from = at + 1;
                continue;
            }
            int q = gt + 1;
            while (q < n && space(text.charAt(q))) {
                q++;
            }
            int urlEnd = urlEnd(text, q);
            int w = urlEnd;
            if (urlEnd > 0) {
                while (w < n && space(text.charAt(w))) {
                    w++;
                }
            }
            boolean match = urlEnd > 0 && regionMatchesIgnoreCase(text, w, "</p>");
            checkedGt = gt;
            checkedMatch = match;
            if (!match) {
                from = at + 1;
                continue;
            }
            if (out == null) {
                out = new StringBuilder(n + 64);
            }
            out.append(text, copied, q)
                    .append(embed.apply(text.substring(q, urlEnd)))
                    .append(text, urlEnd, w + 4);
            copied = w + 4;
            from = w + 4;
            checkedGt = -1;
        }
        if (out == null) {
            return text;
        }
        return out.append(text, copied, n).toString();
    }

    /** The next {@code <p} (any case) at or after {@code from}, or -1. */
    private static int indexOfP(String text, int from) {
        int n = text.length() - 1;
        for (int i = Math.max(from, 0); i < n; i++) {
            if (text.charAt(i) == '<') {
                char c = text.charAt(i + 1);
                if (c == 'p' || c == 'P') {
                    return i;
                }
            }
        }
        return -1;
    }

    /**
     * The end of the URL at {@code at}: {@code http://} or {@code https://} (any case) followed by at least one
     * character other than white space, {@code <}, {@code >} and {@code "}, taken as far as they go; -1 when there is
     * none.
     */
    private static int urlEnd(String text, int at) {
        int start = schemeEnd(text, at);
        if (start < 0) {
            return -1;
        }
        int n = text.length();
        int end = start;
        while (end < n && urlChar(text.charAt(end))) {
            end++;
        }
        return end > start ? end : -1;
    }

    /** The index after {@code http://} or {@code https://} (any case) at {@code at}, or -1. */
    private static int schemeEnd(String text, int at) {
        if (!regionMatchesIgnoreCase(text, at, "http")) {
            return -1;
        }
        int i = at + 4;
        if (i < text.length() && (text.charAt(i) == 's' || text.charAt(i) == 'S')) {
            i++;
        }
        return text.startsWith("://", i) ? i + 3 : -1;
    }

    private static boolean urlChar(char c) {
        return !space(c) && c != '<' && c != '>' && c != '"';
    }

    /** ASCII white space as a byte-mode {@code \s} reads it: space, tab, LF, VT, FF, CR. */
    static boolean space(char c) {
        return c == ' ' || c == '\t' || c == '\n' || c == '\u000B' || c == '\f' || c == '\r';
    }

    private static boolean regionMatchesIgnoreCase(String text, int at, String part) {
        if (at < 0 || at > text.length() - part.length()) {
            return false;
        }
        for (int i = 0; i < part.length(); i++) {
            char c = text.charAt(at + i);
            if (c >= 'A' && c <= 'Z') {
                c = (char) (c + ('a' - 'A'));
            }
            if (c != part.charAt(i)) {
                return false;
            }
        }
        return true;
    }
}
