package org.quarkword.coreblocks.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.node.TextNode;
import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.function.Supplier;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.blocks.BlockRendering;
import org.quarkword.persistence.Options;
import org.quarkword.persistence.SiteScope;
import org.quarkword.posts.LinkBuilder;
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
            PostFixtures.class,
            PostFixtures.Provisioner.class,
            Jdbc.class);

    private static final int MEGABYTE = 1 << 20;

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
    @DataSource("quarkword")
    AgroalDataSource dataSource;

    private final List<Runnable> undo = new ArrayList<>();

    @AfterEach
    void cleanUp() {
        for (int i = undo.size() - 1; i >= 0; i--) {
            undo.get(i).run();
        }
        undo.clear();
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

    // ---- helpers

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
}
