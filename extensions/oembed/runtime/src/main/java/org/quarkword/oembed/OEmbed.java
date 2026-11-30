package org.quarkword.oembed;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.BooleanNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.node.TextNode;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.Optional;

/**
 * WordPress's oEmbed consumer without discovery: the first allow-listed provider whose scheme matches a URL is asked
 * for its data, and the data's {@code html} is rebuilt by type, titled, filtered unless the provider is trusted, and
 * stripped of newlines. Nothing is cached here; callers keep their own caches.
 */
@ApplicationScoped
public class OEmbed {

    @Inject
    OEmbedProviders providers;

    @Inject
    OEmbedFetch fetch;

    @Inject
    OEmbedSecrets secrets;

    /**
     * The provider's data for {@code url}, its members as received, with {@code html} replaced in place by the rebuilt,
     * titled, filtered (unless trusted) and newline-stripped HTML, or by {@code false} when no HTML can be built or the
     * filter keeps none. Empty when no provider matches or the fetch fails.
     */
    public Optional<ObjectNode> data(String url, long width, long height) {
        Optional<OEmbedProviders.Match> match = providers.find(url);
        if (match.isEmpty()) {
            return Optional.empty();
        }
        Optional<ObjectNode> data = fetch.fetch(match.get().endpoint(), url, width, height);
        if (data.isEmpty()) {
            return Optional.empty();
        }
        ObjectNode object = data.get();
        Optional<String> html = OEmbedHtml.build(object, url);
        if (html.isPresent()) {
            String type = object.path("type").asText("");
            String text = html.get();
            if (type.equals("video") || type.equals("rich")) {
                text = OEmbedHtml.titled(
                        text,
                        object.path("title").isTextual() ? object.get("title").textValue() : "");
                if (!providers.trusted(match.get().provider())) {
                    html = OEmbedHtml.untrusted(text, secrets.next());
                    text = html.orElse(null);
                }
            }
            if (text != null) {
                html = Optional.of(OEmbedHtml.stripNewlines(text));
            }
        }
        object.set("html", html.<JsonNode>map(TextNode::valueOf).orElse(BooleanNode.FALSE));
        return Optional.of(object);
    }

    /** Whether an allow-listed provider's scheme matches {@code url}, so that {@link #data} would ask it. */
    public boolean hasProvider(String url) {
        return providers.find(url).isPresent();
    }

    /** The HTML of {@link #data}: its {@code html} when that is a non-empty string, else empty. */
    public Optional<String> html(String url, long width, long height) {
        return data(url, width, height)
                .map(object -> object.get("html"))
                .filter(html ->
                        html != null && html.isTextual() && !html.textValue().isEmpty())
                .map(JsonNode::textValue);
    }
}
