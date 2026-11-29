package org.quarkword.lib.wpkses;

/**
 * WordPress's {@code esc_url}, in display context and in the "db" context of {@code esc_url_raw}, with the parts of
 * PHP's {@code parse_url} (through WordPress's {@code wp_parse_url}) that its bracket encoding reads. Every step is one
 * linear pass; no regular expressions.
 */
final class UrlEscaper {

    /** The ASCII punctuation a URL keeps; letters, digits and every character from U+0080 up are kept too. */
    private static final String URL_PUNCTUATION = "-~+_.?#=!&;,/:%@$|*'()[]";

    private UrlEscaper() {}

    /**
     * esc_url: {@code ""} for {@code ""}, for text that holds nothing a URL can keep, and when the protocol check
     * (through {@code kses}, with its protocols) changes the URL other than in letter case. Character references are
     * normalized and {@code &} and {@code '} encoded only for {@code display}; esc_url_raw leaves them as they are.
     */
    static String escape(String url, Kses kses, boolean display) {
        if (url.isEmpty()) {
            return "";
        }
        String kept = keepUrlCharacters(url);
        if (kept.isEmpty()) {
            return "";
        }
        String text = startsWithAsciiIgnoreCase(kept, "mailto:") ? kept : withoutEncodedBreaks(kept);
        text = text.replace(";//", "://");
        if (text.indexOf(':') < 0
                && (text.isEmpty() || "/#?".indexOf(text.charAt(0)) < 0)
                && !startsWithScriptName(text)) {
            text = "http://" + text;
        }
        if (display) {
            text = EntityNormalizer.normalize(text, false)
                    .replace("&amp;", "&#038;")
                    .replace("'", "&#039;");
        }
        if (text.indexOf('[') >= 0 || text.indexOf(']') >= 0) {
            text = encodeBracketsAfterAuthority(text);
        }
        if (text.charAt(0) == '/') {
            return text;
        }
        String checked = kses.badProtocol(text);
        return TextUtils.asciiLower(checked).equals(TextUtils.asciiLower(text)) ? checked : "";
    }

    /**
     * Leading space, TAB, LF, CR, NUL and VT removed, every other space written {@code %20}, and every character a
     * URL cannot hold dropped.
     */
    private static String keepUrlCharacters(String url) {
        int start = 0;
        while (start < url.length() && isLeadingTrim(url.charAt(start))) {
            start++;
        }
        StringBuilder out = new StringBuilder(url.length() - start + 16);
        for (int i = start; i < url.length(); i++) {
            char c = url.charAt(i);
            if (c == ' ') {
                out.append("%20");
            } else if (c >= 0x80 || TextUtils.isAsciiAlnum(c) || URL_PUNCTUATION.indexOf(c) >= 0) {
                out.append(c);
            }
        }
        return out.toString();
    }

    /** PHP's ltrim() characters. */
    private static boolean isLeadingTrim(char c) {
        return c == ' ' || c == '\t' || c == '\n' || c == '\r' || c == '\0' || c == 0x0B;
    }

    /**
     * Removes {@code %0d}, {@code %0D}, {@code %0a} and {@code %0A} until none is left. Removing one can form
     * another, and the order of removals does not change the result, so one pass that removes each as soon as it
     * is complete gives WordPress's answer.
     */
    private static String withoutEncodedBreaks(String text) {
        StringBuilder out = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            out.append(text.charAt(i));
            int n = out.length();
            if (n >= 3
                    && out.charAt(n - 3) == '%'
                    && out.charAt(n - 2) == '0'
                    && "dDaA".indexOf(out.charAt(n - 1)) >= 0) {
                out.setLength(n - 3);
            }
        }
        return out.length() == text.length() ? text : out.toString();
    }

    /** Whether the text starts with ASCII letters, digits or hyphens followed by {@code .php}, in any case. */
    private static boolean startsWithScriptName(String text) {
        int i = 0;
        while (i < text.length() && (TextUtils.isAsciiAlnum(text.charAt(i)) || text.charAt(i) == '-')) {
            i++;
        }
        return i > 0 && TextUtils.regionMatchesAsciiIgnoreCase(text, i, ".php");
    }

    private static boolean startsWithAsciiIgnoreCase(String text, String prefix) {
        return TextUtils.regionMatchesAsciiIgnoreCase(text, 0, prefix);
    }

    /**
     * Writes {@code [} and {@code ]} as {@code %5B} and {@code %5D} outside the URL's front: its scheme, user,
     * password, host and port as {@code wp_parse_url} reads them, joined again. As in WordPress, the front is cut
     * out of the whole text wherever it occurs, and what is left is replaced wherever it occurs.
     */
    private static String encodeBracketsAfterAuthority(String url) {
        Parts parts = wpParseUrl(url);
        StringBuilder front = new StringBuilder();
        if (parts != null && parts.scheme != null) {
            front.append(parts.scheme).append("://");
        } else if (url.charAt(0) == '/') {
            front.append("//");
        }
        if (parts != null) {
            if (parts.user != null) {
                front.append(parts.user);
            }
            if (parts.pass != null) {
                front.append(':').append(parts.pass);
            }
            if (parts.user != null || parts.pass != null) {
                front.append('@');
            }
            if (parts.host != null) {
                front.append(parts.host);
            }
            if (parts.port >= 0) {
                front.append(':').append(parts.port);
            }
        }
        String endDirty = front.isEmpty() ? url : url.replace(front, "");
        if (endDirty.isEmpty()) {
            return url;
        }
        String endClean = endDirty.replace("[", "%5B").replace("]", "%5D");
        return url.replace(endDirty, endClean);
    }

    /** The parts of a URL that the bracket encoding reads; a missing part is null (port: -1). */
    static final class Parts {
        String scheme;
        String user;
        String pass;
        String host;
        int port = -1;
    }

    /**
     * wp_parse_url: PHP's parse_url, after a placeholder scheme (and host, for a path) is put in front of a
     * protocol-relative URL or an absolute path and taken out of the result again; null when PHP gives false.
     */
    static Parts wpParseUrl(String url) {
        boolean unsetScheme = false;
        boolean unsetHost = false;
        String text = url;
        if (url.startsWith("//")) {
            unsetScheme = true;
            text = "placeholder:" + url;
        } else if (url.startsWith("/")) {
            unsetScheme = true;
            unsetHost = true;
            text = "placeholder://placeholder" + url;
        }
        Parts parts = parseUrl(text);
        if (parts != null) {
            if (unsetScheme) {
                parts.scheme = null;
            }
            if (unsetHost) {
                parts.host = null;
            }
        }
        return parts;
    }

    /** {@link #portThenHost} results that are not a host start. */
    private static final int FAILED = -2;

    private static final int PATH_ONLY = -1;

    /**
     * PHP 8.4's parse_url up to the end of the authority: scheme, user, password, host and port, or null where PHP
     * returns false. Path, query and fragment are not read. Lengths that PHP limits are counted in UTF-8 bytes.
     */
    static Parts parseUrl(String s) {
        Parts ret = new Parts();
        int ue = s.length();
        int colon = s.indexOf(':');
        int hostStart;
        if (colon > 0) {
            for (int p = 0; p < colon; p++) {
                char c = s.charAt(p);
                if (!isAsciiAlpha(c) && !TextUtils.isAsciiDigit(c) && c != '+' && c != '.' && c != '-') {
                    if (colon + 1 < ue && colon < firstOf(s, 0, ue, "?#")) {
                        return afterPort(s, ret, portThenHost(s, ret, 0, colon));
                    }
                    return s.startsWith("//") ? host(s, ret, 2) : ret;
                }
            }
            if (colon + 1 == ue) {
                ret.scheme = controlCharsReplaced(s.substring(0, colon));
                return ret;
            }
            if (s.charAt(colon + 1) != '/') {
                int p = colon + 1;
                while (p < ue && TextUtils.isAsciiDigit(s.charAt(p))) {
                    p++;
                }
                if ((p == ue || s.charAt(p) == '/') && p - colon < 7) {
                    return afterPort(s, ret, portThenHost(s, ret, 0, colon));
                }
                ret.scheme = controlCharsReplaced(s.substring(0, colon));
                return ret;
            }
            ret.scheme = controlCharsReplaced(s.substring(0, colon));
            if (colon + 2 >= ue || s.charAt(colon + 2) != '/') {
                return ret;
            }
            if (TextUtils.asciiLower(ret.scheme).equals("file") && colon + 3 < ue && s.charAt(colon + 3) == '/') {
                return ret;
            }
            hostStart = colon + 3;
        } else if (colon == 0) {
            return afterPort(s, ret, portThenHost(s, ret, 0, colon));
        } else if (s.startsWith("//")) {
            hostStart = 2;
        } else {
            return ret;
        }
        return host(s, ret, hostStart);
    }

    private static Parts afterPort(String s, Parts ret, int hostStart) {
        if (hostStart == FAILED) {
            return null;
        }
        return hostStart == PATH_ONLY ? ret : host(s, ret, hostStart);
    }

    /**
     * Reads a port of one to five digits after the colon at {@code colon} when the digits end the text or are
     * followed by '/'; then gives where the host starts (past a "//" at {@code start}, else at {@code start}),
     * {@link #PATH_ONLY} when the rest is a path, or {@link #FAILED} where PHP fails.
     */
    private static int portThenHost(String s, Parts ret, int start, int colon) {
        int p = colon + 1;
        int pp = p;
        while (pp < s.length() && pp - p < 6 && TextUtils.isAsciiDigit(s.charAt(pp))) {
            pp++;
        }
        boolean relative = s.startsWith("//", start);
        if (pp - p > 0 && pp - p < 6 && (pp == s.length() || s.charAt(pp) == '/')) {
            int port = Integer.parseInt(s, p, pp, 10);
            if (port > 65535) {
                return FAILED;
            }
            ret.port = port;
            return relative ? start + 2 : start;
        }
        if (p == pp && pp == s.length()) {
            return FAILED;
        }
        return relative ? start + 2 : PATH_ONLY;
    }

    /** The authority from {@code start}: user and password before the last '@', host, and port; null on failure. */
    private static Parts host(String s, Parts ret, int start) {
        int ue = s.length();
        int e = firstOf(s, start, ue, "/?#");
        int at = s.lastIndexOf('@', e - 1);
        if (at >= start) {
            int colon = s.indexOf(':', start);
            if (colon >= 0 && colon < at) {
                ret.user = controlCharsReplaced(s.substring(start, colon));
                ret.pass = controlCharsReplaced(s.substring(colon + 1, at));
            } else {
                ret.user = controlCharsReplaced(s.substring(start, at));
            }
            start = at + 1;
        }
        int p;
        if (start < ue && s.charAt(start) == '[' && s.charAt(e - 1) == ']') {
            p = -1;
        } else {
            p = s.lastIndexOf(':', e - 1);
            if (p < start) {
                p = -1;
            }
        }
        if (p >= 0) {
            if (ret.port <= 0) {
                int digits = p + 1;
                if (utf8Length(s, digits, e) > 5) {
                    return null;
                } else if (e - digits > 0) {
                    long port = strtolOrFail(s, digits, e);
                    if (port < 0 || port > 65535) {
                        return null;
                    }
                    ret.port = (int) port;
                }
            }
        } else {
            p = e;
        }
        if (p - start < 1) {
            return null;
        }
        ret.host = controlCharsReplaced(s.substring(start, p));
        return ret;
    }

    /**
     * C's strtol in base 10 over s[from, to): leading white space, an optional sign, then digits; -1 when no digit
     * was read (strtol's end pointer did not move).
     */
    private static long strtolOrFail(String s, int from, int to) {
        int i = from;
        while (i < to && isCSpace(s.charAt(i))) {
            i++;
        }
        boolean negative = false;
        if (i < to && (s.charAt(i) == '+' || s.charAt(i) == '-')) {
            negative = s.charAt(i) == '-';
            i++;
        }
        int digits = i;
        long value = 0;
        while (i < to && TextUtils.isAsciiDigit(s.charAt(i))) {
            value = value * 10 + (s.charAt(i) - '0');
            i++;
        }
        if (i == digits) {
            return -1;
        }
        return negative ? -value : value;
    }

    private static boolean isCSpace(char c) {
        return c == ' ' || (c >= '\t' && c <= '\r');
    }

    /** The first index in s[from, to) of one of {@code chars}, or {@code to}. */
    private static int firstOf(String s, int from, int to, String chars) {
        for (int i = from; i < to; i++) {
            if (chars.indexOf(s.charAt(i)) >= 0) {
                return i;
            }
        }
        return to;
    }

    private static long utf8Length(String s, int from, int to) {
        return TextUtils.utf8Length(s.substring(from, to));
    }

    /** PHP's php_replace_controlchars: each ASCII control character becomes '_'. */
    private static String controlCharsReplaced(String part) {
        StringBuilder out = null;
        for (int i = 0; i < part.length(); i++) {
            char c = part.charAt(i);
            if (c < 0x20 || c == 0x7F) {
                if (out == null) {
                    out = new StringBuilder(part);
                }
                out.setCharAt(i, '_');
            }
        }
        return out == null ? part : out.toString();
    }

    private static boolean isAsciiAlpha(char c) {
        return (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z');
    }
}
