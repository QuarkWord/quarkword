package org.quarkword.coreblocks.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.BooleanNode;
import com.fasterxml.jackson.databind.node.DoubleNode;
import com.fasterxml.jackson.databind.node.IntNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.node.TextNode;
import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.hibernate.orm.PersistenceUnit;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import java.awt.image.BufferedImage;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import javax.imageio.ImageIO;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.blocks.BlockRendering;
import org.quarkword.blocksrender.BlockRenders;
import org.quarkword.blocksrender.ThemeSupports;
import org.quarkword.blocksrender.runtime.Pipeline;
import org.quarkword.core.PostId;
import org.quarkword.coreblocks.SocialServices;
import org.quarkword.coreblocks.deployment.CoreRenders.Rendered;
import org.quarkword.coreblocks.deployment.LoginoutRequests.Request;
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

/**
 * Stored site values and saved attributes of the site and structure blocks written to hurt a page: each comes out as
 * WordPress 7.1.3 writes it for the same value (its length and MD5 for the large ones), never as a new element or
 * attribute WordPress does not write, and each render runs within {@link Bounded}'s bound. A database test (the blocks
 * read stored options and posts) under the shared name the site and structure block tasks add to.
 */
class HostileSiteBlocksTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = CoreBlocksApp.with(
            HostileSiteBlocksTest.class,
            CoreRenders.class,
            Bounded.class,
            NavigationExpected.class,
            NavigationFiltersExpected.class,
            SearchExpected.class,
            SocialLinkExpected.class,
            PlaylistExpected.class,
            TestMainQueries.class,
            LoginoutRequests.class,
            SitePatterns.class,
            PostFixtures.class,
            PostFixtures.Provisioner.class,
            Jdbc.class);

    private static final int MEGABYTE = 1 << 20;

    @Inject
    BlockRendering rendering;

    @Inject
    Pipeline pipeline;

    @Inject
    BlockRenders renders;

    @Inject
    TestMainQueries queries;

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
    PostFixtures fixtures;

    @Inject
    ThemeSupports theme;

    @Inject
    SocialServices services;

    @Inject
    @DataSource("quarkword")
    AgroalDataSource dataSource;

    @Inject
    @PersistenceUnit("quarkword")
    SessionFactory sessions;

    private final List<Runnable> undo = new ArrayList<>();

    private final List<PostId> uploads = new ArrayList<>();

    @AfterEach
    void cleanUp() throws Exception {
        for (int i = undo.size() - 1; i >= 0; i--) {
            undo.get(i).run();
        }
        undo.clear();
        for (int i = uploads.size() - 1; i >= 0; i--) {
            PostId id = uploads.get(i);
            system.call(() -> media.delete(id));
        }
        uploads.clear();
        fixtures.cleanUp();
    }

    @Test
    void siteText() throws Exception {
        // a megabyte through the save filters: escaped once when stored, not again when printed
        option("blogname", "a<&\"".repeat(MEGABYTE / 4));
        option("blogdescription", "b<&\"".repeat(MEGABYTE / 4));
        assertDigest(
                render("megabyte title", MEGABYTE, "<!-- wp:site-title {\"isLink\":false} /-->"),
                4_194_341,
                "fcbe476cf9955afc7d1be9877b371910");
        assertDigest(
                render("megabyte tagline", MEGABYTE, "<!-- wp:site-tagline /-->"),
                4_194_341,
                "fed80e4c4485eaaeafd162a5c516093c");

        // a megabyte of markup written straight into the database: the title escapes it, the tagline prints it
        rawOption("blogname", "<i>".repeat(349_525));
        rawOption("blogdescription", "<i>".repeat(349_525));
        assertDigest(
                render("megabyte raw title", MEGABYTE, "<!-- wp:site-title {\"isLink\":false} /-->"),
                3_145_762,
                "c5b2f06af60ce41cb65749a2ad78c516");
        assertDigest(
                render("megabyte raw tagline", MEGABYTE, "<!-- wp:site-tagline /-->"),
                1_048_612,
                "1e8788da38d3867337cfec61fb5f25c9");

        // NULs through the save filters, then written straight into the database
        option("blogname", "a\u0000<b>\u0000");
        option("blogdescription", "t\u0000<i>");
        assertThat(render("NUL", 8, "<!-- wp:site-title {\"isLink\":false} /--><!-- wp:site-tagline /-->"))
                .isEqualTo("<h1 class=\"wp-block-site-title\">a\u0000&lt;b&gt;\u0000</h1>"
                        + "<p class=\"wp-block-site-tagline\">t\u0000&lt;i&gt;</p>");
        rawOption("blogname", "a\u0000<b>\u0000");
        rawOption("blogdescription", "t\u0000<i>");
        assertThat(render("raw NUL", 8, "<!-- wp:site-title {\"isLink\":false} /--><!-- wp:site-tagline /-->"))
                .isEqualTo("<h1 class=\"wp-block-site-title\">a\u0000&lt;b&gt;\u0000</h1>"
                        + "<p class=\"wp-block-site-tagline\">t\u0000<i></p>");
    }

    @Test
    void siteTextAttributes() throws Exception {
        option("blogname", "Test");
        option("blogdescription", "Tag");
        // PHP's int and float casts of a saved level; WordPress's own tag in the comment where the default replaces it
        String[][] levels = {
            {"\"3.7\"", "h3", "h3"},
            {"\"1e1\"", "h1", "p"}, // h10
            {"\" 7\"", "h1", "p"}, // h7
            {"\"7abc\"", "h1", "p"},
            {"-0", "p", "p"},
            {"9223372036854775807", "h1", "p"}, // h9223372036854775807
            {"9223372036854775808", "h1", "p"}, // h-9223372036854775808
            {"1e400", "h1", "p"}, // h0
            {"true", "h1", "p"},
            {"[1]", "h1", "p"},
            {"{\"a\":1}", "h1", "p"},
            {"\"1\\u0000\"", "h1", "p"},
        };
        StringBuilder markup = new StringBuilder();
        StringBuilder expected = new StringBuilder();
        for (String[] level : levels) {
            markup.append("<!-- wp:site-title {\"level\":")
                    .append(level[0])
                    .append(",\"isLink\":false} /--><!-- wp:site-tagline {\"level\":")
                    .append(level[0])
                    .append("} /-->");
            expected.append('<')
                    .append(level[1])
                    .append(" class=\"wp-block-site-title\">Test</")
                    .append(level[1])
                    .append("><")
                    .append(level[2])
                    .append(" class=\"wp-block-site-tagline\">Tag</")
                    .append(level[2])
                    .append('>');
        }
        assertThat(render("level casts", markup.length(), markup.toString())).isEqualTo(expected.toString());

        // NULs in the link target and the alignment are kept, as WordPress keeps them
        String nul = "<!-- wp:site-title {\"linkTarget\":\"_bl\\u0000ank\\\"x\",\"textAlign\":\"a\\u0000b\"} /-->";
        String address = CoreRenders.inRequest(scope -> links.home()).html();
        assertThat(render("NUL attributes", nul.length(), nul).replace(address, "http://example.org"))
                .isEqualTo("<h1 class=\"has-text-align-a\u0000b wp-block-site-title\"><a href=\"http://example.org\""
                        + " target=\"_bl\u0000ank&quot;x\" rel=\"home\">Test</a></h1>");

        // a level of "1" and a megabyte of spaces is 1; a megabyte of nines is infinite, and PHP's (int) makes it 0
        // (WordPress writes <h0>)
        String ones = "<!-- wp:site-title {\"isLink\":false,\"level\":\"1" + " ".repeat(MEGABYTE) + "\"} /-->";
        assertThat(render("level of spaces", ones.length(), ones))
                .isEqualTo("<h1 class=\"wp-block-site-title\">Test</h1>");
        String nines = "<!-- wp:site-title {\"isLink\":false,\"level\":\"" + "9".repeat(MEGABYTE)
                + "\"} /--><!-- wp:site-tagline {\"level\":\"" + "9".repeat(MEGABYTE) + "\"} /-->";
        assertThat(render("level of nines", nines.length(), nines))
                .isEqualTo("<h1 class=\"wp-block-site-title\">Test</h1><p class=\"wp-block-site-tagline\">Tag</p>");

        // a megabyte breaking out of the class and the link target
        String breaking = "x\\\" ".repeat(MEGABYTE / 4);
        String align = "<!-- wp:site-title {\"isLink\":false,\"textAlign\":\"" + breaking
                + "\"} /--><!-- wp:site-tagline {\"textAlign\":\"" + breaking + "\"} /-->";
        assertThat(render("alignment", align.length(), align))
                .isEqualTo("<h1 class=\"has-text-align-x&quot; x&quot; wp-block-site-title\">Test</h1>"
                        + "<p class=\"has-text-align-x&quot; x&quot; wp-block-site-tagline\">Tag</p>");
        String target = "<!-- wp:site-title {\"linkTarget\":\"" + breaking + "\"} /-->";
        assertDigest(
                render("link target", target.length(), target).replace(address, "http://example.org"),
                2_097_247,
                "31d6c96562e8f49c0f05d56b3a0a4143");
    }

    @Test
    void siteLogoWidth() throws Exception {
        option("blogname", "Test");
        MediaSnapshot plain = fixtures.image(PostFixtures.MAIN, "plain.jpg", 400, 200, "");
        String file = logo(plain);
        // PHP's int and float casts of a saved width, on a file without sizes, in one request: a width WordPress reads
        // as empty keeps the file's size and the size class; any other rescales, each written as absint leaves it
        String[][] widths = {
            {"\"3.7\"", "3", "1"},
            {"\"1e1\"", "10", "5"},
            {"\" 7\"", "7", "3"},
            {"\"7abc\"", null, " fetchpriority=\"high\""},
            {"-0", null, ""},
            {"0", null, ""},
            {"\"120\"", "120", "60"},
            {"120.9", "120", "60"},
            {"-120", "120", "60"},
            {"9223372036854775807", "9223372036854775807", "4611686018427387904"},
            {"9223372036854775808", "-9223372036854775808", "4611686018427387904"},
            {"1e400", "0", "0"},
            {"true", null, ""},
            {"[120]", null, ""},
            {"{\"a\":1}", null, ""},
            {"null", null, ""},
            {"0.5", "0", "0"},
            {"1e2", "100", "50"},
            {"\"0\"", null, ""},
            {"false", null, ""},
        };
        StringBuilder markup = new StringBuilder();
        StringBuilder expected = new StringBuilder();
        for (String[] width : widths) {
            markup.append("<!-- wp:site-logo {\"width\":").append(width[0]).append(",\"isLink\":false} /-->");
            expected.append(
                    width[1] == null
                            ? "<div class=\"is-default-size wp-block-site-logo\"><img width=\"400\" height=\"200\""
                                    + " src=\"{F}.jpg\" class=\"custom-logo\" alt=\"Test\" decoding=\"async\""
                                    + width[2]
                                    + " /></div>"
                            : "<div class=\"wp-block-site-logo\"><img" + dimensions(width[1], width[2])
                                    + " src=\"{F}.jpg\" class=\"custom-logo\" alt=\"Test\" decoding=\"async\" /></div>");
        }
        assertThat(render("width casts", markup.length(), markup.toString()).replace(file, "{F}"))
                .isEqualTo(expected.toString());
        // a megabyte of nines is infinite as a float: PHP's (int) makes the width and the height 0
        String nines = "<!-- wp:site-logo {\"width\":\"" + "9".repeat(MEGABYTE) + "\",\"isLink\":false} /-->";
        assertThat(render("width of nines", nines.length(), nines).replace(file, "{F}"))
                .isEqualTo("<div class=\"wp-block-site-logo\"><img src=\"{F}.jpg\" class=\"custom-logo\" alt=\"Test\""
                        + " decoding=\"async\" /></div>");

        // the same on a file with sizes: the srcset is written for a written width of at least 1, with the sizes of
        // that width
        file = logo(sized("sized.jpg", 400, 200));
        String srcset = " srcset=\"{F}.jpg 400w, {F}-300x150.jpg 300w\"";
        String[][] sizedWidths = {
            {"\"3.7\"", "3", "1", srcset, "3"},
            {"\"1e1\"", "10", "5", srcset, "10"},
            {"\" 7\"", "7", "3", srcset, "7"},
            {"-0", null, " fetchpriority=\"high\"", srcset, "400"},
            {"0", null, "", srcset, "400"},
            {"\"0.0\"", "0", "0", null, null},
            {"120.9", "120", "60", srcset, "120"},
            {"-120", "120", "60", srcset, "120"},
            {"9223372036854775807", "9223372036854775807", "4611686018427387904", srcset, "9223372036854775807"},
            {"9223372036854775808", "-9223372036854775808", "4611686018427387904", null, null},
            {"1e400", "0", "0", null, null},
            {"0.5", "0", "0", null, null},
            {"1e2", "100", "50", srcset, "100"},
            {"\"1e400\"", "0", "0", null, null},
            {"\"9223372036854775808\"", "9223372036854775807", "4611686018427387904", srcset, "9223372036854775807"},
            {"-9223372036854775808", "-9223372036854775808", "4611686018427387904", null, null},
            {"\"-0\"", "0", "0", null, null},
            {"1", "1", "0", " srcset=\"{F}.jpg 400w, {F}-300x150.jpg 300w, {F}-150x150.jpg 150w\"", "1"},
            {"\"7 \"", "7", "3", srcset, "7"},
        };
        markup = new StringBuilder();
        expected = new StringBuilder();
        for (String[] width : sizedWidths) {
            markup.append("<!-- wp:site-logo {\"width\":").append(width[0]).append(",\"isLink\":false} /-->");
            String sizes = width[3] == null
                    ? ""
                    : width[3] + " sizes=\"(max-width: " + width[4] + "px) 100vw, " + width[4] + "px\"";
            expected.append(
                    width[1] == null
                            ? "<div class=\"is-default-size wp-block-site-logo\"><img width=\"400\" height=\"200\""
                                    + " src=\"{F}.jpg\" class=\"custom-logo\" alt=\"Test\" decoding=\"async\""
                                    + width[2]
                                    + sizes + " /></div>"
                            : "<div class=\"wp-block-site-logo\"><img" + dimensions(width[1], width[2])
                                    + " src=\"{F}.jpg\" class=\"custom-logo\" alt=\"Test\" decoding=\"async\"" + sizes
                                    + " /></div>");
        }
        assertThat(render("width casts with sizes", markup.length(), markup.toString())
                        .replace(file, "{F}"))
                .isEqualTo(expected.toString());
        // the least 64-bit width as the request's first image: the loading attributes see the dimensions before
        // absint, whose product is positive, so it takes the high priority (a text below the range saturates to it)
        for (String width : List.of("-9223372036854775808", "\"-9223372036854775809\"")) {
            String first = "<!-- wp:site-logo {\"width\":" + width + ",\"isLink\":false} /-->";
            assertThat(render("least width " + width, first.length(), first).replace(file, "{F}"))
                    .as(width)
                    .isEqualTo("<div class=\"wp-block-site-logo\"><img width=\"-9223372036854775808\""
                            + " height=\"4611686018427387904\" src=\"{F}.jpg\" class=\"custom-logo\" alt=\"Test\""
                            + " decoding=\"async\" fetchpriority=\"high\" /></div>");
        }
    }

    @Test
    void siteLogoOption() throws Exception {
        option("blogname", "Test");
        MediaSnapshot plain = fixtures.image(PostFixtures.MAIN, "plain.jpg", 400, 200, "");
        String file = logo(plain);
        long id = plain.post().id().value();
        String shown = "<div class=\"is-default-size wp-block-site-logo\"><img width=\"400\" height=\"200\""
                + " src=\"{F}.jpg\" class=\"custom-logo\" alt=\"Test\" decoding=\"async\" fetchpriority=\"high\""
                + " /></div>";
        JsonNodeFactory json = JsonNodeFactory.instance;
        // an integer, a float or a numeric text (white space around it, a sign, a fraction, an exponent) whose
        // (int) is above 0 names the attachment
        List<JsonNode> naming = List.of(
                IntNode.valueOf((int) id),
                DoubleNode.valueOf(id),
                DoubleNode.valueOf(id + 0.9),
                TextNode.valueOf(id + ".9"),
                TextNode.valueOf(id + ".0"),
                TextNode.valueOf(" " + id),
                TextNode.valueOf(id + " "),
                TextNode.valueOf(" " + id + " "),
                TextNode.valueOf(id + "\n"),
                TextNode.valueOf("\t" + id),
                TextNode.valueOf("\u000b" + id),
                TextNode.valueOf("\f" + id),
                TextNode.valueOf("+" + id),
                TextNode.valueOf("0" + id),
                TextNode.valueOf(id + "e0"),
                TextNode.valueOf((id * 10) + "e-1"));
        for (JsonNode value : naming) {
            rawOption("site_logo", value);
            assertThat(render("site logo " + value, 8, "<!-- wp:site-logo {\"isLink\":false} /-->")
                            .replace(file, "{F}"))
                    .as("site_logo %s", value)
                    .isEqualTo(shown);
        }
        // anything else names nothing
        List<JsonNode> nothing = List.of(
                TextNode.valueOf(id + "abc"),
                IntNode.valueOf(-3),
                TextNode.valueOf("-" + id),
                json.arrayNode().add(id),
                json.objectNode().put("a", id),
                TextNode.valueOf("0x" + Long.toHexString(id)),
                TextNode.valueOf("." + id),
                TextNode.valueOf("\u00a0" + id),
                TextNode.valueOf(id + "\u0000x"),
                TextNode.valueOf(""),
                TextNode.valueOf("0"),
                IntNode.valueOf(0),
                DoubleNode.valueOf(0.4),
                BooleanNode.TRUE,
                BooleanNode.FALSE,
                TextNode.valueOf("9223372036854775808"),
                TextNode.valueOf("1e400"));
        for (JsonNode value : nothing) {
            rawOption("site_logo", value);
            assertThat(render("site logo " + value, 8, "<!-- wp:site-logo {\"isLink\":false} /-->"))
                    .as("site_logo %s", value)
                    .isEmpty();
        }
        // the id followed by a megabyte of letters
        rawOption("site_logo", TextNode.valueOf(id + "x".repeat(MEGABYTE)));
        assertThat(render("megabyte site logo", MEGABYTE, "<!-- wp:site-logo /-->"))
                .isEmpty();
    }

    @Test
    void loginoutRequest() throws Exception {
        // a megabyte address: url-encoded once; a megabyte of quotes: each slashed, then encoded as %5C%22
        String letters = "/?q=" + "a".repeat(MEGABYTE);
        String letter = loginout("megabyte address", letters.length(), Request.visitor(letters));
        assertThat(letter).hasSize(1_048_723);
        assertThat(letter)
                .startsWith("<div class=\"logged-out wp-block-loginout\"><a href=\"http://example.org/wp-login.php"
                        + "?redirect_to=http%3A%2F%2Fexample.org%2F%3Fq%3Daaaa")
                .endsWith("aaaa\">Log in</a></div>");
        String quotes = "/?q=" + "\\\"".repeat(MEGABYTE);
        String quoted = loginout("megabyte of quotes", quotes.length(), Request.visitor(quotes));
        assertThat(quoted).hasSize(6_291_603);
        assertThat(quoted)
                .startsWith("<div class=\"logged-out wp-block-loginout\"><a href=\"http://example.org/wp-login.php"
                        + "?redirect_to=http%3A%2F%2Fexample.org%2F%3Fq%3D%5C%22%5C%22")
                .endsWith("%5C%22%5C%22\">Log in</a></div>");
        // a NUL in the address, which WordPress's slashing writes \0
        assertThat(loginout("NUL address", 16, Request.visitor("/?x=a\\0b")))
                .isEqualTo("<div class=\"logged-out wp-block-loginout\"><a href=\"http://example.org/wp-login.php"
                        + "?redirect_to=http%3A%2F%2Fexample.org%2F%3Fx%3Da%5C0b\">Log in</a></div>");
    }

    @Test
    void loginoutAttributes() throws Exception {
        // what the attribute schema keeps (true, false, 0, 1 and the texts "true", "false", "0" and "1" in any
        // case), read as PHP's empty() reads it; anything else is dropped for the default
        String[][] casts = {
            {"\"3.7\"", "R", ""},
            {"\"1e1\"", "R", ""},
            {"\" 7\"", "R", ""},
            {"\"7abc\"", "R", ""},
            {"-0", "", ""},
            {"9223372036854775807", "R", ""},
            {"9223372036854775808", "R", ""},
            {"1e400", "R", ""},
            {"true", "R", "F"},
            {"false", "", ""},
            {"[1]", "R", ""},
            {"{\"a\":1}", "R", ""},
            {"\"0\"", "", ""},
            {"\"\"", "R", ""},
            {"0", "", ""},
            {"1", "R", "F"},
            {"null", "R", ""},
            {"\"true\"", "R", "F"},
            {"\"false\"", "R", "F"},
            {"\"1\"", "R", "F"},
            {"0.0", "R", ""},
            {"1.0", "R", ""},
            {"2", "R", ""},
            {"-1", "R", ""},
            {"\"1.0\"", "R", ""},
            {"\"TRUE\"", "R", "F"},
            {"\" 1\"", "R", ""},
        };
        String withRedirect = "<div class=\"logged-out wp-block-loginout\"><a href=\"http://example.org/wp-login.php"
                + "?redirect_to=http%3A%2F%2Fexample.org%2F\">Log in</a></div>";
        String bare =
                "<div class=\"logged-out wp-block-loginout\"><a href=\"http://example.org/wp-login.php\">Log in</a></div>";
        String form = "<div class=\"logged-out has-login-form wp-block-loginout\"><a href=\""
                + "http://example.org/wp-login.php\">Log in</a></div>";
        for (String[] cast : casts) {
            String redirect = "<!-- wp:loginout {\"redirectToCurrent\":" + cast[0] + "} /-->";
            assertThat(loginout("redirectToCurrent " + cast[0], redirect.length(), Request.visitor("/"), redirect))
                    .as("redirectToCurrent %s", cast[0])
                    .isEqualTo(cast[1].isEmpty() ? bare : withRedirect);
            String display =
                    "<!-- wp:loginout {\"displayLoginAsForm\":" + cast[0] + ",\"redirectToCurrent\":false} /-->";
            assertThat(loginout("displayLoginAsForm " + cast[0], display.length(), Request.visitor("/"), display))
                    .as("displayLoginAsForm %s", cast[0])
                    .isEqualTo(cast[2].isEmpty() ? bare : form);
        }
    }

    @Test
    void structureRefsAndSlugs() throws Exception {
        // a synced pattern's ref and a pattern's slug as saved values: a megabyte, a NUL after a real id or name, and
        // the casts the attribute schema drops or get_post reads as no post; each writes nothing, within the bound
        PostSnapshot seven =
                fixtures.syncedPattern("<!-- wp:paragraph --><p>seven</p><!-- /wp:paragraph -->", "publish", "");
        long n = seven.id().value();
        String megabyteRef = "<!-- wp:block {\"ref\":\"" + "7".repeat(MEGABYTE) + "\"} /-->[end]";
        assertThat(render("megabyte ref", megabyteRef.length(), megabyteRef)).isEqualTo("[end]");
        String megabyteSlug = "<!-- wp:pattern {\"slug\":\"" + "a".repeat(MEGABYTE) + "\"} /-->[end]";
        assertThat(render("megabyte slug", megabyteSlug.length(), megabyteSlug)).isEqualTo("[end]");
        String nulRef = "<!-- wp:block {\"ref\":\"" + n + "\\u0000\"} /-->[end]";
        assertThat(render("ref with a NUL", nulRef.length(), nulRef)).isEqualTo("[end]");
        String nulSlug = "<!-- wp:pattern {\"slug\":\"qw-test/greeting\\u0000\"} /-->[end]";
        assertThat(render("slug with a NUL", nulSlug.length(), nulSlug)).isEqualTo("[end]");
        for (String ref :
                new String[] {"\"" + n + "abc\"", "\"7abc\"", "-" + n, "-3", "1e400", "[" + n + "]", "{\"a\":" + n + "}"
                }) {
            String markup = "<!-- wp:block {\"ref\":" + ref + "} /-->[end]";
            assertThat(render("ref " + ref, markup.length(), markup))
                    .as("ref %s", ref)
                    .isEqualTo("[end]");
        }
    }

    @Test
    void templatePartAttributes() throws Exception {
        // a template part's slug, theme and tagName as saved values: a megabyte each, a NUL, a tag with an attribute,
        // and theme casts; within the bound, with WordPress's output
        fixtures.templatePart(
                theme.stylesheet(), "plain", null, "<!-- wp:paragraph --><p>p</p><!-- /wp:paragraph -->", "publish");
        String div = "<div class=\"wp-block-template-part\"><p class=\"wp-block-paragraph\">p</p></div>";
        // the first part rendered prepares the part query, which costs once per application, not per request
        assertThat(CoreRenders.doBlocksOnThisThread(rendering, "<!-- wp:template-part {\"slug\":\"plain\"} /-->"))
                .isEqualTo(div);
        String megabyteSlug = "<!-- wp:template-part {\"slug\":\"" + "a".repeat(MEGABYTE) + "\"} /-->[end]";
        assertThat(render("megabyte part slug", megabyteSlug.length(), megabyteSlug))
                .isEqualTo("[end]");
        String repeatedSlug = "<!-- wp:template-part {\"slug\":\"" + "plain".repeat(1 << 18) + "\"} /-->[end]";
        assertThat(render("repeated part slug", repeatedSlug.length(), repeatedSlug))
                .isEqualTo("[end]");
        String megabyteTheme =
                "<!-- wp:template-part {\"slug\":\"plain\",\"theme\":\"" + "a".repeat(MEGABYTE) + "\"} /-->[end]";
        assertThat(render("megabyte part theme", megabyteTheme.length(), megabyteTheme))
                .isEqualTo("[end]");
        // a megabyte tag name that tag_escape keeps is written, as WordPress writes it
        String megabyteTag =
                "<!-- wp:template-part {\"slug\":\"plain\",\"tagName\":\"" + "a".repeat(MEGABYTE) + "\"} /-->[end]";
        assertDigest(
                render("megabyte part tag", megabyteTag.length(), megabyteTag),
                2_097_228,
                "57dff9bb08c0fa95b405fdb5d099cc83");
        String[] attributes = {
            "\"slug\":\"pla\\u0000in\"",
            "\"slug\":\"plain\",\"tagName\":\"img src=x\"",
            "\"slug\":\"plain\",\"tagName\":\"div\\u0000\"",
            "\"slug\":\"plain\",\"tagName\":\"div onclick=x\"",
            "\"slug\":\"plain\",\"theme\":5",
            "\"slug\":\"plain\",\"theme\":[\"x\"]"
        };
        for (String given : attributes) {
            String markup = "<!-- wp:template-part {" + given + "} /-->[end]";
            assertThat(render("part " + given, markup.length(), markup))
                    .as("%s", given)
                    .isEqualTo(div + "[end]");
        }
        String nulTheme =
                "<!-- wp:template-part {\"slug\":\"plain\",\"theme\":\"" + theme.stylesheet() + "\\u0000\"} /-->[end]";
        assertThat(render("part theme with a NUL", nulTheme.length(), nulTheme)).isEqualTo("[end]");
    }

    @Test
    void navigationLinkValues() throws Exception {
        // a navigation link's saved values: a megabyte label and query, NULs, the hostile URLs and labels, and PHP's
        // casts of a post-type link's id; within the bound, with WordPress's output (length and MD5 when large)
        String label = navigationLink("\"" + "<b>x</b>".repeat(131_072) + "\"", "\"/x\"");
        assertDigest(
                render("megabyte link label", label.length(), label), 1_048_756, "9e08f93bb56c5e53d38332e9ea57980b");
        String percents = navigationLink("\"u\"", "\"https://example.com/?q=" + "%25".repeat(349_525) + "\"");
        assertDigest(
                render("megabyte link query", percents.length(), percents),
                1_048_777,
                "bcd48d93983974c1e4a631d968427eb9");
        String doubled = navigationLink("\"d\"", "\"https://example.com/?q=" + "%2520".repeat(209_715) + "\"");
        assertDigest(
                render("megabyte double-encoded link query", doubled.length(), doubled),
                629_347,
                "17230de7cb3ac8f25a51025213c5df14");

        String nul =
                "<!-- wp:navigation-link {\"label\":\"n\",\"url\":\"https://example.com/a\\u0000b?q=%2520\\u0000\","
                        + "\"title\":\"t\\u0000t\",\"rel\":\"r\\u0000r\",\"description\":\"d\\u0000d\"} /-->[end]";
        assertThat(render("link with NULs", nul.length(), nul))
                .isEqualTo(
                        LINK_LI + LINK_A + " href=\"https://example.com/ab?q=%20\" rel=\"r\u0000r\" title=\"t\u0000t\">"
                                + LINK_LABEL
                                + "n</span><span class=\"wp-block-navigation-item__description\">dd</span></a></li>"
                                + "[end]");

        String[][] hostile = {
            {"\"u\"", "\"javascript:alert(1)\"", "\"\""},
            {"\"u\"", "\"JaVaScRiPt:alert(1)\"", "\"\""},
            {"\"u\"", "\"data:text/html,<script>alert(1)</script>\"", "\"\""},
            {"\"u\"", "\"vbscript:msgbox(1)\"", "\"\""},
            {
                "\"u\"",
                "\"https://example.com/?q=%2522%253E%253Cscript%253E\"",
                "\"https://example.com/?q=%22%3E%3Cscript%3E\""
            },
            {"\"u\"", "\"\\\"><script>alert(1)</script>\"", "\"http://scriptalert(1)/script\""},
            // a scheme the decoding reveals is refused by esc_url, which runs after it
            {"\"u\"", "\"%6Aavascript:alert(1)?q=%2541\"", "\"\""},
            {"\"u\"", "\"javascript%3Aalert(1)?q=%2541\"", "\"\""},
        };
        for (String[] c : hostile) {
            String markup = navigationLink(c[0], c[1]);
            assertThat(render("link url " + c[1], markup.length(), markup))
                    .as("%s", c[1])
                    .isEqualTo(LINK_LI + LINK_A + " href=" + c[2] + ">" + LINK_LABEL + "u</span></a></li>");
        }
        String image = navigationLink("\"<img src=x onerror=y>\"", "\"/i\"");
        assertThat(render("link label image", image.length(), image))
                .isEqualTo(LINK_LI + LINK_A + " href=\"/i\">" + LINK_LABEL + "<img src=\"x\"></span></a></li>");
        String script = "<!-- wp:navigation-link {\"label\":\"\\\"><script>alert(1)</script>\",\"title\":\"\\\"><x\","
                + "\"rel\":\"\\\"><y\",\"description\":\"<svg onload=z>\",\"url\":\"/h\"} /-->";
        assertThat(render("link label script", script.length(), script))
                .isEqualTo(
                        LINK_LI + LINK_A + " href=\"/h\" rel=\"&quot;&gt;&lt;y\" title=\"&quot;&gt;&lt;x\">"
                                + LINK_LABEL
                                + "\"&gt;alert(1)</span><span class=\"wp-block-navigation-item__description\"></span></a></li>");

        // a post-type link's id as PHP reads it: P a published page, D a draft page; ids the schema drops render
        long p = fixtures.create(PostFixtures.page("Published", "")).id().value();
        long d = fixtures.create(PostFixtures.page("Draft", "").status("draft"))
                .id()
                .value();
        String[] ids = {
            "\"" + p + ".7\"",
            "\" " + p + "\"",
            "\"" + p + " \"",
            "\"" + p + "abc\"",
            "\"" + d + ".7\"",
            "\" " + d + "\"",
            "-0",
            "9223372036854775807",
            "9223372036854775808",
            "1e400",
            "true",
            "[" + d + "]",
            "{\"a\":" + d + "}",
            "\"" + d + "\\u0000\"",
            p + ".9",
            "\"" + p + "\"",
            "\"0x1A\"",
            "\"1_0\"",
            "\"+" + p + "\"",
            "\"" + p + ".0e0\""
        };
        StringBuilder markup = new StringBuilder();
        for (int i = 0; i < ids.length; i++) {
            markup.append('[')
                    .append(i)
                    .append(']')
                    .append("<!-- wp:navigation-link {\"label\":\"c")
                    .append(i)
                    .append("\",\"kind\":\"post-type\",\"id\":")
                    .append(ids[i])
                    .append(",\"url\":\"/")
                    .append(i)
                    .append("\"} /-->");
        }
        markup.append("[end]");
        StringBuilder expected = new StringBuilder();
        for (int i = 0; i < ids.length; i++) {
            expected.append('[').append(i).append(']');
            if (i < 4 || i >= 10) {
                expected.append(LINK_LI)
                        .append(LINK_A)
                        .append(" href=\"/")
                        .append(i)
                        .append("\">")
                        .append(LINK_LABEL)
                        .append('c')
                        .append(i)
                        .append("</span></a></li>");
            }
        }
        expected.append("[end]");
        assertThat(render("link id casts", markup.length(), markup.toString())).isEqualTo(expected.toString());
    }

    @Test
    void nestedNavigationLinksStayLinear() throws Exception {
        // links nested 40 deep, each holding the next and a leaf: the inner blocks render once per level, so the work
        // is linear, on a 512 KB thread (WordPress renders them twice per level, 2^40 renders, and never finishes).
        // Each level re-enters the pipeline, so the request's render depth lets 15 levels show their inner blocks;
        // the 16th link renders without a submenu, its inner blocks past the depth writing nothing. QuarkWord's own
        // output, pinned.
        String leaf = navigationLink("\"leaf\"", "\"/l\"");
        String chain = leaf;
        for (int i = 0; i < 40; i++) {
            chain = "<!-- wp:navigation-link {\"label\":\"n" + i + "\",\"url\":\"/n\"} -->" + chain + leaf
                    + "<!-- /wp:navigation-link -->";
        }
        String nested = chain;
        String html = Bounded.boundedOnStack(
                "nested links", nested.length(), 512 * 1024, () -> CoreRenders.doBlocksOnThisThread(rendering, nested));
        assertDigest(html, 6_678, "8fa44355d6f4631983e13fae9dd89587");
        assertThat(html.split("has-child", -1)).hasSize(16);
    }

    @Test
    void navigationSubmenuValues() throws Exception {
        // a megabyte label, alone and in the toggle's label of the hover and click modes, within the bound, with
        // WordPress's output (length and MD5)
        String label = "<!-- wp:navigation-submenu {\"label\":\"" + "<b>x</b>".repeat(131_072)
                + "\",\"url\":\"/x\"} --><!-- wp:navigation-link {\"label\":\"c\",\"url\":\"/c\"} /-->"
                + "<!-- /wp:navigation-submenu -->";
        assertDigest(
                render("megabyte submenu label", label.length(), label), 1_049_033, "b798f955c2783741c67217a203d50209");
        assertDigest(
                inContext("megabyte submenu label, hover", label, "{\"showSubmenuIcon\":true}"),
                1_180_466,
                "ca7a1ebd2071b4f33d46d1b2bc769203");
        assertDigest(
                inContext("megabyte submenu label, click", label, "{\"submenuVisibility\":\"click\"}"),
                1_180_456,
                "7c0e7183b0973cf4bc7697fecc375abc");
    }

    @Test
    void deeplyNestedSubmenusStayLinear() throws Exception {
        // submenus nested 40 deep, each holding the next and a leaf link, inside a navigation's context: the inner
        // blocks render once per level and the colour switch's look-ahead visits each block a bounded number of
        // times, so the work is linear, on a 512 KB thread (WordPress renders them twice per level, 2^40 renders,
        // and never finishes). Each level re-enters the pipeline, so the request's render depth lets 15 levels show
        // their inner blocks. QuarkWord's own output, pinned.
        String leaf = navigationLink("\"leaf\"", "\"/l\"");
        String chain = leaf;
        for (int i = 0; i < 40; i++) {
            chain = "<!-- wp:navigation-submenu {\"label\":\"s" + i + "\",\"url\":\"/s\",\"textColor\":\"base\"} -->"
                    + chain + leaf + "<!-- /wp:navigation-submenu -->";
        }
        String nested = chain;
        String html = Bounded.boundedOnStack(
                "nested submenus",
                nested.length(),
                512 * 1024,
                () -> CoreRenders.inRequestOnThisThread(scope -> contextHere(nested, "{\"showSubmenuIcon\":true}"))
                        .html());
        assertDigest(html, 13_540, "0a6382118c07048af499abe938605a27");
        assertThat(html.split("has-child", -1)).hasSize(16);
    }

    @Test
    void aWideTreeOfSyncedPatternsStopsAtTheRenderBudget() throws Exception {
        // twelve levels of synced patterns, each holding six references to the next, the last a paragraph: WordPress
        // renders all 6^12 (about 2.2 billion) paragraphs, until PHP's memory or time limit stops that one request
        // (php: five levels of four render all 1,024). The request's render budget (blocks-render D11) stops the
        // synced patterns here once the default quarkword.blocks-render.max-blocks block renders have run, so the
        // page keeps the paragraphs rendered before. The work grows with the budget, not with the markup: the bound
        // is taken for FANOUT_UNITS units, within WIDE_TREE_LIMIT.
        PostSnapshot next = fixtures.syncedPattern(SitePatterns.paragraph("x"), "publish", "");
        for (int level = 0; level < 12; level++) {
            next = fixtures.syncedPattern(
                    ("<!-- wp:block {\"ref\":" + next.id().value() + "} /-->").repeat(6), "publish", "");
        }
        String top = "<!-- wp:block {\"ref\":" + next.id().value() + "} /-->";
        String html = Bounded.bounded(
                "a wide tree of synced patterns",
                FANOUT_UNITS,
                WIDE_TREE_LIMIT,
                () -> CoreRenders.doBlocksOnThisThread(rendering, top));
        String paragraph = "<p class=\"wp-block-paragraph\">x</p>";
        int paragraphs = html.length() / paragraph.length();
        assertThat(html).isEqualTo(paragraph.repeat(paragraphs));
        assertThat(paragraphs).isBetween(10_000, 100_000);
    }

    /**
     * The bound's units for the synced pattern tree: its render allocates about 11 KB per block render (about 2.2 GB at
     * 200,000 block renders), so at the default budget of 100,000 about 1.1 GB, within 10,000,000 units (2 GB).
     */
    private static final long FANOUT_UNITS = 10_000_000;

    /**
     * The time bound of the synced pattern tree: it guards against a render that never stops (a budget that is not
     * counted), not a performance target. The default budget's 100,000 block renders take up to 14 seconds on a shared
     * CI runner, beyond the common 10 seconds, so the bound is 45 seconds.
     */
    private static final Duration WIDE_TREE_LIMIT = Duration.ofSeconds(45);

    @Test
    void twoThousandNestedSubmenuItemsAreWalkedOnASmallStack() throws Exception {
        // a navigation holding a submenu and an HTML block of 2,000 submenu items nested in one another: the nesting is
        // markup, not blocks, so it is within the render depth, and the directive walk decorates every item, toggle and
        // list in one forward pass on a 512 KB thread. QuarkWord's own output, counted.
        String item = "<li class=\"wp-block-navigation-item has-child wp-block-navigation-submenu\"><button"
                + " class=\"wp-block-navigation-submenu__toggle\">t</button><ul"
                + " class=\"wp-block-navigation__submenu-container wp-block-navigation-submenu\">";
        String nested = item.repeat(2_000) + "</ul></li>".repeat(2_000);
        String markup = "<!-- wp:navigation {\"overlayMenu\":\"never\"} --><!-- wp:navigation-submenu {\"label\":\"P\","
                + "\"url\":\"https://example.com/P\"} -->" + menuLink("c")
                + "<!-- /wp:navigation-submenu --><!-- wp:html -->"
                + "<ul>" + nested + "</ul><!-- /wp:html --><!-- /wp:navigation -->";
        String html = Bounded.boundedOnStack(
                "two thousand nested submenu items",
                markup.length(),
                512 * 1024,
                () -> CoreRenders.doBlocksOnThisThread(rendering, markup));
        assertThat(count(html, "data-wp-on--pointerenter=")).isEqualTo(2_001);
        assertThat(count(html, "data-wp-bind--aria-expanded=")).isEqualTo(2_001);
        assertThat(count(html, "data-wp-on--focus=")).isEqualTo(2_001);
    }

    @Test
    void pageListValues() throws Exception {
        // a title of 60,000 markup characters (about the most a title column holds) as a link, beside a hover
        // toggle labelled with it, and as a click toggle; WordPress's output (length and MD5)
        PostSnapshot big = fixtures.create(PostFixtures.page("x", 0, 0, "publish"));
        Jdbc.update(
                dataSource,
                "update qw_post set title = ? where id = ?",
                "a<b>&\"'".repeat(8_572).substring(0, 60_000),
                id(big));
        PostSnapshot kid = fixtures.create(PostFixtures.page("k", id(big), 0, "publish"));
        Map<String, PostSnapshot> pages = Map.of("big", big, "k", kid);
        String list = "<!-- wp:page-list /-->";
        // warm: the application parses the listing's query once, on its first use
        CoreRenders.doBlocksOnThisThread(rendering, list);
        assertDigest(
                placeholders(render("page list, a long title", 60_000, list), pages),
                94_627,
                "e7a34ec07ac436b811cde600f7f782d8");
        assertDigest(
                placeholders(inContext("page list, a long title, hover", list, "{\"showSubmenuIcon\":true}"), pages),
                249_405,
                "767eb8a04ffc544a7e42936c4c79dbd3");
        assertDigest(
                placeholders(
                        inContext(
                                "page list, a long title, click",
                                list,
                                "{\"showSubmenuIcon\":true,\"submenuVisibility\":\"click\"}"),
                        pages),
                249_372,
                "412096cf3b90b9a339d0a6c5710df9a7");
    }

    @Test
    void pageListParentCasts() throws Exception {
        // PHP's casts of parentPageID: what the integer schema refuses is the whole list; what it keeps names a
        // page as a PHP array key, and these name none (pages 7, 3 and 1 of WordPress's run have children)
        Map<String, PostSnapshot> pages = new LinkedHashMap<>();
        pages.put("top", fixtures.create(PostFixtures.page("Top", 0, 0, "publish")));
        for (String[] page : new String[][] {
            {"p7", "k7", "Seven", "Kid of seven"},
            {"p3", "k3", "Three", "Kid of three"},
            {"p1", "k1", "One", "Kid of one"}
        }) {
            PostSnapshot parent = fixtures.create(PostFixtures.page(page[2], 0, 0, "publish"));
            pages.put(page[0], parent);
            pages.put(page[1], fixtures.create(PostFixtures.page(page[3], id(parent), 0, "publish")));
        }
        assertThat(placeholders(render("parentPageID casts", 1_000, casts("page-list", "parentPageID", "")), pages))
                .isEqualTo(X_PARENT);
    }

    @Test
    void homeLinkAndOverlayCloseValues() throws Exception {
        // PHP's casts of the labels, the new tab flag and the mode (the schema keeps text only, and booleans for
        // the flag); NULs dropped by wp_kses_post; megabyte labels, descriptions and texts within the bound, with
        // WordPress's output (length and MD5)
        assertThat(placeholders(render("home-link labels", 1_000, casts("home-link", "label", "")), Map.of()))
                .isEqualTo(X_HOME_LABEL);
        assertThat(placeholders(render("home-link tabs", 1_000, casts("home-link", "opensInNewTab", "")), Map.of()))
                .isEqualTo(X_HOME_TAB);
        assertThat(placeholders(
                        render("home-link descriptions", 1_000, casts("home-link", "description", "")), Map.of()))
                .isEqualTo(X_HOME_DESC);
        assertThat(render("close modes", 1_000, casts("navigation-overlay-close", "displayMode", "")))
                .isEqualTo(X_CLOSE_MODE);
        assertThat(render("close texts", 1_000, casts("navigation-overlay-close", "text", "\"displayMode\":\"both\",")))
                .isEqualTo(X_CLOSE_TEXT);
        String megabyte = "a<b>&\"'".repeat(131_072);
        ObjectNode label = JsonNodeFactory.instance.objectNode();
        label.put("label", megabyte);
        label.put("description", megabyte);
        String home = "<!-- wp:home-link " + label + " /-->";
        assertDigest(
                placeholders(render("megabyte home-link", home.length(), home), Map.of()),
                2_883_807,
                "183571c9845434decc43d9280caa22da");
        ObjectNode text = JsonNodeFactory.instance.objectNode();
        text.put("displayMode", "both");
        text.put("text", megabyte);
        String close = "<!-- wp:navigation-overlay-close " + text + " /-->";
        assertDigest(
                render("megabyte close text", close.length(), close), 1_442_156, "606a61581b3df225b92716361a4c6cb9");
    }

    @Test
    void nulsInPageListHomeLinkAndOverlayClose() throws Exception {
        PostSnapshot page = fixtures.create(PostFixtures.page("a\u0000<i>b</i>\u0000", 0, 0, "publish"));
        PostSnapshot kid = fixtures.create(PostFixtures.page("nk", id(page), 0, "publish"));
        String markup = "[0]<!-- wp:home-link {\"label\":\"a\\u0000<b>b</b>\\u0000\",\"description\":\"\\u0000d\"} /-->"
                + "[1]<!-- wp:navigation-overlay-close {\"displayMode\":\"text\",\"text\":\"\\u0000t\\u0000\"} /-->"
                + "[2]<!-- wp:page-list /-->[end]";
        String html = render("NULs", 1_000, markup)
                + "[click]"
                + inContext(
                        "NULs, click",
                        "<!-- wp:page-list /-->",
                        "{\"showSubmenuIcon\":true,\"submenuVisibility\":\"click\"}");
        assertThat(placeholders(html, Map.of("n", page, "nk", kid))).isEqualTo(X_NUL);
    }

    @Test
    void navigationRefCasts() throws Exception {
        // ref and the legacy navigationMenuId as PHP reads them, against the published menu M, with the newest
        // published menu FB as the fallback: ref passes the attribute schema only as a number or a numeric text
        // (anything else is dropped, so the fallback), navigationMenuId is never checked; a numeric value names the
        // post of its (int), none for 0 or less (the navigation then has no blocks); a value PHP calls empty names the
        // global post: none without a main query, and on a post's page the post, whose content WordPress writes in
        // the navigation where QuarkWord writes nothing
        fixtures.navigation("", menuLink("FB"), "publish", Instant.parse("2026-01-01T00:00:00Z"));
        PostSnapshot menu = fixtures.navigation("", menuLink("M"), "publish", Instant.parse("2025-01-01T00:00:00Z"));
        PostSnapshot hello = fixtures.create(
                PostFixtures.post("Hello world!", "<!-- wp:paragraph --><p>Welcome</p>" + "<!-- /wp:paragraph -->"));
        long m = menu.id().value();
        Map<String, String> values = new LinkedHashMap<>();
        values.put("int", Long.toString(m));
        values.put("str", "\"" + m + "\"");
        values.put("frac", "\"" + m + ".7\"");
        values.put("float", m + ".9");
        values.put("sp", "\" " + m + "\"");
        values.put("tail", "\"" + m + "abc\"");
        values.put("neg0", "0");
        values.put("negz", "-0");
        values.put("max", "9223372036854775807");
        values.put("big", "\"9223372036854775808\"");
        values.put("true", "true");
        values.put("false", "false");
        values.put("null", "null");
        values.put("list", "[" + m + "]");
        values.put("obj", "{\"a\":" + m + "}");
        values.put("nul", "\"" + m + "\\u0000\"");
        values.put("empty", "\"\"");
        values.put("zero", "0");
        values.put("szero", "\"0\"");
        values.put("neg", "-3");
        values.put("exp", "\"" + m + "e0\"");
        values.put("expfrac", "\"" + m + "0e-1\"");
        values.put("hex", "\"0x1\"");
        values.put("plus", "\"+" + m + "\"");
        values.put("lead0", "\"0" + m + "\"");
        values.put("trail", "\"" + m + " \"");
        values.put("inf", "1e400");
        StringBuilder markup = new StringBuilder();
        for (String attribute : List.of("ref", "navigationMenuId")) {
            values.forEach((key, value) -> markup.append('[')
                    .append(attribute)
                    .append('-')
                    .append(key)
                    .append("]<!-- wp:navigation {\"overlayMenu\":\"never\",\"ariaLabel\":\"")
                    .append(attribute)
                    .append('-')
                    .append(key)
                    .append("\",\"")
                    .append(attribute)
                    .append("\":")
                    .append(value)
                    .append("} /-->"));
        }
        markup.append("[end]");
        // what WordPress shows for each value, in order: M, the fallback (F), no blocks (E), the global post (G)
        String refs = "MMMMMFEEEEFFFFFFFEEEMMFMMME";
        String menuIds = "MMMMMEEEEEEEEEEEEEEEMMEMMME";
        String refsOnAPost = "MMMMMFGGEEFFFFFFFGGEMMFMMME";
        String menuIdsOnAPost = "MMMMMEGGEEEGGEEEGGGEMMEMMME";
        // 54 short navigations whose reads do not grow with any saved value: no allocation bound (the megabyte menu
        // and the 5,000-link menu are the bounded cases)
        assertThat(CoreRenders.doBlocksOnThisThread(rendering, markup.toString()))
                .isEqualTo(casts(values, refs, menuIds));
        String onAPost = CoreRenders.inRequest(scope -> {
                    queries.set(TestMainQueries.singular(hello));
                    StringBuilder out = new StringBuilder();
                    for (Block block : WpBlocks.parse(markup.toString())) {
                        out.append(rendering.render(
                                block, java.util.OptionalLong.of(hello.id().value())));
                    }
                    return out.toString();
                })
                .html();
        assertThat(onAPost).isEqualTo(casts(values, refsOnAPost, menuIdsOnAPost));
    }

    @Test
    void megabyteMenu() throws Exception {
        // a menu of a megabyte paragraph and a link, through a navigation: as WordPress writes it
        String content = "<!-- wp:paragraph --><p>" + "abcdefghi ".repeat(104_858) + "</p><!-- /wp:paragraph -->"
                + menuLink("end");
        PostSnapshot menu = fixtures.navigation("", content, "publish", Instant.parse("2024-01-01T00:00:00Z"));
        String html = render(
                "megabyte menu",
                content.length(),
                "<!-- wp:navigation {\"ref\":" + menu.id().value() + ",\"overlayMenu\":\"never\"} /-->");
        assertDigest(html, 1_048_975, "bc4e5e1a465452972d87894c467ba504");
    }

    @Test
    void navigationMarkupValues() throws Exception {
        // customFontSize written as PHP writes it as text (a list or an object as "Array", where PHP warns, the
        // output still well-formed); a legacy isResponsive as PHP reads it; the non-attribute styles list as "Array";
        // a NUL dropped by the style sanitiser
        Map<String, String> values = new LinkedHashMap<>();
        values.put("f37", "\"3.7\"");
        values.put("e", "\"1e1\"");
        values.put("sp", "\" 7\"");
        values.put("tail", "\"7abc\"");
        values.put("neg0", "-0");
        values.put("max", "9223372036854775807");
        values.put("over", "9223372036854775808");
        values.put("inf", "1e400");
        values.put("true", "true");
        values.put("obj", "{\"a\":1}");
        values.put("nul", "\"7\\u0000\"");
        String link = menuLink("a");
        StringBuilder markup = new StringBuilder();
        for (Map.Entry<String, String> value : values.entrySet()) {
            markup.append("[cfs-")
                    .append(value.getKey())
                    .append("]<!-- wp:navigation {\"overlayMenu\":\"never\"," + "\"ariaLabel\":\"cfs-")
                    .append(value.getKey())
                    .append("\",\"customFontSize\":")
                    .append(value.getValue())
                    .append("} -->")
                    .append(link)
                    .append("<!-- /wp:navigation -->");
        }
        for (Map.Entry<String, String> value : values.entrySet()) {
            markup.append("[resp-")
                    .append(value.getKey())
                    .append("]<!-- wp:navigation {\"overlayMenu\":\"never\","
                            + "\"hasIcon\":false,\"ariaLabel\":\"resp-")
                    .append(value.getKey())
                    .append("\",\"isResponsive\":")
                    .append(value.getValue())
                    .append("} -->")
                    .append(link)
                    .append("<!-- /wp:navigation -->");
        }
        markup.append(
                        "[list]<!-- wp:navigation {\"overlayMenu\":\"never\",\"ariaLabel\":\"list\",\"customFontSize\":[1]}"
                                + " -->")
                .append(link)
                .append("<!-- /wp:navigation -->[styles]<!-- wp:navigation"
                        + " {\"overlayMenu\":\"never\",\"ariaLabel\":\"styles\",\"styles\":[\"a\"]} -->")
                .append(link)
                .append("<!-- /wp:navigation -->");
        // a list or an object textDecoration stops WordPress's page (its typographic filter); no class (D81)
        markup.append("[dec-list]<!-- wp:navigation {\"overlayMenu\":\"never\",\"ariaLabel\":\"dec-list\","
                        + "\"style\":{\"typography\":{\"textDecoration\":[\"u\"]}}} -->")
                .append(link)
                .append("<!-- /wp:navigation -->[dec-object]<!-- wp:navigation {\"overlayMenu\":\"never\","
                        + "\"ariaLabel\":\"dec-object\",\"style\":{\"typography\":"
                        + "{\"textDecoration\":{\"a\":\"u\"}}}} -->")
                .append(link)
                .append("<!-- /wp:navigation -->[end]");
        String[] sizes = {
            "3.7", "1e1", " 7", "7abc", "0", "9223372036854775807", "9.2233720368548E+18", "INF", "1", "Array", "7"
        };
        StringBuilder expected = new StringBuilder();
        int i = 0;
        for (String key : values.keySet()) {
            String style = "style=\"font-size: " + sizes[i++] + "px\" ";
            expected.append("[cfs-")
                    .append(key)
                    .append("]<nav ")
                    .append(style)
                    .append(NavigationExpected.PLAIN)
                    .append(" aria-label=\"cfs-")
                    .append(key)
                    .append("\"><ul ")
                    .append(style)
                    .append("class=\"wp-block-navigation__container wp-block-navigation\" aria-label=\"cfs-")
                    .append(key)
                    .append("\">")
                    .append(NavigationExpected.item("a"))
                    .append("</ul></nav>");
        }
        int modal = 1;
        for (String key : values.keySet()) {
            String label = "resp-" + key;
            expected.append('[').append(label).append(']');
            if (key.equals("neg0")) {
                expected.append(NavigationExpected.named(label, label, NavigationExpected.item("a")));
                continue;
            }
            expected.append(NavigationExpected.container(
                    NavigationExpected.RESPONSIVE_CLASS + " aria-label=\"" + label + "\"",
                    NavigationExpected.OPEN_TEXT,
                    "Menu",
                    "",
                    modal++,
                    NavigationExpected.CLOSE_TEXT,
                    NavigationExpected.ul("is-responsive ", label, "a"),
                    ""));
        }
        expected.append("[list]<nav style=\"font-size: Arraypx\" ")
                .append(NavigationExpected.PLAIN)
                .append(" aria-label=\"list\"><ul style=\"font-size: Arraypx\" class=\"wp-block-navigation__container"
                        + " wp-block-navigation\" aria-label=\"list\">")
                .append(NavigationExpected.item("a"))
                .append("</ul></nav>[styles]<nav style=\"Array\" ")
                .append(NavigationExpected.PLAIN)
                .append(" aria-label=\"styles\"><ul style=\"Array\" class=\"wp-block-navigation__container"
                        + " wp-block-navigation\" aria-label=\"styles\">")
                .append(NavigationExpected.item("a"))
                .append("</ul></nav>");
        for (String key : List.of("dec-list", "dec-object")) {
            expected.append('[')
                    .append(key)
                    .append(']')
                    .append(NavigationExpected.named(key, key, NavigationExpected.item("a")));
        }
        expected.append("[end]");
        assertThat(render("navigation markup values", markup.length(), markup.toString()))
                .isEqualTo(expected.toString());
    }

    @Test
    void megabyteNavigationLabel() throws Exception {
        // a label of about a megabyte, written attribute-escaped on the nav and its list, as WordPress writes it
        String label = "a<\\\"&'".repeat(209_715);
        String markup = "<!-- wp:navigation {\"overlayMenu\":\"never\",\"ariaLabel\":\"" + label + "\"} -->"
                + menuLink("x") + "<!-- /wp:navigation -->";
        String html = render("megabyte navigation label", markup.length(), markup);
        assertDigest(html, 9_227_845, "35017f1f70eb85c0528507c791f644a7");
    }

    @Test
    void searchValues() throws Exception {
        // PHP's casts of each attribute as the schema and the callback read them: a width cut to its integer, a
        // number too large saturating, infinity as 0; texts the schema drops; flags PHP calls true or false; a
        // position the form classes do not know; query entries of every scalar; a radius PHP calls numeric gets px
        assertThat(placeholders(render("search width casts", 2_000, SearchExpected.H_WIDTH_IN), Map.of()))
                .isEqualTo(SearchExpected.H_WIDTH_HTML);
        assertThat(placeholders(render("search label casts", 2_000, SearchExpected.H_LABEL_IN), Map.of()))
                .isEqualTo(SearchExpected.H_LABEL_HTML);
        assertThat(placeholders(render("search button text casts", 2_000, SearchExpected.H_BUTTON_IN), Map.of()))
                .isEqualTo(SearchExpected.H_BUTTON_HTML);
        assertThat(placeholders(render("search placeholder casts", 2_000, SearchExpected.H_PLACEHOLDER_IN), Map.of()))
                .isEqualTo(SearchExpected.H_PLACEHOLDER_HTML);
        assertThat(placeholders(render("search showLabel casts", 2_000, SearchExpected.H_SHOW_IN), Map.of()))
                .isEqualTo(SearchExpected.H_SHOW_HTML);
        assertThat(placeholders(render("search icon casts", 2_000, SearchExpected.H_ICON_IN), Map.of()))
                .isEqualTo(SearchExpected.H_ICON_HTML);
        assertThat(placeholders(render("search position casts", 2_000, SearchExpected.H_POSITION_IN), Map.of()))
                .isEqualTo(SearchExpected.H_POSITION_HTML);
        assertThat(placeholders(render("search query casts", 2_000, SearchExpected.H_QUERY_IN), Map.of()))
                .isEqualTo(SearchExpected.H_QUERY_HTML);
        assertThat(placeholders(render("search radius casts", 2_000, SearchExpected.H_RADIUS_IN), Map.of()))
                .isEqualTo(SearchExpected.H_RADIUS_HTML);
        // NULs: dropped by wp_kses_post and wp_strip_all_tags, kept in attribute values as WordPress keeps them
        assertThat(placeholders(render("search NULs", 1_000, SearchExpected.H_NUL_IN), Map.of()))
                .isEqualTo(SearchExpected.H_NUL_HTML);
        // values that break out of an attribute come out escaped; a value holding a declaration keeps it where the
        // style sanitiser keeps it, as in WordPress; a hostile query key is escaped
        assertThat(placeholders(render("search injections", 1_000, SearchExpected.H_INJECT_IN), Map.of()))
                .isEqualTo(SearchExpected.H_INJECT_HTML);
        assertThat(placeholders(render("search hidden keys", 1_000, SearchExpected.T_HIDDEN_IN), Map.of()))
                .isEqualTo(SearchExpected.T_HIDDEN_HTML);
    }

    @Test
    void searchValuesWordPressFailsOnAreLeftOut() throws Exception {
        // values that stop WordPress's page with a type error in str_contains are left out (D82), and the block
        // renders as WordPress renders it without them: a border side's colour saved as a non-empty list or object,
        // and, with the button inside, a radius corner saved as an empty list or object
        String side = "<!-- wp:search {\"style\":{\"border\":{\"width\":\"1px\",\"top\":{\"color\":[\"x\"],"
                + "\"width\":\"2px\"},\"left\":{\"color\":{\"a\":1}}}}} /-->";
        assertThat(placeholders(render("search side colour lists", 1_000, side), Map.of()))
                .isEqualTo(SearchExpected.H_SIDE_TWIN_HTML);
        for (String empty : List.of("[]", "{}")) {
            String corner = "<!-- wp:search {\"buttonPosition\":\"button-inside\",\"style\":{\"border\":{\"radius\":"
                    + "{\"topLeft\":" + empty + ",\"bottomRight\":\"2px\"}}}} /-->";
            assertThat(placeholders(render("search empty corner " + empty, 1_000, corner), Map.of()))
                    .isEqualTo(SearchExpected.H_CORNER_TWIN_HTML);
        }
    }

    @Test
    void searchCorners() throws Exception {
        // a corner already holding a radius preset variable gets the wrapper's calc() with the button inside (a single
        // radius does not); corner names are attribute-escaped before the style sanitiser, so an entity's ';' splits
        // them as in WordPress; a non-empty list corner prints Array
        assertThat(placeholders(render("search corners", 2_000, SearchExpected.H_CORNERS_IN), Map.of()))
                .isEqualTo(SearchExpected.H_CORNERS_HTML);
    }

    @Test
    void megabyteSearch() throws Exception {
        // a label, a placeholder, a button text and a query value of about a megabyte each, within the bound, with
        // WordPress's output (length and MD5)
        String megabyte = "a<b>&\"'".repeat(131_072);
        ObjectNode attributes = JsonNodeFactory.instance.objectNode();
        attributes.put("label", megabyte);
        attributes.put("placeholder", megabyte);
        attributes.put("buttonText", megabyte);
        attributes.putObject("query").put("k", megabyte);
        String markup = "<!-- wp:search " + attributes + " /-->";
        assertDigest(
                placeholders(render("megabyte search", markup.length(), markup), Map.of()),
                SearchExpected.H_MEGABYTE_LENGTH,
                SearchExpected.H_MEGABYTE_MD5);
    }

    @Test
    void socialLinkValues() throws Exception {
        // PHP's casts of each attribute as the schema and the callback read them: texts the schema drops (a url that
        // is not text renders nothing, a service that is not text is "Icon"); NULs kept where WordPress keeps them
        assertThat(render("social link url casts", 2_000, SocialLinkExpected.T_CAST_URL_IN))
                .isEqualTo(SocialLinkExpected.icons(SocialLinkExpected.T_CAST_URL_HTML, services));
        assertThat(render("social link service casts", 2_000, SocialLinkExpected.T_CAST_SERVICE_IN))
                .isEqualTo(SocialLinkExpected.icons(SocialLinkExpected.T_CAST_SERVICE_HTML, services));
        assertThat(render("social link label casts", 2_000, SocialLinkExpected.T_CAST_LABEL_IN))
                .isEqualTo(SocialLinkExpected.icons(SocialLinkExpected.T_CAST_LABEL_HTML, services));
        assertThat(render("social link rel casts", 2_000, SocialLinkExpected.T_CAST_REL_IN))
                .isEqualTo(SocialLinkExpected.icons(SocialLinkExpected.T_CAST_REL_HTML, services));
        assertThat(render("social link context casts", 2_000, SocialLinkExpected.T_CTX_CASTS_IN))
                .isEqualTo(SocialLinkExpected.icons(SocialLinkExpected.T_CTX_CASTS_HTML, services));
        // a service, a url, a label and a rel that would close their attribute or open an element come out escaped;
        // script addresses are emptied by esc_url; an e-mail address holding an apostrophe is a mailto link whose
        // apostrophe is a reference
        String inject = render("social link injections", 1_000, SocialLinkExpected.H_INJECT_IN);
        assertThat(SocialLinkExpected.decoded(inject))
                .isEqualTo(SocialLinkExpected.decoded(
                        SocialLinkExpected.icons(SocialLinkExpected.H_INJECT_HTML, services)));
        assertThat(inject.replaceFirst("href=\"mailto:[^\"]*\"", ""))
                .isEqualTo(SocialLinkExpected.icons(SocialLinkExpected.H_INJECT_HTML, services)
                        .replaceFirst("href=\"mailto:[^\"]*\"", ""));
    }

    @Test
    void megabyteSocialLink() throws Exception {
        // a label, a service, a rel and a url of about a megabyte each inside social-links with a new tab and visible
        // labels, within the bound, with WordPress's output (length and MD5)
        ObjectNode attributes = JsonNodeFactory.instance.objectNode();
        attributes.put("label", "a<b>&\"'".repeat(131_072));
        attributes.put("service", "ab \"c ".repeat(174_763));
        attributes.put("rel", "a<b>&\"'".repeat(131_072));
        attributes.put("url", "example.com/" + "a b&c\"".repeat(174_763));
        String markup = "<!-- wp:social-links {\"openInNewTab\":true,\"showLabels\":true} --><ul class=\"wp-block-"
                + "social-links\"><!-- wp:social-link " + attributes + " /--></ul><!-- /wp:social-links -->";
        assertDigest(
                render("megabyte social link", markup.length(), markup),
                SocialLinkExpected.H_MEGABYTE_LENGTH,
                SocialLinkExpected.H_MEGABYTE_MD5);
        // an e-mail address of about a megabyte: its encoding grows the address at most six times, within the bound;
        // decoded, WordPress's output (length and MD5)
        String mail =
                "<!-- wp:social-link {\"url\":\"" + "a.".repeat(524_288) + "b@example.com\",\"service\":\"mail\"} /-->";
        assertDigest(
                SocialLinkExpected.decoded(render("megabyte e-mail link", mail.length(), mail)),
                SocialLinkExpected.H_MEGABYTE_MAIL_LENGTH,
                SocialLinkExpected.H_MEGABYTE_MAIL_MD5);
    }

    @Test
    void playlistValues() throws Exception {
        // PHP's casts of each track attribute and of the playlist's attributes as the schema and the callbacks read
        // them: an id counts when PHP does not call it empty (numeric texts included), other texts the schema drops
        // are missing; NULs are kept in the markup's texts and removed from the state's
        for (String[] c : new String[][] {
            {PlaylistExpected.CAST_ID_IN, PlaylistExpected.CAST_ID_HTML, PlaylistExpected.CAST_ID_STATE},
            {PlaylistExpected.CAST_SRC_IN, PlaylistExpected.CAST_SRC_HTML, PlaylistExpected.CAST_SRC_STATE},
            {PlaylistExpected.CAST_TITLE_IN, PlaylistExpected.CAST_TITLE_HTML, PlaylistExpected.CAST_TITLE_STATE},
            {PlaylistExpected.CAST_ARTIST_IN, PlaylistExpected.CAST_ARTIST_HTML, PlaylistExpected.CAST_ARTIST_STATE},
            {PlaylistExpected.CAST_ALBUM_IN, PlaylistExpected.CAST_ALBUM_HTML, PlaylistExpected.CAST_ALBUM_STATE},
            {PlaylistExpected.CAST_LENGTH_IN, PlaylistExpected.CAST_LENGTH_HTML, PlaylistExpected.CAST_LENGTH_STATE},
            {PlaylistExpected.CAST_IMAGE_IN, PlaylistExpected.CAST_IMAGE_HTML, PlaylistExpected.CAST_IMAGE_STATE},
            {
                PlaylistExpected.CAST_IMAGEALT_IN,
                PlaylistExpected.CAST_IMAGEALT_HTML,
                PlaylistExpected.CAST_IMAGEALT_STATE
            },
            {
                PlaylistExpected.CAST_WAVEFORMSTYLE_IN,
                PlaylistExpected.CAST_WAVEFORMSTYLE_HTML,
                PlaylistExpected.CAST_WAVEFORMSTYLE_STATE
            },
            {
                PlaylistExpected.CAST_WAVEFORMCOLOR_IN,
                PlaylistExpected.CAST_WAVEFORMCOLOR_HTML,
                PlaylistExpected.CAST_WAVEFORMCOLOR_STATE
            },
            {
                PlaylistExpected.CAST_SHOWPLAYBUTTONARTWORK_IN,
                PlaylistExpected.CAST_SHOWPLAYBUTTONARTWORK_HTML,
                PlaylistExpected.CAST_SHOWPLAYBUTTONARTWORK_STATE
            },
            {
                PlaylistExpected.CAST_SHOWIMAGES_IN,
                PlaylistExpected.CAST_SHOWIMAGES_HTML,
                PlaylistExpected.CAST_SHOWIMAGES_STATE
            },
            // values that would close their attribute or open an element come out escaped; script and data
            // addresses are emptied by esc_url; the state's texts lose their tags
            {PlaylistExpected.INJECT_IN, PlaylistExpected.INJECT_HTML, PlaylistExpected.INJECT_STATE},
            {PlaylistExpected.NULS_IN, PlaylistExpected.NULS_HTML, PlaylistExpected.NULS_STATE}
        }) {
            String markup = PlaylistExpected.markup(c[0]);
            Rendered rendered = Bounded.bounded(
                    "playlist casts", 2_000, () -> CoreRenders.doBlocksRenderedOnThisThread(rendering, markup));
            assertThat(rendered.html()).as(c[0]).isEqualTo(PlaylistExpected.html(c[1]));
            assertPlaylistState(rendered, c[2]);
        }
    }

    @Test
    void megabytePlaylist() throws Exception {
        // a megabyte of each text and address of a track, and of two waveform values (one of back-references to
        // other groups and backslashes), within the bound, with WordPress's output and state (lengths and MD5s)
        String text = "a<b>&\\\"' ".repeat(131_072);
        String markup = "<!-- wp:playlist {\"waveformColor\":\"" + text + "\",\"waveformGradient\":\""
                + "x$2\\\\".repeat(262_144) + "\"} --><figure class=\"wp-block-playlist\"><ol"
                + " class=\"wp-block-playlist__tracklist\"><!-- wp:playlist-track {\"id\":1,\"src\":\"https://e.org/"
                + "a b&c\\\"".repeat(174_763) + "\",\"title\":\"" + text + "\",\"artist\":\"" + text + "\",\"album\":\""
                + text + "\",\"length\":\"" + text + "\",\"image\":\"https://e.org/" + "i j&k\\\"".repeat(174_763)
                + "\",\"imageAlt\":\"" + text + "\"} /--></ol></figure><!-- /wp:playlist -->";
        assertThat(markup.length()).isEqualTo(PlaylistExpected.MEGABYTE_TEXTS_IN_LENGTH);
        assertPlaylistDigest(
                "megabyte playlist",
                markup,
                PlaylistExpected.MEGABYTE_TEXTS_LENGTH,
                PlaylistExpected.MEGABYTE_TEXTS_MD5,
                PlaylistExpected.MEGABYTE_TEXTS_STATE_FIELDS);

        // 20,000 tracks with every text: one pass over the markup, every button reached once
        StringBuilder tracks = new StringBuilder();
        for (int i = 0; i < 20_000; i++) {
            tracks.append("<!-- wp:playlist-track {\"id\":")
                    .append(i + 1)
                    .append(",\"src\":\"https://example.org/music/track-")
                    .append(i)
                    .append(".mp3\",\"title\":\"Track number ")
                    .append(i)
                    .append("\",\"artist\":\"The artist\",\"album\":\"The album\",\"length\":\"3:21\",\"image\":")
                    .append("\"https://example.org/covers/")
                    .append(i)
                    .append(".jpg\",\"imageAlt\":\"Cover ")
                    .append(i)
                    .append("\"} /-->");
        }
        String many = "<!-- wp:playlist --><figure class=\"wp-block-playlist\"><ol"
                + " class=\"wp-block-playlist__tracklist\">" + tracks + "</ol></figure><!-- /wp:playlist -->";
        assertThat(many.length()).isEqualTo(PlaylistExpected.MANY_TRACKS_IN_LENGTH);
        assertPlaylistDigest(
                "twenty thousand tracks",
                many,
                PlaylistExpected.MANY_TRACKS_LENGTH,
                PlaylistExpected.MANY_TRACKS_MD5,
                PlaylistExpected.MANY_TRACKS_STATE_FIELDS);

        // 100,000 figure openings without a closing bracket: no player, found in one pass
        String figures = "<!-- wp:playlist -->" + "<figure ".repeat(100_000)
                + "<!-- wp:playlist-track {\"id\":1,\"src\":\"https://e.org/a.mp3\"} /--><!-- /wp:playlist -->";
        assertThat(figures.length()).isEqualTo(PlaylistExpected.MANY_FIGURES_IN_LENGTH);
        assertPlaylistDigest(
                "unclosed figures",
                figures,
                PlaylistExpected.MANY_FIGURES_LENGTH,
                PlaylistExpected.MANY_FIGURES_MD5,
                PlaylistExpected.MANY_FIGURES_STATE_FIELDS);

        // 100,000 elements of the button class before 1,000 tracks: only the first 1,000 get a context
        String buttons = "<!-- wp:playlist --><figure class=\"wp-block-playlist\"><!-- wp:html -->"
                + "<i class=\"wp-block-playlist-track__button\"></i>".repeat(100_000) + "<!-- /wp:html -->"
                + "<!-- wp:playlist-track {\"id\":1,\"src\":\"x\"} /-->".repeat(1_000)
                + "</figure><!-- /wp:playlist -->";
        assertThat(buttons.length()).isEqualTo(PlaylistExpected.MANY_BUTTONS_IN_LENGTH);
        assertPlaylistDigest(
                "button-class elements",
                buttons,
                PlaylistExpected.MANY_BUTTONS_LENGTH,
                PlaylistExpected.MANY_BUTTONS_MD5,
                PlaylistExpected.MANY_BUTTONS_STATE_FIELDS);
    }

    @Test
    void playlistBackReferencesStayBounded() throws Exception {
        // a figure tag of about 100 KB and a waveform colour of 50,000 back-references to it would write about 5 GB;
        // WordPress runs out of memory there (a fatal error, so it gives no output to compare). QuarkWord leaves that
        // value out past its budget and keeps the others (README D83): the markup is WordPress's for the same
        // playlist without that waveform colour, its length and MD5
        String markup = "<!-- wp:playlist {\"waveformColor\":\"" + "$1".repeat(50_000)
                + "\",\"waveformGradient\":\"red\"} --><figure class=\"wp-block-playlist\" data-x=\""
                + "a".repeat(100_000) + "\"><ol class=\"wp-block-playlist__tracklist\"><!-- wp:playlist-track"
                + " {\"id\":1,\"src\":\"https://e.org/a.mp3\"} /--></ol></figure><!-- /wp:playlist -->";
        assertThat(markup.length()).isEqualTo(200_250);
        Rendered rendered = Bounded.bounded(
                "playlist back-references",
                markup.length(),
                () -> CoreRenders.doBlocksRenderedOnThisThread(rendering, markup));
        assertDigest(rendered.html(), 101_197, "8d07a4dcc39e385a8daa5e84cfba7549");
    }

    /** The render's {@code core/playlist} state is WordPress's ({@code ""}: none). */
    private static void assertPlaylistState(Rendered rendered, String state) throws Exception {
        if (state.isEmpty()) {
            assertThat(rendered.interactivityState()).doesNotContainKey("core/playlist");
            return;
        }
        assertThat((JsonNode) rendered.interactivityState().get("core/playlist"))
                .isEqualTo(new ObjectMapper().readTree(PlaylistExpected.state(state)));
    }

    /**
     * {@code markup} renders within the bound to WordPress's html (length and MD5) and state: each state value's
     * length and MD5 by {@code playlist.track.key}, or, past 40 values, their count and the MD5 of that map as PHP's
     * {@code json_encode} writes it.
     */
    private void assertPlaylistDigest(String label, String markup, int length, String md5, String fields)
            throws Exception {
        Rendered rendered = Bounded.bounded(
                label, markup.length(), () -> CoreRenders.doBlocksRenderedOnThisThread(rendering, markup));
        assertDigest(rendered.html(), length, md5);
        StringBuilder json = new StringBuilder("{");
        ObjectNode map = JsonNodeFactory.instance.objectNode();
        JsonNode playlists = rendered.interactivityState().get("core/playlist").get("playlists");
        for (Map.Entry<String, JsonNode> playlist : playlists.properties()) {
            for (Map.Entry<String, JsonNode> track :
                    playlist.getValue().get("tracks").properties()) {
                for (Map.Entry<String, JsonNode> value : track.getValue().properties()) {
                    byte[] bytes = value.getValue().textValue().getBytes(StandardCharsets.UTF_8);
                    String key = playlist.getKey() + "." + track.getKey() + "." + value.getKey();
                    String hash = HexFormat.of()
                            .formatHex(MessageDigest.getInstance("MD5").digest(bytes));
                    map.putArray(key).add(bytes.length).add(hash);
                    json.append(json.length() == 1 ? "" : ",")
                            .append('"')
                            .append(key)
                            .append("\":[")
                            .append(bytes.length)
                            .append(",\"")
                            .append(hash)
                            .append("\"]");
                }
            }
        }
        json.append('}');
        JsonNode expected = new ObjectMapper().readTree(fields);
        if (expected.has("count")) {
            byte[] bytes = json.toString().getBytes(StandardCharsets.UTF_8);
            assertThat(map.size()).isEqualTo(expected.get("count").intValue());
            assertThat(HexFormat.of().formatHex(MessageDigest.getInstance("MD5").digest(bytes)))
                    .isEqualTo(expected.get("md5").textValue());
        } else {
            assertThat((JsonNode) map).isEqualTo(expected);
        }
    }

    @Test
    void navigationFilterValues() {
        // PHP's casts in the typography keys pass the back-compat filter as saved (only a matching preset prefix is
        // stripped); in a breakpoint's layout each is compared exactly, so each gives the default property; a NUL in a
        // preset value, a declaration after one and a quote in a text decoration come out as WordPress writes them
        assertFiltered(
                "typography casts",
                NavigationFiltersExpected.H_TYPO_CASTS_IN,
                NavigationFiltersExpected.H_TYPO_CASTS_HTML,
                NavigationFiltersExpected.H_TYPO_CASTS_CSS);
        assertFiltered(
                "typography values",
                NavigationFiltersExpected.TY_CASTS_IN,
                NavigationFiltersExpected.TY_CASTS_HTML,
                NavigationFiltersExpected.TY_CASTS_CSS);
        assertFiltered(
                "layout casts",
                NavigationFiltersExpected.H_LAYOUT_CASTS_IN,
                NavigationFiltersExpected.H_LAYOUT_CASTS_HTML,
                NavigationFiltersExpected.H_LAYOUT_CASTS_CSS);
        assertFiltered(
                "justification casts",
                NavigationFiltersExpected.H_JUSTIFY_CASTS_IN,
                NavigationFiltersExpected.H_JUSTIFY_CASTS_HTML,
                NavigationFiltersExpected.H_JUSTIFY_CASTS_CSS);
        // a list, an object or a nested list in the font style, weight, transform and decoration stops WordPress's
        // page in the navigation's typographic filter (D81): each value is left out, the font size kept on the nav
        // and its list, and no decoration class written
        String lists = "<!-- wp:navigation {\"overlayMenu\":\"never\",\"style\":{\"typography\":{\"fontSize\":\"12px\","
                + "\"fontStyle\":[\"italic\"],\"fontWeight\":{\"a\":\"b\"},\"textTransform\":[[]],"
                + "\"textDecoration\":[\"x\"]}}} -->" + menuLink("a") + "<!-- /wp:navigation -->";
        String html = filtered("typography lists", lists).html();
        assertThat(html)
                .startsWith("<nav style=\"font-size:12px\" class=\"wp-block-navigation is-layout-flex"
                        + " wp-block-navigation-is-layout-flex\"><ul style=\"font-size:12px\""
                        + " class=\"wp-block-navigation__container wp-block-navigation\">")
                .doesNotContain("has-text-decoration")
                .doesNotContain("font-style")
                .doesNotContain("font-weight")
                .doesNotContain("text-transform");
    }

    @Test
    void megabyteFilterValues() throws Exception {
        // a preset font style and a breakpoint orientation of about a megabyte each (the style written stripped, the
        // orientation naming the default), and a preset text decoration of about a megabyte
        String styled = "<!-- wp:navigation {\"overlayMenu\":\"never\",\"ariaLabel\":\"big\",\"style\":{\"typography\":"
                + "{\"fontStyle\":\"var:preset|font-style|" + "a".repeat(1_000_000) + "\"},\"@mobile\":{\"layout\":"
                + "{\"orientation\":\"" + "v".repeat(1_000_000) + "\"}}}} -->" + menuLink("a")
                + "<!-- /wp:navigation -->";
        Rendered big = filtered("megabyte style and orientation", styled);
        assertDigest(big.html(), 2_000_523, "220bb77427c54de2f2a564dcfd48c20a");
        assertThat(big.supportCss())
                .endsWith("@media (width <= 480px){.wp-block-navigation.wp-block-navigation-1,"
                        + ".wp-block-navigation.wp-block-navigation__container.wp-block-navigation-1{"
                        + "--navigation-layout-justification-setting:flex-start;--navigation-layout-direction:row;"
                        + "--navigation-layout-wrap:wrap;--navigation-layout-justify:flex-start;"
                        + "--navigation-layout-align:center;}}");
        String decorated = "<!-- wp:navigation {\"overlayMenu\":\"never\",\"style\":{\"typography\":"
                + "{\"textDecoration\":\"var:preset|text-decoration|" + "a".repeat(1_000_000) + "\"}}} -->"
                + menuLink("a") + "<!-- /wp:navigation -->";
        assertThat(decorated.length()).isEqualTo(1_000_213);
        assertDigest(
                filtered("megabyte text decoration", decorated).html(), 2_000_399, "1b6c25b16e78d309ef3aca8e2fa3b984");
    }

    @Test
    void twentyThousandContainersStayLinear() throws Exception {
        // 20,000 containers in custom HTML under a navigation with a states class and a breakpoint layout: one forward
        // pass gives each the layout class and the states class, in time and allocation linear in the markup
        String markup = "<!-- wp:navigation {\"overlayMenu\":\"never\",\"className\":\"wp-states-deadbeef\","
                + "\"style\":{\"@mobile\":{\"layout\":{\"orientation\":\"vertical\"}}}} -->" + menuLink("a")
                + "<!-- wp:html -->" + "<ul class=\"wp-block-navigation__container\">C</ul>".repeat(20_000)
                + "<!-- /wp:html --><!-- /wp:navigation -->";
        assertThat(markup.length()).isEqualTo(980_265);
        Rendered rendered = filtered("twenty thousand containers", markup);
        assertDigest(rendered.html(), 1_800_487, "6d44422a8e1e6a87b75f783da35d2c4f");
    }

    /** {@code markup} rendered without a post within the bound for its size, its markup and styles as WordPress's. */
    private void assertFiltered(String label, String markup, String html, String css) {
        Rendered rendered = filtered(label, markup);
        assertThat(rendered.html()).isEqualTo(html);
        assertThat(rendered.supportCss()).isEqualTo(css);
    }

    /** {@code markup} rendered without a post or a main query within the bound for its size, with its styles. */
    private Rendered filtered(String label, String markup) {
        return Bounded.bounded(
                label, markup.length(), () -> CoreRenders.doBlocksRenderedOnThisThread(rendering, markup));
    }

    @Test
    void twoThousandSubmenus() throws Exception {
        // 2,000 sibling submenus in a hover navigation: one forward walk decorates every item, toggle and list, as
        // WordPress writes them, in time and allocation linear in the navigation's output (the unit here: WordPress
        // writes about 8.6 bytes of it per byte of this markup)
        String submenu = "<!-- wp:navigation-submenu {\"label\":\"P\",\"url\":\"https://example.com/P\"} -->"
                + menuLink("c") + "<!-- /wp:navigation-submenu -->";
        String hover = "<!-- wp:navigation {\"overlayMenu\":\"never\"} -->" + submenu.repeat(2_000)
                + "<!-- /wp:navigation -->";
        assertDigest(render("two thousand submenus", 3_030_157, hover), 3_030_157, "fa774974e85dedcace840fe6db1bacbe");
        // responsive without submenu icons: the cursor runs past every later item looking for a toggle, so only the
        // first item is decorated
        String cursor = "<!-- wp:navigation {\"showSubmenuIcon\":false,\"hasIcon\":false} -->" + submenu.repeat(2_000)
                + "<!-- /wp:navigation -->";
        assertDigest(
                render("two thousand submenus without toggles", 994_060, cursor),
                994_060,
                "e0bdd014c1483c6460d3f669b46839d0");
    }

    /**
     * The navigations of {@link #navigationRefCasts}: for each attribute and value, its key in brackets, then what
     * {@code outcomes} names for it (one letter per value, in order); the global post writes nothing.
     */
    private static String casts(Map<String, String> values, String refs, String menuIds) {
        StringBuilder out = new StringBuilder();
        List<String> keys = new ArrayList<>(values.keySet());
        for (String attribute : List.of("ref", "navigationMenuId")) {
            String outcomes = attribute.equals("ref") ? refs : menuIds;
            for (int i = 0; i < keys.size(); i++) {
                String label = attribute + "-" + keys.get(i);
                out.append('[').append(label).append(']');
                switch (outcomes.charAt(i)) {
                    case 'M' -> out.append(menuNav(label, menuItem("M")));
                    case 'F' -> out.append(menuNav(label, menuItem("FB")));
                    case 'E' ->
                        out.append(NAV_OPEN)
                                .append(" aria-label=\"")
                                .append(label)
                                .append("\"></nav>");
                    default -> {}
                }
            }
        }
        return out.append("[end]").toString();
    }

    private static final String NAV_OPEN =
            "<nav class=\"wp-block-navigation is-layout-flex wp-block-navigation-is-layout-flex\"";

    /** WordPress's navigation labelled {@code label} holding {@code items} in its container list. */
    private static String menuNav(String label, String items) {
        return NAV_OPEN + " aria-label=\"" + label + "\"><ul class=\"wp-block-navigation__container"
                + " wp-block-navigation\" aria-label=\"" + label + "\">" + items + "</ul></nav>";
    }

    /** WordPress's item for {@link #menuLink}. */
    private static String menuItem(String label) {
        return LINK_LI + LINK_A + " href=\"https://example.com/" + label + "\">" + LINK_LABEL + label
                + "</span></a></li>";
    }

    /** A navigation link labelled {@code label} to {@code https://example.com/<label>}. */
    private static String menuLink(String label) {
        return "<!-- wp:navigation-link {\"label\":\"" + label + "\",\"url\":\"https://example.com/" + label
                + "\"} /-->";
    }

    @Test
    void megabyteCommentBlocks() throws Exception {
        // the blocks that write nothing, each with a class name of a megabyte and a megabyte of saved text ending in a
        // NUL: nothing, within the bound
        String text = "a<b>&\"'".repeat(131_072);
        StringBuilder empty = new StringBuilder();
        for (String block : List.of(
                "comments",
                "comments-title",
                "comment-template",
                "comments-pagination-previous",
                "comments-pagination-next",
                "comments-pagination-numbers",
                "comment-author-name",
                "comment-content",
                "comment-date",
                "comment-edit-link",
                "comment-reply-link",
                "post-comments-form",
                "post-comments-link",
                "post-comments")) {
            empty.append("<!-- wp:")
                    .append(block)
                    .append(" {\"className\":\"")
                    .append("k".repeat(MEGABYTE))
                    .append("\"} -->")
                    .append(text)
                    .append('\u0000')
                    .append("<!-- /wp:")
                    .append(block)
                    .append(" -->");
        }
        String markup = empty.toString();
        assertThat(render("megabyte empty comment blocks", markup.length(), markup))
                .isEmpty();
        // a count with a class name and a textAlign of a megabyte each, for a post
        String count = "<!-- wp:post-comments-count {\"className\":\"" + "k".repeat(MEGABYTE) + "\",\"textAlign\":\""
                + "a".repeat(MEGABYTE) + "\"} /-->";
        assertDigest(
                Bounded.bounded(
                        "megabyte comment count",
                        count.length(),
                        () -> CoreRenders.doBlocksOnThisThread(rendering, count, CoreRenders.contentPost(""))),
                2_097_218,
                "548e7d502c66395f978dfc1f03fedd23");
        // latest comments with a class name of a megabyte
        String latest = "<!-- wp:latest-comments {\"className\":\"" + "k".repeat(MEGABYTE) + "\"} /-->";
        assertDigest(
                render("megabyte latest comments", latest.length(), latest),
                1_048_688,
                "303b1bfc9e3da822573a05ef1ff09548");
        // comment pagination holding a megabyte of text
        String pagination = "<!-- wp:comments-pagination -->" + text + "<!-- /wp:comments-pagination -->";
        assertDigest(
                render("megabyte comment pagination", pagination.length(), pagination),
                917_644,
                "9c56e78675476a7afbcda9bf1dce4a92");
        // and a NUL in it, kept
        assertThat(render(
                        "comment pagination NUL",
                        1_000,
                        "<!-- wp:comments-pagination -->a\u0000b<!-- /wp:comments-pagination -->"))
                .isEqualTo("<nav class=\"wp-block-comments-pagination is-layout-flex"
                        + " wp-block-comments-pagination-is-layout-flex\" aria-label=\"Comments pagination\">a\u0000b"
                        + "</nav>");
    }

    @Test
    void megabyteRssAddresses() throws Exception {
        String home = CoreRenders.inRequest(scope -> links.home()).html();
        // the site's own address followed by a megabyte of slashes is still its own: WordPress's notice, within the
        // bound
        String own = "<!-- wp:rss {\"feedURL\":\"" + home + "/".repeat(MEGABYTE) + "\"} /-->";
        assertThat(render("rss own address and a megabyte of slashes", own.length(), own))
                .isEqualTo("<div class=\"components-placeholder\"><div class=\"notice notice-error\">Adding an RSS"
                        + " feed to this site\u2019s homepage is not supported, as it could lead to a loop that slows"
                        + " down your site. Try using another block, like the <strong>Latest Posts</strong> block, to"
                        + " list posts from the site.</div></div>");
        // a megabyte address elsewhere, and the own address with a NUL before its slash: nothing (no fetch);
        // WordPress fetches and prints an error notice
        String other = "<!-- wp:rss {\"feedURL\":\"https://example.com/" + "a".repeat(MEGABYTE) + "\"} /-->";
        assertThat(render("rss megabyte address", other.length(), other)).isEmpty();
        assertThat(render("rss NUL", 1_000, "<!-- wp:rss {\"feedURL\":\"" + home + "\\u0000/\"} /-->"))
                .isEmpty();
    }

    @Test
    void tenThousandPagesTwoThousandDeep() throws Exception {
        // five chains of 2,000 pages, each page the parent of the next: the tree is built and written without
        // recursion, on a 256 KB thread; what it writes and allocates grows linearly with the pages, and it runs the
        // same statements as for five chains of 20 (one read of the pages, without their bodies)
        Statistics statistics = sessions.getStatistics();
        statistics.setStatisticsEnabled(true);
        String list = "<!-- wp:page-list /-->";
        try {
            insertChains(100);
            String small = CoreRenders.doBlocksOnThisThread(rendering, list);
            long start = statistics.getPrepareStatementCount();
            assertThat(CoreRenders.doBlocksOnThisThread(rendering, list)).isEqualTo(small);
            long smallStatements = statistics.getPrepareStatementCount() - start;
            assertThat(count(small, "<li class=\"wp-block-pages-list__item")).isEqualTo(100);
            deleteChains();
            insertChains(10_000);
            String warm = CoreRenders.doBlocksOnThisThread(rendering, list);
            start = statistics.getPrepareStatementCount();
            String html = Bounded.boundedOnStack(
                    "page list, 10,000 pages 2,000 deep",
                    warm.length(),
                    256 * 1024,
                    () -> CoreRenders.doBlocksOnThisThread(rendering, list));
            long statements = statistics.getPrepareStatementCount() - start;
            assertThat(html).isEqualTo(warm);
            assertThat(statements).isEqualTo(smallStatements).isBetween(1L, 6L);
            assertThat(count(html, "<li class=\"wp-block-pages-list__item")).isEqualTo(10_000);
            assertThat(count(html, "<li class=\"wp-block-pages-list__item has-child"))
                    .isEqualTo(5 * 1_999);
            assertThat(count(html, "</ul></li>")).isEqualTo(5 * 1_999);
            assertThat(html)
                    .startsWith("<ul class=\"wp-block-page-list\"><li class=\"wp-block-pages-list__item has-child\">"
                            + "<a class=\"wp-block-pages-list__item__link\" href=\"")
                    .contains(">Deep page 01999</a></li>" + "</ul></li>".repeat(1_999)
                            + "<li class=\"wp-block-pages-list__item has-child\">")
                    .endsWith(">Deep page 09999</a></li>" + "</ul></li>".repeat(1_999) + "</ul>");
            assertThat((long) html.length()).isLessThan(10_000L * 300L);
        } finally {
            statistics.setStatisticsEnabled(false);
            deleteChains();
        }
    }

    /**
     * The main site's published pages {@code Deep page <n>} for {@code n} below {@code pages} (five digits, slug
     * {@code pl-deep-<n>}), in five chains: each page but the first of its chain is a child of the one before.
     */
    private void insertChains(int pages) {
        boolean postgresql = TestDb.kind().equals("postgresql");
        int chain = pages / 5;
        String digit = "(select 0 as i union all select 1 union all select 2 union all select 3 union all select 4"
                + " union all select 5 union all select 6 union all select 7 union all select 8 union all select 9)";
        String numbers = "(select a.i + 10 * b.i + 100 * c.i + 1000 * d.i + 10000 * e.i as n from " + digit
                + " a cross join " + digit + " b cross join " + digit + " c cross join " + digit + " d cross join "
                + digit + " e) numbers where n < " + pages;
        String padded = postgresql ? "lpad(cast(n as varchar), 5, '0')" : "lpad(n, 5, '0')";
        String now = postgresql ? "now()" : "utc_timestamp(6)";
        Jdbc.update(
                dataSource,
                "insert into qw_post (site_id, type, status, slug, title, content, excerpt, created_at, modified_at,"
                        + " published_at, comment_status, ping_status, guid) select 1, 'page', 'publish',"
                        + " concat('pl-deep-', " + padded + "), concat('Deep page ', " + padded + "), '', '', " + now
                        + ", " + now + ", " + now + ", 'closed', 'closed', concat('pl-deep-guid-', n) from " + numbers);
        Jdbc.update(
                dataSource,
                postgresql
                        ? "update qw_post c set parent_id = p.id from qw_post p where c.site_id = 1 and p.site_id = 1"
                                + " and c.slug like 'pl-deep-%' and mod(cast(substring(c.slug from 9) as int), " + chain
                                + ") <> 0 and p.slug = concat('pl-deep-', lpad(cast(cast(substring(c.slug from 9)"
                                + " as int) - 1 as varchar), 5, '0'))"
                        : "update qw_post c join qw_post p on p.site_id = c.site_id and p.slug = concat('pl-deep-',"
                                + " lpad(cast(substring(c.slug, 9) as signed) - 1, 5, '0')) set c.parent_id = p.id"
                                + " where c.site_id = 1 and c.slug like 'pl-deep-%' and mod(cast(substring(c.slug, 9)"
                                + " as signed), " + chain + ") <> 0");
    }

    private void deleteChains() {
        Jdbc.update(dataSource, "update qw_post set parent_id = null where site_id = 1 and slug like 'pl-deep-%'");
        Jdbc.update(dataSource, "delete from qw_post where site_id = 1 and slug like 'pl-deep-%'");
    }

    private static int count(String text, String part) {
        int count = 0;
        for (int at = text.indexOf(part); at >= 0; at = text.indexOf(part, at + part.length())) {
            count++;
        }
        return count;
    }

    /** One block of {@code name} per PHP cast of {@code attribute}, each after its key in brackets. */
    private static String casts(String name, String attribute, String more) {
        Map<String, String> values = new LinkedHashMap<>();
        values.put("s37", "\"3.7\"");
        values.put("e1", "\"1e1\"");
        values.put("sp7", "\" 7\"");
        values.put("abc", "\"7abc\"");
        values.put("neg0", "-0");
        values.put("max", "9223372036854775807");
        values.put("max1", "9223372036854775808");
        values.put("inf", "1e400");
        values.put("true", "true");
        values.put("list", "[1]");
        values.put("obj", "{\"a\":1}");
        StringBuilder out = new StringBuilder();
        values.forEach((key, value) -> out.append('[')
                .append(key)
                .append("]<!-- wp:")
                .append(name)
                .append(" {")
                .append(more)
                .append('"')
                .append(attribute)
                .append("\":")
                .append(value)
                .append("} /-->"));
        return out.append("[end]").toString();
    }

    /** {@code html} with the home address written {@code {home}} and each page's id as {@code {<name>}}. */
    private String placeholders(String html, Map<String, PostSnapshot> pages) {
        String out = html.replace(CoreRenders.inRequest(scope -> links.home()).html(), "{home}");
        for (Map.Entry<String, PostSnapshot> page : pages.entrySet()) {
            out = out.replace("page_id=" + id(page.getValue()) + "\"", "page_id={" + page.getKey() + "}\"");
        }
        return out;
    }

    private static long id(PostSnapshot post) {
        return post.id().value();
    }

    /**
     * Each top-level block of {@code markup} rendered with {@code context} (JSON) as a navigation makes it available,
     * in one request on this thread, within the bound for {@code markup}'s size.
     */
    private String inContext(String label, String markup, String context) {
        return Bounded.bounded(
                label,
                markup.length(),
                () -> CoreRenders.inRequestOnThisThread(scope -> contextHere(markup, context))
                        .html());
    }

    private String contextHere(String markup, String context) {
        ObjectNode values;
        try {
            values = (ObjectNode) new ObjectMapper().readTree(context);
        } catch (Exception e) {
            throw new IllegalArgumentException(context, e);
        }
        StringBuilder out = new StringBuilder();
        for (Block block : WpBlocks.parse(markup)) {
            out.append(block.name() == null ? block.innerHtml() : renders.render(block, values, true));
        }
        return out.toString();
    }

    private static final String LINK_LI = "<li class=\"wp-block-navigation-item wp-block-navigation-link\">";

    private static final String LINK_A = "<a class=\"wp-block-navigation-item__content\" ";

    private static final String LINK_LABEL = "<span class=\"wp-block-navigation-item__label\">";

    /** A navigation link with a {@code label} and {@code url}, each given as its JSON. */
    private static String navigationLink(String label, String url) {
        return "<!-- wp:navigation-link {\"label\":" + label + ",\"url\":" + url + "} /-->";
    }

    // ---- helpers

    /** Makes {@code image} the site's logo; answers its address without the extension. */
    private String logo(MediaSnapshot image) {
        rawOption("site_logo", IntNode.valueOf((int) image.post().id().value()));
        String url = image.url();
        return url.substring(0, url.lastIndexOf('.'));
    }

    /** The width and height attributes WordPress writes for these values: none for 0. */
    private static String dimensions(String width, String height) {
        return (width.equals("0") ? "" : " width=\"" + width + "\"")
                + (height.equals("0") ? "" : " height=\"" + height + "\"");
    }

    /** A JPEG of {@code width} by {@code height} with its generated sizes, uploaded on the main site. */
    private MediaSnapshot sized(String name, int width, int height) throws Exception {
        Path source = Files.createTempFile(Path.of("target"), "site-logo", ".jpg");
        try {
            ImageIO.write(new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB), "jpg", source.toFile());
            Upload upload = Upload.builder(name, source)
                    .declaredType("image/jpeg")
                    .generateSubSizes(true)
                    .build();
            MediaSnapshot image = system.call(() -> media.upload(upload));
            uploads.add(image.post().id());
            return image;
        } finally {
            Files.deleteIfExists(source);
        }
    }

    private void rawOption(String name, JsonNode value) {
        remember(name);
        Jdbc.update(dataSource, "delete from qw_option where site_id = 1 and name = ?", name);
        insertOption(name, value.toString());
    }

    /** {@code core/loginout} rendered as {@code request} within the bound for {@code size}. */
    private String loginout(String label, long size, Request request) {
        return loginout(label, size, request, "<!-- wp:loginout /-->");
    }

    /**
     * {@code markup} rendered as {@code request} within the bound for {@code size}, the test site's log-in address
     * written as WordPress's.
     */
    private String loginout(String label, long size, Request request, String markup) {
        String login = CoreRenders.inRequest(scope -> queries.loginUrl()).html();
        return Bounded.bounded(label, size, () -> LoginoutRequests.renderHere(pipeline, queries, request, markup))
                .replace(login, "http://example.org/wp-login.php");
    }

    /** {@code markup} rendered without a post or a main query within the bound for {@code size}. */
    private String render(String label, long size, String markup) {
        Supplier<String> work = () -> CoreRenders.doBlocksOnThisThread(rendering, markup);
        return Bounded.bounded(label, size, work);
    }

    /** {@code html}'s length in UTF-8 bytes and its MD5, as php's {@code strlen} and {@code md5} give them. */
    private static void assertDigest(String html, int length, String md5) throws NoSuchAlgorithmException {
        byte[] bytes = html.getBytes(StandardCharsets.UTF_8);
        assertThat(bytes.length).isEqualTo(length);
        assertThat(HexFormat.of().formatHex(MessageDigest.getInstance("MD5").digest(bytes)))
                .isEqualTo(md5);
    }

    private void option(String name, String value) throws Exception {
        remember(name);
        sites.call(PostFixtures.MAIN, () -> system.call(() -> options.set(name, TextNode.valueOf(value))));
    }

    /** Stores {@code value} as the option's text as it is, without the save filters. */
    private void rawOption(String name, String value) {
        remember(name);
        Jdbc.update(dataSource, "delete from qw_option where site_id = 1 and name = ?", name);
        insertOption(name, TextNode.valueOf(value).toString());
    }

    /** Puts the main site's option {@code name} back as it was before the test, once the test ends. */
    private void remember(String name) {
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

    // ---- WordPress's output for the page list, home link and overlay close cases

    /** WordPress's output. */
    private static final String X_PARENT =
            "[s37]<ul class=\"wp-block-page-list\"><li class=\"wp-block-pages-list__item has-child\"><a class=\"wp"
                    + "-block-pages-list__item__link\" href=\"{home}/?page_id={p1}\">One</a><ul class=\"wp-block-navigation"
                    + "__submenu-container\"><li class=\"wp-block-pages-list__item \"><a class=\"wp-block-pages-list__item_"
                    + "_link\" href=\"{home}/?page_id={k1}\">Kid of one</a></li></ul></li><li class=\"wp-block-pages-list__"
                    + "item has-child\"><a class=\"wp-block-pages-list__item__link\" href=\"{home}/?page_id={p7}\">Seven</a>"
                    + "<ul class=\"wp-block-navigation__submenu-container\"><li class=\"wp-block-pages-list__item \"><a cla"
                    + "ss=\"wp-block-pages-list__item__link\" href=\"{home}/?page_id={k7}\">Kid of seven</a></li></ul></li>"
                    + "<li class=\"wp-block-pages-list__item has-child\"><a class=\"wp-block-pages-list__item__link\" href="
                    + "\"{home}/?page_id={p3}\">Three</a><ul class=\"wp-block-navigation__submenu-container\"><li class=\"wp"
                    + "-block-pages-list__item \"><a class=\"wp-block-pages-list__item__link\" href=\"{home}/?page_id={k3}\""
                    + ">Kid of three</a></li></ul></li><li class=\"wp-block-pages-list__item\"><a class=\"wp-block-pages-l"
                    + "ist__item__link\" href=\"{home}/?page_id={top}\">Top</a></li></ul>"
                    + "[e1]"
                    + "[sp7]"
                    + "[abc]<ul class=\"wp-block-page-list\"><li class=\"wp-block-pages-list__item has-child\"><a class=\"wp"
                    + "-block-pages-list__item__link\" href=\"{home}/?page_id={p1}\">One</a><ul class=\"wp-block-navigation"
                    + "__submenu-container\"><li class=\"wp-block-pages-list__item \"><a class=\"wp-block-pages-list__item_"
                    + "_link\" href=\"{home}/?page_id={k1}\">Kid of one</a></li></ul></li><li class=\"wp-block-pages-list__"
                    + "item has-child\"><a class=\"wp-block-pages-list__item__link\" href=\"{home}/?page_id={p7}\">Seven</a>"
                    + "<ul class=\"wp-block-navigation__submenu-container\"><li class=\"wp-block-pages-list__item \"><a cla"
                    + "ss=\"wp-block-pages-list__item__link\" href=\"{home}/?page_id={k7}\">Kid of seven</a></li></ul></li>"
                    + "<li class=\"wp-block-pages-list__item has-child\"><a class=\"wp-block-pages-list__item__link\" href="
                    + "\"{home}/?page_id={p3}\">Three</a><ul class=\"wp-block-navigation__submenu-container\"><li class=\"wp"
                    + "-block-pages-list__item \"><a class=\"wp-block-pages-list__item__link\" href=\"{home}/?page_id={k3}\""
                    + ">Kid of three</a></li></ul></li><li class=\"wp-block-pages-list__item\"><a class=\"wp-block-pages-l"
                    + "ist__item__link\" href=\"{home}/?page_id={top}\">Top</a></li></ul>"
                    + "[neg0]<ul class=\"wp-block-page-list\"><li class=\"wp-block-pages-list__item has-child\"><a class=\"w"
                    + "p-block-pages-list__item__link\" href=\"{home}/?page_id={p1}\">One</a><ul class=\"wp-block-navigatio"
                    + "n__submenu-container\"><li class=\"wp-block-pages-list__item \"><a class=\"wp-block-pages-list__item"
                    + "__link\" href=\"{home}/?page_id={k1}\">Kid of one</a></li></ul></li><li class=\"wp-block-pages-list_"
                    + "_item has-child\"><a class=\"wp-block-pages-list__item__link\" href=\"{home}/?page_id={p7}\">Seven</a"
                    + "><ul class=\"wp-block-navigation__submenu-container\"><li class=\"wp-block-pages-list__item \"><a cl"
                    + "ass=\"wp-block-pages-list__item__link\" href=\"{home}/?page_id={k7}\">Kid of seven</a></li></ul></li"
                    + "><li class=\"wp-block-pages-list__item has-child\"><a class=\"wp-block-pages-list__item__link\" href"
                    + "=\"{home}/?page_id={p3}\">Three</a><ul class=\"wp-block-navigation__submenu-container\"><li class=\"w"
                    + "p-block-pages-list__item \"><a class=\"wp-block-pages-list__item__link\" href=\"{home}/?page_id={k3}"
                    + "\">Kid of three</a></li></ul></li><li class=\"wp-block-pages-list__item\"><a class=\"wp-block-pages-"
                    + "list__item__link\" href=\"{home}/?page_id={top}\">Top</a></li></ul>"
                    + "[max]"
                    + "[max1]"
                    + "[inf]"
                    + "[true]<ul class=\"wp-block-page-list\"><li class=\"wp-block-pages-list__item has-child\"><a class=\"w"
                    + "p-block-pages-list__item__link\" href=\"{home}/?page_id={p1}\">One</a><ul class=\"wp-block-navigatio"
                    + "n__submenu-container\"><li class=\"wp-block-pages-list__item \"><a class=\"wp-block-pages-list__item"
                    + "__link\" href=\"{home}/?page_id={k1}\">Kid of one</a></li></ul></li><li class=\"wp-block-pages-list_"
                    + "_item has-child\"><a class=\"wp-block-pages-list__item__link\" href=\"{home}/?page_id={p7}\">Seven</a"
                    + "><ul class=\"wp-block-navigation__submenu-container\"><li class=\"wp-block-pages-list__item \"><a cl"
                    + "ass=\"wp-block-pages-list__item__link\" href=\"{home}/?page_id={k7}\">Kid of seven</a></li></ul></li"
                    + "><li class=\"wp-block-pages-list__item has-child\"><a class=\"wp-block-pages-list__item__link\" href"
                    + "=\"{home}/?page_id={p3}\">Three</a><ul class=\"wp-block-navigation__submenu-container\"><li class=\"w"
                    + "p-block-pages-list__item \"><a class=\"wp-block-pages-list__item__link\" href=\"{home}/?page_id={k3}"
                    + "\">Kid of three</a></li></ul></li><li class=\"wp-block-pages-list__item\"><a class=\"wp-block-pages-"
                    + "list__item__link\" href=\"{home}/?page_id={top}\">Top</a></li></ul>"
                    + "[list]<ul class=\"wp-block-page-list\"><li class=\"wp-block-pages-list__item has-child\"><a class=\"w"
                    + "p-block-pages-list__item__link\" href=\"{home}/?page_id={p1}\">One</a><ul class=\"wp-block-navigatio"
                    + "n__submenu-container\"><li class=\"wp-block-pages-list__item \"><a class=\"wp-block-pages-list__item"
                    + "__link\" href=\"{home}/?page_id={k1}\">Kid of one</a></li></ul></li><li class=\"wp-block-pages-list_"
                    + "_item has-child\"><a class=\"wp-block-pages-list__item__link\" href=\"{home}/?page_id={p7}\">Seven</a"
                    + "><ul class=\"wp-block-navigation__submenu-container\"><li class=\"wp-block-pages-list__item \"><a cl"
                    + "ass=\"wp-block-pages-list__item__link\" href=\"{home}/?page_id={k7}\">Kid of seven</a></li></ul></li"
                    + "><li class=\"wp-block-pages-list__item has-child\"><a class=\"wp-block-pages-list__item__link\" href"
                    + "=\"{home}/?page_id={p3}\">Three</a><ul class=\"wp-block-navigation__submenu-container\"><li class=\"w"
                    + "p-block-pages-list__item \"><a class=\"wp-block-pages-list__item__link\" href=\"{home}/?page_id={k3}"
                    + "\">Kid of three</a></li></ul></li><li class=\"wp-block-pages-list__item\"><a class=\"wp-block-pages-"
                    + "list__item__link\" href=\"{home}/?page_id={top}\">Top</a></li></ul>"
                    + "[obj]<ul class=\"wp-block-page-list\"><li class=\"wp-block-pages-list__item has-child\"><a class=\"wp"
                    + "-block-pages-list__item__link\" href=\"{home}/?page_id={p1}\">One</a><ul class=\"wp-block-navigation"
                    + "__submenu-container\"><li class=\"wp-block-pages-list__item \"><a class=\"wp-block-pages-list__item_"
                    + "_link\" href=\"{home}/?page_id={k1}\">Kid of one</a></li></ul></li><li class=\"wp-block-pages-list__"
                    + "item has-child\"><a class=\"wp-block-pages-list__item__link\" href=\"{home}/?page_id={p7}\">Seven</a>"
                    + "<ul class=\"wp-block-navigation__submenu-container\"><li class=\"wp-block-pages-list__item \"><a cla"
                    + "ss=\"wp-block-pages-list__item__link\" href=\"{home}/?page_id={k7}\">Kid of seven</a></li></ul></li>"
                    + "<li class=\"wp-block-pages-list__item has-child\"><a class=\"wp-block-pages-list__item__link\" href="
                    + "\"{home}/?page_id={p3}\">Three</a><ul class=\"wp-block-navigation__submenu-container\"><li class=\"wp"
                    + "-block-pages-list__item \"><a class=\"wp-block-pages-list__item__link\" href=\"{home}/?page_id={k3}\""
                    + ">Kid of three</a></li></ul></li><li class=\"wp-block-pages-list__item\"><a class=\"wp-block-pages-l"
                    + "ist__item__link\" href=\"{home}/?page_id={top}\">Top</a></li></ul>"
                    + "[end]";

    /** WordPress's output. */
    private static final String X_HOME_LABEL =
            "[s37]<li class=\"wp-block-navigation-item wp-block-home-link\"><a class=\"wp-block-home-link__conte"
                    + "nt wp-block-navigation-item__content\" href=\"{home}\" rel=\"home\" >3.7</a></li>"
                    + "[e1]<li class=\"wp-block-navigation-item wp-block-home-link\"><a class=\"wp-block-home-link__conten"
                    + "t wp-block-navigation-item__content\" href=\"{home}\" rel=\"home\" >1e1</a></li>"
                    + "[sp7]<li class=\"wp-block-navigation-item wp-block-home-link\"><a class=\"wp-block-home-link__conte"
                    + "nt wp-block-navigation-item__content\" href=\"{home}\" rel=\"home\" > 7</a></li>"
                    + "[abc]<li class=\"wp-block-navigation-item wp-block-home-link\"><a class=\"wp-block-home-link__conte"
                    + "nt wp-block-navigation-item__content\" href=\"{home}\" rel=\"home\" >7abc</a></li>"
                    + "[neg0]<li class=\"wp-block-navigation-item wp-block-home-link\"><a class=\"wp-block-home-link__cont"
                    + "ent wp-block-navigation-item__content\" href=\"{home}\" rel=\"home\" >Home</a></li>"
                    + "[max]<li class=\"wp-block-navigation-item wp-block-home-link\"><a class=\"wp-block-home-link__conte"
                    + "nt wp-block-navigation-item__content\" href=\"{home}\" rel=\"home\" >Home</a></li>"
                    + "[max1]<li class=\"wp-block-navigation-item wp-block-home-link\"><a class=\"wp-block-home-link__cont"
                    + "ent wp-block-navigation-item__content\" href=\"{home}\" rel=\"home\" >Home</a></li>"
                    + "[inf]<li class=\"wp-block-navigation-item wp-block-home-link\"><a class=\"wp-block-home-link__conte"
                    + "nt wp-block-navigation-item__content\" href=\"{home}\" rel=\"home\" >Home</a></li>"
                    + "[true]<li class=\"wp-block-navigation-item wp-block-home-link\"><a class=\"wp-block-home-link__cont"
                    + "ent wp-block-navigation-item__content\" href=\"{home}\" rel=\"home\" >Home</a></li>"
                    + "[list]<li class=\"wp-block-navigation-item wp-block-home-link\"><a class=\"wp-block-home-link__cont"
                    + "ent wp-block-navigation-item__content\" href=\"{home}\" rel=\"home\" >Home</a></li>"
                    + "[obj]<li class=\"wp-block-navigation-item wp-block-home-link\"><a class=\"wp-block-home-link__conte"
                    + "nt wp-block-navigation-item__content\" href=\"{home}\" rel=\"home\" >Home</a></li>"
                    + "[end]";

    /** WordPress's output. */
    private static final String X_HOME_TAB =
            "[s37]<li class=\"wp-block-navigation-item wp-block-home-link\"><a class=\"wp-block-home-link__conte"
                    + "nt wp-block-navigation-item__content\" href=\"{home}\" rel=\"home\" >Home</a></li>"
                    + "[e1]<li class=\"wp-block-navigation-item wp-block-home-link\"><a class=\"wp-block-home-link__conten"
                    + "t wp-block-navigation-item__content\" href=\"{home}\" rel=\"home\" >Home</a></li>"
                    + "[sp7]<li class=\"wp-block-navigation-item wp-block-home-link\"><a class=\"wp-block-home-link__conte"
                    + "nt wp-block-navigation-item__content\" href=\"{home}\" rel=\"home\" >Home</a></li>"
                    + "[abc]<li class=\"wp-block-navigation-item wp-block-home-link\"><a class=\"wp-block-home-link__conte"
                    + "nt wp-block-navigation-item__content\" href=\"{home}\" rel=\"home\" >Home</a></li>"
                    + "[neg0]<li class=\"wp-block-navigation-item wp-block-home-link\"><a class=\"wp-block-home-link__cont"
                    + "ent wp-block-navigation-item__content\" href=\"{home}\" rel=\"home\" >Home</a></li>"
                    + "[max]<li class=\"wp-block-navigation-item wp-block-home-link\"><a class=\"wp-block-home-link__conte"
                    + "nt wp-block-navigation-item__content\" href=\"{home}\" rel=\"home\" >Home</a></li>"
                    + "[max1]<li class=\"wp-block-navigation-item wp-block-home-link\"><a class=\"wp-block-home-link__cont"
                    + "ent wp-block-navigation-item__content\" href=\"{home}\" rel=\"home\" >Home</a></li>"
                    + "[inf]<li class=\"wp-block-navigation-item wp-block-home-link\"><a class=\"wp-block-home-link__conte"
                    + "nt wp-block-navigation-item__content\" href=\"{home}\" rel=\"home\" >Home</a></li>"
                    + "[true]<li class=\"wp-block-navigation-item wp-block-home-link\"><a class=\"wp-block-home-link__cont"
                    + "ent wp-block-navigation-item__content\" href=\"{home}\" rel=\"home\"  target=\"_blank\">Home</a></li>"
                    + "[list]<li class=\"wp-block-navigation-item wp-block-home-link\"><a class=\"wp-block-home-link__cont"
                    + "ent wp-block-navigation-item__content\" href=\"{home}\" rel=\"home\" >Home</a></li>"
                    + "[obj]<li class=\"wp-block-navigation-item wp-block-home-link\"><a class=\"wp-block-home-link__conte"
                    + "nt wp-block-navigation-item__content\" href=\"{home}\" rel=\"home\" >Home</a></li>"
                    + "[end]";

    /** WordPress's output. */
    private static final String X_HOME_DESC =
            "[s37]<li class=\"wp-block-navigation-item wp-block-home-link\"><a class=\"wp-block-home-link__conte"
                    + "nt wp-block-navigation-item__content\" href=\"{home}\" rel=\"home\" >Home<span class=\"wp-block-naviga"
                    + "tion-item__description\">3.7</span></a></li>"
                    + "[e1]<li class=\"wp-block-navigation-item wp-block-home-link\"><a class=\"wp-block-home-link__conten"
                    + "t wp-block-navigation-item__content\" href=\"{home}\" rel=\"home\" >Home<span class=\"wp-block-navigat"
                    + "ion-item__description\">1e1</span></a></li>"
                    + "[sp7]<li class=\"wp-block-navigation-item wp-block-home-link\"><a class=\"wp-block-home-link__conte"
                    + "nt wp-block-navigation-item__content\" href=\"{home}\" rel=\"home\" >Home<span class=\"wp-block-naviga"
                    + "tion-item__description\"> 7</span></a></li>"
                    + "[abc]<li class=\"wp-block-navigation-item wp-block-home-link\"><a class=\"wp-block-home-link__conte"
                    + "nt wp-block-navigation-item__content\" href=\"{home}\" rel=\"home\" >Home<span class=\"wp-block-naviga"
                    + "tion-item__description\">7abc</span></a></li>"
                    + "[neg0]<li class=\"wp-block-navigation-item wp-block-home-link\"><a class=\"wp-block-home-link__cont"
                    + "ent wp-block-navigation-item__content\" href=\"{home}\" rel=\"home\" >Home</a></li>"
                    + "[max]<li class=\"wp-block-navigation-item wp-block-home-link\"><a class=\"wp-block-home-link__conte"
                    + "nt wp-block-navigation-item__content\" href=\"{home}\" rel=\"home\" >Home</a></li>"
                    + "[max1]<li class=\"wp-block-navigation-item wp-block-home-link\"><a class=\"wp-block-home-link__cont"
                    + "ent wp-block-navigation-item__content\" href=\"{home}\" rel=\"home\" >Home</a></li>"
                    + "[inf]<li class=\"wp-block-navigation-item wp-block-home-link\"><a class=\"wp-block-home-link__conte"
                    + "nt wp-block-navigation-item__content\" href=\"{home}\" rel=\"home\" >Home</a></li>"
                    + "[true]<li class=\"wp-block-navigation-item wp-block-home-link\"><a class=\"wp-block-home-link__cont"
                    + "ent wp-block-navigation-item__content\" href=\"{home}\" rel=\"home\" >Home</a></li>"
                    + "[list]<li class=\"wp-block-navigation-item wp-block-home-link\"><a class=\"wp-block-home-link__cont"
                    + "ent wp-block-navigation-item__content\" href=\"{home}\" rel=\"home\" >Home</a></li>"
                    + "[obj]<li class=\"wp-block-navigation-item wp-block-home-link\"><a class=\"wp-block-home-link__conte"
                    + "nt wp-block-navigation-item__content\" href=\"{home}\" rel=\"home\" >Home</a></li>"
                    + "[end]";

    /** WordPress's output. */
    private static final String X_CLOSE_MODE =
            "[s37]<button class=\"wp-block-navigation-overlay-close\" type=\"button\" aria-label=\"Close\" ><svg xm"
                    + "lns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 24 24\" width=\"24\" height=\"24\" aria-hidden=\"true\" f"
                    + "ocusable=\"false\"><path d=\"M13 11.8l6.1-6.3-1.1-1-6.1 6.2-6.1-6.2-1.1 1 6.1 6.3-6.5 6.7 1.1 1 6.5"
                    + "-6.6 6.5 6.6 1.1-1z\" /></svg></button>"
                    + "[e1]<button class=\"wp-block-navigation-overlay-close\" type=\"button\" aria-label=\"Close\" ><svg xml"
                    + "ns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 24 24\" width=\"24\" height=\"24\" aria-hidden=\"true\" fo"
                    + "cusable=\"false\"><path d=\"M13 11.8l6.1-6.3-1.1-1-6.1 6.2-6.1-6.2-1.1 1 6.1 6.3-6.5 6.7 1.1 1 6.5-"
                    + "6.6 6.5 6.6 1.1-1z\" /></svg></button>"
                    + "[sp7]<button class=\"wp-block-navigation-overlay-close\" type=\"button\" aria-label=\"Close\" ><svg xm"
                    + "lns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 24 24\" width=\"24\" height=\"24\" aria-hidden=\"true\" f"
                    + "ocusable=\"false\"><path d=\"M13 11.8l6.1-6.3-1.1-1-6.1 6.2-6.1-6.2-1.1 1 6.1 6.3-6.5 6.7 1.1 1 6.5"
                    + "-6.6 6.5 6.6 1.1-1z\" /></svg></button>"
                    + "[abc]<button class=\"wp-block-navigation-overlay-close\" type=\"button\" aria-label=\"Close\" ><svg xm"
                    + "lns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 24 24\" width=\"24\" height=\"24\" aria-hidden=\"true\" f"
                    + "ocusable=\"false\"><path d=\"M13 11.8l6.1-6.3-1.1-1-6.1 6.2-6.1-6.2-1.1 1 6.1 6.3-6.5 6.7 1.1 1 6.5"
                    + "-6.6 6.5 6.6 1.1-1z\" /></svg></button>"
                    + "[neg0]<button class=\"wp-block-navigation-overlay-close\" type=\"button\" aria-label=\"Close\" ><svg x"
                    + "mlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 24 24\" width=\"24\" height=\"24\" aria-hidden=\"true\" "
                    + "focusable=\"false\"><path d=\"M13 11.8l6.1-6.3-1.1-1-6.1 6.2-6.1-6.2-1.1 1 6.1 6.3-6.5 6.7 1.1 1 6."
                    + "5-6.6 6.5 6.6 1.1-1z\" /></svg></button>"
                    + "[max]<button class=\"wp-block-navigation-overlay-close\" type=\"button\" aria-label=\"Close\" ><svg xm"
                    + "lns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 24 24\" width=\"24\" height=\"24\" aria-hidden=\"true\" f"
                    + "ocusable=\"false\"><path d=\"M13 11.8l6.1-6.3-1.1-1-6.1 6.2-6.1-6.2-1.1 1 6.1 6.3-6.5 6.7 1.1 1 6.5"
                    + "-6.6 6.5 6.6 1.1-1z\" /></svg></button>"
                    + "[max1]<button class=\"wp-block-navigation-overlay-close\" type=\"button\" aria-label=\"Close\" ><svg x"
                    + "mlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 24 24\" width=\"24\" height=\"24\" aria-hidden=\"true\" "
                    + "focusable=\"false\"><path d=\"M13 11.8l6.1-6.3-1.1-1-6.1 6.2-6.1-6.2-1.1 1 6.1 6.3-6.5 6.7 1.1 1 6."
                    + "5-6.6 6.5 6.6 1.1-1z\" /></svg></button>"
                    + "[inf]<button class=\"wp-block-navigation-overlay-close\" type=\"button\" aria-label=\"Close\" ><svg xm"
                    + "lns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 24 24\" width=\"24\" height=\"24\" aria-hidden=\"true\" f"
                    + "ocusable=\"false\"><path d=\"M13 11.8l6.1-6.3-1.1-1-6.1 6.2-6.1-6.2-1.1 1 6.1 6.3-6.5 6.7 1.1 1 6.5"
                    + "-6.6 6.5 6.6 1.1-1z\" /></svg></button>"
                    + "[true]<button class=\"wp-block-navigation-overlay-close\" type=\"button\" aria-label=\"Close\" ><svg x"
                    + "mlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 24 24\" width=\"24\" height=\"24\" aria-hidden=\"true\" "
                    + "focusable=\"false\"><path d=\"M13 11.8l6.1-6.3-1.1-1-6.1 6.2-6.1-6.2-1.1 1 6.1 6.3-6.5 6.7 1.1 1 6."
                    + "5-6.6 6.5 6.6 1.1-1z\" /></svg></button>"
                    + "[list]<button class=\"wp-block-navigation-overlay-close\" type=\"button\" aria-label=\"Close\" ><svg x"
                    + "mlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 24 24\" width=\"24\" height=\"24\" aria-hidden=\"true\" "
                    + "focusable=\"false\"><path d=\"M13 11.8l6.1-6.3-1.1-1-6.1 6.2-6.1-6.2-1.1 1 6.1 6.3-6.5 6.7 1.1 1 6."
                    + "5-6.6 6.5 6.6 1.1-1z\" /></svg></button>"
                    + "[obj]<button class=\"wp-block-navigation-overlay-close\" type=\"button\" aria-label=\"Close\" ><svg xm"
                    + "lns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 24 24\" width=\"24\" height=\"24\" aria-hidden=\"true\" f"
                    + "ocusable=\"false\"><path d=\"M13 11.8l6.1-6.3-1.1-1-6.1 6.2-6.1-6.2-1.1 1 6.1 6.3-6.5 6.7 1.1 1 6.5"
                    + "-6.6 6.5 6.6 1.1-1z\" /></svg></button>"
                    + "[end]";

    /** WordPress's output. */
    private static final String X_CLOSE_TEXT =
            "[s37]<button class=\"wp-block-navigation-overlay-close\" type=\"button\"  ><svg xmlns=\"http://www.w3"
                    + ".org/2000/svg\" viewBox=\"0 0 24 24\" width=\"24\" height=\"24\" aria-hidden=\"true\" focusable=\"false\"><"
                    + "path d=\"M13 11.8l6.1-6.3-1.1-1-6.1 6.2-6.1-6.2-1.1 1 6.1 6.3-6.5 6.7 1.1 1 6.5-6.6 6.5 6.6 1.1-1"
                    + "z\" /></svg><span class=\"wp-block-navigation-overlay-close__text\">3.7</span></button>"
                    + "[e1]<button class=\"wp-block-navigation-overlay-close\" type=\"button\"  ><svg xmlns=\"http://www.w3."
                    + "org/2000/svg\" viewBox=\"0 0 24 24\" width=\"24\" height=\"24\" aria-hidden=\"true\" focusable=\"false\"><p"
                    + "ath d=\"M13 11.8l6.1-6.3-1.1-1-6.1 6.2-6.1-6.2-1.1 1 6.1 6.3-6.5 6.7 1.1 1 6.5-6.6 6.5 6.6 1.1-1z"
                    + "\" /></svg><span class=\"wp-block-navigation-overlay-close__text\">1e1</span></button>"
                    + "[sp7]<button class=\"wp-block-navigation-overlay-close\" type=\"button\"  ><svg xmlns=\"http://www.w3"
                    + ".org/2000/svg\" viewBox=\"0 0 24 24\" width=\"24\" height=\"24\" aria-hidden=\"true\" focusable=\"false\"><"
                    + "path d=\"M13 11.8l6.1-6.3-1.1-1-6.1 6.2-6.1-6.2-1.1 1 6.1 6.3-6.5 6.7 1.1 1 6.5-6.6 6.5 6.6 1.1-1"
                    + "z\" /></svg><span class=\"wp-block-navigation-overlay-close__text\"> 7</span></button>"
                    + "[abc]<button class=\"wp-block-navigation-overlay-close\" type=\"button\"  ><svg xmlns=\"http://www.w3"
                    + ".org/2000/svg\" viewBox=\"0 0 24 24\" width=\"24\" height=\"24\" aria-hidden=\"true\" focusable=\"false\"><"
                    + "path d=\"M13 11.8l6.1-6.3-1.1-1-6.1 6.2-6.1-6.2-1.1 1 6.1 6.3-6.5 6.7 1.1 1 6.5-6.6 6.5 6.6 1.1-1"
                    + "z\" /></svg><span class=\"wp-block-navigation-overlay-close__text\">7abc</span></button>"
                    + "[neg0]<button class=\"wp-block-navigation-overlay-close\" type=\"button\"  ><svg xmlns=\"http://www.w"
                    + "3.org/2000/svg\" viewBox=\"0 0 24 24\" width=\"24\" height=\"24\" aria-hidden=\"true\" focusable=\"false\">"
                    + "<path d=\"M13 11.8l6.1-6.3-1.1-1-6.1 6.2-6.1-6.2-1.1 1 6.1 6.3-6.5 6.7 1.1 1 6.5-6.6 6.5 6.6 1.1-"
                    + "1z\" /></svg><span class=\"wp-block-navigation-overlay-close__text\">Close</span></button>"
                    + "[max]<button class=\"wp-block-navigation-overlay-close\" type=\"button\"  ><svg xmlns=\"http://www.w3"
                    + ".org/2000/svg\" viewBox=\"0 0 24 24\" width=\"24\" height=\"24\" aria-hidden=\"true\" focusable=\"false\"><"
                    + "path d=\"M13 11.8l6.1-6.3-1.1-1-6.1 6.2-6.1-6.2-1.1 1 6.1 6.3-6.5 6.7 1.1 1 6.5-6.6 6.5 6.6 1.1-1"
                    + "z\" /></svg><span class=\"wp-block-navigation-overlay-close__text\">Close</span></button>"
                    + "[max1]<button class=\"wp-block-navigation-overlay-close\" type=\"button\"  ><svg xmlns=\"http://www.w"
                    + "3.org/2000/svg\" viewBox=\"0 0 24 24\" width=\"24\" height=\"24\" aria-hidden=\"true\" focusable=\"false\">"
                    + "<path d=\"M13 11.8l6.1-6.3-1.1-1-6.1 6.2-6.1-6.2-1.1 1 6.1 6.3-6.5 6.7 1.1 1 6.5-6.6 6.5 6.6 1.1-"
                    + "1z\" /></svg><span class=\"wp-block-navigation-overlay-close__text\">Close</span></button>"
                    + "[inf]<button class=\"wp-block-navigation-overlay-close\" type=\"button\"  ><svg xmlns=\"http://www.w3"
                    + ".org/2000/svg\" viewBox=\"0 0 24 24\" width=\"24\" height=\"24\" aria-hidden=\"true\" focusable=\"false\"><"
                    + "path d=\"M13 11.8l6.1-6.3-1.1-1-6.1 6.2-6.1-6.2-1.1 1 6.1 6.3-6.5 6.7 1.1 1 6.5-6.6 6.5 6.6 1.1-1"
                    + "z\" /></svg><span class=\"wp-block-navigation-overlay-close__text\">Close</span></button>"
                    + "[true]<button class=\"wp-block-navigation-overlay-close\" type=\"button\"  ><svg xmlns=\"http://www.w"
                    + "3.org/2000/svg\" viewBox=\"0 0 24 24\" width=\"24\" height=\"24\" aria-hidden=\"true\" focusable=\"false\">"
                    + "<path d=\"M13 11.8l6.1-6.3-1.1-1-6.1 6.2-6.1-6.2-1.1 1 6.1 6.3-6.5 6.7 1.1 1 6.5-6.6 6.5 6.6 1.1-"
                    + "1z\" /></svg><span class=\"wp-block-navigation-overlay-close__text\">Close</span></button>"
                    + "[list]<button class=\"wp-block-navigation-overlay-close\" type=\"button\"  ><svg xmlns=\"http://www.w"
                    + "3.org/2000/svg\" viewBox=\"0 0 24 24\" width=\"24\" height=\"24\" aria-hidden=\"true\" focusable=\"false\">"
                    + "<path d=\"M13 11.8l6.1-6.3-1.1-1-6.1 6.2-6.1-6.2-1.1 1 6.1 6.3-6.5 6.7 1.1 1 6.5-6.6 6.5 6.6 1.1-"
                    + "1z\" /></svg><span class=\"wp-block-navigation-overlay-close__text\">Close</span></button>"
                    + "[obj]<button class=\"wp-block-navigation-overlay-close\" type=\"button\"  ><svg xmlns=\"http://www.w3"
                    + ".org/2000/svg\" viewBox=\"0 0 24 24\" width=\"24\" height=\"24\" aria-hidden=\"true\" focusable=\"false\"><"
                    + "path d=\"M13 11.8l6.1-6.3-1.1-1-6.1 6.2-6.1-6.2-1.1 1 6.1 6.3-6.5 6.7 1.1 1 6.5-6.6 6.5 6.6 1.1-1"
                    + "z\" /></svg><span class=\"wp-block-navigation-overlay-close__text\">Close</span></button>"
                    + "[end]";

    /** WordPress's output. */
    private static final String X_NUL =
            "[0]<li class=\"wp-block-navigation-item wp-block-home-link\"><a class=\"wp-block-home-link__content"
                    + " wp-block-navigation-item__content\" href=\"{home}\" rel=\"home\" >a<b>b</b><span class=\"wp-block-nav"
                    + "igation-item__description\">d</span></a></li>"
                    + "[1]<button class=\"wp-block-navigation-overlay-close\" type=\"button\"  ><span class=\"wp-block-navig"
                    + "ation-overlay-close__text\">t</span></button>"
                    + "[2]<ul class=\"wp-block-page-list\"><li class=\"wp-block-pages-list__item has-child\"><a class=\"wp-b"
                    + "lock-pages-list__item__link\" href=\"{home}/?page_id={n}\">a<i>b</i></a><ul class=\"wp-block-navigat"
                    + "ion__submenu-container\"><li class=\"wp-block-pages-list__item \"><a class=\"wp-block-pages-list__it"
                    + "em__link\" href=\"{home}/?page_id={nk}\">nk</a></li></ul></li></ul>"
                    + "[end]"
                    + "[click]<ul class=\"wp-block-page-list\"><li class=\"wp-block-pages-list__item has-child wp-block-na"
                    + "vigation-item open-on-click\"><button aria-label=\"ab submenu\" class=\" wp-block-navigation-item__c"
                    + "ontent wp-block-navigation-submenu__toggle\" aria-expanded=\"false\">a<i>b</i></button><span class="
                    + "\"wp-block-page-list__submenu-icon wp-block-navigation__submenu-icon\"><svg xmlns=\"http://www.w3.o"
                    + "rg/2000/svg\" width=\"12\" height=\"12\" viewBox=\"0 0 12 12\" fill=\"none\" aria-hidden=\"true\" focusable"
                    + "=\"false\"><path d=\"M1.50002 4L6.00002 8L10.5 4\" stroke-width=\"1.5\"></path></svg></span><ul class="
                    + "\"wp-block-navigation__submenu-container\"><li class=\"wp-block-pages-list__item wp-block-navigatio"
                    + "n-item open-on-click \"><a class=\"wp-block-pages-list__item__link wp-block-navigation-item__conte"
                    + "nt\" href=\"{home}/?page_id={nk}\">nk</a></li></ul></li></ul>";
}
