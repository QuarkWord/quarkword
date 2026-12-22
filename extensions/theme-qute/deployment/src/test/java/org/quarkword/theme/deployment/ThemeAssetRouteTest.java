package org.quarkword.theme.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import io.quarkus.test.QuarkusExtensionTest;
import io.quarkus.test.common.http.TestHTTPResource;
import io.vertx.ext.web.Router;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Inject;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import java.util.stream.Stream;
import org.jboss.shrinkwrap.api.asset.StringAsset;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.multisite.NewSite;
import org.quarkword.multisite.Sites;
import org.quarkword.security.SystemIdentity;

/**
 * The installed themes' files are served under {@code /wp-content/themes/}, as a web server serves WordPress's themes
 * folder, and nothing else is: a packaged theme, the theme directory of the test resources and a theme directory made
 * for this test, whose files are changed after the build. Leading path segments are not checked to be a site. Every
 * refused request is a 404 with an empty body, and none is logged at INFO or above.
 */
class ThemeAssetRouteTest {

    static final Path WORK = Path.of("target/theme-asset-route").toAbsolutePath();
    static final Path ROOT = WORK.resolve("root");
    static final Path DISK = ROOT.resolve("qwa-disk");
    static final String HOST = "theme-files-" + UUID.randomUUID().toString().substring(0, 8) + ".test";
    static final String THEMES = "META-INF/quarkword/themes/";
    static final String JARRED = "src/test/resources/jar-themes/qwa-jarred/";

    /** The test's own theme directory, made before the application is built (once per run of the test class). */
    static final String PREPARED = prepare();

    @RegisterExtension
    static final QuarkusExtensionTest app = ThemeApp.with(
                    jar -> {
                        for (String file : new String[] {"style.css", "templates/index.html", "assets/jarred.css"}) {
                            jar.addAsResource(Path.of(JARRED + file).toFile(), THEMES + "qwa-jarred/" + file);
                        }
                        jar.addAsResource(new StringAsset("<p>qute</p>\n"), THEMES + "qwa-jarred/qute/index.html")
                                .addAsResource(new StringAsset("<?php\n"), THEMES + "qwa-jarred/index.php")
                                .addAsResource(new StringAsset("<?php\n"), THEMES + "qwa-jarred/x.PHP")
                                .addAsResource(new StringAsset("SECRET=1\n"), THEMES + "qwa-jarred/assets/.env")
                                .addAsResource(new StringAsset("cut{}\n"), THEMES + "qwa-jarred/assets/cut.css");
                    },
                    ThemeAssetRouteTest.class,
                    RawHttp.class,
                    Bounded.class,
                    PassedOn.class)
            .overrideConfigKey("quarkword.theme.directories", ThemeApp.root("valid") + "," + ROOT)
            .overrideConfigKey("quarkword.theme.default", "qwa-classic")
            .overrideConfigKey("quarkword.theme.asset-cache-control", "public, max-age=60")
            // long request lines reach the route, which must refuse them itself
            .overrideConfigKey("quarkus.http.limits.max-initial-line-length", "200000");

    @TestHTTPResource("/")
    URL server;

    @Inject
    Sites sites;

    @Inject
    SystemIdentity system;

    final List<String> logged = new CopyOnWriteArrayList<>();

    final Handler recorder = new Handler() {
        @Override
        public void publish(LogRecord record) {
            String name = record.getLoggerName() == null ? "" : record.getLoggerName();
            if (record.getLevel().intValue() >= Level.INFO.intValue()
                    && (name.startsWith("org.quarkword")
                            || name.startsWith("io.quarkus.vertx")
                            || name.startsWith("io.vertx")
                            || name.startsWith("io.netty"))) {
                logged.add(name + ": " + record.getMessage());
            }
        }

        @Override
        public void flush() {}

        @Override
        public void close() {}
    };

    @BeforeEach
    void listen() {
        logged.clear();
        Logger.getLogger("").addHandler(recorder);
    }

    @AfterEach
    void stop() {
        Logger.getLogger("").removeHandler(recorder);
    }

    /** A route after every other one: what it answers was passed on by the theme file route. */
    @ApplicationScoped
    public static class PassedOn {

        void register(@Observes Router router) {
            router.route()
                    .order(20_000)
                    .handler(context -> context.response()
                            .putHeader("X-Passed-On", "yes")
                            .setStatusCode(200)
                            .end("passed on"));
        }
    }

    @Test
    void servesIndexedFiles() throws Exception {
        RawHttp.Answer get = get("/wp-content/themes/qwa-block/assets/a.css");
        assertThat(get.status()).isEqualTo(200);
        assertThat(get.text()).isEqualTo("body{}\n");
        assertThat(get.header("Content-Type")).isEqualTo("text/css");
        assertThat(get.header("Content-Length")).isEqualTo("7");
        assertThat(get.header("X-Content-Type-Options")).isEqualTo("nosniff");
        assertThat(get.header("Cache-Control")).isEqualTo("public, max-age=60");
        assertThat(get.header("X-Passed-On")).isNull();
        assertThat(get.headers().keySet()).doesNotContain("etag", "last-modified", "accept-ranges", "content-range");

        RawHttp.Answer versioned = get("/wp-content/themes/qwa-block/assets/a.css?ver=1.0");
        assertThat(versioned.status()).isEqualTo(200);
        assertThat(versioned.text()).isEqualTo("body{}\n");
        assertThat(get("/wp-content/themes/qwa-block/assets/a.css?x=/../../style.css")
                        .text())
                .isEqualTo("body{}\n");

        RawHttp.Answer head = RawHttp.send(server, HOST, "HEAD", "/wp-content/themes/qwa-block/assets/a.css");
        assertThat(head.status()).isEqualTo(200);
        assertThat(head.body()).isEmpty();
        assertThat(head.header("Content-Type")).isEqualTo("text/css");
        assertThat(head.header("Content-Length")).isEqualTo("7");
        assertThat(head.header("X-Content-Type-Options")).isEqualTo("nosniff");
        assertThat(head.header("Cache-Control")).isEqualTo("public, max-age=60");

        // a HEAD with a body: the body is not read, the answer has none
        RawHttp.Answer headWithBody = RawHttp.send(
                server,
                HOST,
                "HEAD",
                "/wp-content/themes/qwa-block/assets/a.css",
                "Content-Length: 5\r\n",
                "hello".getBytes(StandardCharsets.US_ASCII));
        assertThat(headWithBody.status()).isEqualTo(200);
        assertThat(headWithBody.body()).isEmpty();

        // no byte ranges and no conditional requests: the whole file every time, and no entity tag is sent
        for (String header : new String[] {
            "Range: bytes=0-1\r\n",
            "Range: bytes=-3\r\n",
            "If-None-Match: *\r\n",
            "If-Modified-Since: Thu, 01 Jan 2099 00:00:00 GMT\r\n"
        }) {
            RawHttp.Answer answer =
                    RawHttp.send(server, HOST, "GET", "/wp-content/themes/qwa-block/assets/a.css", header, new byte[0]);
            assertThat(answer.status()).as(header).isEqualTo(200);
            assertThat(answer.text()).as(header).isEqualTo("body{}\n");
            assertThat(answer.headers().keySet()).as(header).doesNotContain("etag", "content-range");
        }

        // leading segments are not checked to be a site: a network's site and any other prefix serve the same file
        system.call(() -> sites.create(NewSite.of(HOST, "/site2/", "Site two")).id());
        for (String path : new String[] {
            "/site2/wp-content/themes/qwa-block/assets/a.css",
            "/notasite/wp-content/themes/qwa-block/assets/a.css",
            "/a/b/c/d/wp-content/themes/qwa-block/assets/a.css"
        }) {
            RawHttp.Answer answer = get(path);
            assertThat(answer.status()).as(path).isEqualTo(200);
            assertThat(answer.text()).as(path).isEqualTo("body{}\n");
            assertThat(answer.header("Cache-Control")).as(path).isEqualTo("public, max-age=60");
        }

        // a theme in a group, a non-ASCII theme name (escaped or as raw UTF-8 bytes), a packaged theme
        RawHttp.Answer nested = get("/wp-content/themes/qwa-group/qwa-nested/style.css");
        assertThat(nested.status()).isEqualTo(200);
        assertThat(nested.text()).isEqualTo("/*\nTheme Name: QWA Nested\nVersion: 1.1\n*/\n");
        assertThat(nested.header("Content-Length")).isEqualTo("42");
        for (String path : new String[] {
            "/wp-content/themes/qwa-%C3%A9/style.css",
            "/wp-content/themes/qwa-%c3%a9/style.css",
            "/wp-content/themes/qwa-\u00C3\u00A9/style.css"
        }) {
            RawHttp.Answer accent = get(path);
            assertThat(accent.status()).as(path).isEqualTo(200);
            assertThat(accent.text()).as(path).isEqualTo("/*\nTheme Name: QWA Accent\n*/\n");
        }
        RawHttp.Answer jarred = get("/wp-content/themes/qwa-jarred/assets/jarred.css");
        assertThat(jarred.status()).isEqualTo(200);
        assertThat(jarred.text()).isEqualTo("body{color:#123}\n");
        assertThat(jarred.header("Content-Type")).isEqualTo("text/css");
        assertThat(jarred.header("Content-Length")).isEqualTo("17");
        assertThat(jarred.header("Cache-Control")).isEqualTo("public, max-age=60");
        RawHttp.Answer jarredHead = RawHttp.send(server, HOST, "HEAD", "/wp-content/themes/qwa-jarred/style.css");
        assertThat(jarredHead.status()).isEqualTo(200);
        assertThat(jarredHead.header("Content-Length")).isEqualTo("66");
        assertThat(jarredHead.body()).isEmpty();

        // a file of a theme directory is read from disk at each request; a link inside the theme is followed; a
        // CVS folder is served as a web server serves it
        RawHttp.Answer screenshot = get("/wp-content/themes/qwa-block/screenshot.png");
        assertThat(screenshot.header("Content-Type")).isEqualTo("image/png");
        assertThat(screenshot.body())
                .isEqualTo(Files.readAllBytes(Path.of(ThemeApp.root("valid"), "qwa-block/screenshot.png")));
        assertThat(get("/wp-content/themes/qwa-disk/assets/inside.css").text()).isEqualTo("a{}\n");
        assertThat(get("/wp-content/themes/qwa-disk/CVS/Root").text()).isEqualTo("cvs\n");
        Files.writeString(DISK.resolve("assets/grow.css"), "grown{color:red}\n");
        RawHttp.Answer grown = get("/wp-content/themes/qwa-disk/assets/grow.css");
        assertThat(grown.text()).isEqualTo("grown{color:red}\n");
        assertThat(grown.header("Content-Length")).isEqualTo("17");

        // a file larger than one chunk is streamed whole
        RawHttp.Answer big = get("/wp-content/themes/qwa-disk/assets/big.bin");
        assertThat(big.status()).isEqualTo(200);
        assertThat(big.header("Content-Type")).isEqualTo("application/octet-stream");
        assertThat(big.header("Content-Length")).isEqualTo("3145731");
        assertThat(big.body()).isEqualTo(bigBytes());
        assertThat(logged).isEmpty();
    }

    @Test
    void sendsTheContentTypeOfEachExtension() throws IOException {
        Map<String, String> types = new LinkedHashMap<>();
        types.put("x.css", "text/css");
        types.put("x.js", "text/javascript");
        types.put("x.json", "application/json");
        types.put("x.html", "text/html");
        types.put("x.txt", "text/plain");
        types.put("x.svg", "image/svg+xml");
        types.put("x.png", "image/png");
        types.put("x.gif", "image/gif");
        types.put("x.jpg", "image/jpeg");
        types.put("x.jpeg", "image/jpeg");
        types.put("x.webp", "image/webp");
        types.put("x.avif", "image/avif");
        types.put("x.ico", "image/vnd.microsoft.icon");
        types.put("x.woff2", "font/woff2");
        types.put("x.woff", "font/woff");
        types.put("x.ttf", "font/ttf");
        types.put("x.otf", "font/otf");
        types.put("X.CSS", "text/css");
        types.put("x.Woff2", "font/woff2");
        types.put("x.map", "application/octet-stream");
        types.put("x.htm", "application/octet-stream");
        types.put("x.phtml", "application/octet-stream");
        types.put("x.", "application/octet-stream");
        types.put("noext", "application/octet-stream");
        types.put("dot.d/noext", "application/octet-stream");
        types.forEach((file, type) -> {
            try {
                RawHttp.Answer answer = get("/wp-content/themes/qwa-disk/types/" + file);
                assertThat(answer.status()).as(file).isEqualTo(200);
                assertThat(answer.header("Content-Type")).as(file).isEqualTo(type);
                assertThat(answer.header("X-Content-Type-Options")).as(file).isEqualTo("nosniff");
                assertThat(answer.text()).as(file).isEqualTo(file + "\n");
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        });
    }

    @Test
    void refusesEverythingButIndexedFiles() throws Exception {
        // changes made to the theme directory after the build
        Files.writeString(DISK.resolve("assets/late.css"), "late{}\n");
        Files.delete(DISK.resolve("assets/gone.css"));
        Files.delete(DISK.resolve("assets/swap.css"));
        Files.createSymbolicLink(DISK.resolve("assets/swap.css"), WORK.resolve("secret.txt"));
        Files.delete(DISK.resolve("assets/sub/s.css"));
        Files.delete(DISK.resolve("assets/sub"));
        Files.createSymbolicLink(DISK.resolve("assets/sub"), WORK.resolve("outdir"));
        Files.delete(DISK.resolve("assets/dir.css"));
        Files.createDirectory(DISK.resolve("assets/dir.css"));
        Files.delete(DISK.resolve("assets/fifo.css"));
        Process fifo =
                new ProcessBuilder("mkfifo", DISK.resolve("assets/fifo.css").toString()).start();
        assertThat(fifo.waitFor()).isZero();

        List<String> paths = new ArrayList<>();
        for (String theme : new String[] {"qwa-block", "qwa-jarred", "qwa-disk"}) {
            String base = "/wp-content/themes/" + theme;
            paths.addAll(List.of(
                    base + "/../qwa-block/assets/a.css",
                    base + "/assets/../style.css",
                    base + "/%2e%2e/qwa-block/assets/a.css",
                    base + "/%2E%2e/qwa-block/assets/a.css",
                    base + "/assets/%2E%2e/style.css",
                    base + "/%252e%252e/qwa-block/assets/a.css",
                    base + "/%c0%ae%c0%ae/qwa-block/assets/a.css",
                    base + "/assets%2fa.css",
                    base + "/assets%2Fjarred.css",
                    base + "/assets%5ca.css",
                    base + "/assets%5cjarred.css",
                    base + "/style.css%00",
                    base + "/style.css%00.png",
                    base + "/./style.css",
                    base + "//style.css",
                    base + "/assets/./a.css",
                    base + "/assets//a.css",
                    base + "/.git/config",
                    base + "/assets/.env",
                    base + "/assets/%2eenv",
                    base + "/assets/..;/style.css",
                    base + "/style.css.",
                    base + "/style.css%20",
                    base + "/style.css/",
                    base + "/STYLE.CSS",
                    base + "/assets",
                    base + "/assets/",
                    base + "/templates",
                    base,
                    base + "/",
                    base + "/index.php",
                    base + "/index.PHP",
                    base + "/index.Php",
                    base + "/x.PHP",
                    base + "/qute/index.html",
                    base + "/qute/",
                    base + "/" + "a/".repeat(1019) + "x.css",
                    base + "/" + "a/".repeat(10_000) + "x",
                    base + "/" + "a".repeat(65_536),
                    base + "/%ff.css",
                    base + "/%e9.css"));
        }
        paths.addAll(List.of(
                "/wp-content/themes/",
                "/wp-content/themes//qwa-block/assets/a.css",
                "/wp-content/themes/QWA-Block/assets/a.css",
                "/wp-content/themes/qwa-gone/style.css",
                "/wp-content/themes/qwa-group/style.css",
                "/wp-content/themes/qwa-group/qwa-nested",
                "/wp-content/themes/qwa-group/QWA-NESTED/style.css",
                "/wp-content/themes/qwa-group%2fqwa-nested/style.css",
                "/wp-content/themes/qwa-nested/style.css",
                "/wp-content/themes/qwa-classic/index.php",
                "/wp-content/themes/qwa-disk/index.php",
                "/wp-content/themes/qwa-disk/index.PHP",
                "/wp-content/themes/qwa-disk/x.Php",
                "/wp-content/themes/qwa-disk/assets/back%5cslash.css",
                "/wp-content/themes/qwa-disk/assets/late.css",
                "/wp-content/themes/qwa-disk/assets/gone.css",
                "/wp-content/themes/qwa-disk/assets/swap.css",
                "/wp-content/themes/qwa-disk/assets/sub/s.css",
                "/wp-content/themes/qwa-disk/assets/dir.css",
                "/wp-content/themes/qwa-disk/assets/fifo.css",
                "/wp-content/themes/qwa-disk/assets/.env",
                "/wp-content/themes/.hidden/style.css",
                "/wp-content/themes/../themes/qwa-block/assets/a.css",
                "/x/wp-content/themes/%2e%2e/qwa-block/assets/a.css",
                "/wp-content/themes/qwa-block/" + "x".repeat(2_048 - "/wp-content/themes/qwa-block/".length())));

        Map<String, Integer> other = new LinkedHashMap<>();
        for (String path : paths) {
            String label = path.length() > 120 ? path.substring(0, 120) + "... (" + path.length() + ")" : path;
            for (String method : new String[] {"GET", "HEAD"}) {
                RawHttp.Answer answer = Bounded.bounded(label, path.length(), () -> {
                    try {
                        return RawHttp.send(server, HOST, method, path);
                    } catch (IOException e) {
                        throw new UncheckedIOException(e);
                    }
                });
                if (answer.status() != 404) {
                    other.put(method + " " + label, answer.status());
                    continue;
                }
                assertThat(answer.body()).as("%s %s", method, label).isEmpty();
                assertThat(answer.header("X-Passed-On"))
                        .as("%s %s", method, label)
                        .isNull();
                assertThat(answer.header("Cache-Control"))
                        .as("%s %s", method, label)
                        .isNull();
            }
        }
        assertThat(other).as("answers other than 404").isEmpty();

        // a malformed escape or a raw backslash is refused by the HTTP server before any route
        for (String theme : new String[] {"qwa-block", "qwa-jarred", "qwa-disk"}) {
            for (String file : new String[] {"assets\\a.css", "%zz.css", "%", "%2"}) {
                String path = "/wp-content/themes/" + theme + "/" + file;
                RawHttp.Answer answer = RawHttp.send(server, HOST, "GET", path);
                assertThat(answer.status()).as(path).isIn(400, 404);
                assertThat(answer.text()).as(path).doesNotContain("body", "secret", "<?php");
                assertThat(answer.header("X-Passed-On")).as(path).isNull();
            }
        }
        assertThat(logged).as("log records at INFO or above").isEmpty();

        // the files the changes left in place are still served
        assertThat(get("/wp-content/themes/qwa-disk/assets/a.css").text()).isEqualTo("a{}\n");
    }

    @Test
    void aFileShorterThanItsLengthIsA404WithoutTheFilesHeaders() throws Exception {
        // a packaged file is sent with the length the build indexed; the test application's files are on disk, so
        // emptying one after the build makes its first read fail before any byte is sent
        URL resource = Thread.currentThread().getContextClassLoader().getResource(THEMES + "qwa-jarred/assets/cut.css");
        assertThat(resource).isNotNull();
        assertThat(resource.getProtocol()).isEqualTo("file");
        Files.write(Path.of(resource.toURI()), new byte[0]);

        RawHttp.Answer answer = get("/wp-content/themes/qwa-jarred/assets/cut.css");
        assertThat(answer.status()).isEqualTo(404);
        assertThat(answer.body()).isEmpty();
        assertThat(answer.headers()).doesNotContainKeys("cache-control", "content-type", "x-passed-on");
        assertThat(logged).isEmpty();
    }

    @Test
    void otherPathsPassThrough() throws IOException {
        // the uploads path is the media module's
        for (String path : new String[] {
            "/wp-content/themesx/a",
            "/wp-content/themes",
            "/wp-content/theme/qwa-block/assets/a.css",
            "/WP-CONTENT/themes/qwa-block/assets/a.css",
            "/wp-content/Themes/qwa-block/assets/a.css",
            "/a/b/c/d/e/wp-content/themes/qwa-block/assets/a.css",
            "/"
        }) {
            RawHttp.Answer answer = get(path);
            assertThat(answer.header("X-Passed-On")).as(path).isEqualTo("yes");
            assertThat(answer.text()).as(path).isEqualTo("passed on");
        }
        RawHttp.Answer post = RawHttp.send(
                server,
                HOST,
                "POST",
                "/wp-content/themes/qwa-block/assets/a.css",
                "Content-Length: 4\r\n",
                "evil".getBytes(StandardCharsets.US_ASCII));
        assertThat(post.header("X-Passed-On")).isEqualTo("yes");
        assertThat(post.text()).isEqualTo("passed on");
        assertThat(Files.readString(Path.of(ThemeApp.root("valid"), "qwa-block/assets/a.css")))
                .isEqualTo("body{}\n");
    }

    private RawHttp.Answer get(String path) throws IOException {
        return RawHttp.send(server, HOST, "GET", path);
    }

    /** 3 MiB and 3 bytes, every byte value: more than one chunk, and not a whole number of chunks. */
    static byte[] bigBytes() {
        byte[] bytes = new byte[3 * 1024 * 1024 + 3];
        for (int i = 0; i < bytes.length; i++) {
            bytes[i] = (byte) (i * 31 + i / 256);
        }
        return bytes;
    }

    /**
     * Makes the test's theme directory {@code qwa-disk} and the files outside it, once per run: the test class is
     * loaded again inside the application, after the build has indexed them.
     */
    static String prepare() {
        String key = "theme-asset-route.prepared";
        if (System.getProperty(key) != null) {
            return System.getProperty(key);
        }
        try {
            if (Files.exists(WORK)) {
                try (Stream<Path> all = Files.walk(WORK)) {
                    for (Path path : all.sorted(Comparator.reverseOrder()).toList()) {
                        Files.delete(path);
                    }
                }
            }
            write("style.css", "/*\nTheme Name: QWA Disk\n*/\n");
            write("index.php", "<?php\n");
            write("index.PHP", "<?php\n");
            write("x.Php", "<?php\n");
            write("qute/index.html", "<p>qute</p>\n");
            write("CVS/Root", "cvs\n");
            write("assets/a.css", "a{}\n");
            Files.createSymbolicLink(DISK.resolve("assets/inside.css"), Path.of("a.css"));
            for (String name : new String[] {"gone.css", "swap.css", "dir.css", "fifo.css", "sub/s.css"}) {
                write("assets/" + name, "x{}\n");
            }
            write("assets/grow.css", "g{}\n");
            write("assets/back\\slash.css", "back{}\n");
            write("assets/.env", "SECRET=1\n");
            Files.write(DISK.resolve("assets/big.bin"), bigBytes());
            for (String file : new String[] {
                "x.css", "x.js", "x.json", "x.html", "x.txt", "x.svg", "x.png", "x.gif", "x.jpg", "x.jpeg",
                "x.webp", "x.avif", "x.ico", "x.woff2", "x.woff", "x.ttf", "x.otf", "X.CSS", "x.Woff2", "x.map",
                "x.htm", "x.phtml", "x.", "noext", "dot.d/noext"
            }) {
                write("types/" + file, file + "\n");
            }
            Files.writeString(WORK.resolve("secret.txt"), "secret\n");
            Files.createDirectories(WORK.resolve("outdir"));
            Files.writeString(WORK.resolve("outdir/s.css"), "secret\n");
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        System.setProperty(key, ROOT.toString());
        return ROOT.toString();
    }

    private static void write(String file, String text) throws IOException {
        Path path = DISK.resolve(file);
        Files.createDirectories(path.getParent());
        Files.writeString(path, text);
    }
}
