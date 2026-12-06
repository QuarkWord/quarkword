package org.quarkword.importwxr.runtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.lang.management.ManagementFactory;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.Duration;
import java.util.List;
import java.util.Set;
import java.util.function.Supplier;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.quarkword.importwxr.ImportException;

class ImportSpoolTest {

    private static final Duration LIMIT = Duration.ofSeconds(10);

    @TempDir
    Path root;

    @Test
    void serverPathOutsideAllowedIsRefused() throws IOException {
        Path allowed = Files.createDirectories(root.resolve("allowed"));
        Path outside = Files.createDirectories(root.resolve("outside"));
        Path inside = Files.writeString(allowed.resolve("export.xml"), "<rss/>");
        Path secret = Files.writeString(outside.resolve("secret.xml"), "<rss/>");
        Files.createDirectories(allowed.resolve("nested"));
        Path nested = Files.writeString(allowed.resolve("nested").resolve("deep.xml"), "<rss/>");
        ImportSpool spool = new ImportSpool(root.resolve("spool"), List.of(allowed.toString()));

        assertThat(spool.allowedServerPath(inside)).isEqualTo(inside.toRealPath());
        assertThat(spool.allowedServerPath(nested)).isEqualTo(nested.toRealPath());

        assertRefused(spool, allowed.resolve("..").resolve("outside").resolve("secret.xml"));
        assertRefused(
                spool, allowed.resolve("nested").resolve("..").resolve("..").resolve("outside/secret.xml"));
        assertRefused(spool, secret);
        assertRefused(spool, allowed.resolve("missing.xml"));
        assertRefused(spool, allowed.resolve("nested"));
        // a directory whose name only starts like the allowed one is not under it
        Path sibling = Files.createDirectories(root.resolve("allowed-not"));
        assertRefused(spool, Files.writeString(sibling.resolve("x.xml"), "<rss/>"));

        if (FileSystems.getDefault().supportedFileAttributeViews().contains("posix")) {
            Path link = Files.createSymbolicLink(allowed.resolve("link.xml"), secret);
            assertRefused(spool, link);
            Path dirLink = Files.createSymbolicLink(allowed.resolve("out"), outside);
            assertRefused(spool, dirLink.resolve("secret.xml"));
            // a link inside the allowed directory to a file inside it is fine
            Path innerLink = Files.createSymbolicLink(allowed.resolve("inner.xml"), inside);
            assertThat(spool.allowedServerPath(innerLink)).isEqualTo(inside.toRealPath());
        }

        ImportSpool none = new ImportSpool(root.resolve("spool"), List.of());
        assertRefused(none, inside);
    }

    @Test
    void overMaxSizeIsRefusedAndDeleted() throws IOException {
        ImportSpool spool = new ImportSpool(root.resolve("spool"), List.of());
        byte[] content = "x".repeat(100).getBytes(StandardCharsets.US_ASCII);

        assertThatThrownBy(() -> spool.spool(new ByteArrayInputStream(content), 99))
                .isInstanceOfSatisfying(ImportException.class, refused -> {
                    assertThat(refused.code()).isEqualTo("quarkword_import_too_large");
                    assertThat(refused.status()).isEqualTo(413);
                });
        assertThat(files(spool.directory())).isEmpty();

        Path exact = spool.spool(new ByteArrayInputStream(content), 100);
        assertThat(Files.readAllBytes(exact)).isEqualTo(content);
    }

    @Test
    void anEndlessStreamStopsAtTheLimit() {
        ImportSpool spool = new ImportSpool(root.resolve("spool"), List.of());
        long limit = 8L * 1024 * 1024;
        assertThatThrownBy(() -> bounded("endless stream", limit, () -> spool.spool(new Endless(), limit)))
                .isInstanceOf(ImportException.class);
        assertThat(files(spool.directory())).isEmpty();
    }

    @Test
    void spoolNameIsRandom() throws IOException {
        ImportSpool spool = new ImportSpool(root.resolve("spool"), List.of());
        Path one = spool.spool(new ByteArrayInputStream(new byte[] {1}), 10);
        Path two = spool.spool(new ByteArrayInputStream(new byte[] {1}), 10);
        Path csv = spool.spool(new ByteArrayInputStream(new byte[] {1}), 10, ".csv");

        assertThat(one).isNotEqualTo(two);
        assertThat(one.getParent()).isEqualTo(spool.directory());
        assertThat(one.getFileName().toString()).matches("[0-9a-f]{32}\\.wxr");
        assertThat(two.getFileName().toString()).matches("[0-9a-f]{32}\\.wxr");
        assertThat(csv.getFileName().toString()).matches("[0-9a-f]{32}\\.csv");
        if (FileSystems.getDefault().supportedFileAttributeViews().contains("posix")) {
            assertThat(PosixFilePermissions.toString(Files.getPosixFilePermissions(one)))
                    .isEqualTo("rw-------");
            assertThat(PosixFilePermissions.toString(Files.getPosixFilePermissions(spool.directory())))
                    .isEqualTo("rwx------");
        }

        spool.delete(one.toString());
        spool.delete(null);
        assertThat(one).doesNotExist();
        assertThat(two).exists();
    }

    @Test
    void sweepDeletesOnlyOldSpoolNamesNoJobHolds() throws IOException {
        ImportSpool spool = new ImportSpool(root.resolve("spool"), List.of());
        Path directory = Files.createDirectories(spool.directory());
        java.time.Instant now = java.time.Instant.parse("2026-12-06T12:00:00Z");
        java.nio.file.attribute.FileTime old = java.nio.file.attribute.FileTime.from(now.minus(Duration.ofHours(2)));
        java.nio.file.attribute.FileTime young =
                java.nio.file.attribute.FileTime.from(now.minus(Duration.ofMinutes(30)));
        Path orphan = file(directory, "0123456789abcdef0123456789abcdef.wxr", old);
        Path orphanCsv = file(directory, "fedcba9876543210fedcba9876543210.csv", old);
        Path recent = file(directory, "11111111111111111111111111111111.wxr", young);
        Path held = file(directory, "22222222222222222222222222222222.csv", old);
        Path upper = file(directory, "ABCDEF0123456789ABCDEF0123456789.wxr", old);
        Path otherExtension = file(directory, "33333333333333333333333333333333.xml", old);
        Path longer = file(directory, "444444444444444444444444444444444.wxr", old);
        Path foreign = file(directory, "notes.txt", old);
        Path nested = Files.createDirectories(directory.resolve("55555555555555555555555555555555.wxr"));
        Files.setLastModifiedTime(nested, old);

        int deleted = spool.sweep(Set.of(held.getFileName().toString()), Duration.ofHours(1), now);

        assertThat(deleted).isEqualTo(2);
        assertThat(orphan).doesNotExist();
        assertThat(orphanCsv).doesNotExist();
        assertThat(List.of(recent, held, upper, otherExtension, longer, foreign, nested))
                .allMatch(Files::exists);
        assertThat(new ImportSpool(root.resolve("absent"), List.of()).sweep(Set.of(), Duration.ZERO, now))
                .isZero();
    }

    private static Path file(Path directory, String name, java.nio.file.attribute.FileTime modified)
            throws IOException {
        Path file = Files.writeString(directory.resolve(name), "x");
        Files.setLastModifiedTime(file, modified);
        return file;
    }

    private static void assertRefused(ImportSpool spool, Path path) {
        assertThatThrownBy(() -> spool.allowedServerPath(path))
                .as("%s", path)
                .isInstanceOfSatisfying(ImportException.class, refused -> {
                    assertThat(refused.code()).isEqualTo("quarkword_import_path_not_allowed");
                    assertThat(refused.status()).isEqualTo(400);
                });
    }

    private static List<Path> files(Path directory) {
        if (!Files.isDirectory(directory)) {
            return List.of();
        }
        try (Stream<Path> files = Files.list(directory)) {
            return files.toList();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private static <T> T bounded(String label, long size, Supplier<T> work) {
        return assertTimeoutPreemptively(LIMIT, () -> {
            var threads = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
            long before = threads.getCurrentThreadAllocatedBytes();
            try {
                return work.get();
            } finally {
                long allocated = threads.getCurrentThreadAllocatedBytes() - before;
                assertThat(allocated).as("bytes allocated for %s", label).isLessThan(200L * size + 10_000_000L);
            }
        });
    }

    /** Zero bytes without end. */
    private static final class Endless extends InputStream {

        @Override
        public int read() {
            return 0;
        }

        @Override
        public int read(byte[] buffer, int offset, int length) {
            java.util.Arrays.fill(buffer, offset, offset + length, (byte) 0);
            return length;
        }
    }
}
