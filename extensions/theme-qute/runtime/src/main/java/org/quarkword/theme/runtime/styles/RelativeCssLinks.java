package org.quarkword.theme.runtime.styles;

import java.util.ArrayList;
import java.util.List;

/**
 * The relative {@code url()} references of a stylesheet printed inline, rewritten as WordPress rewrites them so that
 * they still point where they pointed from the stylesheet's address. A reference is the text after a lower-case
 * {@code url}, optional white space, {@code (}, optional white space, an optional quote and optional white space, up to
 * the next quote or {@code )}. One that starts with {@code /}, {@code #}, {@code data:}, {@code http:} or
 * {@code https:} (lower case) stays as it is; any other becomes the stylesheet's directory, {@code /} and the
 * reference, with every {@code /./} written {@code /} and the scheme and host dropped
 * ({@code url(img/a.png)} in {@code http://example.org/x/y.css} becomes {@code url(/x/img/a.png)}).
 * Each reference is rewritten where it is, the rest of the text kept as it is.
 */
final class RelativeCssLinks {

    private RelativeCssLinks() {}

    /** A reference found in the text: where it starts and where it ends. */
    private record Reference(int start, int end) {}

    /** {@code css} with its relative references rewritten against the stylesheet at {@code stylesheetUrl}. */
    static String normalize(String css, String stylesheetUrl) {
        if (css == null || css.isEmpty()) {
            return css == null ? "" : css;
        }
        List<Reference> found = references(css);
        if (found.isEmpty()) {
            return css;
        }
        String directory = dirname(stylesheetUrl == null ? "" : stylesheetUrl);
        StringBuilder out = new StringBuilder(css.length());
        int at = 0;
        for (Reference reference : found) {
            String text = css.substring(reference.start(), reference.end());
            if (kept(text)) {
                continue;
            }
            out.append(css, at, reference.start()).append(withoutHost((directory + "/" + text).replace("/./", "/")));
            at = reference.end();
        }
        return out.append(css, at, css.length()).toString();
    }

    /** Whether a reference stays as it is. */
    private static boolean kept(String reference) {
        return reference.startsWith("/")
                || reference.startsWith("#")
                || reference.startsWith("data:")
                || reference.startsWith("http:")
                || reference.startsWith("https:");
    }

    /**
     * The references in {@code css}, left to right, each looked for after the end of the previous one, as a
     * backtracking match of {@code url\s*\(\s*['"]?\s*([^'")]+)} finds its group: when white space is all there is
     * before the end, its last character is the reference.
     */
    private static List<Reference> references(String css) {
        List<Reference> found = new ArrayList<>();
        int from = 0;
        int n = css.length();
        while (true) {
            int start = css.indexOf("url", from);
            if (start < 0) {
                return found;
            }
            int p = skipSpace(css, start + 3);
            if (p >= n || css.charAt(p) != '(') {
                from = start + 1;
                continue;
            }
            int open = p + 1;
            int afterFirst = skipSpace(css, open);
            int capture = -1;
            if (afterFirst < n && quote(css.charAt(afterFirst))) {
                int afterSecond = skipSpace(css, afterFirst + 1);
                if (afterSecond < n && !stop(css.charAt(afterSecond))) {
                    capture = afterSecond;
                } else if (afterSecond > afterFirst + 1) {
                    // the second run of white space gives back its last character
                    capture = afterSecond - 1;
                }
            } else if (afterFirst < n && !stop(css.charAt(afterFirst))) {
                capture = afterFirst;
            }
            if (capture < 0 && afterFirst > open) {
                // the first run of white space gives back its last character
                capture = afterFirst - 1;
            }
            if (capture < 0) {
                from = start + 1;
                continue;
            }
            int end = capture;
            while (end < n && !stop(css.charAt(end))) {
                end++;
            }
            found.add(new Reference(capture, end));
            from = end;
        }
    }

    private static int skipSpace(String text, int at) {
        int i = at;
        while (i < text.length() && space(text.charAt(i))) {
            i++;
        }
        return i;
    }

    /** PCRE's {@code \s} without Unicode: space, tab, line feed, vertical tab, form feed, carriage return. */
    private static boolean space(char c) {
        return c == ' ' || c == '\t' || c == '\n' || c == 0x0B || c == '\f' || c == '\r';
    }

    private static boolean quote(char c) {
        return c == '\'' || c == '"';
    }

    private static boolean stop(char c) {
        return c == '\'' || c == '"' || c == ')';
    }

    /** PHP's {@code dirname} of a URL or path: the text before its last {@code /}, trailing slashes ignored. */
    static String dirname(String path) {
        if (path.isEmpty()) {
            return "";
        }
        int end = path.length();
        while (end > 0 && path.charAt(end - 1) == '/') {
            end--;
        }
        if (end == 0) {
            return "/";
        }
        int slash = path.lastIndexOf('/', end - 1);
        if (slash < 0) {
            return ".";
        }
        int cut = slash;
        while (cut > 0 && path.charAt(cut - 1) == '/') {
            cut--;
        }
        return cut == 0 ? "/" : path.substring(0, cut);
    }

    /**
     * {@code url} without its {@code http:} or {@code https:} scheme (any case) and {@code //host}: the path from the
     * site's root ({@code wp_make_link_relative}).
     */
    static String withoutHost(String url) {
        int at = 0;
        if (url.regionMatches(true, 0, "http:", 0, 5)) {
            at = 5;
        } else if (url.regionMatches(true, 0, "https:", 0, 6)) {
            at = 6;
        }
        if (!url.startsWith("//", at)) {
            return url;
        }
        int path = url.indexOf('/', at + 2);
        return path < 0 ? "" : url.substring(path);
    }
}
