package org.quarkword.theme.deployment;

import io.quarkus.test.QuarkusExtensionTest;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.Stream;
import org.jboss.shrinkwrap.api.spec.JavaArchive;

/**
 * Test applications with the theme module on QuarkWord's datasource; Dev Services starts the database. The test class
 * path also holds the multisite and blocks-render modules (and so posts and security, without Keycloak: requests are
 * anonymous) and the media module, storing uploads in a folder of its own under {@code target/} that is deleted when
 * the application stops. Themes come from directories of {@code src/test/resources/roots} ({@link #root}) or are
 * added to the application per test.
 */
public final class ThemeApp {

    private ThemeApp() {}

    /** The absolute path of a test theme root under {@code src/test/resources/roots}. */
    public static String root(String name) {
        return Path.of("src/test/resources/roots", name).toAbsolutePath().toString();
    }

    public static QuarkusExtensionTest with(Class<?>... classes) {
        return with(jar -> {}, classes);
    }

    /** As {@link #with(Class[])}, with more content (such as packaged themes) added to the application. */
    public static QuarkusExtensionTest with(Consumer<JavaArchive> content, Class<?>... classes) {
        Path uploads = Path.of("target", "media-" + UUID.randomUUID());
        return new QuarkusExtensionTest()
                .setAfterUndeployListener(() -> deleteTree(uploads))
                .withApplicationRoot(jar -> {
                    jar.addClasses(classes).addClasses(ThemeApp.class, TestDb.class);
                    content.accept(jar);
                })
                .overrideConfigKey("quarkus.datasource.\"quarkword\".db-kind", TestDb.kind())
                .overrideConfigKey("quarkus.datasource.devservices.enabled", "false")
                .overrideConfigKey("quarkus.keycloak.devservices.enabled", "false")
                .overrideConfigKey("quarkus.oidc.tenant-enabled", "false")
                .overrideConfigKey("quarkus.http.test-port", "0")
                .overrideConfigKey("quarkus.http.test-ssl-port", "0")
                .overrideConfigKey("quarkword.media.fs.directory", uploads.toString());
    }

    /** Deletes {@code root} and everything under it; nothing when it does not exist. */
    static void deleteTree(Path root) {
        if (!Files.exists(root)) {
            return;
        }
        try (Stream<Path> paths = Files.walk(root)) {
            for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) {
                Files.deleteIfExists(path);
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** For tests whose build must fail: no database is started. */
    public static QuarkusExtensionTest buildOnly(Class<?>... classes) {
        return with(classes).overrideConfigKey("quarkus.datasource.\"quarkword\".devservices.enabled", "false");
    }
}
