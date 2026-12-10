package org.quarkword.coreblocks.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.blocks.BlockRendering;
import org.quarkword.core.RenderPost;
import org.quarkword.coreblocks.deployment.CoreRenders.Rendered;
import org.quarkword.media.Media;
import org.quarkword.media.MediaSnapshot;
import org.quarkword.media.Upload;
import org.quarkword.posts.FeaturedImages;
import org.quarkword.posts.PostChanges;
import org.quarkword.posts.PostSnapshot;
import org.quarkword.posts.Posts;
import org.quarkword.security.SystemIdentity;

/**
 * The media-text block's featured image over posts and uploads stored on the database: a page whose featured image is
 * a 1200x800 JPEG with the alternative text {@code Alt A} and no generated sizes, rendered as the page's own content.
 * The values are WordPress 7.1.3's for the same markup and an attachment of the same size, with the page as the global
 * post, each render in a fresh process; the URLs and ids are this site's.
 */
class MediaTextDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app =
            CoreBlocksApp.with(MediaTextDbTest.class, CoreRenders.class, Bounded.class, Jdbc.class);

    private static final String CONTENT = "<div class=\"wp-block-media-text__content\"><p>C</p></div>";

    private static final String MEDIA = "<figure class=\"wp-block-media-text__media\"></figure>";

    @Inject
    BlockRendering rendering;

    @Inject
    Posts posts;

    @Inject
    Media media;

    @Inject
    FeaturedImages featured;

    @Inject
    SystemIdentity system;

    /** A page with its featured image. */
    record Host(RenderPost page, MediaSnapshot image) {

        String url() {
            return image.url();
        }

        long id() {
            return image.post().id().value();
        }

        /** The featured image as the block writes it, with {@code style} (none when null) and the size name. */
        String img(String alt, String style, String size) {
            return "<img alt=\"" + alt + "\" src=\"" + url() + "\""
                    + (style == null ? "" : " style=\"" + style + "\"") + " class=\"wp-image-" + id() + " size-" + size
                    + "\">";
        }

        String img() {
            return img("Alt A", null, "full");
        }
    }

    private Host host() throws Exception {
        return host("Alt A", null);
    }

    private Host host(String alt, String password) throws Exception {
        Path file = jpeg(1200, 800);
        MediaSnapshot image;
        try {
            image = system.call(() -> media.upload(Upload.builder("img-a.jpg", file)
                    .declaredType("image/jpeg")
                    .altText(alt)
                    .generateSubSizes(false)
                    .build()));
        } finally {
            Files.deleteIfExists(file);
        }
        PostChanges.Builder changes =
                PostChanges.builder().type("page").status("publish").title("Featured Host");
        if (password != null) {
            changes.password(password);
        }
        PostSnapshot page = system.call(() -> posts.create(changes.build()));
        assertThat(system.call(() -> featured.set(page.id(), image.post().id().value())))
                .isTrue();
        return new Host(page.renderPost(), image);
    }

    private RenderPost plainPage() throws Exception {
        return system.call(() -> posts.create(PostChanges.builder()
                        .type("page")
                        .status("publish")
                        .title("Plain Host")
                        .build()))
                .renderPost();
    }

    /**
     * A saved media-text with the attribute object {@code attributes}, its media figure first (last with
     * {@code mediaPosition} right) and {@code inner} in its content column, as the editor writes it.
     */
    static String mediaText(String attributes, String inner) {
        return mediaText(attributes, inner, MEDIA);
    }

    static String mediaText(String attributes, String inner, String figure) {
        boolean right = attributes.contains("\"mediaPosition\":\"right\"");
        String content = "<div class=\"wp-block-media-text__content\">" + inner + "</div>";
        String classes = "wp-block-media-text" + (right ? " has-media-on-the-right" : "") + " is-stacked-on-mobile"
                + (attributes.contains("\"imageFill\":true") ? " is-image-fill" : "");
        return "<!-- wp:media-text " + attributes + " --><div class=\"" + classes + "\">"
                + (right ? content + figure : figure + content) + "</div><!-- /wp:media-text -->";
    }

    private Rendered render(String markup, RenderPost post) {
        return CoreRenders.doBlocks(rendering, markup, Optional.of(post));
    }

    private String html(String attributes, RenderPost post) {
        return render(mediaText(attributes, "<p>C</p>"), post).html();
    }

    /** The left-hand media figure with {@code img} in it, after the block took its id away. */
    private static String left(String classes, String img) {
        return "<div class=\"wp-block-media-text " + classes + "\"><figure  class=\"wp-block-media-text__media\">" + img
                + "</figure>" + CONTENT + "</div>";
    }

    @Test
    void featuredLeft() throws Exception {
        Host host = host();
        Rendered rendered = render(mediaText("{\"useFeaturedImage\":true}", "<p>C</p>"), host.page());
        assertThat(rendered.html()).isEqualTo(left("is-stacked-on-mobile", host.img()));
        assertThat(rendered.styles()).containsExactly("wp-block-media-text");
        // truthiness of the prepared value, as PHP reads it
        assertThat(html("{\"useFeaturedImage\":1}", host.page())).isEqualTo(left("is-stacked-on-mobile", host.img()));
        assertThat(html("{\"useFeaturedImage\":\"yes\"}", host.page()))
                .isEqualTo("<div class=\"wp-block-media-text is-stacked-on-mobile\">" + MEDIA + CONTENT + "</div>");
    }

    @Test
    void sizeSlugImageFillFocal() throws Exception {
        Host host = host();
        assertThat(html(
                        "{\"useFeaturedImage\":true,\"mediaSizeSlug\":\"large\",\"imageFill\":true,"
                                + "\"focalPoint\":{\"x\":0.1,\"y\":0.255}}",
                        host.page()))
                .isEqualTo(left(
                        "is-stacked-on-mobile is-image-fill-element",
                        host.img("Alt A", "object-position:10% 26%;", "large")));
        // the image fills its column, centred without a focal point; a focal point without the fill writes nothing
        assertThat(html("{\"useFeaturedImage\":true,\"imageFill\":true}", host.page()))
                .isEqualTo(left(
                        "is-stacked-on-mobile is-image-fill-element",
                        host.img("Alt A", "object-position:50% 50%;", "full")));
        assertThat(html("{\"useFeaturedImage\":true,\"focalPoint\":{\"x\":0.1,\"y\":0.2}}", host.page()))
                .isEqualTo(left("is-stacked-on-mobile", host.img()));
        // a size name of no length is written as it is, a size the schema refuses counts as none
        assertThat(html("{\"useFeaturedImage\":true,\"mediaSizeSlug\":\"\"}", host.page()))
                .isEqualTo(left("is-stacked-on-mobile", host.img("Alt A", null, "")));
        assertThat(html("{\"useFeaturedImage\":true,\"mediaSizeSlug\":5}", host.page()))
                .isEqualTo(left("is-stacked-on-mobile", host.img()));
        // every div with the block class loses is-image-fill; another element or class keeps it
        String nested = "<div class=\"wp-block-media-text is-image-fill x\"></div><section class=\"wp-block-media-text"
                + " is-image-fill\"></section><div class=\"is-image-fill\"></div>";
        assertThat(render(
                                "<!-- wp:media-text {\"useFeaturedImage\":true,\"imageFill\":true} --><div"
                                        + " class=\"wp-block-media-text is-image-fill is-image-fill\">" + MEDIA
                                        + "<div class=\"wp-block-media-text__content\">" + nested + "</div></div>"
                                        + "<!-- /wp:media-text -->",
                                host.page())
                        .html())
                .isEqualTo("<div class=\"wp-block-media-text is-image-fill-element\"><figure "
                        + " class=\"wp-block-media-text__media\">"
                        + host.img("Alt A", "object-position:50% 50%;", "full")
                        + "</figure><div class=\"wp-block-media-text__content\">"
                        + nested.replace("is-image-fill x\"", "x is-image-fill-element\"") + "</div></div>");
    }

    @Test
    void focalPointsAsWordPressReadsThem() throws Exception {
        Host host = host();
        // WordPress warns for a missing coordinate and a text with trailing characters, and writes these values
        Map<String, String> cases = new LinkedHashMap<>();
        cases.put("{\"x\":0.5}", "50% 0%");
        cases.put("{}", "0% 0%");
        cases.put("[0.1,0.2]", "0% 0%");
        cases.put("{\"x\":\"0.333\",\"y\":\"1e-1\"}", "33% 10%");
        cases.put("{\"x\":0.125,\"y\":0.005}", "13% 1%");
        cases.put("{\"x\":true,\"y\":false}", "100% 0%");
        cases.put("{\"x\":\"1abc\",\"y\":\" 0.5 \"}", "100% 50%");
        cases.put("{\"x\":null,\"y\":0.5}", "0% 50%");
        cases.put("{\"x\":1e20,\"y\":-0.005}", "1.0E+22% -1%");
        // a focal point the schema refuses is none
        cases.put("3", "50% 50%");
        cases.forEach((focal, value) -> assertThat(html(
                        "{\"useFeaturedImage\":true,\"imageFill\":true,\"focalPoint\":" + focal + "}", host.page()))
                .as(focal)
                .isEqualTo(left(
                        "is-stacked-on-mobile is-image-fill-element",
                        host.img("Alt A", "object-position:" + value + ";", "full"))));
    }

    @Test
    void nonNumericFocalCountsAsNone() throws Exception {
        Host host = host();
        // WordPress stops the page with a TypeError on each of these, with or without the fill
        for (String focal : List.of(
                "{\"x\":\"a\",\"y\":0.2}", "{\"x\":[1],\"y\":0.2}", "{\"x\":\"\",\"y\":1}", "{\"x\":0.5,\"y\":{}}")) {
            assertThat(html("{\"useFeaturedImage\":true,\"imageFill\":true,\"focalPoint\":" + focal + "}", host.page()))
                    .as(focal)
                    .isEqualTo(left(
                            "is-stacked-on-mobile is-image-fill-element",
                            host.img("Alt A", "object-position:50% 50%;", "full")));
            assertThat(html("{\"useFeaturedImage\":true,\"focalPoint\":" + focal + "}", host.page()))
                    .as(focal)
                    .isEqualTo(left("is-stacked-on-mobile", host.img()));
        }
    }

    @Test
    void hostileSizeSlugStaysInTheClass() throws Exception {
        Host host = host();
        String html = html("{\"useFeaturedImage\":true,\"mediaSizeSlug\":\"x\\\" onerror=\\\"y\"}", host.page());
        assertThat(html).isEqualTo(left("is-stacked-on-mobile", host.img("Alt A", null, "x&quot; onerror=&quot;y")));
        assertThat(html).doesNotContain(" onerror=\"");
    }

    @Test
    void mediaRightTakesTheFirstFigure() throws Exception {
        Host host = host();
        // the content column's anchored image comes first: it loses its id, the media figure keeps the generated one
        Rendered anchored = render(
                mediaText(
                        "{\"useFeaturedImage\":true,\"mediaPosition\":\"right\"}",
                        "<!-- wp:image {\"anchor\":\"keep-me\"} --><figure id=\"keep-me\" class=\"wp-block-image\">"
                                + "<img src=\"http://example.org/i.jpg\" alt=\"\"/></figure><!-- /wp:image -->"),
                host.page());
        assertThat(anchored.html())
                .isEqualTo("<div class=\"wp-block-media-text has-media-on-the-right is-stacked-on-mobile\">"
                        + "<div class=\"wp-block-media-text__content\"><figure  class=\"wp-block-image\"><img"
                        + " src=\"http://example.org/i.jpg\" alt=\"\"/></figure></div><figure"
                        + " id=\"wp-block-media-text__media-1\" class=\"wp-block-media-text__media\">" + host.img()
                        + "</figure></div>");
        assertThat(anchored.styles()).containsExactly("wp-block-image", "wp-block-media-text");
        assertThat(html("{\"useFeaturedImage\":true,\"mediaPosition\":\"right\"}", host.page()))
                .isEqualTo("<div class=\"wp-block-media-text has-media-on-the-right is-stacked-on-mobile\">" + CONTENT
                        + "<figure  class=\"wp-block-media-text__media\">" + host.img() + "</figure></div>");
    }

    @Test
    void figureWithAnExtraAttributeGetsNoImage() throws Exception {
        Host host = host();
        assertThat(render(
                                mediaText(
                                        "{\"useFeaturedImage\":true}",
                                        "<p>C</p>",
                                        "<figure class=\"wp-block-media-text__media\""
                                                + " style=\"background-image:url(x)\"></figure>"),
                                host.page())
                        .html())
                .isEqualTo("<div class=\"wp-block-media-text is-stacked-on-mobile\"><figure"
                        + " id=\"wp-block-media-text__media-1\" class=\"wp-block-media-text__media\""
                        + " style=\"background-image:url(x)\"></figure>" + CONTENT + "</div>");
    }

    @Test
    void nestedMediaTextGetsItsOwn() throws Exception {
        Host host = host();
        String inner = mediaText("{\"useFeaturedImage\":true}", "<p>C</p>");
        assertThat(render(mediaText("{\"useFeaturedImage\":true}", inner), host.page())
                        .html())
                .isEqualTo("<div class=\"wp-block-media-text is-stacked-on-mobile\"><figure "
                        + " class=\"wp-block-media-text__media\">" + host.img()
                        + "</figure><div class=\"wp-block-media-text__content\">"
                        + left("is-stacked-on-mobile", host.img()) + "</div></div>");
    }

    @Test
    void noPostOrNoThumbnailIsUnchanged() throws Exception {
        String unchanged = "<div class=\"wp-block-media-text is-stacked-on-mobile\">" + MEDIA + CONTENT + "</div>";
        String gallery = "<!-- wp:gallery --><figure class=\"wp-block-gallery has-nested-images\"></figure>"
                + "<!-- /wp:gallery -->";
        String markup = mediaText("{\"useFeaturedImage\":true,\"imageFill\":true}", "<p>C</p>");
        // no current post
        assertThat(CoreRenders.doBlocks(rendering, markup, Optional.empty()).html())
                .isEqualTo(unchanged.replace("is-stacked-on-mobile\"", "is-stacked-on-mobile is-image-fill\""));
        // a page without a featured image draws no id: the gallery after it gets the first
        Rendered plain = render(markup + gallery, plainPage());
        assertThat(plain.html())
                .startsWith(unchanged.replace("is-stacked-on-mobile\"", "is-stacked-on-mobile is-image-fill\""))
                .contains("wp-block-gallery-1 ");
        // with a featured image the id is drawn even without a media figure
        Host host = host();
        Rendered drawn = render(mediaText("{\"useFeaturedImage\":true}", "<p>C</p>", "") + gallery, host.page());
        assertThat(drawn.html())
                .startsWith("<div class=\"wp-block-media-text is-stacked-on-mobile\">" + CONTENT + "</div>")
                .contains("wp-block-gallery-2 ");
        // a saved image of its own, without the featured image, is left as saved
        String own = "<figure class=\"wp-block-media-text__media\"><img src=\"x\" class=\"wp-image-7 size-full\"/>"
                + "</figure>";
        assertThat(render(mediaText("{\"mediaId\":7,\"mediaType\":\"image\"}", "<p>C</p>", own), host.page())
                        .html())
                .isEqualTo("<div class=\"wp-block-media-text is-stacked-on-mobile\">" + own + CONTENT + "</div>");
    }

    @Test
    void protectedPostStillShowsItsFeaturedImage() throws Exception {
        // WordPress shows a protected post's featured image to a visitor without the password
        Host host = host("Alt A", "secret");
        assertThat(html("{\"useFeaturedImage\":true}", host.page()))
                .isEqualTo(left("is-stacked-on-mobile", host.img()));
    }

    @Test
    void alternativeTextAsWordPressWritesIt() throws Exception {
        Host tags = host("  <b>x</b> y \n", null);
        assertThat(html("{\"useFeaturedImage\":true}", tags.page()))
                .isEqualTo(left("is-stacked-on-mobile", tags.img("x y", null, "full")));
        // the upload stores a lone < as &lt; (sanitize_text_field, as WordPress saves it), written escaped again
        Host quotes = host("a\"b&c<", null);
        assertThat(html("{\"useFeaturedImage\":true}", quotes.page()))
                .isEqualTo(left("is-stacked-on-mobile", quotes.img("a&quot;b&amp;c&amp;lt;", null, "full")));
        Host zero = host("0", null);
        assertThat(html("{\"useFeaturedImage\":true}", zero.page()))
                .isEqualTo(left("is-stacked-on-mobile", zero.img("0", null, "full")));
        Host empty = host("", null);
        assertThat(html("{\"useFeaturedImage\":true}", empty.page()))
                .isEqualTo(left("is-stacked-on-mobile", empty.img("", null, "full")));
    }

    @Test
    void imageGoesWhereTheBlocksMarkupStaysWellFormed() throws Exception {
        Host host = host();
        String opener = "<figure id=\"wp-block-media-text__media-1\" class=\"wp-block-media-text__media\">";
        String placeholder = "<img class=\"wp-block-media-text__featured_image\">";
        String open = "<div class=\"wp-block-media-text has-media-on-the-right is-stacked-on-mobile\">"
                + "<div class=\"wp-block-media-text__content\">";
        String media = "<figure  class=\"wp-block-media-text__media\">" + host.img() + "</figure></div>";
        Map<String, String> cases = new LinkedHashMap<>();
        // inside an HTML comment, and after a bogus comment the opener text closes, as WordPress writes it
        cases.put("<!-- " + opener + " -->", "<!-- " + opener + placeholder + " -->");
        cases.put("<!x " + opener + "<p>z</p>", "<!x " + opener + placeholder + "<p>z</p>");
        // never inside a script, a textarea or an attribute value, where WordPress writes it as text
        for (String saved : List.of(
                "<script>\"" + opener + "\"</script>",
                "<textarea>" + opener + "</textarea>",
                "<p title='" + opener + "'>t</p>")) {
            cases.put(saved, saved);
        }
        cases.forEach((saved, expected) -> assertThat(
                        html("{\"useFeaturedImage\":true,\"mediaPosition\":\"right\"}", host.page(), saved))
                .as(saved)
                .isEqualTo(open + expected + "</div>" + media));
    }

    private String html(String attributes, RenderPost post, String rawInner) {
        return render(mediaText(attributes, rawInner), post).html();
    }

    @Test
    void hostileContentAndAttributesStayBounded() throws Exception {
        Host host = host();
        int count = 100_000;
        String opener = "<figure id=\"wp-block-media-text__media-1\" class=\"wp-block-media-text__media\">";
        Map<String, String> contents = new LinkedHashMap<>();
        contents.put("megabyte text", "<p>" + "a".repeat(1 << 20) + "</p>");
        contents.put("many media figures", MEDIA.repeat(count));
        contents.put("opener texts in scripts", ("<script>" + opener + "</script>").repeat(count / 10));
        contents.put("deep nesting", "<div>".repeat(500) + "</div>".repeat(500));
        contents.forEach((label, inner) -> {
            for (String position : List.of("left", "right")) {
                String markup = mediaText(
                        "{\"useFeaturedImage\":true,\"imageFill\":true,\"mediaPosition\":\"" + position + "\"}", inner);
                String html = Bounded.bounded(
                        label, markup.length(), () -> CoreRenders.doBlocksOnThisThread(rendering, markup, host.page()));
                assertThat(html).as(label).contains(host.url());
            }
        });
        // values written to break out: the focal point is a number or nothing, the size stays inside the class
        Map<String, String> attributes = new LinkedHashMap<>();
        attributes.put(
                "{\"useFeaturedImage\":true,\"imageFill\":true,\"focalPoint\":{\"x\":\"1px;}x{\",\"y\":\"0;a:b\"}}",
                left(
                        "is-stacked-on-mobile is-image-fill-element",
                        host.img("Alt A", "object-position:100% 0%;", "full")));
        attributes.put(
                "{\"useFeaturedImage\":true,\"imageFill\":true,\"focalPoint\":{\"x\":\"\\\"><script>\",\"y\":1}}",
                left(
                        "is-stacked-on-mobile is-image-fill-element",
                        host.img("Alt A", "object-position:50% 50%;", "full")));
        attributes.put(
                "{\"useFeaturedImage\":true,\"mediaSizeSlug\":\"" + "x".repeat(1 << 20) + "\"}",
                left("is-stacked-on-mobile", host.img("Alt A", null, "x".repeat(1 << 20))));
        attributes.forEach((json, expected) -> assertThat(Bounded.bounded(
                        json.length() > 200 ? "megabyte size name" : json,
                        json.length(),
                        () -> CoreRenders.doBlocksOnThisThread(rendering, mediaText(json, "<p>C</p>"), host.page())))
                .as(json.length() > 200 ? "megabyte size name" : json)
                .isEqualTo(expected));
    }

    private static Path jpeg(int width, int height) throws IOException {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Path file = Files.createTempFile(Path.of("target"), "media-text", ".jpg");
        ImageIO.write(image, "jpg", file.toFile());
        return file;
    }
}
