package org.quarkword.blocksrender.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.TextNode;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;
import org.quarkword.blocksrender.ThemeSupports;
import org.quarkword.core.OptionStore;
import org.quarkword.core.PostId;
import org.quarkword.core.SiteId;
import org.quarkword.lib.phpserialize.PhpInt;
import org.quarkword.lib.phpserialize.PhpString;
import org.quarkword.lib.phpserialize.PhpValue;
import org.quarkword.oembed.OEmbedSecrets;
import org.quarkword.posts.OEmbedCachePosts;

/**
 * The {@code [embed]} shortcode and autoembed in the chain, with canned provider answers: the
 * expectations are the CC items' values, completed from the php runs of the render driver (the parity cases
 * {@code t12-*}). The post is 7 (P4) unless a case says otherwise; the theme sets no content width.
 */
class EmbedTest {

    static final String U = "https://www.youtube.com/watch?v=abc123";
    static final String YT = TestEmbeds.YT;
    static final String DEFAULT_KEY = "a0e3844a9f56043cf8b99717da5274ec";
    static final PostId P4 = PostId.of(7);

    /** The canned provider answers of the content-chain behaviour document's embed items. */
    static Map<String, TestEmbeds.Answer> readerB() {
        Map<String, TestEmbeds.Answer> answers = new LinkedHashMap<>();
        answers.put("youtube.com/oembed", new TestEmbeds.Answer(200, TestEmbeds.YOUTUBE));
        answers.put(
                "flickr.com/services/oembed",
                new TestEmbeds.Answer(
                        200,
                        "{\"type\":\"photo\",\"url\":\"https://live.staticflickr.com/1/a.jpg\",\"width\":\"1024\","
                                + "\"height\":768,\"title\":\"Sun & sea\"}"));
        answers.put(
                "scribd.com/services/oembed", new TestEmbeds.Answer(200, "{\"type\":\"link\",\"title\":\"A <doc>\"}"));
        answers.put(
                "unknown.example/oembed",
                new TestEmbeds.Answer(
                        200,
                        "{\"type\":\"rich\",\"title\":\"Untrusted\",\"html\":\"<blockquote class=\\\"x\\\""
                                + " onclick=\\\"evil()\\\"><p>Quote</p><a href=\\\"https://unknown.example/p\\\">link</a>"
                                + "</blockquote>\\n<script src=\\\"https://unknown.example/e.js\\\"></script><iframe"
                                + " src=\\\"https://unknown.example/embed/1\\\" width=\\\"600\\\" height=\\\"338\\\""
                                + " onload=\\\"x()\\\" style=\\\"border:0\\\"></iframe>\"}"));
        answers.put(
                "vimeo.com/api/oembed",
                new TestEmbeds.Answer(
                        200,
                        "{\"type\":\"video\",\"title\":\"Vim\",\"html\":\"<iframe"
                                + " src=\\\"https://player.vimeo.com/video/1\\\" width=\\\"500\\\" height=\\\"281\\\""
                                + " title=\\\"Already titled\\\"\\nframeborder=\\\"0\\\"></iframe>\"}"));
        return answers;
    }

    final TestEmbeds.Canned oembed = new TestEmbeds.Canned(readerB());
    final TestEmbeds.MapMeta meta = new TestEmbeds.MapMeta();

    TestChain chain(ThemeSupports supports, OptionStore options, int maxFetches) {
        return TestChain.builder()
                .supports(supports)
                .embeds(TestEmbeds.shortcode(oembed, meta, supports, options, maxFetches))
                .build();
    }

    TestChain chain() {
        return chain(TestChain.classicSupports(), TestChain.options("http://example.org", "1"), 20);
    }

    String run(String content) {
        return chain().run(content);
    }

    /** {@code work} inside one render scope, as one WordPress request. */
    static <T> T oneRequest(Supplier<T> work) {
        return ScopeAccess.runIn(new RequestRenderScope(), work);
    }

    List<TestEmbeds.Request> requests() {
        return oembed.requests;
    }

    static TestEmbeds.Request asked(String url, long width, long height) {
        return new TestEmbeds.Request(url, width, height);
    }

    Map<String, List<JsonNode>> metaOf() {
        return meta.of(7);
    }

    static Map<String, PhpValue> defaults() {
        Map<String, PhpValue> attrs = new LinkedHashMap<>();
        attrs.put("width", new PhpInt(500));
        attrs.put("height", new PhpInt(750));
        return attrs;
    }

    @Test
    void shortcodeEmbedsAndCachesOnThePost() {
        assertThat(run("[embed]" + U + "[/embed]")).isEqualTo("<p>" + YT + "</p>\n");
        assertThat(requests()).containsExactly(asked(U, 500, 750));
        assertThat(metaOf()).containsOnlyKeys("_oembed_" + DEFAULT_KEY, "_oembed_time_" + DEFAULT_KEY);
        assertThat(metaOf().get("_oembed_" + DEFAULT_KEY)).containsExactly(TextNode.valueOf(YT));
        assertThat(metaOf().get("_oembed_time_" + DEFAULT_KEY).get(0).asLong()).isGreaterThan(1_700_000_000L);
    }

    @Test
    void sizesComeFromTheAttributesOrTheContentWidth() {
        run("[embed width=\"320\" height=\"240\"]" + U + "[/embed]");
        chain(
                        TestChain.withContentWidth(TestChain.classicSupports(), OptionalInt.of(640)),
                        TestChain.options("h", "1"),
                        20)
                .run("[embed]" + U + "[/embed]");
        chain(
                        TestChain.withContentWidth(TestChain.classicSupports(), OptionalInt.of(900)),
                        TestChain.options("h", "1"),
                        20)
                .run(U);
        chain(
                        TestChain.withContentWidth(TestChain.classicSupports(), OptionalInt.of(0)),
                        TestChain.options("h", "1"),
                        20)
                .run("[embed]https://vimeo.com/2[/embed]");
        assertThat(requests())
                .containsExactly(
                        asked(U, 320, 240),
                        asked(U, 640, 960),
                        asked(U, 900, 1000),
                        asked("https://vimeo.com/2", 500, 750));
        // the shortcode's values stay strings in the key, in the defaults' places (php: key-order, key-width)
        assertThat(metaOf())
                .containsKeys(
                        "_oembed_01d9948f4a0c7ae648d910030cc61d6e",
                        "_oembed_8ab1a8caf9e1e412b396050e1fee51cb",
                        "_oembed_783377e8e7f86a2ee6e7b8eda856feeb");
    }

    @Test
    void cacheKeyIsMd5OfUrlAndSerializedAttributes() {
        assertThat(EmbedCache.key(U, defaults())).isEqualTo(DEFAULT_KEY);
        Map<String, PhpValue> strings = new LinkedHashMap<>();
        strings.put("width", PhpString.of("320"));
        strings.put("height", new PhpInt(750));
        assertThat(EmbedCache.key(U, strings)).isEqualTo("c1a6542292b6f8477dc098d246bbb9d7");
        Map<String, PhpValue> both = new LinkedHashMap<>();
        both.put("width", PhpString.of("320"));
        both.put("height", PhpString.of("240"));
        assertThat(EmbedCache.key(U, both)).isEqualTo("01d9948f4a0c7ae648d910030cc61d6e");
        // other attributes follow, positional ones renumbered from 0 (php: key-extra, key-src)
        run("[embed foo bar=1 5=\"x\"]" + U + "[/embed]");
        run("[embed src=\"" + U + "\" width=\"\"][/embed]");
        assertThat(metaOf())
                .containsKeys("_oembed_fcc6716ec4a0681670aae8e4c2dc6358", "_oembed_c5938df5fd2a7e670fe13ed249ef0fc6");
        assertThat(requests()).containsExactly(asked(U, 500, 750), asked(U, 0, 750));
    }

    @Test
    void ownLineUrlsBecomeEmbeds() {
        assertThat(run("Intro\n\n" + U + "\n\nOutro")).isEqualTo("<p>Intro</p>\n<p>" + YT + "</p>\n<p>Outro</p>\n");
        assertThat(run("   " + U + "   ")).isEqualTo("<p>   " + YT + "   </p>\n");
        assertThat(run("<p>" + U + "</p>")).isEqualTo("<p>" + YT + "</p>\n");
        assertThat(run("<div\nclass=\"a\">\n" + U + "\n</div>"))
                .isEqualTo("<div\nclass=\"a\"><br />\n" + YT + "\n</div>\n");
        // a URL inside text stays and nothing is asked
        assertThat(run("See " + U + " for more.")).isEqualTo("<p>See " + U + " for more.</p>\n");
        // one request: the post's cache answers the later renders
        assertThat(requests()).hasSize(1);
    }

    @Test
    void unknownUrlsFallBack() {
        // the shortcode links, autoembed leaves the URL; both cache {{unknown}} without a time
        assertThat(run("[embed]https://noembed.example/x[/embed]"))
                .isEqualTo("<p><a href=\"https://noembed.example/x\">https://noembed.example/x</a></p>\n");
        assertThat(run("https://noembed.example/x")).isEqualTo("<p>https://noembed.example/x</p>\n");
        assertThat(metaOf()).containsOnlyKeys("_oembed_39c88c06d98880054e9e79861812f690");
        assertThat(metaOf().get("_oembed_39c88c06d98880054e9e79861812f690"))
                .containsExactly(TextNode.valueOf(EmbedCache.UNKNOWN));
        assertThat(requests()).isEmpty();
        // a provider's 404 without a body is the fallback too
        oembed.answers(Map.of("format=json", new TestEmbeds.Answer(404, "")));
        assertThat(run("[embed]https://www.scribd.com/doc/1/x[/embed]"))
                .isEqualTo("<p><a href=\"https://www.scribd.com/doc/1/x\">https://www.scribd.com/doc/1/x</a></p>\n");
        assertThat(metaOf())
                .containsEntry(
                        "_oembed_b2c800415acab409591ac3518937a43c", List.of(TextNode.valueOf(EmbedCache.UNKNOWN)));
        // a 501 (WordPress would ask for XML, D-row) is a failure
        oembed.answers(Map.of("format=json", new TestEmbeds.Answer(501, "")));
        assertThat(run("https://www.scribd.com/doc/2/x")).isEqualTo("<p>https://www.scribd.com/doc/2/x</p>\n");
    }

    @Test
    void withoutAPostTheCacheIsTheSitesCachePost() {
        TestEmbeds.MapCachePosts cachePosts = new TestEmbeds.MapCachePosts();
        ThemeSupports supports = TestChain.classicSupports();
        TestChain chain = TestChain.builder()
                .supports(supports)
                .embeds(TestEmbeds.shortcode(
                        oembed, meta, cachePosts, supports, TestChain.options("http://example.org", "1"), 20))
                .build();
        TestBlocks.Context none = new TestBlocks.Context(Optional.empty());
        // the first render asks and keeps the answer in the post named by the key; the second asks nothing
        assertThat(chain.run("[embed]" + U + "[/embed]", none)).isEqualTo("<p>" + YT + "</p>\n");
        assertThat(chain.run("[embed]" + U + "[/embed]", none)).isEqualTo("<p>" + YT + "</p>\n");
        assertThat(requests()).hasSize(1);
        assertThat(cachePosts.posts).containsExactly(Map.entry("a0e3844a9f56043cf8b99717da5274ec", YT));
        assertThat(meta.writes).isZero();
        // a URL that gives nothing keeps {{unknown}}, which later renders answer with the fallback
        int writes = cachePosts.writes;
        assertThat(chain.run("[embed]https://noembed.example/x[/embed]", none))
                .isEqualTo("<p><a href=\"https://noembed.example/x\">https://noembed.example/x</a></p>\n");
        assertThat(chain.run("[embed]https://noembed.example/x[/embed]", none))
                .isEqualTo("<p><a href=\"https://noembed.example/x\">https://noembed.example/x</a></p>\n");
        assertThat(cachePosts.writes - writes).isEqualTo(1);
        assertThat(cachePosts.posts).containsValue("{{unknown}}").hasSize(2);
        // content PHP counts as empty is no cache: the URL is asked again and its post takes the HTML
        cachePosts.posts.put("a0e3844a9f56043cf8b99717da5274ec", "0");
        assertThat(chain.run("[embed]" + U + "[/embed]", none)).isEqualTo("<p>" + YT + "</p>\n");
        assertThat(requests()).hasSize(2);
        assertThat(cachePosts.posts).containsEntry("a0e3844a9f56043cf8b99717da5274ec", YT);
        // one render reads a key once, however often the content names it
        int reads = cachePosts.reads;
        assertThat(oneRequest(() -> chain.run(U + "\n\n[embed]" + U + "[/embed]\n\n" + U, none)))
                .isEqualTo("<p>" + YT + "</p>\n<p>" + YT + "</p>\n<p>" + YT + "</p>\n");
        assertThat(cachePosts.reads - reads).isEqualTo(1);
        assertThat(requests()).hasSize(2);
    }

    @Test
    void withoutAPostAWriteThatWroteNothingIsLookedUpAgain() {
        // WordPress looks the cache post up on each use: when its insert kept nothing (the parity driver's fake
        // database, t12-g132), every use of the key in the request asks again, HTML or nothing alike
        TestEmbeds.MapCachePosts kept = new TestEmbeds.MapCachePosts();
        TestEmbeds.NoCachePosts lost = new TestEmbeds.NoCachePosts();
        OEmbedCachePosts cachePosts = new OEmbedCachePosts() {
            @Override
            public Optional<String> find(String key) {
                return kept.find(key);
            }

            @Override
            public boolean store(String key, String html) {
                return lost.store(key, html);
            }

            @Override
            public boolean storeUnknown(String key) {
                return lost.storeUnknown(key);
            }
        };
        ThemeSupports supports = TestChain.classicSupports();
        TestChain chain = TestChain.builder()
                .supports(supports)
                .embeds(TestEmbeds.shortcode(
                        oembed, meta, cachePosts, supports, TestChain.options("http://example.org", "1"), 20))
                .build();
        TestBlocks.Context none = new TestBlocks.Context(Optional.empty());
        String unknown = "https://noembed.example/x";
        assertThat(oneRequest(() -> chain.run(
                        "[embed]" + U + "[/embed]\n\n[embed]" + U + "[/embed]\n\n[embed]" + unknown
                                + "[/embed]\n\n[embed]" + unknown + "[/embed]",
                        none)))
                .isEqualTo("<p>" + YT + "</p>\n<p>" + YT + "</p>\n<p><a href=\"" + unknown + "\">" + unknown
                        + "</a></p>\n<p><a href=\"" + unknown + "\">" + unknown + "</a></p>\n");
        // no provider knows the second URL: nothing is asked, {{unknown}} is written and lost
        assertThat(requests()).extracting(TestEmbeds.Request::url).containsExactly(U, U);
        // each use after a lost write reads the post again
        assertThat(kept.reads).isEqualTo(4);
        // a post that was written is what the next use finds: one read, one fetch
        TestEmbeds.MapCachePosts written = new TestEmbeds.MapCachePosts();
        TestChain keeping = TestChain.builder()
                .supports(supports)
                .embeds(TestEmbeds.shortcode(
                        oembed, meta, written, supports, TestChain.options("http://example.org", "1"), 20))
                .build();
        oembed.requests.clear();
        assertThat(oneRequest(() -> keeping.run("[embed]" + U + "[/embed]\n\n[embed]" + U + "[/embed]", none)))
                .isEqualTo("<p>" + YT + "</p>\n<p>" + YT + "</p>\n");
        assertThat(requests()).hasSize(1);
        assertThat(written.reads).isEqualTo(1);
    }

    @Test
    void theUrlAsTheShortcodeGivesIt() {
        // &amp; becomes &
        run("[embed]" + U + "&amp;t=10[/embed]");
        // src without content
        assertThat(run("[embed src=\"" + U + "\"][/embed]")).isEqualTo("<p>" + YT + "</p>\n");
        // "0" counts as empty
        assertThat(run("[embed][/embed]")).isEmpty();
        assertThat(run("[embed]0[/embed]")).isEmpty();
        // no closer; the URL left on its line is autoembedded
        assertThat(run("[embed]" + U)).isEqualTo("<p>" + YT + "</p>\n");
        // not trimmed
        run("[embed] " + U + " [/embed]");
        // src is an attribute, so its key differs from the plain shortcode's
        assertThat(requests())
                .containsExactly(
                        asked(U + "&t=10", 500, 750),
                        asked(U, 500, 750),
                        asked(U, 500, 750),
                        asked(" " + U + " ", 500, 750));
        assertThat(metaOf()).containsKey("_oembed_da07a742c65484f6347e9f4584e80306");
    }

    @Test
    void providerTypesRenderAsWordPressBuildsThem() {
        // without content tags
        assertThat(run("https://www.flickr.com/photos/x/1"))
                .isEqualTo(
                        "<p><a href=\"https://www.flickr.com/photos/x/1\"><img src=\"https://live.staticflickr.com/1/a.jpg\""
                                + " alt=\"Sun &amp; sea\" width=\"1024\" height=\"768\" /></a></p>\n");
        assertThat(run("https://www.scribd.com/doc/123/title"))
                .isEqualTo("<p><a href=\"https://www.scribd.com/doc/123/title\">A &lt;doc&gt;</a></p>\n");
        assertThat(run("https://vimeo.com/1"))
                .isEqualTo("<p><iframe title=\"Already titled\" src=\"https://player.vimeo.com/video/1\" width=\"500\""
                        + " height=\"281\" frameborder=\"0\"></iframe></p>\n");
    }

    @Test
    void untrustedHtmlIsFilteredAndQueuesTheEmbedScript() {
        // with the secret normalised; the provider stands for a discovered one
        String out = oneRequest(() -> {
            String html = run("https://unknown.example/page");
            assertThat(ScopeAccess.current().assets().scripts()).containsExactly("wp-embed");
            return html;
        });
        String s = TestEmbeds.SECRET;
        assertThat(out)
                .isEqualTo("<blockquote class=\"wp-embedded-content\" data-secret=\"" + s + "\"><p>Quote<a"
                        + " href=\"https://unknown.example/p\">link</a></p></blockquote>\n<p><iframe"
                        + " class=\"wp-embedded-content\" sandbox=\"allow-scripts\" security=\"restricted\""
                        + " style=\"position: absolute; visibility: hidden;\" title=\"Untrusted\""
                        + " src=\"https://unknown.example/embed/1#?secret=" + s + "\" data-secret=\"" + s
                        + "\" width=\"600\" height=\"338\"></iframe></p>\n");
        // the cached HTML has no paragraphs (wpautop added them)
        assertThat(metaOf().values().iterator().next().get(0).asText())
                .startsWith("<blockquote")
                .doesNotContain("<p><iframe");
        String a = new OEmbedSecrets().next();
        String b = new OEmbedSecrets().next();
        assertThat(a).hasSize(10).isNotEqualTo(b);
        assertThat(a.chars().allMatch(c -> (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9')))
                .isTrue();
    }

    @Test
    void embedHandlersComeFirstAndAreNotCached() {
        // the watch URL through the provider path, cached under its own key
        assertThat(run("https://www.youtube.com/embed/abc123")).isEqualTo("<p>" + YT + "</p>\n");
        assertThat(requests()).containsExactly(asked("https://youtube.com/watch?v=abc123", 500, 750));
        assertThat(metaOf())
                .containsOnlyKeys(
                        "_oembed_181c8d6f64cdae25b5249c816c380e37", "_oembed_time_181c8d6f64cdae25b5249c816c380e37");
        // failing, the watch URL itself (autoembed's answer), whatever the shortcode's size (php: yt-unknown)
        oembed.answers(Map.of());
        assertThat(run("[embed width=\"300\"]https://www.youtube.com/embed/zz[/embed]"))
                .isEqualTo("<p>https://youtube.com/watch?v=zz</p>\n");
        // an own-line audio file plays; with a query string it is a plain URL
        assertThat(run("https://example.org/song.mp3"))
                .isEqualTo(
                        "<audio class=\"wp-audio-shortcode\" id=\"audio-7-1\" preload=\"none\" style=\"width: 100%;\""
                                + " controls=\"controls\"><source type=\"audio/mpeg\" src=\"https://example.org/song.mp3?_=1\" /><a"
                                + " href=\"https://example.org/song.mp3\">https://example.org/song.mp3</a></audio>\n");
        assertThat(run("https://example.org/song.mp3?x=1")).isEqualTo("<p>https://example.org/song.mp3?x=1</p>\n");
        // the video's size needs both attributes
        assertThat(run("[embed width=\"400\" height=\"300\"]https://example.org/clip.mp4[/embed]"))
                .startsWith("<div style=\"width: 400px;\" class=\"wp-video\"><video class=\"wp-video-shortcode\""
                        + " id=\"video-7-1\" width=\"400\" height=\"300\" preload=\"metadata\"");
        assertThat(run("[embed width=\"400\"]https://example.org/clip.mp4[/embed]"))
                .startsWith("<div style=\"width: 640px;\" class=\"wp-video\"><video class=\"wp-video-shortcode\""
                        + " id=\"video-7-1\" width=\"640\" height=\"360\"");
        assertThat(run("https://example.org/clip.webm"))
                .contains("width=\"640\" height=\"360\"")
                .contains("type=\"video/webm\"");
        // a non-numeric width is PHP's 0 (php: video-abc)
        assertThat(run("[embed width=\"abc\" height=\"3.7\"]https://example.org/a.mp4[/embed]"))
                .startsWith("<div style=\"\" class=\"wp-video\"><video class=\"wp-video-shortcode\" id=\"video-7-1\""
                        + " height=\"3\"");
    }

    @Test
    void cachedValuesAreUsedWhateverTheirAge() {
        // a stale entry (time 1) is the answer, nothing is asked
        meta.update(P4, "_oembed_" + DEFAULT_KEY, TextNode.valueOf("<b>OLD</b>"));
        meta.update(P4, "_oembed_time_" + DEFAULT_KEY, TextNode.valueOf("1"));
        assertThat(run("[embed]" + U + "[/embed]")).isEqualTo("<p><b>OLD</b></p>\n");
        assertThat(requests()).isEmpty();
        // a cached {{unknown}}: the shortcode's link, autoembed's plain URL
        meta.update(P4, "_oembed_" + DEFAULT_KEY, TextNode.valueOf(EmbedCache.UNKNOWN));
        assertThat(run("[embed]" + U + "[/embed]\n\n" + U))
                .isEqualTo("<p><a href=\"" + U + "\">" + U + "</a></p>\n<p>" + U + "</p>\n");
        // a value PHP counts as empty is no cache: asked again and replaced (php: empty-cached)
        meta.update(P4, "_oembed_" + DEFAULT_KEY, TextNode.valueOf("0"));
        assertThat(run("[embed]" + U + "[/embed]")).isEqualTo("<p>" + YT + "</p>\n");
        assertThat(metaOf().get("_oembed_" + DEFAULT_KEY)).containsExactly(TextNode.valueOf(YT));
        assertThat(requests()).hasSize(1);
        // a second render makes no request
        assertThat(run("[embed]" + U + "[/embed]")).isEqualTo("<p>" + YT + "</p>\n");
        assertThat(requests()).hasSize(1);
    }

    @Test
    void autoembedFollowsWordPressPlacements() {
        assertThat(run("<a href=\"x\">" + U + "</a>")).isEqualTo("<p><a href=\"x\">" + U + "</a></p>\n");
        assertThat(run(U + " and text")).isEqualTo("<p>" + U + " and text</p>\n");
        assertThat(run("<p class=\"x\">" + U + "</p>")).isEqualTo("<p class=\"x\">" + YT + "</p>\n");
        assertThat(run("<P>" + U + "</P>")).isEqualTo("<p><P>" + YT + "</P></p>\n");
        assertThat(run("<ul>\n<li>" + U + "</li>\n</ul>")).isEqualTo("<ul>\n<li>" + U + "</li>\n</ul>\n");
        assertThat(run("a\r\n" + U + "\r\nb")).isEqualTo("<p>a<br />\n" + YT + "<br />\nb</p>\n");
        assertThat(run("a<br />\n" + U + "<br />\nb")).isEqualTo("<p>a<br />\n" + U + "<br />\nb</p>\n");
        assertThat(run("\t" + U)).isEqualTo("<p>\t" + YT + "</p>\n");
        int before = requests().size();
        // trailing punctuation is part of the URL
        run(U + ".");
        assertThat(requests().get(before)).isEqualTo(asked(U + ".", 500, 750));
        // both embedded, one request (the second is a cache hit)
        meta.clear();
        int start = requests().size();
        assertThat(oneRequest(() -> run(U + "\n" + U))).isEqualTo("<p>" + YT + "<br />\n" + YT + "</p>\n");
        assertThat(requests()).hasSize(start + 1);
    }

    @Test
    void ownSiteUrlsAreNotEmbedded() {
        // D39: no own-site embeds; the fallback, nothing asked or cached
        OptionStore options = new OptionStore() {
            @Override
            public Optional<JsonNode> find(SiteId site, String name) {
                return switch (name) {
                    case "home" -> Optional.of(TextNode.valueOf("http://Example.org/"));
                    case "siteurl" -> Optional.of(TextNode.valueOf("http://example.org"));
                    default -> Optional.empty();
                };
            }

            @Override
            public Map<String, JsonNode> autoloaded(SiteId site) {
                return Map.of();
            }
        };
        TestChain chain = chain(TestChain.classicSupports(), options, 20);
        assertThat(chain.run("[embed]http://example.org/?p=4[/embed]"))
                .isEqualTo("<p><a href=\"http://example.org/?p=4\">http://example.org/?p=4</a></p>\n");
        assertThat(chain.run("https://user@EXAMPLE.org:8080/a")).isEqualTo("<p>https://user@EXAMPLE.org:8080/a</p>\n");
        assertThat(meta.writes).isZero();
        // the handlers still apply to the site's own files
        assertThat(chain.run("http://example.org/song.mp3")).startsWith("<audio class=\"wp-audio-shortcode\"");
        assertThat(EmbedShortcode.host("https://a:b@h.example:80/x?y")).isEqualTo("h.example");
        assertThat(EmbedShortcode.host("no-scheme")).isEmpty();
    }

    @Test
    void aHomeStoredWithTrailingSlashesIsStillThisSite() {
        // get_option drops a stored home's trailing slashes and backslashes (render parity t16-own-home-slash,
        // t16-own-home-backslash pin the D39 difference through the HTTP mock); another host's URL is embedded as usual
        for (String home : List.of("http://example.org/", "http://example.org\\", "http://example.org/\\//")) {
            meta.clear();
            int writes = meta.writes;
            TestChain chain = chain(TestChain.classicSupports(), homeOptions(home), 20);
            assertThat(chain.run("http://example.org/hello/")).isEqualTo("<p>http://example.org/hello/</p>\n");
            assertThat(meta.writes - writes)
                    .as("writes under the home %s", home)
                    .isZero();
        }
        meta.clear();
        int writes = meta.writes;
        TestChain other = chain(TestChain.classicSupports(), homeOptions("http://other.example/"), 20);
        assertThat(other.run("http://example.org/hello/")).isEqualTo("<p>http://example.org/hello/</p>\n");
        assertThat(meta.writes - writes)
                .as("the {{unknown}} row of another site's URL")
                .isEqualTo(1);
    }

    private static OptionStore homeOptions(String home) {
        return new OptionStore() {
            @Override
            public Optional<JsonNode> find(SiteId site, String name) {
                return "home".equals(name) ? Optional.of(TextNode.valueOf(home)) : Optional.empty();
            }

            @Override
            public Map<String, JsonNode> autoloaded(SiteId site) {
                return Map.of();
            }
        };
    }

    @Test
    void fetchesPerRequestAreCapped() {
        // D-row: beyond max-fetches the fallback, nothing cached; the next request asks again
        TestChain chain = chain(TestChain.classicSupports(), TestChain.options("h", "1"), 2);
        StringBuilder content = new StringBuilder();
        for (int i = 0; i < 3; i++) {
            content.append("https://www.youtube.com/watch?v=c").append(i).append("\n");
        }
        String out = oneRequest(() -> chain.run(content.toString()));
        assertThat(out).isEqualTo("<p>" + YT + "<br />\n" + YT + "<br />\nhttps://www.youtube.com/watch?v=c2</p>\n");
        assertThat(requests()).hasSize(2);
        assertThat(metaOf()).hasSize(4);
        // the cached two cost nothing in the next request, so the third is asked
        assertThat(oneRequest(() -> chain.run(content.toString())))
                .isEqualTo("<p>" + YT + "<br />\n" + YT + "<br />\n" + YT + "</p>\n");
        assertThat(requests()).hasSize(3);
        // a URL no provider knows costs nothing
        TestChain one = chain(TestChain.classicSupports(), TestChain.options("h", "1"), 1);
        assertThat(oneRequest(() -> one.run("https://noembed.example/a\n\nhttps://vimeo.com/9")))
                .contains("<iframe title=\"Already titled\"");
    }

    @Test
    void anEmbeddedContentQuoteNeedsWhiteSpaceAfterTheTagName() {
        // wp_maybe_enqueue_oembed_host_js's test, from php
        assertThat(EmbedShortcode.embeddedContentQuote("<blockquote class=\"wp-embedded-content\">x</blockquote>"))
                .isTrue();
        assertThat(EmbedShortcode.embeddedContentQuote("<blockquote\nclass=\"x wp-embedded-content y\">"))
                .isTrue();
        assertThat(EmbedShortcode.embeddedContentQuote("<blockquote title=\"wp-embedded-contentx\">"))
                .isTrue();
        assertThat(EmbedShortcode.embeddedContentQuote("<p><blockquote class=wp-embedded-content>"))
                .isTrue();
        assertThat(EmbedShortcode.embeddedContentQuote(
                        "<blockquote class=\"a\"> <blockquote\u000Bclass=\"wp-embedded-content\">"))
                .isTrue();
        assertThat(EmbedShortcode.embeddedContentQuote("<BLOCKQUOTE class=\"wp-embedded-content\">"))
                .isFalse();
        assertThat(EmbedShortcode.embeddedContentQuote("<blockquote>wp-embedded-content"))
                .isFalse();
        assertThat(EmbedShortcode.embeddedContentQuote("<blockquote x>a wp-embedded-content"))
                .isFalse();
        assertThat(EmbedShortcode.embeddedContentQuote("<blockquotex wp-embedded-content>"))
                .isFalse();
        assertThat(EmbedShortcode.embeddedContentQuote("<blockquote class=\"wp-embedded-CONTENT\">"))
                .isFalse();
        assertThat(EmbedShortcode.embeddedContentQuote("wp-embedded-content <blockquote>"))
                .isFalse();
    }

    @Test
    void embedInsideAttributesAndEscapes() {
        // with run_shortcode embedding: the attribute's [embed] is empty at 11, the text one is linked
        assertThat(run("<a title=\"[embed]" + U + "[/embed]\">t</a> [embed]https://noembed.example/y[/embed]"))
                .isEqualTo(
                        "<p><a title=\"\">t</a> <a href=\"https://noembed.example/y\">https://noembed.example/y</a></p>\n");
        // an escaped [[embed]] is literal at 8 and empty at 11 (php: escaped)
        assertThat(run("[[embed]" + U + "[/embed]]")).isEqualTo("\n");
        // the placeholder of autoembed becomes a line feed wherever it is (php: placeholder)
        assertThat(run("no url <!-- wp-line-break --> here")).isEqualTo("<p>no url<br />\n here</p>\n");
    }
}
