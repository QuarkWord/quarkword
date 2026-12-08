package org.quarkword.lib.phpurl;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import org.quarkword.lib.wpkses.Kses;

/**
 * WordPress's {@code get_pagenum_link}: the address of page {@code n} of the current request's listing, built from the
 * request's own URI. Arguments and the result are Java text.
 */
public final class PagenumLinks {

    static final Kses KSES = Kses.wordPress();

    private PagenumLinks() {}

    /**
     * {@code get_pagenum_link(page, escape)} for a front-end request.
     *
     * <p>The request URI loses its {@code paged} argument, the home URL's path at its start (ASCII case ignored) and
     * its leading slashes. With plain permalinks the result is the home URL with a slash, that request, and
     * {@code paged=page} added when {@code page} is above 1. With a permalink structure the query string (from the
     * first {@code ?}) is set aside, a trailing {@code page/N} or {@code page/N/} and a leading {@code index.php}
     * (ASCII case ignored) are removed, and the result is the home URL, {@code index.php} when the structure starts
     * with it and there is more to write, the request, and {@code page/N} when {@code page} is above 1, joined by
     * slashes (empty parts and parts that are {@code "0"} left out), with a trailing slash as the structure has one,
     * and the query string after it.
     *
     * @param homeUrl the site's home URL, as {@code home_url()} gives it
     * @param requestUri the request's raw path and query, as the client sent them
     * @param permalinkStructure the {@code permalink_structure} option; empty (or {@code "0"}) for plain permalinks
     * @param page the page number
     * @param escape true for {@code esc_url} (as in HTML), false for {@code esc_url_raw}
     */
    public static String link(String homeUrl, String requestUri, String permalinkStructure, int page, boolean escape) {
        Objects.requireNonNull(homeUrl, "homeUrl");
        Objects.requireNonNull(requestUri, "requestUri");
        Objects.requireNonNull(permalinkStructure, "permalinkStructure");
        String home = PhpUrls.bytes(homeUrl);
        String structure = PhpUrls.bytes(permalinkStructure);
        String request = PhpUrls.removeQueryArg("paged", PhpUrls.bytes(requestUri));
        String homeRoot = PhpUrls.parseUrl(home).flatMap(ParsedUrl::path).orElse("");
        if (startsWithIgnoringAsciiCase(request, homeRoot)) {
            request = request.substring(homeRoot.length());
        }
        request = ltrim(request, '/');

        String result;
        if (!usingPermalinks(structure)) {
            String base = PhpUrls.trailingslashit(home);
            result = page > 1 ? PhpUrls.addQueryArg("paged", Integer.toString(page), base + request) : base + request;
        } else {
            String queryString = "";
            int[] match = queryStringMatch(request);
            if (match != null) {
                queryString = request.substring(match[0], match[1]);
                request = request.substring(0, match[0]) + request.substring(match[1]);
            }
            request = withoutPageSuffix(request);
            if (startsWithIgnoringAsciiCase(request, "index.php")) {
                request = request.substring("index.php".length());
            }
            request = ltrim(request, '/');
            List<String> parts = new ArrayList<>();
            parts.add(PhpUrls.untrailingslashit(home));
            if (usingIndexPermalinks(structure) && (page > 1 || !request.isEmpty())) {
                parts.add("index.php");
            }
            parts.add(PhpUrls.untrailingslashit(request));
            if (page > 1) {
                parts.add("page");
                parts.add(Integer.toString(page));
            }
            // PHP's array_filter: empty parts and "0" are left out
            parts.removeIf(part -> part.isEmpty() || part.equals("0"));
            result = userTrailingslashit(String.join("/", parts), structure) + queryString;
        }
        String text = PhpUrls.text(result);
        return escape ? KSES.escUrl(text) : KSES.escUrlRaw(text);
    }

    /** {@code WP_Rewrite::using_permalinks}: a structure that is not PHP-empty. */
    static boolean usingPermalinks(String structure) {
        return !structure.isEmpty() && !structure.equals("0");
    }

    /**
     * {@code WP_Rewrite::using_index_permalinks}: the structure, after any leading slashes, starts with
     * {@code index}, any character but a line feed, and {@code php} (WordPress's pattern leaves the dot unescaped).
     */
    static boolean usingIndexPermalinks(String structure) {
        if (!usingPermalinks(structure)) {
            return false;
        }
        int i = 0;
        while (i < structure.length() && structure.charAt(i) == '/') {
            i++;
        }
        return structure.startsWith("index", i)
                && i + 5 < structure.length()
                && structure.charAt(i + 5) != '\n'
                && structure.startsWith("php", i + 6);
    }

    /** {@code user_trailingslashit}: a trailing slash when the structure ends with one, none otherwise. */
    static String userTrailingslashit(String url, String structure) {
        return structure.endsWith("/") ? PhpUrls.trailingslashit(url) : PhpUrls.untrailingslashit(url);
    }

    /**
     * Where WordPress's {@code |\?.*?$|} matches: from the first {@code ?} after which no line feed comes, except one
     * that ends the text (left outside the match); null when none does.
     */
    private static int[] queryStringMatch(String request) {
        int length = request.length();
        int lastFeed = request.lastIndexOf('\n');
        int from = 0;
        while (true) {
            int question = request.indexOf('?', from);
            if (question < 0) {
                return null;
            }
            int feed = request.indexOf('\n', question);
            if (feed < 0) {
                return new int[] {question, length};
            }
            if (feed == length - 1 && feed == lastFeed) {
                return new int[] {question, length - 1};
            }
            from = feed + 1;
        }
    }

    /** The request without WordPress's {@code |page/\d+/?$|}: the leftmost {@code page/N} or {@code page/N/} at the end. */
    private static String withoutPageSuffix(String request) {
        int length = request.length();
        int at = request.indexOf("page/");
        while (at >= 0) {
            int m = at + 5;
            int digits = m;
            while (digits < length && request.charAt(digits) >= '0' && request.charAt(digits) <= '9') {
                digits++;
            }
            if (digits > m) {
                int end = -1;
                if (atEnd(request, digits)) {
                    end = digits;
                } else if (request.charAt(digits) == '/' && atEnd(request, digits + 1)) {
                    end = digits + 1;
                }
                if (end >= 0) {
                    return request.substring(0, at) + request.substring(end);
                }
            }
            at = request.indexOf("page/", at + 1);
        }
        return request;
    }

    /** Where PCRE's {@code $} matches: at the end, or before a line feed that ends the text. */
    private static boolean atEnd(String text, int i) {
        return i == text.length() || (i == text.length() - 1 && text.charAt(i) == '\n');
    }

    static boolean startsWithIgnoringAsciiCase(String text, String prefix) {
        if (text.length() < prefix.length()) {
            return false;
        }
        for (int i = 0; i < prefix.length(); i++) {
            if (lower(text.charAt(i)) != lower(prefix.charAt(i))) {
                return false;
            }
        }
        return true;
    }

    private static char lower(char c) {
        return c >= 'A' && c <= 'Z' ? (char) (c + ('a' - 'A')) : c;
    }

    static String ltrim(String text, char c) {
        int start = 0;
        while (start < text.length() && text.charAt(start) == c) {
            start++;
        }
        return text.substring(start);
    }
}
