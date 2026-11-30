package org.quarkword.lib.wpkses;

import java.util.Objects;
import java.util.Optional;
import java.util.OptionalInt;

/**
 * The front of a URL as PHP 8.4's {@code parse_url} reads it: its scheme, user, password, host and port, each empty
 * where PHP gives none. The path, query and fragment are not read.
 */
public record UrlParts(
        Optional<String> scheme,
        Optional<String> user,
        Optional<String> pass,
        Optional<String> host,
        OptionalInt port) {

    public UrlParts {
        Objects.requireNonNull(scheme, "scheme");
        Objects.requireNonNull(user, "user");
        Objects.requireNonNull(pass, "pass");
        Objects.requireNonNull(host, "host");
        Objects.requireNonNull(port, "port");
    }

    /**
     * PHP's {@code parse_url(url)} up to the end of the authority; empty where PHP answers {@code false}. Lengths
     * that PHP limits are counted in UTF-8 bytes, and control characters in a part are written {@code _} as PHP
     * writes them.
     */
    public static Optional<UrlParts> parse(String url) {
        return Optional.ofNullable(UrlEscaper.parseUrl(Objects.requireNonNull(url, "url")))
                .map(UrlParts::of);
    }

    /**
     * WordPress's {@code wp_parse_url(url)}: {@link #parse}, with a protocol-relative URL ({@code //host/path}) read
     * as having no scheme and an absolute path ({@code /path}) as having neither scheme nor host.
     */
    public static Optional<UrlParts> wordPress(String url) {
        return Optional.ofNullable(UrlEscaper.wpParseUrl(Objects.requireNonNull(url, "url")))
                .map(UrlParts::of);
    }

    private static UrlParts of(UrlEscaper.Parts parts) {
        return new UrlParts(
                Optional.ofNullable(parts.scheme),
                Optional.ofNullable(parts.user),
                Optional.ofNullable(parts.pass),
                Optional.ofNullable(parts.host),
                parts.port < 0 ? OptionalInt.empty() : OptionalInt.of(parts.port));
    }
}
