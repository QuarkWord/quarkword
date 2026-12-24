package org.quarkword.blocksrender.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.UncheckedIOException;
import java.net.URI;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.quarkword.blocksrender.RenderMedia;
import org.quarkword.core.RenderContext;
import org.quarkword.core.SiteContext;
import org.quarkword.core.SiteFeatures;
import org.quarkword.core.SiteId;
import org.quarkword.core.SiteInfo;
import org.quarkword.core.SiteOptions;
import org.quarkword.core.runtime.OptionThemeMods;
import org.quarkword.core.theme.ActiveTheme;
import org.quarkword.core.theme.ThemeInfo;
import org.quarkword.core.theme.ThemeSupportSet;
import org.quarkword.core.theme.Themes;

/**
 * {@code get_header_image_tag()} as WordPress 7.1.3 prints it in a classic theme's header (after {@code get_header},
 * before the main loop), for the header image of the theme mods and the {@code custom-header} support: the default
 * image, a stored URL, an attachment header with its srcset and sizes, the values that print nothing, odd and hostile
 * values, and caller attributes. The theme declares the support as WordPress's twin theme does ({@code default-image}
 * {@code %s/assets/header.png}, 1200 by 300); attachment 5 is the fixture's 1200 by 800 PNG with its stored sizes.
 */
class HeaderImageTest {

    private static final ObjectMapper JSON = new ObjectMapper();

    private static final String SUNSET = "http://example.org/wp-content/uploads/2026/01/sunset.png";

    private static final String SRCSET = "srcset=\"http://example.org/wp-content/uploads/2026/01/sunset.png 1200w, "
            + "http://example.org/wp-content/uploads/2026/01/sunset-300x200.png 300w, "
            + "http://example.org/wp-content/uploads/2026/01/sunset-768x512.png 768w, "
            + "http://example.org/wp-content/uploads/2026/01/sunset-1024x683.png 1024w\"";

    private static final String DEFAULT_IMAGE =
            "<img src=\"http://example.org/wp-content/themes/qwapiq/assets/header.png\" width=\"1200\" height=\"300\""
                    + " alt=\"\" decoding=\"async\" fetchpriority=\"high\" />";

    @Test
    void asWordPressPrintsIt() {
        assertThat(header(site())).isEqualTo(DEFAULT_IMAGE);
        assertThat(header(site().mod("header_image", SUNSET)))
                .isEqualTo("<img src=\"" + SUNSET + "\" width=\"1200\" height=\"300\" alt=\"\" decoding=\"async\""
                        + " fetchpriority=\"high\" />");
        ObjectNode data = data(1200, 800);
        assertThat(header(site().mod("header_image", SUNSET).mod("header_image_data", data)))
                .isEqualTo("<img src=\"" + SUNSET + "\" width=\"1200\" height=\"800\" alt=\"A sunset\" " + SRCSET
                        + " sizes=\"(max-width: 1200px) 100vw, 1200px\" decoding=\"async\" fetchpriority=\"high\" />");
        assertThat(header(site().mod("header_image", SUNSET).mod("header_image_data", data(600, 400))))
                .isEqualTo("<img src=\"" + SUNSET + "\" width=\"600\" height=\"400\" alt=\"A sunset\" " + SRCSET
                        + " sizes=\"(max-width: 600px) 100vw, 600px\" decoding=\"async\" fetchpriority=\"high\" />");
        // data naming an attachment that does not exist: its size, no alternative text, no srcset
        assertThat(header(site().mod("header_image", SUNSET)
                        .mod("header_image_data", data(1200, 800).put("attachment_id", 999))))
                .isEqualTo("<img src=\"" + SUNSET + "\" width=\"1200\" height=\"800\" alt=\"\" decoding=\"async\""
                        + " fetchpriority=\"high\" />");
        // data without an attachment: absint of each value ("12abc" is 12, -5 is 5, 640.9 is 640, "480" is 480)
        assertThat(header(site().mod("header_image", SUNSET)
                        .mod(
                                "header_image_data",
                                json("{\"url\":\"" + SUNSET + "\",\"width\":\"12abc\",\"height\":-5}"))))
                .isEqualTo("<img src=\"" + SUNSET + "\" width=\"12\" height=\"5\" alt=\"\" decoding=\"async\" />");
        assertThat(header(site().mod("header_image", SUNSET)
                        .mod("header_image_data", json("{\"width\":640.9,\"height\":\"480\"}"))))
                .isEqualTo("<img src=\"" + SUNSET + "\" width=\"640\" height=\"480\" alt=\"\" decoding=\"async\""
                        + " fetchpriority=\"high\" />");
        // without the support a stored image still prints, at 0 by 0
        assertThat(header(site().withoutCustomHeader().mod("header_image", SUNSET)))
                .isEqualTo("<img src=\"" + SUNSET + "\" width=\"0\" height=\"0\" alt=\"\" decoding=\"async\" />");
        // a child theme: the default image's %s is the parent's directory; a stored mod is never formatted
        assertThat(header(site().child())).isEqualTo(DEFAULT_IMAGE);
        assertThat(header(site().child().mod("header_image", "%s/m.png?%2$s")))
                .isEqualTo("<img src=\"http://%s/m.png?%2$s\" width=\"1200\" height=\"300\" alt=\"\" decoding=\"async\""
                        + " fetchpriority=\"high\" />");
    }

    @Test
    void urlsAsWordPressSanitisesThem() {
        assertThat(header(site().mod("header_image", "ftp://example.org/h.png")))
                .isEqualTo(plain("http://example.org/h.png"));
        assertThat(header(site().mod("header_image", "//cdn.example.org/h.png")))
                .isEqualTo(plain("http://cdn.example.org/h.png"));
        assertThat(header(site().mod("header_image", "  http://example.org/h.png?a=1&b=2 \n")))
                .isEqualTo(plain("http://example.org/h.png?a=1&amp;b=2"));
        assertThat(header(site().mod("header_image", "/wp-content/h.png"))).isEqualTo(plain("/wp-content/h.png"));
        assertThat(header(site().mod("header_image", "example.org/h.png")))
                .isEqualTo(plain("http://example.org/h.png"));
        assertThat(header(site().mod("header_image", "7"))).isEqualTo(plain("http://7"));
        // a secure request: the default image and a stored http URL switch to https
        assertThat(header(site().secure()))
                .isEqualTo(plain("https://example.org/wp-content/themes/qwapiq/assets/header.png"));
        assertThat(header(site().secure().mod("header_image", "http://cdn.example.org/h.png")))
                .isEqualTo(plain("https://cdn.example.org/h.png"));
    }

    @Test
    void valuesThatPrintNothing() {
        assertThat(header(site().mod("header_image", "remove-header"))).isEmpty();
        assertThat(header(site().mod("header_image", ""))).isEmpty();
        assertThat(header(site().mod("header_image", "random-uploaded-image"))).isEmpty();
        assertThat(header(site().mod("header_image", JSON.getNodeFactory().numberNode(7))))
                .isEmpty();
        assertThat(header(site().mod("header_image", json("[\"x\"]")))).isEmpty();
        assertThat(header(site().withoutCustomHeader())).isEmpty();
    }

    @Test
    @Timeout(value = 10, unit = TimeUnit.SECONDS)
    void hostileModsStayEscaped() {
        assertThat(header(site().mod("header_image", "javascript:alert(1)"))).isEmpty();
        assertThat(header(site().mod("header_image", "http://example.org/a b/\"><script>x</script>'.png")))
                .isEqualTo(plain("http://example.org/a%20b/scriptx/script&#039;.png"));
        // the site name never reaches the tag
        assertThat(header(site().option("blogname", "A \"q\" <b>x</b> & 'y'"))).isEqualTo(DEFAULT_IMAGE);
        // the attachment's alternative text is printed attribute-escaped, its tags kept as text
        assertThat(header(site().mod("header_image", SUNSET)
                        .mod("header_image_data", data(1200, 800))
                        .alt("Sunset \"sky\" <b>&")))
                .isEqualTo("<img src=\"" + SUNSET + "\" width=\"1200\" height=\"800\""
                        + " alt=\"Sunset &quot;sky&quot; &lt;b&gt;&amp;\" " + SRCSET
                        + " sizes=\"(max-width: 1200px) 100vw, 1200px\" decoding=\"async\" fetchpriority=\"high\" />");
    }

    @Test
    void callerAttributes() {
        Site site = site();
        RequestRenderScope scope = headerScope();
        List<String> out = new ArrayList<>();
        ScopeAccess.runIn(scope, () -> {
            out.add(site.image().html(attrs("class", "hdr \"x\"", "alt", "Given")));
            out.add(site.image().html(attrs("loading", "lazy", "width", "600")));
            out.add(site.image().html(attrs("srcset", "a.png 1x", "sizes", "10px")));
            return null;
        });
        String src = "<img src=\"http://example.org/wp-content/themes/qwapiq/assets/header.png\"";
        assertThat(out)
                .containsExactly(
                        src + " width=\"1200\" height=\"300\" alt=\"Given\" class=\"hdr &quot;x&quot;\""
                                + " decoding=\"async\" fetchpriority=\"high\" />",
                        src + " width=\"600\" height=\"300\" alt=\"\" loading=\"lazy\" decoding=\"async\" />",
                        src + " width=\"1200\" height=\"300\" alt=\"\" srcset=\"a.png 1x\" sizes=\"10px\""
                                + " decoding=\"async\" />");

        RequestRenderScope next = headerScope();
        List<String> texts = new ArrayList<>();
        ScopeAccess.runIn(next, () -> {
            texts.add(site.image().html(attrs("loading", "", "decoding", "", "fetchpriority", "")));
            texts.add(site.image().html(attrs("loading", "eager", "fetchpriority", "low", "decoding", "sync")));
            texts.add(site.image().html(attrs("width", "640", "height", "200", "id", "<x>")));
            texts.add(site.image().html(Map.of()));
            return null;
        });
        assertThat(texts)
                .containsExactly(
                        src + " width=\"1200\" height=\"300\" alt=\"\" />",
                        src + " width=\"1200\" height=\"300\" alt=\"\" loading=\"eager\" fetchpriority=\"low\""
                                + " decoding=\"sync\" />",
                        src + " width=\"640\" height=\"200\" alt=\"\" id=\"&lt;x&gt;\" decoding=\"async\""
                                + " fetchpriority=\"high\" />",
                        src + " width=\"1200\" height=\"300\" alt=\"\" decoding=\"async\" />");
    }

    @Test
    void attachmentHeaderWithCallerSizes() {
        // the srcset and sizes follow the header's own size, the loading attributes the caller's
        Site site = site().mod("header_image", SUNSET).mod("header_image_data", data(1200, 800));
        RequestRenderScope scope = headerScope();
        List<String> out = new ArrayList<>();
        ScopeAccess.runIn(scope, () -> {
            out.add(site.image().html(attrs("width", "600")));
            out.add(site.image().html(attrs("width", "600", "height", "400")));
            out.add(site.image().html(attrs("loading", "lazy")));
            return null;
        });
        String sizes = " sizes=\"(max-width: 1200px) 100vw, 1200px\"";
        assertThat(out)
                .containsExactly(
                        "<img src=\"" + SUNSET + "\" width=\"600\" height=\"800\" alt=\"A sunset\" " + SRCSET + sizes
                                + " decoding=\"async\" fetchpriority=\"high\" />",
                        "<img src=\"" + SUNSET + "\" width=\"600\" height=\"400\" alt=\"A sunset\" " + SRCSET + sizes
                                + " decoding=\"async\" />",
                        "<img src=\"" + SUNSET + "\" width=\"1200\" height=\"800\" alt=\"A sunset\" loading=\"lazy\" "
                                + SRCSET + sizes + " decoding=\"async\" />");
        // the smallest integer's absolute value is a float in PHP
        assertThat(header(site().mod("header_image", SUNSET)
                        .mod(
                                "header_image_data",
                                json("{\"url\":\"" + SUNSET + "\",\"width\":\"-9223372036854775808\","
                                        + "\"height\":-9223372036854775808}"))))
                .isEqualTo("<img src=\"" + SUNSET + "\" width=\"9.2233720368548E+18\" height=\"9.2233720368548E+18\""
                        + " alt=\"\" decoding=\"async\" fetchpriority=\"high\" />");
    }

    /** The tag with only a source changed from the default image's shape. */
    private static String plain(String src) {
        return "<img src=\"" + src + "\" width=\"1200\" height=\"300\" alt=\"\" decoding=\"async\""
                + " fetchpriority=\"high\" />";
    }

    private static Map<String, String> attrs(String... pairs) {
        Map<String, String> out = new LinkedHashMap<>();
        for (int i = 0; i < pairs.length; i += 2) {
            out.put(pairs[i], pairs[i + 1]);
        }
        return out;
    }

    private static ObjectNode data(int width, int height) {
        ObjectNode data = JSON.createObjectNode();
        data.put("attachment_id", 5);
        data.put("url", SUNSET);
        data.put("thumbnail_url", SUNSET);
        data.put("height", height);
        data.put("width", width);
        return data;
    }

    private static JsonNode json(String text) {
        try {
            return JSON.readTree(text);
        } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** A page's render scope once the header has started, before the main loop. */
    private static RequestRenderScope headerScope() {
        RequestRenderScope scope = new RequestRenderScope(false, ScopeContentMedia.DEFAULT_THRESHOLD);
        scope.startHeader();
        return scope;
    }

    /** The header image in a fresh page scope, once the header has started. */
    private static String header(Site site) {
        RequestRenderScope scope = headerScope();
        if (site.secure) {
            scope.noteRenderContext(new SecureContext());
        }
        return ScopeAccess.runIn(scope, () -> site.image().html(Map.of()));
    }

    private static Site site() {
        return new Site();
    }

    /** The site of one case: its options, its theme mods and its active theme (the API theme, or a child of it). */
    private static final class Site {

        private final ObjectNode mods = JSON.createObjectNode();
        private final Map<String, JsonNode> options = new LinkedHashMap<>();
        private boolean customHeader = true;
        private boolean child;
        private boolean secure;
        private String alt = "A sunset";

        Site() {
            options.put("blogname", JSON.getNodeFactory().textNode("Test"));
        }

        Site mod(String name, String value) {
            mods.put(name, value);
            return this;
        }

        Site mod(String name, JsonNode value) {
            mods.set(name, value);
            return this;
        }

        Site option(String name, String value) {
            options.put(name, JSON.getNodeFactory().textNode(value));
            return this;
        }

        Site withoutCustomHeader() {
            customHeader = false;
            return this;
        }

        Site child() {
            child = true;
            return this;
        }

        Site secure() {
            secure = true;
            return this;
        }

        Site alt(String text) {
            alt = text;
            return this;
        }

        SiteHeaderImage image() {
            ThemeSupportSet.Builder supports = ThemeSupportSet.builder().base();
            supports.add("title-tag", List.of());
            supports.add("post-thumbnails", List.of());
            supports.add("custom-logo", List.of(json("{\"height\":60,\"width\":200,\"unlink-homepage-logo\":true}")));
            if (customHeader) {
                supports.add(
                        "custom-header",
                        List.of(json("{\"default-image\":\"%s/assets/header.png\",\"width\":1200,\"height\":300}")));
            }
            ThemeInfo parent = theme("qwapiq", "qwapiq");
            ThemeInfo active = child ? theme("qwapiqkid", "qwapiq") : parent;
            ActiveTheme theme = new ActiveTheme(
                    active, child ? Optional.of(parent) : Optional.empty(), supports.build(), OptionalInt.empty());
            Themes themes = new Themes() {
                @Override
                public List<ThemeInfo> installed() {
                    return List.of(parent);
                }

                @Override
                public Optional<ThemeInfo> find(String stylesheet) {
                    return Optional.empty();
                }

                @Override
                public ActiveTheme active() {
                    return theme;
                }
            };
            Map<String, JsonNode> stored = new LinkedHashMap<>(options);
            stored.put("theme_mods_" + active.stylesheet(), mods);
            return new SiteHeaderImage(
                    new OptionThemeMods(new Context(stored), themes),
                    new ActiveThemeSupports(themes),
                    new Media(alt),
                    new LoadingOptimization(true),
                    () -> "http://example.org");
        }

        private static ThemeInfo theme(String stylesheet, String template) {
            return new ThemeInfo(
                    stylesheet, template, Map.of(), Map.of(), null, false, false, Optional.empty(), Optional.empty());
        }
    }

    /** A secure page's render context. */
    private static final class SecureContext implements RenderContext {

        @Override
        public SiteId site() {
            return SiteId.of(1);
        }

        @Override
        public boolean secure() {
            return true;
        }

        @Override
        public Optional<String> requestHost() {
            return Optional.of("example.org");
        }
    }

    /** The current site, with its options as stored. */
    private record Context(Map<String, JsonNode> stored) implements SiteContext {

        @Override
        public boolean isResolved() {
            return true;
        }

        @Override
        public SiteId siteId() {
            return SiteId.of(1);
        }

        @Override
        public SiteInfo site() {
            throw new UnsupportedOperationException();
        }

        @Override
        public SiteFeatures features() {
            throw new UnsupportedOperationException();
        }

        @Override
        public SiteOptions options() {
            return new SiteOptions() {
                @Override
                public Optional<JsonNode> get(String name) {
                    return Optional.ofNullable(stored.get(name)).map(JsonNode::deepCopy);
                }

                @Override
                public String string(String name, String fallback) {
                    return get(name).map(JsonNode::asText).orElse(fallback);
                }

                @Override
                public long number(String name, long fallback) {
                    return get(name).map(JsonNode::asLong).orElse(fallback);
                }

                @Override
                public boolean flag(String name, boolean fallback) {
                    return get(name).map(JsonNode::asBoolean).orElse(fallback);
                }
            };
        }

        @Override
        public ZoneId zone() {
            return ZoneId.of("UTC");
        }

        @Override
        public Optional<URI> redirect() {
            return Optional.empty();
        }
    }

    /** Attachment 5 of the fixture, with its stored metadata and the given alternative text. */
    private static final class Media implements RenderMedia {

        private final RenderMedia.AttachmentView sunset;

        Media(String alt) {
            ObjectNode row = (ObjectNode) json("{\"ID\":5,\"post_mime_type\":\"image/png\",\"guid\":\"" + SUNSET
                    + "\",\"post_title\":\"Sunset\",\"meta\":{\"_wp_attached_file\":[\"2026/01/sunset.png\"],"
                    + "\"_wp_attachment_metadata\":[{\"width\":1200,\"height\":800,\"file\":\"2026/01/sunset.png\","
                    + "\"filesize\":70,\"sizes\":{"
                    + "\"medium\":{\"file\":\"sunset-300x200.png\",\"width\":300,\"height\":200,"
                    + "\"mime-type\":\"image/png\",\"filesize\":70},"
                    + "\"thumbnail\":{\"file\":\"sunset-150x150.png\",\"width\":150,\"height\":150,"
                    + "\"mime-type\":\"image/png\",\"filesize\":70},"
                    + "\"medium_large\":{\"file\":\"sunset-768x512.png\",\"width\":768,\"height\":512,"
                    + "\"mime-type\":\"image/png\",\"filesize\":70},"
                    + "\"large\":{\"file\":\"sunset-1024x683.png\",\"width\":1024,\"height\":683,"
                    + "\"mime-type\":\"image/png\",\"filesize\":70},"
                    + "\"site_icon-270\":{\"file\":\"sunset-270x270.png\",\"width\":270,\"height\":270,"
                    + "\"mime-type\":\"image/png\",\"filesize\":70},"
                    + "\"site_icon-192\":{\"file\":\"sunset-192x192.png\",\"width\":192,\"height\":192,"
                    + "\"mime-type\":\"image/png\",\"filesize\":70},"
                    + "\"site_icon-180\":{\"file\":\"sunset-180x180.png\",\"width\":180,\"height\":180,"
                    + "\"mime-type\":\"image/png\",\"filesize\":70},"
                    + "\"site_icon-32\":{\"file\":\"sunset-32x32.png\",\"width\":32,\"height\":32,"
                    + "\"mime-type\":\"image/png\",\"filesize\":70}},\"image_meta\":{}}]}}");
            ((ObjectNode) row.get("meta"))
                    .set("_wp_attachment_image_alt", JSON.createArrayNode().add(alt));
            sunset = MediaRenderMedia.view(TestAttachments.data(row));
        }

        @Override
        public boolean present() {
            return true;
        }

        @Override
        public Optional<AttachmentView> attachment(long id) {
            return id == 5 ? Optional.of(sunset) : Optional.empty();
        }

        @Override
        public Map<Long, AttachmentView> attachments(Collection<Long> ids) {
            Map<Long, AttachmentView> out = new LinkedHashMap<>();
            ids.forEach(id -> attachment(id).ifPresent(view -> out.put(id, view)));
            return out;
        }

        @Override
        public String attachmentImage(long id, ImageSize size, Map<String, String> attr, Map<String, String> loading) {
            return "";
        }

        @Override
        public List<GalleryAttachment> galleryAttachments(GalleryQuery query) {
            return List.of();
        }

        @Override
        public Optional<String> attachmentPageLink(long id) {
            return Optional.empty();
        }

        @Override
        public Optional<String> firstChildOfType(long post, String mimePrefix) {
            return Optional.empty();
        }

        @Override
        public Optional<ImageSource> imageSrc(long id, ImageSize size) {
            return Optional.empty();
        }

        @Override
        public List<MediaTrack> mediaTracks(GalleryQuery query, String type) {
            return List.of();
        }
    }
}
