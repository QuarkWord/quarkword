package org.quarkword.theme.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import io.quarkus.runtime.StartupEvent;
import io.quarkus.test.QuarkusDevModeTest;
import io.vertx.ext.web.Router;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Inject;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.ServerSocket;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import org.jboss.shrinkwrap.api.asset.StringAsset;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.core.SiteId;
import org.quarkword.persistence.SiteScope;
import org.quarkword.posts.PostChanges;
import org.quarkword.posts.Posts;
import org.quarkword.security.SystemIdentity;
import org.quarkword.theme.runtime.RecordedTheme;
import org.quarkword.theme.runtime.RecordedThemes;

/**
 * In development mode a directory theme is indexed again when a file or a theme folder is added: a Qute file added to
 * the active theme is the next page's template, a theme folder added to the configured directory is installed after
 * the restart, and a file edited to reach past the Qute API shows the build's error. One dev-mode application, on the
 * test database.
 */
class DirectoryThemeDevReloadTest {

    /** The configured directory, made before the application starts. */
    static final Path ROOT = Path.of("target/theme-dev-reload").toAbsolutePath();

    static final int PORT = freePort();

    static final String PROPERTIES = prepare();

    @RegisterExtension
    static final QuarkusDevModeTest app = new QuarkusDevModeTest()
            .withApplicationRoot(jar -> jar.addClasses(Seed.class, Installed.class, RawHttp.class, TestDb.class)
                    .addAsResource(new StringAsset(PROPERTIES), "application.properties"));

    /** The theme {@code qwdev} on disk and the application's configuration. */
    static String prepare() {
        try {
            ThemeApp.deleteTree(ROOT);
            Path theme = ROOT.resolve("qwdev");
            Files.createDirectories(theme.resolve("qute"));
            Files.writeString(theme.resolve("style.css"), "/*\nTheme Name: QW Dev\nVersion: 1.0\n*/\n");
            Files.writeString(
                    theme.resolve("qute/index.html"),
                    "dev index{#loop}|<a href=\"{post.permalink}\">{post.title}</a>{/loop}|\n");
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return "quarkus.datasource.\"quarkword\".db-kind=" + TestDb.kind() + "\n"
                + "quarkus.datasource.devservices.enabled=false\n"
                + "quarkus.keycloak.devservices.enabled=false\n"
                + "quarkus.oidc.tenant-enabled=false\n"
                + "quarkus.http.port=" + PORT + "\n"
                + "quarkus.http.ssl-port=0\n"
                + "quarkword.media.fs.directory=" + ROOT.resolveSibling("theme-dev-reload-media-" + UUID.randomUUID())
                + "\n"
                + "quarkword.theme.directories=" + ROOT + "\n"
                + "quarkword.theme.default=qwdev\n";
    }

    private static int freePort() {
        try (ServerSocket socket = new ServerSocket(0)) {
            return socket.getLocalPort();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** A published post on the main site, written as the system on every start. */
    @ApplicationScoped
    public static class Seed {

        @Inject
        SiteScope siteScope;

        @Inject
        SystemIdentity system;

        @Inject
        Posts posts;

        void seed(@Observes StartupEvent start) throws Exception {
            PostChanges post = PostChanges.builder()
                    .type("post")
                    .status("publish")
                    .title("Dev post")
                    .content("Dev post.")
                    .build();
            siteScope.call(SiteId.of(1), () -> system.call(() -> posts.create(post)));
        }
    }

    /** The installed themes' stylesheets, at {@code /qw-dev/themes}. */
    @ApplicationScoped
    public static class Installed {

        @Inject
        RecordedThemes themes;

        void register(@Observes Router router) {
            router.get("/qw-dev/themes")
                    .order(-100)
                    .handler(context -> context.response()
                            .end(themes.all().stream()
                                    .map(RecordedTheme::stylesheet)
                                    .collect(Collectors.joining(","))));
        }
    }

    @Test
    void addedFilesAndThemesAreIndexedAgain() throws Exception {
        RawHttp.Answer index = get("/");
        assertThat(index.status()).isEqualTo(200);
        assertThat(index.text()).contains("dev index|<a href=\"");
        String single = index.text().split("<a href=\"", 2)[1].split("\"", 2)[0];
        String path = URI.create(single).getRawPath()
                + (URI.create(single).getRawQuery() == null
                        ? ""
                        : "?" + URI.create(single).getRawQuery());
        assertThat(get(path).text()).contains("dev index|");

        // a template added to the theme is the single page's template after the restart
        Thread.sleep(1500);
        Files.writeString(ROOT.resolve("qwdev/qute/single.html"), "dev single{#loop}|{post.title}{/loop}|\n");
        RawHttp.Answer withSingle = until(path, answer -> answer.text().contains("dev single|Dev post|"));
        assertThat(withSingle.status()).isEqualTo(200);
        assertThat(withSingle.text()).contains("dev single|Dev post|");

        // a theme folder added to the directory is installed after the restart
        assertThat(get("/qw-dev/themes").text()).isEqualTo("qwdev");
        Thread.sleep(1500);
        Path added = ROOT.resolve("qwdev2");
        Files.createDirectories(added.resolve("qute"));
        Files.writeString(added.resolve("style.css"), "/*\nTheme Name: QW Dev Two\nVersion: 1.0\n*/\n");
        Files.writeString(added.resolve("qute/index.html"), "dev two index\n");
        assertThat(until("/qw-dev/themes", answer -> answer.text().equals("qwdev,qwdev2"))
                        .text())
                .isEqualTo("qwdev,qwdev2");

        // the added file edited to reach past the API: the build's error, naming the file and the line
        Thread.sleep(1500);
        Files.writeString(ROOT.resolve("qwdev/qute/single.html"), "{config:x}\n");
        RawHttp.Answer error = until(path, answer -> answer.status() == 500);
        assertThat(error.status()).isEqualTo(500);
        assertThat(error.text())
                .contains(ROOT + "/qwdev/qute/single.html: line 1: the namespace config: is not available to a"
                        + " theme file, in {config:x}");
    }

    /** The main site's answer for {@code path}. */
    private static RawHttp.Answer get(String path) throws IOException {
        return RawHttp.send(URI.create("http://localhost:" + PORT + "/").toURL(), "localhost", "GET", path);
    }

    /**
     * The answer for {@code path} once {@code done} holds, asking again (also while the application restarts and
     * cannot answer) for at most two minutes.
     */
    private static RawHttp.Answer until(String path, Predicate<RawHttp.Answer> done) throws Exception {
        Instant end = Instant.now().plus(Duration.ofMinutes(2));
        RawHttp.Answer answer = null;
        while (Instant.now().isBefore(end)) {
            try {
                answer = get(path);
                if (done.test(answer)) {
                    return answer;
                }
            } catch (IOException | IllegalStateException e) {
                // the application is restarting
            }
            Thread.sleep(500);
        }
        return answer == null ? get(path) : answer;
    }
}
