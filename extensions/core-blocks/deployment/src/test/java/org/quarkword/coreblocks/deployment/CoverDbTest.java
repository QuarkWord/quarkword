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
 * The cover's featured image over posts and uploads stored on the database: a page whose featured image is a
 * 1200x800 JPEG with the alternative text {@code Alt A} and no generated sizes, rendered as the page's own content
 * outside the loop. The values are WordPress 7.1.3's for the same markup and an attachment of the same size, with the
 * page as the global post, each render in a fresh process; the URLs are this site's.
 */
class CoverDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app =
            CoreBlocksApp.with(CoverDbTest.class, CoreRenders.class, Bounded.class, Jdbc.class);

    private static final String OPEN = "<div class=\"wp-block-cover is-layout-flow wp-block-cover-is-layout-flow\">"
            + "<span aria-hidden=\"true\" class=\"wp-block-cover__background has-background-dim\"></span>";

    private static final String INNER = "<div class=\"wp-block-cover__inner-container\"><p>T</p></div>";

    private static final String END = INNER + "</div>";

    private static final String UNCHANGED = OPEN + END;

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

    /** A saved cover with the attribute object {@code attributes}, as the editor writes it. */
    static String cover(String attributes) {
        return "<!-- wp:cover " + attributes + " --><div class=\"wp-block-cover\"><span aria-hidden=\"true\""
                + " class=\"wp-block-cover__background has-background-dim\"></span>" + INNER
                + "</div><!-- /wp:cover -->";
    }

    private Rendered render(String markup, RenderPost post) {
        return CoreRenders.doBlocks(rendering, markup, Optional.of(post));
    }

    private String html(String attributes, RenderPost post) {
        return render(cover(attributes), post).html();
    }

    /** The featured image's tag outside the loop, with {@code more} attributes after the fit. */
    private static String img(Host host, String more) {
        return img(host, "Alt A", more);
    }

    private static String img(Host host, String alt, String more) {
        return "<img width=\"1200\" height=\"800\" src=\"" + host.url()
                + "\" class=\"wp-block-cover__image-background wp-post-image\" alt=\"" + alt
                + "\" data-object-fit=\"cover\"" + more + " decoding=\"async\" loading=\"lazy\" />";
    }

    private static String position(String value) {
        return " data-object-position=\"" + value + "\" style=\"object-position:" + value + ";\"";
    }

    /** The parallax or repeated background, with {@code label} as its alternative text (none when null). */
    private static String background(Host host, String label, String classes, String position) {
        return "<div" + (label == null ? "" : " aria-label=\"" + label + "\"")
                + " class=\"wp-block-cover__image-background wp-image-" + host.id() + classes + "\""
                + (label == null ? "" : " role=\"img\"") + " style=\"background-position:" + position
                + ";background-image:url(" + host.url() + ");\"></div>";
    }

    @Test
    void featuredImagePaths() throws Exception {
        Host host = host();
        Rendered plain = render(cover("{\"useFeaturedImage\":true}"), host.page());
        assertThat(plain.html()).isEqualTo(OPEN + img(host, "") + END);
        assertThat(plain.styles()).containsExactly("wp-block-cover");
        // a size without its own file shows the full file, its dimensions fitted to the size's option (large: 1024)
        assertThat(html(
                        "{\"useFeaturedImage\":true,\"focalPoint\":{\"x\":0.333,\"y\":0.7},\"sizeSlug\":\"large\"}",
                        host.page()))
                .isEqualTo(OPEN
                        + img(host, position("33% 70%"))
                                .replace("width=\"1200\" height=\"800\"", "width=\"1024\" height=\"683\"")
                        + END);
        assertThat(html(
                        "{\"useFeaturedImage\":true,\"hasParallax\":true,\"focalPoint\":{\"x\":0.25,\"y\":1}}",
                        host.page()))
                .isEqualTo(OPEN + background(host, "Alt A", " has-parallax", "25% 100%") + END);
        assertThat(html("{\"useFeaturedImage\":true,\"isRepeated\":true}", host.page()))
                .isEqualTo(OPEN + background(host, "Alt A", " is-repeated", "50% 50%") + END);
        assertThat(html("{\"useFeaturedImage\":true,\"hasParallax\":true,\"isRepeated\":true}", host.page()))
                .isEqualTo(OPEN + background(host, "Alt A", " has-parallax is-repeated", "50% 50%") + END);
        // truthiness of the prepared values: a boolean the schema accepts as text counts as PHP reads it
        assertThat(html("{\"useFeaturedImage\":\"true\"}", host.page())).isEqualTo(OPEN + img(host, "") + END);
        assertThat(html("{\"useFeaturedImage\":1}", host.page())).isEqualTo(OPEN + img(host, "") + END);
        assertThat(html("{\"useFeaturedImage\":\"yes\"}", host.page())).isEqualTo(UNCHANGED);
        assertThat(html("{\"useFeaturedImage\":true,\"hasParallax\":\"yes\"}", host.page()))
                .isEqualTo(OPEN + img(host, "") + END);
        assertThat(html("{\"useFeaturedImage\":true,\"backgroundType\":5}", host.page()))
                .isEqualTo(OPEN + img(host, "") + END);
        assertThat(html("{\"useFeaturedImage\":true,\"sizeSlug\":\"\"}", host.page()))
                .isEqualTo(OPEN + img(host, "") + END);
    }

    @Test
    void focalPointsAsWordPressReadsThem() throws Exception {
        Host host = host();
        // WordPress warns for a missing coordinate and a text with trailing characters, and writes these values
        Map<String, String> cases = new LinkedHashMap<>();
        cases.put("{\"x\":0.5}", "50% 0%");
        cases.put("{\"y\":0.5}", "0% 50%");
        cases.put("{}", "0% 0%");
        cases.put("[]", "0% 0%");
        cases.put("[0.5,0.5]", "0% 0%");
        cases.put("{\"x\":\"0.5\",\"y\":\" 0.25\"}", "50% 25%");
        cases.put("{\"x\":\"1abc\",\"y\":0.5}", "100% 50%");
        cases.put("{\"x\":true,\"y\":null}", "100% 0%");
        cases.put("{\"x\":-0.005,\"y\":-0.001}", "-1% -0%");
        cases.put("{\"x\":1e20,\"y\":0.5}", "1.0E+22% 50%");
        cases.put("{\"x\":0.285,\"y\":0.575}", "28% 57%");
        cases.forEach((focal, value) -> {
            assertThat(html("{\"useFeaturedImage\":true,\"focalPoint\":" + focal + "}", host.page()))
                    .as(focal)
                    .isEqualTo(OPEN + img(host, position(value)) + END);
            assertThat(html(
                            "{\"useFeaturedImage\":true,\"hasParallax\":true,\"focalPoint\":" + focal + "}",
                            host.page()))
                    .as(focal)
                    .isEqualTo(OPEN + background(host, "Alt A", " has-parallax", value) + END);
        });
        // a focal point the schema refuses is no focal point
        for (String refused : List.of("\"abc\"", "5")) {
            assertThat(html("{\"useFeaturedImage\":true,\"focalPoint\":" + refused + "}", host.page()))
                    .as(refused)
                    .isEqualTo(OPEN + img(host, "") + END);
        }
    }

    @Test
    void nonNumericFocalCountsAsNone() throws Exception {
        Host host = host();
        // WordPress stops the page with a TypeError on each of these
        for (String focal : List.of(
                "{\"x\":\"a\",\"y\":1}",
                "{\"x\":[1],\"y\":0.5}",
                "{\"x\":{\"a\":1},\"y\":0.5}",
                "{\"x\":0.5,\"y\":\"a\"}",
                "{\"x\":\"\",\"y\":0.5}",
                "{\"x\":\" \",\"y\":0.5}")) {
            assertThat(html("{\"useFeaturedImage\":true,\"focalPoint\":" + focal + "}", host.page()))
                    .as(focal)
                    .isEqualTo(OPEN + img(host, "") + END);
            assertThat(html(
                            "{\"useFeaturedImage\":true,\"hasParallax\":true,\"focalPoint\":" + focal + "}",
                            host.page()))
                    .as(focal)
                    .isEqualTo(OPEN + background(host, "Alt A", " has-parallax", "50% 50%") + END);
        }
    }

    @Test
    void noInnerContainerOrVideoTypeIsUnchanged() throws Exception {
        Host host = host();
        assertThat(render(
                                "<!-- wp:cover {\"useFeaturedImage\":true} --><div class=\"wp-block-cover\"><p>x</p></div>"
                                        + "<!-- /wp:cover -->",
                                host.page())
                        .html())
                .isEqualTo("<div class=\"wp-block-cover is-layout-flow wp-block-cover-is-layout-flow\"><p>x</p></div>");
        assertThat(html("{\"useFeaturedImage\":true,\"backgroundType\":\"video\"}", host.page()))
                .isEqualTo(UNCHANGED);
        assertThat(html("{\"useFeaturedImage\":false}", host.page())).isEqualTo(UNCHANGED);
    }

    @Test
    void noThumbnail() throws Exception {
        RenderPost page = plainPage();
        assertThat(html("{\"useFeaturedImage\":true}", page)).isEqualTo(UNCHANGED);
        assertThat(html("{\"useFeaturedImage\":true,\"hasParallax\":true}", page))
                .isEqualTo(UNCHANGED);
    }

    @Test
    void protectedPostStillShowsItsFeaturedImage() throws Exception {
        // WordPress shows a protected post's featured image to a visitor without the password
        Host host = host("Alt A", "secret");
        assertThat(html("{\"useFeaturedImage\":true}", host.page())).isEqualTo(OPEN + img(host, "") + END);
    }

    @Test
    void alternativeTextAsWordPressWritesIt() throws Exception {
        Host markup = host("  <b>Hi</b> & \"q\" 'x' ", null);
        assertThat(html("{\"useFeaturedImage\":true,\"hasParallax\":true}", markup.page()))
                .isEqualTo(OPEN
                        + background(markup, "Hi &amp; &quot;q&quot; &apos;x&apos;", " has-parallax", "50% 50%")
                        + END);
        assertThat(html("{\"useFeaturedImage\":true}", markup.page()))
                .isEqualTo(OPEN + img(markup, "Hi &amp; &quot;q&quot; &#039;x&#039;", "") + END);
        // nothing left after the tags, or "0": no label and no role
        Host tags = host(" <i></i> ", null);
        assertThat(html("{\"useFeaturedImage\":true,\"hasParallax\":true,\"isRepeated\":true}", tags.page()))
                .isEqualTo(OPEN + background(tags, null, " has-parallax is-repeated", "50% 50%") + END);
        Host zero = host("0", null);
        assertThat(html("{\"useFeaturedImage\":true,\"isRepeated\":true}", zero.page()))
                .isEqualTo(OPEN + background(zero, null, " is-repeated", "50% 50%") + END);
    }

    @Test
    void imageGoesWhereWordPressPutsIt() throws Exception {
        Host host = host();
        String name = "wp-block-cover__inner-container";
        String div = "<div class=\"" + name + "\">i</div>";
        String image = img(host, "");
        String open = "<div class=\"wp-block-cover is-layout-flow wp-block-cover-is-layout-flow\">";
        Map<String, String> cases = new LinkedHashMap<>();
        cases.put("<div data-x=\"" + name + "\">i</div>" + div, image + "<div data-x=\"" + name + "\">i</div>" + div);
        cases.put(
                "<!-- <div class=\"" + name + "\"> -->" + div,
                "<!-- " + image + "<div class=\"" + name + "\"> -->" + div);
        cases.put("<DIV class=\"" + name + "\">i</DIV>", "<DIV class=\"" + name + "\">i</DIV>");
        cases.put("<div class='" + name + "'>i</div>", "<div class='" + name + "'>i</div>");
        cases.put("<div>" + name + "</div>" + div, "<div>" + name + "</div>" + image + div);
        // never inside a script, where WordPress puts it
        cases.put(
                "<script>var a='<div class=\"" + name + "\">';</script>" + div,
                "<script>var a='<div class=\"" + name + "\">';</script>" + image + div);
        cases.forEach((saved, expected) -> assertThat(render(
                                "<!-- wp:cover {\"useFeaturedImage\":true} --><div class=\"wp-block-cover\">" + saved
                                        + "</div><!-- /wp:cover -->",
                                host.page())
                        .html())
                .as(saved)
                .isEqualTo(open + expected + "</div>"));
    }

    @Test
    void hostileContentAndAttributesStayBounded() throws Exception {
        Host host = host();
        int count = 100_000;
        String name = "wp-block-cover__inner-container";
        Map<String, String> contents = new LinkedHashMap<>();
        contents.put("megabyte text", "<p>" + "a".repeat(1 << 20) + "</p>");
        contents.put("many divs", "<div x>".repeat(count));
        contents.put("names in scripts", ("<script><div class=\"" + name + "\"></script>").repeat(count / 10));
        contents.put("deep nesting", "<div>".repeat(500) + "</div>".repeat(500));
        contents.forEach((label, saved) -> {
            String markup = "<!-- wp:cover {\"useFeaturedImage\":true,\"focalPoint\":{\"x\":0.5,\"y\":0.5}} -->"
                    + "<div class=\"wp-block-cover\">" + saved + "</div><!-- /wp:cover -->";
            String html = Bounded.bounded(
                    label, markup.length(), () -> CoreRenders.doBlocksOnThisThread(rendering, markup, host.page()));
            assertThat(html).as(label).doesNotContain("wp-post-image");
        });
        // values written to break out: the focal point is a number or nothing, the size names no attribute
        Map<String, String> attributes = new LinkedHashMap<>();
        attributes.put(
                "{\"useFeaturedImage\":true,\"focalPoint\":{\"x\":\"1px;}x{\",\"y\":\"0;background:red\"}}",
                OPEN + img(host, position("100% 0%")) + END);
        attributes.put("{\"useFeaturedImage\":true,\"sizeSlug\":\"x\\\" onerror=\\\"y\"}", OPEN + img(host, "") + END);
        attributes.put(
                "{\"useFeaturedImage\":true,\"isRepeated\":true,\"sizeSlug\":\"x\\\" onerror=\\\"y\","
                        + "\"focalPoint\":{\"x\":\"\\\"><script>\",\"y\":1}}",
                OPEN + background(host, "Alt A", " is-repeated", "50% 50%") + END);
        attributes.put(
                "{\"useFeaturedImage\":true,\"customOverlayColor\":\"red;}x{\",\"customGradient\":"
                        + "\"linear-gradient(red,blue);}</style><script>\",\"overlayColor\":\"\\\"><x\"}",
                OPEN + img(host, "") + END);
        attributes.forEach((json, expected) -> assertThat(Bounded.bounded(
                        json,
                        json.length(),
                        () -> CoreRenders.doBlocksOnThisThread(rendering, cover(json), host.page())))
                .as(json)
                .isEqualTo(expected));
    }

    private static Path jpeg(int width, int height) throws IOException {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Path file = Files.createTempFile(Path.of("target"), "cover", ".jpg");
        ImageIO.write(image, "jpg", file.toFile());
        return file;
    }
}
