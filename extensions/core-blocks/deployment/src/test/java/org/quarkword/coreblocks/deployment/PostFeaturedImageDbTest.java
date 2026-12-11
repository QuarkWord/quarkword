package org.quarkword.coreblocks.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import java.util.List;
import java.util.Optional;
import java.util.OptionalLong;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.blocks.BlockRendering;
import org.quarkword.blocksrender.runtime.Pipeline;
import org.quarkword.lib.wpblocks.Block;
import org.quarkword.lib.wpblocks.WpBlocks;
import org.quarkword.media.MediaSnapshot;
import org.quarkword.posts.LinkBuilder;
import org.quarkword.posts.PostSnapshot;

/**
 * {@code core/post-featured-image} on both databases, with the markup WordPress 7.1.3 writes for the same posts and
 * attributes (the image's address, the post links and ids are this test's own). The image is a 2000 by 1500 JPEG
 * without generated sizes, so no srcset is written and every size shows the full image. Outside a loop of the main
 * query the image is lazy; in it the first three media of the request are not.
 */
class PostFeaturedImageDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = CoreBlocksApp.with(
            PostFeaturedImageDbTest.class,
            CoreRenders.class,
            TestMainQueries.class,
            PostFixtures.class,
            PostFixtures.Provisioner.class,
            ProtectedPostBlocksDbTest.Visit.class,
            Jdbc.class,
            FootnotesDbTest.LoopType.class,
            FootnotesDbTest.Loop.class,
            FootnotesDbTest.LoopRenderer.class);

    private static final JsonNodeFactory JSON = JsonNodeFactory.instance;

    /** The title of the main post, with WordPress's title filters applied as the link's alternative text shows it. */
    static final String TITLE_ALT = "Hello &#8220;World&#8221; &#8212; it&#8217;s here";

    static final String ALT = "Alt &quot;text&quot;";

    static final String PLAIN = "attachment-post-thumbnail size-post-thumbnail wp-post-image";

    static final String LAZY = " loading=\"lazy\"";

    static final String HIGH = " fetchpriority=\"high\"";

    static final String OPEN = "<figure class=\"wp-block-post-featured-image\">";

    @Inject
    PostFixtures fixtures;

    @Inject
    TestMainQueries queries;

    @Inject
    BlockRendering rendering;

    @Inject
    Pipeline pipeline;

    @Inject
    LinkBuilder links;

    @Inject
    FootnotesDbTest.Loop loop;

    @Inject
    @DataSource("quarkword")
    AgroalDataSource dataSource;

    MediaSnapshot photo;

    PostSnapshot main;

    @BeforeEach
    void posts() throws Exception {
        photo = fixtures.image(PostFixtures.MAIN, "photo.jpg", 2000, 1500, "Alt \"text\"");
        main = fixtures.create(PostFixtures.post("Hello \"World\" -- it's <em>here</em>", "<p>Body.</p>"));
        fixtures.thumbnail(main, photo.post().id().value());
    }

    @AfterEach
    void cleanUp() throws Exception {
        loop.items = List.of();
        fixtures.cleanUp();
    }

    @Test
    void defaultsOutsideTheLoop() {
        assertThat(on(main, "<!-- wp:post-featured-image /-->"))
                .isEqualTo(figure(img(PLAIN, ALT, "object-fit:cover;", LAZY)));
    }

    @Test
    void defaultsInTheLoop() {
        loop.items = List.of(item(main.id().value()));
        // the first medium of the main loop: no lazy loading, and the priority for its size
        assertThat(
                        on(
                                main,
                                "<!-- wp:qw-test/notes-loop --><!-- wp:post-featured-image /--><!-- /wp:qw-test/notes-loop -->"))
                .isEqualTo("<li>" + figure(img(PLAIN, ALT, "object-fit:cover;", HIGH)) + "</li>");
    }

    @Test
    void mediumLinkDimensions() {
        assertThat(on(
                        main,
                        "<!-- wp:post-featured-image {\"sizeSlug\":\"medium\",\"isLink\":true,\"rel\":\"nofollow\","
                                + "\"linkTarget\":\"_blank\",\"aspectRatio\":\"16/9\",\"width\":\"300px\","
                                + "\"height\":\"200px\",\"scale\":\"contain\"} /-->"))
                .isEqualTo(OPEN + "<a href=\"" + link(main) + "\" target=\"_blank\" rel=\"nofollow\">"
                        + img(
                                        "attachment-medium size-medium wp-post-image",
                                        TITLE_ALT,
                                        "aspect-ratio:16/9;width:100%;height:200px;width:300px;object-fit:contain;",
                                        LAZY)
                                // without a medium file the full image is shown at the medium size's dimensions
                                .replace("width=\"2000\" height=\"1500\"", "width=\"300\" height=\"225\"")
                        + "</a></figure>");
    }

    @Test
    void aspectAuto() {
        assertThat(on(main, "<!-- wp:post-featured-image {\"aspectRatio\":\"auto\",\"width\":\"50%\"} /-->"))
                .isEqualTo(figure(img(PLAIN, ALT, "width:100%;height:auto;width:50%;object-fit:cover;", LAZY)));
    }

    @Test
    void emptyStyleValues() {
        // a height or width of "0" is written; an aspect ratio or a scale of "0" is not
        assertThat(on(main, "<!-- wp:post-featured-image {\"width\":\"0\"} /-->"))
                .isEqualTo(figure(img(PLAIN, ALT, "height:auto;width:0;object-fit:cover;", LAZY)));
        assertThat(on(main, "<!-- wp:post-featured-image {\"height\":\"0\",\"aspectRatio\":\"0\"} /-->"))
                .isEqualTo(figure(img(PLAIN, ALT, "height:0;object-fit:cover;", LAZY)));
        assertThat(on(main, "<!-- wp:post-featured-image {\"width\":\"\",\"height\":\"\",\"aspectRatio\":\"\"} /-->"))
                .isEqualTo(figure(img(PLAIN, ALT, "object-fit:cover;", LAZY)));
        assertThat(on(main, "<!-- wp:post-featured-image {\"aspectRatio\":\"Auto\"} /-->"))
                .isEqualTo(figure(img(PLAIN, ALT, "aspect-ratio:Auto;width:100%;object-fit:cover;", LAZY)));
        // without any declaration there is no style attribute
        assertThat(on(main, "<!-- wp:post-featured-image {\"scale\":\"\"} /-->"))
                .isEqualTo(figure(img(PLAIN, ALT, null, LAZY)));
        assertThat(on(main, "<!-- wp:post-featured-image {\"scale\":\"0\"} /-->"))
                .isEqualTo(figure(img(PLAIN, ALT, null, LAZY)));
        assertThat(on(
                        main,
                        "<!-- wp:post-featured-image {\"scale\":\"\",\"style\":{\"border\":{\"color\":\"red\"}}} /-->"))
                .isEqualTo(figure(img("has-border-color wp-post-image", ALT, "border-color:red;", LAZY)));
        // white space around a value is written as safecss keeps it, and a quote is escaped once
        assertThat(on(main, "<!-- wp:post-featured-image {\"aspectRatio\":\" 16/9 \",\"height\":\" 5px \"} /-->"))
                .isEqualTo(
                        figure(img(PLAIN, ALT, "aspect-ratio: 16/9;width:100%;height: 5px;object-fit:cover;", LAZY)));
        assertThat(on(main, "<!-- wp:post-featured-image {\"aspectRatio\":\"'4/3'\",\"width\":\"'1px'\"} /-->"))
                .isEqualTo(figure(img(
                        PLAIN,
                        ALT,
                        "aspect-ratio:&#039;4/3&#039;;width:100%;height:auto;width:&#039;1px&#039;;object-fit:cover;",
                        LAZY)));
        assertThat(on(main, "<!-- wp:post-featured-image {\"aspectRatio\":\"color:red\"} /-->"))
                .isEqualTo(figure(img(PLAIN, ALT, "aspect-ratio:color:red;width:100%;object-fit:cover;", LAZY)));
    }

    @Test
    void overlayAndBorderClassReplacement() {
        assertThat(on(
                        main,
                        "<!-- wp:post-featured-image {\"dimRatio\":50,\"overlayColor\":\"base\",\"gradient\":\"g1\","
                                + "\"customGradient\":\"linear-gradient(red,blue)\",\"customOverlayColor\":\"#123\","
                                + "\"style\":{\"border\":{\"radius\":\"8px\",\"width\":\"1px\",\"style\":\"solid\"}},"
                                + "\"borderColor\":\"contrast\"} /-->"))
                .isEqualTo(figure(img(
                                "has-border-color has-contrast-border-color wp-post-image",
                                ALT,
                                "border-radius:8px;border-style:solid;border-width:1px;object-fit:cover;",
                                LAZY)
                        + "<span class=\"wp-block-post-featured-image__overlay has-border-color"
                        + " has-contrast-border-color has-background-dim has-background-dim-50 has-base-background-color"
                        + " has-background-gradient has-g1-gradient-background\" style=\"border-radius:8px;"
                        + "border-style:solid;border-width:1px;background-image: linear-gradient(red,blue);"
                        + "background-color: #123\" aria-hidden=\"true\"></span>"));
        // sides are rebuilt in WordPress's order, and the preset replaces the custom colour
        assertThat(on(
                        main,
                        "<!-- wp:post-featured-image {\"dimRatio\":5,\"style\":{\"border\":{\"top\":{\"width\":\"1px\","
                                + "\"style\":\"dashed\",\"color\":\"var:preset|color|z\"}}}} /-->"))
                .isEqualTo(figure(img(
                                PLAIN,
                                ALT,
                                "border-top-color:var(--wp--preset--color--z);border-top-style:dashed;"
                                        + "border-top-width:1px;object-fit:cover;",
                                LAZY)
                        + overlay(
                                "has-background-dim has-background-dim-5",
                                "border-top-color:var(--wp--preset--color--z);border-top-style:dashed;"
                                        + "border-top-width:1px")));
        assertThat(on(
                        main,
                        "<!-- wp:post-featured-image {\"dimRatio\":5,\"borderColor\":\"x\",\"style\":{\"border\":"
                                + "{\"color\":\"red\",\"left\":{\"color\":\"blue\",\"width\":\"2px\"}}}} /-->"))
                .isEqualTo(figure(img(
                                "has-border-color has-x-border-color wp-post-image",
                                ALT,
                                "border-left-color:blue;border-left-width:2px;object-fit:cover;",
                                LAZY)
                        + overlay(
                                "has-border-color has-x-border-color has-background-dim has-background-dim-5",
                                "border-left-color:blue;border-left-width:2px")));
        // the shadow follows the other declarations, on the image only
        assertThat(on(
                        main,
                        "<!-- wp:post-featured-image {\"style\":{\"shadow\":\"var:preset|shadow|natural\"},"
                                + "\"dimRatio\":30} /-->"))
                .isEqualTo(
                        figure(img(PLAIN, ALT, "object-fit:cover;box-shadow:var(--wp--preset--shadow--natural);", LAZY)
                                + overlay("has-background-dim has-background-dim-30", "")));
        assertThat(on(main, "<!-- wp:post-featured-image {\"style\":{\"shadow\":\"0 0 1px red\"}} /-->"))
                .isEqualTo(figure(img(PLAIN, ALT, "object-fit:cover;box-shadow:0 0 1px red;", LAZY)));
    }

    @Test
    void overlayDimRatioAndSlugs() {
        // dimRatio is printed as PHP prints it; the overlay is written only when PHP reads it as truthy
        assertThat(overlayOf("{\"dimRatio\":\"50\"}"))
                .isEqualTo(overlay("has-background-dim has-background-dim-50", ""));
        assertThat(overlayOf("{\"dimRatio\":55.5}"))
                .isEqualTo(overlay("has-background-dim has-background-dim-55.5", ""));
        assertThat(overlayOf("{\"dimRatio\":1e30}"))
                .isEqualTo(overlay("has-background-dim has-background-dim-1.0E+30", ""));
        assertThat(overlayOf("{\"dimRatio\":\"0.0\"}"))
                .isEqualTo(overlay("has-background-dim has-background-dim-0.0", ""));
        assertThat(overlayOf("{\"dimRatio\":\" 5\"}"))
                .isEqualTo(overlay("has-background-dim has-background-dim- 5", ""));
        assertThat(overlayOf("{\"dimRatio\":1.0}")).isEqualTo(overlay("has-background-dim has-background-dim-1", ""));
        assertThat(overlayOf("{\"dimRatio\":0.0}")).isEmpty();
        assertThat(overlayOf("{\"dimRatio\":0,\"overlayColor\":\"base\",\"customOverlayColor\":\"#123\"}"))
                .isEmpty();
        assertThat(overlayOf("{\"dimRatio\":\"x\"}")).isEmpty();
        // a slug is written as given, the class attribute escaped as a whole; "0" counts as no slug
        assertThat(overlayOf("{\"dimRatio\":-5,\"overlayColor\":\"a\\\" b\"}"))
                .isEqualTo(overlay("has-background-dim has-background-dim--5 has-a&quot; b-background-color", ""));
        assertThat(overlayOf("{\"dimRatio\":10,\"gradient\":\"0\",\"overlayColor\":\"0\",\"customGradient\":\"0\"}"))
                .isEqualTo(overlay("has-background-dim has-background-dim-10", ""));
        assertThat(overlayOf("{\"dimRatio\":40,\"customOverlayColor\":\"\",\"customGradient\":\"\",\"gradient\":\"\","
                        + "\"overlayColor\":\"\"}"))
                .isEqualTo(overlay("has-background-dim has-background-dim-40", ""));
        // values safecss keeps whole are written as WordPress writes them, escaped once
        assertThat(overlayOf("{\"dimRatio\":30,\"customOverlayColor\":\"red\\\"x\",\"customGradient\":\"a<b\"}"))
                .isEqualTo(overlay(
                        "has-background-dim has-background-dim-30 has-background-gradient",
                        "background-image: a&lt;b;background-color: red&quot;x"));
        assertThat(overlayOf("{\"dimRatio\":10,\"customOverlayColor\":\" red \"}"))
                .isEqualTo(overlay("has-background-dim has-background-dim-10", "background-color:  red"));
    }

    @Test
    void hostileStylesDropTheirDeclaration() {
        // WordPress writes aspect-ratio:1&quot;;background:url(x);width:100%;height:1px;;; on the image and
        // background-image: url(x);background-color: red;background-image:url(http://e/x.png) on the overlay
        assertThat(on(
                        main,
                        "<!-- wp:post-featured-image {\"aspectRatio\":\"1\\\";background:url(x)\","
                                + "\"height\":\"1px;background:url(javascript:x)\",\"width\":\"expression(alert(1))\","
                                + "\"scale\":\"cover\\\" onerror=\\\"x\",\"dimRatio\":10,"
                                + "\"customOverlayColor\":\"red;background-image:url(http://e/x.png)\","
                                + "\"customGradient\":\"url(x)\"} /-->"))
                .isEqualTo(figure(img(PLAIN, ALT, null, LAZY)
                        + overlay(
                                "has-background-dim has-background-dim-10 has-background-gradient",
                                "background-image: url(x)")));
        // a value safecss would change counts as not set: WordPress writes aspect-ratio:16/9;width:100%;height:5px;
        // width:10px;object-fit:cover; for the first, aspect-ratio:a&lt;b;width:100%;height:1pxx;;; for the second
        assertThat(on(
                        main,
                        "<!-- wp:post-featured-image {\"aspectRatio\":\"16/9;\",\"width\":\"10px;\","
                                + "\"height\":\"5px ;\",\"scale\":\"cover;\"} /-->"))
                .isEqualTo(figure(img(PLAIN, ALT, null, LAZY)));
        assertThat(on(
                        main,
                        "<!-- wp:post-featured-image {\"aspectRatio\":\"a<b\",\"width\":\"a&b\","
                                + "\"height\":\"1px\\u0000x\",\"scale\":\"co\\\\ver\"} /-->"))
                .isEqualTo(figure(img(PLAIN, ALT, "aspect-ratio:a&lt;b;width:100%;", LAZY)));
        // a refused height leaves the width's height:auto; a refused width leaves none
        assertThat(on(main, "<!-- wp:post-featured-image {\"height\":\"1px;x:y\",\"width\":\"5px\"} /-->"))
                .isEqualTo(figure(img(PLAIN, ALT, "height:auto;width:5px;object-fit:cover;", LAZY)));
        // an empty declaration safecss keeps whole is written as WordPress writes it
        assertThat(on(main, "<!-- wp:post-featured-image {\"width\":\" \"} /-->"))
                .isEqualTo(figure(img(PLAIN, ALT, "height:auto;width:;object-fit:cover;", LAZY)));
        // WordPress: background-color: red;x:y and the gradient class for url(javascript:x)
        assertThat(overlayOf("{\"customOverlayColor\":\"red\\u0000;x:y\",\"customGradient\":\"url(javascript:x)\","
                        + "\"dimRatio\":30}"))
                .isEqualTo(overlay("has-background-dim has-background-dim-30", ""));
        // a custom gradient holding a ';' gives no gradient class and no declaration; WordPress writes the class and
        // background-image: linear-gradient(red,blue);color:red
        assertThat(overlayOf("{\"dimRatio\":30,\"customGradient\":\"linear-gradient(red,blue);color:red\"}"))
                .isEqualTo(overlay("has-background-dim has-background-dim-30", ""));
    }

    @Test
    void firstImageCopy() throws Exception {
        PostSnapshot firstimg = fixtures.create(PostFixtures.post(
                "Has image",
                "<!-- wp:image -->\n<figure class=\"wp-block-image\"><img src='http://wp.test/a.jpg'"
                        + " alt=\"A &amp; B &hellip;\" class=x CLASS=y style=\"width:10px\"/></figure>\n"
                        + "<!-- /wp:image -->\n<p><img src=\"http://wp.test/second.jpg\"></p>"));
        assertThat(on(
                        firstimg,
                        "<!-- wp:post-featured-image /--><!-- wp:post-featured-image {\"useFirstImageFromPost\":true,"
                                + "\"height\":\"100px\"} /-->"))
                .isEqualTo(OPEN + "<img alt=\"A &amp; B …\" class=\"x\" src=\"http://wp.test/a.jpg\""
                        + " style=\"width:10px;height:100px;object-fit:cover;\"></figure>");
        // the block's border declarations, but not its classes; the link and the overlay as for a featured image
        assertThat(on(
                        firstimg,
                        "<!-- wp:post-featured-image {\"useFirstImageFromPost\":true,\"isLink\":true,\"dimRatio\":20,"
                                + "\"style\":{\"border\":{\"color\":\"red\",\"width\":\"1px\"},\"shadow\":\"0 0 1px red\"},"
                                + "\"borderColor\":\"x\",\"aspectRatio\":\"4/3\"} /-->"))
                .isEqualTo(OPEN + "<a href=\"" + link(firstimg) + "\" target=\"_self\" ><img alt=\"A &amp; B …\""
                        + " class=\"x\" src=\"http://wp.test/a.jpg\" style=\"width:10px;border-width:1px;"
                        + "aspect-ratio:4/3;width:100%;object-fit:cover;box-shadow:0 0 1px red;\">"
                        + "<span class=\"wp-block-post-featured-image__overlay has-border-color has-x-border-color"
                        + " has-background-dim has-background-dim-20\" style=\"border-width:1px\" aria-hidden=\"true\">"
                        + "</span></a></figure>");
        // a block value the block escaped is escaped again by the copy, as WordPress does
        assertThat(on(
                        firstimg,
                        "<!-- wp:post-featured-image {\"useFirstImageFromPost\":true,\"aspectRatio\":\"'4/3'\"} /-->"))
                .isEqualTo(OPEN + "<img alt=\"A &amp; B …\" class=\"x\" src=\"http://wp.test/a.jpg\""
                        + " style=\"width:10px;aspect-ratio:&amp;#039;4/3&amp;#039;;width:100%;object-fit:cover;\">"
                        + "</figure>");
        PostSnapshot ordered =
                raw("Ordered", "<img zeta=\"1\" data-b=\"2\" alpha=\"3\" src=\"s\" style=\"a:b;\" width=\"5\">");
        assertThat(on(
                        ordered,
                        "<!-- wp:post-featured-image {\"useFirstImageFromPost\":true,\"height\":\"100px\"} /-->"))
                .isEqualTo(OPEN + "<img alpha=\"3\" data-b=\"2\" src=\"http://s\""
                        + " style=\"a:b;height:100px;object-fit:cover;\" width=\"5\" zeta=\"1\"></figure>");
        PostSnapshot bare = raw("Bare", "<img style=\"\" b=\"1\" a>");
        assertThat(on(bare, "<!-- wp:post-featured-image {\"useFirstImageFromPost\":true,\"height\":\"100px\"} /-->"))
                .isEqualTo(OPEN + "<img a b=\"1\" style=\"height:100px;object-fit:cover;\"></figure>");
        // no image in the content, or useFirstImageFromPost "0": nothing
        PostSnapshot plain = fixtures.create(PostFixtures.post("Plain", "<p>no image</p>"));
        assertThat(on(plain, "<!-- wp:post-featured-image {\"useFirstImageFromPost\":true} /-->"))
                .isEmpty();
        assertThat(on(firstimg, "<!-- wp:post-featured-image {\"useFirstImageFromPost\":\"0\"} /-->"))
                .isEmpty();
        // a featured image wins over the first image
        assertThat(on(main, "<!-- wp:post-featured-image {\"useFirstImageFromPost\":true} /-->"))
                .isEqualTo(figure(img(PLAIN, ALT, "object-fit:cover;", LAZY)));
    }

    @Test
    void deletedThumbnailRendersNothing() throws Exception {
        PostSnapshot dead = fixtures.create(PostFixtures.post("Dead thumb", "<p>x</p>"));
        fixtures.thumbnail(dead, 999999999);
        assertThat(on(dead, "<!-- wp:post-featured-image /-->")).isEmpty();
        assertThat(on(dead, "<!-- wp:post-featured-image {\"useFirstImageFromPost\":true} /-->"))
                .isEmpty();
        // with an image in its content the first image is used
        PostSnapshot deadWithImage =
                fixtures.create(PostFixtures.post("Dead thumb image", "<p><img src=\"http://wp.test/c.jpg\"></p>"));
        fixtures.thumbnail(deadWithImage, 999999999);
        assertThat(on(deadWithImage, "<!-- wp:post-featured-image {\"useFirstImageFromPost\":true} /-->"))
                .isEqualTo(OPEN + "<img src=\"http://wp.test/c.jpg\" style=\"object-fit:cover;\"></figure>");
    }

    @Test
    void untitledAlt() throws Exception {
        PostSnapshot untitled = fixtures.create(PostFixtures.post("", "<p>Later.</p>"));
        fixtures.thumbnail(untitled, photo.post().id().value());
        long id = untitled.id().value();
        assertThat(on(untitled, "<!-- wp:post-featured-image {\"isLink\":true} /-->"))
                .isEqualTo(OPEN + "<a href=\"" + link(untitled) + "\" target=\"_self\" >"
                        + img(PLAIN, "Untitled post " + id, "object-fit:cover;", LAZY) + "</a></figure>");
    }

    @Test
    void linkAltFromTheTitle() throws Exception {
        // the title's tags are stripped after the title filters, script text kept; an empty title, "0" or white
        // space gives the untitled text, a title of tags only an empty alt
        assertThat(altFor("<script>x</script>y")).isEqualTo("xy");
        assertThat(altFor("<b></b>")).isEmpty();
        assertThat(altFor("<img src=x onerror=y>")).isEmpty();
        assertThat(altFor("a & b <i>c</i> \"q\" 's'")).isEqualTo("a &#038; b c &#8220;q&#8221; &#8216;s&#8217;");
        assertThat(altFor("a<b")).isEqualTo("a");
        assertThat(altFor("  lead  ")).isEqualTo("lead");
        assertThat(altFor("0")).startsWith("Untitled post ");
        assertThat(altFor(" ")).startsWith("Untitled post ");
    }

    @Test
    void linkTargetRelAndIsLink() {
        String linked = img(PLAIN, TITLE_ALT, "object-fit:cover;", LAZY);
        // an empty target is written empty; an empty or "0" rel leaves the space before >
        assertThat(on(main, "<!-- wp:post-featured-image {\"isLink\":true,\"linkTarget\":\"\",\"rel\":\"\"} /-->"))
                .isEqualTo(OPEN + "<a href=\"" + link(main) + "\" target=\"\" >" + linked + "</a></figure>");
        assertThat(on(main, "<!-- wp:post-featured-image {\"isLink\":true,\"rel\":\"0\"} /-->"))
                .isEqualTo(OPEN + "<a href=\"" + link(main) + "\" target=\"_self\" >" + linked + "</a></figure>");
        assertThat(on(main, "<!-- wp:post-featured-image {\"isLink\":\"0\"} /-->"))
                .isEqualTo(figure(img(PLAIN, ALT, "object-fit:cover;", LAZY)));
        assertThat(on(main, "<!-- wp:post-featured-image {\"isLink\":1} /-->"))
                .isEqualTo(OPEN + "<a href=\"" + link(main) + "\" target=\"_self\" >" + linked + "</a></figure>");
        // a size slug of "" is written as given, and shows the full image
        assertThat(on(main, "<!-- wp:post-featured-image {\"sizeSlug\":\"\"} /-->"))
                .isEqualTo(figure(img("attachment- size- wp-post-image", ALT, "object-fit:cover;", LAZY)));
    }

    @Test
    void protectedShowsTheImage() throws Exception {
        PostSnapshot locked =
                fixtures.create(PostFixtures.post("Locked", "<p>Hidden.</p>").password("secret"));
        fixtures.thumbnail(locked, photo.post().id().value());
        assertThat(on(locked, "<!-- wp:post-featured-image {\"isLink\":true} /-->"))
                .isEqualTo(OPEN + "<a href=\"" + link(locked) + "\" target=\"_self\" >"
                        + img(PLAIN, "Protected: Locked", "object-fit:cover;", LAZY) + "</a></figure>");
    }

    @Test
    void firstImageOfAProtectedPostNeedsThePassword() throws Exception {
        PostSnapshot secret = fixtures.create(PostFixtures.post(
                        "Secret image",
                        "<!-- wp:image -->\n<figure class=\"wp-block-image\"><img src=\"http://wp.test/secret.jpg\"/>"
                                + "</figure>\n<!-- /wp:image -->")
                .password("secret"));
        String markup = "<!-- wp:post-featured-image {\"useFirstImageFromPost\":true} /-->";
        // WordPress shows the first image of the protected content to anyone
        assertThat(visit(secret, 0, markup)).isEmpty();
        assertThat(visit(secret, secret.id().value(), markup))
                .isEqualTo(OPEN + "<img src=\"http://wp.test/secret.jpg\" style=\"object-fit:cover;\"></figure>");
    }

    @Test
    void attachmentStatusAndParentAreNotChecked() throws Exception {
        // WordPress shows a featured image whatever its attachment's status or parent: the post chose it
        PostSnapshot hidden =
                fixtures.create(PostFixtures.post("Hidden", "<p>x</p>").status("private"));
        MediaSnapshot attached = fixtures.image(PostFixtures.MAIN, "attached.jpg", 640, 480, "");
        assertThat(Jdbc.update(
                        dataSource,
                        "update qw_post set parent_id = ?, status = 'private' where id = ?",
                        hidden.id().value(),
                        attached.post().id().value()))
                .isEqualTo(1);
        PostSnapshot post = fixtures.create(PostFixtures.post("Shows it", "<p>x</p>"));
        fixtures.thumbnail(post, attached.post().id().value());
        String shown = OPEN + "<img width=\"640\" height=\"480\" src=\"" + attached.url() + "\" class=\"" + PLAIN
                + "\" alt=\"\" style=\"object-fit:cover;\" decoding=\"async\" loading=\"lazy\" /></figure>";
        assertThat(on(post, "<!-- wp:post-featured-image /-->")).isEqualTo(shown);
        assertThat(Jdbc.update(
                        dataSource,
                        "update qw_post set status = 'trash' where id = ?",
                        attached.post().id().value()))
                .isEqualTo(1);
        assertThat(on(post, "<!-- wp:post-featured-image /-->")).isEqualTo(shown);
    }

    @Test
    void contextIdsThatNameNoPost() throws Exception {
        PostSnapshot draft =
                fixtures.create(PostFixtures.post("Draft", "<p>x</p>").status("draft"));
        fixtures.thumbnail(draft, photo.post().id().value());
        long id = main.id().value();
        // WordPress reads " <id>" and <id>.7 as the post; "<id>abc" and -<id> name none
        loop.items = List.of(
                item(main.id().value()),
                text(" " + id),
                number(id + 0.7),
                text(id + "abc"),
                item(-id),
                text("0"),
                item(draft.id().value()),
                item(999999999));
        assertThat(
                        on(
                                main,
                                "<!-- wp:qw-test/notes-loop --><!-- wp:post-featured-image /--><!-- /wp:qw-test/notes-loop -->"))
                .isEqualTo(
                        "<li>" + figure(img(PLAIN, ALT, "object-fit:cover;", HIGH)) + "</li>" + "<li></li>".repeat(7));
        // no postId in the context at all
        assertThat(CoreRenders.inRequest(scope -> render("<!-- wp:post-featured-image /-->", OptionalLong.empty()))
                        .html())
                .isEmpty();
    }

    @Test
    void loopCountsTheImagesWithTheOtherMedia() {
        loop.items = List.of(item(main.id().value()));
        String four = "<!-- wp:post-featured-image /-->".repeat(4);
        String eager = figure(img(PLAIN, ALT, "object-fit:cover;", ""));
        // the first gets the priority, the next two are eager, the fourth is lazy
        assertThat(on(main, "<!-- wp:qw-test/notes-loop -->" + four + "<!-- /wp:qw-test/notes-loop -->"))
                .isEqualTo("<li>" + figure(img(PLAIN, ALT, "object-fit:cover;", HIGH)) + eager + eager
                        + figure(img(PLAIN, ALT, "object-fit:cover;", LAZY)) + "</li>");
    }

    /** The alternative text of the linked image of a new post whose stored title is {@code title}. */
    private String altFor(String title) throws Exception {
        PostSnapshot post = fixtures.create(PostFixtures.post("Title", "<p>x</p>"));
        assertThat(Jdbc.update(
                        dataSource,
                        "update qw_post set title = ? where id = ?",
                        title,
                        post.id().value()))
                .isEqualTo(1);
        fixtures.thumbnail(post, photo.post().id().value());
        String html = on(post, "<!-- wp:post-featured-image {\"isLink\":true} /-->");
        int start = html.indexOf(" alt=\"") + " alt=\"".length();
        return html.substring(start, html.indexOf('"', start));
    }

    /**
     * A post whose stored content is {@code content} as it is, written past the save filters (which keep only the
     * attributes kses allows), as content saved by a user with {@code unfiltered_html} or imported holds it.
     */
    private PostSnapshot raw(String title, String content) throws Exception {
        PostSnapshot post = fixtures.create(PostFixtures.post(title, "<p>x</p>"));
        assertThat(Jdbc.update(
                        dataSource,
                        "update qw_post set content = ? where id = ?",
                        content,
                        post.id().value()))
                .isEqualTo(1);
        return post;
    }

    /** The overlay span of the main post's image for {@code attributes}; {@code ""} without one. */
    private String overlayOf(String attributes) {
        String html = on(main, "<!-- wp:post-featured-image " + attributes + " /-->");
        int start = html.indexOf("<span");
        return start < 0 ? "" : html.substring(start, html.indexOf("</span>") + "</span>".length());
    }

    static String overlay(String classes, String style) {
        return "<span class=\"wp-block-post-featured-image__overlay " + classes + "\" style=\"" + style
                + "\" aria-hidden=\"true\"></span>";
    }

    private String img(String classes, String alt, String style, String loading) {
        return img(photo, classes, alt, style, loading);
    }

    /** WordPress's thumbnail tag for {@code image} (2000 by 1500), as {@code wp_get_attachment_image} writes it. */
    static String img(MediaSnapshot image, String classes, String alt, String style, String loading) {
        return "<img width=\"2000\" height=\"1500\" src=\"" + image.url() + "\" class=\"" + classes + "\" alt=\"" + alt
                + "\"" + (style == null ? "" : " style=\"" + style + "\"") + " decoding=\"async\"" + loading + " />";
    }

    static String figure(String inner) {
        return OPEN + inner + "</figure>";
    }

    private String link(PostSnapshot post) {
        return CoreRenders.inRequest(scope -> links.post(post)).html();
    }

    /** {@code markup} on {@code post}'s own page: the post is the main query's, the global post and the context's. */
    private String on(PostSnapshot post, String markup) {
        return CoreRenders.inRequest(scope -> {
                    queries.set(TestMainQueries.singular(post));
                    return scope.withPost(
                            Optional.of(post.renderPost()),
                            () -> render(markup, OptionalLong.of(post.id().value())));
                })
                .html();
    }

    /** {@code markup} on {@code post}'s own page for a visitor whose cookie gives the password of {@code given}. */
    private String visit(PostSnapshot post, long given, String markup) {
        return CoreRenders.inRequest(scope -> {
                    queries.set(TestMainQueries.singular(post));
                    return pipeline.doBlocks(
                            markup,
                            new ProtectedPostBlocksDbTest.Visit(post.site(), Optional.of(post.renderPost()), given));
                })
                .html();
    }

    private String render(String markup, OptionalLong postId) {
        StringBuilder out = new StringBuilder();
        for (Block block : WpBlocks.parse(markup)) {
            out.append(rendering.render(block, postId));
        }
        return out.toString();
    }

    private static ObjectNode item(long postId) {
        ObjectNode item = JSON.objectNode();
        item.put("postId", postId);
        item.put("postType", "post");
        return item;
    }

    private static ObjectNode text(String postId) {
        ObjectNode item = JSON.objectNode();
        item.put("postId", postId);
        item.put("postType", "post");
        return item;
    }

    private static ObjectNode number(double postId) {
        ObjectNode item = JSON.objectNode();
        item.put("postId", postId);
        item.put("postType", "post");
        return item;
    }
}
