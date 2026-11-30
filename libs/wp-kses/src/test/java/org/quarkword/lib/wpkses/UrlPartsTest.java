package org.quarkword.lib.wpkses;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Optional;
import java.util.OptionalInt;
import org.junit.jupiter.api.Test;

/** The public parse_url view; the expected parts are PHP 8.4's {@code parse_url} answers. */
class UrlPartsTest {

    private static UrlParts parts(String scheme, String user, String pass, String host, Integer port) {
        return new UrlParts(
                Optional.ofNullable(scheme),
                Optional.ofNullable(user),
                Optional.ofNullable(pass),
                Optional.ofNullable(host),
                port == null ? OptionalInt.empty() : OptionalInt.of(port));
    }

    @Test
    void readsTheFrontAsPhpDoes() {
        assertThat(UrlParts.parse("https://example.org")).contains(parts("https", null, null, "example.org", null));
        assertThat(UrlParts.parse("HTTPS://Example.org:8443/x"))
                .contains(parts("HTTPS", null, null, "Example.org", 8443));
        assertThat(UrlParts.parse("//example.org/p")).contains(parts(null, null, null, "example.org", null));
        assertThat(UrlParts.parse(" https://x")).contains(parts(null, null, null, null, null));
        assertThat(UrlParts.parse("https://u:p@h:1/")).contains(parts("https", "u", "p", "h", 1));
        assertThat(UrlParts.parse("http://")).isEmpty();
        assertThat(UrlParts.parse("https:///x")).isEmpty();
        assertThat(UrlParts.parse("/path")).contains(parts(null, null, null, null, null));
        assertThat(UrlParts.parse("example.org")).contains(parts(null, null, null, null, null));
        assertThat(UrlParts.parse("http://[::1]:80/")).contains(parts("http", null, null, "[::1]", 80));
        assertThat(UrlParts.parse("http://h\u0001st/")).contains(parts("http", null, null, "h_st", null));
        assertThat(UrlParts.parse("a+b://c")).contains(parts("a+b", null, null, "c", null));
    }

    @Test
    void wordPressReadsRelativeUrlsWithoutTheirPlaceholders() {
        assertThat(UrlParts.wordPress("//example.org/p")).contains(parts(null, null, null, "example.org", null));
        assertThat(UrlParts.wordPress("/path")).contains(parts(null, null, null, null, null));
        assertThat(UrlParts.wordPress("https://example.org")).contains(parts("https", null, null, "example.org", null));
    }
}
