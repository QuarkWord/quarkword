package org.quarkword.coreblocks.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.IntNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.node.TextNode;
import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Alternative;
import jakarta.inject.Inject;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.OptionalLong;
import java.util.Set;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.blocks.BlockRendering;
import org.quarkword.blocksrender.BlocksRenderConfig;
import org.quarkword.blocksrender.MainQuery;
import org.quarkword.blocksrender.Queried;
import org.quarkword.blocksrender.RenderMedia;
import org.quarkword.blocksrender.ThemeSupports;
import org.quarkword.blocksrender.runtime.ConfiguredThemeSupports;
import org.quarkword.core.PostId;
import org.quarkword.core.SiteId;
import org.quarkword.coreblocks.deployment.CoreRenders.Rendered;
import org.quarkword.lib.wpblocks.Block;
import org.quarkword.lib.wpblocks.WpBlocks;
import org.quarkword.media.Media;
import org.quarkword.media.MediaSnapshot;
import org.quarkword.media.Upload;
import org.quarkword.persistence.Options;
import org.quarkword.persistence.SiteScope;
import org.quarkword.posts.LinkBuilder;
import org.quarkword.posts.PostSnapshot;
import org.quarkword.security.SystemIdentity;
import org.quarkword.testing.wprestparity.MediaFixtures;

/**
 * {@code core/site-logo} on both databases, with the markup WordPress 7.1.3 writes for the same option, attachment,
 * attributes and request. In an expected value {@code {H}} is the test site's home address (WordPress's
 * {@code http://example.org}) and {@code {F}} the logo file's address without its extension; a logo "with sizes" is a
 * JPEG with its generated thumbnail (150 by 150) and medium file, as WordPress stores them.
 */
class SiteLogoDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = CoreBlocksApp.with(
            SiteLogoDbTest.class,
            CoreRenders.class,
            TestMainQueries.class,
            PostFixtures.class,
            PostFixtures.Provisioner.class,
            Jdbc.class,
            UnlinkTheme.class,
            FootnotesDbTest.LoopType.class,
            FootnotesDbTest.Loop.class,
            FootnotesDbTest.LoopRenderer.class);

    private static final JsonNodeFactory JSON = JsonNodeFactory.instance;

    /** The link around the logo, without {@code aria-current}. */
    static final String LINK = "<a href=\"{H}/\" class=\"custom-logo-link\" rel=\"home\">";

    /** The link around the logo on the home page. */
    static final String CURRENT_LINK =
            "<a href=\"{H}/\" class=\"custom-logo-link\" rel=\"home\" aria-current=\"page\">";

    /** The srcset and sizes of a 400 by 200 logo with sizes, shown 400 pixels wide. */
    static final String SRCSET_400 =
            " srcset=\"{F}.jpg 400w, {F}-300x150.jpg 300w\" sizes=\"(max-width: 400px) 100vw," + " 400px\"";

    /**
     * The theme's {@code unlink-homepage-logo} argument of its {@code custom-logo} support, as a test sets it; every
     * other answer is the default theme's.
     */
    @Alternative
    @Priority(1)
    @ApplicationScoped
    public static class UnlinkTheme implements ThemeSupports {

        private volatile boolean unlink;

        private final ThemeSupports configured;

        @Inject
        public UnlinkTheme(BlocksRenderConfig config) {
            this.configured = new ConfiguredThemeSupports(config);
        }

        /** Sets the argument (through a method: the bean is reached through a proxy). */
        public void unlink(boolean value) {
            unlink = value;
        }

        @Override
        public boolean has(String feature) {
            return feature.equals("custom-logo") ? unlink : configured.has(feature);
        }

        @Override
        public boolean has(String feature, String argument) {
            if (feature.equals("custom-logo")) {
                return unlink && argument.equals("unlink-homepage-logo");
            }
            return configured.has(feature, argument);
        }

        @Override
        public OptionalInt contentWidth() {
            return configured.contentWidth();
        }

        @Override
        public String stylesheet() {
            return configured.stylesheet();
        }

        @Override
        public boolean blockTheme() {
            return configured.blockTheme();
        }
    }

    @Inject
    PostFixtures fixtures;

    @Inject
    TestMainQueries queries;

    @Inject
    BlockRendering rendering;

    @Inject
    LinkBuilder links;

    @Inject
    Options options;

    @Inject
    SiteScope sites;

    @Inject
    SystemIdentity system;

    @Inject
    Media media;

    @Inject
    RenderMedia renderMedia;

    @Inject
    UnlinkTheme theme;

    @Inject
    FootnotesDbTest.Loop loop;

    @Inject
    @DataSource("quarkword")
    AgroalDataSource dataSource;

    private final Set<String> remembered = new HashSet<>();

    private final List<Runnable> undo = new ArrayList<>();

    private final List<PostId> uploads = new ArrayList<>();

    /** The current logo's file address without its extension. */
    private String file = "";

    @AfterEach
    void cleanUp() throws Exception {
        theme.unlink(false);
        loop.items = List.of();
        for (int i = undo.size() - 1; i >= 0; i--) {
            undo.get(i).run();
        }
        undo.clear();
        remembered.clear();
        for (int i = uploads.size() - 1; i >= 0; i--) {
            PostId id = uploads.get(i);
            system.call(() -> media.delete(id));
        }
        uploads.clear();
        fixtures.cleanUp();
    }

    @Test
    void noLogoOrNotAnImage() throws Exception {
        option("blogname", "Test");
        noOption("site_logo");
        Rendered none = render("<!-- wp:site-logo /-->", home(0));
        assertThat(none.html()).isEmpty();
        assertThat(none.styles()).isEmpty();
        // a PDF is not an image
        MediaSnapshot pdf = upload("doc.pdf", MediaFixtures.pdf(), "application/pdf");
        option("site_logo", IntNode.valueOf((int) pdf.post().id().value()));
        Rendered document = render("<!-- wp:site-logo /-->", home(0));
        assertThat(document.html()).isEmpty();
        assertThat(document.styles()).isEmpty();
        // even with a preview file, for which the attachment's image source answers
        String preview = "{\"full\":{\"file\":\"doc-pdf.jpg\",\"width\":1088,\"height\":1408,"
                + "\"mime-type\":\"image/jpeg\",\"filesize\":10}}";
        assertThat(Jdbc.update(
                        dataSource,
                        "update qw_media set sizes = "
                                + (TestDb.kind().equals("postgresql") ? "cast(? as json)" : "?")
                                + " where post_id = ?",
                        preview,
                        pdf.post().id().value()))
                .isEqualTo(1);
        long pdfId = pdf.post().id().value();
        assertThat(CoreRenders.inRequest(scope -> Boolean.toString(renderMedia
                                .imageSrc(pdfId, new RenderMedia.Named("full"))
                                .isPresent()))
                        .html())
                .isEqualTo("true");
        assertThat(logo("<!-- wp:site-logo /-->", home(0))).isEmpty();
        // nor is a page
        PostSnapshot page = fixtures.create(PostFixtures.page("A page", "<p>x</p>"));
        option("site_logo", IntNode.valueOf((int) page.id().value()));
        assertThat(logo("<!-- wp:site-logo /-->", home(0))).isEmpty();
        // an image of another site names nothing here
        SiteId other = fixtures.site("Elsewhere");
        MediaSnapshot elsewhere = fixtures.image(other, "elsewhere.jpg", 400, 200, "");
        option("site_logo", IntNode.valueOf((int) elsewhere.post().id().value()));
        String everything = logo("<!-- wp:site-logo /-->", home(0));
        assertThat(everything).isEmpty();
    }

    /**
     * The theme's {@code custom_logo} theme mod, which WordPress reads when the {@code site_logo} option is
     * not set, is not stored before the theme engine, so without the option the block writes nothing, as WordPress
     * writes it with neither (php).
     */
    @Test
    void withoutTheSiteLogoOptionNoThemeModIsRead() throws Exception {
        noOption("site_logo");
        Rendered none = render("<!-- wp:site-logo /-->", home(0));
        assertThat(none.html()).isEmpty();
        assertThat(none.styles()).isEmpty();
    }

    @Test
    void defaultImage() throws Exception {
        option("blogname", "Test");
        logo(jpeg("logo.jpg", 400, 200, null, true));
        String image = "<img width=\"400\" height=\"200\" src=\"{F}.jpg\" class=\"custom-logo\" alt=\"Test\""
                + " decoding=\"async\"";
        // the front page: the home link is current, and the first large image takes the high priority
        Rendered front = render("<!-- wp:site-logo /-->", home(0));
        assertThat(normal(front.html()))
                .isEqualTo("<div class=\"is-default-size wp-block-site-logo\">" + CURRENT_LINK + image
                        + " fetchpriority=\"high\"" + SRCSET_400 + " /></a></div>");
        assertThat(front.styles()).containsExactly("wp-block-site-logo");
        // a second logo on the page does not
        assertThat(logo("<!-- wp:site-logo /--><!-- wp:site-logo /-->", home(0)))
                .isEqualTo("<div class=\"is-default-size wp-block-site-logo\">" + CURRENT_LINK + image
                        + " fetchpriority=\"high\"" + SRCSET_400 + " /></a></div>"
                        + "<div class=\"is-default-size wp-block-site-logo\">" + CURRENT_LINK + image + SRCSET_400
                        + " /></a></div>");
        // the second page of the front page is not current
        assertThat(logo("<!-- wp:site-logo /-->", home(2)))
                .isEqualTo("<div class=\"is-default-size wp-block-site-logo\">" + LINK + image
                        + " fetchpriority=\"high\"" + SRCSET_400 + " /></a></div>");
        // nor is a single post
        PostSnapshot post = fixtures.create(PostFixtures.post("A post", "<p>x</p>"));
        assertThat(logo("<!-- wp:site-logo /-->", Optional.of(TestMainQueries.singular(post))))
                .isEqualTo("<div class=\"is-default-size wp-block-site-logo\">" + LINK + image
                        + " fetchpriority=\"high\"" + SRCSET_400 + " /></a></div>");
    }

    @Test
    void widthRescales() throws Exception {
        option("blogname", "Test");
        logo(jpeg("logo.jpg", 400, 200, null, true));
        // 120 on 400 by 200: the height follows the ratio, the sizes the width; too small for the high priority
        assertThat(logo("<!-- wp:site-logo {\"width\":120} /-->", home(0)))
                .isEqualTo("<div class=\"wp-block-site-logo\">" + CURRENT_LINK + "<img width=\"120\" height=\"60\""
                        + " src=\"{F}.jpg\" class=\"custom-logo\" alt=\"Test\" decoding=\"async\" srcset=\"{F}.jpg"
                        + " 400w, {F}-300x150.jpg 300w\" sizes=\"(max-width: 120px) 100vw, 120px\" /></a></div>");
        // wider than the file, without a main query
        assertThat(logo("<!-- wp:site-logo {\"width\":1000} /-->", none()))
                .isEqualTo("<div class=\"wp-block-site-logo\">" + LINK + "<img width=\"1000\" height=\"500\""
                        + " src=\"{F}.jpg\" class=\"custom-logo\" alt=\"Test\" decoding=\"async\""
                        + " fetchpriority=\"high\" srcset=\"{F}.jpg 400w, {F}-300x150.jpg 300w\" sizes=\"(max-width:"
                        + " 1000px) 100vw, 1000px\" /></a></div>");
        // 3 gives a height of 1; 1 a height of 0, which is not written, and a srcset with the square thumbnail, in the
        // order the sizes are stored
        assertThat(logo("<!-- wp:site-logo {\"width\":3} /--><!-- wp:site-logo {\"width\":1} /-->", home(0)))
                .isEqualTo("<div class=\"wp-block-site-logo\">" + CURRENT_LINK + "<img width=\"3\" height=\"1\""
                        + " src=\"{F}.jpg\" class=\"custom-logo\" alt=\"Test\" decoding=\"async\" srcset=\"{F}.jpg"
                        + " 400w, {F}-300x150.jpg 300w\" sizes=\"(max-width: 3px) 100vw, 3px\" /></a></div>"
                        + "<div class=\"wp-block-site-logo\">" + CURRENT_LINK + "<img width=\"1\" src=\"{F}.jpg\""
                        + " class=\"custom-logo\" alt=\"Test\" decoding=\"async\" srcset=\"{F}.jpg 400w,"
                        + " {F}-300x150.jpg 300w, {F}-150x150.jpg 150w\" sizes=\"(max-width: 1px) 100vw, 1px\" />"
                        + "</a></div>");
        // files without sizes: the height is truncated, never rounded
        logo(jpeg("odd.jpg", 401, 199, null, false));
        assertThat(logo("<!-- wp:site-logo {\"width\":120,\"isLink\":false} /-->", none()))
                .isEqualTo("<div class=\"wp-block-site-logo\"><img width=\"120\" height=\"59\" src=\"{F}.jpg\""
                        + " class=\"custom-logo\" alt=\"Test\" decoding=\"async\" /></div>");
        logo(jpeg("tall.jpg", 199, 401, null, false));
        assertThat(logo("<!-- wp:site-logo {\"width\":120,\"isLink\":false} /-->", none()))
                .isEqualTo("<div class=\"wp-block-site-logo\"><img width=\"120\" height=\"241\" src=\"{F}.jpg\""
                        + " class=\"custom-logo\" alt=\"Test\" decoding=\"async\" /></div>");
        logo(jpeg("narrow.jpg", 7, 300, null, false));
        assertThat(logo("<!-- wp:site-logo {\"width\":100,\"isLink\":false} /-->", none()))
                .isEqualTo("<div class=\"wp-block-site-logo\"><img width=\"100\" height=\"4285\" src=\"{F}.jpg\""
                        + " class=\"custom-logo\" alt=\"Test\" decoding=\"async\" fetchpriority=\"high\" /></div>");
        // a file whose dimensions are unknown is not rescaled
        MediaSnapshot unknown = jpeg("unknown.jpg", 400, 200, null, false);
        assertThat(Jdbc.update(
                        dataSource,
                        "update qw_media set width = null, height = null where post_id = ?",
                        unknown.post().id().value()))
                .isEqualTo(1);
        logo(unknown);
        assertThat(logo(
                        "<!-- wp:site-logo {\"isLink\":false} /--><!-- wp:site-logo {\"width\":120,\"isLink\":false}"
                                + " /-->",
                        none()))
                .isEqualTo("<div class=\"is-default-size wp-block-site-logo\"><img src=\"{F}.jpg\""
                        + " class=\"custom-logo\" alt=\"Test\" decoding=\"async\" /></div><div"
                        + " class=\"wp-block-site-logo\"><img src=\"{F}.jpg\" class=\"custom-logo\" alt=\"Test\""
                        + " decoding=\"async\" /></div>");
        logo(jpeg("photo.jpg", 2000, 1500, null, false));
        assertThat(logo("<!-- wp:site-logo {\"width\":250,\"isLink\":false} /-->", none()))
                .isEqualTo("<div class=\"wp-block-site-logo\"><img width=\"250\" height=\"187\" src=\"{F}.jpg\""
                        + " class=\"custom-logo\" alt=\"Test\" decoding=\"async\" /></div>");
    }

    @Test
    void isLinkFalse() throws Exception {
        option("blogname", "Test");
        logo(jpeg("logo.jpg", 400, 200, null, false));
        String image = "<img width=\"400\" height=\"200\" src=\"{F}.jpg\" class=\"custom-logo\" alt=\"Test\""
                + " decoding=\"async\"";
        String plain = "<div class=\"is-default-size wp-block-site-logo\">" + image + " /></div>";
        String linked = "<div class=\"is-default-size wp-block-site-logo\">" + LINK + image + " /></a></div>";
        // false, 0 and "0" drop the link; "" and null fail the type and keep the default; "false" is a true text
        assertThat(logo(
                        "<!-- wp:site-logo {\"isLink\":false} /--><!-- wp:site-logo {\"isLink\":0} /--><!-- wp:site-logo"
                                + " {\"isLink\":\"0\"} /--><!-- wp:site-logo {\"isLink\":\"\"} /--><!-- wp:site-logo"
                                + " {\"isLink\":null} /--><!-- wp:site-logo {\"isLink\":\"false\"} /--><!-- wp:site-logo"
                                + " {\"isLink\":[]} /--><!-- wp:site-logo {\"isLink\":\"yes\"} /-->",
                        none()))
                .isEqualTo("<div class=\"is-default-size wp-block-site-logo\">" + image + " fetchpriority=\"high\" />"
                        + "</div>" + plain + plain + linked + linked + linked + linked + linked);
        // supports: the alignment and the custom class follow the size class; the anchor follows the class
        assertThat(logo(
                        "<!-- wp:site-logo {\"align\":\"left\",\"className\":\"x\"} /--><!-- wp:site-logo"
                                + " {\"width\":120,\"anchor\":\"lg\"} /-->",
                        none()))
                .isEqualTo("<div class=\"is-default-size alignleft x wp-block-site-logo\">" + LINK + image
                        + " fetchpriority=\"high\" /></a></div><div class=\"wp-block-site-logo\" id=\"lg\">" + LINK
                        + "<img width=\"120\" height=\"60\" src=\"{F}.jpg\" class=\"custom-logo\" alt=\"Test\""
                        + " decoding=\"async\" /></a></div>");
    }

    @Test
    void blankTarget() throws Exception {
        option("blogname", "Test");
        logo(jpeg("logo.jpg", 400, 200, "Logo \"alt\"", false));
        // on a single post: the label and the target come before the address
        PostSnapshot post = fixtures.create(PostFixtures.post("A post", "<p>x</p>"));
        assertThat(logo(
                        "<!-- wp:site-logo {\"width\":120,\"linkTarget\":\"_blank\"} /-->",
                        Optional.of(TestMainQueries.singular(post))))
                .isEqualTo("<div class=\"wp-block-site-logo\"><a aria-label=\"(Home link, opens in a new tab)\""
                        + " target=\"_blank\" href=\"{H}/\" class=\"custom-logo-link\" rel=\"home\"><img width=\"120\""
                        + " height=\"60\" src=\"{F}.jpg\" class=\"custom-logo\" alt=\"Logo &quot;alt&quot;\""
                        + " decoding=\"async\" /></a></div>");
        String image = "<img width=\"400\" height=\"200\" src=\"{F}.jpg\" class=\"custom-logo\""
                + " alt=\"Logo &quot;alt&quot;\" decoding=\"async\"";
        // on the front page, with aria-current
        assertThat(logo("<!-- wp:site-logo {\"linkTarget\":\"_blank\"} /-->", home(0)))
                .isEqualTo("<div class=\"is-default-size wp-block-site-logo\"><a aria-label=\"(Home link, opens in a"
                        + " new tab)\" target=\"_blank\" href=\"{H}/\" class=\"custom-logo-link\" rel=\"home\""
                        + " aria-current=\"page\">" + image + " fetchpriority=\"high\" /></a></div>");
        // only _blank itself, and only on a link
        String linked = "<div class=\"is-default-size wp-block-site-logo\">" + LINK + image + " /></a></div>";
        assertThat(logo(
                        "<!-- wp:site-logo {\"linkTarget\":\"_self\",\"width\":0} /--><!-- wp:site-logo"
                                + " {\"linkTarget\":\"\"} /--><!-- wp:site-logo {\"linkTarget\":\"_BLANK\"} /--><!--"
                                + " wp:site-logo {\"linkTarget\":\"_blank \"} /--><!-- wp:site-logo {\"linkTarget\":\"x\\\""
                                + " y\"} /--><!-- wp:site-logo {\"linkTarget\":\"_blank\\u0000\"} /--><!-- wp:site-logo"
                                + " {\"linkTarget\":1} /--><!-- wp:site-logo {\"linkTarget\":\"_blank\",\"isLink\":false}"
                                + " /-->",
                        none()))
                .isEqualTo("<div class=\"is-default-size wp-block-site-logo\">" + LINK + image
                        + " fetchpriority=\"high\" /></a></div>" + linked + linked + linked + linked + linked + linked
                        + "<div class=\"is-default-size wp-block-site-logo\">" + image + " /></div>");
    }

    @Test
    void altText() throws Exception {
        String image = "<div class=\"is-default-size wp-block-site-logo\">" + LINK
                + "<img width=\"400\" height=\"200\" src=\"{F}.jpg\" class=\"custom-logo\" alt=\"%s\""
                + " decoding=\"async\" fetchpriority=\"high\" /></a></div>";
        // the site name as the site shows it: escaped once, texturized
        option("blogname", "A & B <b>\"bold\"</b> -- it's (c) ...");
        logo(jpeg("logo.jpg", 400, 200, null, false));
        assertThat(logo("<!-- wp:site-logo /-->", none()))
                .isEqualTo(
                        image.formatted("A &amp; B &lt;b&gt;&quot;bold&quot;&lt;/b&gt; &#8212; it&#039;s (c) &#8230;"));
        // a name written straight into the database
        rawOption("blogname", "X <script>a</script> &amp; \"Y\"");
        assertThat(logo("<!-- wp:site-logo /-->", none()))
                .isEqualTo(image.formatted("X &lt;script&gt;a&lt;/script&gt; &amp; &#8220;Y&#8221;"));
        // no site name
        option("blogname", "");
        assertThat(logo("<!-- wp:site-logo /-->", none())).isEqualTo(image.formatted(""));
        option("blogname", "Test");
        // a stored text of "0" counts as none; one of white space is kept, then trimmed to nothing
        logo(jpeg("zero.jpg", 400, 200, "0", false));
        assertThat(logo("<!-- wp:site-logo /-->", none())).isEqualTo(image.formatted("Test"));
        // (written straight into the database: the upload trims it, as WordPress's media writes do)
        MediaSnapshot space = jpeg("space.jpg", 400, 200, null, false);
        assertThat(Jdbc.update(
                        dataSource,
                        "update qw_media set alt_text = ? where post_id = ?",
                        " ",
                        space.post().id().value()))
                .isEqualTo(1);
        logo(space);
        assertThat(logo("<!-- wp:site-logo /-->", none())).isEqualTo(image.formatted(""));
        // a stored text with tags (written straight into the database, as the upload strips them): stripped, trimmed
        // and escaped
        MediaSnapshot tags = jpeg("tags.jpg", 400, 200, null, false);
        assertThat(Jdbc.update(
                        dataSource,
                        "update qw_media set alt_text = ? where post_id = ?",
                        " <b>x</b> \"y\" & z ",
                        tags.post().id().value()))
                .isEqualTo(1);
        logo(tags);
        assertThat(logo("<!-- wp:site-logo /-->", none())).isEqualTo(image.formatted("x &quot;y&quot; &amp; z"));
    }

    @Test
    void unlinkedOnTheHomePage() throws Exception {
        option("blogname", "Test");
        theme.unlink(true);
        logo(jpeg("logo.jpg", 400, 200, null, false));
        String image = "<img width=\"400\" height=\"200\" src=\"{F}.jpg\" class=\"custom-logo\" alt=\"%s\""
                + " decoding=\"async\"";
        String span = "<span class=\"custom-logo-link\">";
        // the front page: a span, no alternative text, whatever isLink and linkTarget say
        assertThat(logo(
                        "<!-- wp:site-logo /--><!-- wp:site-logo {\"isLink\":false} /--><!-- wp:site-logo"
                                + " {\"linkTarget\":\"_blank\"} /-->",
                        home(0)))
                .isEqualTo("<div class=\"is-default-size wp-block-site-logo\">" + span + image.formatted("")
                        + " fetchpriority=\"high\" /></span></div><div class=\"is-default-size wp-block-site-logo\">"
                        + span + image.formatted("") + " /></span></div><div class=\"is-default-size"
                        + " wp-block-site-logo\">" + span + image.formatted("") + " /></span></div>");
        // a paged front page, a single post and the posts page keep the link
        String linked = "<div class=\"is-default-size wp-block-site-logo\">" + LINK + image.formatted("Test")
                + " fetchpriority=\"high\" /></a></div>";
        assertThat(logo("<!-- wp:site-logo /-->", home(2))).isEqualTo(linked);
        PostSnapshot post = fixtures.create(PostFixtures.post("A post", "<p>x</p>"));
        assertThat(logo("<!-- wp:site-logo /-->", Optional.of(TestMainQueries.singular(post))))
                .isEqualTo(linked);
        PostSnapshot front = fixtures.create(PostFixtures.page("Front", "<p>a</p>"));
        PostSnapshot blog = fixtures.create(PostFixtures.page("Blog", "<p>b</p>"));
        option("show_on_front", TextNode.valueOf("page"));
        option("page_on_front", IntNode.valueOf((int) front.id().value()));
        option("page_for_posts", IntNode.valueOf((int) blog.id().value()));
        assertThat(logo("<!-- wp:site-logo /-->", listing(Set.of("is_home"), 0, Optional.of(new Queried.Post(blog)))))
                .isEqualTo(linked);
        // the attachment's own text is dropped too
        logo(jpeg("meta.jpg", 400, 200, "Meta <b>alt</b>", false));
        assertThat(logo("<!-- wp:site-logo /-->", home(0)))
                .isEqualTo("<div class=\"is-default-size wp-block-site-logo\">" + span + image.formatted("")
                        + " fetchpriority=\"high\" /></span></div>");
    }

    @Test
    void lineFeedKeepsTheLink() throws Exception {
        String image = "<img width=\"400\" height=\"200\" src=\"{F}.jpg\" class=\"custom-logo\" alt=\"%s\""
                + " decoding=\"async\"";
        // a site name with a line feed, saved through the option writes, which keep it: isLink false keeps the link
        option("blogname", "A\nB");
        logo(jpeg("logo.jpg", 400, 200, null, false));
        assertThat(logo("<!-- wp:site-logo {\"isLink\":false} /-->", none()))
                .isEqualTo("<div class=\"is-default-size wp-block-site-logo\">" + LINK + image.formatted("A\nB")
                        + " fetchpriority=\"high\" /></a></div>");
        option("blogname", "Test");
        // the attachment's own text with a line feed: unlinked or linked, the link is written; without _blank's
        // attributes when isLink is false
        MediaSnapshot fed = jpeg("fed.jpg", 400, 200, null, false);
        altText(fed, "a\nb");
        logo(fed);
        String kept = "<div class=\"is-default-size wp-block-site-logo\">" + LINK + image.formatted("a\nb");
        assertThat(logo("<!-- wp:site-logo {\"isLink\":false} /--><!-- wp:site-logo /-->", none()))
                .isEqualTo(kept + " fetchpriority=\"high\" /></a></div>" + kept + " /></a></div>");
        assertThat(logo("<!-- wp:site-logo {\"isLink\":false,\"linkTarget\":\"_blank\"} /-->", none()))
                .isEqualTo(kept + " fetchpriority=\"high\" /></a></div>");
        // a carriage return and line feed keeps it too; a carriage return alone does not
        altText(fed, "a\r\nb");
        assertThat(logo("<!-- wp:site-logo {\"isLink\":false} /-->", none()))
                .isEqualTo("<div class=\"is-default-size wp-block-site-logo\">" + LINK + image.formatted("a\r\nb")
                        + " fetchpriority=\"high\" /></a></div>");
        altText(fed, "a\rb");
        assertThat(logo("<!-- wp:site-logo {\"isLink\":false} /-->", none()))
                .isEqualTo("<div class=\"is-default-size wp-block-site-logo\">" + image.formatted("a\rb")
                        + " fetchpriority=\"high\" /></div>");
        // unlinked on the home page, the span stays and the text is dropped
        theme.unlink(true);
        altText(fed, "a\nb");
        assertThat(logo("<!-- wp:site-logo {\"isLink\":false} /-->", home(0)))
                .isEqualTo("<div class=\"is-default-size wp-block-site-logo\"><span class=\"custom-logo-link\">"
                        + image.formatted("") + " fetchpriority=\"high\" /></span></div>");
    }

    @Test
    void privateOrTrashedAttachmentShows() throws Exception {
        // the logo is a site setting, not a post: its attachment's status is not checked
        option("blogname", "Test");
        MediaSnapshot image = jpeg("logo.jpg", 400, 200, null, false);
        logo(image);
        String shown = "<div class=\"is-default-size wp-block-site-logo\"><img width=\"400\" height=\"200\""
                + " src=\"{F}.jpg\" class=\"custom-logo\" alt=\"Test\" decoding=\"async\" fetchpriority=\"high\""
                + " /></div>";
        for (String status : List.of("private", "trash")) {
            assertThat(Jdbc.update(
                            dataSource,
                            "update qw_post set status = ? where id = ?",
                            status,
                            image.post().id().value()))
                    .isEqualTo(1);
            assertThat(logo("<!-- wp:site-logo {\"isLink\":false} /-->", none()))
                    .as(status)
                    .isEqualTo(shown);
        }
        assertThat(Jdbc.update(
                        dataSource,
                        "update qw_post set status = 'inherit' where id = ?",
                        image.post().id().value()))
                .isEqualTo(1);
    }

    @Test
    void deletedAttachment() throws Exception {
        option("blogname", "Test");
        MediaSnapshot image = jpeg("gone.jpg", 400, 200, null, false);
        logo(image);
        system.call(() -> media.delete(image.post().id()));
        uploads.remove(image.post().id());
        Rendered gone = render("<!-- wp:site-logo /-->", home(0));
        assertThat(gone.html()).isEmpty();
        assertThat(gone.styles()).isEmpty();
    }

    @Test
    void inTheLoop() throws Exception {
        option("blogname", "Test");
        logo(jpeg("logo.jpg", 400, 200, null, true));
        MediaSnapshot photo = fixtures.image(PostFixtures.MAIN, "feat.jpg", 2000, 1500, "F");
        PostSnapshot post = fixtures.create(PostFixtures.post("A post", "<p>x</p>"));
        fixtures.thumbnail(post, photo.post().id().value());
        loop.items = List.of(item(post.id().value()));
        String photoFile = normal(photo.url());
        String logo = "<div class=\"is-default-size wp-block-site-logo\">" + LINK
                + "<img width=\"400\" height=\"200\" src=\"{F}.jpg\" class=\"custom-logo\" alt=\"Test\""
                + " decoding=\"async\"%s" + SRCSET_400 + " /></a></div>";
        String featured = "<figure class=\"wp-block-post-featured-image\"><img width=\"2000\" height=\"1500\" src=\""
                + photoFile + "\" class=\"attachment-post-thumbnail size-post-thumbnail wp-post-image\" alt=\"F\""
                + " style=\"object-fit:cover;\" decoding=\"async\"%s /></figure>";
        Optional<MainQuery> single = Optional.of(TestMainQueries.singular(post));
        // the logo is in the viewport and takes the high priority; it is not counted, so the image after it is not
        // lazy either
        assertThat(logo(
                        "<!-- wp:qw-test/notes-loop --><!-- wp:site-logo /--><!-- wp:post-featured-image /--><!--"
                                + " /wp:qw-test/notes-loop -->",
                        single))
                .isEqualTo("<li>" + logo.formatted(" fetchpriority=\"high\"") + featured.formatted("") + "</li>");
        assertThat(logo(
                        "<!-- wp:qw-test/notes-loop --><!-- wp:post-featured-image /--><!-- wp:site-logo /--><!--"
                                + " /wp:qw-test/notes-loop -->",
                        single))
                .isEqualTo("<li>" + featured.formatted(" fetchpriority=\"high\"") + logo.formatted("") + "</li>");
    }

    // ---- rendering

    /** {@code markup}'s html under {@code query}, with the home and logo addresses written {@code {H}} and {@code {F}}. */
    private String logo(String markup, Optional<MainQuery> query) {
        return normal(render(markup, query).html());
    }

    private String normal(String html) {
        String out = file.isEmpty() ? html : html.replace(file, "{F}");
        return out.replace(homeAddress(), "{H}");
    }

    private Rendered render(String markup, Optional<MainQuery> query) {
        return CoreRenders.inRequest(scope -> {
            query.ifPresent(queries::set);
            StringBuilder out = new StringBuilder();
            for (Block block : WpBlocks.parse(markup)) {
                out.append(rendering.render(block, OptionalLong.empty()));
            }
            return out.toString();
        });
    }

    private String homeAddress() {
        return CoreRenders.inRequest(scope -> links.home()).html();
    }

    private static Optional<MainQuery> none() {
        return Optional.empty();
    }

    /** The latest posts' front page, on page {@code paged} (0 for the first). */
    private static Optional<MainQuery> home(int paged) {
        Set<String> conditionals =
                paged > 1 ? Set.of("is_home", "is_front_page", "is_paged") : Set.of("is_home", "is_front_page");
        return listing(conditionals, paged, Optional.empty());
    }

    private static Optional<MainQuery> listing(Set<String> conditionals, int paged, Optional<Queried> queried) {
        return Optional.of(new MainQuery(
                List.of(), 0, 0, paged, 0, conditionals, queried, Map.of(), Optional.empty(), "/", Map.of()));
    }

    private static ObjectNode item(long postId) {
        ObjectNode item = JSON.objectNode();
        item.put("postId", postId);
        item.put("postType", "post");
        return item;
    }

    // ---- media

    /** Makes {@code image} the site's logo, and its address the {@code {F}} of the expected values. */
    private void logo(MediaSnapshot image) throws Exception {
        option("site_logo", IntNode.valueOf((int) image.post().id().value()));
        String url = image.url();
        file = url.substring(0, url.lastIndexOf('.'));
    }

    /**
     * A JPEG of {@code width} by {@code height} uploaded on the main site as {@code name}, with the alternative text
     * {@code alt} when given, and its generated sizes when {@code sizes}; deleted after the test.
     */
    private MediaSnapshot jpeg(String name, int width, int height, String alt, boolean sizes) throws Exception {
        Path source = Files.createTempFile(Path.of("target"), "site-logo", ".jpg");
        try {
            ImageIO.write(new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB), "jpg", source.toFile());
            Upload.Builder builder =
                    Upload.builder(name, source).declaredType("image/jpeg").generateSubSizes(sizes);
            if (alt != null) {
                builder.altText(alt);
            }
            Upload upload = builder.build();
            MediaSnapshot image = system.call(() -> media.upload(upload));
            uploads.add(image.post().id());
            return image;
        } finally {
            Files.deleteIfExists(source);
        }
    }

    /** Stores {@code text} as {@code image}'s alternative text as it is (the upload trims it and strips tags). */
    private void altText(MediaSnapshot image, String text) {
        assertThat(Jdbc.update(
                        dataSource,
                        "update qw_media set alt_text = ? where post_id = ?",
                        text,
                        image.post().id().value()))
                .isEqualTo(1);
    }

    private MediaSnapshot upload(String name, byte[] content, String type) throws Exception {
        Path source = Files.createTempFile(Path.of("target"), "site-logo", name.substring(name.lastIndexOf('.')));
        try {
            Files.write(source, content);
            Upload upload = Upload.builder(name, source)
                    .declaredType(type)
                    .generateSubSizes(false)
                    .build();
            MediaSnapshot stored = system.call(() -> media.upload(upload));
            uploads.add(stored.post().id());
            return stored;
        } finally {
            Files.deleteIfExists(source);
        }
    }

    // ---- options

    private void option(String name, String value) throws Exception {
        option(name, TextNode.valueOf(value));
    }

    private void option(String name, JsonNode value) throws Exception {
        remember(name);
        sites.call(PostFixtures.MAIN, () -> system.call(() -> options.set(name, value)));
    }

    /** Removes the main site's option {@code name}. */
    private void noOption(String name) {
        remember(name);
        Jdbc.update(dataSource, "delete from qw_option where site_id = 1 and name = ?", name);
    }

    /** Stores {@code value} as the option's text as it is, without the save filters. */
    private void rawOption(String name, String value) {
        remember(name);
        Jdbc.update(dataSource, "delete from qw_option where site_id = 1 and name = ?", name);
        insertOption(name, TextNode.valueOf(value).toString());
    }

    /** Puts the main site's option {@code name} back as it was before the test, once the test ends. */
    private void remember(String name) {
        if (!remembered.add(name)) {
            return;
        }
        List<String> row =
                Jdbc.firstRow(dataSource, "select value from qw_option where site_id = 1 and name = ?", name);
        undo.add(() -> {
            Jdbc.update(dataSource, "delete from qw_option where site_id = 1 and name = ?", name);
            if (row != null && !row.isEmpty()) {
                insertOption(name, row.get(0));
            }
        });
    }

    private void insertOption(String name, String json) {
        String value = TestDb.kind().equals("postgresql") ? "cast(? as json)" : "?";
        Jdbc.update(
                dataSource,
                "insert into qw_option (site_id, name, value, autoload) values (1, ?, " + value + ", true)",
                name,
                json);
    }
}
