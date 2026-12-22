package org.quarkword.theme.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.TextNode;
import io.quarkus.test.QuarkusExtensionTest;
import io.quarkus.test.common.http.TestHTTPResource;
import io.quarkus.vertx.http.runtime.CurrentVertxRequest;
import io.vertx.core.http.HttpServerRequest;
import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Alternative;
import jakarta.inject.Inject;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;
import org.jboss.shrinkwrap.api.asset.StringAsset;
import org.jboss.shrinkwrap.api.spec.JavaArchive;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.core.SiteId;
import org.quarkword.front.FrontAnswer;
import org.quarkword.front.FrontRenderer;
import org.quarkword.front.FrontRequest;
import org.quarkword.front.Viewer;
import org.quarkword.multisite.NewSite;
import org.quarkword.multisite.Sites;
import org.quarkword.persistence.SiteScope;
import org.quarkword.persistence.runtime.OptionWrites;
import org.quarkword.posts.LinkBuilder;
import org.quarkword.security.SystemIdentity;
import org.quarkword.theme.runtime.styles.StylePrinter;
import org.quarkword.theme.runtime.styles.ThemeStyleSource;

/**
 * The styles a theme declares, printed as WordPress 7.1.3 prints the same styles enqueued by the theme's
 * {@code functions.php}, on both databases: their links ({@code ?ver=} the declared version or the active theme's),
 * their inlining under the size budget (the stylesheet's text, its relative {@code url()} references rewritten), a
 * child theme's styles before its parent's, and WordPress's own registration of a handle a theme declares again.
 * Each expected value is what WordPress printed for the same theme files and limit, its host written as this test's
 * site's; WordPress's own stylesheets play no part (QuarkWord never inlines them).
 *
 * <p>A probe renderer answers each front-end request with the active theme's declared styles printed at the limit the
 * request names. The application holds {@code qwcanvas}, {@code qwshellq}, and this test's themes: {@code qwcanvaskid}
 * (a child of {@code qwcanvas} with a style depending on its parent's), {@code qwcanvasnov} (no {@code Version}, styles
 * with other versions and media), {@code qwcanvascore} (declaring two of WordPress's handles),
 * {@code qwcanvasdup} and {@code qwcanvasdup2} (children of {@code qwcanvas} declaring its {@code qwcanvas-style}
 * again, with and without a file to inline) and {@code qwcanvasdir}, {@code qwcanvas} as a theme directory on disk.
 */
class ThemeStylesDbTest {

    static final String JAR_THEMES = "src/test/resources/jar-themes/";
    static final String THEMES = "META-INF/quarkword/themes/";
    /** One path for the test and its application (the application loads this class again). */
    static final Path ROOT = Path.of("target", "theme-styles").toAbsolutePath();

    static final String STYLE_LINK = "<link rel='stylesheet' id='qwcanvas-style-css' href='{H}/wp-content/themes/"
            + "{T}/style.css?ver={V}' media='all' />\n";
    static final String URLS_LINK = "<link rel='stylesheet' id='qwcanvas-urls-css' href='{H}/wp-content/themes/"
            + "{T}/css/urls.css?ver={V}' media='all' />\n";
    static final String STYLE_INLINE = "<style id=\"qwcanvas-style-inline-css\">\n/*\nTheme Name: QW Canvas\n"
            + "Version: 1.0\n*/\nbody { margin: 0; }\n\n/*# sourceURL={H}/wp-content/themes/{T}/style.css */\n</style>\n";
    static final String URLS_INLINE = "<style id=\"qwcanvas-urls-inline-css\">\n"
            + ".a{background:url(/wp-content/themes/{T}/css/img/a.png)}\n"
            + ".b{background:url(\"/wp-content/themes/{T}/css/../b.png\")}\n.c{background:url(/c)}\n"
            + ".d{background:url(data:x)}\n.e{background:url(http://e/x)}\n\n"
            + "/*# sourceURL={H}/wp-content/themes/{T}/css/urls.css */\n</style>\n";

    @RegisterExtension
    static final QuarkusExtensionTest app = ThemeApp.with(
                    ThemeStylesDbTest::themes, ThemeStylesDbTest.class, RawHttp.class, ProbeRenderer.class)
            .overrideConfigKey("quarkword.theme.default", "qwshellq")
            .overrideConfigKey("quarkword.theme.directories", directoryTheme());

    @AfterAll
    static void removeDirectoryTheme() {
        ThemeApp.deleteTree(ROOT);
    }

    /** {@code qwcanvas} and {@code qwshellq} copied whole, and this test's themes. */
    static void themes(JavaArchive jar) {
        copy(jar, "qwcanvas", "qwcanvas");
        copy(jar, "qwshellq", "qwshellq");
        jar.addAsResource(
                new StringAsset(
                        "/*\nTheme Name: QW Canvas Kid\nTemplate: qwcanvas\nVersion: 2.0\n*/\nh1 { margin: 0; }\n"),
                THEMES + "qwcanvaskid/style.css");
        declare(
                jar,
                "qwcanvaskid",
                "{\"version\":1,\"styles\":[{\"handle\":\"qwcanvaskid-style\",\"src\":\"style.css\","
                        + "\"deps\":[\"qwcanvas-style\"],\"path\":true}]}");
        copy(jar, "qwcanvas", "qwcanvasnov", "quarkword-theme.json", "style.css");
        jar.addAsResource(new StringAsset("/*\nTheme Name: QW Canvas NoVer\n*/\n"), THEMES + "qwcanvasnov/style.css");
        declare(
                jar,
                "qwcanvasnov",
                "{\"version\":1,\"styles\":[{\"handle\":\"qw-v-empty\",\"src\":\"style.css\",\"ver\":\"\"},"
                        + "{\"handle\":\"qw-v-zero\",\"src\":\"style.css\",\"ver\":\"0\"},"
                        + "{\"handle\":\"qw-v-theme\",\"src\":\"style.css\"},"
                        + "{\"handle\":\"qw-v-sp\",\"src\":\"style.css\",\"ver\":\"a b+c/d?e#f%g\"},"
                        + "{\"handle\":\"qw-m-empty\",\"src\":\"style.css\",\"ver\":\"1\",\"media\":\"\"}]}");
        copy(jar, "qwcanvas", "qwcanvascore", "quarkword-theme.json");
        declare(
                jar,
                "qwcanvascore",
                "{\"version\":1,\"styles\":[{\"handle\":\"wp-block-library\",\"src\":\"style.css\",\"ver\":\"9\"},"
                        + "{\"handle\":\"classic-theme-styles\",\"src\":\"style.css\",\"ver\":\"9\",\"path\":true}]}");
        for (String dup : List.of("qwcanvasdup", "qwcanvasdup2")) {
            jar.addAsResource(
                    new StringAsset("/*\nTheme Name: QW Canvas Dup\nTemplate: qwcanvas\nVersion: 3.0\n*/\n"
                            + ".kid-own { margin: 1px; background: url(k.png); }\n"),
                    THEMES + dup + "/style.css");
        }
        declare(
                jar,
                "qwcanvasdup",
                "{\"version\":1,\"styles\":[{\"handle\":\"qwcanvas-style\",\"src\":\"style.css\",\"media\":\"screen\","
                        + "\"path\":true},{\"handle\":\"qwcanvasdup-own\",\"src\":\"style.css\","
                        + "\"deps\":[\"qwcanvas-urls\"]}]}");
        declare(
                jar,
                "qwcanvasdup2",
                "{\"version\":1,\"styles\":[{\"handle\":\"qwcanvas-style\",\"src\":\"style.css\"}]}");
    }

    /** A theme directory holding {@code qwcanvasdir}, a copy of {@code qwcanvas}, made afresh. */
    static String directoryTheme() {
        ThemeApp.deleteTree(ROOT);
        Path from = Path.of(JAR_THEMES + "qwcanvas");
        Path to = ROOT.resolve("qwcanvasdir");
        try (Stream<Path> files = Files.walk(from)) {
            for (Path file : files.filter(Files::isRegularFile).toList()) {
                Path target = to.resolve(from.relativize(file).toString());
                Files.createDirectories(target.getParent());
                Files.copy(file, target);
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return ROOT.toString();
    }

    /** The files of the packaged test theme {@code from} as the theme {@code to}, but those {@code left} out. */
    private static void copy(JavaArchive jar, String from, String to, String... left) {
        Path root = Path.of(JAR_THEMES + from);
        try (Stream<Path> files = Files.walk(root)) {
            files.filter(Files::isRegularFile).forEach(file -> {
                String name = root.relativize(file).toString();
                if (!List.of(left).contains(name)) {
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

    /**
     * Answers a front-end page with the active theme's declared styles printed: inlined at the limit of
     * {@code x-limit} (the configured one without it), then printed, each once, dependencies first. The handles
     * printed travel in {@code x-printed}.
     */
    @Alternative
    @Priority(1)
    @ApplicationScoped
    public static class ProbeRenderer implements FrontRenderer {

        @Inject
        StylePrinter printer;

        @Inject
        ThemeStyleSource theme;

        @Inject
        LinkBuilder links;

        @Inject
        CurrentVertxRequest current;

        @Override
        public FrontAnswer render(FrontRequest request, Viewer viewer, PasswordState password) {
            HttpServerRequest http = current.getCurrent().request();
            String limit = http.getHeader("x-limit");
            List<String> queue = theme.handles();
            Set<String> printed = new HashSet<>();
            String site = links.siteUrl();
            Map<String, String> inlined =
                    printer.inline(queue, site, limit == null ? printer.limit() : Integer.parseInt(limit), printed);
            String body = printer.print(queue, site, inlined, printed);
            return new FrontAnswer(
                    200,
                    Map.of(
                            "x-queue",
                            List.of(String.join(" ", queue)),
                            "x-printed",
                            List.of(String.join(" ", printed))),
                    body.getBytes(StandardCharsets.UTF_8));
        }
    }

    @TestHTTPResource("/")
    URL server;

    @Inject
    Sites sites;

    @Inject
    SiteScope scope;

    @Inject
    OptionWrites options;

    @Inject
    SystemIdentity system;

    @Inject
    StylePrinter printer;

    @Test
    void canvasStylesAtEachLimit() throws Exception {
        Site site = site("qwcanvas");
        String links = STYLE_LINK + URLS_LINK;
        assertThat(site.styles(0)).isEqualTo(site.text(links, "1.0"));
        assertThat(site.styles(60)).isEqualTo(site.text(links, "1.0"));
        assertThat(site.styles(61)).isEqualTo(site.text(STYLE_INLINE + URLS_LINK, "1.0"));
        assertThat(site.styles(202)).isEqualTo(site.text(STYLE_INLINE + URLS_LINK, "1.0"));
        assertThat(site.styles(203)).isEqualTo(site.text(STYLE_INLINE + URLS_INLINE, "1.0"));
        assertThat(site.styles(100_000)).isEqualTo(site.text(STYLE_INLINE + URLS_INLINE, "1.0"));
        // the configured limit, 40,000 by default
        assertThat(printer.limit()).isEqualTo(40_000);
        assertThat(site.styles(-1)).isEqualTo(site.text(STYLE_INLINE + URLS_INLINE, "1.0"));
    }

    @Test
    void aChildThemesStylesComeBeforeItsParents() throws Exception {
        Site site = site("qwcanvaskid");
        assertThat(site.queue()).containsExactly("qwcanvaskid-style", "qwcanvas-style", "qwcanvas-urls");
        String kidLink = "<link rel='stylesheet' id='qwcanvaskid-style-css' href='{H}/wp-content/themes/qwcanvaskid/"
                + "style.css?ver=2.0' media='all' />\n";
        String kidInline = "<style id=\"qwcanvaskid-style-inline-css\">\n/*\nTheme Name: QW Canvas Kid\nTemplate: "
                + "qwcanvas\nVersion: 2.0\n*/\nh1 { margin: 0; }\n\n/*# sourceURL={H}/wp-content/themes/qwcanvaskid/"
                + "style.css */\n</style>\n";
        // the parent's styles through the parent's directory, with the child's version
        assertThat(site.styles(0)).isEqualTo(site.text(STYLE_LINK + kidLink + URLS_LINK, "2.0"));
        assertThat(site.styles(61)).isEqualTo(site.text(STYLE_INLINE + kidLink + URLS_LINK, "2.0"));
        assertThat(site.styles(202)).isEqualTo(site.text(STYLE_INLINE + kidInline + URLS_LINK, "2.0"));
        assertThat(site.styles(100_000)).isEqualTo(site.text(STYLE_INLINE + kidInline + URLS_INLINE, "2.0"));
    }

    @Test
    void aStyleWithoutAPathIsAlwaysLinked() throws Exception {
        Site site = site("qwshellq");
        String link = "<link rel='stylesheet' id='qwshellq-style-css' href='{H}/wp-content/themes/qwshellq/style.css"
                + "?ver=1.0' media='all' />\n";
        assertThat(site.styles(0)).isEqualTo(site.text(link, "1.0"));
        assertThat(site.styles(100_000)).isEqualTo(site.text(link, "1.0"));
    }

    @Test
    void versionsAndMedia() throws Exception {
        Site site = site("qwcanvasnov");
        String file = "{H}/wp-content/themes/qwcanvasnov/style.css";
        // an empty or zero version, and a theme without one, give WordPress's version
        assertThat(site.styles(0))
                .isEqualTo(site.text(
                        "<link rel='stylesheet' id='qw-v-empty-css' href='" + file + "?ver=7.1.3' media='all' />\n"
                                + "<link rel='stylesheet' id='qw-v-zero-css' href='" + file
                                + "?ver=7.1.3' media='all' />\n"
                                + "<link rel='stylesheet' id='qw-v-theme-css' href='" + file
                                + "?ver=7.1.3' media='all' />\n"
                                + "<link rel='stylesheet' id='qw-v-sp-css' href='" + file
                                + "?ver=a%20b%2Bc%2Fd%3Fe%23f%25g' media='all' />\n"
                                + "<link rel='stylesheet' id='qw-m-empty-css' href='" + file + "?ver=1' media='' />\n",
                        ""));
    }

    @Test
    void wordPressKeepsItsOwnHandles() throws Exception {
        Site site = site("qwcanvascore");
        assertThat(site.styles(100_000))
                .isEqualTo(site.text(
                        "<link rel='stylesheet' id='wp-block-library-css' href='{H}/wp-includes/css/dist/block-library/"
                                + "common.min.css?ver=7.1.3' media='all' />\n"
                                + "<link rel='stylesheet' id='classic-theme-styles-css' href='{H}/wp-includes/css/"
                                + "classic-themes.min.css?ver=7.1.3' media='all' />\n",
                        ""));
    }

    @Test
    void aHandleDeclaredAgainKeepsTheFirstRegistrationAndTheLastFile() throws Exception {
        // the child's address, version, media and queue place; the parent's file inlined under the child's address
        Site dup = site("qwcanvasdup");
        String own = "<link rel='stylesheet' id='qwcanvasdup-own-css' href='{H}/wp-content/themes/qwcanvasdup/"
                + "style.css?ver=3.0' media='all' />\n";
        assertThat(dup.queue()).containsExactly("qwcanvas-style", "qwcanvasdup-own", "qwcanvas-urls");
        assertThat(dup.styles(0))
                .isEqualTo(dup.text(
                        "<link rel='stylesheet' id='qwcanvas-style-css' href='{H}/wp-content/themes/qwcanvasdup/"
                                + "style.css?ver=3.0' media='screen' />\n" + URLS_LINK + own,
                        "3.0"));
        String inlined = STYLE_INLINE.replace("{T}/style.css", "qwcanvasdup/style.css");
        assertThat(dup.styles(100_000)).isEqualTo(dup.text(inlined + URLS_INLINE + own, "3.0"));
        // the child declares no file: the parent's file is still the one inlined
        Site dup2 = site("qwcanvasdup2");
        assertThat(dup2.styles(0))
                .isEqualTo(dup2.text(
                        "<link rel='stylesheet' id='qwcanvas-style-css' href='{H}/wp-content/themes/qwcanvasdup2/"
                                + "style.css?ver=3.0' media='all' />\n" + URLS_LINK,
                        "3.0"));
        assertThat(dup2.styles(100_000))
                .isEqualTo(dup2.text(
                        STYLE_INLINE.replace("{T}/style.css", "qwcanvasdup2/style.css") + URLS_INLINE, "3.0"));
    }

    @Test
    void aFileThatCanNoLongerBeReadIsLinked() throws Exception {
        Site site = site("qwcanvasdir");
        assertThat(site.styles(100_000)).isEqualTo(site.text(STYLE_INLINE + URLS_INLINE, "1.0"));
        // a file that grew since the build is linked: the budget counted its old size
        Files.writeString(ROOT.resolve("qwcanvasdir/style.css"), "a{}\n", StandardOpenOption.APPEND);
        assertThat(site.styles(100_000)).isEqualTo(site.text(STYLE_LINK + URLS_INLINE, "1.0"));
        Files.delete(ROOT.resolve("qwcanvasdir/css/urls.css"));
        assertThat(site.styles(100_000)).isEqualTo(site.text(STYLE_LINK + URLS_LINK, "1.0"));
        assertThat(site.printed()).containsExactlyInAnyOrder("qwcanvas-style", "qwcanvas-urls");
    }

    @Test
    void eachSiteItsOwnThemesStyles() throws Exception {
        Site canvas = site("qwcanvas");
        Site shell = site("qwshellq");
        for (int i = 0; i < 20; i++) {
            assertThat(canvas.styles(100_000)).isEqualTo(canvas.text(STYLE_INLINE + URLS_INLINE, "1.0"));
            assertThat(shell.styles(100_000))
                    .isEqualTo(shell.text(
                            "<link rel='stylesheet' id='qwshellq-style-css' href='{H}/wp-content/themes/qwshellq/"
                                    + "style.css?ver=1.0' media='all' />\n",
                            "1.0"));
        }
    }

    private Site site(String stylesheet) throws Exception {
        String domain = "styles-" + UUID.randomUUID().toString().substring(0, 8) + ".test";
        SiteId id =
                system.call(() -> sites.create(NewSite.of(domain, "/", "Test")).id());
        Site site = new Site(id, domain, stylesheet);
        site.option("stylesheet", TextNode.valueOf(stylesheet));
        site.option(
                "template",
                TextNode.valueOf(
                        stylesheet.startsWith("qwcanvaskid") || stylesheet.startsWith("qwcanvasdup")
                                ? "qwcanvas"
                                : stylesheet));
        return site;
    }

    /** One test site on {@code stylesheet}. */
    final class Site {

        final SiteId id;
        final String domain;
        final String stylesheet;
        RawHttp.Answer last;

        Site(SiteId id, String domain, String stylesheet) {
            this.id = id;
            this.domain = domain;
            this.stylesheet = stylesheet;
        }

        /** The printed styles of the home page at {@code limit} (the configured limit when negative). */
        String styles(int limit) throws IOException {
            String header = limit < 0 ? "" : "x-limit: " + limit + "\r\n";
            last = RawHttp.send(server, domain, "GET", "/", header, new byte[0]);
            assertThat(last.status()).isEqualTo(200);
            return last.text();
        }

        List<String> queue() throws IOException {
            styles(0);
            return Arrays.asList(last.header("x-queue").split(" "));
        }

        List<String> printed() {
            return Arrays.asList(last.header("x-printed").split(" "));
        }

        /** {@code text} with this site's host, the parent theme's name and the version {@code ver}. */
        String text(String text, String ver) {
            String parent =
                    stylesheet.equals("qwcanvaskid") || stylesheet.startsWith("qwcanvasdup") ? "qwcanvas" : stylesheet;
            return text.replace("{H}", "http://" + domain)
                    .replace("{T}", parent)
                    .replace("{V}", ver);
        }

        void option(String name, JsonNode value) {
            scope.run(id, () -> options.set(id, name, value, true));
        }
    }
}
