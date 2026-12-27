package org.quarkword.theme.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.security.identity.CurrentIdentityAssociation;
import io.quarkus.security.identity.SecurityIdentity;
import io.quarkus.security.runtime.QuarkusPrincipal;
import io.quarkus.security.runtime.QuarkusSecurityIdentity;
import io.quarkus.test.QuarkusExtensionTest;
import io.quarkus.test.common.http.TestHTTPResource;
import io.quarkus.vertx.http.runtime.CurrentVertxRequest;
import io.vertx.core.http.HttpServerRequest;
import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Alternative;
import jakarta.inject.Inject;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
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
import org.quarkword.front.FrontAnswer;
import org.quarkword.front.FrontRenderer;
import org.quarkword.front.FrontRequest;
import org.quarkword.front.Viewer;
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
import org.quarkword.theme.BodyClasses;

/**
 * WordPress 7.1.3's {@code get_body_class} for front-end requests of the site's active theme, on both databases. Each
 * expected value is what WordPress printed for the same request, theme and content, with the host, ids and theme
 * names written as this test's own: the classes of each kind of request, the page-template classes of the stored
 * value, the caller's extra classes (escaped, never sanitised), the classes the theme's supports and mods give, the
 * classes of later pages, a child theme's classes and the term ids that stand in for odd slugs.
 *
 * <p>Pages are real front-end requests of sites with {@code /%year%/%monthnum%/%day%/%postname%/} permalinks,
 * answered by a probe renderer with the body classes, space-separated; the request may name extra classes. A viewer
 * logs in with a preview session cookie, as the front end reads one. A redirect (an attachment's address) is followed
 * once.
 *
 * <p>The application holds {@code qwcanvas} (a block theme), {@code qwshellq} (a classic Qute theme declaring
 * {@code custom-logo}), {@code qwhybrid} with its child {@code qwhybridkid}, {@code qwbackground} and
 * {@code qwbackimage} (classic themes declaring {@code custom-background} with a default colour {@code ffffff} or a
 * default image {@code bg.png}), and the theme group {@code qwgroup} holding {@code qwinner} and its child
 * {@code qwinkid}.
 */
class BodyClassesDbTest {

    static final String JAR_THEMES = "src/test/resources/jar-themes/";
    static final String THEMES = "META-INF/quarkword/themes/";
    static final String SINGLE = "/2026/01/05/first-post/";
    static final ObjectMapper JSON = new ObjectMapper();

    @RegisterExtension
    static final QuarkusExtensionTest app = ThemeApp.with(
                    BodyClassesDbTest::themes,
                    BodyClassesDbTest.class,
                    Jdbc.class,
                    RawHttp.class,
                    ProbeRenderer.class,
                    GenreTaxonomy.class,
                    BookType.class)
            .overrideConfigKey("quarkword.theme.default", "qwcanvas");

    /** The themes: four copied whole, the background themes and the theme group written here. */
    static void themes(JavaArchive jar) {
        for (String theme : List.of("qwcanvas", "qwshellq", "qwhybrid", "qwhybridkid")) {
            Path root = Path.of(JAR_THEMES + theme);
            try (Stream<Path> files = Files.walk(root)) {
                files.filter(Files::isRegularFile)
                        .forEach(
                                file -> jar.addAsResource(file.toFile(), THEMES + theme + "/" + root.relativize(file)));
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
        classic(jar, "qwbackground", "QW Background", "", "{\"default-color\":\"ffffff\"}");
        classic(jar, "qwbackimage", "QW Back Image", "", "{\"default-image\":\"bg.png\"}");
        classic(jar, "qwgroup/qwinner", "QW Inner", "", null);
        classic(jar, "qwgroup/qwinkid", "QW Inner Kid", "Template: qwgroup/qwinner\n", null);
    }

    private static void classic(JavaArchive jar, String theme, String name, String more, String background) {
        jar.addAsResource(
                new StringAsset("/*\nTheme Name: " + name + "\n" + more + "Version: 1.0\n*/\n"),
                THEMES + theme + "/style.css");
        jar.addAsResource(new StringAsset("qute index\n"), THEMES + theme + "/qute/index.html");
        if (background != null) {
            jar.addAsResource(
                    new StringAsset("{\"version\":1,\"supports\":[[\"custom-background\"," + background + "]]}\n"),
                    THEMES + theme + "/quarkword-theme.json");
        }
    }

    /** A taxonomy on posts. */
    @Taxonomy(key = "genre", objectTypes = "post", singularName = "Genre")
    static final class GenreTaxonomy {}

    /** A public type with an archive. */
    @PostType(key = "book", publicly = true, hasArchive = true, singularName = "Book")
    static final class BookType {}

    /**
     * Answers a front-end page with its body classes, space-separated, for the request's viewer; the extra classes are
     * the Base64 text of {@code x-probe-extra} (split as WordPress splits a text) or the Base64 JSON list of
     * {@code x-probe-extras}.
     * It takes the place of the theme module's page renderer.
     */
    @Alternative
    @Priority(1)
    @ApplicationScoped
    public static class ProbeRenderer implements FrontRenderer {

        @Inject
        BodyClasses bodyClasses;

        @Inject
        CurrentVertxRequest current;

        @Override
        public FrontAnswer render(FrontRequest request, Viewer viewer, PasswordState password) {
            HttpServerRequest http = current.getCurrent().request();
            String text = http.getHeader("x-probe-extra");
            String list = http.getHeader("x-probe-extras");
            List<String> classes;
            if (text != null) {
                classes = bodyClasses.classes(request, viewer, decode(text));
            } else if (list != null) {
                try {
                    List<String> extras = new ArrayList<>();
                    for (JsonNode one : JSON.readTree(decode(list))) {
                        extras.add(one.textValue());
                    }
                    classes = bodyClasses.classes(request, viewer, extras);
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
            } else {
                classes = bodyClasses.classes(request, viewer, List.of());
            }
            return new FrontAnswer(
                    request.status(), Map.of(), String.join(" ", classes).getBytes(StandardCharsets.UTF_8));
        }

        private static String decode(String base64) {
            return new String(Base64.getDecoder().decode(base64), StandardCharsets.UTF_8);
        }
    }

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

    /** The requests of the recorded pages, with their classes on a theme: {@code {S}} the support classes. */
    private static Map<String, String> kinds(Site site) {
        Map<String, String> kinds = new LinkedHashMap<>();
        kinds.put("/", "home blog {S}");
        kinds.put(
                SINGLE,
                "wp-singular post-template-default single single-post postid-" + site.first.value()
                        + " single-format-standard {S}");
        kinds.put(
                "/about/",
                "wp-singular page-template page-template-templates page-template-wide"
                        + " page-template-templateswide-php page page-id-" + site.about.value() + " page-parent {S}");
        kinds.put(
                "/about/team/",
                "wp-singular page-template-default page page-id-" + site.team.value() + " page-child parent-pageid-"
                        + site.about.value() + " {S}");
        kinds.put("/category/news/", "archive category category-news category-" + site.news + " {S}");
        kinds.put("/tag/featured/", "archive tag tag-featured tag-" + site.featured + " {S}");
        kinds.put("/author/jane/", "archive author author-jane author-" + site.jane + " {S}");
        kinds.put("/2026/01/", "archive date {S}");
        kinds.put("/2026/", "archive date {S}");
        kinds.put("/2026/01/05/", "archive date {S}");
        kinds.put("/?s=post", "search search-results {S}");
        kinds.put("/?s=zzzz", "search search-no-results {S}");
        kinds.put("/nope/", "error404 {S}");
        kinds.put(
                "/2026/01/06/secret/",
                "wp-singular post-template-default single single-post postid-" + site.secret.value()
                        + " single-format-standard {S}");
        return kinds;
    }

    @Test
    void requestKinds() throws Exception {
        for (String theme : List.of("qwcanvas", "qwshellq")) {
            Site site = site(theme, theme);
            String support = theme.equals("qwcanvas")
                    ? "wp-embed-responsive wp-theme-qwcanvas"
                    : "wp-custom-logo wp-theme-qwshellq";
            if (theme.equals("qwshellq")) {
                site.option("theme_mods_qwshellq", "{\"custom_logo\": " + site.image + "}");
            }
            for (Map.Entry<String, String> kind : kinds(site).entrySet()) {
                assertThat(site.classes(kind.getKey()))
                        .as("%s %s", theme, kind.getKey())
                        .isEqualTo(kind.getValue().replace("{S}", support));
            }
            // the protected post unlocked by its cookie: the same classes
            String cookie = site.postpassCookie("pw1");
            assertThat(site.classes("/2026/01/06/secret/", "Cookie: " + cookie + "\r\n"))
                    .isEqualTo("wp-singular post-template-default single single-post postid-" + site.secret.value()
                            + " single-format-standard " + support);
            // a preview of a draft by a logged-in administrator
            assertThat(site.classes("/?p=" + site.draft.value() + "&preview=true", site.loggedIn(site.admin)))
                    .isEqualTo("wp-singular post-template-default single single-post postid-" + site.draft.value()
                            + " single-format-standard logged-in " + support);
            // a logged-in single: no admin-bar classes
            assertThat(site.classes(SINGLE, site.loggedIn(site.admin)))
                    .isEqualTo("wp-singular post-template-default single single-post postid-" + site.first.value()
                            + " single-format-standard logged-in " + support);
            // the privacy policy page
            site.option("wp_page_for_privacy_policy", Long.toString(site.contact.value()));
            assertThat(site.classes("/contact/"))
                    .isEqualTo("privacy-policy wp-singular page-template-default page page-id-" + site.contact.value()
                            + " " + support);
            // a static front page that is also the privacy page, and the posts page
            site.option("show_on_front", "\"page\"");
            site.option("page_on_front", Long.toString(site.contact.value()));
            site.option("page_for_posts", Long.toString(site.about.value()));
            assertThat(site.classes("/"))
                    .isEqualTo("home privacy-policy wp-singular page-template-default page page-id-"
                            + site.contact.value() + " " + support);
            site.option("wp_page_for_privacy_policy", "0");
            assertThat(site.classes("/"))
                    .isEqualTo("home wp-singular page-template-default page page-id-" + site.contact.value() + " "
                            + support);
            assertThat(site.classes("/about/")).isEqualTo("blog " + support);
        }
    }

    @Test
    void singularKinds() throws Exception {
        Site site = site("qwcanvas", "qwcanvas");
        String tail = " wp-embed-responsive wp-theme-qwcanvas";
        // a post with the aside format
        PostId aside = site.post("post", "aside", "Aside", "2026-01-08T09:00:00Z", "", Optional.empty());
        long format = site.term("post_format", "post-format-aside", "post-format-aside");
        site.assign(aside, format);
        assertThat(site.classes("/2026/01/08/aside/"))
                .isEqualTo("wp-singular post-template-default single single-post postid-" + aside.value()
                        + " single-format-aside" + tail);
        // a format PHP reads as false is the standard one; a format sanitize_html_class empties prints nothing after
        // the prefix
        for (String[] odd :
                new String[][] {{"zero", "post-format-0", "standard"}, {"cjk", "post-format-%e6%97%a5", ""}}) {
            PostId post = site.post("post", "format-" + odd[0], "F", "2026-01-08T09:00:00Z", "", Optional.empty());
            site.assign(post, site.term("post_format", odd[1], odd[1]));
            assertThat(site.classes("/2026/01/08/format-" + odd[0] + "/"))
                    .isEqualTo("wp-singular post-template-default single single-post postid-" + post.value()
                            + " single-format-" + odd[2] + tail);
        }
        // a type without post formats
        PostId dune = site.post("book", "dune", "Dune", "2026-01-08T09:00:00Z", "", Optional.empty());
        assertThat(site.classes("/book/dune/"))
                .isEqualTo("wp-singular book-template-default single single-book postid-" + dune.value() + tail);
        assertThat(site.classes("/book/")).isEqualTo("archive post-type-archive post-type-archive-book" + tail);
        // a page whose only child is a draft, or private, is no parent
        for (String status : List.of("draft", "private")) {
            PostId solo = site.post("page", "solo-" + status, "Solo", "2026-01-08T09:00:00Z", "", Optional.empty());
            site.post("page", "kid-" + status, "Kid", "2026-01-08T09:00:00Z", "", Optional.of(solo), status);
            assertThat(site.classes("/solo-" + status + "/"))
                    .isEqualTo("wp-singular page-template-default page page-id-" + solo.value() + tail);
        }
        // a custom taxonomy archive
        long scifi = site.term("genre", "Sci & Fi", "scifi");
        site.assign(site.first, scifi);
        assertThat(site.classes("/genre/scifi/")).isEqualTo("archive tax-genre term-scifi term-" + scifi + tail);
    }

    @Test
    void attachmentTypes() throws Exception {
        Site site = site("qwcanvas", "qwcanvas");
        site.option("wp_attachment_pages_enabled", "1");
        String tail = " wp-embed-responsive wp-theme-qwcanvas";
        Map<String, String> types = new LinkedHashMap<>();
        types.put("image/png", "png");
        types.put("application/pdf", "pdf");
        types.put("font/woff2", "font/woff2");
        types.put("image/svg+xml", "svg+xml");
        types.put("x\"y/<z>", "x&quot;y/&lt;z&gt;");
        types.put("text/plain", "plain");
        types.put("audio/mpeg", "mpeg");
        types.put("video/mp4", "mp4");
        types.put("music/x", "x");
        types.put("model/gltf", "model/gltf");
        types.put("APPLICATION/pdf", "APPLICATION/pdf");
        types.put("image/png/image/x", "png/x");
        types.put("xapplication/pdf", "xpdf");
        types.put("plain", "plain");
        // each type split around another: the prefixes go in WordPress's order
        types.put("imapplication/age/", "");
        types.put("apimage/plication/", "application/");
        types.put("imtext/age/", "image/");
        types.put("teaudio/xt/", "text/");
        types.put("auvideo/dio/", "audio/");
        types.put("vimusic/deo/", "video/");
        for (Map.Entry<String, String> type : types.entrySet()) {
            Jdbc.update(dataSource, "update qw_media set mime_type = ? where post_id = ?", type.getKey(), site.image);
            assertThat(site.classes("/?attachment_id=" + site.image))
                    .as(type.getKey())
                    .isEqualTo("attachment wp-singular attachment-template-default single single-attachment postid-"
                            + site.image + " attachmentid-" + site.image + " attachment-" + type.getValue() + tail);
        }
    }

    @Test
    void pageTemplateClasses() throws Exception {
        Site site = site("qwcanvas", "qwcanvas");
        String tail = " page page-id-" + site.contact.value() + " wp-embed-responsive wp-theme-qwcanvas";
        Map<String, String> templates = new LinkedHashMap<>();
        templates.put("page-no-title", "page-template page-template-page-no-title");
        templates.put("default", "page-template-default");
        templates.put("0", "page-template-default");
        templates.put("", "page-template-default");
        templates.put(
                "templates/wide.php",
                "page-template page-template-templates page-template-wide page-template-templateswide-php");
        templates.put(
                "page-templates/wide.php",
                "page-template page-template-page-templates page-template-wide page-template-page-templateswide-php");
        templates.put(
                "a b/c.d\"e<x>.php", "page-template page-template-ab page-template-c-dex page-template-abc-dex-php");
        templates.put("x/", "page-template page-template-x page-template-");
        templates.put(".php", "page-template page-template--php");
        templates.put(
                "dir/sub/deep.tpl.php",
                "page-template page-template-dir page-template-sub page-template-deep-tpl"
                        + " page-template-dirsubdeep-tpl-php");
        templates.put("\u00e9/\u00fc.php", "page-template page-template- page-template--php");
        templates.put("/lead.php", "page-template page-template- page-template-lead page-template-lead-php");
        templates.put("a//b.php", "page-template page-template-a page-template- page-template-b page-template-ab-php");
        templates.put("x.PHP", "page-template page-template-x-PHP");
        for (Map.Entry<String, String> template : templates.entrySet()) {
            site.meta(site.contact, "{\"_wp_page_template\": [" + JSON.writeValueAsString(template.getKey()) + "]}");
            assertThat(site.classes("/contact/"))
                    .as(template.getKey())
                    .isEqualTo("wp-singular " + template.getValue() + tail);
        }
        // a post of type post on a classic theme, whatever the theme offers
        Site shell = site("qwshellq", "qwshellq");
        shell.meta(shell.first, "{\"_wp_page_template\": [\"page-templates/wide.php\"]}");
        assertThat(shell.classes(SINGLE))
                .isEqualTo("wp-singular post-template post-template-page-templates post-template-wide"
                        + " post-template-page-templateswide-php single single-post postid-" + shell.first.value()
                        + " single-format-standard wp-theme-qwshellq");
        // an attachment
        site.option("wp_attachment_pages_enabled", "1");
        site.meta(PostId.of(site.image), "{\"_wp_page_template\": [\"x/y.php\"]}");
        assertThat(site.classes("/?attachment_id=" + site.image))
                .isEqualTo("attachment wp-singular attachment-template attachment-template-x attachment-template-y"
                        + " attachment-template-xy-php single single-attachment postid-" + site.image
                        + " attachmentid-" + site.image + " attachment-png wp-embed-responsive wp-theme-qwcanvas");
    }

    @Test
    void extrasEscapedNotSanitised() throws Exception {
        Site site = site("qwcanvas", "qwcanvas");
        String base = "wp-singular post-template-default single single-post postid-" + site.first.value()
                + " single-format-standard wp-embed-responsive wp-theme-qwcanvas";
        assertThat(site.classesWithText("a b  c")).isEqualTo(base + " a b c");
        assertThat(site.classesWithList("x\"y", "<z>")).isEqualTo(base + " x&quot;y &lt;z&gt;");
        // a leading space leaves an empty class; the trailing one is the same empty class again
        assertThat(site.classesWithText(" a ")).isEqualTo(base + "  a");
        assertThat(site.classesWithText("0")).isEqualTo(base);
        assertThat(site.classesWithText("")).isEqualTo(base);
        assertThat(site.classesWithText("a\tb\nc\u000Bd\fe\rf")).isEqualTo(base + " a b c d e f");
        assertThat(site.classesWithList("single", "a", "a")).isEqualTo(base + " a");
        assertThat(site.classesWithList("")).isEqualTo(base + " ");
        assertThat(site.classesWithList("a b")).isEqualTo(base + " a b");
        assertThat(site.classesWithText("a\u00a0b")).isEqualTo(base + " a\u00a0b");
    }

    @Test
    void supportClasses() throws Exception {
        // the logo: an image attachment named by the mod, or by the site_logo option whenever it exists
        Site shell = site("qwshellq", "qwshellq");
        long image = shell.image;
        Map<String, Boolean> logos = new LinkedHashMap<>();
        logos.put(Long.toString(image), true);
        logos.put("\" " + image + "\"", true);
        logos.put("\"" + image + ".9\"", true);
        logos.put("\"0" + image + "\"", true);
        logos.put(image + ".0", true);
        logos.put("\"" + image + "abc\"", false);
        logos.put("-" + image, false);
        logos.put("true", false);
        logos.put("\"\"", false);
        logos.put("\"0\"", false);
        logos.put(Long.toString(shell.first.value()), false);
        logos.put(Long.toString(image + 100_000), false);
        for (Map.Entry<String, Boolean> logo : logos.entrySet()) {
            shell.option("theme_mods_qwshellq", "{\"custom_logo\": " + logo.getKey() + "}");
            assertThat(shell.classes("/"))
                    .as(logo.getKey())
                    .isEqualTo(
                            logo.getValue()
                                    ? "home blog wp-custom-logo wp-theme-qwshellq"
                                    : "home blog wp-theme-qwshellq");
        }
        shell.option("theme_mods_qwshellq", "{\"custom_logo\": " + image + "}");
        shell.option("site_logo", "0");
        assertThat(shell.classes("/")).isEqualTo("home blog wp-theme-qwshellq");
        shell.option("site_logo", "\"\"");
        assertThat(shell.classes("/")).isEqualTo("home blog wp-theme-qwshellq");
        shell.option("theme_mods_qwshellq", "{\"custom_logo\": " + shell.first.value() + "}");
        shell.option("site_logo", Long.toString(image));
        assertThat(shell.classes("/")).isEqualTo("home blog wp-custom-logo wp-theme-qwshellq");
        shell.option("site_logo", "\"" + image + "abc\"");
        assertThat(shell.classes("/")).isEqualTo("home blog wp-theme-qwshellq");
        shell.option("site_logo", "\" " + image + " \"");
        assertThat(shell.classes("/")).isEqualTo("home blog wp-custom-logo wp-theme-qwshellq");
        // a document is no logo
        shell.option("site_logo", Long.toString(image));
        Jdbc.update(dataSource, "update qw_media set mime_type = 'application/pdf' where post_id = ?", image);
        assertThat(shell.classes("/")).isEqualTo("home blog wp-theme-qwshellq");

        // whatever the theme supports
        Site canvas = site("qwcanvas", "qwcanvas");
        canvas.option("site_logo", Long.toString(canvas.image));
        assertThat(canvas.classes("/")).isEqualTo("home blog wp-custom-logo wp-embed-responsive wp-theme-qwcanvas");

        // the background: the theme's support, then a colour other than its default or an image
        Map<String, String> mods = new LinkedHashMap<>();
        mods.put("none", "{}");
        mods.put("color ff0000", "{\"background_color\": \"ff0000\"}");
        mods.put("color ffffff", "{\"background_color\": \"ffffff\"}");
        mods.put("color empty", "{\"background_color\": \"\"}");
        mods.put("color int 0", "{\"background_color\": 0}");
        mods.put("image url", "{\"background_image\": \"http://example.org/a.png\"}");
        mods.put("image empty", "{\"background_image\": \"\"}");
        mods.put("image 0", "{\"background_image\": \"0\"}");
        Map<String, List<Boolean>> expected = new LinkedHashMap<>();
        expected.put("qwbackground", List.of(false, true, false, true, true, true, false, false));
        expected.put("qwbackimage", List.of(true, true, true, true, true, true, false, false));
        expected.put("qwshellq", List.of(false, false, false, false, false, false, false, false));
        for (Map.Entry<String, List<Boolean>> theme : expected.entrySet()) {
            Site site = site(theme.getKey(), theme.getKey());
            int i = 0;
            for (Map.Entry<String, String> mod : mods.entrySet()) {
                site.option("theme_mods_" + theme.getKey(), mod.getValue());
                String want = theme.getValue().get(i++)
                        ? "home blog custom-background wp-theme-" + theme.getKey()
                        : "home blog wp-theme-" + theme.getKey();
                assertThat(site.classes("/"))
                        .as("%s %s", theme.getKey(), mod.getKey())
                        .isEqualTo(want);
            }
        }

        // their order, with a logged-in viewer on a later page
        Site background = site("qwbackground", "qwbackground");
        background.option("theme_mods_qwbackground", "{\"background_color\": \"ff0000\"}");
        background.option("site_logo", Long.toString(background.image));
        background.option("posts_per_page", "1");
        assertThat(background.classes("/page/2/", background.loggedIn(background.admin)))
                .isEqualTo("home blog paged logged-in custom-background wp-custom-logo paged-2"
                        + " wp-theme-qwbackground");
    }

    @Test
    void pagedClasses() throws Exception {
        Site site = site("qwcanvas", "qwcanvas");
        String support = "wp-embed-responsive";
        String theme = "wp-theme-qwcanvas";
        PostId another = site.post("post", "another", "Another post", "2026-01-08T09:00:00Z", "", Optional.empty());
        site.assign(another, site.news);
        site.assign(another, site.featured);
        site.assignAuthor(another, site.jane);
        site.post("book", "dune", "Dune", "2026-01-08T09:00:00Z", "", Optional.empty());
        site.post("book", "emma", "Emma", "2026-01-08T09:00:00Z", "", Optional.empty());
        long scifi = site.term("genre", "Sci & Fi", "scifi");
        site.assign(site.first, scifi);
        site.assign(site.secret, scifi);
        PostId paged = site.post(
                "post",
                "pp",
                "Paged post",
                "2026-01-08T09:00:00Z",
                "<!-- wp:paragraph --><p>one</p><!-- /wp:paragraph -->\n<!-- wp:nextpage -->\n<!--nextpage-->\n"
                        + "<!-- /wp:nextpage -->\n<!-- wp:paragraph --><p>two</p><!-- /wp:paragraph -->",
                Optional.empty());
        PostId pagedPage = site.post(
                "page",
                "pgp",
                "Paged page",
                "2026-01-08T09:00:00Z",
                "<p>one</p>\n<!--nextpage-->\n<p>two</p>",
                Optional.empty());
        site.option("posts_per_page", "1");
        Map<String, String> pages = new LinkedHashMap<>();
        pages.put("/page/2/", "home blog paged " + support + " paged-2 " + theme);
        pages.put(
                "/category/news/page/2/",
                "archive paged category category-news category-" + site.news + " " + support
                        + " paged-2 category-paged-2 " + theme);
        pages.put(
                "/tag/featured/page/2/",
                "archive paged tag tag-featured tag-" + site.featured + " " + support + " paged-2 tag-paged-2 "
                        + theme);
        pages.put(
                "/author/jane/page/2/",
                "archive paged author author-jane author-" + site.jane + " " + support + " paged-2 author-paged-2 "
                        + theme);
        pages.put("/2026/01/page/2/", "archive date paged " + support + " paged-2 date-paged-2 " + theme);
        pages.put("/page/2/?s=post", "search search-results paged " + support + " paged-2 search-paged-2 " + theme);
        pages.put(
                "/book/page/2/",
                "archive paged post-type-archive post-type-archive-book " + support + " paged-2 post-type-paged-2 "
                        + theme);
        pages.put(
                "/genre/scifi/page/2/",
                "archive paged tax-genre term-scifi term-" + scifi + " " + support + " paged-2 " + theme);
        pages.put(
                "/2026/01/08/pp/2/",
                "wp-singular post-template-default single single-post postid-" + paged.value()
                        + " single-format-standard " + support + " paged-2 single-paged-2 " + theme);
        pages.put(
                "/pgp/2/",
                "wp-singular page-template-default page page-id-" + pagedPage.value() + " " + support
                        + " paged-2 page-paged-2 " + theme);
        pages.put("/nope/page/2/", "error404 " + support + " " + theme);
        for (Map.Entry<String, String> page : pages.entrySet()) {
            assertThat(site.classes(page.getKey())).as(page.getKey()).isEqualTo(page.getValue());
        }
        // the posts page's later page
        site.option("show_on_front", "\"page\"");
        site.option("page_on_front", Long.toString(site.contact.value()));
        site.option("page_for_posts", Long.toString(site.about.value()));
        assertThat(site.classes("/about/page/2/")).isEqualTo("blog paged " + support + " paged-2 " + theme);
    }

    @Test
    void staticFrontLaterPage() throws Exception {
        // the static front page asked for as a later list page: the page's classes and the paged ones
        for (String theme : List.of("qwshellq", "qwcanvas")) {
            Site site = site(theme, theme);
            site.option("show_on_front", "\"page\"");
            site.option("page_on_front", Long.toString(site.contact.value()));
            assertThat(site.classes("/page/2/"))
                    .as(theme)
                    .isEqualTo("home paged wp-singular page-template-default page page-id-" + site.contact.value()
                            + (theme.equals("qwcanvas") ? " wp-embed-responsive" : "") + " paged-2 page-paged-2"
                            + " wp-theme-" + theme);
        }
    }

    @Test
    void childThemeClasses() throws Exception {
        Site kid = site("qwhybridkid", "qwhybrid");
        assertThat(kid.classes("/"))
                .isEqualTo("home blog wp-embed-responsive wp-theme-qwhybrid wp-child-theme-qwhybridkid");
        assertThat(kid.classes(SINGLE))
                .isEqualTo("wp-singular post-template-default single single-post postid-" + kid.first.value()
                        + " single-format-standard wp-embed-responsive wp-theme-qwhybrid"
                        + " wp-child-theme-qwhybridkid");
        // a theme in a group: the name through sanitize_html_class
        Site inner = site("qwgroup/qwinner", "qwgroup/qwinner");
        assertThat(inner.classes("/")).isEqualTo("home blog wp-theme-qwgroupqwinner");
        Site innerKid = site("qwgroup/qwinkid", "qwgroup/qwinner");
        assertThat(innerKid.classes("/")).isEqualTo("home blog wp-theme-qwgroupqwinner wp-child-theme-qwgroupqwinkid");
    }

    @Test
    void idFallbacks() throws Exception {
        Site site = site("qwcanvas", "qwcanvas");
        String tail = " wp-embed-responsive wp-theme-qwcanvas";
        // a slug of percent-encoded letters
        long cafe = site.term("category", "Caf\u00e9", "%e6%97%a5%e6%9c%ac");
        site.assign(site.first, cafe);
        assertThat(site.classes("/category/%E6%97%A5%E6%9C%AC/")).isEqualTo("archive category category-" + cafe + tail);
        for (String slug : List.of("77", "1e3")) {
            long category = site.term("category", "Odd " + slug, slug);
            long tag = site.term("post_tag", "Odd " + slug, slug);
            long genre = site.term("genre", "Odd " + slug, slug);
            for (long term : List.of(category, tag, genre)) {
                site.assign(site.first, term);
            }
            assertThat(site.classes("/category/" + slug + "/"))
                    .isEqualTo("archive category category-" + category + tail);
            assertThat(site.classes("/tag/" + slug + "/")).isEqualTo("archive tag tag-" + tag + tail);
            assertThat(site.classes("/genre/" + slug + "/")).isEqualTo("archive tax-genre term-" + genre + tail);
            // a nicename keeps its digits
            long author = site.user("author", "U " + slug, slug);
            PostId theirs = site.post("post", "by-" + slug, "By", "2026-01-08T09:00:00Z", "", Optional.empty());
            site.assignAuthor(theirs, author);
            assertThat(site.classes("/author/" + slug + "/"))
                    .isEqualTo("archive author author-" + slug + " author-" + author + tail);
        }
    }

    // ---- the fixture

    /**
     * A new site with WordPress's fixture: {@code /%year%/%monthnum%/%day%/%postname%/} permalinks, posts on the
     * front, {@code stylesheet} active, the site "Test", an administrator, the author {@code jane}, the image
     * {@code sunset.png}, the post {@code first-post} of 2026-01-05 by jane in the category {@code news} and with the
     * tag {@code featured}, the protected post {@code secret} of 2026-01-06 (password {@code pw1}), the draft of
     * 2026-01-07, the page {@code about} of 2026-01-04 (page template {@code templates/wide.php}) with its child
     * {@code team}, and the page {@code contact}.
     */
    private Site site(String stylesheet, String template) throws Exception {
        String domain = "classes-" + UUID.randomUUID().toString().substring(0, 8) + ".test";
        SiteId id =
                system.call(() -> sites.create(NewSite.of(domain, "/", "Test")).id());
        Site site = new Site(id, domain);
        site.option("permalink_structure", "\"/%year%/%monthnum%/%day%/%postname%/\"");
        site.option("show_on_front", "\"posts\"");
        site.option("blogname", "\"Test\"");
        site.option("stylesheet", JSON.writeValueAsString(stylesheet));
        site.option("template", JSON.writeValueAsString(template));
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
        site.jane = jane;
        MediaSnapshot image = site.upload();
        site.image = image.post().id().value();
        site.first =
                site.post("post", "first-post", "First post", "2026-01-05T09:00:00Z", "<p>Hello</p>", Optional.empty());
        site.assignAuthor(site.first, site.jane);
        site.news = site.term("category", "News", "news");
        site.featured = site.term("post_tag", "Featured", "featured");
        site.assign(site.first, site.news);
        site.assign(site.first, site.featured);
        site.secret = site.post("post", "secret", "Secret", "2026-01-06T09:00:00Z", "<p>Hidden</p>", Optional.empty());
        Jdbc.update(dataSource, "update qw_post set password = 'pw1' where id = ?", site.secret.value());
        site.draft = site.post(
                "post", "draft-idea", "Draft idea", "2026-01-07T09:00:00Z", "<p>Soon</p>", Optional.empty(), "draft");
        site.about = site.post("page", "about", "About", "2026-01-04T09:00:00Z", "<p>About</p>", Optional.empty());
        site.meta(site.about, "{\"_wp_page_template\": [\"templates/wide.php\"]}");
        site.team = site.post("page", "team", "Team", "2026-01-04T10:00:00Z", "<p>Team</p>", Optional.of(site.about));
        site.contact = site.post("page", "contact", "Contact", "2026-01-04T11:00:00Z", "<p>Mail</p>", Optional.empty());
        return site;
    }

    /** The author {@code jane}, one profile of the network, a member of every test site. */
    static long jane;

    /** One test site. */
    final class Site {

        final SiteId id;
        final String domain;
        long admin;
        long jane;
        long image;
        long news;
        long featured;
        PostId first;
        PostId secret;
        PostId draft;
        PostId about;
        PostId team;
        PostId contact;

        Site(SiteId id, String domain) {
            this.id = id;
            this.domain = domain;
        }

        /** The body classes of the page at {@code path}, for a visitor. */
        String classes(String path) throws IOException {
            return classes(path, "");
        }

        /** The body classes of the page at {@code path}, with more request header lines. */
        String classes(String path, String headerLines) throws IOException {
            RawHttp.Answer answer = RawHttp.send(server, domain, "GET", path, headerLines, new byte[0]);
            String location = answer.header("location");
            if ((answer.status() == 301 || answer.status() == 302) && location != null) {
                // the page the request is sent on to, as a browser follows it
                String moved = location.substring(location.indexOf('/', location.indexOf("//") + 2));
                answer = RawHttp.send(server, domain, "GET", moved, headerLines, new byte[0]);
            }
            return answer.text();
        }

        String classesWithText(String extra) throws IOException {
            return classes(SINGLE, "x-probe-extra: " + encode(extra) + "\r\n");
        }

        String classesWithList(String... extras) throws IOException {
            return classes(SINGLE, "x-probe-extras: " + encode(JSON.writeValueAsString(List.of(extras))) + "\r\n");
        }

        /** The header line of a preview session cookie of {@code user}, who is then the page's viewer. */
        String loggedIn(long user) throws Exception {
            String token = scope.call(id, () -> {
                identities.setIdentity(identity(user));
                return previews.open(UserId.of(user)).token();
            });
            return "Cookie: quarkword_preview=" + token + "\r\n";
        }

        /** The {@code name=value} pair the {@code postpass} action sets for {@code password}. */
        String postpassCookie(String password) throws IOException {
            byte[] body = ("post_password=" + password).getBytes(StandardCharsets.UTF_8);
            RawHttp.Answer answer = RawHttp.send(
                    server,
                    domain,
                    "POST",
                    "/wp-login.php?action=postpass",
                    "Content-Type: application/x-www-form-urlencoded\r\nContent-Length: " + body.length + "\r\n",
                    body);
            String set = answer.header("set-cookie");
            assertThat(set).as("postpass answer %s", answer.status()).isNotNull();
            return set.substring(0, set.indexOf(';'));
        }

        /** Sets an option to a JSON value. */
        void option(String name, String json) throws IOException {
            JsonNode value = JSON.readTree(json);
            scope.run(id, () -> options.set(id, name, value, true));
        }

        MediaSnapshot upload() throws Exception {
            BufferedImage picture = new BufferedImage(1200, 800, BufferedImage.TYPE_INT_RGB);
            Path file = Files.createTempFile(Path.of("target"), "sunset", ".png");
            try {
                ImageIO.write(picture, "png", file.toFile());
                return scope.call(
                        id,
                        () -> QuarkusTransaction.suspendingExisting()
                                .call(() -> system.call(() -> media.upload(Upload.builder("sunset.png", file)
                                        .declaredType("image/png")
                                        .title("Sunset")
                                        .altText("A sunset")
                                        .build()))));
            } finally {
                Files.deleteIfExists(file);
            }
        }

        PostId post(String type, String slug, String title, String date, String content, Optional<PostId> parent) {
            return post(type, slug, title, date, content, parent, "publish");
        }

        /** A post row written past the services, by the site's administrator. */
        PostId post(
                String type,
                String slug,
                String title,
                String date,
                String content,
                Optional<PostId> parent,
                String status) {
            String guid = "guid-" + UUID.randomUUID();
            Jdbc.update(
                    dataSource,
                    "insert into qw_post (site_id, type, status, slug, title, content, excerpt, author_id, parent_id,"
                            + " published_at, created_at, modified_at, comment_status, ping_status, guid) values"
                            + " (?, ?, ?, ?, ?, ?, '', ?, ?, " + instant() + ", " + instant() + ", " + instant()
                            + ", 'open', 'open', ?)",
                    id.value(),
                    type,
                    status,
                    slug,
                    title,
                    content,
                    admin,
                    parent.map(PostId::value).orElse(null),
                    instantText(date),
                    instantText(date),
                    instantText(date),
                    guid);
            return PostId.of(firstId("select id from qw_post where guid = ?", guid));
        }

        /** Replaces the post's meta object with {@code json}, past the services. */
        void meta(PostId post, String json) {
            Jdbc.update(dataSource, "update qw_post set meta = " + json() + " where id = ?", json, post.value());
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

        /** A term row written past the services. */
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

    private static SecurityIdentity identity(long user) {
        String subject = "user-" + user;
        return QuarkusSecurityIdentity.builder()
                .setPrincipal(new QuarkusPrincipal(subject))
                .addAttribute(QuarkWordPrincipal.ATTRIBUTE, new QuarkWordPrincipal(UserId.of(user), subject))
                .build();
    }

    private static String encode(String text) {
        return Base64.getEncoder().encodeToString(text.getBytes(StandardCharsets.UTF_8));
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
