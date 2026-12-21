package org.quarkword.theme;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.Optional;
import org.jboss.logging.Logger;

/**
 * One indexed file of an installed theme. A file of a packaged theme is read from the class path. A file of a theme
 * directory is read from disk each time, and only while it is still a regular file inside its theme: a file that was
 * removed, or replaced by a link pointing out of the theme, after the build reads as missing.
 */
public final class ThemeFile {

    private static final Logger LOG = Logger.getLogger(ThemeFile.class);

    private final String path;
    private final long size;
    private final Source source;

    private ThemeFile(String path, long size, Source source) {
        this.path = path;
        this.size = size;
        this.source = source;
    }

    /** A file of a packaged theme, the class path resource {@code resource}. */
    static ThemeFile packaged(String path, long size, ClassLoader loader, String resource) {
        return new ThemeFile(path, size, () -> {
            try (InputStream in = loader.getResourceAsStream(resource)) {
                if (in == null) {
                    LOG.debugf("theme file %s is not on the class path", resource);
                    return Optional.empty();
                }
                return Optional.of(in.readAllBytes());
            }
        });
    }

    /** A file of a theme directory: {@code path} under the theme's directory {@code themeDirectory}. */
    static ThemeFile onDisk(String path, long size, Path themeDirectory) {
        return new ThemeFile(path, size, () -> readInside(themeDirectory, path));
    }

    /** The file's path in its theme, with {@code /} between names ({@code parts/header.html}). */
    public String path() {
        return path;
    }

    /** The file's size in bytes when the application was built. */
    public long size() {
        return size;
    }

    /**
     * The file's bytes now, or empty when it can no longer be read: removed, no longer a regular file, or (for a theme
     * directory) resolving to a place outside its theme.
     */
    public Optional<byte[]> read() {
        try {
            return source.read();
        } catch (IOException | RuntimeException e) {
            LOG.debugf("theme file %s cannot be read: %s", path, e);
            return Optional.empty();
        }
    }

    /** The file's bytes now; no bytes when {@link #read()} finds none. */
    public byte[] bytes() {
        return read().orElseGet(() -> new byte[0]);
    }

    /** The file's text, its bytes read as UTF-8; {@code ""} when {@link #read()} finds none. */
    public String text() {
        return new String(bytes(), StandardCharsets.UTF_8);
    }

    @Override
    public String toString() {
        return "ThemeFile[" + path + "]";
    }

    private static Optional<byte[]> readInside(Path themeDirectory, String path) throws IOException {
        Path realTheme = themeDirectory.toRealPath();
        Path real = themeDirectory.resolve(path).toRealPath();
        if (!real.startsWith(realTheme)) {
            LOG.debugf("theme file %s of %s now resolves outside its theme", path, themeDirectory);
            return Optional.empty();
        }
        BasicFileAttributes attributes =
                Files.readAttributes(real, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
        if (!attributes.isRegularFile()) {
            LOG.debugf("theme file %s of %s is no longer a regular file", path, themeDirectory);
            return Optional.empty();
        }
        try (InputStream in = Files.newInputStream(real, LinkOption.NOFOLLOW_LINKS)) {
            return Optional.of(in.readAllBytes());
        }
    }

    @FunctionalInterface
    private interface Source {
        Optional<byte[]> read() throws IOException;
    }
}
