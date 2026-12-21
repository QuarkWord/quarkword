package org.quarkword.theme;

import java.io.ByteArrayOutputStream;
import java.io.Closeable;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.channels.Channels;
import java.nio.channels.FileChannel;
import java.nio.channels.ReadableByteChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.Optional;
import org.jboss.logging.Logger;

/**
 * One indexed file of an installed theme. A file of a packaged theme is read from the class path. A file of a theme
 * directory is read from disk each time, and only while it is still a regular file inside its theme: a file that was
 * removed, or replaced by a link pointing out of the theme, a directory or a named pipe, after the build reads as
 * missing.
 */
public final class ThemeFile {

    /**
     * The most bytes {@link #read()} holds in memory: a larger file reads as missing. Far over any template, part or
     * style sheet, it bounds what one read of a theme file can take. {@link #open()} has no limit: it streams.
     */
    public static final long READ_LIMIT = 64L * 1024 * 1024;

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
        return new ThemeFile(path, size, () -> openResource(loader, resource, size));
    }

    /** A file of a theme directory: {@code path} under the theme's directory {@code themeDirectory}. */
    static ThemeFile onDisk(String path, long size, Path themeDirectory) {
        return new ThemeFile(path, size, () -> openInside(themeDirectory, path));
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
     * The file opened now, to be read once from its start and then closed by the caller; empty when it can no longer
     * be read: removed, no longer a regular file, or (for a theme directory) resolving to a place outside its theme.
     * The size is that of the opened file (for a packaged file, its size when the application was built: packaged
     * files cannot change). The path of a file of a theme directory is checked again after it is opened, so a file
     * swapped for a link, a directory or a named pipe meanwhile, and still swapped then, is refused too.
     */
    public Optional<Opened> open() {
        try {
            return source.open();
        } catch (IOException | RuntimeException e) {
            LOG.debugf("theme file %s cannot be opened: %s", path, e);
            return Optional.empty();
        }
    }

    /**
     * The file's bytes now, or empty when it can no longer be read (as {@link #open()}) or is larger than
     * {@link #READ_LIMIT}.
     */
    public Optional<byte[]> read() {
        Optional<Opened> opened = open();
        if (opened.isEmpty()) {
            return Optional.empty();
        }
        try (Opened file = opened.get()) {
            if (file.size() > READ_LIMIT) {
                LOG.debugf("theme file %s is larger than %d bytes, it is not read", path, READ_LIMIT);
                return Optional.empty();
            }
            return readAll(file.channel(), file.size());
        } catch (IOException | RuntimeException e) {
            LOG.debugf("theme file %s cannot be read: %s", path, e);
            return Optional.empty();
        }
    }

    /** The file's bytes now; no bytes when {@link #read()} finds none. */
    public byte[] bytes() {
        return read().orElseGet(() -> new byte[0]);
    }

    /**
     * The file's text, its bytes read as UTF-8, each byte sequence that is not UTF-8 read as U+FFFD; {@code ""} when
     * {@link #read()} finds none.
     */
    public String text() {
        return new String(bytes(), StandardCharsets.UTF_8);
    }

    @Override
    public String toString() {
        return "ThemeFile[" + path + "]";
    }

    /** An opened theme file: its channel, read from the start, and its size in bytes. Closing closes the channel. */
    public static final class Opened implements Closeable {

        private final ReadableByteChannel channel;
        private final long size;

        Opened(ReadableByteChannel channel, long size) {
            this.channel = channel;
            this.size = size;
        }

        /** The file's bytes, from its start. */
        public ReadableByteChannel channel() {
            return channel;
        }

        /** The file's size in bytes when it was opened. */
        public long size() {
            return size;
        }

        @Override
        public void close() throws IOException {
            channel.close();
        }
    }

    /** Reads the channel to its end, refusing more than {@link #READ_LIMIT} bytes (a file that grew meanwhile). */
    private Optional<byte[]> readAll(ReadableByteChannel channel, long expected) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream((int) Math.min(expected, 1 << 20));
        ByteBuffer chunk = ByteBuffer.allocate(64 * 1024);
        long total = 0;
        while (channel.read(chunk) >= 0) {
            chunk.flip();
            total += chunk.remaining();
            if (total > READ_LIMIT) {
                LOG.debugf("theme file %s grew past %d bytes while it was read", path, READ_LIMIT);
                return Optional.empty();
            }
            out.write(chunk.array(), 0, chunk.remaining());
            chunk.clear();
        }
        return Optional.of(out.toByteArray());
    }

    private static Optional<Opened> openResource(ClassLoader loader, String resource, long indexedSize) {
        InputStream in = loader.getResourceAsStream(resource);
        if (in == null) {
            LOG.debugf("theme file %s is not on the class path", resource);
            return Optional.empty();
        }
        return Optional.of(new Opened(Channels.newChannel(in), indexedSize));
    }

    /**
     * Opens {@code path} under the theme directory. Its real path (every link resolved) must lie inside the theme and
     * be a regular file, checked without following a link, before it is opened (a named pipe is never opened); it is
     * opened without following a link, and its path is checked again once open: still a regular file with the same
     * file key, at the same real path, inside the theme. Java cannot examine the opened descriptor itself, so a swap
     * undone before that second check goes unseen. The size is that of the opened file.
     */
    private static Optional<Opened> openInside(Path themeDirectory, String path) throws IOException {
        Path realTheme = themeDirectory.toRealPath();
        Path real = themeDirectory.resolve(path).toRealPath();
        if (!real.startsWith(realTheme)) {
            LOG.debugf("theme file %s of %s now resolves outside its theme", path, themeDirectory);
            return Optional.empty();
        }
        BasicFileAttributes before = Files.readAttributes(real, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
        if (!before.isRegularFile()) {
            LOG.debugf("theme file %s of %s is no longer a regular file", path, themeDirectory);
            return Optional.empty();
        }
        FileChannel channel = FileChannel.open(real, StandardOpenOption.READ, LinkOption.NOFOLLOW_LINKS);
        try {
            BasicFileAttributes after =
                    Files.readAttributes(real, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
            boolean same = after.isRegularFile()
                    && (before.fileKey() == null || before.fileKey().equals(after.fileKey()))
                    && real.toRealPath().equals(real)
                    && real.startsWith(themeDirectory.toRealPath());
            if (!same) {
                LOG.debugf("theme file %s of %s changed while it was opened", path, themeDirectory);
                channel.close();
                return Optional.empty();
            }
            return Optional.of(new Opened(channel, channel.size()));
        } catch (IOException | RuntimeException e) {
            channel.close();
            throw e;
        }
    }

    @FunctionalInterface
    private interface Source {
        Optional<Opened> open() throws IOException;
    }
}
