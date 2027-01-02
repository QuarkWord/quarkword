package org.quarkword.lib.wpinteractivity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

/** WordPress's {@code get_self_link}; expected values from its runs. */
class SelfLinkTest {

    private static final String QUERY_URI = "/page/2/?q=a&b=\"c\"<d>&\u00e9";

    @Test
    void ia41RawRequestUriOnHomeHost() {
        // the home's host and port, the request URI as sent, the scheme of the request
        assertThat(SelfLink.of("http://example.org", QUERY_URI, false)).isEqualTo("http://example.org" + QUERY_URI);
        assertThat(SelfLink.of("http://example.org", QUERY_URI, true)).isEqualTo("https://example.org" + QUERY_URI);
        assertThat(SelfLink.of("http://example.org:8080/sub", QUERY_URI, false))
                .isEqualTo("http://example.org:8080" + QUERY_URI);
        assertThat(SelfLink.of("http://example.org:8080/sub", QUERY_URI, true))
                .isEqualTo("https://example.org:8080" + QUERY_URI);
        assertThat(SelfLink.of("http://example.org", "/?q=</script><x>\"'&a=%3C%2Fscript%3E\u2028", false))
                .isEqualTo("http://example.org/?q=</script><x>\"'&a=%3C%2Fscript%3E\u2028");
        assertThat(SelfLink.of("http://example.org", "/a\\b'c\"d\\\\e", false))
                .isEqualTo("http://example.org/a\\b'c\"d\\\\e");
        // other home URLs (scheme, user, path, query and fragment unused; no host, none written)
        String[][] homes = {
            {"https://example.org:8443", "http://example.org:8443/p?x=1", "https://example.org:8443/p?x=1"},
            {"HTTP://Example.ORG/x", "http://Example.ORG/p?x=1", "https://Example.ORG/p?x=1"},
            {"http://[::1]:8080/", "http://[::1]:8080/p?x=1", "https://[::1]:8080/p?x=1"},
            {"http://user:pw@example.org:81/p?q#f", "http://example.org:81/p?x=1", "https://example.org:81/p?x=1"},
            {"example.org", "http:///p?x=1", "https:///p?x=1"},
            {"", "http:///p?x=1", "https:///p?x=1"},
            {"http://example.org:0", "http://example.org:0/p?x=1", "https://example.org:0/p?x=1"},
            {"http://example.org:80", "http://example.org:80/p?x=1", "https://example.org:80/p?x=1"}
        };
        for (String[] home : homes) {
            assertThat(SelfLink.of(home[0], "/p?x=1", false)).as(home[0]).isEqualTo(home[1]);
            assertThat(SelfLink.of(home[0], "/p?x=1", true)).as(home[0]).isEqualTo(home[2]);
        }
        // the URI is appended as it is, then trailing whitespace is trimmed
        assertThat(SelfLink.of("http://example.org", "", false)).isEqualTo("http://example.org");
        assertThat(SelfLink.of("http://example.org", "0", false)).isEqualTo("http://example.org0");
        assertThat(SelfLink.of("http://example.org", " /p", false)).isEqualTo("http://example.org /p");
        assertThat(SelfLink.of("http://example.org", "/p \t\n\r\0\u000b", false))
                .isEqualTo("http://example.org/p");
        assertThat(SelfLink.of("http://example.org", "/p \t", false)).isEqualTo("http://example.org/p");
        assertThat(SelfLink.of("http://example.org", "/p\u2028", false)).isEqualTo("http://example.org/p\u2028");
        assertThat(SelfLink.of("http://example.org", "//x/y", false)).isEqualTo("http://example.org//x/y");
        assertThat(SelfLink.of("http://example.org", "p", false)).isEqualTo("http://example.orgp");
    }

    @Test
    void nullArgumentsThrow() {
        assertThatThrownBy(() -> SelfLink.of(null, "/", false)).hasMessage("homeUrl");
        assertThatThrownBy(() -> SelfLink.of("http://example.org", null, false)).hasMessage("requestUri");
    }
}
