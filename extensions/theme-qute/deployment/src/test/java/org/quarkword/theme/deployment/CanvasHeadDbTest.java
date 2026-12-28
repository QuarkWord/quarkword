package org.quarkword.theme.deployment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import com.fasterxml.jackson.databind.JsonNode;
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
import io.quarkus.vertx.http.runtime.CurrentVertxRequest;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import javax.imageio.ImageIO;
import org.jboss.shrinkwrap.api.spec.JavaArchive;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.blocks.BlockInstance;
import org.quarkword.blocksrender.BlockOutputFilter;
import org.quarkword.blocksrender.ForBlock;
import org.quarkword.blocksrender.RenderScope;
import org.quarkword.blocksrender.StyleSource;
import org.quarkword.core.PostId;
import org.quarkword.core.SiteId;
import org.quarkword.core.UserId;
import org.quarkword.lib.wpblocks.Block;
import org.quarkword.media.Media;
import org.quarkword.media.MediaSnapshot;
import org.quarkword.media.Upload;
import org.quarkword.multisite.NewSite;
import org.quarkword.multisite.Sites;
import org.quarkword.persistence.SiteScope;
import org.quarkword.persistence.runtime.OptionWrites;
import org.quarkword.posts.PreviewSessions;
import org.quarkword.security.QuarkWordPrincipal;
import org.quarkword.security.SystemIdentity;
import org.quarkword.theme.PageContext;
import org.quarkword.theme.runtime.styles.BlockCanvasStyles;

/**
 * The head of a block theme's canvas page, on both databases: the style queue printed at {@code wp_head} priority 8 in
 * WordPress's order (the auto-sizes style first, the handles the blocks queued in the order they rendered, then the
 * block library, the stored block-support styles, the skip link's style and the theme's styles), the bare support style
 * tags at their own priority after the head's other items of that priority, the duotone rules inside the stored
 * block-support styles, hostile handles escaped, and nothing of one request's styles left for the next.
 *
 * <p>Each expected head is the one WordPress printed for the same theme files, rows and request with every stylesheet
 * linked (an inline budget of 0, as the application is configured here) and no site icon, its {@code global-styles}
 * element written as its digest line (the head printed here is digested the same way before the comparison); every
 * other byte stays. The host and the post's id are this test's own.
 */
class CanvasHeadDbTest {

    static final String JAR_THEMES = "src/test/resources/jar-themes/";
    static final String THEMES = "META-INF/quarkword/themes/";
    static final String SINGLE = "/2026/01/05/first-post/";

    /** The post WordPress's fixture holds: a paragraph, the image, a heading and a constrained group. */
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

    static final String HANDLE = "qw\"'<b>&h";

    @RegisterExtension
    static final QuarkusExtensionTest app = ThemeApp.with(
                    CanvasHeadDbTest::themes,
                    CanvasHeadDbTest.class,
                    GlobalStylesDigests.class,
                    Jdbc.class,
                    RawHttp.class,
                    CaseFilter.class,
                    CaseStyles.class,
                    Fired.class)
            .overrideConfigKey("quarkword.theme.default", "qwcanvas")
            .overrideConfigKey("quarkword.theme.inline-styles-limit", "0");

    /** The theme: {@code qwcanvas} copied whole. */
    static void themes(JavaArchive jar) {
        Path root = Path.of(JAR_THEMES + "qwcanvas");
        try (Stream<Path> files = Files.walk(root)) {
            files.filter(Files::isRegularFile)
                    .forEach(file -> jar.addAsResource(file.toFile(), THEMES + "qwcanvas/" + root.relativize(file)));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    // ---- the printed lines, as WordPress printed them

    static String auto() {
        return "<style id=\"wp-img-auto-sizes-contain-inline-css\">\n"
                + "img:is([sizes=auto i],[sizes^=\"auto,\" i]){contain-intrinsic-size:3000px 1500px}\n"
                + "/*# sourceURL=wp-img-auto-sizes-contain-inline-css */\n"
                + "</style>\n";
    }

    static String block(String h, String name) {
        return "<link rel='stylesheet' id='wp-block-" + name + "-css' href='" + h + "/wp-includes/blocks/" + name
                + "/style.min.css?ver=7.1.3' media='all' />\n";
    }

    static String library(String h) {
        return "<link rel='stylesheet' id='wp-block-library-css' href='" + h
                + "/wp-includes/css/dist/block-library/common.min.css?ver=7.1.3' media='all' />\n";
    }

    static String skipLink(String h) {
        return "<link rel='stylesheet' id='wp-block-template-skip-link-css' href='" + h
                + "/wp-includes/css/wp-block-template-skip-link.min.css?ver=7.1.3' media='all' />\n";
    }

    static String theme(String h) {
        return "<link rel='stylesheet' id='qwcanvas-style-css' href='" + h
                + "/wp-content/themes/qwcanvas/style.css?ver=1.0' media='all' />\n"
                + "<link rel='stylesheet' id='qwcanvas-urls-css' href='" + h
                + "/wp-content/themes/qwcanvas/css/urls.css?ver=1.0' media='all' />\n";
    }

    static final String GROUP_SUPPORTS = "<style id=\"core-block-supports-inline-css\">\n"
            + ".wp-container-core-group-is-layout-c1359bfd > :where(:not(.alignleft):not(.alignright)"
            + ":not(.alignfull)){max-width:500px;margin-left:auto !important;margin-right:auto !important;}"
            + ".wp-container-core-group-is-layout-c1359bfd > .alignwide{max-width:500px;}"
            + ".wp-container-core-group-is-layout-c1359bfd .alignfull{max-width:none;}\n"
            + "/*# sourceURL=core-block-supports-inline-css */\n"
            + "</style>\n";

    static final String CANVAS_START = "\t<meta charset=\"UTF-8\" />\n"
            + "\t<meta name=\"viewport\" content=\"width=device-width, initial-scale=1\" />\n"
            + "<meta name='robots' content='max-image-preview:large' />\n";

    static final String POST_TITLE = "<title>First post &#8211; Test</title>\n";

    /** The single post's link run at priority 10. */
    static String singleLinks(Site site) {
        String h = site.home;
        return "<link rel=\"https://api.w.org/\" href=\"" + h + "/wp-json/\" /><link rel=\"alternate\" title=\"JSON\""
                + " type=\"application/json\" href=\"" + h + "/wp-json/wp/v2/posts/" + site.first.value() + "\" />"
                + "<link rel=\"canonical\" href=\"" + h + "/2026/01/05/first-post/\" />\n"
                + "<link rel='shortlink' href='" + h + "/?p=" + site.first.value() + "' />\n";
    }

    /** The head of the fixture's single post. */
    static String singleHead(Site site) {
        String h = site.home;
        return CANVAS_START
                + POST_TITLE
                + auto()
                + block(h, "site-title")
                + block(h, "post-title")
                + block(h, "paragraph")
                + block(h, "image")
                + block(h, "heading")
                + block(h, "group")
                + block(h, "post-content")
                + block(h, "site-tagline")
                + library(h)
                + GlobalStylesDigests.CORE
                + GROUP_SUPPORTS
                + skipLink(h)
                + theme(h)
                + singleLinks(site);
    }

    // ---- the tests

    @Test
    void queueOrder() throws Exception {
        Site site = site();
        String h = site.home;
        RawHttp.Answer single = site.get(SINGLE, 0, "");
        assertThat(single.status()).isEqualTo(200);
        assertThat(head(single)).isEqualTo(singleHead(site));
        assertThat(head(site.get("/", 0, "")))
                .isEqualTo(CANVAS_START + "<title>Test &#8211; Just another test site</title>\n" + auto()
                        + block(h, "site-title") + block(h, "post-title") + block(h, "post-template")
                        + block(h, "group") + block(h, "site-tagline") + library(h) + GlobalStylesDigests.LOOP
                        + skipLink(h) + theme(h)
                        + "<link rel=\"https://api.w.org/\" href=\"" + h + "/wp-json/\" />");
        RawHttp.Answer missing = site.get("/nope/", 0, "");
        assertThat(missing.status()).isEqualTo(404);
        assertThat(head(missing))
                .isEqualTo(CANVAS_START + "<title>Page not found &#8211; Test</title>\n" + auto()
                        + block(h, "site-title") + block(h, "paragraph") + block(h, "group")
                        + block(h, "site-tagline") + library(h) + GlobalStylesDigests.CORE + skipLink(h) + theme(h)
                        + "<link rel=\"https://api.w.org/\" href=\"" + h + "/wp-json/\" />");
    }

    @Test
    void nonCoreHandleInRenderOrder() throws Exception {
        Site site = site();
        String h = site.home;
        assertThat(head(site.get(SINGLE, 0, "x-case: box\r\n")))
                .isEqualTo(CANVAS_START + POST_TITLE + auto() + block(h, "site-title") + block(h, "post-title")
                        + "<link rel='stylesheet' id='qw-box-style-css' href='" + h
                        + "/wp-content/qw-box.css?ver=3' media='all' />\n"
                        + "<style id=\"qw-box-style-inline-css\">\n.qw-box{color:blue}\n"
                        + "/*# sourceURL=qw-box-style-inline-css */\n</style>\n"
                        + block(h, "paragraph") + block(h, "image") + block(h, "heading") + block(h, "group")
                        + block(h, "post-content") + block(h, "site-tagline") + library(h) + GlobalStylesDigests.CORE
                        + GROUP_SUPPORTS
                        + skipLink(h) + theme(h) + singleLinks(site));
    }

    @Test
    void supportTagsAtTheirPriority() throws Exception {
        Site site = site();
        String h = site.home;
        assertThat(head(site.get(SINGLE, 0, "x-case: support\r\n")))
                .isEqualTo(CANVAS_START + POST_TITLE + "<style>.direct-early{color:teal}</style>\n" + auto()
                        + block(h, "site-title") + block(h, "post-title") + block(h, "paragraph") + block(h, "image")
                        + block(h, "heading") + block(h, "group") + block(h, "post-content")
                        + block(h, "site-tagline") + library(h) + GlobalStylesDigests.CORE + GROUP_SUPPORTS
                        + skipLink(h) + theme(h)
                        + singleLinks(site) + "<style>.direct{color:green}</style>\n");
    }

    @Test
    void duotoneOnACanvas() throws Exception {
        Site site = site();
        String h = site.home;
        site.content(site.first, String.format(DUOTONE_POST, site.image, site.large));
        // the head's script modules of the lightbox are not printed yet: the styles up to the link run are compared
        String head = head(site.get(SINGLE, 0, ""));
        assertThat(head.substring(0, head.indexOf("<link rel=\"https://api.w.org/\"")))
                .isEqualTo(CANVAS_START + POST_TITLE + auto() + block(h, "site-title") + block(h, "post-title")
                        + block(h, "image") + block(h, "post-content") + block(h, "group")
                        + block(h, "site-tagline") + library(h) + GlobalStylesDigests.DUOTONE
                        + "<style id=\"core-block-supports-inline-css\">\n"
                        + ".wp-duotone-dark-grayscale.wp-block-image img, .wp-duotone-dark-grayscale.wp-block-image"
                        + " .components-placeholder{filter:var(--wp--preset--duotone--dark-grayscale);}"
                        + ".wp-duotone-000000-ff0000-1.wp-block-image img, .wp-duotone-000000-ff0000-1.wp-block-image"
                        + " .components-placeholder{filter:url(#wp-duotone-000000-ff0000-1);}\n"
                        + "/*# sourceURL=core-block-supports-inline-css */\n</style>\n" + skipLink(h) + theme(h));
    }

    @Test
    void autoSizesFirst() throws Exception {
        Site site = site();
        for (String path : List.of(SINGLE, "/", "/nope/", "/?s=zzzz")) {
            String head = head(site.get(path, 0, ""));
            int first = head.indexOf("<style");
            assertThat(first).as(path).isPositive().isLessThan(head.indexOf("<link rel='stylesheet'"));
            assertThat(head.substring(first)).as(path).startsWith(auto());
            assertThat(head.indexOf("wp-img-auto-sizes-contain", first + 1 + auto().length()))
                    .as(path)
                    .isEqualTo(-1);
        }
    }

    @Test
    void skipLinkStyleForAnyTemplateWithContent() throws Exception {
        Site site = site();
        String h = site.home;
        // a stored template without any block and without a main element: no link, but its style
        site.row("single", "plain text");
        assertThat(head(site.get(SINGLE, 0, "")))
                .isEqualTo(CANVAS_START
                        + POST_TITLE
                        + auto()
                        + library(h)
                        + GlobalStylesDigests.CORE
                        + skipLink(h)
                        + theme(h)
                        + singleLinks(site));
        // an empty template a visitor gets (no theme file of its slug): no content, no skip link's style
        site.row("single-post", "");
        RawHttp.Answer empty = site.get(SINGLE, 0, "");
        assertThat(empty.text()).contains("\">\n\n\n");
        assertThat(head(empty))
                .isEqualTo(CANVAS_START
                        + POST_TITLE
                        + auto()
                        + library(h)
                        + GlobalStylesDigests.CORE
                        + theme(h)
                        + singleLinks(site));
    }

    @Test
    void emptyTemplateAlertStylesStayWithTheirRequest() throws Exception {
        Site site = site();
        String h = site.home;
        site.row("single", "");
        // the administrator sees the alert, its style first after the auto-sizes style, and the skip link's style
        assertThat(head(site.get(SINGLE, site.admin, "")))
                .isEqualTo(CANVAS_START + POST_TITLE + auto()
                        + "<link rel='stylesheet' id='wp-empty-template-alert-css'"
                        + " href='" + h + "/wp-includes/css/wp-empty-template-alert.min.css?ver=7.1.3' media='all'"
                        + " />\n" + library(h) + GlobalStylesDigests.CORE + skipLink(h) + theme(h) + singleLinks(site));
        // the next visitor gets the theme's file and nothing the administrator's request queued
        assertThat(head(site.get(SINGLE, 0, ""))).isEqualTo(singleHead(site));
        assertThat(head(site.get(SINGLE, 0, "x-case: box\r\n"))).contains("qw-box-style");
        assertThat(head(site.get(SINGLE, 0, ""))).isEqualTo(singleHead(site));
    }

    @Test
    void hostileHandlesAreEscaped() throws Exception {
        Site site = site();
        String h = site.home;
        String head = assertTimeoutPreemptively(
                Duration.ofSeconds(10), () -> head(site.get(SINGLE, 0, "x-case: hostile\r\n")));
        assertThat(head)
                .isEqualTo(CANVAS_START + POST_TITLE + auto() + block(h, "site-title") + block(h, "post-title")
                        + "<link rel='stylesheet' id='qw&quot;&#039;&lt;b&gt;&amp;h-css' href='" + h
                        + "/wp-content/a%20b&#039;cd.css?ver=1%26x%3D%27%22%3E%20y' media='all' />\n"
                        + "<style id=\"qw&quot;&apos;&lt;b&gt;&amp;h-inline-css\">\n"
                        + ".h{x:1}\\3c\\2fSTYLE ><script>x</script>\n"
                        + "/*# sourceURL=qw%22%27%3Cb%3E%26h-inline-css */\n</style>\n"
                        + "<style id=\"qw-only&lt;i&gt;-inline-css\">\n.o{y:2}\n"
                        + "/*# sourceURL=qw-only%3Ci%3E-inline-css */\n</style>\n"
                        + block(h, "paragraph") + block(h, "image") + block(h, "heading") + block(h, "group")
                        + block(h, "post-content") + block(h, "site-tagline") + library(h) + GlobalStylesDigests.CORE
                        + GROUP_SUPPORTS
                        + skipLink(h) + theme(h) + singleLinks(site));
    }

    @Test
    void outsideARequestNothingPrints() throws Exception {
        // a thread with no request and no render: the canvas styles are empty, nothing is thrown
        PageContext page = new PageContext(null, null, null, null, null, "http://example.org");
        ExecutorService thread = Executors.newSingleThreadExecutor();
        try {
            assertThat(thread.submit(() -> canvasStyles.head(page)).get(10, TimeUnit.SECONDS))
                    .isEmpty();
        } finally {
            thread.shutdownNow();
        }
    }

    /**
     * The page's head: from after {@code <head>} and its line feed up to {@code </head>}, its {@code global-styles}
     * element written as its digest line.
     */
    private static String head(RawHttp.Answer answer) {
        String page = GlobalStylesDigests.digested(answer.text());
        int start = page.indexOf("<head>\n");
        int end = page.indexOf("</head>");
        assertThat(start).isNotNegative();
        assertThat(end).isGreaterThan(start);
        return page.substring(start + "<head>\n".length(), end);
    }

    // ---- the request's cases

    /**
     * What the request's {@code x-case} header asks the blocks to do while the post title (or, for
     * {@code support}, the first paragraph) renders: {@code box} queues a style of another block library, with inline
     * CSS; {@code support} adds two bare support style tags, at priorities 1 and 10; {@code hostile} queues styles with
     * hostile handles, an address, a version and inline CSS. Each happens once per request.
     */
    @ForBlock({"core/post-title", "core/paragraph"})
    @ApplicationScoped
    public static class CaseFilter implements BlockOutputFilter {

        @Inject
        CurrentVertxRequest current;

        @Override
        public String filter(String content, Block parsed, BlockInstance block, RenderScope scope) {
            String wanted = current.getCurrent().request().getHeader("x-case");
            if (wanted == null) {
                return content;
            }
            Fired fired = scope.slot(Fired.class, Fired::new);
            String name = parsed.name() == null ? "" : parsed.name();
            if (name.equals("core/post-title") && fired.first("title")) {
                if (wanted.equals("box")) {
                    scope.assets().addInlineStyle("qw-box-style", ".qw-box{color:blue}");
                    scope.assets().enqueueStyle("qw-box-style");
                } else if (wanted.equals("hostile")) {
                    scope.assets().addInlineStyle(HANDLE, ".h{x:1}</STYLE ><script>x</script>");
                    scope.assets().enqueueStyle(HANDLE);
                    scope.assets().addInlineStyle("qw-only<i>", ".o{y:2}");
                    scope.assets().enqueueStyle("qw-only<i>");
                }
            }
            if (name.equals("core/paragraph") && wanted.equals("support") && fired.first("paragraph")) {
                scope.assets().addSupportStyle(".direct-early{color:teal}", 1);
                scope.assets().addSupportStyle(".direct{color:green}", 10);
            }
            return content;
        }
    }

    /** What a request's case has done already. */
    public static final class Fired {

        private final Set<String> done = new HashSet<>();

        /** Whether {@code what} happens now for the first time. */
        boolean first(String what) {
            return done.add(what);
        }
    }

    /** The registrations of the case's styles: the other library's style and the hostile one. */
    @ApplicationScoped
    public static class CaseStyles implements StyleSource {

        @Override
        public Optional<RegisteredStyle> style(String handle, String siteUrl) {
            if (handle.equals("qw-box-style")) {
                return Optional.of(new RegisteredStyle(
                        handle,
                        Optional.of(siteUrl + "/wp-content/qw-box.css"),
                        List.of(),
                        Optional.of("3"),
                        "all",
                        Optional.empty()));
            }
            if (handle.equals(HANDLE)) {
                return Optional.of(new RegisteredStyle(
                        handle,
                        Optional.of(siteUrl + "/wp-content/a b'c\"<d>.css"),
                        List.of(),
                        Optional.of("1&x='\"> y"),
                        "all",
                        Optional.empty()));
            }
            return Optional.empty();
        }
    }

    // ---- the fixture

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
    PreviewSessions sessions;

    @Inject
    BlockCanvasStyles canvasStyles;

    @Inject
    CurrentIdentityAssociation identities;

    /**
     * A new site with WordPress's fixture: {@code /%year%/%monthnum%/%day%/%postname%/} permalinks, posts on the
     * front, {@code qwcanvas} active, the site "Test" and its tagline, an administrator, the image {@code sunset.png}
     * (1200 by 800, alt text "A sunset") and the post {@code first-post} of 2026-01-05.
     */
    private Site site() throws Exception {
        String domain = "canvas-" + UUID.randomUUID().toString().substring(0, 8) + ".test";
        SiteId id =
                system.call(() -> sites.create(NewSite.of(domain, "/", "Test")).id());
        Site site = new Site(id, domain);
        site.option("permalink_structure", TextNode.valueOf("/%year%/%monthnum%/%day%/%postname%/"));
        site.option("show_on_front", TextNode.valueOf("posts"));
        site.option("blogname", TextNode.valueOf("Test"));
        site.option("blogdescription", TextNode.valueOf("Just another test site"));
        site.option("stylesheet", TextNode.valueOf("qwcanvas"));
        site.option("template", TextNode.valueOf("qwcanvas"));
        ThemeApp.settleSeeding(site.id);
        site.admin = site.member("administrator");
        MediaSnapshot image = site.upload();
        site.image = image.post().id().value();
        site.large = image.sizeUrls().get("large");
        site.first = site.post(
                "post",
                "first-post",
                "First post",
                "2026-01-05T09:00:00Z",
                String.format(FIRST_POST, site.image, site.large));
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

        /**
         * The page at {@code path} for {@code user} (a visitor for 0; a user through a preview session of the site, the
         * front end's one credential), with extra header lines.
         */
        RawHttp.Answer get(String path, long user, String headers) throws Exception {
            String session = user == 0
                    ? ""
                    : "Cookie: quarkword_preview="
                            + scope.call(id, () -> {
                                identities.setIdentity(identity(user));
                                return sessions.open(UserId.of(user)).token();
                            })
                            + "\r\n";
            return RawHttp.send(server, domain, "GET", path, session + headers, new byte[0]);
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

        /** A post row written past the services, by the site's administrator. */
        PostId post(String type, String slug, String title, String date, String content) {
            String guid = "guid-" + UUID.randomUUID();
            Jdbc.update(
                    dataSource,
                    "insert into qw_post (site_id, type, status, slug, title, content, excerpt, author_id,"
                            + " published_at, created_at, modified_at, comment_status, ping_status, guid) values"
                            + " (?, ?, 'publish', ?, ?, ?, '', ?, " + instant() + ", " + instant() + ", " + instant()
                            + ", 'open', 'open', ?)",
                    id.value(),
                    type,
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

        /** Replaces the post's content, past the services. */
        void content(PostId post, String content) {
            Jdbc.update(dataSource, "update qw_post set content = ? where id = ?", content, post.value());
        }

        /** A published {@code wp_template} row of {@code slug} under the {@code qwcanvas} {@code wp_theme} term. */
        PostId row(String slug, String content) {
            String guid = "guid-" + UUID.randomUUID();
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
                    instantText("2026-01-08T09:00:00Z"),
                    instantText("2026-01-08T09:00:00Z"),
                    instantText("2026-01-08T09:00:00Z"),
                    guid);
            PostId post = PostId.of(firstId("select id from qw_post where guid = ?", guid));
            if (Jdbc.rows(
                            dataSource,
                            "select id from qw_term where site_id = ? and taxonomy = 'wp_theme' and slug = 'qwcanvas'",
                            id.value())
                    .isEmpty()) {
                Jdbc.update(
                        dataSource,
                        "insert into qw_term (site_id, taxonomy, name, slug, parent_id, description) values (?,"
                                + " 'wp_theme', 'qwcanvas', 'qwcanvas', null, '')",
                        id.value());
            }
            long term = firstId(
                    "select id from qw_term where site_id = ? and taxonomy = 'wp_theme' and slug = 'qwcanvas'",
                    id.value());
            Jdbc.update(
                    dataSource,
                    "insert into qw_term_assignment (site_id, post_id, term_id) values (?, ?, ?)",
                    id.value(),
                    post.value(),
                    term);
            return post;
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

    /** The identity of {@code user}, as the security module leaves it. */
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
