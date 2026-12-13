package org.quarkword.blocksrender.runtime;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;
import java.util.Objects;
import java.util.Optional;
import org.quarkword.blocksrender.runtime.supports.Supports;
import org.quarkword.core.OptionStore;
import org.quarkword.core.SiteId;
import org.quarkword.core.runtime.RequestOptionCache;
import org.quarkword.lib.wpkses.UrlParts;

/**
 * WordPress's {@code wp_replace_insecure_home_url} with its gate {@code wp_should_replace_insecure_home_url}: once a
 * site has moved to HTTPS ({@code https_migration_required} truthy, both {@code home} and {@code siteurl} on
 * {@code https}, the same host), every {@code http://} copy of the home URL in the content becomes its {@code https://}
 * form, and so does its JSON-escaped form ({@code http:\/\/…}). The replacement is a plain, case-sensitive substring
 * replacement with no boundary check, as in WordPress: {@code http://example.org.evil.com/} becomes
 * {@code https://example.org.evil.com/} too (README, Security notes). The URLs are read as on a plain-HTTP request.
 */
@ApplicationScoped
public class InsecureHomeUrl {

    /** The option WordPress sets when the home URL moves to HTTPS. */
    public static final String MIGRATION_REQUIRED = "https_migration_required";

    private final CachedOptionReads options;

    /** Reading the store on every call. */
    public InsecureHomeUrl(OptionStore options) {
        this.options = new CachedOptionReads(options, null);
    }

    /** Reading through the request's option cache in a request. */
    @Inject
    public InsecureHomeUrl(OptionStore options, Instance<RequestOptionCache> cache) {
        this.options = new CachedOptionReads(options, cache);
    }

    /** The content with the insecure home URLs of {@code site} replaced, or unchanged when the gate is closed. */
    public String replace(String content, SiteId site) {
        Objects.requireNonNull(content, "content");
        Objects.requireNonNull(site, "site");
        if (!options.find(site, MIGRATION_REQUIRED).map(Supports::truthy).orElse(false)) {
            return content;
        }
        return replace(content, text(site, "home"), text(site, "siteurl"), true);
    }

    /**
     * The replacement for the stored option values {@code home} and {@code siteurl} and the truthiness of
     * {@code https_migration_required}.
     */
    static String replace(String content, String home, String siteurl, boolean migrationRequired) {
        if (!shouldReplace(home, siteurl, migrationRequired)) {
            return content;
        }
        String secure = setUrlScheme(home, "https");
        String insecure = secure.replace("https://", "http://");
        // two passes over the whole text, the escaped form over the result of the first, as PHP's str_replace does
        String once = content.replace(insecure, secure);
        return once.replace(insecure.replace("/", "\\/"), secure.replace("/", "\\/"));
    }

    /**
     * Whether the gate is open: the flag is set, the home URL (its stored scheme kept) and the stored site URL both
     * read with the scheme {@code https}, and both read with the same host.
     */
    static boolean shouldReplace(String home, String siteurl, boolean migrationRequired) {
        if (!migrationRequired) {
            return false;
        }
        String homeUrl = homeUrl(home);
        if (!"https".equals(scheme(homeUrl)) || !"https".equals(scheme(siteurl))) {
            return false;
        }
        return Objects.equals(host(homeUrl), host(setUrlScheme(siteurl, "")));
    }

    /** {@code home_url()} on a plain-HTTP request: the stored value with the scheme it states. */
    static String homeUrl(String home) {
        String scheme = UrlParts.parse(home).flatMap(UrlParts::scheme).orElse("");
        return setUrlScheme(home, scheme);
    }

    /**
     * {@code set_url_scheme(url, scheme)} on a plain-HTTP request: the URL trimmed, a protocol-relative one given
     * {@code http:}, then its leading {@code word://} replaced by the scheme's; any scheme other than {@code http},
     * {@code https} and {@code relative} counts as {@code http}. A {@code relative} scheme drops the scheme and host.
     */
    static String setUrlScheme(String url, String scheme) {
        String target = scheme.equals("https") || scheme.equals("relative") ? scheme : "http";
        String trimmed = phpTrim(url);
        if (trimmed.startsWith("//")) {
            trimmed = "http:" + trimmed;
        }
        int end = wordSchemeEnd(trimmed);
        if (target.equals("relative")) {
            if (end < 0) {
                return trimmed;
            }
            int path = trimmed.indexOf('/', end);
            return path < 0 ? "" : trimmed.substring(path);
        }
        return end < 0 ? trimmed : target + "://" + trimmed.substring(end);
    }

    /** The end of a leading {@code \w+://} (ASCII word characters), or -1 when the text does not start with one. */
    private static int wordSchemeEnd(String url) {
        int i = 0;
        while (i < url.length() && word(url.charAt(i))) {
            i++;
        }
        return i > 0 && url.startsWith("://", i) ? i + 3 : -1;
    }

    private static boolean word(char c) {
        return (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9') || c == '_';
    }

    /** {@code wp_parse_url(url, PHP_URL_SCHEME)}: null when there is none or the URL cannot be read. */
    private static String scheme(String url) {
        return UrlParts.wordPress(url).flatMap(UrlParts::scheme).orElse(null);
    }

    /** {@code wp_parse_url(url, PHP_URL_HOST)}, with an unreadable URL told apart from one without a host. */
    private static Optional<Optional<String>> host(String url) {
        return UrlParts.wordPress(url).map(UrlParts::host);
    }

    /** The option as {@code get_option} gives it: {@code home} and {@code siteurl} without trailing slashes. */
    private String text(SiteId site, String name) {
        return UrlOptions.untrailingslashit(
                options.find(site, name).map(InsecureHomeUrl::text).orElse(""));
    }

    private static String text(JsonNode value) {
        return value.isValueNode() && !value.isNull() ? value.asText() : "";
    }

    /** PHP's {@code trim}: spaces, tabs, line feeds, carriage returns, NUL and vertical tabs off both ends. */
    private static String phpTrim(String text) {
        int from = 0;
        int to = text.length();
        while (from < to && trimmed(text.charAt(from))) {
            from++;
        }
        while (to > from && trimmed(text.charAt(to - 1))) {
            to--;
        }
        return text.substring(from, to);
    }

    private static boolean trimmed(char c) {
        return c == ' ' || c == '\t' || c == '\n' || c == '\r' || c == '\u0000' || c == '\u000B';
    }
}
