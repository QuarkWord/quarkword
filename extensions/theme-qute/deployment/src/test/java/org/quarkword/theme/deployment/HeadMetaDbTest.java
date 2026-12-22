package org.quarkword.theme.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.TextNode;
import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.security.identity.CurrentIdentityAssociation;
import io.quarkus.security.identity.SecurityIdentity;
import io.quarkus.security.runtime.QuarkusPrincipal;
import io.quarkus.security.runtime.QuarkusSecurityIdentity;
import io.quarkus.test.QuarkusExtensionTest;
import io.quarkus.test.common.http.TestHTTPResource;
import jakarta.inject.Inject;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;
import org.jboss.shrinkwrap.api.asset.StringAsset;
import org.jboss.shrinkwrap.api.spec.JavaArchive;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.core.PostId;
import org.quarkword.core.SiteId;
import org.quarkword.core.UserId;
import org.quarkword.multisite.NewSite;
import org.quarkword.multisite.Sites;
import org.quarkword.persistence.SiteScope;
import org.quarkword.persistence.runtime.OptionWrites;
import org.quarkword.posts.PreviewSessions;
import org.quarkword.security.QuarkWordPrincipal;
import org.quarkword.security.SystemIdentity;

/**
 * The first items of WordPress 7.1.3's {@code wp_head} on front-end pages, on both databases: when the {@code <title>}
 * prints, where it prints against the robots meta on a block template and on a Qute page, the viewport meta of the
 * block canvas only, and the robots directives of each kind of request. Each expected value is the bytes WordPress
 * printed for the same theme, rows and request, from the charset line on, with the host and ids written as this
 * test's own.
 *
 * <p>The application holds {@code qwcanvas} (a block theme), {@code qwshellq} (a classic Qute theme declaring
 * {@code title-tag}) and {@code qwshellqbare}, this test's copy of {@code qwshellq} whose declaration leaves
 * {@code title-tag} out.
 */
class HeadMetaDbTest {

    static final String JAR_THEMES = "src/test/resources/jar-themes/";
    static final String THEMES = "META-INF/quarkword/themes/";
    static final String SINGLE = "/2026/01/05/first-post/";

    static final String CANVAS_CHARSET = "\t<meta charset=\"UTF-8\" />\n\t";
    static final String QUTE_CHARSET = "<meta charset=\"UTF-8\">\n";
    static final String VIEWPORT = "<meta name=\"viewport\" content=\"width=device-width, initial-scale=1\" />\n";
    static final String ROBOTS = "<meta name='robots' content='max-image-preview:large' />\n";
    static final String TITLE = "<title>First post &#8211; Test</title>\n";

    @RegisterExtension
    static final QuarkusExtensionTest app = ThemeApp.with(
                    HeadMetaDbTest::themes, HeadMetaDbTest.class, Jdbc.class, RawHttp.class)
            .overrideConfigKey("quarkword.theme.default", "qwshellq");

    /** {@code qwcanvas} and {@code qwshellq} copied whole, and {@code qwshellqbare} without {@code title-tag}. */
    static void themes(JavaArchive jar) {
        for (String theme : List.of("qwcanvas", "qwshellq")) {
            Path root = Path.of(JAR_THEMES + theme);
            try (Stream<Path> files = Files.walk(root)) {
                files.filter(Files::isRegularFile).forEach(file -> {
                    String name = root.relativize(file).toString();
                    jar.addAsResource(file.toFile(), THEMES + theme + "/" + name);
                    if (theme.equals("qwshellq") && !name.equals("quarkword-theme.json")) {
                        jar.addAsResource(file.toFile(), THEMES + "qwshellqbare/" + name);
                    }
                });
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
        jar.addAsResource(
                new StringAsset("{\"version\":1,\"supports\":[[\"post-thumbnails\"],[\"custom-logo\",{\"height\":60,"
                        + "\"width\":200,\"unlink-homepage-logo\":true}],[\"html5\",[\"search-form\",\"comment-form\","
                        + "\"comment-list\",\"gallery\",\"caption\",\"style\",\"script\",\"navigation-widgets\"]]],"
                        + "\"styles\":[{\"handle\":\"qwshellq-style\",\"src\":\"style.css\"}]}"),
                THEMES + "qwshellqbare/quarkword-theme.json");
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
    PreviewSessions previews;

    @Inject
    CurrentIdentityAssociation identities;

    @Test
    void titleGate() throws Exception {
        // a Qute page of a theme without title-tag prints no title: the robots meta comes first
        Site bare = site("qwshellqbare");
        String page = bare.page(SINGLE, "");
        assertThat(page).contains(QUTE_CHARSET + ROBOTS).doesNotContain("<title>");
        // the block canvas prints it whatever the theme supports
        Site canvas = site("qwcanvas");
        assertThat(canvas.page(SINGLE, "")).contains(CANVAS_CHARSET + VIEWPORT + ROBOTS + TITLE);
    }

    @Test
    void classicTitleBeforeRobots() throws Exception {
        Site site = site("qwshellq");
        assertThat(site.page(SINGLE, "")).contains(QUTE_CHARSET + TITLE + ROBOTS);
        assertThat(site.page("/", ""))
                .contains(QUTE_CHARSET + "<title>Test &#8211; Just another test site</title>\n" + ROBOTS);
    }

    @Test
    void viewportOnCanvasOnly() throws Exception {
        Site canvas = site("qwcanvas");
        assertThat(canvas.page("/", ""))
                .startsWith("<!DOCTYPE html>\n<html lang=\"en-US\">\n<head>\n" + CANVAS_CHARSET + VIEWPORT + ROBOTS
                        + "<title>Test &#8211; Just another test site</title>\n");
        assertThat(canvas.page("/nope/", ""))
                .contains(CANVAS_CHARSET + VIEWPORT + ROBOTS + "<title>Page not found &#8211; Test</title>\n");
        Site qute = site("qwshellq");
        for (String path : List.of("/", SINGLE, "/nope/")) {
            assertThat(qute.page(path, "")).as(path).doesNotContain("name=\"viewport\"");
        }
    }

    @Test
    void robotsMatrix() throws Exception {
        String search = "<meta name='robots' content='noindex, follow, max-image-preview:large' />\n";
        String reply = "<meta name='robots' content='max-image-preview:large, noindex, follow' />\n";
        String closed = "<meta name='robots' content='noindex, nofollow' />\n";
        for (String theme : List.of("qwshellq", "qwcanvas")) {
            Site site = site(theme);
            assertThat(robots(site.page(SINGLE, ""))).as(theme).isEqualTo(ROBOTS);
            assertThat(robots(site.page("/", ""))).as(theme).isEqualTo(ROBOTS);
            assertThat(robots(site.page("/nope/", ""))).as(theme).isEqualTo(ROBOTS);
            assertThat(robots(site.page("/?s=post", ""))).as(theme).isEqualTo(search);
            assertThat(robots(site.page("/?s=zzzz", ""))).as(theme).isEqualTo(search);
            // a draft preview has no directive of its own
            assertThat(robots(site.page("/?p=" + site.draft.value() + "&preview=true", site.loggedIn(site.admin))))
                    .as(theme)
                    .isEqualTo(ROBOTS);
            // a reply link and an unapproved comment's preview
            assertThat(robots(site.page(SINGLE + "?replytocom=5", "")))
                    .as(theme)
                    .isEqualTo(reply);
            assertThat(robots(site.page(SINGLE + "?replytocom=", ""))).as(theme).isEqualTo(reply);
            assertThat(robots(site.page(SINGLE + "?unapproved=1&moderation-hash=abc", "")))
                    .as(theme)
                    .isEqualTo(reply);
            assertThat(robots(site.page(SINGLE + "?unapproved=1", "")))
                    .as(theme)
                    .isEqualTo(ROBOTS);
            // a site whose record asks search engines not to index it
            system.call(() -> sites.setPublic(site.id, 0));
            assertThat(robots(site.page(SINGLE, ""))).as(theme).isEqualTo(closed);
            assertThat(robots(site.page("/?s=post", ""))).as(theme).isEqualTo(closed);
            assertThat(robots(site.page(SINGLE + "?replytocom=5", "")))
                    .as(theme)
                    .isEqualTo(closed);
        }
    }

    /** The page's robots meta line, {@code (no robots)} without one. */
    private static String robots(String page) {
        int start = page.indexOf("<meta name='robots'");
        int end = page.indexOf('\n', start);
        return start < 0 || end < 0 ? "(no robots)" : page.substring(start, end + 1);
    }

    // ---- the fixture

    /**
     * A new site with WordPress's fixture: {@code /%year%/%monthnum%/%day%/%postname%/} permalinks, posts on the
     * front, {@code stylesheet} active, the site "Test" and its tagline, an administrator, the post
     * {@code first-post} of 2026-01-05 and the draft "Draft idea" of 2026-01-07.
     */
    private Site site(String stylesheet) throws Exception {
        String domain = "head-" + UUID.randomUUID().toString().substring(0, 8) + ".test";
        SiteId id =
                system.call(() -> sites.create(NewSite.of(domain, "/", "Test")).id());
        Site site = new Site(id, domain);
        site.option("permalink_structure", TextNode.valueOf("/%year%/%monthnum%/%day%/%postname%/"));
        site.option("show_on_front", TextNode.valueOf("posts"));
        site.option("blogname", TextNode.valueOf("Test"));
        site.option("blogdescription", TextNode.valueOf("Just another test site"));
        site.option("stylesheet", TextNode.valueOf(stylesheet));
        site.option("template", TextNode.valueOf(stylesheet));
        site.admin = site.member("administrator");
        site.post("first-post", "First post", "2026-01-05T09:00:00Z", "publish");
        site.draft = site.post("draft-idea", "Draft idea", "2026-01-07T09:00:00Z", "draft");
        return site;
    }

    /** One test site. */
    final class Site {

        final SiteId id;
        final String domain;
        long admin;
        PostId draft;

        Site(SiteId id, String domain) {
            this.id = id;
            this.domain = domain;
        }

        /** The page at {@code path}, with more request header lines. */
        String page(String path, String headerLines) throws IOException {
            RawHttp.Answer answer = RawHttp.send(server, domain, "GET", path, headerLines, new byte[0]);
            assertThat(answer.status()).as(path).isIn(200, 404);
            return answer.text();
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

        /** A post row written past the services, by the site's administrator. */
        PostId post(String slug, String title, String date, String status) {
            String guid = "guid-" + UUID.randomUUID();
            Jdbc.update(
                    dataSource,
                    "insert into qw_post (site_id, type, status, slug, title, content, excerpt, author_id,"
                            + " published_at, created_at, modified_at, comment_status, ping_status, guid) values"
                            + " (?, 'post', ?, ?, ?, '<p>Hello</p>', '', ?, " + instant() + ", " + instant() + ", "
                            + instant() + ", 'open', 'open', ?)",
                    id.value(),
                    status,
                    slug,
                    title,
                    admin,
                    instantText(date),
                    instantText(date),
                    instantText(date),
                    guid);
            return PostId.of(firstId("select id from qw_post where guid = ?", guid));
        }

        /** A member of the site with {@code role} and a generated name. */
        long member(String role) {
            String nicename = "user-" + UUID.randomUUID().toString().substring(0, 8);
            String subject = nicename + "-" + UUID.randomUUID();
            Jdbc.update(
                    dataSource,
                    "insert into qw_user_profile (subject, display_name, nicename) values (?, ?, ?)",
                    subject,
                    nicename,
                    nicename);
            long user = firstId("select id from qw_user_profile where subject = ?", subject);
            Jdbc.update(
                    dataSource,
                    "insert into qw_site_membership (site_id, user_id, roles, capabilities) values (?, ?, " + json()
                            + ", " + json() + ")",
                    id.value(),
                    user,
                    "[\"" + role + "\"]",
                    "{}");
            return user;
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
