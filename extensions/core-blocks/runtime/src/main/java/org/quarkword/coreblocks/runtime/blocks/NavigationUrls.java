package org.quarkword.coreblocks.runtime.blocks;

import java.util.Map;
import java.util.Optional;
import org.quarkword.lib.phpurl.ParsedUrl;
import org.quarkword.lib.phpurl.PhpUrls;

/** The URL a navigation link writes before {@code esc_url}. */
final class NavigationUrls {

    private NavigationUrls() {}

    /**
     * WordPress's {@code block_core_navigation_link_maybe_urldecode}: {@code url} with the whole of it
     * {@code rawurldecode}d once (path, query and fragment alike) when one of its query values is still encoded after
     * the query string was parsed. That is a value that is text, not empty as PHP reads it ({@code ""} and {@code "0"}
     * are skipped), and that {@code rawurldecode} changes again: {@code a%2Fb?q=a%2520b} becomes {@code a/b?q=a%20b},
     * while {@code a%2Fb?q=a%20b} is kept. Arrays ({@code a[]=%2520}) and names are not looked at, and for a repeated
     * name only the last value counts, as {@code parse_str} keeps it. A URL {@code parse_url} refuses, or one without
     * a query, is kept. The URL is read as UTF-8 and the bytes the decoding gives are read back as UTF-8. Linear in the
     * URL's length.
     */
    static String maybeUrldecode(String url) {
        String bytes = PhpUrls.bytes(url);
        Optional<String> query = PhpUrls.parseUrl(bytes).flatMap(ParsedUrl::query);
        if (query.isEmpty()) {
            return url;
        }
        for (Map.Entry<String, Object> pair : PhpUrls.parseStr(query.get()).entrySet()) {
            if (pair.getValue() instanceof String value
                    && !value.isEmpty()
                    && !value.equals("0")
                    && !PhpUrls.rawurldecode(value).equals(value)) {
                return PhpUrls.text(PhpUrls.rawurldecode(bytes));
            }
        }
        return url;
    }
}
