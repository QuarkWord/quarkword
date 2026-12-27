package org.quarkword.theme.deployment;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.TextNode;
import io.agroal.api.AgroalDataSource;
import io.quarkus.narayana.jta.QuarkusTransaction;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;
import javax.imageio.ImageIO;
import org.jboss.shrinkwrap.api.asset.StringAsset;
import org.jboss.shrinkwrap.api.spec.JavaArchive;
import org.quarkword.core.PostId;
import org.quarkword.core.SiteId;
import org.quarkword.media.Media;
import org.quarkword.media.MediaSnapshot;
import org.quarkword.media.Upload;
import org.quarkword.multisite.NewSite;
import org.quarkword.multisite.Sites;
import org.quarkword.persistence.SiteScope;
import org.quarkword.persistence.runtime.OptionWrites;
import org.quarkword.security.SystemIdentity;

/**
 * Sites with WordPress's fixture for the page tests of one theme: {@code /%year%/%monthnum%/%day%/%postname%/}
 * permalinks, posts on the front, the site "Test" and its tagline, the image {@code sunset.png} (1200 by 800, alt text
 * "A sunset") and the post {@code first-post} of 2026-01-05, its rows written past the services.
 */
final class PageSites {

    static final String JAR_THEMES = "src/test/resources/jar-themes/";
    static final String THEMES = "META-INF/quarkword/themes/";

    /** The fixture's post: a paragraph, the image, a heading and a constrained group. */
    static final String FIRST_POST = "<!-- wp:paragraph -->\n<p>Hello \"quoted\" world -- it's here...</p>\n"
            + "<!-- /wp:paragraph -->\n\n<!-- wp:image {\"id\":%1$d,\"sizeSlug\":\"large\"} -->\n<figure"
            + " class=\"wp-block-image size-large\"><img src=\"%2$s\" alt=\"A sunset\" class=\"wp-image-%1$d\"/>"
            + "</figure>\n<!-- /wp:image -->\n\n<!-- wp:heading -->\n<h2 class=\"wp-block-heading\">Section</h2>\n"
            + "<!-- /wp:heading -->\n\n<!-- wp:group {\"layout\":{\"type\":\"constrained\",\"contentSize\":\"500px\"}}"
            + " -->\n<div class=\"wp-block-group\"><!-- wp:paragraph -->\n<p>Inside a group :)</p>\n"
            + "<!-- /wp:paragraph --></div>\n<!-- /wp:group -->";

    /** Two images with a duotone filter, a preset and custom colours, the first opening in a lightbox. */
    static final String DUOTONE_POST =
            "<!-- wp:image {\"id\":%1$d,\"sizeSlug\":\"large\",\"lightbox\":{\"enabled\":true},"
                    + "\"style\":{\"color\":{\"duotone\":\"var:preset|duotone|dark-grayscale\"}}} --><figure"
                    + " class=\"wp-block-image size-large\"><img src=\"%2$s\" alt=\"\" class=\"wp-image-%1$d\"/></figure>"
                    + "<!-- /wp:image --><!-- wp:image {\"id\":%1$d,\"sizeSlug\":\"large\",\"style\":{\"color\":{\"duotone\":"
                    + "[\"#000000\",\"#ff0000\"]}}} --><figure class=\"wp-block-image size-large\"><img src=\"%2$s\" alt=\"\""
                    + " class=\"wp-image-%1$d\"/></figure><!-- /wp:image -->";

    private final URL server;
    private final AgroalDataSource dataSource;
    private final Sites sites;
    private final SiteScope scope;
    private final OptionWrites options;
    private final SystemIdentity system;
    private final Media media;

    PageSites(
            URL server,
            AgroalDataSource dataSource,
            Sites sites,
            SiteScope scope,
            OptionWrites options,
            SystemIdentity system,
            Media media) {
        this.server = server;
        this.dataSource = dataSource;
        this.sites = sites;
        this.scope = scope;
        this.options = options;
        this.system = system;
        this.media = media;
    }

    /**
     * Adds the test theme {@code name} from {@code jar-themes} to the application, its files of {@code replaced} (by
     * path in the theme) with the given text instead.
     */
    static void theme(JavaArchive jar, String name, Map<String, String> replaced) {
        Path root = Path.of(JAR_THEMES + name);
        try (Stream<Path> files = Files.walk(root)) {
            files.filter(Files::isRegularFile)
                    .filter(file -> !replaced.containsKey(root.relativize(file).toString()))
                    .forEach(file -> jar.addAsResource(file.toFile(), THEMES + name + "/" + root.relativize(file)));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        replaced.forEach((path, text) -> jar.addAsResource(new StringAsset(text), THEMES + name + "/" + path));
    }

    /** A new site on {@code theme} with the fixture. */
    Site site(String theme) throws Exception {
        String domain = theme + "-" + UUID.randomUUID().toString().substring(0, 8) + ".test";
        SiteId id =
                system.call(() -> sites.create(NewSite.of(domain, "/", "Test")).id());
        Site site = new Site(id, domain);
        site.option("permalink_structure", TextNode.valueOf("/%year%/%monthnum%/%day%/%postname%/"));
        site.option("show_on_front", TextNode.valueOf("posts"));
        site.option("blogname", TextNode.valueOf("Test"));
        site.option("blogdescription", TextNode.valueOf("Just another test site"));
        site.option("stylesheet", TextNode.valueOf(theme));
        site.option("template", TextNode.valueOf(theme));
        ThemeApp.settleSeeding(site.id);
        site.admin = site.member();
        MediaSnapshot image = site.upload();
        site.image = image.post().id().value();
        site.large = image.sizeUrls().get("large");
        site.first = site.post("first-post", "First post", String.format(FIRST_POST, site.image, site.large));
        return site;
    }

    /** One test site. */
    final class Site {

        final SiteId id;
        final String domain;
        final String home;
        long admin;
        long image;
        String large;
        PostId first;

        Site(SiteId id, String domain) {
            this.id = id;
            this.domain = domain;
            this.home = "http://" + domain;
        }

        /** The page at {@code path} for a visitor, with extra header lines. */
        RawHttp.Answer get(String path, String headers) throws Exception {
            return RawHttp.send(server, domain, "GET", path, headers, new byte[0]);
        }

        void option(String name, JsonNode value) {
            scope.run(id, () -> options.set(id, name, value, true));
        }

        MediaSnapshot upload() throws Exception {
            BufferedImage picture = new BufferedImage(1200, 800, BufferedImage.TYPE_INT_RGB);
            Path file = Files.createTempFile(Path.of("target"), "sunset", ".png");
            try {
                ImageIO.write(picture, "png", file.toFile());
                // media stores and processes outside the site scope's transaction, committing each save on its own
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

        /** A published post of 2026-01-05 by the site's administrator. */
        PostId post(String slug, String title, String content) {
            String guid = "guid-" + UUID.randomUUID();
            String date = "2026-01-05T09:00:00Z";
            Jdbc.update(
                    dataSource,
                    "insert into qw_post (site_id, type, status, slug, title, content, excerpt, author_id,"
                            + " published_at, created_at, modified_at, comment_status, ping_status, guid) values"
                            + " (?, 'post', 'publish', ?, ?, ?, '', ?, " + instant() + ", " + instant() + ", "
                            + instant() + ", 'open', 'open', ?)",
                    id.value(),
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

        /** Replaces the post's content. */
        void content(PostId post, String content) {
            Jdbc.update(dataSource, "update qw_post set content = ? where id = ?", content, post.value());
        }

        /** A published {@code wp_template} row of {@code slug} under the {@code theme} {@code wp_theme} term. */
        PostId template(String theme, String slug, String content) {
            String guid = "guid-" + UUID.randomUUID();
            String date = "2026-01-08T09:00:00Z";
            Jdbc.update(
                    dataSource,
                    "insert into qw_post (site_id, type, status, slug, title, content, excerpt, published_at,"
                            + " created_at, modified_at, comment_status, ping_status, guid) values (?, 'wp_template',"
                            + " 'publish', ?, ?, ?, '', " + instant() + ", " + instant() + ", " + instant()
                            + ", 'closed', 'closed', ?)",
                    id.value(),
                    slug,
                    slug,
                    content,
                    instantText(date),
                    instantText(date),
                    instantText(date),
                    guid);
            PostId post = PostId.of(firstId("select id from qw_post where guid = ?", guid));
            String termQuery = "select id from qw_term where site_id = ? and taxonomy = 'wp_theme' and slug = ?";
            if (Jdbc.rows(dataSource, termQuery, id.value(), theme).isEmpty()) {
                Jdbc.update(
                        dataSource,
                        "insert into qw_term (site_id, taxonomy, name, slug, parent_id, description) values (?,"
                                + " 'wp_theme', ?, ?, null, '')",
                        id.value(),
                        theme,
                        theme);
            }
            Jdbc.update(
                    dataSource,
                    "insert into qw_term_assignment (site_id, post_id, term_id) values (?, ?, ?)",
                    id.value(),
                    post.value(),
                    firstId(termQuery, id.value(), theme));
            return post;
        }

        /** An administrator of the site with a generated name. */
        long member() {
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
                    "[\"administrator\"]",
                    "{}");
            return user;
        }
    }

    /** The page's head: from after {@code marker} (which follows {@code <head>}) up to {@code </head>}. */
    static String head(RawHttp.Answer answer, String marker) {
        String page = answer.text();
        int start = page.indexOf(marker);
        int end = page.indexOf("</head>");
        if (start < 0 || end < start) {
            throw new AssertionError("no head in " + page);
        }
        return page.substring(start + marker.length(), end);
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
