package org.quarkword.globalstyles.runtime;

import io.quarkus.runtime.StartupEvent;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Singleton;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Objects;
import java.util.Optional;
import org.jboss.logging.Logger;

/**
 * WordPress's core {@code theme.json} (the default origin) from the WordPress core data on the class path, read once
 * when the application starts. The text is kept as the file holds it; the theme.json library decodes it. Without the
 * core data it is absent, and one start-up line says so; a file larger than {@value #MAX_BYTES} bytes is refused as
 * absent, with an error line.
 */
@Singleton
public class CoreThemeJson {

    private static final Logger LOG = Logger.getLogger(CoreThemeJson.class);

    /** The class-path resource of the file. */
    public static final String RESOURCE = "org/quarkword/wpcoreassets/7.1.3/wp-includes/theme.json";

    /** The largest file read: 4 MiB. */
    static final int MAX_BYTES = 4 * 1024 * 1024;

    private final Optional<String> text;

    /** The file on the class path of the application. */
    public CoreThemeJson() {
        this(classLoader());
    }

    /** The file on the class path of {@code loader}. */
    public CoreThemeJson(ClassLoader loader) {
        Objects.requireNonNull(loader, "loader");
        this.text = read(loader);
    }

    /** Observing the start reads the file then, so its start-up line comes with the start. */
    void start(@Observes StartupEvent started) {
        // nothing more: the constructor has read the file
    }

    /** The file's text; empty without the core data or when the file is refused. */
    public Optional<String> text() {
        return text;
    }

    private static Optional<String> read(ClassLoader loader) {
        try (InputStream in = loader.getResourceAsStream(RESOURCE)) {
            if (in == null) {
                LOG.info("QuarkWord: the WordPress core data (org.quarkword:quarkword-wp-core-assets) is not on the"
                        + " class path, so the global styles have no core defaults");
                return Optional.empty();
            }
            byte[] bytes = in.readNBytes(MAX_BYTES + 1);
            if (bytes.length > MAX_BYTES) {
                LOG.errorf(
                        "QuarkWord: the core theme.json of the WordPress core data is larger than %d bytes and is"
                                + " not read, so the global styles have no core defaults",
                        MAX_BYTES);
                return Optional.empty();
            }
            return Optional.of(new String(bytes, StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static ClassLoader classLoader() {
        ClassLoader context = Thread.currentThread().getContextClassLoader();
        return context != null ? context : CoreThemeJson.class.getClassLoader();
    }
}
