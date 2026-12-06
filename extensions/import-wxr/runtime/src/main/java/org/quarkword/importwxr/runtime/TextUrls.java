package org.quarkword.importwxr.runtime;

import org.quarkword.lib.wpkses.HtmlDecoder;

/**
 * Finds the URLs under the base in the raw text of one HTML text node and replaces each URL's span, keeping every other
 * byte of the node, its character references included.
 *
 * <p>The text is read decoded. A URL is {@code scheme://…}, {@code //…} or, when the base host is a public domain,
 * that host written without a scheme ({@code example.com/old/x}) after a character that cannot end a host name. Its host
 * ends at the first character that cannot be in a host name; its path, when one follows, runs to the first whitespace
 * (no-break spaces included), {@code <}, {@code >}, {@code "}, {@code '} or {@code ]}. Trailing punctuation such as
 * {@code . , ; : ! ?} is not part of it, and neither is a final {@code )}. URLs with credentials are left. Linear in the
 * text: each URL found is consumed before the search goes on.
 */
final class TextUrls {

    private static final String TRAILING = "({[\\`!;:'\",.?«»“”‘’";
    private static final int MAX_SCHEME = 32;
    /** Longer than the longest named character reference ({@code &CounterClockwiseContourIntegral;}). */
    private static final int NAMED_WINDOW = 40;

    private TextUrls() {}

    /** The rewritten raw text, or null when nothing changed. */
    static String rewrite(String raw, UrlMapping mapping) {
        String host = mapping.hostAnchor();
        // character references may spell the slashes or the host, so the quick look is at the decoded text
        Decoded decoded = raw.indexOf('&') >= 0 ? Decoded.of(raw) : null;
        String text = decoded == null ? raw : decoded.text;
        if (text.indexOf("//") < 0 && (host == null || Search.indexOfIgnoreCase(text, host, 0) < 0)) {
            return null;
        }
        Run run = new Run();
        StringBuilder out = null;
        int copied = 0;
        int pos = 0;
        int n = text.length();
        int nextSlashes = text.indexOf("//");
        int nextHost = host == null ? -1 : Search.indexOfIgnoreCase(text, host, 0);
        while (pos < n) {
            if (nextSlashes >= 0 && nextSlashes < pos) {
                nextSlashes = text.indexOf("//", pos);
            }
            if (nextHost >= 0 && nextHost < pos) {
                nextHost = Search.indexOfIgnoreCase(text, host, pos);
            }
            if (nextSlashes < 0 && nextHost < 0) {
                break;
            }
            int start;
            int anchorEnd;
            UrlMapping.TextForm form;
            if (nextSlashes >= 0 && (nextHost < 0 || nextSlashes < nextHost)) {
                int a = nextSlashes;
                start = a;
                form = UrlMapping.TextForm.PROTOCOL_RELATIVE;
                if (a > 0 && text.charAt(a - 1) == ':') {
                    int k = a - 1;
                    while (k > pos && a - 1 - k < MAX_SCHEME && WebUrl.isAsciiAlpha(text.charAt(k - 1))) {
                        k--;
                    }
                    if (k < a - 1) {
                        start = k;
                        form = UrlMapping.TextForm.SCHEME;
                    }
                }
                anchorEnd = a + 2;
            } else {
                int h = nextHost;
                anchorEnd = h + host.length();
                if ((h > 0 && continuesHost(text.codePointBefore(h))) || !hostEndsAt(text, anchorEnd)) {
                    pos = h + 1;
                    continue;
                }
                start = h;
                form = UrlMapping.TextForm.HOST;
            }
            long ends = urlEnd(text, anchorEnd, form == UrlMapping.TextForm.HOST, run);
            int end = (int) ends;
            int escapeInHost = (int) (ends >> 32);
            pos = Math.max(end, anchorEnd);
            if (end == anchorEnd && form != UrlMapping.TextForm.HOST) {
                continue;
            }
            String replacement = mapping.text(candidate(text, start, end), form);
            if (replacement == null && escapeInHost > anchorEnd) {
                // a host that does not parse with its percent-escapes ends before the first of them
                end = withoutTrailing(text, anchorEnd, escapeInHost, true);
                replacement = end > anchorEnd ? mapping.text(candidate(text, start, end), form) : null;
            }
            if (replacement == null) {
                continue;
            }
            pos = end;
            int rawStart = decoded == null ? start : decoded.rawAt(start);
            int rawEnd = decoded == null ? end : decoded.rawAt(end);
            if (rawStart < copied || rawEnd < rawStart) {
                continue;
            }
            if (out == null) {
                out = new StringBuilder(raw.length() + 16);
            }
            out.append(raw, copied, rawStart);
            appendEscaped(out, replacement);
            copied = rawEnd;
        }
        if (out == null) {
            return null;
        }
        return out.append(raw, copied, raw.length()).toString();
    }

    /** The URL text as it is parsed: NUL is not part of a text node's text. */
    private static String candidate(String text, int start, int end) {
        String url = text.substring(start, end);
        return url.indexOf('\u0000') < 0 ? url : url.replace("\u0000", "");
    }

    /**
     * The run of characters an authority can lie in: from {@link #start} to the next terminator, {@code /}, {@code ?}
     * or {@code #} at {@link #end}, with its last {@code @}. Kept between URLs, so text that repeats the base host in
     * one long run ("host!host!host!…") is still read once.
     */
    private static final class Run {
        int start = -1;
        int end;
        int lastAt;
    }

    /**
     * Where the URL ends whose authority starts at {@code from} (for a bare host: whose host ends there), in the low
     * half; in the high half, the offset of the first percent-escape taken into the host, 0 for none.
     *
     * <p>The host is a run of host-name characters; an optional {@code :port} of 1 to 5 digits follows. A path, query or
     * fragment must start right there with {@code /}, {@code ?} or {@code #}, and runs to the next terminator; anything
     * else ends the URL after the host, so in "http://example.com。" or "http://example.com!x/y" the URL is the origin.
     * An authority with credentials is taken whole and left to the parser.
     */
    private static long urlEnd(String text, int from, boolean afterHost, Run run) {
        int n = text.length();
        if (run.start < 0 || from < run.start || from > run.end) {
            // each run is scanned once, however many URLs are found in it
            int scan = from;
            run.start = from;
            run.lastAt = -1;
            while (scan < n) {
                char c = text.charAt(scan);
                if (isTerminator(c) || c == '/' || c == '?' || c == '#') {
                    break;
                }
                if (c == '@') {
                    run.lastAt = scan;
                }
                scan++;
            }
            run.end = scan;
        }
        int authorityEnd = run.end;
        int lastAt = run.lastAt >= from ? run.lastAt : -1;
        int hostEnd = from;
        int escape = 0;
        if (!afterHost) {
            if (lastAt >= 0 && lastAt + 1 < authorityEnd && hostChars(text, lastAt + 1, authorityEnd) > 0) {
                hostEnd = authorityEnd;
            } else {
                while (hostEnd < authorityEnd) {
                    int step = hostChars(text, hostEnd, authorityEnd);
                    if (step == 0) {
                        break;
                    }
                    if (text.charAt(hostEnd) == '%' && escape == 0) {
                        escape = hostEnd;
                    }
                    hostEnd += step;
                }
            }
        }
        int portEnd = hostEnd;
        if (portEnd < authorityEnd && text.charAt(portEnd) == ':') {
            int digits = portEnd + 1;
            while (digits < authorityEnd && WebUrl.isAsciiDigit(text.charAt(digits))) {
                digits++;
            }
            if (digits > portEnd + 1 && digits - portEnd - 1 <= 5) {
                portEnd = digits;
            }
        }
        if (portEnd < authorityEnd) {
            return ((long) escape << 32) | withoutTrailing(text, from, portEnd, true);
        }
        int end = authorityEnd;
        while (end < n && !isTerminator(text.charAt(end))) {
            end++;
        }
        return ((long) escape << 32) | withoutTrailing(text, from, end, end == authorityEnd);
    }

    /**
     * The end of a URL without the punctuation that trails it, and without one closing parenthesis; a URL that is only
     * an origin does not end in a hyphen either.
     */
    private static int withoutTrailing(String text, int from, int end, boolean originOnly) {
        while (end > from
                && (TRAILING.indexOf(text.charAt(end - 1)) >= 0 || (originOnly && text.charAt(end - 1) == '-'))) {
            end--;
        }
        if (end > from && text.charAt(end - 1) == ')') {
            end--;
        }
        return end;
    }

    /**
     * How many chars the host-name character at {@code at} takes; 0 when a host name cannot go on there. Host-name
     * characters are letters, digits, combining marks, {@code -}, {@code .}, symbols such as emoji, and percent-escapes.
     */
    private static int hostChars(String text, int at, int limit) {
        char c = text.charAt(at);
        if (c == '%') {
            boolean escape = at + 2 < limit
                    && Character.digit(text.charAt(at + 1), 16) >= 0
                    && Character.digit(text.charAt(at + 2), 16) >= 0;
            return escape ? 3 : 0;
        }
        int codePoint = text.codePointAt(at);
        return isHostNameChar(codePoint) ? Math.min(Character.charCount(codePoint), limit - at) : 0;
    }

    /** A character of a host name written after {@code //}: a letter, a number, a mark, a symbol, {@code -} or {@code .}. */
    private static boolean isHostNameChar(int codePoint) {
        if (codePoint < 0x80) {
            return WebUrl.isAsciiAlpha((char) codePoint)
                    || WebUrl.isAsciiDigit((char) codePoint)
                    || codePoint == '-'
                    || codePoint == '.';
        }
        return switch (Character.getType(codePoint)) {
            case Character.UPPERCASE_LETTER,
                    Character.LOWERCASE_LETTER,
                    Character.TITLECASE_LETTER,
                    Character.MODIFIER_LETTER,
                    Character.OTHER_LETTER,
                    Character.NON_SPACING_MARK,
                    Character.COMBINING_SPACING_MARK,
                    Character.ENCLOSING_MARK,
                    Character.DECIMAL_DIGIT_NUMBER,
                    Character.LETTER_NUMBER,
                    Character.OTHER_NUMBER,
                    Character.OTHER_SYMBOL -> true;
            default -> false;
        };
    }

    /**
     * A character that joins a bare host to the word it stands in, as WordPress reads it: a letter, a number, a
     * non-spacing mark or connector punctuation such as {@code _}, in any plane.
     */
    private static boolean isWordChar(int codePoint) {
        return switch (Character.getType(codePoint)) {
            case Character.UPPERCASE_LETTER,
                    Character.LOWERCASE_LETTER,
                    Character.TITLECASE_LETTER,
                    Character.MODIFIER_LETTER,
                    Character.OTHER_LETTER,
                    Character.NON_SPACING_MARK,
                    Character.DECIMAL_DIGIT_NUMBER,
                    Character.LETTER_NUMBER,
                    Character.OTHER_NUMBER,
                    Character.CONNECTOR_PUNCTUATION -> true;
            default -> false;
        };
    }

    /** Whitespace of any kind, {@code <} and {@code >} end a URL, and so do {@code "}, {@code '} and {@code ]}. */
    private static boolean isTerminator(char c) {
        return c == ' '
                || (c >= 0x09 && c <= 0x0D)
                || c == 0x85
                || Character.isSpaceChar(c)
                || c == '<'
                || c == '>'
                || c == '"'
                || c == '\''
                || c == ']';
    }

    /**
     * A character that, right before the bare host, makes it part of a longer host name, an address or another URL:
     * any host-name character, and {@code _ @ / : \ %}.
     */
    private static boolean continuesHost(int codePoint) {
        return isHostNameChar(codePoint)
                || codePoint == '_'
                || codePoint == '@'
                || codePoint == '/'
                || codePoint == ':'
                || codePoint == '\\'
                || codePoint == '%';
    }

    /**
     * Whether the bare host ends at {@code at}: not when a word character, {@code -} or {@code @} follows, nor a dot
     * with more of a name after it. A symbol such as an emoji ends a bare host, although it may be part of a host name
     * written after {@code //}: WordPress reads the two forms that way.
     */
    private static boolean hostEndsAt(String text, int at) {
        if (at >= text.length()) {
            return true;
        }
        int codePoint = text.codePointAt(at);
        if (codePoint == '-' || codePoint == '@' || isWordChar(codePoint)) {
            return false;
        }
        return codePoint != '.' || at + 1 >= text.length() || !isWordChar(text.codePointAt(at + 1));
    }

    /** The URL as text: {@code & < >} as character references. */
    private static void appendEscaped(StringBuilder out, String url) {
        for (int i = 0; i < url.length(); i++) {
            char c = url.charAt(i);
            switch (c) {
                case '&' -> out.append("&amp;");
                case '<' -> out.append("&lt;");
                case '>' -> out.append("&gt;");
                default -> out.append(c);
            }
        }
    }

    /** Text with its character references decoded, and where each decoded char came from in the raw text. */
    static final class Decoded {
        final String text;
        /** Raw offset of each decoded char, -1 inside a reference that decodes to several chars; one past the end. */
        private final int[] rawAt;

        private Decoded(String text, int[] rawAt) {
            this.text = text;
            this.rawAt = rawAt;
        }

        /** The raw offset of decoded offset {@code i}; -1 when it falls inside a reference. */
        int rawAt(int i) {
            return rawAt[i];
        }

        static Decoded of(String raw) {
            int n = raw.length();
            StringBuilder text = new StringBuilder(n);
            int[] rawAt = new int[n + 1];
            int i = 0;
            while (i < n) {
                char c = raw.charAt(i);
                if (c != '&') {
                    rawAt[text.length()] = i;
                    text.append(c);
                    i++;
                    continue;
                }
                int length = referenceLength(raw, i);
                String value = length == 1 ? "&" : HtmlDecoder.decodeText(raw.substring(i, i + length));
                rawAt[text.length()] = i;
                for (int k = 1; k < value.length(); k++) {
                    rawAt[text.length() + k] = -1;
                }
                text.append(value);
                i += length;
            }
            rawAt[text.length()] = n;
            return new Decoded(text.toString(), rawAt);
        }

        /** How many raw chars the reference at {@code at} (an {@code &}) takes; 1 when it is a plain {@code &}. */
        private static int referenceLength(String raw, int at) {
            int n = raw.length();
            if (at + 1 < n && raw.charAt(at + 1) == '#') {
                int j = at + 2;
                boolean hex = j < n && (raw.charAt(j) == 'x' || raw.charAt(j) == 'X');
                if (hex) {
                    j++;
                }
                int k = j;
                while (k < n && isDigit(raw.charAt(k), hex)) {
                    k++;
                }
                if (k == j) {
                    return 1;
                }
                if (k < n && raw.charAt(k) == ';') {
                    k++;
                }
                return k - at;
            }
            int limit = Math.min(n, at + NAMED_WINDOW);
            int nextAmp = raw.indexOf('&', at + 1);
            if (nextAmp >= 0 && nextAmp < limit) {
                limit = nextAmp;
            }
            String window = raw.substring(at, limit);
            String decoded = HtmlDecoder.decodeText(window);
            if (decoded.equals(window)) {
                return 1;
            }
            for (int length = 2; length <= window.length(); length++) {
                String tail = window.substring(length);
                if (decoded.endsWith(tail)
                        && HtmlDecoder.decodeText(window.substring(0, length))
                                .equals(decoded.substring(0, decoded.length() - tail.length()))) {
                    return length;
                }
            }
            return 1;
        }

        private static boolean isDigit(char c, boolean hex) {
            return (c >= '0' && c <= '9') || (hex && ((c >= 'a' && c <= 'f') || (c >= 'A' && c <= 'F')));
        }
    }

    /** Linear substring search. */
    static final class Search {

        private Search() {}

        /** The first index of {@code needle} in {@code text} at or after {@code from}, ASCII case-insensitive. */
        static int indexOfIgnoreCase(String text, String needle, int from) {
            int m = needle.length();
            if (m == 0) {
                return from;
            }
            int[] fail = new int[m];
            for (int i = 1, k = 0; i < m; i++) {
                while (k > 0 && lower(needle.charAt(i)) != lower(needle.charAt(k))) {
                    k = fail[k - 1];
                }
                if (lower(needle.charAt(i)) == lower(needle.charAt(k))) {
                    k++;
                }
                fail[i] = k;
            }
            for (int i = from, k = 0; i < text.length(); i++) {
                char c = lower(text.charAt(i));
                while (k > 0 && c != lower(needle.charAt(k))) {
                    k = fail[k - 1];
                }
                if (c == lower(needle.charAt(k))) {
                    k++;
                }
                if (k == m) {
                    return i - m + 1;
                }
            }
            return -1;
        }

        private static char lower(char c) {
            return c >= 'A' && c <= 'Z' ? (char) (c + 32) : c;
        }
    }
}
