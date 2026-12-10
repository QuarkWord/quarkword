package org.quarkword.coreblocks.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.blocks.BlockRendering;
import org.quarkword.blocksrender.BlockRenders;
import org.quarkword.blocksrender.RenderMedia;
import org.quarkword.core.PostId;
import org.quarkword.core.RenderPost;
import org.quarkword.core.SiteId;
import org.quarkword.coreblocks.deployment.CoreRenders.Rendered;
import org.quarkword.lib.wpblocks.WpBlocks;
import org.quarkword.lib.wphtml.HtmlTagProcessor;
import org.quarkword.media.Media;
import org.quarkword.media.MediaSnapshot;
import org.quarkword.media.Upload;
import org.quarkword.persistence.SiteScope;
import org.quarkword.posts.PostChanges;
import org.quarkword.posts.PostSnapshot;
import org.quarkword.posts.Posts;
import org.quarkword.security.SystemIdentity;

/**
 * The gallery that shows the images attached to its post, over posts and attachments stored on the database: a page
 * with two attached images (the older of 1200x800 with a caption and an alternative text, the newer of 800x1200
 * without). The values are WordPress 7.1.3's for the same markup and attachments of the same kind, each render in a
 * fresh process; the URLs are this site's.
 */
class GalleryDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = CoreBlocksApp.with(
            GalleryDbTest.class,
            GalleryTest.class,
            CoreRenders.class,
            LightboxTest.class,
            ImageTest.class,
            Bounded.class,
            Jdbc.class,
            HostileAttributesTest.class,
            ButtonTest.class,
            IconTest.class);

    static final String DYNAMIC = "{\"source\":\"core/attached-media\"}";

    @Inject
    BlockRendering rendering;

    @Inject
    BlockRenders renders;

    @Inject
    Media media;

    @Inject
    RenderMedia renderMedia;

    @Inject
    Posts posts;

    @Inject
    SystemIdentity system;

    @Inject
    SiteScope sites;

    @Inject
    @DataSource("quarkword")
    AgroalDataSource dataSource;

    /** A page with two attached images. */
    record Host(RenderPost page, MediaSnapshot older, MediaSnapshot newer) {}

    private Host host() throws Exception {
        PostSnapshot page = page("Gallery Host");
        MediaSnapshot older = jpeg(
                "img-a.jpg",
                1200,
                800,
                page.id(),
                LocalDateTime.of(2026, 4, 1, 10, 0),
                "Alpha",
                "Cap A <script>x</script>",
                "Alt A");
        MediaSnapshot newer =
                jpeg("img-b.jpg", 800, 1200, page.id(), LocalDateTime.of(2026, 4, 2, 10, 0), "Beta", "", "");
        return new Host(post(page), older, newer);
    }

    private PostSnapshot page(String title) throws Exception {
        return system.call(() -> posts.create(PostChanges.builder()
                .type("page")
                .status("publish")
                .title(title)
                .build()));
    }

    private static RenderPost post(PostSnapshot page) {
        return new RenderPost(page.id(), "page", "publish", Optional.empty(), "", "", "", Map.of());
    }

    private Rendered render(String markup, RenderPost post) {
        return CoreRenders.doBlocks(rendering, markup, Optional.of(post));
    }

    private static String gallery(String attributes, String inner) {
        return "<!-- wp:gallery " + attributes + " -->" + inner + "<!-- /wp:gallery -->";
    }

    /** The attributes of each {@code img} of {@code html}, by name, in order. */
    private static List<Map<String, String>> images(String html) {
        List<Map<String, String>> out = new ArrayList<>();
        HtmlTagProcessor processor = new HtmlTagProcessor(html);
        while (processor.nextTag("img")) {
            Map<String, String> attributes = new LinkedHashMap<>();
            for (String name : processor.getAttributeNamesWithPrefix("")) {
                String value = processor.getAttribute(name);
                attributes.put(name, value == null ? "" : value);
            }
            out.add(attributes);
        }
        return out;
    }

    private static String id(MediaSnapshot snapshot) {
        return Long.toString(snapshot.post().id().value());
    }

    @Test
    void dynamicDefaultOrderAndCaption() throws Exception {
        Host host = host();
        Rendered rendered = render(
                gallery(
                        "{\"dynamicContent\":" + DYNAMIC + "}",
                        "<figcaption class=\"blocks-gallery-caption wp-element-caption\">GC</figcaption>"),
                host.page());
        String html = rendered.html();
        // the newer first; each figure WordPress's image block, the caption through kses; the saved caption last
        assertThat(html)
                .startsWith("<figure class=\"wp-block-gallery has-nested-images columns-default is-cropped"
                        + " wp-block-gallery-1 is-layout-flex wp-block-gallery-is-layout-flex\">"
                        + "<figure class=\"wp-block-image size-large\"><img data-id=\"" + id(host.newer()) + "\"")
                .contains("<figure class=\"wp-block-image size-large\"><img data-id=\"" + id(host.older()) + "\"")
                .contains("/><figcaption class=\"wp-element-caption\">Cap A x</figcaption></figure>")
                .endsWith("<figcaption class=\"blocks-gallery-caption wp-element-caption\">GC</figcaption></figure>")
                .doesNotContain("<script");
        assertThat(html.indexOf(host.newer().url()))
                .isLessThan(html.indexOf(host.older().url()));
        List<Map<String, String>> images = images(html);
        assertThat(images).hasSize(2);
        assertThat(images.get(0))
                .containsEntry("src", host.newer().url())
                .containsEntry("class", "wp-image-" + id(host.newer()))
                .containsEntry("alt", "")
                .containsEntry("decoding", "async")
                .containsEntry("loading", "lazy")
                .doesNotContainKey("style");
        assertThat(images.get(1))
                .containsEntry("src", host.older().url())
                .containsEntry("alt", "Alt A")
                .containsKeys("width", "height");
        // the newer has no caption: no figcaption
        assertThat(html.indexOf("<figcaption"))
                .isGreaterThan(html.indexOf(host.older().url()));
        assertThat(rendered.supportCss()).isEqualTo(GalleryTest.rule(1, GalleryTest.FALLBACK));
        assertThat(rendered.styles()).containsExactly("wp-block-image", "wp-block-gallery");

        // a post without attached images renders nothing, its saved caption included, and takes no id
        RenderPost empty = post(page("No images"));
        Rendered none = render(
                gallery(
                                "{\"dynamicContent\":" + DYNAMIC + "}",
                                "<figcaption class=\"blocks-gallery-caption wp-element-caption\">GC</figcaption>")
                        + GalleryTest.gallery("", ""),
                empty);
        assertThat(none.html()).isEqualTo(GalleryTest.opened(1) + "</figure>");
        assertThat(none.supportCss()).isEqualTo(GalleryTest.rule(1, GalleryTest.FALLBACK));
    }

    @Test
    void contextPostIdAsAnIntegerOrDigitText() throws Exception {
        Host host = host();
        long id = host.page().id().value();
        JsonNodeFactory nodes = JsonNodeFactory.instance;
        // no current post: the context alone names the post whose attachments show
        Map<JsonNode, Boolean> named = new LinkedHashMap<>();
        named.put(nodes.numberNode(id), true);
        named.put(nodes.textNode(Long.toString(id)), true);
        named.put(nodes.textNode("0" + id), true);
        named.put(nodes.textNode(" " + id), false);
        named.put(nodes.numberNode(id + 0.7), false);
        for (Map.Entry<JsonNode, Boolean> c : named.entrySet()) {
            String html = galleryWithContext(nodes.objectNode().set("postId", c.getKey()), Optional.empty());
            if (c.getValue()) {
                assertThat(html).as(c.getKey().toString()).contains(host.newer().url());
            } else {
                assertThat(html).as(c.getKey().toString()).doesNotContain("<img");
            }
        }
        // with the host as the current post: only an absent or null postId falls back to it, as WordPress's ?? does;
        // any other value that names no post shows no images
        assertThat(galleryWithContext(nodes.objectNode(), Optional.of(host.page())))
                .contains(host.newer().url());
        assertThat(galleryWithContext(nodes.objectNode().putNull("postId"), Optional.of(host.page())))
                .contains(host.newer().url());
        for (JsonNode rejected : List.of(
                nodes.numberNode(0),
                nodes.textNode("0"),
                nodes.textNode(""),
                nodes.booleanNode(false),
                nodes.numberNode(-id),
                nodes.textNode("-" + id),
                nodes.textNode(id + "abc"),
                nodes.booleanNode(true),
                nodes.arrayNode().add(id))) {
            assertThat(galleryWithContext(nodes.objectNode().set("postId", rejected), Optional.of(host.page())))
                    .as(rejected.toString())
                    .doesNotContain("<img");
        }
    }

    /** The attached-media gallery rendered with exactly {@code context}, {@code current} the current post. */
    private String galleryWithContext(ObjectNode context, Optional<RenderPost> current) {
        String markup = gallery("{\"dynamicContent\":" + DYNAMIC + "}", "");
        return CoreRenders.inRequest(scope -> scope.withPost(
                        current, () -> renders.render(WpBlocks.parse(markup).get(0), context, true)))
                .html();
    }

    @Test
    void dynamicTitleAscMediaLinkBlankAspectRatio() throws Exception {
        Host host = host();
        String html = render(
                        gallery(
                                "{\"dynamicContent\":{\"source\":\"core/attached-media\",\"args\":{\"orderBy\":\"title\","
                                        + "\"order\":\"asc\"}},\"linkTo\":\"media\",\"linkTarget\":\"_blank\","
                                        + "\"aspectRatio\":\"16/9\",\"columns\":3,\"imageCrop\":false}",
                                ""),
                        host.page())
                .html();
        assertThat(html)
                .startsWith("<figure class=\"wp-block-gallery has-nested-images columns-3 wp-block-gallery-1"
                        + " is-layout-flex wp-block-gallery-is-layout-flex\">")
                .contains("<figure class=\"wp-block-image size-large\"><a href=\""
                        + host.older().url() + "\" target=\"_blank\" rel=\"noopener\"><img data-id=\""
                        + id(host.older()) + "\"")
                .doesNotContain("is-cropped");
        // by title ascending: Alpha (the older) first
        assertThat(html.indexOf(host.older().url()))
                .isLessThan(html.indexOf(host.newer().url()));
        for (Map<String, String> image : images(html)) {
            assertThat(image).containsEntry("style", "aspect-ratio:16/9;object-fit:cover");
        }
        // ascending in any case, and descending for anything else, a list included
        for (String order : List.of("\"aSc\"", "\"desc\"", "\"asc \"", "5", "[\"asc\"]", "{\"a\":\"asc\"}")) {
            String ordered = render(
                            gallery(
                                    "{\"dynamicContent\":{\"source\":\"core/attached-media\",\"args\":{\"orderBy\":"
                                            + "\"title\",\"order\":" + order + "}}}",
                                    ""),
                            host.page())
                    .html();
            boolean ascending = order.equals("\"aSc\"");
            assertThat(ordered.indexOf(host.older().url())
                            < ordered.indexOf(host.newer().url()))
                    .as(order)
                    .isEqualTo(ascending);
        }
        // an order key WordPress does not take orders by date
        String byDate = render(
                        gallery(
                                "{\"dynamicContent\":{\"source\":\"core/attached-media\",\"args\":{\"orderBy\":"
                                        + "\"Title\",\"order\":\"asc\"}}}",
                                ""),
                        host.page())
                .html();
        assertThat(byDate.indexOf(host.older().url()))
                .isLessThan(byDate.indexOf(host.newer().url()));
    }

    @Test
    void hostileAspectRatioIsSanitised() throws Exception {
        Host host = host();
        String html = render(
                        gallery(
                                "{\"dynamicContent\":" + DYNAMIC + ",\"linkTo\":\"attachment\","
                                        + "\"aspectRatio\":\"1;}</style><script>x</script>\","
                                        + "\"sizeSlug\":\"x\\\" onload=\\\"y\"}",
                                ""),
                        host.page())
                .html();
        for (Map<String, String> image : images(html)) {
            assertThat(image).containsEntry("style", "aspect-ratio:1;object-fit:cover");
        }
        String link = CoreRenders.inRequest(scope -> renderMedia
                        .attachmentPageLink(host.newer().post().id().value())
                        .orElseThrow())
                .html();
        assertThat(html)
                .contains("<figure class=\"wp-block-image size-x&quot; onload=&quot;y\"><a href=\"" + link + "\"><img")
                .doesNotContain("<script")
                .doesNotContain("onload=\"");
        assertThat(HostileAttributesTest.tags(html))
                .allSatisfy(tag -> assertThat(tag).matches("(FIGURE|A|IMG|FIGCAPTION) .*"));
    }

    @Test
    void unknownSourceOrNoPostRendersNothing() throws Exception {
        Host host = host();
        String after = GalleryTest.gallery("", "");
        for (String dynamic :
                List.of("{\"source\":\"x\"}", "{\"source\":[\"core/attached-media\"]}", "{\"args\":{}}", "{\"x\":1}")) {
            Rendered rendered = render(gallery("{\"dynamicContent\":" + dynamic + "}", "") + after, host.page());
            // nothing, no id taken and no rule stored: the next gallery is the first
            assertThat(rendered.html()).as(dynamic).isEqualTo(GalleryTest.opened(1) + "</figure>");
            assertThat(rendered.supportCss()).isEqualTo(GalleryTest.rule(1, GalleryTest.FALLBACK));
        }
        // without a post
        Rendered noPost =
                CoreRenders.doBlocks(rendering, gallery("{\"dynamicContent\":" + DYNAMIC + "}", ""), Optional.empty());
        assertThat(noPost.html()).isEmpty();
        assertThat(noPost.supportCss()).isEmpty();
        // an empty dynamicContent is a static gallery
        assertThat(render(gallery("{\"dynamicContent\":{}}", ""), host.page()).supportCss())
                .isEqualTo(GalleryTest.rule(1, GalleryTest.FALLBACK));
    }

    @Test
    void dynamicLightboxNavigation() throws Exception {
        Host host = host();
        Rendered rendered = render(
                gallery(
                        "{\"dynamicContent\":" + DYNAMIC
                                + ",\"linkTo\":\"lightbox\",\"navigationButtonType\":\"text\",\"aspectRatio\":\"4/3\"}",
                        ""),
                host.page());
        JsonNode metadata = rendered.interactivityState().get("core/image").get("metadata");
        assertThat(metadata.size()).isEqualTo(2);
        List<JsonNode> entries = new ArrayList<>();
        metadata.elements().forEachRemaining(entries::add);
        assertThat(entries.get(0).get("uploadedSrc").asText())
                .isEqualTo(host.newer().url());
        assertThat(entries.get(0).get("customAriaLabel").asText()).isEqualTo("Enlarged image 1 of 2");
        assertThat(entries.get(1).get("uploadedSrc").asText())
                .isEqualTo(host.older().url());
        assertThat(entries.get(1).get("targetWidth").intValue()).isEqualTo(1200);
        assertThat(entries.get(1).get("customAriaLabel").asText()).isEqualTo("Enlarged image 2 of 2: Alt A");
        assertThat(entries.get(1).get("triggerButtonAriaLabel").asText()).isEqualTo("Enlarge 2 of 2");
        assertThat(entries.get(1).get("order").intValue()).isEqualTo(1);
        for (JsonNode entry : entries) {
            assertThat(entry.get("navigationButtonType").asText()).isEqualTo("text");
            assertThat(entry.get("scaleAttr").asText()).isEqualTo("cover");
            assertThat(entry.get("galleryId").asText()).hasSize(13);
        }
        assertThat(rendered.html())
                .startsWith("<figure data-wp-context=\"{&quot;galleryId&quot;:&quot;"
                        + entries.get(0).get("galleryId").asText() + "&quot;}\" data-wp-interactive=\"core/gallery\"")
                .contains(LightboxTest.TRIGGER);
        assertThat(rendered.footer()).hasSize(1);
    }

    @Test
    void attachmentsOfAnotherSiteOrGoneRevealNothing() throws Exception {
        SiteId other = otherSite();
        MediaSnapshot image = sites.call(other, () -> {
            PostSnapshot page = page("Elsewhere host");
            // inside the site's transaction: stored, without processing
            return jpeg(
                    "elsewhere.jpg",
                    1200,
                    800,
                    page.id(),
                    LocalDateTime.of(2026, 4, 3, 10, 0),
                    "Elsewhere",
                    "Elsewhere caption",
                    "Elsewhere alt",
                    true);
        });
        long parent = image.post().parent().map(PostId::value).orElseThrow();
        // a dynamic gallery for the other site's post id shows nothing here
        RenderPost foreign =
                new RenderPost(PostId.of(parent), "page", "publish", Optional.empty(), "", "", "", Map.of());
        Rendered dynamic = render(gallery("{\"dynamicContent\":" + DYNAMIC + "}", ""), foreign);
        assertThat(dynamic.html()).isEmpty();
        // a lightbox image of a static gallery naming it shows the missing state
        String markup = GalleryTest.gallery(
                "",
                "<!-- wp:image {\"id\":" + image.post().id().value() + ",\"linkDestination\":\"none\","
                        + LightboxTest.ON
                        + "} --><figure class=\"wp-block-image\"><img src=\"http://example.org/x.jpg\""
                        + " alt=\"\"/></figure><!-- /wp:image -->");
        Rendered lit = CoreRenders.doBlocks(rendering, markup, Optional.empty());
        JsonNode entry = lit.interactivityState()
                .get("core/image")
                .get("metadata")
                .elements()
                .next();
        assertThat(entry.get("uploadedSrc").booleanValue()).isFalse();
        assertThat(entry.get("targetWidth").asText()).isEqualTo("none");
        assertThat(entry.get("customAriaLabel").asText()).isEqualTo("Enlarged image 1 of 1");
        String everything = dynamic.html()
                + lit.html()
                + lit.interactivityState()
                + lit.interactivityConfig()
                + lit.footer()
                + lit.supportCss();
        assertThat(everything)
                .doesNotContain(image.url())
                .doesNotContain("Elsewhere")
                .doesNotContain("elsewhere");

        // an attached image deleted since shows no more
        Host host = host();
        system.call(() -> media.delete(host.newer().post().id()));
        String html = render(gallery("{\"dynamicContent\":" + DYNAMIC + "}", ""), host.page())
                .html();
        assertThat(images(html)).hasSize(1);
        assertThat(html).doesNotContain(host.newer().url());
    }

    private MediaSnapshot jpeg(
            String name,
            int width,
            int height,
            PostId parent,
            LocalDateTime date,
            String title,
            String caption,
            String alt)
            throws Exception {
        return jpeg(name, width, height, parent, date, title, caption, alt, false);
    }

    private MediaSnapshot jpeg(
            String name,
            int width,
            int height,
            PostId parent,
            LocalDateTime date,
            String title,
            String caption,
            String alt,
            boolean storeOnly)
            throws Exception {
        Path file = Files.createTempFile(Path.of("target"), "gallery", ".jpg");
        try {
            ImageIO.write(new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB), "jpg", file.toFile());
            Upload.Builder upload = Upload.builder(name, file)
                    .declaredType("image/jpeg")
                    .generateSubSizes(false)
                    .parent(parent)
                    .date(date)
                    .title(title)
                    .caption(caption);
            if (!alt.isEmpty()) {
                upload.altText(alt);
            }
            return system.call(() -> storeOnly ? media.store(upload.build()) : media.upload(upload.build()));
        } finally {
            Files.deleteIfExists(file);
        }
    }

    /** A second site of the network. */
    private SiteId otherSite() {
        String domain = "gallery-" + UUID.randomUUID() + ".test";
        assertThat(Jdbc.update(
                        dataSource, "insert into qw_site (domain, path, name) values (?, '/', 'second')", domain))
                .isEqualTo(1);
        return SiteId.of(Long.parseLong(Jdbc.firstRow(dataSource, "select id from qw_site where domain = ?", domain)
                .get(0)));
    }
}
