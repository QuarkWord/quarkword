package org.quarkword.theme.deployment;

import static org.assertj.core.api.Assertions.assertThat;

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
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import java.util.stream.Stream;
import javax.imageio.ImageIO;
import org.jboss.logmanager.ExtLogRecord;
import org.jboss.shrinkwrap.api.asset.StringAsset;
import org.jboss.shrinkwrap.api.spec.JavaArchive;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.blocks.BlockInstance;
import org.quarkword.blocksrender.BlockOutputFilter;
import org.quarkword.blocksrender.BlockRenders;
import org.quarkword.blocksrender.ForBlock;
import org.quarkword.blocksrender.RenderScope;
import org.quarkword.core.PostId;
import org.quarkword.core.RemovedFilters;
import org.quarkword.core.SiteId;
import org.quarkword.core.UserId;
import org.quarkword.front.FrontRenderer;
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
import org.quarkword.theme.FooterContributor;
import org.quarkword.theme.HeadContributor;
import org.quarkword.theme.PageContext;
import org.quarkword.theme.PagePosition;
import org.quarkword.theme.runtime.ThemePageRenderer;

/**
 * Front-end pages rendered through the active theme, on both databases: the block canvas's document and a theme's
 * own Qute shell around the page, the body rendered before the head and the footer, the four outcomes of the template
 * loader, the attachment template taking WordPress's {@code prepend_attachment} off, requests that share nothing, and
 * broken Qute files. Each expected value is what WordPress printed for the same theme files, rows and request (the
 * host, ids and upload folder written as this test's own); the head holds the theme module's viewport, robots, title
 * and link run (REST API links, canonical link, shortlink) with the test's own items around them, and the footer the
 * speculation rules between the test's items: markers in place of the rest of WordPress's {@code wp_head} and
 * {@code wp_footer} output. The
 * block canvas's head also holds its style queue as WordPress prints it with every stylesheet linked (the application's
 * inline budget is 0), WordPress's {@code global-styles} element written as its digest line (the page printed here is
 * digested the same way before the comparison), and so does a classic theme's head, where the hoist places the
 * element.
 *
 * <p>The application holds {@code qwcanvas} (a block theme), {@code qwshellq} (a classic theme with its own
 * {@code qute/document.html}), {@code qwjsonphp} (a classic theme with a {@code theme.json} whose only index is an
 * {@code index.php} presence file) and {@code qwphponly} (a classic theme with only that file). A directory made for
 * this test holds {@code qwdisk}, a classic theme whose single template is moved away and back while the application
 * runs, and two themes whose files break after the build (which refuses a broken file): {@code qwbroken} (a slot that
 * does not parse and one that names a missing value) and {@code qwbrokenshell} (a shell that calls a missing method).
 */
class ThemePageRendererDbTest {

    static final String JAR_THEMES = "src/test/resources/jar-themes/";
    static final String THEMES = "META-INF/quarkword/themes/";
    static final String SINGLE = "/2026/01/05/first-post/";

    static final String ZERO = "<meta name=\"qw-head\" content=\"zero\" />\n";
    static final String ONE = "<meta name=\"qw-head\" content=\"one\" />\n";
    static final String ROBOTS = "<meta name='robots' content='max-image-preview:large' />\n";
    static final String TITLE = "<title>First post &#8211; Test</title>\n";

    /**
     * The link run WordPress prints at priority 10 for the single post of {@code site}: the REST API links, joined on
     * one line with the canonical link, then the shortlink.
     */
    static String links(Site site) {
        return "<link rel=\"https://api.w.org/\" href=\"" + site.home + "/wp-json/\" /><link rel=\"alternate\""
                + " title=\"JSON\" type=\"application/json\" href=\"" + site.home + "/wp-json/wp/v2/posts/"
                + site.first.value() + "\" /><link rel=\"canonical\" href=\"" + site.home + SINGLE + "\" />\n"
                + "<link rel='shortlink' href='" + site.home + "/?p=" + site.first.value() + "' />\n";
    }

    /**
     * The head of the single post on the block canvas: the test's items around the theme module's own viewport,
     * robots, title and link run, in the order of their positions.
     */
    static String head(Site site, String styles) {
        return ZERO + "<meta name=\"viewport\" content=\"width=device-width, initial-scale=1\" />\n" + ROBOTS + ONE
                + TITLE + styles + links(site);
    }

    /**
     * The style queue WordPress prints for the single post of {@code site} on {@code qwcanvas}, every stylesheet
     * linked: the handles the blocks queued as they rendered ({@code wp-block-heading} queued by the tagline's probe),
     * the block library, the global styles (their digest line), the skip link's style and the theme's styles.
     */
    static String canvasStyles(Site site) {
        String h = site.home;
        StringBuilder out = new StringBuilder("<style id=\"wp-img-auto-sizes-contain-inline-css\">\n"
                + "img:is([sizes=auto i],[sizes^=\"auto,\" i]){contain-intrinsic-size:3000px 1500px}\n"
                + "/*# sourceURL=wp-img-auto-sizes-contain-inline-css */\n</style>\n");
        for (String block : List.of(
                "site-title", "post-title", "paragraph", "image", "post-content", "group", "site-tagline", "heading")) {
            out.append("<link rel='stylesheet' id='wp-block-")
                    .append(block)
                    .append("-css' href='")
                    .append(h)
                    .append("/wp-includes/blocks/")
                    .append(block)
                    .append("/style.min.css?ver=7.1.3' media='all' />\n");
        }
        return out.append("<link rel='stylesheet' id='wp-block-library-css' href='")
                .append(h)
                .append("/wp-includes/css/dist/block-library/common.min.css?ver=7.1.3' media='all' />\n")
                .append(GlobalStylesDigests.CORE)
                .append("<link rel='stylesheet' id='wp-block-template-skip-link-css' href='")
                .append(h)
                .append("/wp-includes/css/wp-block-template-skip-link.min.css?ver=7.1.3' media='all' />\n")
                .append("<link rel='stylesheet' id='qwcanvas-style-css' href='")
                .append(h)
                .append("/wp-content/themes/qwcanvas/style.css?ver=1.0' media='all' />\n")
                .append("<link rel='stylesheet' id='qwcanvas-urls-css' href='")
                .append(h)
                .append("/wp-content/themes/qwcanvas/css/urls.css?ver=1.0' media='all' />\n")
                .toString();
    }

    /** The head of the single post on a Qute page: the title comes first of its priority, there is no viewport. */
    static String quteHead(Site site) {
        return ZERO + TITLE + ROBOTS + ONE + classicStyles(site.home, true) + links(site);
    }

    /**
     * The styles WordPress prints at priority 8 on a classic theme's page whose content queued no block style, every
     * stylesheet linked: the auto-sizes style, the block library, the line feeds of the hoist, then the classic theme
     * styles and the theme's style when the theme has no {@code theme.json} ({@code qwshellq}); without them when it
     * has one ({@code qwjsonphp}); WordPress's {@code global-styles} element as its digest line where the hoist places
     * it, after the blank line that follows the block library or the classic theme styles.
     */
    static String classicStyles(String h, boolean withoutThemeJson) {
        String start = "<style id=\"wp-img-auto-sizes-contain-inline-css\">\n"
                + "img:is([sizes=auto i],[sizes^=\"auto,\" i]){contain-intrinsic-size:3000px 1500px}\n"
                + "/*# sourceURL=wp-img-auto-sizes-contain-inline-css */\n</style>\n"
                + "<link rel='stylesheet' id='wp-block-library-css' href='" + h
                + "/wp-includes/css/dist/block-library/common.min.css?ver=7.1.3' media='all' />\n\n";
        if (!withoutThemeJson) {
            return start + "\n" + GlobalStylesDigests.CORE + "\n";
        }
        return start + "<link rel='stylesheet' id='classic-theme-styles-css' href='" + h
                + "/wp-includes/css/classic-themes.min.css?ver=7.1.3' media='all' />\n\n" + GlobalStylesDigests.CLASSIC
                + "\n"
                + "<link rel='stylesheet' id='qwshellq-style-css' href='" + h
                + "/wp-content/themes/qwshellq/style.css?ver=1.0' media='all' />\n";
    }

    /**
     * The footer of a visitor's page on {@code theme}: the test's item of priority 9, WordPress's speculation rules (as
     * printed for the test themes, the theme's folder in the paths), the test's item of priority 20.
     */
    static String footer(String theme) {
        return "<!-- first -->\n<script type=\"speculationrules\">\n{\"prefetch\":[{\"source\":\"document\",\"where\":"
                + "{\"and\":[{\"href_matches\":\"/*\"},{\"not\":{\"href_matches\":[\"/wp-*.php\",\"/wp-admin/*\","
                + "\"/wp-content/uploads/*\",\"/wp-content/*\",\"/wp-content/plugins/*\",\"/wp-content/themes/" + theme
                + "/*\",\"/*\\\\?(.+)\"]}},{\"not\":{\"selector_matches\":\"a[rel~=\\\"nofollow\\\"]\"}},{\"not\":"
                + "{\"selector_matches\":\".no-prefetch, .no-prefetch a\"}}]},\"eagerness\":\"conservative\"}]}\n"
                + "</script>\n<!-- late -->\n";
    }

    /** The canvas document up to the body of the single post of {@code site}. */
    static String canvasOpen(Site site) {
        return canvasOpen(site, "");
    }

    /** As {@link #canvasOpen(Site)}, with {@code styles} printed at their place. */
    static String canvasOpen(Site site, String styles) {
        return "<!DOCTYPE html>\n<html lang=\"en-US\">\n<head>\n\t<meta charset=\"UTF-8\" />\n\t" + head(site, styles)
                + "</head>\n\n";
    }

    /** The footer of a logged-in viewer's page: no speculation rules between the test's items. */
    static final String LOGGED_IN_FOOTER = "<!-- first -->\n<!-- late -->\n";

    /** The end of a canvas document on {@code theme}. */
    static String canvasClose(String theme) {
        return "\n" + footer(theme) + "</body>\n</html>\n";
    }

    static final String GROUP = "<!-- wp:group --><div class=\"wp-block-group\"><p>x</p></div><!-- /wp:group -->";

    /** A theme directory made for this test, whose files change after the build. */
    static final Path WORK = Path.of("target/theme-page-renderer").toAbsolutePath();

    static final Path DISK = WORK.resolve("root").resolve("qwdisk");

    /** The disk theme, made before the application is built. */
    static final String PREPARED = prepare();

    @RegisterExtension
    static final QuarkusExtensionTest app = ThemeApp.with(
                    ThemePageRendererDbTest::themes,
                    ThemePageRendererDbTest.class,
                    GlobalStylesDigests.class,
                    Jdbc.class,
                    RawHttp.class,
                    HeadOne.class,
                    HeadZero.class,
                    ProbeHead.class,
                    FooterLate.class,
                    FooterFirst.class,
                    TaglineProbe.class)
            .overrideConfigKey("quarkword.theme.directories", PREPARED)
            .overrideConfigKey("quarkword.theme.default", "qwcanvas")
            .overrideConfigKey("quarkword.theme.inline-styles-limit", "0");

    /** The classic theme {@code qwdisk} on disk: its index and single Qute templates. */
    static String prepare() {
        try {
            ThemeApp.deleteTree(WORK);
            Files.createDirectories(DISK.resolve("qute"));
            Files.writeString(DISK.resolve("style.css"), "/*\nTheme Name: QW Disk\nVersion: 1.0\n*/\n");
            Files.writeString(DISK.resolve("qute/index.html"), "disk index\n");
            Files.writeString(DISK.resolve("qute/single.html"), "disk single\n");
            Path root = WORK.resolve("root");
            Files.createDirectories(root.resolve("qwbroken/qute"));
            Files.writeString(root.resolve("qwbroken/style.css"), "/*\nTheme Name: QW Broken\nVersion: 1.0\n*/\n");
            Files.writeString(root.resolve("qwbroken/qute/index.html"), "ok\n");
            Files.writeString(root.resolve("qwbroken/qute/single.html"), "ok\n");
            Files.writeString(root.resolve("qwbroken/qute/page.html"), "ok\n");
            Files.createDirectories(root.resolve("qwbrokenshell/qute"));
            Files.writeString(
                    root.resolve("qwbrokenshell/style.css"), "/*\nTheme Name: QW Broken Shell\nVersion: 1.0\n*/\n");
            Files.writeString(root.resolve("qwbrokenshell/qute/index.html"), "ok\n");
            Files.writeString(root.resolve("qwbrokenshell/qute/document.html"), "<html {lang}>{body}</html>\n");
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return WORK.resolve("root").toString();
    }

    /** The themes: {@code qwcanvas} and {@code qwshellq} copied whole, and the themes written here. */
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
        add(jar, "qwjsonphp/style.css", "/*\nTheme Name: QW Json Php\nVersion: 1.0\n*/\n");
        add(jar, "qwjsonphp/theme.json", "{\"version\":3}\n");
        add(jar, "qwjsonphp/index.php", "");
        add(jar, "qwphponly/style.css", "/*\nTheme Name: QW Php Only\nVersion: 1.0\n*/\n");
        add(jar, "qwphponly/index.php", "");
    }

    private static void add(JavaArchive jar, String path, String text) {
        jar.addAsResource(new StringAsset(text), THEMES + path);
    }

    /** A {@code wp_head} item at priority 1, after the robots meta. */
    @ApplicationScoped
    public static class HeadOne implements HeadContributor {

        @Override
        public PagePosition position(PageContext page) {
            return new PagePosition(1, 30);
        }

        @Override
        public String head(PageContext page) {
            return "<meta name=\"qw-head\" content=\"one\" />\n";
        }
    }

    /** A {@code wp_head} item at priority 0, which prints before the one at priority 1. */
    @ApplicationScoped
    public static class HeadZero implements HeadContributor {

        @Override
        public PagePosition position(PageContext page) {
            return new PagePosition(0, 0);
        }

        @Override
        public String head(PageContext page) {
            return "<meta name=\"qw-head\" content=\"zero\" />\n";
        }
    }

    /**
     * A late {@code wp_head} item that prints, when the request's {@code x-probe} header asks, what the head sees:
     * {@code styles} the queued style handles, {@code id} the next {@code qw-probe-} id, {@code removed} whether
     * {@code prepend_attachment} was taken off, {@code group} a group block rendered now; nothing without the header.
     */
    @ApplicationScoped
    public static class ProbeHead implements HeadContributor {

        @Inject
        CurrentVertxRequest current;

        @Inject
        BlockRenders renders;

        @Inject
        RemovedFilters removed;

        @Override
        public PagePosition position(PageContext page) {
            return new PagePosition(99, 5);
        }

        @Override
        public String head(PageContext page) {
            String probe = current.getCurrent().request().getHeader("x-probe");
            if (probe == null) {
                return "";
            }
            String value = switch (probe) {
                case "styles" -> String.join(" ", renders.scope().assets().styles());
                case "id" -> renders.scope().uniquePrefixedId("qw-probe-");
                case "removed" -> String.valueOf(removed.removed("prepend_attachment"));
                case "group" -> renders.doBlocks(GROUP);
                default -> "?";
            };
            return "<!--probe:" + value + "-->\n";
        }
    }

    /** A {@code wp_footer} item at priority 20. */
    @ApplicationScoped
    public static class FooterLate implements FooterContributor {

        @Override
        public PagePosition position(PageContext page) {
            return new PagePosition(20, 0);
        }

        @Override
        public String footer(PageContext page) {
            return "<!-- late -->\n";
        }
    }

    /** A {@code wp_footer} item at priority 9, which prints before WordPress's priority 10 and the one at priority 20. */
    @ApplicationScoped
    public static class FooterFirst implements FooterContributor {

        @Override
        public PagePosition position(PageContext page) {
            return new PagePosition(9, 0);
        }

        @Override
        public String footer(PageContext page) {
            return "<!-- first -->\n";
        }
    }

    /**
     * A block filter on the site tagline, which the footer template part prints last: it counts its calls, queues the
     * {@code wp-block-heading} style and takes a {@code qw-probe-} id, leaving the markup as it is.
     */
    @ForBlock("core/site-tagline")
    @ApplicationScoped
    public static class TaglineProbe implements BlockOutputFilter {

        static final AtomicInteger CALLS = new AtomicInteger();

        @Override
        public String filter(String content, Block parsed, BlockInstance block, RenderScope scope) {
            CALLS.incrementAndGet();
            scope.assets().enqueueStyle("wp-block-heading");
            scope.uniquePrefixedId("qw-probe-");
            return content;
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
    FrontRenderer renderer;

    @Inject
    PreviewSessions sessions;

    @Inject
    CurrentIdentityAssociation identities;

    final List<String> errors = new CopyOnWriteArrayList<>();

    final Handler recorder = new Handler() {
        @Override
        public void publish(LogRecord record) {
            if (record.getLevel().intValue() >= Level.SEVERE.intValue()) {
                errors.add(record instanceof ExtLogRecord ext ? ext.getFormattedMessage() : record.getMessage());
            }
        }

        @Override
        public void flush() {}

        @Override
        public void close() {}
    };

    final Logger logger = Logger.getLogger("org.quarkword.theme");

    @BeforeEach
    void listen() {
        logger.addHandler(recorder);
    }

    @AfterEach
    void stop() {
        logger.removeHandler(recorder);
    }

    @Test
    void canvasShellBytes() throws Exception {
        Site site = site("qwcanvas", "qwcanvas");
        String u = site.uploads;
        RawHttp.Answer page = site.get(SINGLE, 0, "");
        assertThat(page.status()).isEqualTo(200);
        assertThat(GlobalStylesDigests.digested(page.text()))
                .isEqualTo(canvasOpen(site, canvasStyles(site))
                        + "<body class=\"wp-singular post-template-default single single-post postid-"
                        + site.first.value() + " single-format-standard wp-embed-responsive wp-theme-qwcanvas\">\n\n"
                        + "<a class=\"skip-link screen-reader-text\" id=\"wp-skip-link\" href=\"#wp--skip-link--target\">"
                        + "Skip to content</a><div class=\"wp-site-blocks\"><header class=\"wp-block-template-part\">"
                        + "<h1 class=\"wp-block-site-title\"><a href=\"" + site.home + "\" target=\"_self\""
                        + " rel=\"home\">Test</a></h1>\n</header>\n\n<main id=\"wp--skip-link--target\""
                        + " class=\"wp-block-group is-layout-flow wp-block-group-is-layout-flow\"><h1"
                        + " class=\"wp-block-post-title\">First post</h1>\n<div class=\"entry-content"
                        + " wp-block-post-content is-layout-flow wp-block-post-content-is-layout-flow\">\n<p"
                        + " class=\"wp-block-paragraph\">Hello &#8220;quoted&#8221; world &#8212; it&#8217;s"
                        + " here&#8230;</p>\n\n\n\n<figure class=\"wp-block-image size-large\"><img"
                        + " fetchpriority=\"high\" decoding=\"async\" width=\"1024\" height=\"683\" src=\"" + u
                        + "sunset-1024x683.png\" alt=\"A sunset\" class=\"wp-image-" + site.image + "\" srcset=\"" + u
                        + "sunset-1024x683.png 1024w, " + u + "sunset-300x200.png 300w, " + u + "sunset-768x512.png"
                        + " 768w, " + u + "sunset.png 1200w\" sizes=\"(max-width: 1024px) 100vw, 1024px\" />"
                        + "</figure>\n</div></main>\n\n<footer class=\"wp-block-template-part\"><p"
                        + " class=\"wp-block-site-tagline\">Just another test site</p>\n</footer>\n</div>"
                        + canvasClose("qwcanvas"));
    }

    @Test
    void quteShellBytes() throws Exception {
        Site site = site("qwshellq", "qwshellq");
        RawHttp.Answer page = site.get(SINGLE, 0, "");
        assertThat(page.status()).isEqualTo(200);
        assertThat(GlobalStylesDigests.digested(page.text()))
                .isEqualTo("<!DOCTYPE html>\n<html lang=\"en-US\">\n<head>\n<meta charset=\"UTF-8\">\n" + quteHead(site)
                        + "</head>\n<body class=\"wp-singular post-template-default single single-post postid-"
                        + site.first.value() + " single-format-standard wp-theme-qwshellq\">\n<header"
                        + " class=\"site-header\"><p class=\"site-title\">QW Shell Qute</p></header>\nqwshellq qute"
                        + " index\n" + footer("qwshellq") + "</body>\n</html>\n");
    }

    @Test
    void languageAndCharset() throws Exception {
        Site site = site("qwcanvas", "qwcanvas");
        site.rawOption("WPLANG", "fr_FR");
        assertThat(site.get(SINGLE, 0, "").text()).startsWith("<!DOCTYPE html>\n<html lang=\"fr-FR\">\n");
        site.rawOption("blog_charset", "");
        assertThat(site.get(SINGLE, 0, "").text())
                .startsWith("<!DOCTYPE html>\n<html lang=\"fr-FR\">\n<head>\n\t<meta charset=\"UTF-8\" />\n");
        Site shell = site("qwshellq", "qwshellq");
        shell.rawOption("WPLANG", "x\"y<z_Q");
        assertThat(shell.get(SINGLE, 0, "").text()).startsWith("<!DOCTYPE html>\n<html lang=\"x&quot;y&lt;z-Q\">\n");
    }

    @Test
    void bodyRendersBeforeHead() throws Exception {
        Site site = site("qwcanvas", "qwcanvas");
        // the footer part's tagline rendered, queued its style and took the first id before the head printed
        assertThat(probe(site.get(SINGLE, 0, "x-probe: styles\r\n"))).contains("wp-block-heading");
        assertThat(probe(site.get(SINGLE, 0, "x-probe: id\r\n"))).isEqualTo("qw-probe-2");
    }

    @Test
    void groupBlocksFollowTheActiveThemesThemeJson() throws Exception {
        String flow = "<div class=\"wp-block-group is-layout-flow wp-block-group-is-layout-flow\"><p>x</p></div>";
        assertThat(probe(site("qwcanvas", "qwcanvas").get(SINGLE, 0, "x-probe: group\r\n")))
                .isEqualTo(flow);
        assertThat(probe(site("qwjsonphp", "qwjsonphp").get(SINGLE, 0, "x-probe: group\r\n")))
                .isEqualTo(flow);
        assertThat(probe(site("qwshellq", "qwshellq").get(SINGLE, 0, "x-probe: group\r\n")))
                .isEqualTo("<div class=\"wp-block-group\"><div class=\"wp-block-group__inner-container is-layout-flow"
                        + " wp-block-group-is-layout-flow\"><p>x</p></div></div>");
    }

    @Test
    void outcomes() throws Exception {
        // a block template and a Qute template: the pages above; the canvas with no template
        Site json = site("qwjsonphp", "qwjsonphp");
        String visitor = GlobalStylesDigests.digested(json.get(SINGLE, 0, "").text());
        assertThat(visitor)
                .startsWith(canvasOpen(json, classicStyles(json.home, false)) + "<body class=\"")
                .endsWith("\">\n\n\n" + footer("qwjsonphp") + "</body>\n</html>\n");
        String admin =
                GlobalStylesDigests.digested(json.get(SINGLE, json.admin, "").text());
        assertThat(admin)
                .startsWith(canvasOpen(json, classicStyles(json.home, false)) + "<body class=\"")
                .endsWith("\">\n\n<h1>No matching template found</h1>\n" + LOGGED_IN_FOOTER + "</body>\n</html>\n");
        // a classic theme with no template for the request prints nothing at all
        RawHttp.Answer none = site("qwphponly", "qwphponly").get(SINGLE, 0, "");
        assertThat(none.status()).isEqualTo(200);
        assertThat(none.body()).isEmpty();
    }

    @Test
    void fallbackStepsAside() throws Exception {
        assertThat(renderer).isInstanceOf(ThemePageRenderer.class);
        String page = site("qwcanvas", "qwcanvas").get(SINGLE, 0, "").text();
        assertThat(page).doesNotContain("<article id=\"post-").doesNotContain("entry-date");
    }

    @Test
    void documentIsNeverATemplate() throws Exception {
        Site site = site("qwshellq", "qwshellq");
        site.meta(site.about, "{\"_wp_page_template\": [\"document.php\"]}");
        RawHttp.Answer page = site.get("/about/", 0, "");
        assertThat(page.status()).isEqualTo(200);
        assertThat(page.text()).contains("</header>\nqwshellq qute index\n" + footer("qwshellq") + "</body>");
        // an attachment whose type names document.php among its candidates
        site.option("wp_attachment_pages_enabled", TextNode.valueOf("1"));
        PostId file = site.attachment("letter", "document/x");
        RawHttp.Answer attachment = site.follow("/?attachment_id=" + file.value());
        assertThat(attachment.status()).isEqualTo(200);
        assertThat(attachment.text()).contains("</header>\nqwshellq qute index\n" + footer("qwshellq") + "</body>");
    }

    @Test
    void attachmentPagesDropPrependAttachment() throws Exception {
        Site site = site("qwcanvas", "qwcanvas");
        site.option("wp_attachment_pages_enabled", TextNode.valueOf("1"));
        Jdbc.update(dataSource, "update qw_post set parent_id = ? where id = ?", site.first.value(), site.image);
        String path = SINGLE + site.imageSlug + "/";
        String u = site.uploads;
        String open = "<main id=\"wp--skip-link--target\" class=\"wp-block-group is-layout-flow"
                + " wp-block-group-is-layout-flow\">";
        // the single template wins: the attachment getter found nothing, the markup stays in front of the content
        assertThat(probe(site.get(path, 0, "x-probe: removed\r\n"))).isEqualTo("false");
        assertThat(main(site.get(path, 0, "").text()))
                .isEqualTo(open + "<h1 class=\"wp-block-post-title\">Sunset</h1>\n<div class=\"entry-content"
                        + " wp-block-post-content is-layout-flow wp-block-post-content-is-layout-flow\"><p"
                        + " class=\"attachment\"><a href='" + u + "sunset.png'><img fetchpriority=\"high\""
                        + " decoding=\"async\" width=\"300\" height=\"200\" src=\"" + u + "sunset-300x200.png\""
                        + " class=\"attachment-medium size-medium\" alt=\"A sunset\" srcset=\"" + u
                        + "sunset-300x200.png 300w, " + u + "sunset-1024x683.png 1024w, " + u + "sunset-768x512.png"
                        + " 768w, " + u + "sunset.png 1200w\" sizes=\"(max-width: 300px) 100vw, 300px\" /></a></p>\n"
                        + "</div></main>");
        // an attachment template wins: prepend_attachment is taken off for the request
        site.row(
                "attachment",
                "<!-- wp:group {\"tagName\":\"main\"} --><main class=\"wp-block-group\"><!-- wp:post-content /-->"
                        + "</main><!-- /wp:group -->");
        assertThat(probe(site.get(path, 0, "x-probe: removed\r\n"))).isEqualTo("true");
        assertThat(main(site.get(path, 0, "").text())).isEqualTo(open + "</main>");
    }

    @Test
    void requestsShareNothing() throws Exception {
        Site site = site("qwcanvas", "qwcanvas");
        RawHttp.Answer first = site.get(SINGLE, 0, "x-probe: id\r\n");
        RawHttp.Answer second = site.get(SINGLE, 0, "x-probe: id\r\n");
        assertThat(probe(first)).isEqualTo("qw-probe-2");
        assertThat(second.text()).isEqualTo(first.text());
        // an administrator's page of an empty template, then a visitor's
        site.row("single", "");
        String admin = site.get(SINGLE, site.admin, "").text();
        assertThat(admin).contains(" logged-in ").contains("wp-empty-template-alert");
        String visitor = site.get(SINGLE, 0, "").text();
        assertThat(visitor).doesNotContain("logged-in").doesNotContain("wp-empty-template-alert");
    }

    @Test
    void headRequestsRenderNothing() throws Exception {
        Site site = site("qwcanvas", "qwcanvas");
        int before = TaglineProbe.CALLS.get();
        RawHttp.Answer head = RawHttp.send(server, site.domain, "HEAD", SINGLE, "", new byte[0]);
        assertThat(head.status()).isEqualTo(200);
        assertThat(head.body()).isEmpty();
        assertThat(TaglineProbe.CALLS.get()).isEqualTo(before);
        site.get(SINGLE, 0, "");
        assertThat(TaglineProbe.CALLS.get()).isEqualTo(before + 1);
    }

    @Test
    void brokenQuteFilesAnswerAPlainError() throws Exception {
        Path root = WORK.resolve("root");
        Files.writeString(root.resolve("qwbroken/qute/single.html"), "{#if x}open\n");
        Files.writeString(root.resolve("qwbroken/qute/page.html"), "{missing}\n");
        Files.writeString(root.resolve("qwbrokenshell/qute/document.html"), "<html {lang.nosuch()}>{body}</html>\n");
        Site site = site("qwbroken", "qwbroken");
        // a slot that does not parse, twice: each request answers 500, the first one logs the error
        errors.clear();
        for (int i = 0; i < 2; i++) {
            RawHttp.Answer broken = site.get(SINGLE, 0, "");
            assertThat(broken.status()).isEqualTo(500);
            assertThat(broken.body()).isEmpty();
        }
        assertThat(errors).singleElement().asString().contains("qwbroken").contains("qute/single.html");
        // a slot naming a value it is not given
        errors.clear();
        RawHttp.Answer missing = site.get("/about/", 0, "");
        assertThat(missing.status()).isEqualTo(500);
        assertThat(missing.body()).isEmpty();
        assertThat(errors).singleElement().asString().contains("qwbroken").contains("qute/page.html");
        // the slot that works, in the built-in shell
        assertThat(site.get("/", 0, "").text())
                .contains("<body class=\"")
                .contains("\">\n\nok\n\n" + footer("qwbroken"));
        // a shell calling a method its value does not have
        Site shell = site("qwbrokenshell", "qwbrokenshell");
        errors.clear();
        RawHttp.Answer failed = shell.get(SINGLE, 0, "");
        assertThat(failed.status()).isEqualTo(500);
        assertThat(failed.body()).isEmpty();
        assertThat(errors).singleElement().asString().contains("qwbrokenshell").contains("qute/document.html");
    }

    @Test
    void anUnreadableFileFailsOnlyWhileItCannotBeRead() throws Exception {
        Site site = site("qwdisk", "qwdisk");
        Path single = DISK.resolve("qute/single.html");
        Path aside = DISK.resolve("qute/single.html.aside");
        Files.move(single, aside);
        try {
            errors.clear();
            RawHttp.Answer gone = site.get(SINGLE, 0, "");
            assertThat(gone.status()).isEqualTo(500);
            assertThat(gone.body()).isEmpty();
            assertThat(errors).singleElement().asString().contains("qwdisk").contains("qute/single.html");
        } finally {
            Files.move(aside, single);
        }
        // the file is back: the next request reads and renders it
        RawHttp.Answer back = site.get(SINGLE, 0, "");
        assertThat(back.status()).isEqualTo(200);
        assertThat(back.text()).contains("\">\n\ndisk single\n\n" + footer("qwdisk"));
    }

    /** What the probe head item printed. */
    private static String probe(RawHttp.Answer answer) {
        String text = answer.text();
        int start = text.indexOf("<!--probe:");
        if (start < 0) {
            return "(no probe)";
        }
        int end = text.indexOf("-->", start);
        return text.substring(start + "<!--probe:".length(), end);
    }

    /** The page's first {@code main} element. */
    private static String main(String page) {
        int start = page.indexOf("<main");
        int end = page.indexOf("</main>", start);
        return start < 0 || end < 0 ? "(no main)" : page.substring(start, end + "</main>".length());
    }

    // ---- the fixture

    /**
     * A new site with WordPress's fixture: {@code /%year%/%monthnum%/%day%/%postname%/} permalinks, posts on the
     * front, {@code stylesheet} active, the site "Test" and its tagline, an administrator, the image
     * {@code sunset.png} (1200 by 800, alt text "A sunset"), the post {@code first-post} of 2026-01-05 holding a
     * paragraph and that image, and the page {@code about} of 2026-01-04.
     */
    private Site site(String stylesheet, String template) throws Exception {
        String domain = "page-" + UUID.randomUUID().toString().substring(0, 8) + ".test";
        SiteId id =
                system.call(() -> sites.create(NewSite.of(domain, "/", "Test")).id());
        Site site = new Site(id, domain, stylesheet);
        site.option("permalink_structure", TextNode.valueOf("/%year%/%monthnum%/%day%/%postname%/"));
        site.option("show_on_front", TextNode.valueOf("posts"));
        site.option("blogname", TextNode.valueOf("Test"));
        site.option("blogdescription", TextNode.valueOf("Just another test site"));
        site.option("stylesheet", TextNode.valueOf(stylesheet));
        site.option("template", TextNode.valueOf(template));
        ThemeApp.settleSeeding(site.id);
        site.admin = site.member("administrator");
        MediaSnapshot image = site.upload();
        site.image = image.post().id().value();
        site.imageSlug = image.post().slug();
        site.uploads = image.url().substring(0, image.url().lastIndexOf('/') + 1);
        String large = image.sizeUrls().get("large");
        site.first = site.post(
                "post",
                "first-post",
                "First post",
                "2026-01-05T09:00:00Z",
                "<!-- wp:paragraph -->\n<p>Hello \"quoted\" world -- it's here...</p>\n<!-- /wp:paragraph -->\n\n"
                        + "<!-- wp:image {\"id\":" + site.image + ",\"sizeSlug\":\"large\"} -->\n<figure"
                        + " class=\"wp-block-image size-large\"><img src=\"" + large + "\" alt=\"A sunset\""
                        + " class=\"wp-image-" + site.image + "\"/></figure>\n<!-- /wp:image -->");
        site.about = site.post(
                "page",
                "about",
                "About",
                "2026-01-04T09:00:00Z",
                "<!-- wp:paragraph -->\n<p>About us.</p>\n<!-- /wp:paragraph -->");
        return site;
    }

    /** One test site. */
    final class Site {

        final SiteId id;
        final String domain;
        final String home;
        final String stylesheet;
        long admin;
        long image;
        String imageSlug;
        String uploads;
        PostId first;
        PostId about;

        Site(SiteId id, String domain, String stylesheet) {
            this.id = id;
            this.domain = domain;
            this.home = "http://" + domain;
            this.stylesheet = stylesheet;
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

        /** The page at {@code path} for a visitor, after the one redirect it may answer with. */
        RawHttp.Answer follow(String path) throws Exception {
            RawHttp.Answer answer = get(path, 0, "");
            String location = answer.header("location");
            if (answer.status() / 100 != 3 || location == null) {
                return answer;
            }
            return get(location.substring(home.length()), 0, "");
        }

        void option(String name, JsonNode value) {
            scope.run(id, () -> options.set(id, name, value, true));
        }

        /** Stores {@code value} as the option's text as it is, past the save filters. */
        void rawOption(String name, String value) {
            Jdbc.update(dataSource, "delete from qw_option where site_id = ? and name = ?", id.value(), name);
            Jdbc.update(
                    dataSource,
                    "insert into qw_option (site_id, name, value, autoload) values (?, ?, " + json() + ", ?)",
                    id.value(),
                    name,
                    TextNode.valueOf(value).toString(),
                    true);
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

        /** An attachment row of {@code mime} with its media row, written past the services. */
        PostId attachment(String slug, String mime) {
            String guid = "guid-" + UUID.randomUUID();
            Jdbc.update(
                    dataSource,
                    "insert into qw_post (site_id, type, status, slug, title, content, excerpt, author_id,"
                            + " published_at, created_at, modified_at, comment_status, ping_status, guid) values"
                            + " (?, 'attachment', 'inherit', ?, ?, '', '', ?, " + instant() + ", " + instant() + ", "
                            + instant() + ", 'open', 'open', ?)",
                    id.value(),
                    slug,
                    slug,
                    admin,
                    instantText("2026-01-07T09:00:00Z"),
                    instantText("2026-01-07T09:00:00Z"),
                    instantText("2026-01-07T09:00:00Z"),
                    guid);
            PostId post = PostId.of(firstId("select id from qw_post where guid = ?", guid));
            Jdbc.update(
                    dataSource,
                    "insert into qw_media (post_id, site_id, storage_key, mime_type, file_size, width, height, sizes,"
                            + " image_meta, extra, alt_text, processing, stored_bytes, version) values (?, ?, ?, ?,"
                            + " 1000, null, null, " + json() + ", null, " + json() + ", '', 'done', 1000, 0)",
                    post.value(),
                    id.value(),
                    "2026/01/" + slug + ".x",
                    mime,
                    "{}",
                    "{}");
            return post;
        }

        /** A published {@code wp_template} row of {@code slug} under the active stylesheet's {@code wp_theme} term. */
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
            List<List<Object>> known = Jdbc.rows(
                    dataSource,
                    "select id from qw_term where site_id = ? and taxonomy = 'wp_theme' and slug = ?",
                    id.value(),
                    stylesheet);
            long term = known.isEmpty()
                    ? term("wp_theme", stylesheet, stylesheet)
                    : ((Number) known.get(0).get(0)).longValue();
            Jdbc.update(
                    dataSource,
                    "insert into qw_term_assignment (site_id, post_id, term_id) values (?, ?, ?)",
                    id.value(),
                    post.value(),
                    term);
            return post;
        }

        /** Replaces the post's meta object with {@code json}, past the services. */
        void meta(PostId post, String json) {
            Jdbc.update(dataSource, "update qw_post set meta = " + json() + " where id = ?", json, post.value());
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
