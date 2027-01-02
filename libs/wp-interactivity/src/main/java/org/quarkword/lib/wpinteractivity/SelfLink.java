package org.quarkword.lib.wpinteractivity;

import java.util.Objects;
import java.util.Optional;
import org.quarkword.lib.wpkses.UrlParts;

/** WordPress's {@code get_self_link()}: the address the router state records for the request. */
public final class SelfLink {

    private SelfLink() {}

    /**
     * {@code get_self_link()}: {@code http://} (or {@code https://} when the request is secure) + the host of
     * {@code homeUrl} as {@code parse_url} reads it, with {@code :port} when the home URL has a port (kept as PHP
     * reads it, default ports included) + the request URI as the client sent it, not re-encoded; the home URL's scheme,
     * user, path, query and fragment are not used, and a home URL without a host (or one {@code parse_url} cannot
     * read) gives no host. Trailing spaces, tabs, line breaks, NUL and vertical tabs are trimmed, as
     * {@code set_url_scheme} trims them.
     *
     * @param homeUrl the site's home URL ({@code home_url()})
     * @param requestUri the request target as received ({@code REQUEST_URI} without WordPress's added slashes)
     * @param secure whether the request came over HTTPS ({@code is_ssl()})
     */
    public static String of(String homeUrl, String requestUri, boolean secure) {
        Objects.requireNonNull(homeUrl, "homeUrl");
        Objects.requireNonNull(requestUri, "requestUri");
        StringBuilder out = new StringBuilder(secure ? "https://" : "http://");
        Optional<UrlParts> parts = UrlParts.wordPress(homeUrl);
        if (parts.isPresent()) {
            parts.get().host().ifPresent(out::append);
            if (parts.get().port().isPresent()) {
                out.append(':').append(parts.get().port().getAsInt());
            }
        }
        out.append(requestUri);
        int end = out.length();
        while (end > 0 && trimmed(out.charAt(end - 1))) {
            end--;
        }
        out.setLength(end);
        return out.toString();
    }

    /** The characters PHP's {@code trim} removes. */
    private static boolean trimmed(char c) {
        return c == ' ' || c == '\t' || c == '\n' || c == '\r' || c == '\0' || c == '\u000b';
    }
}
