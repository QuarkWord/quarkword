package org.quarkword.theme.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.IntNode;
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
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Stream;
import javax.imageio.ImageIO;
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
import org.quarkword.posts.AutosaveOverlay;
import org.quarkword.posts.PostType;
import org.quarkword.posts.PreviewSessions;
import org.quarkword.posts.PreviewTokens;
import org.quarkword.security.QuarkWordPrincipal;
import org.quarkword.security.SystemIdentity;
import org.quarkword.taxonomy.Taxonomy;

/**
 * The document title ({@code wp_get_document_title}) of WordPress 7.1.3 in the {@code <title>} of front-end pages, on
 * both databases: its parts for every kind of request, the escaping chain over post titles, search queries, site names,
 * post type labels and term names, no {@code Protected:} or {@code Private:} prefix, empty site names and taglines,
 * the {@code Page n} part, and hostile text that stays escaped. Each expected value is what WordPress printed for the
 * same theme, rows and request, with the host and ids written as this test's own.
 *
 * <p>Pages are real front-end requests of sites with {@code /%year%/%monthnum%/%day%/%postname%/} permalinks, on
 * {@code qwshellq} (a classic Qute theme declaring {@code title-tag}) and {@code qwcanvas} (a block theme), which print
 * the same titles. A redirect is followed once; a viewer logs in with a preview session cookie. The application has no
 * revisions module: a test-local bean answers the latest autosave a test sets for a post.
 */
class DocumentTitleDbTest {

    static final String JAR_THEMES = "src/test/resources/jar-themes/";
    static final String THEMES = "META-INF/quarkword/themes/";
    static final String SINGLE = "/2026/01/05/first-post/";
    static final String HOSTILE = "It's </title><script>x</script> & \"><img src=x onerror=1>";

    @RegisterExtension
    static final QuarkusExtensionTest app = ThemeApp.with(
                    DocumentTitleDbTest::themes,
                    DocumentTitleDbTest.class,
                    Jdbc.class,
                    RawHttp.class,
                    Bounded.class,
                    GenreTaxonomy.class,
                    BookType.class,
                    StubAutosaves.class)
            .overrideConfigKey("quarkword.theme.default", "qwshellq");

    /** The themes {@code qwcanvas} and {@code qwshellq}, copied whole. */
    static void themes(JavaArchive jar) {
        for (String theme : List.of("qwcanvas", "qwshellq")) {
            Path root = Path.of(JAR_THEMES + theme);
            try (Stream<Path> files = Files.walk(root)) {
                files.filter(Files::isRegularFile)
                        .forEach(
                                file -> jar.addAsResource(file.toFile(), THEMES + theme + "/" + root.relativize(file)));
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
    }

    /** A public taxonomy on posts and books. */
    @Taxonomy(
            key = "genre",
            objectTypes = {"post", "book"},
            singularName = "Genre")
    static final class GenreTaxonomy {}

    /** A public type with an archive, named {@code Books & Co}. */
    @PostType(key = "book", name = "Books & Co", publicly = true, hasArchive = true, singularName = "Book")
    static final class BookType {}

    /**
     * The latest autosaves, in place of the revisions module, which this application does not hold: a post's autosave
     * is the one a test put here.
     */
    @ApplicationScoped
    public static class StubAutosaves implements AutosaveOverlay {

        static final Map<PostId, Autosave> SAVED = new ConcurrentHashMap<>();

        @Override
        public Optional<Autosave> latest(PostId post) {
            return Optional.ofNullable(SAVED.get(post));
        }

        @Override
        public Optional<Stamp> latestStamp(PostId post) {
            return Optional.empty();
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

    @Inject
    PreviewTokens tokens;

    @Test
    void titlesByRequest() throws Exception {
        for (String theme : List.of("qwshellq", "qwcanvas")) {
            Site site = site(theme);
            site.option("wp_attachment_pages_enabled", TextNode.valueOf("1"));
            Jdbc.update(dataSource, "update qw_post set parent_id = ? where id = ?", site.first.value(), site.image);
            long genre = site.term("genre", "Sci &amp; Fi", "scifi");
            site.assign(site.first, genre);
            PostId dune = site.post("book", "dune", "Dune", "2026-01-08T09:00:00Z", "", Optional.empty(), "publish");
            site.assign(dune, genre);
            long nobody = site.user(
                    "author", "", "nodisp-" + UUID.randomUUID().toString().substring(0, 6));
            PostId byNobody =
                    site.post("post", "bynd", "By ND", "2026-01-08T09:00:00Z", "", Optional.empty(), "publish");
            site.assignAuthor(byNobody, nobody);
            Map<String, String> titles = new LinkedHashMap<>();
            titles.put("/", "Test &#8211; Just another test site");
            titles.put(SINGLE, "First post &#8211; Test");
            titles.put("/about/", "About &#8211; Test");
            titles.put("/about/team/", "Team &#8211; Test");
            titles.put(SINGLE + site.imageSlug + "/", "Sunset &#8211; Test");
            titles.put("/category/news/", "News &#8211; Test");
            titles.put("/tag/featured/", "Featured &#8211; Test");
            titles.put("/genre/scifi/", "Sci &amp; Fi &#8211; Test");
            titles.put("/author/jane/", "Jane Doe &#8211; Test");
            titles.put("/author/" + site.nicename(nobody) + "/", "Test");
            titles.put("/2026/", "2026 &#8211; Test");
            titles.put("/2026/01/", "January 2026 &#8211; Test");
            titles.put("/2026/01/05/", "January 5, 2026 &#8211; Test");
            titles.put("/?s=post", "Search Results for &#8220;post&#8221; &#8211; Test");
            titles.put("/?s=zzzz", "Search Results for &#8220;zzzz&#8221; &#8211; Test");
            titles.put("/book/", "Books &#038; Co &#8211; Test");
            titles.put("/book/?genre=scifi", "Books &#038; Co &#8211; Test");
            titles.put("/nope/", "Page not found &#8211; Test");
            for (Map.Entry<String, String> row : titles.entrySet()) {
                assertThat(site.title(row.getKey(), ""))
                        .as("%s %s", theme, row.getKey())
                        .isEqualTo(row.getValue());
            }
            // a draft previewed by an administrator
            assertThat(site.title("/?p=" + site.draft.value() + "&preview=true", site.loggedIn(site.admin)))
                    .as("%s preview", theme)
                    .isEqualTo("Draft idea &#8211; Test");
            // a published post previewed by an administrator through its preview link: its latest autosave's title
            PostId published = site.post(
                    "post", "pubpost", "Pub original", "2026-01-08T09:00:00Z", "", Optional.empty(), "publish");
            StubAutosaves.SAVED.put(
                    published, new AutosaveOverlay.Autosave("Pub autosave \"new\" title", "<p>New</p>", ""));
            String link = "/?p=" + published.value() + "&preview_id=" + published.value() + "&preview_nonce="
                    + site.previewToken(published, site.admin) + "&preview=true";
            assertThat(site.title(link, site.loggedIn(site.admin)))
                    .as("%s autosave preview", theme)
                    .isEqualTo("Pub autosave &#8220;new&#8221; title &#8211; Test");
            // the day archive in the site's date format, and the date of the main query's first post
            site.option("date_format", TextNode.valueOf("l, F jS, Y"));
            assertThat(site.title("/2026/01/05/", "")).isEqualTo("Monday, January 5th, 2026 &#8211; Test");
            site.option("date_format", TextNode.valueOf("H:i"));
            site.post("post", "early", "Early", "2026-01-09T08:15:00Z", "", Optional.empty(), "publish");
            site.post("post", "late", "Late", "2026-01-09T17:45:00Z", "", Optional.empty(), "publish");
            assertThat(site.title("/2026/01/09/", "")).isEqualTo("17:45 &#8211; Test");
            // a static front page and the posts page
            site.option("show_on_front", TextNode.valueOf("page"));
            site.option("page_on_front", IntNode.valueOf((int) site.contact.value()));
            site.option("page_for_posts", IntNode.valueOf((int) site.about.value()));
            assertThat(site.title("/", ""))
                    .as("%s static front", theme)
                    .isEqualTo("Test &#8211; Just another test site");
            assertThat(site.title("/about/", "")).as("%s posts page", theme).isEqualTo("About &#8211; Test");
        }
    }

    @Test
    void escapingChain() throws Exception {
        Site site = site("qwshellq");
        site.post(
                "post",
                "tj",
                "Tom & Jerry's \"big\" <em>day</em> -- Wordpress...",
                "2026-01-08T09:00:00Z",
                "",
                Optional.empty(),
                "publish");
        assertThat(site.title("/2026/01/08/tj/", ""))
                .isEqualTo("Tom &#038; Jerry&#8217;s &#8220;big&#8221; day &#8212; WordPress&#8230; &#8211; Test");
        // the post title is texturized before its tags are stripped: a quote alone between tags opens
        site.post("post", "ord-o1", "x<b>\"</b>y", "2026-01-08T09:00:00Z", "", Optional.empty(), "publish");
        assertThat(site.title("/2026/01/08/ord-o1/", "")).isEqualTo("x&#8220;y &#8211; Test");
        site.post("post", "ord-o2", "Rock<i>'</i>n roll", "2026-01-08T09:00:00Z", "", Optional.empty(), "publish");
        assertThat(site.title("/2026/01/08/ord-o2/", "")).isEqualTo("Rock&#8216;n roll &#8211; Test");
        // the search query is attribute-escaped first, so its quotes are not curled
        assertThat(site.title("/?s=%3Cb%3Ea%26b%22c%27%3C%2Fb%3E", ""))
                .isEqualTo("Search Results for &#8220;&lt;b&gt;a&amp;b&quot;c&#039;&lt;/b&gt;&#8221; &#8211; Test");
        // a post type's label, and a term name as stored
        site.post("book", "dune", "Dune", "2026-01-08T09:00:00Z", "", Optional.empty(), "publish");
        assertThat(site.title("/book/", "")).isEqualTo("Books &#038; Co &#8211; Test");
        site.assign(site.first, site.term("genre", "Sci &amp; Fi", "scifi"));
        assertThat(site.title("/genre/scifi/", "")).isEqualTo("Sci &amp; Fi &#8211; Test");
        // the site name is stored escaped, so its quotes are not curled either
        site.option("blogname", TextNode.valueOf("Ben & Jerry's \"Shop\""));
        assertThat(site.title(SINGLE, "")).isEqualTo("First post &#8211; Ben &amp; Jerry&#039;s &quot;Shop&quot;");
    }

    @Test
    void noTitlePrefixes() throws Exception {
        Site site = site("qwshellq");
        assertThat(site.title("/2026/01/06/secret/", "")).isEqualTo("Secret &#8211; Test");
        assertThat(site.title("/2026/01/06/secret/", "Cookie: " + site.postpassCookie("pw1") + "\r\n"))
                .isEqualTo("Secret &#8211; Test");
        site.post("post", "hush", "Hush", "2026-01-08T09:00:00Z", "", Optional.empty(), "private");
        assertThat(site.title("/2026/01/08/hush/", site.loggedIn(site.admin))).isEqualTo("Hush &#8211; Test");
    }

    @Test
    void emptyNameAndTagline() throws Exception {
        Site site = site("qwshellq");
        site.option("blogdescription", TextNode.valueOf(""));
        assertThat(site.title("/", "")).isEqualTo("Test");
        site.option("blogname", TextNode.valueOf(""));
        assertThat(site.title(SINGLE, "")).isEqualTo("First post");
    }

    @Test
    void pageParts() throws Exception {
        Site site = site("qwshellq");
        site.post(
                "post",
                "pp",
                "Paged post",
                "2026-01-08T09:00:00Z",
                "<p>one</p>\n<!--nextpage-->\n<p>two</p>",
                Optional.empty(),
                "publish");
        assertThat(site.title("/2026/01/08/pp/2/", "")).isEqualTo("Paged post &#8211; Page 2 &#8211; Test");
        // no page part on a 404
        assertThat(site.title("/nope/page/2/", "")).isEqualTo("Page not found &#8211; Test");
        site.option("posts_per_page", IntNode.valueOf(1));
        assertThat(site.title("/page/2/", "")).isEqualTo("Test &#8211; Page 2 &#8211; Just another test site");
        assertThat(site.title("/2026/01/page/2/", "")).isEqualTo("January 2026 &#8211; Page 2 &#8211; Test");
        assertThat(site.title("/page/2/?s=post", ""))
                .isEqualTo("Search Results for &#8220;post&#8221; &#8211; Page 2 &#8211; Test");
        site.option("show_on_front", TextNode.valueOf("page"));
        site.option("page_on_front", IntNode.valueOf((int) site.contact.value()));
        site.option("page_for_posts", IntNode.valueOf((int) site.about.value()));
        assertThat(site.title("/about/page/2/", "")).isEqualTo("About &#8211; Page 2 &#8211; Test");
    }

    @Test
    void hostileTextStaysEscaped() throws Exception {
        String printed = "It&#039;s &lt;/title&gt;&lt;script&gt;x&lt;/script&gt; &amp; &quot;&gt;&lt;img src=x"
                + " onerror=1&gt;";
        String stripped = "It&#8217;s x &#038; &#8220;&gt; &#8211; Test";
        Site site = site("qwshellq");
        site.post("post", "hostile", HOSTILE, "2026-01-08T09:00:00Z", "", Optional.empty(), "publish");
        Jdbc.update(dataSource, "update qw_term set name = ? where id = ?", HOSTILE, site.news);
        Map<String, String> pages = new LinkedHashMap<>();
        pages.put("/2026/01/08/hostile/", stripped);
        pages.put("/category/news/", stripped);
        pages.put(
                "/?s="
                        + java.net.URLEncoder.encode(HOSTILE, StandardCharsets.UTF_8)
                                .replace("+", "%20"),
                "Search Results for &#8220;" + printed + "&#8221; &#8211; Test");
        // a custom taxonomy term and an author's display name: no tags stripped, every one escaped
        String unstripped = "It&#8217;s &lt;/title&gt;&lt;script&gt;x&lt;/script&gt; &#038; &#8220;&gt;&lt;img src=x"
                + " onerror=1&gt; &#8211; Test";
        site.assign(site.first, site.term("genre", HOSTILE, "hostile"));
        pages.put("/genre/hostile/", unstripped);
        long writer = site.user(
                "author", HOSTILE, "writer-" + UUID.randomUUID().toString().substring(0, 6));
        site.assignAuthor(
                site.post("post", "by-writer", "By W", "2026-01-08T09:00:00Z", "", Optional.empty(), "publish"),
                writer);
        pages.put("/author/" + site.nicename(writer) + "/", unstripped);
        for (Map.Entry<String, String> row : pages.entrySet()) {
            String page = Bounded.bounded(row.getKey(), HOSTILE.length(), () -> site.page(row.getKey(), ""));
            assertThat(title(page)).as(row.getKey()).isEqualTo(row.getValue());
            assertThat(ownScripts(page))
                    .as(row.getKey())
                    .doesNotContain("<script")
                    .doesNotContain("<img src=x");
        }
        // the site name, on a single and in the tagline's place on the front page
        site.option("blogdescription", TextNode.valueOf(HOSTILE));
        String front = Bounded.bounded("tagline", HOSTILE.length(), () -> site.page("/", ""));
        assertThat(title(front)).isEqualTo("Test &#8211; " + printed);
        assertThat(ownScripts(front)).doesNotContain("<script").doesNotContain("<img src=x");
        site.option("blogname", TextNode.valueOf(HOSTILE));
        String single = Bounded.bounded("site name", HOSTILE.length(), () -> site.page(SINGLE, ""));
        assertThat(title(single)).isEqualTo("First post &#8211; " + printed);
        assertThat(ownScripts(single)).doesNotContain("<script").doesNotContain("<img src=x");
    }

    /** The page without its own speculation rules element (the one script it prints for a visitor). */
    private static String ownScripts(String page) {
        int start = page.indexOf("<script type=\"speculationrules\">\n");
        if (start < 0) {
            return page;
        }
        int end = page.indexOf("</script>\n", start);
        String rest = page.substring(start + "<script type=\"speculationrules\">\n".length(), end);
        // the rules hold no markup: only the escaped paths the page's site gives them
        assertThat(rest).doesNotContain("<", ">");
        return page.substring(0, start) + page.substring(end + "</script>\n".length());
    }

    /** The text of the page's {@code <title>} element, {@code (no title)} without one. */
    private static String title(String page) {
        int start = page.indexOf("<title>");
        int end = page.indexOf("</title>", start);
        return start < 0 || end < 0 ? "(no title)" : page.substring(start + "<title>".length(), end);
    }

    // ---- the fixture

    /** The author {@code jane}, one profile of the network, a member of every test site. */
    static long jane;

    /**
     * A new site with WordPress's fixture: {@code /%year%/%monthnum%/%day%/%postname%/} permalinks, posts on the
     * front, {@code stylesheet} active, the site "Test" and its tagline, an administrator, the author {@code jane}
     * ("Jane Doe"), the image {@code sunset.png} titled "Sunset", the post {@code first-post} of 2026-01-05 by jane in
     * the category {@code news} and with the tag {@code featured}, the protected post {@code secret} of 2026-01-06
     * (password {@code pw1}), the draft "Draft idea" of 2026-01-07, the page {@code about} of 2026-01-04 with its
     * child {@code team}, and the page {@code contact}.
     */
    private Site site(String stylesheet) throws Exception {
        String domain = "title-" + UUID.randomUUID().toString().substring(0, 8) + ".test";
        SiteId id =
                system.call(() -> sites.create(NewSite.of(domain, "/", "Test")).id());
        Site site = new Site(id, domain);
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
        MediaSnapshot image = site.upload();
        site.image = image.post().id().value();
        site.imageSlug = image.post().slug();
        site.first = site.post(
                "post",
                "first-post",
                "First post",
                "2026-01-05T09:00:00Z",
                "<p>Hello</p>",
                Optional.empty(),
                "publish");
        site.assignAuthor(site.first, jane);
        site.news = site.term("category", "News", "news");
        site.assign(site.first, site.news);
        site.assign(site.first, site.term("post_tag", "Featured", "featured"));
        PostId secret = site.post(
                "post", "secret", "Secret", "2026-01-06T09:00:00Z", "<p>Hidden</p>", Optional.empty(), "publish");
        Jdbc.update(dataSource, "update qw_post set password = 'pw1' where id = ?", secret.value());
        site.draft = site.post(
                "post", "draft-idea", "Draft idea", "2026-01-07T09:00:00Z", "<p>Soon</p>", Optional.empty(), "draft");
        site.about = site.post(
                "page", "about", "About", "2026-01-04T09:00:00Z", "<p>About</p>", Optional.empty(), "publish");
        site.post("page", "team", "Team", "2026-01-04T10:00:00Z", "<p>Team</p>", Optional.of(site.about), "publish");
        site.contact = site.post(
                "page", "contact", "Contact", "2026-01-04T11:00:00Z", "<p>Mail</p>", Optional.empty(), "publish");
        return site;
    }

    /** One test site. */
    final class Site {

        final SiteId id;
        final String domain;
        long admin;
        long image;
        long news;
        String imageSlug;
        PostId first;
        PostId draft;
        PostId about;
        PostId contact;

        Site(SiteId id, String domain) {
            this.id = id;
            this.domain = domain;
        }

        /** The {@code <title>} text of the page at {@code path}, with more request header lines. */
        String title(String path, String headerLines) {
            return DocumentTitleDbTest.title(page(path, headerLines));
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

        /** The preview token of {@code post} for {@code user}, as its preview link carries it. */
        String previewToken(PostId post, long user) throws Exception {
            return scope.call(id, () -> {
                identities.setIdentity(identity(user));
                return tokens.issue(post, UserId.of(user));
            });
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

        void option(String name, JsonNode value) {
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

        String nicename(long user) {
            return (String) Jdbc.rows(dataSource, "select nicename from qw_user_profile where id = ?", user)
                    .get(0)
                    .get(0);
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
