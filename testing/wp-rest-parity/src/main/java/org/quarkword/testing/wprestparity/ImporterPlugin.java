package org.quarkword.testing.wprestparity;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

/**
 * Harness rule: the WordPress Importer's pinned files copied into a WordPress tree as the plugin directory
 * {@code wp-content/plugins/wordpress-importer/}, keeping their paths relative to the importer's repository root, and
 * removed again. A marker file ({@value #MARKER}) names the directory as the harness's: a directory without it is never
 * replaced or removed, so an importer someone installed by hand stays; a leftover of an earlier run is replaced.
 */
final class ImporterPlugin {

    /** The plugin's directory name under {@code wp-content/plugins/}. */
    static final String DIRECTORY = "wordpress-importer";

    /** The file that marks the directory as the harness's copy. */
    static final String MARKER = ".qw-parity-importer";

    private ImporterPlugin() {}

    /**
     * Copies {@code files} (paths relative to {@code source}) into {@code wp-content/plugins/wordpress-importer/} of
     * {@code tree}, replacing a leftover copy of the harness; answers the plugin directory.
     */
    static Path install(Path tree, Path source, Collection<String> files) throws IOException {
        Path root = source.toAbsolutePath().normalize();
        Path plugins = tree.toAbsolutePath().normalize().resolve("wp-content").resolve("plugins");
        Path dir = plugins.resolve(DIRECTORY);
        if (Files.exists(dir)) {
            remove(dir);
        }
        Files.createDirectories(dir);
        Files.writeString(dir.resolve(MARKER), "Written by the REST parity harness; removed when its site closes.\n");
        for (String file : files) {
            Path from = root.resolve(file).normalize();
            Path to = dir.resolve(file).normalize();
            if (!from.startsWith(root) || !to.startsWith(dir) || to.equals(dir)) {
                throw new IllegalArgumentException("not a path inside the importer: " + file);
            }
            Files.createDirectories(to.getParent());
            Files.copy(from, to, StandardCopyOption.REPLACE_EXISTING);
        }
        return dir;
    }

    /** Removes the harness's plugin directory with everything in it; refuses a directory without the marker. */
    static void remove(Path dir) {
        if (!Files.exists(dir)) {
            return;
        }
        if (!Files.isRegularFile(dir.resolve(MARKER))) {
            throw new IllegalStateException(
                    "refusing to remove " + dir + ": it holds no " + MARKER + ", so the harness did not write it");
        }
        try (Stream<Path> walk = Files.walk(dir)) {
            List<Path> paths = walk.sorted(Comparator.reverseOrder()).toList();
            for (Path path : paths) {
                Files.deleteIfExists(path);
            }
        } catch (IOException e) {
            throw new UncheckedIOException("cannot remove " + dir, e);
        }
    }
}
