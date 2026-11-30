package org.quarkword.oembed;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/**
 * The oEmbed service: the provider's data with its {@code html} rebuilt, titled, filtered unless the provider is
 * trusted and stripped of newlines, as the REST proxy answered before the module existed; empty without a provider
 * or a fetched object.
 */
class OEmbedTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private static final String SECRET = "6bDP81Jv51";

    /** CC-G144's provider answer (the probe harness's canned answer for {@code unknown.example/oembed}). */
    private static final String G144 =
            "{\"type\":\"rich\",\"title\":\"Untrusted\",\"html\":\"<blockquote class=\\\"x\\\""
                    + " onclick=\\\"evil()\\\"><p>Quote</p><a href=\\\"https://unknown.example/p\\\">link</a></blockquote>\\n"
                    + "<script src=\\\"https://unknown.example/e.js\\\"></script><iframe src=\\\"https://unknown.example/embed/1\\\""
                    + " width=\\\"600\\\" height=\\\"338\\\" onload=\\\"x()\\\" style=\\\"border:0\\\"></iframe>\"}";

    /** OEmbedProxyDbTest's "quoted" provider answer (LocalProvider.quoted). */
    private static final String QUOTED = "{\"version\":\"1.0\",\"type\":\"rich\",\"title\":\"Quoted\",\"html\":"
            + "\"<blockquote><a href=\\\"https://local.invalid/quoted/1\\\">Quoted</a></blockquote>\\n<iframe"
            + " src=\\\"https://local.invalid/frame\\\" width=\\\"100\\\" height=\\\"50\\\"></iframe>\\n\"}";

    private final List<String> asked = new ArrayList<>();

    @Test
    void dataRebuildsTitlesAndFiltersUntrusted() throws Exception {
        OEmbed untrusted = service(List.of(), Map.of("https://unknown.example/page", G144));
        Optional<ObjectNode> data = untrusted.data("https://unknown.example/page", 600, 750);
        assertThat(data).isPresent();
        // CC-G144 without the paragraphs wpautop adds afterwards (the cached HTML has none)
        assertThat(data.get().get("html").textValue())
                .isEqualTo("<blockquote class=\"wp-embedded-content\" data-secret=\"" + SECRET + "\">Quote<a"
                        + " href=\"https://unknown.example/p\">link</a></blockquote><iframe"
                        + " class=\"wp-embedded-content\" sandbox=\"allow-scripts\" security=\"restricted\""
                        + " style=\"position: absolute; visibility: hidden;\" title=\"Untrusted\""
                        + " src=\"https://unknown.example/embed/1#?secret=" + SECRET + "\" data-secret=\"" + SECRET
                        + "\" width=\"600\" height=\"338\"></iframe>");
        // the provider's other members as received, html replaced in place
        assertThat(fieldNames(data.get())).containsExactly("type", "title", "html");
        assertThat(asked).containsExactly("https://unknown.example/oembed|https://unknown.example/page|600|750");
        assertThat(untrusted.html("https://unknown.example/page", 600, 750))
                .contains(data.get().get("html").textValue());

        // OEmbedProxyDbTest.anUntrustedProviderIsFiltered's quoted answer, as the controller gave it before
        OEmbed local = service(
                List.of(),
                Map.of(
                        "https://unknown.example/quoted/1",
                        QUOTED.replace("local.invalid/quoted", "unknown.example/quoted")));
        assertThat(local.data("https://unknown.example/quoted/1", 600, 750)
                        .orElseThrow()
                        .get("html")
                        .textValue())
                .isEqualTo("<blockquote class=\"wp-embedded-content\" data-secret=\"" + SECRET
                        + "\"><a href=\"https://unknown.example/quoted/1\">Quoted</a></blockquote><iframe"
                        + " class=\"wp-embedded-content\" sandbox=\"allow-scripts\" security=\"restricted\""
                        + " style=\"position: absolute; visibility: hidden;\" title=\"Quoted\""
                        + " src=\"https://local.invalid/frame#?secret=" + SECRET + "\" data-secret=\"" + SECRET
                        + "\" width=\"100\" height=\"50\"></iframe>");

        // trusted: only titled and stripped of newlines
        OEmbed trusted = service(List.of("Unknown"), Map.of("https://unknown.example/page", G144));
        assertThat(trusted.data("https://unknown.example/page", 600, 750)
                        .orElseThrow()
                        .get("html")
                        .textValue())
                .isEqualTo("<blockquote class=\"x\" onclick=\"evil()\"><p>Quote</p><a"
                        + " href=\"https://unknown.example/p\">link</a></blockquote><script"
                        + " src=\"https://unknown.example/e.js\"></script><iframe title=\"Untrusted\""
                        + " src=\"https://unknown.example/embed/1\" width=\"600\" height=\"338\" onload=\"x()\""
                        + " style=\"border:0\"></iframe>");

        // no provider matches: empty, and nothing is fetched
        asked.clear();
        assertThat(untrusted.data("https://pages.invalid/page", 600, 750)).isEmpty();
        assertThat(untrusted.html("https://pages.invalid/page", 600, 750)).isEmpty();
        assertThat(asked).isEmpty();
    }

    @Test
    void unbuildableHtmlIsFalseAndAFailedFetchIsEmpty() {
        OEmbed service = service(
                List.of(),
                Map.of(
                        "https://unknown.example/video", "{\"type\":\"video\",\"title\":\"No html\"}",
                        "https://unknown.example/open", "{\"type\":\"rich\",\"html\":\"<iframe src=\\\"x\\\">\"}"));
        ObjectNode video =
                service.data("https://unknown.example/video", 600, 750).orElseThrow();
        assertThat(video.get("html").isBoolean()).isTrue();
        assertThat(video.get("html").booleanValue()).isFalse();
        assertThat(service.html("https://unknown.example/video", 600, 750)).isEmpty();
        // the untrusted filter finds no closed iframe: html false
        assertThat(service.data("https://unknown.example/open", 600, 750)
                        .orElseThrow()
                        .get("html")
                        .booleanValue())
                .isFalse();
        // the provider matched but the fetch failed
        assertThat(service.data("https://unknown.example/missing", 600, 750)).isEmpty();
    }

    @Test
    void secretsAreTenAlphanumerics() {
        OEmbedSecrets secrets = new OEmbedSecrets();
        String first = secrets.next();
        assertThat(first).hasSize(10);
        for (int i = 0; i < first.length(); i++) {
            char c = first.charAt(i);
            assertThat((c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9'))
                    .as(first)
                    .isTrue();
        }
        assertThat(secrets.next()).isNotEqualTo(first);
    }

    /** The service over the provider {@code Unknown} ({@code https://unknown.example/*}) with canned answers by URL. */
    private OEmbed service(List<String> trusted, Map<String, String> answers) {
        OEmbed service = new OEmbed();
        service.providers = OEmbedProviders.of(
                false,
                Map.of("Unknown", "https://unknown.example/oembed"),
                Map.of("Unknown", List.of("https://unknown.example/*")),
                trusted);
        service.fetch = new OEmbedFetch() {
            @Override
            public Optional<ObjectNode> fetch(String endpoint, String url, long maxwidth, long maxheight) {
                asked.add(endpoint + "|" + url + "|" + maxwidth + "|" + maxheight);
                String answer = answers.get(url);
                if (answer == null) {
                    return Optional.empty();
                }
                try {
                    return Optional.of((ObjectNode) MAPPER.readTree(answer));
                } catch (Exception e) {
                    throw new IllegalStateException(e);
                }
            }
        };
        service.secrets = new OEmbedSecrets() {
            @Override
            public String next() {
                return SECRET;
            }
        };
        return service;
    }

    private static List<String> fieldNames(JsonNode node) {
        List<String> names = new ArrayList<>();
        node.fieldNames().forEachRemaining(names::add);
        return names;
    }
}
