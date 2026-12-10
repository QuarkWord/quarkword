package org.quarkword.coreblocks.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import io.quarkus.test.QuarkusExtensionTest;
import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Alternative;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.blocks.BlockRendering;
import org.quarkword.coreblocks.deployment.CoreRenders.Rendered;
import org.quarkword.oembed.OEmbed;
import org.quarkword.outbound.HostResolver;

/**
 * The cover without a post: its static output, and its embedded video background, each render a request of its own.
 * The values are WordPress 7.1.3's for the same markup with {@code do_blocks} on a classic theme, each in a fresh
 * process, with a filter answering the oEmbed HTML the stub provider answers here. The fetch itself goes through the
 * oembed module and the outbound module's checks to a resolver that knows only inside addresses, so no test reaches
 * the network.
 */
class CoverTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = CoreBlocksApp.with(
                    CoverTest.class, CoreRenders.class, StubOEmbed.class, InsideResolver.class)
            .overrideConfigKey("quarkword.blocks-render.embed.max-fetches", "3")
            .overrideConfigKey("quarkword.oembed.provider-endpoints.inside", "http://oembed.inside.test/oembed")
            .overrideConfigKey("quarkword.oembed.provider-schemes.inside", "https://inside.test/*")
            .overrideConfigKey("quarkword.oembed.provider-endpoints.metadata", "http://169.254.169.254/oembed")
            .overrideConfigKey("quarkword.oembed.provider-schemes.metadata", "https://metadata.test/*")
            .overrideConfigKey("quarkword.oembed.provider-endpoints.local", "http://127.0.0.1:8080/oembed")
            .overrideConfigKey("quarkword.oembed.provider-schemes.local", "https://local.test/*");

    /** The layout classes a classic theme's cover gets. */
    static final String OPEN = "<div class=\"wp-block-cover is-layout-flow wp-block-cover-is-layout-flow\">";

    static final String SPAN = "<span aria-hidden=\"true\" class=\"wp-block-cover__background\"></span>";

    static final String INNER = "<div class=\"wp-block-cover__inner-container\"><p>T</p></div>";

    /** The saved embed figure, as the editor writes it, holding {@code url}. */
    static String figure(String url) {
        return "<figure class=\"wp-block-cover__video-background wp-block-cover__embed-background wp-block-embed\">"
                + "<div class=\"wp-block-embed__wrapper\">" + url + "</div></figure>";
    }

    /** A cover whose background is the video of {@code url}, with the saved figure of {@code shown}. */
    static String embed(String url, String shown) {
        return "<!-- wp:cover {\"backgroundType\":\"embed-video\",\"url\":\"" + url
                + "\"} --><div class=\"wp-block-cover\">" + figure(shown) + SPAN + INNER + "</div><!-- /wp:cover -->";
    }

    /** The background WordPress writes for the iframe source {@code src} (escaped). */
    static String background(String src) {
        return "<div class=\"wp-block-cover__video-background wp-block-cover__embed-background\"><iframe src=\"" + src
                + "\" title=\"Background video\" frameborder=\"0\" allow=\"autoplay; fullscreen\"></iframe></div>";
    }

    /** The oEmbed HTML of the stub provider, by URL: the answers of the php runs' filter. */
    static final Map<String, String> ANSWERS = Map.ofEntries(
            Map.entry(
                    "https://www.youtube.com/watch?v=dQw4w9WgXcQ",
                    "<iframe width=\"560\" src=\"https://www.youtube.com/embed/dQw4w9WgXcQ?feature=oembed\" title=\"t\"></iframe>"),
            Map.entry(
                    "https://vimeo.com/76979871",
                    "<iframe src=\"https://player.vimeo.com/video/76979871?h=8272103f6e&amp;dnt=1&app_id=1\"></iframe>"),
            Map.entry("https://example.org/rel", "<iframe src=\"//www.youtube.com/embed/abc\"></iframe>"),
            Map.entry("https://example.org/zero", "0"),
            Map.entry("https://example.org/plain", "<iframe src=\"https://e.test/v\"></iframe>"),
            Map.entry("https://example.org/other", "<iframe src=\"https://e.test/w\"></iframe>"),
            Map.entry("https://example.org/third", "<iframe src=\"https://e.test/x\"></iframe>"),
            Map.entry("https://example.org/fourth", "<iframe src=\"https://e.test/y\"></iframe>"),
            Map.entry(
                    "https://videopress.com/v/bd2G0c0g",
                    "<iframe width=\"500\" src=\"https://videopress.com/embed/bd2G0c0g?hd=0&amp;cover=1\" title=\"t\"></iframe>"),
            Map.entry(
                    "https://wordpress.tv/2024/01/01/talk/",
                    "<iframe src='https://WordPress.TV/embed/abcd1234?hd=1'></iframe>"),
            Map.entry(
                    "https://wordpress.tv/2024/01/02/other/",
                    "<iframe src=\"https://video.wordpress.com/embed/efgh5678\"></iframe>"));

    /**
     * A provider that answers {@link #ANSWERS} for their URLs, and leaves every other URL to the oembed module,
     * counting what it is asked.
     */
    @Alternative
    @Priority(1)
    @ApplicationScoped
    public static class StubOEmbed extends OEmbed {

        private final List<String> asked = new CopyOnWriteArrayList<>();

        public List<String> asked() {
            return asked;
        }

        @Override
        public boolean hasProvider(String url) {
            return ANSWERS.containsKey(url) || super.hasProvider(url);
        }

        @Override
        public Optional<String> html(String url, long width, long height) {
            asked.add(url + "|" + width + "|" + height);
            String answer = ANSWERS.get(url);
            return answer != null ? Optional.of(answer) : super.html(url, width, height);
        }
    }

    /**
     * A resolver that answers from a table, inside addresses only, and records what it is asked; any other name is
     * unknown, so nothing reaches a real resolver.
     */
    @Alternative
    @Priority(1)
    @Singleton
    public static class InsideResolver implements HostResolver {

        private final List<String> asked = new CopyOnWriteArrayList<>();

        public List<String> asked() {
            return asked;
        }

        @Override
        public List<InetAddress> resolve(String host) throws UnknownHostException {
            asked.add(host);
            return switch (host) {
                case "oembed.inside.test" -> List.of(InetAddress.getByName("10.0.0.1"));
                case "169.254.169.254", "127.0.0.1" -> List.of(InetAddress.getByName(host));
                default -> throw new UnknownHostException(host);
            };
        }
    }

    @Inject
    BlockRendering rendering;

    @Inject
    StubOEmbed oembed;

    @Inject
    InsideResolver resolver;

    private Rendered render(String markup) {
        return CoreRenders.doBlocks(rendering, markup, Optional.empty());
    }

    @Test
    void staticAndFeaturedWithoutAPostAreUnchanged() {
        String inner =
                "<span aria-hidden=\"true\" class=\"wp-block-cover__background has-background-dim\"></span>" + INNER;
        String expected = OPEN + inner + "</div>";
        Rendered image = render("<!-- wp:cover {\"url\":\"http://example.org/x.jpg\",\"id\":7} -->"
                + "<div class=\"wp-block-cover\">" + inner + "</div><!-- /wp:cover -->");
        assertThat(image.html()).isEqualTo(expected);
        assertThat(image.styles()).containsExactly("wp-block-cover");
        assertThat(render("<!-- wp:cover {\"useFeaturedImage\":true} --><div class=\"wp-block-cover\">" + inner
                                + "</div><!-- /wp:cover -->")
                        .html())
                .isEqualTo(expected);
    }

    @Test
    void embedBackgrounds() {
        String youtube = "https://www.youtube.com/watch?v=dQw4w9WgXcQ";
        Rendered rendered = render(embed(youtube, "https://youtu.be/x"));
        assertThat(rendered.html())
                .isEqualTo(OPEN
                        + background("https://www.youtube.com/embed/dQw4w9WgXcQ?feature=oembed&#038;autoplay=1"
                                + "&#038;mute=1&#038;loop=1&#038;controls=0&#038;modestbranding=1&#038;playsinline=1"
                                + "&#038;playlist=dQw4w9WgXcQ")
                        + SPAN + INNER + "</div>");
        assertThat(rendered.styles()).containsExactly("wp-block-cover");
        // the provider's &amp; is read as written, as in WordPress
        assertThat(render(embed("https://vimeo.com/76979871", "https://youtu.be/x"))
                        .html())
                .isEqualTo(OPEN
                        + background("https://player.vimeo.com/video/76979871?h=8272103f6e&#038;amp%3Bdnt=1"
                                + "&#038;app_id=1&#038;autoplay=1&#038;muted=1&#038;loop=1&#038;background=1"
                                + "&#038;controls=0&#038;transparent=0")
                        + SPAN + INNER + "</div>");
        // a source without a scheme becomes an empty one, as in WordPress
        assertThat(render(embed("https://example.org/rel", "https://youtu.be/x"))
                        .html())
                .isEqualTo(OPEN + background("") + SPAN + INNER + "</div>");
        // no oEmbed HTML (no provider, or "0"): the saved figure stays
        for (String url : List.of("https://example.org/nothing", "https://example.org/zero")) {
            assertThat(render(embed(url, "https://youtu.be/x")).html())
                    .as(url)
                    .isEqualTo(OPEN + figure("https://youtu.be/x") + SPAN + INNER + "</div>");
        }
        // the provider is asked at wp_embed_defaults' size: the theme sets no content width
        assertThat(oembed.asked()).contains(youtube + "|500|750");
    }

    @Test
    void videoPressAndWordPressTvBackgrounds() {
        // the parameters follow the iframe source, in any case, not the cover's URL
        assertThat(render(embed("https://videopress.com/v/bd2G0c0g", "https://youtu.be/x"))
                        .html())
                .isEqualTo(OPEN
                        + background("https://videopress.com/embed/bd2G0c0g?hd=0&#038;amp%3Bcover=1&#038;autoplay=1"
                                + "&#038;loop=1&#038;muted=1")
                        + SPAN + INNER + "</div>");
        assertThat(render(embed("https://wordpress.tv/2024/01/01/talk/", "https://youtu.be/x"))
                        .html())
                .isEqualTo(OPEN
                        + background(
                                "https://WordPress.TV/embed/abcd1234?hd=1&#038;autoplay=1&#038;loop=1&#038;muted=1")
                        + SPAN + INNER + "</div>");
        // a WordPress.tv video whose source is on another host gets none
        assertThat(render(embed("https://wordpress.tv/2024/01/02/other/", "https://youtu.be/x"))
                        .html())
                .isEqualTo(OPEN + background("https://video.wordpress.com/embed/efgh5678") + SPAN + INNER + "</div>");
    }

    @Test
    void urlAndTypeThatDoNotEmbed() {
        String saved = "<div class=\"wp-block-cover\"><figure class=\"wp-block-embed\">u</figure></div>";
        String expected = OPEN + "<figure class=\"wp-block-embed\">u</figure></div>";
        for (String attributes : List.of(
                "{\"backgroundType\":\"embed-video\",\"url\":\"0\"}",
                "{\"backgroundType\":\"embed-video\",\"url\":\"\"}",
                "{\"backgroundType\":\"embed-video\",\"url\":5}",
                "{\"backgroundType\":\"embed-video\"}",
                "{\"backgroundType\":\"EMBED-VIDEO\",\"url\":\"https://example.org/plain\"}")) {
            assertThat(render("<!-- wp:cover " + attributes + " -->" + saved + "<!-- /wp:cover -->")
                            .html())
                    .as(attributes)
                    .isEqualTo(expected);
        }
    }

    @Test
    void embedIsAskedOncePerRequest() {
        oembed.asked().clear();
        String url = "https://example.org/plain";
        String one = embed(url, url);
        String rendered = render(one + one).html();
        String expected = OPEN + background("https://e.test/v") + SPAN + INNER + "</div>";
        assertThat(rendered).isEqualTo(expected + expected);
        assertThat(oembed.asked()).containsExactly(url + "|500|750");
        // a cover without a figure to replace asks nothing
        render("<!-- wp:cover {\"backgroundType\":\"embed-video\",\"url\":\"" + url
                + "\"} --><div class=\"wp-block-cover\"><p>x</p></div><!-- /wp:cover -->");
        assertThat(oembed.asked()).hasSize(1);
        // the next request asks again
        render(one);
        assertThat(oembed.asked()).hasSize(2);
    }

    @Test
    void aRequestAsksAtMostTheEmbedLimit() {
        oembed.asked().clear();
        List<String> urls = List.of(
                "https://example.org/plain",
                "https://example.org/other",
                "https://example.org/third",
                "https://example.org/fourth");
        StringBuilder markup = new StringBuilder();
        for (String url : urls) {
            markup.append(embed(url, url));
        }
        String rendered = render(markup.toString()).html();
        assertThat(oembed.asked()).hasSize(3);
        assertThat(rendered)
                .isEqualTo(OPEN + background("https://e.test/v") + SPAN + INNER + "</div>" + OPEN
                        + background("https://e.test/w") + SPAN + INNER + "</div>" + OPEN
                        + background("https://e.test/x") + SPAN + INNER + "</div>" + OPEN
                        + figure("https://example.org/fourth") + SPAN + INNER + "</div>");
    }

    @Test
    void insideAndMetadataAddressesAreRefused() {
        oembed.asked().clear();
        resolver.asked().clear();
        for (String url :
                List.of("https://inside.test/video/1", "https://metadata.test/video/1", "https://local.test/video/1")) {
            assertThat(render(embed(url, url)).html()).as(url).isEqualTo(OPEN + figure(url) + SPAN + INNER + "</div>");
        }
        // each URL went through the oembed module to the outbound checks, which refused the address
        assertThat(oembed.asked())
                .containsExactly(
                        "https://inside.test/video/1|500|750",
                        "https://metadata.test/video/1|500|750",
                        "https://local.test/video/1|500|750");
        assertThat(resolver.asked()).contains("oembed.inside.test");
    }
}
