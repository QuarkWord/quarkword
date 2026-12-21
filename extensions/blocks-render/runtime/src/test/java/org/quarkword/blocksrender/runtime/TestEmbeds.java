package org.quarkword.blocksrender.runtime;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.quarkword.blocksrender.ThemeSupports;
import org.quarkword.core.OptionStore;
import org.quarkword.core.PostId;
import org.quarkword.core.SiteId;
import org.quarkword.oembed.OEmbed;
import org.quarkword.oembed.OEmbedHtml;
import org.quarkword.posts.InternalPostMeta;
import org.quarkword.posts.OEmbedCachePosts;

/**
 * The embeds of the test chain without a network. {@link Canned} is an oEmbed service whose providers are
 * the WordPress 7.1.3 providers the tests use (YouTube watch and youtu.be, Vimeo, Flickr, Scribd: trusted, as
 * WordPress trusts its own list) plus {@code unknown.example} (untrusted, standing for a discovered provider), and
 * whose exchanges answer from canned responses the way the behaviour document's probe harness does: the first needle found in the request
 * URL WordPress would send gives the status and body, no needle is a failed request. {@link MapMeta} is the internal
 * post meta in memory.
 */
final class TestEmbeds {

    /** The secret the untrusted filter gets, so outputs can be pinned. */
    static final String SECRET = "6bDP81Jv51";

    /** The canned YouTube answer. */
    static final String YOUTUBE = "{\"type\":\"video\",\"version\":\"1.0\",\"title\":\"My \\\"Video\\\"\","
            + "\"provider_name\":\"YouTube\",\"width\":500,\"height\":281,\"html\":\"<iframe width=\\\"500\\\""
            + " height=\\\"281\\\" src=\\\"https://www.youtube.com/embed/abc123?feature=oembed\\\" frameborder=\\\"0\\\""
            + " allow=\\\"autoplay\\\" allowfullscreen></iframe>\"}";

    /** YouTube's iframe after the title filter. */
    static final String YT = "<iframe title=\"My &quot;Video&quot;\" width=\"500\" height=\"281\""
            + " src=\"https://www.youtube.com/embed/abc123?feature=oembed\" frameborder=\"0\" allow=\"autoplay\""
            + " allowfullscreen></iframe>";

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private TestEmbeds() {}

    /**
     * An embed shortcode over {@code oembed} and {@code meta}, with the given theme and options, and cache posts of its
     * own in memory for site 1.
     */
    static EmbedShortcode shortcode(
            Canned oembed, InternalPostMeta meta, ThemeSupports theme, OptionStore options, int maxFetches) {
        return shortcode(oembed, meta, new MapCachePosts(), theme, options, maxFetches);
    }

    /** An embed shortcode over {@code oembed}, {@code meta} and {@code cachePosts}, on site 1. */
    static EmbedShortcode shortcode(
            Canned oembed,
            InternalPostMeta meta,
            OEmbedCachePosts cachePosts,
            ThemeSupports theme,
            OptionStore options,
            int maxFetches) {
        return new EmbedShortcode(
                oembed, theme, new EmbedCache(meta), cachePosts, () -> Optional.of(SiteId.of(1)), options, maxFetches);
    }

    /** The {@code oembed_cache} posts of one site in memory: the content by key, with counted reads and writes. */
    static final class MapCachePosts implements OEmbedCachePosts {

        final Map<String, String> posts = new LinkedHashMap<>();
        int reads;
        int writes;

        @Override
        public Optional<String> find(String key) {
            reads++;
            return Optional.ofNullable(posts.get(key));
        }

        @Override
        public boolean store(String key, String html) {
            writes++;
            posts.put(key, html);
            return true;
        }

        @Override
        public boolean storeUnknown(String key) {
            writes++;
            return posts.putIfAbsent(key, UNKNOWN) == null;
        }
    }

    /**
     * The {@code oembed_cache} posts over the parity driver's fake database, which keeps nothing (its
     * {@code wp-content/db.php} answers every query but the options' with no rows and writes no row): no post is
     * found and no write is kept, so WordPress's lookups there never find what its inserts wrote.
     */
    static final class NoCachePosts implements OEmbedCachePosts {

        @Override
        public Optional<String> find(String key) {
            return Optional.empty();
        }

        @Override
        public boolean store(String key, String html) {
            return false;
        }

        @Override
        public boolean storeUnknown(String key) {
            return false;
        }
    }

    /** The canned answer of one needle. */
    record Answer(int code, String body) {}

    /** One provider exchange: the URL and the sizes asked for. */
    record Request(String url, long maxwidth, long maxheight) {}

    /** The oEmbed service over canned answers. */
    static final class Canned extends OEmbed {

        private final Map<String, Answer> answers = new LinkedHashMap<>();
        private final boolean providers;
        final List<Request> requests = new ArrayList<>();

        Canned() {
            this.providers = true;
        }

        private Canned(boolean providers) {
            this.providers = providers;
        }

        /** A service that knows no provider. */
        static Canned noProviders() {
            return new Canned(false);
        }

        Canned(Map<String, Answer> answers) {
            this();
            this.answers.putAll(answers);
        }

        /** Replaces the answers. */
        Canned answers(Map<String, Answer> answers) {
            this.answers.clear();
            this.answers.putAll(answers);
            return this;
        }

        Canned answer(String needle, int code, String body) {
            answers.put(needle, new Answer(code, body));
            return this;
        }

        @Override
        public boolean hasProvider(String url) {
            return providers && endpoint(url) != null;
        }

        @Override
        public Optional<ObjectNode> data(String url, long width, long height) {
            String endpoint = providers ? endpoint(url) : null;
            if (endpoint == null) {
                return Optional.empty();
            }
            requests.add(new Request(url, width, height));
            String target = endpoint + "?maxwidth=" + width + "&maxheight=" + height + "&url=" + urlencode(url)
                    + "&dnt=1&format=json";
            Answer answer = null;
            for (Map.Entry<String, Answer> entry : answers.entrySet()) {
                if (target.contains(entry.getKey())) {
                    answer = entry.getValue();
                    break;
                }
            }
            if (answer == null || answer.code() == 501) {
                return Optional.empty();
            }
            JsonNode body;
            try {
                body = MAPPER.readTree(answer.body().strip());
            } catch (Exception e) {
                return Optional.empty();
            }
            if (!(body instanceof ObjectNode object)) {
                return Optional.empty();
            }
            Optional<String> html = OEmbedHtml.build(object, url);
            if (html.isPresent()) {
                String type = object.path("type").asText("");
                String text = html.get();
                if (type.equals("video") || type.equals("rich")) {
                    text = OEmbedHtml.titled(
                            text,
                            object.path("title").isTextual()
                                    ? object.get("title").textValue()
                                    : "");
                    if (endpoint.startsWith("https://unknown.example/")) {
                        html = OEmbedHtml.untrusted(text, SECRET);
                        text = html.orElse(null);
                    }
                }
                if (text != null) {
                    html = Optional.of(OEmbedHtml.stripNewlines(text));
                }
            }
            object.put("html", html.orElse(""));
            return Optional.of(object);
        }

        @Override
        public Optional<String> html(String url, long width, long height) {
            return data(url, width, height)
                    .map(object -> object.path("html").asText(""))
                    .filter(html -> !html.isEmpty());
        }

        /** The endpoint WordPress's provider list gives the URL, among the providers the tests use; null for none. */
        static String endpoint(String url) {
            String lower = asciiLower(url);
            for (String[] provider : PROVIDERS) {
                for (int i = 1; i < provider.length; i++) {
                    if (lower.contains(provider[i])) {
                        return provider[0];
                    }
                }
            }
            return null;
        }

        /**
         * Each provider's endpoint, then the texts one of which a matching URL holds: {@code http(s)://}, an optional
         * subdomain the tests use and the rest.
         */
        private static final List<String[]> PROVIDERS = List.of(
                needles("https://www.youtube.com/oembed", List.of("", "www.", "m."), "youtube.com/watch"),
                needles("https://www.youtube.com/oembed", List.of(""), "youtu.be/"),
                needles("https://vimeo.com/api/oembed.json", List.of("", "www.", "player."), "vimeo.com/"),
                needles("https://www.flickr.com/services/oembed/", List.of("", "www."), "flickr.com/"),
                needles("https://www.scribd.com/services/oembed", List.of("", "www."), "scribd.com/doc/"),
                needles("https://unknown.example/oembed", List.of(""), "unknown.example/"));

        private static String[] needles(String endpoint, List<String> prefixes, String rest) {
            List<String> out = new ArrayList<>(List.of(endpoint));
            for (String scheme : List.of("http://", "https://")) {
                for (String prefix : prefixes) {
                    out.add(scheme + prefix + rest);
                }
            }
            return out.toArray(String[]::new);
        }

        private static String asciiLower(String text) {
            StringBuilder out = new StringBuilder(text.length());
            for (int i = 0; i < text.length(); i++) {
                char c = text.charAt(i);
                out.append(c >= 'A' && c <= 'Z' ? (char) (c + 32) : c);
            }
            return out.toString();
        }
    }

    /** PHP's urlencode. */
    static String urlencode(String text) {
        StringBuilder out = new StringBuilder();
        for (byte b : text.getBytes(StandardCharsets.UTF_8)) {
            int c = b & 0xFF;
            if ((c >= 'a' && c <= 'z')
                    || (c >= 'A' && c <= 'Z')
                    || (c >= '0' && c <= '9')
                    || c == '-'
                    || c == '_'
                    || c == '.') {
                out.append((char) c);
            } else if (c == ' ') {
                out.append('+');
            } else {
                out.append('%').append("0123456789ABCDEF".charAt(c >> 4)).append("0123456789ABCDEF".charAt(c & 0xF));
            }
        }
        return out.toString();
    }

    /** Internal post meta in memory, with WordPress's add-unique and update rules. */
    static final class MapMeta implements InternalPostMeta {

        private final Map<Long, Map<String, List<JsonNode>>> rows = new HashMap<>();
        int reads;
        int writes;

        @Override
        public List<JsonNode> get(PostId post, String key) {
            reads++;
            return List.copyOf(rows.getOrDefault(post.value(), Map.of()).getOrDefault(key, List.of()));
        }

        @Override
        public boolean addUnique(PostId post, String key, JsonNode value) {
            writes++;
            List<JsonNode> values = rows.computeIfAbsent(post.value(), k -> new LinkedHashMap<>())
                    .computeIfAbsent(key, k -> new ArrayList<>());
            if (!values.isEmpty()) {
                return false;
            }
            values.add(value);
            return true;
        }

        @Override
        public void update(PostId post, String key, JsonNode value) {
            writes++;
            List<JsonNode> values = rows.computeIfAbsent(post.value(), k -> new LinkedHashMap<>())
                    .computeIfAbsent(key, k -> new ArrayList<>());
            if (values.isEmpty()) {
                values.add(value);
            } else {
                values.replaceAll(v -> value);
            }
        }

        int prefixReads;
        int batches;

        @Override
        public Map<String, List<JsonNode>> withPrefix(PostId post, String prefix) {
            prefixReads++;
            Map<String, List<JsonNode>> out = new LinkedHashMap<>();
            rows.getOrDefault(post.value(), Map.of()).forEach((key, values) -> {
                if (key.startsWith(prefix) && !values.isEmpty()) {
                    out.put(key, List.copyOf(values));
                }
            });
            return out;
        }

        @Override
        public void apply(PostId post, List<Change> changes) {
            batches++;
            for (Change change : changes) {
                if (change.addUnique()) {
                    addUnique(post, change.key(), change.value());
                } else {
                    update(post, change.key(), change.value());
                }
            }
        }

        /** Forgets every row. */
        void clear() {
            rows.clear();
        }

        /** The post's meta, keys in first-written order. */
        Map<String, List<JsonNode>> of(long post) {
            return rows.getOrDefault(post, Map.of());
        }
    }
}
