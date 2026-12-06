package org.quarkword.importwxr.runtime;

import java.nio.charset.StandardCharsets;

/**
 * One old base → site URL mapping, as the import's URL rewrite applies it to one URL.
 *
 * <p>A URL is under the base when its scheme, host and port equal the base's and its path, percent-decoded, starts
 * with the base path (which ends with a slash) or, without trailing slashes, equals it; so {@code /old/x} is under
 * {@code /old/}, {@code /old-2/x} and {@code /older} are not. The rewritten URL takes the site's scheme, host and
 * port, and the site path followed by what came after the base path, in WHATWG form. When the original path had no
 * trailing slash, query or fragment, a trailing slash of the result is dropped ({@code …/old} becomes the bare site
 * URL).
 */
final class UrlMapping {

    /** How a URL found in text was written. */
    enum TextForm {
        /** {@code http://…}: written in full. */
        SCHEME,
        /** {@code //host/…}: written in full with the site's scheme. */
        PROTOCOL_RELATIVE,
        /** {@code host.tld/…}: written without a scheme. */
        HOST
    }

    private final WebUrl base;
    private final WebUrl site;
    /** The base path percent-decoded, as UTF-8; it ends with a slash. */
    private final byte[] basePath;
    /** The site path as serialised; it ends with a slash. */
    private final String sitePath;

    private final String hostAnchor;

    private UrlMapping(WebUrl base, WebUrl site) {
        this.base = base;
        this.site = site;
        this.basePath = WebUrl.percentDecode(base.path()).getBytes(StandardCharsets.UTF_8);
        this.sitePath = site.path();
        this.hostAnchor = isPublicDomain(base.host) ? base.host : null;
    }

    /**
     * The mapping from {@code oldBase} to {@code siteUrl}, each read with a trailing slash; null when either is not an
     * absolute http or https URL.
     */
    static UrlMapping of(String oldBase, String siteUrl) {
        WebUrl base = WebUrl.parse(withTrailingSlash(oldBase), null);
        WebUrl site = WebUrl.parse(withTrailingSlash(siteUrl), null);
        return base == null || site == null ? null : new UrlMapping(base, site);
    }

    /**
     * The base host when a URL written without a scheme ({@code example.com/old/x}) can name it: a domain with at least
     * two labels whose last label looks like a public top-level domain. Null otherwise (an IP address, a single label).
     */
    String hostAnchor() {
        return hostAnchor;
    }

    String baseScheme() {
        return base.scheme;
    }

    /**
     * The rewritten value of an attribute that holds a URL, or null to leave it. An empty value, or one beginning with
     * {@code #} or {@code ?}, is left. A value without a scheme is resolved against the base when {@code relative} is
     * set and left otherwise; a relative value is written back relative: path, query and fragment only, without an
     * empty query or fragment. A value is relative when it does not parse on its own, so {@code http:#f} is. A relative
     * result that would begin with {@code //} is written in full, with the site's scheme and host.
     */
    String attribute(String value, boolean relative) {
        String trimmed = WebUrl.trim(value);
        if (trimmed.isEmpty() || trimmed.charAt(0) == '#' || trimmed.charAt(0) == '?') {
            return null;
        }
        // absolute means it parses on its own: "http:#f" has a scheme and is still a relative reference
        WebUrl alone = WebUrl.parse(trimmed, null);
        boolean absolute = alone != null;
        if (!absolute && !relative) {
            return null;
        }
        // where relative values count the value is read against the base ("http:x" is then under it), else on its own
        WebUrl url = relative ? WebUrl.parse(trimmed, base) : alone;
        if (url == null) {
            return null;
        }
        WebUrl mapped = map(url);
        if (mapped == null) {
            return null;
        }
        if (absolute) {
            return trailing(mapped.serialize(), url, false);
        }
        // path, search and hash: an empty query or fragment is not written
        StringBuilder out = new StringBuilder();
        for (String segment : mapped.segments) {
            out.append('/').append(segment);
        }
        if (mapped.query != null && !mapped.query.isEmpty()) {
            out.append('?').append(mapped.query);
        }
        if (mapped.fragment != null && !mapped.fragment.isEmpty()) {
            out.append('#').append(mapped.fragment);
        }
        String written = trailing(out.toString(), url, true);
        // a value starting with two slashes would name another host: write it in full
        return written.startsWith("//") ? site.origin() + written : written;
    }

    /** The rewritten form of a URL found in text, or null to leave it; credentials are never rewritten in text. */
    String text(String candidate, TextForm form) {
        String input = switch (form) {
            case SCHEME -> candidate;
            case PROTOCOL_RELATIVE -> base.scheme + ":" + candidate;
            case HOST -> base.scheme + "://" + candidate;
        };
        WebUrl url = WebUrl.parse(input, null);
        if (url == null || url.userinfo != null) {
            return null;
        }
        WebUrl mapped = map(url);
        if (mapped == null) {
            return null;
        }
        String serialized = mapped.serialize();
        if (form == TextForm.HOST) {
            serialized = serialized.substring(mapped.scheme.length() + 3);
        }
        return trailing(serialized, url, false);
    }

    /**
     * The URL moved from the base to the site, or null when it is not under the base. The path is compared
     * percent-decoded, so {@code /old%2Fx} is under {@code /old/}; what follows the base path is kept as written.
     */
    private WebUrl map(WebUrl url) {
        if (!url.scheme.equals(base.scheme) || !url.host.equals(base.host) || url.port != base.port) {
            return null;
        }
        String path = url.path();
        int rest = decodedPrefixEnd(path, basePath.length);
        String remainder;
        if (rest >= 0) {
            remainder = path.substring(rest);
        } else {
            int end = path.length();
            while (end > 0 && path.charAt(end - 1) == '/') {
                end--;
            }
            if (decodedPrefixEnd(path.substring(0, end), basePath.length - 1) != end) {
                return null;
            }
            remainder = "";
        }
        // the joined path is read again, so dot segments left after the base path ("/old%2f..") are resolved
        return url.withOrigin(site, WebUrl.segmentsOf(sitePath + remainder));
    }

    /**
     * Where, in the serialised (ASCII) {@code path}, the first {@code length} bytes of the decoded base path end once
     * its percent-escapes are decoded; -1 when the path does not start with them.
     */
    private int decodedPrefixEnd(String path, int length) {
        int i = 0;
        for (int j = 0; j < length; j++) {
            if (i >= path.length()) {
                return -1;
            }
            char c = path.charAt(i);
            int b;
            if (c == '%' && i + 2 < path.length() && hex(path.charAt(i + 1)) >= 0 && hex(path.charAt(i + 2)) >= 0) {
                b = hex(path.charAt(i + 1)) * 16 + hex(path.charAt(i + 2));
                i += 3;
            } else if (c < 0x80) {
                b = c;
                i++;
            } else {
                return -1;
            }
            if (b != (basePath[j] & 0xFF)) {
                return -1;
            }
        }
        return i;
    }

    private static int hex(char c) {
        return c < 0x80 ? Character.digit(c, 16) : -1;
    }

    /**
     * Drops the trailing slash of a rewritten URL whose original path had none and that carried no query or fragment;
     * for a relative value an empty query or fragment counts as none.
     */
    private static String trailing(String rewritten, WebUrl original, boolean relative) {
        boolean bare = relative
                ? (original.query == null || original.query.isEmpty())
                        && (original.fragment == null || original.fragment.isEmpty())
                : original.query == null && original.fragment == null;
        boolean drop = !original.pathEndsWithSlash() && bare;
        if (!drop || !rewritten.endsWith("/") || (relative && rewritten.length() == 1)) {
            return rewritten;
        }
        return rewritten.substring(0, rewritten.length() - 1);
    }

    private static String withTrailingSlash(String url) {
        int end = url.length();
        while (end > 0 && url.charAt(end - 1) == '/') {
            end--;
        }
        return url.substring(0, end) + "/";
    }

    private static boolean isPublicDomain(String host) {
        int dot = host.lastIndexOf('.');
        if (dot <= 0 || dot == host.length() - 1) {
            return false;
        }
        String tld = host.substring(dot + 1);
        if (tld.startsWith("xn--") && tld.length() > 4) {
            return true;
        }
        if (tld.length() < 2 || tld.length() > 63) {
            return false;
        }
        for (int i = 0; i < tld.length(); i++) {
            if (!WebUrl.isAsciiAlpha(tld.charAt(i))) {
                return false;
            }
        }
        return true;
    }
}
