package org.quarkword.theme.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.BooleanNode;
import com.fasterxml.jackson.databind.node.IntNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.node.TextNode;
import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.security.identity.CurrentIdentityAssociation;
import io.quarkus.security.identity.SecurityIdentity;
import io.quarkus.security.runtime.QuarkusPrincipal;
import io.quarkus.security.runtime.QuarkusSecurityIdentity;
import io.quarkus.test.QuarkusExtensionTest;
import io.quarkus.test.common.http.TestHTTPResource;
import jakarta.inject.Inject;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;
import javax.imageio.ImageIO;
import org.jboss.shrinkwrap.api.asset.StringAsset;
import org.jboss.shrinkwrap.api.spec.JavaArchive;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.core.PostId;
import org.quarkword.core.SiteId;
import org.quarkword.core.UserId;
import org.quarkword.media.Media;
import org.quarkword.media.MediaSnapshot;
import org.quarkword.media.Upload;
import org.quarkword.multisite.NewSite;
import org.quarkword.multisite.Sites;
import org.quarkword.persistence.SiteScope;
import org.quarkword.persistence.runtime.OptionWrites;
import org.quarkword.posts.PostType;
import org.quarkword.posts.PreviewSessions;
import org.quarkword.security.QuarkWordPrincipal;
import org.quarkword.security.SystemIdentity;
import org.quarkword.taxonomy.Taxonomy;

/**
 * The link run of WordPress 7.1.3's {@code wp_head} on front-end pages, on both databases: the REST API links, the
 * canonical link and the shortlink, the site icon tags, and the custom logo and custom background styles. Each
 * expected value is the bytes WordPress printed for the same theme, rows and request, with WordPress's own feed links
 * and design non-goals (RSD, generator, oEmbed, emoji, admin bar) taken out of its page, and with this test's host as
 * {@code {H}}, its ids as {@code {first}}, {@code {about}}, ... and an uploaded file's address without its extension as
 * {@code {F}}.
 *
 * <p>Pages are real front-end requests of sites with {@code /%year%/%monthnum%/%day%/%postname%/} permalinks, on
 * {@code qwshellq} (a classic Qute theme) and {@code qwcanvas} (a block theme), which print the same links. The theme
 * support styles use this test's copies of those themes with other declarations: {@code qwshellqlogo} (custom logo
 * {@code header-text}), {@code qwshellqlogox} (header-text classes with markup and a space, no {@code html5}),
 * {@code qwshellqlogoh} (with {@code custom-header}), {@code qwshellqbg} (custom background), {@code qwshellqbgd} (a
 * default colour and image), {@code qwshellqbgp} (other position, size, repeat and attachment defaults) and
 * {@code qwcanvasx} (both supports on the block theme). A redirect is followed once; a viewer logs in with a preview
 * session cookie.
 */
class LinkTagsDbTest {

    static final String JAR_THEMES = "src/test/resources/jar-themes/";
    static final String THEMES = "META-INF/quarkword/themes/";
    static final String SINGLE = "/2026/01/05/first-post/";
    static final String REST = "<link rel=\"https://api.w.org/\" href=\"{H}/wp-json/\" />";
    static final String SHELL_STYLE = "{\"handle\":\"qwshellq-style\",\"src\":\"style.css\"}";

    /** The custom logo styles hiding {@code .site-title}. */
    static final String LOGO_TITLE = "\t\t<!-- Custom Logo: hide header text -->\n\t\t<style id=\"custom-logo-css\">\n"
            + "\t\t\t.site-title {\n\t\t\t\tposition: absolute;\n\t\t\t\tclip-path: inset(50%);\n\t\t\t}\n"
            + "\t\t</style>\n\t\t";

    /** The custom background element around {@code body.custom-background { ... }}. */
    static final String BG_OPEN = "<style id=\"custom-background-css\">\nbody.custom-background { ";

    static final String BG_CLOSE = " }\n</style>\n";

    /** The image settings an image takes with WordPress's defaults. */
    static final String BG_DEFAULTS = " background-position: left top; background-size: auto;"
            + " background-repeat: repeat; background-attachment: scroll;";

    @RegisterExtension
    static final QuarkusExtensionTest app = ThemeApp.with(
                    LinkTagsDbTest::themes,
                    LinkTagsDbTest.class,
                    Jdbc.class,
                    RawHttp.class,
                    GenreTaxonomy.class,
                    BookType.class,
                    RestBaseType.class,
                    HiddenType.class)
            .overrideConfigKey("quarkword.theme.default", "qwshellq");

    /** {@code qwcanvas} and {@code qwshellq} copied whole, and their copies with the declarations of the class. */
    static void themes(JavaArchive jar) {
        copy(jar, "qwcanvas", "qwcanvas", true);
        copy(jar, "qwshellq", "qwshellq", true);
        copy(jar, "qwcanvas", "qwcanvasx", false);
        declare(
                jar,
                "qwcanvasx",
                "{\"version\":1,\"supports\":[[\"custom-logo\",{\"header-text\":[\"site-title\"]}],"
                        + "[\"custom-background\"]],\"styles\":[{\"handle\":\"qwcanvas-style\",\"src\":\"style.css\","
                        + "\"path\":true}]}");
        Map<String, String> shells = new LinkedHashMap<>();
        shells.put(
                "qwshellqlogo",
                "[[\"title-tag\"],[\"post-thumbnails\"],[\"custom-logo\",{\"height\":60,\"width\":200,"
                        + "\"unlink-homepage-logo\":true,\"header-text\":[\"site-title\"]}],[\"html5\",[\"search-form\","
                        + "\"comment-form\",\"comment-list\",\"gallery\",\"caption\",\"style\",\"script\","
                        + "\"navigation-widgets\"]]]");
        shells.put(
                "qwshellqlogox",
                "[[\"title-tag\"],[\"custom-logo\",{\"header-text\":[\"site-title\","
                        + "\"\\\"><script>x</script>\",\"a b\",\"site-description\"]}]]");
        shells.put(
                "qwshellqlogoh",
                "[[\"title-tag\"],[\"custom-logo\",{\"header-text\":[\"site-title\"]}],[\"custom-header\"],"
                        + "[\"html5\",[\"style\",\"script\"]]]");
        shells.put("qwshellqbg", "[[\"title-tag\"],[\"custom-background\"],[\"html5\",[\"style\",\"script\"]]]");
        shells.put(
                "qwshellqbgd",
                "[[\"title-tag\"],[\"custom-background\",{\"default-color\":\"eeeeee\","
                        + "\"default-image\":\"%s/bg.png\"}]]");
        shells.put(
                "qwshellqbgp",
                "[[\"title-tag\"],[\"custom-background\",{\"default-position-x\":\"right\","
                        + "\"default-position-y\":\"bottom\",\"default-size\":\"cover\",\"default-repeat\":"
                        + "\"no-repeat\",\"default-attachment\":\"fixed\"}],[\"html5\",[\"style\",\"script\"]]]");
        shells.forEach((theme, supports) -> {
            copy(jar, "qwshellq", theme, false);
            declare(jar, theme, "{\"version\":1,\"supports\":" + supports + ",\"styles\":[" + SHELL_STYLE + "]}");
        });
    }

    private static void copy(JavaArchive jar, String from, String to, boolean declaration) {
        Path root = Path.of(JAR_THEMES + from);
        try (Stream<Path> files = Files.walk(root)) {
            files.filter(Files::isRegularFile).forEach(file -> {
                String name = root.relativize(file).toString();
                if (declaration || !name.equals("quarkword-theme.json")) {
                    jar.addAsResource(file.toFile(), THEMES + to + "/" + name);
                }
            });
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static void declare(JavaArchive jar, String theme, String json) {
        jar.addAsResource(new StringAsset(json), THEMES + theme + "/quarkword-theme.json");
    }

    /** A public taxonomy on posts, in the REST API. */
    @Taxonomy(
            key = "genre",
            objectTypes = {"post"},
            singularName = "Genre",
            restBase = "genre")
    static final class GenreTaxonomy {}

    /** A public type with an archive, in the REST API. */
    @PostType(
            key = "book",
            name = "Books & Co",
            publicly = true,
            hasArchive = true,
            singularName = "Book",
            restBase = "book")
    static final class BookType {}

    /** A public type in the REST API under another base. */
    @PostType(key = "rb", name = "R", publicly = true, restBase = "rbs")
    static final class RestBaseType {}

    /** A public type not in the REST API. */
    @PostType(key = "hid", name = "H", publicly = true)
    static final class HiddenType {}

    @TestHTTPResource("/")
    URL server;

    @Inject
    @DataSource("quarkword")
    AgroalDataSource dataSource;

    @Inject
    Sites sites;

    @Inject
    SiteScope scope;

    @Inject
    OptionWrites options;

    @Inject
    SystemIdentity system;

    @Inject
    Media media;

    @Inject
    PreviewSessions previews;

    @Inject
    CurrentIdentityAssociation identities;

    @Test
    void restLinksPerResource() throws Exception {
        for (String theme : List.of("qwshellq", "qwcanvas")) {
            Site site = site(theme);
            site.option("wp_attachment_pages_enabled", TextNode.valueOf("1"));
            Jdbc.update(dataSource, "update qw_post set parent_id = ? where id = ?", site.first.value(), site.image);
            site.ids.put("genre", site.term("genre", "Sci &amp; Fi", "scifi"));
            site.assign(site.first, site.ids.get("genre"));
            site.ids.put(
                    "dune",
                    site.post("book", "dune", "Dune", "2026-01-08T09:00:00Z", "", "publish")
                            .value());
            site.ids.put(
                    "r1",
                    site.post("rb", "r1", "R1", "2026-01-08T09:00:00Z", "", "publish")
                            .value());
            site.ids.put(
                    "h1",
                    site.post("hid", "h1", "H1", "2026-01-08T09:00:00Z", "", "publish")
                            .value());
            Map<String, String> runs = new LinkedHashMap<>();
            runs.put("/", REST);
            runs.put(
                    SINGLE,
                    REST + alt("posts/{first}") + "<link rel=\"canonical\" href=\"{H}/2026/01/05/first-post/\" />\n"
                            + "<link rel='shortlink' href='{H}/?p={first}' />\n");
            runs.put(
                    "/about/",
                    REST + alt("pages/{about}") + "<link rel=\"canonical\" href=\"{H}/about/\" />\n"
                            + "<link rel='shortlink' href='{H}/?p={about}' />\n");
            runs.put(
                    "/about/team/",
                    REST + alt("pages/{team}") + "<link rel=\"canonical\" href=\"{H}/about/team/\" />\n"
                            + "<link rel='shortlink' href='{H}/?p={team}' />\n");
            runs.put(
                    SINGLE + site.imageSlug + "/",
                    REST + alt("media/{image}") + "<link rel=\"canonical\" href=\"{H}/2026/01/05/first-post/"
                            + site.imageSlug + "/\" />\n<link rel='shortlink' href='{H}/?p={image}' />\n");
            runs.put("/category/news/", REST + alt("categories/{news}"));
            runs.put("/tag/featured/", REST + alt("tags/{featured}"));
            runs.put("/author/jane/", REST + alt("users/{jane}"));
            runs.put("/genre/scifi/", REST + alt("genre/{genre}"));
            runs.put("/2026/", REST);
            runs.put("/2026/01/", REST);
            runs.put("/2026/01/05/", REST);
            runs.put("/?s=post", REST);
            runs.put("/?s=zzzz", REST);
            runs.put("/nope/", REST);
            // a post type archive has no REST route
            runs.put("/book/", REST);
            runs.put(
                    "/book/dune/",
                    REST + alt("book/{dune}") + "<link rel=\"canonical\" href=\"{H}/book/dune/\" />\n"
                            + "<link rel='shortlink' href='{H}/?p={dune}' />\n");
            runs.put(
                    "/rb/r1/",
                    REST + alt("rbs/{r1}") + "<link rel=\"canonical\" href=\"{H}/rb/r1/\" />\n"
                            + "<link rel='shortlink' href='{H}/?p={r1}' />\n");
            // a type not in the REST API has no route, and still its canonical link and shortlink
            runs.put(
                    "/hid/h1/",
                    REST + "<link rel=\"canonical\" href=\"{H}/hid/h1/\" />\n"
                            + "<link rel='shortlink' href='{H}/?p={h1}' />\n");
            // a protected post, locked: the links do not depend on the password
            runs.put(
                    "/2026/01/06/secret/",
                    REST + alt("posts/{secret}") + "<link rel=\"canonical\" href=\"{H}/2026/01/06/secret/\" />\n"
                            + "<link rel='shortlink' href='{H}/?p={secret}' />\n");
            for (Map.Entry<String, String> row : runs.entrySet()) {
                assertThat(linkRun(site.page(row.getKey(), "")))
                        .as("%s %s", theme, row.getKey())
                        .isEqualTo(site.expand(row.getValue()));
            }
            // the static front page has the home as its canonical link and shortlink; the posts page has no route
            site.option("show_on_front", TextNode.valueOf("page"));
            site.option("page_on_front", IntNode.valueOf((int)
                    site.ids.get("contact").longValue()));
            site.option("page_for_posts", IntNode.valueOf((int)
                    site.ids.get("about").longValue()));
            assertThat(linkRun(site.page("/", "")))
                    .as("%s static front", theme)
                    .isEqualTo(site.expand(REST + alt("pages/{contact}") + "<link rel=\"canonical\" href=\"{H}/\" />\n"
                            + "<link rel='shortlink' href='{H}/' />\n"));
            // the static front page asked for as a later list page: its content page 2 is the canonical link
            assertThat(linkRun(site.page("/page/2/", "")))
                    .as("%s static front, later page", theme)
                    .isEqualTo(
                            site.expand(REST + alt("pages/{contact}") + "<link rel=\"canonical\" href=\"{H}/2/\" />\n"
                                    + "<link rel='shortlink' href='{H}/' />\n"));
            assertThat(linkRun(site.page("/about/", "")))
                    .as("%s posts page", theme)
                    .isEqualTo(site.expand(REST));
            // an attachment whose parent is in the trash without a saved status before trashing reads as published
            Jdbc.update(dataSource, "update qw_post set status = 'trash' where id = ?", site.first.value());
            assertThat(linkRun(site.page("/?attachment_id=" + site.image, "")))
                    .as("%s attachment of a trashed parent", theme)
                    .isEqualTo(site.expand(REST + alt("media/{image}")
                            + "<link rel=\"canonical\" href=\"{H}/?attachment_id={image}\" />\n"
                            + "<link rel='shortlink' href='{H}/?p={image}' />\n"));
        }
    }

    @Test
    void canonicalAndShortlink() throws Exception {
        for (String theme : List.of("qwshellq", "qwcanvas")) {
            Site site = site(theme);
            String single = "<link rel=\"canonical\" href=\"{H}/2026/01/05/first-post/\" />\n";
            // query arguments of the request are not kept
            assertThat(linkRun(site.page(SINGLE + "?foo=bar", "")))
                    .as(theme)
                    .isEqualTo(site.expand(
                            REST + alt("posts/{first}") + single + "<link rel='shortlink' href='{H}/?p={first}' />\n"));
            // content pages of a paginated post
            site.ids.put(
                    "pp",
                    site.post(
                                    "post",
                                    "pp",
                                    "Paged post",
                                    "2026-01-08T09:00:00Z",
                                    "<p>one</p>\n<!--nextpage-->\n<p>two</p>",
                                    "publish")
                            .value());
            assertThat(linkRun(site.page("/2026/01/08/pp/2/", "")))
                    .as(theme)
                    .isEqualTo(site.expand(REST + alt("posts/{pp}")
                            + "<link rel=\"canonical\" href=\"{H}/2026/01/08/pp/2/\" />\n"
                            + "<link rel='shortlink' href='{H}/?p={pp}' />\n"));
            assertThat(linkRun(site.page("/2026/01/08/pp/", "")))
                    .as(theme)
                    .isEqualTo(site.expand(REST + alt("posts/{pp}")
                            + "<link rel=\"canonical\" href=\"{H}/2026/01/08/pp/\" />\n"
                            + "<link rel='shortlink' href='{H}/?p={pp}' />\n"));
            // a draft preview and a private post have a shortlink but no canonical link
            assertThat(linkRun(site.page("/?p=" + site.ids.get("draft") + "&preview=true", site.loggedIn(site.admin))))
                    .as(theme)
                    .isEqualTo(site.expand(
                            REST + alt("posts/{draft}") + "<link rel='shortlink' href='{H}/?p={draft}' />\n"));
            site.ids.put(
                    "hush",
                    site.post("post", "hush", "Hush", "2026-01-08T09:00:00Z", "", "private")
                            .value());
            assertThat(linkRun(site.page("/2026/01/08/hush/", site.loggedIn(site.admin))))
                    .as(theme)
                    .isEqualTo(site.expand(
                            REST + alt("posts/{hush}") + "<link rel='shortlink' href='{H}/?p={hush}' />\n"));
            // a site asking search engines not to index it prints the same links
            system.call(() -> sites.setPublic(site.id, 0));
            assertThat(linkRun(site.page(SINGLE, "")))
                    .as(theme)
                    .isEqualTo(site.expand(
                            REST + alt("posts/{first}") + single + "<link rel='shortlink' href='{H}/?p={first}' />\n"));
            system.call(() -> sites.setPublic(site.id, 1));
            // plain permalinks: the REST API under index.php, query-string links, the page argument escaped
            site.option("permalink_structure", TextNode.valueOf(""));
            String plainRest = "<link rel=\"https://api.w.org/\" href=\"{H}/index.php?rest_route=/\" />";
            String plainAlt =
                    "<link rel=\"alternate\" title=\"JSON\" type=\"application/json\" href=\"{H}/index.php?rest_route=";
            assertThat(linkRun(site.page("/?p=" + site.first.value(), "")))
                    .as(theme)
                    .isEqualTo(site.expand(plainRest + plainAlt + "/wp/v2/posts/{first}\" />"
                            + "<link rel=\"canonical\" href=\"{H}/?p={first}\" />\n"
                            + "<link rel='shortlink' href='{H}/?p={first}' />\n"));
            assertThat(linkRun(site.page("/?page_id=" + site.ids.get("about"), "")))
                    .as(theme)
                    .isEqualTo(site.expand(plainRest + plainAlt + "/wp/v2/pages/{about}\" />"
                            + "<link rel=\"canonical\" href=\"{H}/?page_id={about}\" />\n"
                            + "<link rel='shortlink' href='{H}/?p={about}' />\n"));
            assertThat(linkRun(site.page("/?cat=" + site.ids.get("news"), "")))
                    .as(theme)
                    .isEqualTo(site.expand(plainRest + plainAlt + "/wp/v2/categories/{news}\" />"));
            assertThat(linkRun(site.page("/", ""))).as(theme).isEqualTo(site.expand(plainRest));
            assertThat(linkRun(site.page("/?p=" + site.ids.get("pp") + "&page=2", "")))
                    .as(theme)
                    .isEqualTo(site.expand(plainRest + plainAlt + "/wp/v2/posts/{pp}\" />"
                            + "<link rel=\"canonical\" href=\"{H}/?p={pp}&#038;page=2\" />\n"
                            + "<link rel='shortlink' href='{H}/?p={pp}' />\n"));
        }
    }

    @Test
    void lineJoins() throws Exception {
        for (String theme : List.of("qwshellq", "qwcanvas")) {
            Site site = site(theme);
            // the REST links end without a line feed: the canonical link follows on their line
            assertThat(site.page(SINGLE, ""))
                    .as(theme)
                    .contains(site.expand("/wp-json/wp/v2/posts/{first}\" /><link rel=\"canonical\" href=\"{H}/2026"));
            // on an archive the next item of the head joins the REST root link: the end of the head, or the site icon
            assertThat(site.page("/category/news/", ""))
                    .as(theme)
                    .contains(site.expand("/wp-json/wp/v2/categories/{news}\" /></head>"));
            assertThat(site.page("/2026/01/", "")).as(theme).contains(site.expand(REST + "</head>"));
            site.option("site_icon", IntNode.valueOf((int) site.image));
            assertThat(site.page("/2026/01/", ""))
                    .as(theme)
                    .contains(site.expand(REST + "<link rel=\"icon\" href=\"{H}/"));
        }
    }

    @Test
    void siteIcon() throws Exception {
        for (String theme : List.of("qwshellq", "qwcanvas")) {
            Site site = site(theme);
            // no icon
            assertThat(icon(site.page("/", ""))).as(theme).isEmpty();
            // the best size of each box: the thumbnail for 32, the medium size for the others
            MediaSnapshot square = site.jpeg("icon.jpg", 400, 400, true);
            site.option("site_icon", IntNode.valueOf((int) square.post().id().value()));
            String squareIcon = "<link rel=\"icon\" href=\"{F}-150x150.jpg\" sizes=\"32x32\" />\n"
                    + "<link rel=\"icon\" href=\"{F}-300x300.jpg\" sizes=\"192x192\" />\n"
                    + "<link rel=\"apple-touch-icon\" href=\"{F}-300x300.jpg\" />\n"
                    + "<meta name=\"msapplication-TileImage\" content=\"{F}-300x300.jpg\" />\n";
            for (String path : List.of("/", SINGLE, "/nope/")) {
                assertThat(icon(site.page(path, ""))).as("%s %s", theme, path).isEqualTo(file(square, squareIcon));
            }
            // a wide image: the cropped thumbnail fits 32 pixels square, no size fits the larger boxes
            MediaSnapshot wide = site.jpeg("wide.jpg", 400, 200, true);
            site.option("site_icon", IntNode.valueOf((int) wide.post().id().value()));
            assertThat(icon(site.page("/", "")))
                    .as(theme)
                    .isEqualTo(file(
                            wide,
                            "<link rel=\"icon\" href=\"{F}-150x150.jpg\" sizes=\"32x32\" />\n"
                                    + "<link rel=\"icon\" href=\"{F}.jpg\" sizes=\"192x192\" />\n"
                                    + "<link rel=\"apple-touch-icon\" href=\"{F}.jpg\" />\n"
                                    + "<meta name=\"msapplication-TileImage\" content=\"{F}.jpg\" />\n"));
            // an image without smaller sizes: its full file for every box
            MediaSnapshot plain = site.jpeg("plain.jpg", 400, 400, false);
            site.option("site_icon", IntNode.valueOf((int) plain.post().id().value()));
            assertThat(icon(site.page("/", "")))
                    .as(theme)
                    .isEqualTo(file(
                            plain,
                            "<link rel=\"icon\" href=\"{F}.jpg\" sizes=\"32x32\" />\n"
                                    + "<link rel=\"icon\" href=\"{F}.jpg\" sizes=\"192x192\" />\n"
                                    + "<link rel=\"apple-touch-icon\" href=\"{F}.jpg\" />\n"
                                    + "<meta name=\"msapplication-TileImage\" content=\"{F}.jpg\" />\n"));
            // the option is read as PHP's (int) reads it: a leading number names the attachment
            site.rawOption("site_icon", "\"" + square.post().id().value() + "abc\"");
            assertThat(icon(site.page("/", ""))).as(theme).isEqualTo(file(square, squareIcon));
            // nothing for a text, a negative number, a page, a deleted attachment, a PDF or another site's image
            site.rawOption("site_icon", "\"abc\"");
            assertThat(icon(site.page("/", ""))).as(theme).isEmpty();
            site.rawOption("site_icon", "-" + square.post().id().value());
            assertThat(icon(site.page("/", ""))).as(theme).isEmpty();
            site.option("site_icon", IntNode.valueOf((int) site.ids.get("about").longValue()));
            assertThat(icon(site.page("/", ""))).as(theme).isEmpty();
            MediaSnapshot gone = site.jpeg("gone.jpg", 400, 400, false);
            site.delete(gone);
            site.option("site_icon", IntNode.valueOf((int) gone.post().id().value()));
            assertThat(icon(site.page("/", ""))).as(theme).isEmpty();
            MediaSnapshot pdf = site.pdf();
            site.option("site_icon", IntNode.valueOf((int) pdf.post().id().value()));
            assertThat(icon(site.page("/", ""))).as(theme).isEmpty();
            Site other = site(theme);
            site.option("site_icon", IntNode.valueOf((int) other.image));
            assertThat(icon(site.page("/", ""))).as(theme).isEmpty();
            assertThat(site.page("/", "")).as(theme).doesNotContain(other.domain);
        }
    }

    @Test
    void classicSupportStyles() throws Exception {
        // the custom logo styles: header text hidden by a false header_text mod
        Site logo = site("qwshellqlogo");
        assertThat(linkRun(logo.page("/", ""))).isEqualTo(logo.expand(REST));
        logo.mod("header_text", IntNode.valueOf(1));
        assertThat(linkRun(logo.page("/", ""))).isEqualTo(logo.expand(REST));
        logo.mod("header_text", IntNode.valueOf(0));
        assertThat(linkRun(logo.page("/", ""))).isEqualTo(logo.expand(REST + LOGO_TITLE));
        assertThat(linkRun(logo.page(SINGLE, "")))
                .isEqualTo(logo.expand(REST + alt("posts/{first}")
                        + "<link rel=\"canonical\" href=\"{H}/2026/01/05/first-post/\" />\n"
                        + "<link rel='shortlink' href='{H}/?p={first}' />\n" + LOGO_TITLE));
        logo.mod("header_text", TextNode.valueOf(""));
        assertThat(linkRun(logo.page("/", ""))).isEqualTo(logo.expand(REST + LOGO_TITLE));
        // the site icon follows the styles' last two tabs
        logo.option("site_icon", IntNode.valueOf((int) logo.image));
        assertThat(logo.page("/", "")).contains("\t\t</style>\n\t\t<link rel=\"icon\" href=\"");
        // each class through sanitize_html_class, and no type attribute without html5 styles
        Site hostile = site("qwshellqlogox");
        hostile.mod("header_text", IntNode.valueOf(0));
        assertThat(linkRun(hostile.page("/", "")))
                .isEqualTo(hostile.expand(REST + "\t\t<!-- Custom Logo: hide header text -->\n"
                        + "\t\t<style id=\"custom-logo-css\">\n"
                        + "\t\t\t.site-title, .scriptxscript, .ab, .site-description {\n"
                        + "\t\t\t\tposition: absolute;\n\t\t\t\tclip-path: inset(50%);\n\t\t\t}\n\t\t</style>\n\t\t"));
        assertThat(hostile.page("/", "")).doesNotContain("<script>x");
        // none with custom-header's header text, nor without header-text classes
        Site header = site("qwshellqlogoh");
        header.mod("header_text", IntNode.valueOf(0));
        assertThat(linkRun(header.page("/", ""))).isEqualTo(header.expand(REST));
        Site shell = site("qwshellq");
        shell.mod("header_text", IntNode.valueOf(0));
        assertThat(linkRun(shell.page("/", ""))).isEqualTo(shell.expand(REST));

        // the custom background
        Site bg = site("qwshellqbg");
        assertThat(linkRun(bg.page("/", ""))).isEqualTo(bg.expand(REST));
        Map<JsonNode, String> colors = new LinkedHashMap<>();
        colors.put(TextNode.valueOf("ff0000"), "background-color: #ff0000;");
        colors.put(TextNode.valueOf("#00ff00"), "background-color: #00ff00;");
        colors.put(TextNode.valueOf("ABC"), "background-color: #ABC;");
        colors.put(TextNode.valueOf("#ggg"), "background-color: #ggg;");
        colors.put(IntNode.valueOf(123456), "background-color: #123456;");
        colors.put(
                TextNode.valueOf("f00;}</style><script>x</script>"),
                "background-color: f00;}\\3c\\2fstyle><script>x</script>;");
        colors.put(TextNode.valueOf("a</STYLE b<!--c</style"), "background-color: a\\3c\\2fSTYLE b<!--c\\3c\\2fstyle;");
        for (Map.Entry<JsonNode, String> color : colors.entrySet()) {
            bg.mod("background_color", color.getKey());
            assertThat(linkRun(bg.page("/", "")))
                    .as("colour %s", color.getKey())
                    .isEqualTo(bg.expand(REST + BG_OPEN + color.getValue() + BG_CLOSE));
        }
        assertThat(bg.page("/", "")).doesNotContain("</style><script>");
        bg.mod("background_color", BooleanNode.FALSE);
        Map<String, String> images = new LinkedHashMap<>();
        images.put(
                "http://example.org/wp-content/uploads/2026/01/sunset.png",
                "url(\"http://example.org/wp-content/uploads/2026/01/sunset.png\");");
        images.put("javascript:alert(1)", "url(\"\");");
        images.put("http://example.org/a\").png?x=<b>&y=1 2", "url(\"http://example.org/a).png?x=b&y=1%202\");");
        images.put("https://example.org/bg.png", "url(\"http://example.org/bg.png\");");
        images.put("ftp://example.org/bg.png", "url(\"http://example.org/bg.png\");");
        images.put("//cdn.example.org/bg.png", "url(\"http://cdn.example.org/bg.png\");");
        images.put("/wp-content/bg.png", "url(\"/wp-content/bg.png\");");
        images.put("  HTTPS://Example.org/x.png ", "url(\"http://Example.org/x.png\");");
        for (Map.Entry<String, String> image : images.entrySet()) {
            bg.mod("background_image", TextNode.valueOf(image.getKey()));
            assertThat(linkRun(bg.page("/", "")))
                    .as("image %s", image.getKey())
                    .isEqualTo(bg.expand(
                            REST + BG_OPEN + "background-image: " + image.getValue() + BG_DEFAULTS + BG_CLOSE));
        }
        // every image setting valid, then every one invalid (true included)
        bg.mod("background_color", TextNode.valueOf("abcdef"));
        bg.mod("background_image", TextNode.valueOf("http://example.org/bg.png"));
        bg.mod("background_position_x", TextNode.valueOf("center"));
        bg.mod("background_position_y", TextNode.valueOf("bottom"));
        bg.mod("background_size", TextNode.valueOf("cover"));
        bg.mod("background_repeat", TextNode.valueOf("no-repeat"));
        bg.mod("background_attachment", TextNode.valueOf("fixed"));
        assertThat(linkRun(bg.page("/", "")))
                .isEqualTo(bg.expand(REST + BG_OPEN + "background-color: #abcdef; background-image:"
                        + " url(\"http://example.org/bg.png\"); background-position: center bottom; background-size:"
                        + " cover; background-repeat: no-repeat; background-attachment: fixed;" + BG_CLOSE));
        bg.mod("background_color", BooleanNode.FALSE);
        bg.mod("background_position_x", TextNode.valueOf("middle"));
        bg.mod("background_position_y", BooleanNode.TRUE);
        bg.mod("background_size", IntNode.valueOf(0));
        bg.mod("background_repeat", TextNode.valueOf("bogus"));
        bg.mod("background_attachment", TextNode.valueOf("x"));
        assertThat(linkRun(bg.page("/", "")))
                .isEqualTo(bg.expand(REST + BG_OPEN + "background-image: url(\"http://example.org/bg.png\");"
                        + BG_DEFAULTS + BG_CLOSE));
        // the theme's defaults: its default image (formatted with the theme's address) and colour
        Site defaults = site("qwshellqbgd");
        assertThat(linkRun(defaults.page("/", "")))
                .isEqualTo(defaults.expand(REST + BG_OPEN + "background-image:"
                        + " url(\"{H}/wp-content/themes/qwshellqbgd/bg.png\");" + BG_DEFAULTS + BG_CLOSE));
        defaults.mod("background_color", TextNode.valueOf("eeeeee"));
        defaults.mod("background_image", TextNode.valueOf(""));
        assertThat(linkRun(defaults.page("/", ""))).isEqualTo(defaults.expand(REST));
        defaults.mod("background_color", TextNode.valueOf("123456"));
        assertThat(linkRun(defaults.page("/", "")))
                .isEqualTo(defaults.expand(REST + BG_OPEN + "background-color: #123456;" + BG_CLOSE));
        Site positions = site("qwshellqbgp");
        positions.mod("background_image", TextNode.valueOf("http://example.org/bg.png"));
        assertThat(linkRun(positions.page("/", "")))
                .isEqualTo(positions.expand(REST + BG_OPEN + "background-image: url(\"http://example.org/bg.png\");"
                        + " background-position: right bottom; background-size: cover; background-repeat: no-repeat;"
                        + " background-attachment: fixed;" + BG_CLOSE));
        positions.mod("background_position_x", TextNode.valueOf("middle"));
        positions.mod("background_position_y", TextNode.valueOf("x"));
        positions.mod("background_size", TextNode.valueOf("huge"));
        positions.mod("background_repeat", TextNode.valueOf("bogus"));
        positions.mod("background_attachment", TextNode.valueOf("x"));
        assertThat(linkRun(positions.page("/", "")))
                .isEqualTo(positions.expand(REST + BG_OPEN + "background-image: url(\"http://example.org/bg.png\");"
                        + BG_DEFAULTS + BG_CLOSE));

        // the block theme without the supports prints neither; with them, both, as WordPress prints them
        for (String theme : List.of("qwcanvas", "qwcanvasx")) {
            Site canvas = site(theme);
            canvas.mod("header_text", IntNode.valueOf(0));
            canvas.mod("background_color", TextNode.valueOf("ff0000"));
            String expected = theme.equals("qwcanvas")
                    ? REST
                    : REST + LOGO_TITLE + BG_OPEN + "background-color: #ff0000;" + BG_CLOSE;
            assertThat(linkRun(canvas.page("/", ""))).as(theme).isEqualTo(canvas.expand(expected));
        }
    }

    @Test
    void noGoalItemsAbsent() throws Exception {
        for (String theme : List.of("qwshellq", "qwcanvas")) {
            Site site = site(theme);
            site.option("site_icon", IntNode.valueOf((int) site.image));
            for (String path : List.of("/", SINGLE, "/about/", "/category/news/", "/?s=post", "/nope/")) {
                String page = site.page(path, "");
                assertThat(page)
                        .as("%s %s", theme, path)
                        .contains("<link rel=\"https://api.w.org/\"")
                        .doesNotContain("EditURI")
                        .doesNotContain("xmlrpc.php")
                        .doesNotContain("name=\"generator\"")
                        .doesNotContain("oembed")
                        .doesNotContain("wp-embed.")
                        .doesNotContain("wp-embed-js")
                        .doesNotContain("wp-emoji")
                        .doesNotContain("admin-bar")
                        .doesNotContain("dashicons");
            }
        }
    }

    // ---- helpers

    /** The alternate REST link of {@code route} under {@code /wp/v2/}. */
    private static String alt(String route) {
        return "<link rel=\"alternate\" title=\"JSON\" type=\"application/json\" href=\"{H}/wp-json/wp/v2/" + route
                + "\" />";
    }

    /** The head from the REST root link to {@code </head>}; {@code (no link run)} without that link. */
    private static String linkRun(String page) {
        int start = page.indexOf("<link rel=\"https://api.w.org/\"");
        int end = page.indexOf("</head>");
        return start < 0 || end < start ? "(no link run)" : page.substring(start, end);
    }

    /** The site icon lines of the head: from the first icon tag to {@code </head>}; {@code ""} without one. */
    private static String icon(String page) {
        int start = page.indexOf("<link rel=\"icon\"");
        int end = page.indexOf("</head>");
        return start < 0 || end < start ? "" : page.substring(start, end);
    }

    /** {@code text} with {@code {F}} as {@code image}'s file address without its extension. */
    private static String file(MediaSnapshot image, String text) {
        String url = image.url();
        return text.replace("{F}", url.substring(0, url.lastIndexOf('.')));
    }

    // ---- the fixture

    /** The author {@code jane}, one profile of the network, a member of every test site. */
    static long jane;

    /**
     * A new site with WordPress's fixture: {@code /%year%/%monthnum%/%day%/%postname%/} permalinks, posts on the
     * front, {@code stylesheet} active, the site "Test" and its tagline, an administrator, the author {@code jane},
     * the image {@code sunset.png}, the post {@code first-post} of 2026-01-05 by jane in the category {@code news}
     * and with the tag {@code featured}, the protected post {@code secret} of 2026-01-06 (password {@code pw1}), the
     * draft "Draft idea" of 2026-01-07, the page {@code about} of 2026-01-04 with its child {@code team}, and the page
     * {@code contact}.
     */
    private Site site(String stylesheet) throws Exception {
        String domain = "links-" + UUID.randomUUID().toString().substring(0, 8) + ".test";
        SiteId id =
                system.call(() -> sites.create(NewSite.of(domain, "/", "Test")).id());
        Site site = new Site(id, domain);
        site.stylesheet = stylesheet;
        site.option("permalink_structure", TextNode.valueOf("/%year%/%monthnum%/%day%/%postname%/"));
        site.option("show_on_front", TextNode.valueOf("posts"));
        site.option("blogname", TextNode.valueOf("Test"));
        site.option("blogdescription", TextNode.valueOf("Just another test site"));
        site.option("stylesheet", TextNode.valueOf(stylesheet));
        site.option("template", TextNode.valueOf(stylesheet));
        ThemeApp.settleSeeding(site.id);
        site.admin = site.user(
                "administrator",
                "Admin",
                "admin-" + UUID.randomUUID().toString().substring(0, 8));
        if (jane == 0) {
            jane = site.user("author", "Jane Doe", "jane");
        } else {
            site.member(jane, "author");
        }
        site.ids.put("jane", jane);
        MediaSnapshot image = site.png("sunset.png");
        site.image = image.post().id().value();
        site.imageSlug = image.post().slug();
        site.ids.put("image", site.image);
        site.first = site.post("post", "first-post", "First post", "2026-01-05T09:00:00Z", "<p>Hello</p>", "publish");
        site.ids.put("first", site.first.value());
        site.assignAuthor(site.first, jane);
        site.ids.put("news", site.term("category", "News", "news"));
        site.assign(site.first, site.ids.get("news"));
        site.ids.put("featured", site.term("post_tag", "Featured", "featured"));
        site.assign(site.first, site.ids.get("featured"));
        PostId secret = site.post("post", "secret", "Secret", "2026-01-06T09:00:00Z", "<p>Hidden</p>", "publish");
        Jdbc.update(dataSource, "update qw_post set password = 'pw1' where id = ?", secret.value());
        site.ids.put("secret", secret.value());
        site.ids.put(
                "draft",
                site.post("post", "draft-idea", "Draft idea", "2026-01-07T09:00:00Z", "<p>Soon</p>", "draft")
                        .value());
        PostId about = site.post("page", "about", "About", "2026-01-04T09:00:00Z", "<p>About</p>", "publish");
        site.ids.put("about", about.value());
        PostId team = site.post("page", "team", "Team", "2026-01-04T10:00:00Z", "<p>Team</p>", "publish");
        Jdbc.update(dataSource, "update qw_post set parent_id = ? where id = ?", about.value(), team.value());
        site.ids.put("team", team.value());
        site.ids.put(
                "contact",
                site.post("page", "contact", "Contact", "2026-01-04T11:00:00Z", "<p>Mail</p>", "publish")
                        .value());
        return site;
    }

    /** One test site. */
    final class Site {

        final SiteId id;
        final String domain;
        final Map<String, Long> ids = new LinkedHashMap<>();
        final ObjectNode mods = JsonNodeFactory.instance.objectNode();
        String stylesheet;
        long admin;
        long image;
        String imageSlug;
        PostId first;

        Site(SiteId id, String domain) {
            this.id = id;
            this.domain = domain;
        }

        /** {@code text} with {@code {H}} as this site's address and each {@code {name}} as the id of that name. */
        String expand(String text) {
            String out = text.replace("{H}", "http://" + domain);
            for (Map.Entry<String, Long> id : ids.entrySet()) {
                out = out.replace("{" + id.getKey() + "}", Long.toString(id.getValue()));
            }
            return out;
        }

        /** The page at {@code path}, after the one redirect it may answer with. */
        String page(String path, String headerLines) {
            try {
                RawHttp.Answer answer = RawHttp.send(server, domain, "GET", path, headerLines, new byte[0]);
                String location = answer.header("location");
                if (answer.status() / 100 == 3 && location != null) {
                    String moved = location.substring(location.indexOf('/', location.indexOf("//") + 2));
                    answer = RawHttp.send(server, domain, "GET", moved, headerLines, new byte[0]);
                }
                return answer.text();
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }

        /** The header line of a preview session cookie of {@code user}, who is then the page's viewer. */
        String loggedIn(long user) throws Exception {
            String token = scope.call(id, () -> {
                identities.setIdentity(identity(user));
                return previews.open(UserId.of(user)).token();
            });
            return "Cookie: quarkword_preview=" + token + "\r\n";
        }

        void option(String name, JsonNode value) {
            scope.run(id, () -> options.set(id, name, value, true));
        }

        /** Stores {@code json} as the option {@code name} as it is, past WordPress's sanitising of option writes. */
        void rawOption(String name, String json) {
            Jdbc.update(dataSource, "delete from qw_option where site_id = ? and name = ?", id.value(), name);
            Jdbc.update(
                    dataSource,
                    "insert into qw_option (site_id, name, value, autoload) values (?, ?, " + json() + ", true)",
                    id.value(),
                    name,
                    json);
        }

        /** Sets the theme mod {@code name} of the site's theme. */
        void mod(String name, JsonNode value) {
            mods.set(name, value);
            option("theme_mods_" + stylesheet, mods.deepCopy());
        }

        MediaSnapshot png(String name) throws Exception {
            return upload(
                    name,
                    "image/png",
                    file -> ImageIO.write(
                            new BufferedImage(1200, 800, BufferedImage.TYPE_INT_RGB), "png", file.toFile()),
                    true);
        }

        /** A JPEG of {@code width} by {@code height}, with WordPress's smaller sizes when {@code sizes}. */
        MediaSnapshot jpeg(String name, int width, int height, boolean sizes) throws Exception {
            return upload(
                    name,
                    "image/jpeg",
                    file -> ImageIO.write(
                            new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB), "jpg", file.toFile()),
                    sizes);
        }

        /** A one-page PDF without a preview image. */
        MediaSnapshot pdf() throws Exception {
            return upload("doc.pdf", "application/pdf", file -> Files.write(file, pdfBytes()), false);
        }

        private MediaSnapshot upload(String name, String type, Writer writer, boolean sizes) throws Exception {
            Path file = Files.createTempFile(Path.of("target"), "links", name.substring(name.lastIndexOf('.')));
            try {
                writer.write(file);
                return scope.call(
                        id,
                        () -> QuarkusTransaction.suspendingExisting()
                                .call(() -> system.call(() -> media.upload(Upload.builder(name, file)
                                        .declaredType(type)
                                        .generateSubSizes(sizes)
                                        .build()))));
            } finally {
                Files.deleteIfExists(file);
            }
        }

        void delete(MediaSnapshot upload) throws Exception {
            scope.call(
                    id,
                    () -> QuarkusTransaction.suspendingExisting()
                            .call(() ->
                                    system.call(() -> media.delete(upload.post().id()))));
        }

        /** A post row written past the services, by the site's administrator. */
        PostId post(String type, String slug, String title, String date, String content, String status) {
            String guid = "guid-" + UUID.randomUUID();
            Jdbc.update(
                    dataSource,
                    "insert into qw_post (site_id, type, status, slug, title, content, excerpt, author_id,"
                            + " published_at, created_at, modified_at, comment_status, ping_status, guid) values"
                            + " (?, ?, ?, ?, ?, ?, '', ?, " + instant() + ", " + instant() + ", " + instant()
                            + ", 'open', 'open', ?)",
                    id.value(),
                    type,
                    status,
                    slug,
                    title,
                    content,
                    admin,
                    instantText(date),
                    instantText(date),
                    instantText(date),
                    guid);
            return PostId.of(firstId("select id from qw_post where guid = ?", guid));
        }

        void assign(PostId post, long term) {
            Jdbc.update(
                    dataSource,
                    "insert into qw_term_assignment (site_id, post_id, term_id) values (?, ?, ?)",
                    id.value(),
                    post.value(),
                    term);
        }

        void assignAuthor(PostId post, long user) {
            Jdbc.update(dataSource, "update qw_post set author_id = ? where id = ?", user, post.value());
        }

        /** A term row written past the services, its name as stored. */
        long term(String taxonomy, String name, String slug) {
            Jdbc.update(
                    dataSource,
                    "insert into qw_term (site_id, taxonomy, name, slug, parent_id, description) values (?, ?, ?, ?,"
                            + " null, '')",
                    id.value(),
                    taxonomy,
                    name,
                    slug);
            return firstId(
                    "select id from qw_term where site_id = ? and taxonomy = ? and slug = ?",
                    id.value(),
                    taxonomy,
                    slug);
        }

        /** A member of the site with {@code role}, {@code displayName} and {@code nicename}. */
        long user(String role, String displayName, String nicename) {
            String subject = nicename + "-" + UUID.randomUUID();
            Jdbc.update(
                    dataSource,
                    "insert into qw_user_profile (subject, display_name, nicename) values (?, ?, ?)",
                    subject,
                    displayName,
                    nicename);
            long user = firstId("select id from qw_user_profile where subject = ?", subject);
            member(user, role);
            return user;
        }

        /** Makes {@code user} a member of the site with {@code role}. */
        void member(long user, String role) {
            Jdbc.update(
                    dataSource,
                    "insert into qw_site_membership (site_id, user_id, roles, capabilities) values (?, ?, " + json()
                            + ", " + json() + ")",
                    id.value(),
                    user,
                    "[\"" + role + "\"]",
                    "{}");
        }
    }

    /** A one-page PDF without images, in place of a real document. */
    static byte[] pdfBytes() {
        List<String> objects = List.of(
                "<< /Type /Catalog /Pages 2 0 R >>",
                "<< /Type /Pages /Kids [3 0 R] /Count 1 >>",
                "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 200 100] /Contents 4 0 R /Resources << >> >>",
                "<< /Length 0 >>\nstream\n\nendstream");
        StringBuilder pdf = new StringBuilder("%PDF-1.4\n");
        List<Integer> offsets = new ArrayList<>();
        for (int i = 0; i < objects.size(); i++) {
            offsets.add(pdf.length());
            pdf.append(i + 1).append(" 0 obj\n").append(objects.get(i)).append("\nendobj\n");
        }
        int xref = pdf.length();
        pdf.append("xref\n0 ").append(objects.size() + 1).append("\n0000000000 65535 f \n");
        for (int offset : offsets) {
            pdf.append(String.format("%010d 00000 n \n", offset));
        }
        pdf.append("trailer\n<< /Size ")
                .append(objects.size() + 1)
                .append(" /Root 1 0 R >>\nstartxref\n")
                .append(xref)
                .append("\n%%EOF\n");
        return pdf.toString().getBytes(StandardCharsets.US_ASCII);
    }

    /** Writes a file's content. */
    @FunctionalInterface
    interface Writer {
        void write(Path file) throws IOException;
    }

    private static SecurityIdentity identity(long user) {
        String subject = "user-" + user;
        return QuarkusSecurityIdentity.builder()
                .setPrincipal(new QuarkusPrincipal(subject))
                .addAttribute(QuarkWordPrincipal.ATTRIBUTE, new QuarkWordPrincipal(UserId.of(user), subject))
                .build();
    }

    private long firstId(String sql, Object... params) {
        return ((Number) Jdbc.rows(dataSource, sql, params).get(0).get(0)).longValue();
    }

    private static String json() {
        return TestDb.kind().equals("postgresql") ? "cast(? as json)" : "?";
    }

    private static String instant() {
        return TestDb.kind().equals("postgresql") ? "cast(? as timestamp with time zone)" : "cast(? as datetime(6))";
    }

    private static String instantText(String iso) {
        return TestDb.kind().equals("postgresql") ? iso : iso.replace("T", " ").replace("Z", "");
    }
}
