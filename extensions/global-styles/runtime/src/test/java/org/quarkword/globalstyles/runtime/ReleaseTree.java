package org.quarkword.globalstyles.runtime;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import org.quarkword.testing.wporacle.PinnedDownload;
import org.quarkword.testing.wporacle.WordPressSources;

/**
 * The pinned WordPress release, unpacked once under {@code target/wp-release/} (as testing/wp-core-blocks and the
 * theme.json library unpack it, with the same entry and byte caps), for the parity driver to boot.
 */
final class ReleaseTree {

    static final String PIN = "wordpress-7.1.3-release";
    static final int MAX_ENTRIES = 20_000;
    static final long MAX_BYTES = 512L * 1024 * 1024;

    private ReleaseTree() {}

    /** The release's {@code wordpress/} directory. */
    static synchronized Path ensure() throws IOException, InterruptedException {
        PinnedDownload pin = PinnedDownload.load(PIN);
        Path archive = WordPressSources.ensure(pin);
        Path dir = Path.of("target/wp-release").toAbsolutePath();
        Path marker = dir.resolve(".unpacked");
        Path tree = dir.resolve("wordpress");
        if (Files.isRegularFile(marker) && Files.readString(marker).strip().equals(pin.sha256())) {
            return tree;
        }
        deleteTree(dir);
        Files.createDirectories(dir);
        int entries = 0;
        long bytes = 0;
        byte[] buffer = new byte[64 * 1024];
        try (ZipInputStream zip = new ZipInputStream(Files.newInputStream(archive))) {
            for (ZipEntry entry = zip.getNextEntry(); entry != null; entry = zip.getNextEntry()) {
                if (++entries > MAX_ENTRIES) {
                    throw new IOException("the archive holds more than " + MAX_ENTRIES + " entries");
                }
                Path target = dir.resolve(entry.getName()).normalize();
                if (!target.startsWith(dir) || target.equals(dir)) {
                    throw new IOException("the archive entry " + entry.getName() + " lies outside " + dir);
                }
                if (entry.isDirectory()) {
                    Files.createDirectories(target);
                    continue;
                }
                Files.createDirectories(target.getParent());
                try (OutputStream out = Files.newOutputStream(target)) {
                    for (int n = zip.read(buffer); n >= 0; n = zip.read(buffer)) {
                        bytes += n;
                        if (bytes > MAX_BYTES) {
                            throw new IOException("the archive unpacks to more than " + MAX_BYTES + " bytes");
                        }
                        out.write(buffer, 0, n);
                    }
                }
            }
        }
        Files.writeString(marker, pin.sha256() + "\n");
        return tree;
    }

    private static void deleteTree(Path tree) throws IOException {
        if (!Files.exists(tree)) {
            return;
        }
        List<Path> paths;
        try (Stream<Path> walk = Files.walk(tree)) {
            paths = walk.sorted(Comparator.reverseOrder()).toList();
        }
        for (Path path : paths) {
            Files.delete(path);
        }
    }
}
