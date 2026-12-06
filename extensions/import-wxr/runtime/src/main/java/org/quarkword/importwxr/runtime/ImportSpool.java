package org.quarkword.importwxr.runtime;

import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.nio.file.DirectoryStream;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.FileAttribute;
import java.nio.file.attribute.PosixFilePermission;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import org.jboss.logging.Logger;
import org.quarkword.importwxr.ImportConfig;
import org.quarkword.importwxr.ImportException;

/**
 * The directory where exports and users CSV files wait while their job runs. Each file gets a random 128-bit name and,
 * where the file system supports it, permissions for the owner only. A job deletes its files when it ends.
 */
@Singleton
public class ImportSpool {

    private static final SecureRandom RANDOM = new SecureRandom();

    private static final int BUFFER = 64 * 1024;

    private static final Logger LOG = Logger.getLogger(ImportSpool.class);

    private static final Set<PosixFilePermission> GROUP_OR_OTHERS = EnumSet.of(
            PosixFilePermission.GROUP_READ,
            PosixFilePermission.GROUP_WRITE,
            PosixFilePermission.GROUP_EXECUTE,
            PosixFilePermission.OTHERS_READ,
            PosixFilePermission.OTHERS_WRITE,
            PosixFilePermission.OTHERS_EXECUTE);

    private final Path directory;

    private final List<String> allowedDirectories;

    private volatile boolean warned;

    @Inject
    ImportSpool(ImportConfig config) {
        this(Path.of(config.spoolDirectory()), config.allowedDirectories().orElse(List.of()));
    }

    ImportSpool(Path directory, List<String> allowedDirectories) {
        this.directory = Objects.requireNonNull(directory, "directory").toAbsolutePath();
        this.allowedDirectories = List.copyOf(allowedDirectories);
    }

    /** The spool directory, absolute. */
    public Path directory() {
        return directory;
    }

    /**
     * Copies {@code in} into a new spool file ending in {@code extension} and answers it; {@code in} is read to its
     * end but not closed. Past {@code maxBytes} the file is deleted and the copy refused.
     *
     * @throws ImportException {@code quarkword_import_too_large} past {@code maxBytes}
     * @throws UncheckedIOException when reading or writing fails (the file is deleted)
     */
    public Path spool(InputStream in, long maxBytes, String extension) {
        Objects.requireNonNull(in, "in");
        Path file = newFile(extension);
        boolean kept = false;
        try (OutputStream out = Files.newOutputStream(file)) {
            byte[] buffer = new byte[BUFFER];
            long written = 0;
            int read;
            while ((read = in.read(buffer)) != -1) {
                written += read;
                if (written > maxBytes) {
                    throw ImportException.tooLarge(maxBytes);
                }
                out.write(buffer, 0, read);
            }
            kept = true;
            return file;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } finally {
            if (!kept) {
                deleteQuietly(file);
            }
        }
    }

    /** {@link #spool(InputStream, long, String)} for an export ({@code .wxr}). */
    public Path spool(InputStream in, long maxBytes) {
        return spool(in, maxBytes, ".wxr");
    }

    /** Copies the file at {@code source} into the spool, as {@link #spool(InputStream, long, String)} does. */
    public Path spool(Path source, long maxBytes, String extension) {
        try (InputStream in = Files.newInputStream(source)) {
            return spool(in, maxBytes, extension);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /**
     * The real path of {@code requested} (symbolic links and {@code ..} resolved) when it is a regular file under one of
     * the allowed directories, themselves resolved.
     *
     * @throws ImportException {@code quarkword_import_path_not_allowed} otherwise, also when the file does not exist
     *     or no directory is allowed
     */
    public Path allowedServerPath(Path requested) {
        Objects.requireNonNull(requested, "requested");
        Path real;
        try {
            real = requested.toRealPath();
        } catch (IOException | SecurityException e) {
            throw ImportException.pathNotAllowed();
        }
        if (!Files.isRegularFile(real)) {
            throw ImportException.pathNotAllowed();
        }
        for (String allowed : allowedDirectories) {
            Path base;
            try {
                base = Path.of(allowed).toRealPath();
            } catch (IOException | RuntimeException e) {
                continue;
            }
            if (!real.equals(base) && real.startsWith(base)) {
                return real;
            }
        }
        throw ImportException.pathNotAllowed();
    }

    /** Deletes a spool file when it exists; {@code file} null does nothing. Failures are ignored. */
    public void delete(String file) {
        if (file != null) {
            deleteQuietly(Path.of(file));
        }
    }

    private Path newFile(String extension) {
        try {
            createDirectory();
            while (true) {
                byte[] name = new byte[16];
                RANDOM.nextBytes(name);
                Path file = directory.resolve(HexFormat.of().formatHex(name) + extension);
                try {
                    return Files.createFile(file, ownerOnly(false));
                } catch (FileAlreadyExistsException taken) {
                    // another 128-bit name
                } catch (UnsupportedOperationException noPosix) {
                    return Files.createFile(file);
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private void createDirectory() throws IOException {
        if (Files.isDirectory(directory)) {
            warnWhenShared();
            return;
        }
        try {
            Files.createDirectories(directory, ownerOnly(true));
        } catch (UnsupportedOperationException noPosix) {
            Files.createDirectories(directory);
        }
    }

    /** An existing directory is used as it is: say so once when others than its owner may enter or list it. */
    private void warnWhenShared() {
        if (warned) {
            return;
        }
        warned = true;
        try {
            Set<PosixFilePermission> permissions = Files.getPosixFilePermissions(directory);
            if (!Collections.disjoint(permissions, GROUP_OR_OTHERS)) {
                LOG.warnf(
                        "the import spool directory %s grants access to others than its owner (%s); the spooled"
                                + " files are readable by the owner only, but set it to rwx------",
                        directory, PosixFilePermissions.toString(permissions));
            }
        } catch (IOException | UnsupportedOperationException | SecurityException ignored) {
            // no POSIX permissions to check
        }
    }

    /**
     * Deletes the spool files no job holds any more: only names this spool gives (32 lower-case hex digits and
     * {@code .wxr} or {@code .csv}), last modified more than {@code minAge} before {@code now} (a file being spooled
     * for a job not yet stored is younger), and not in {@code referenced} (file names, as several nodes may share the
     * directory under different paths). Answers how many were deleted; failures are ignored.
     */
    public int sweep(Set<String> referenced, Duration minAge, Instant now) {
        if (!Files.isDirectory(directory)) {
            return 0;
        }
        int deleted = 0;
        try (DirectoryStream<Path> files = Files.newDirectoryStream(directory)) {
            for (Path file : files) {
                String name = file.getFileName().toString();
                if (!spoolName(name) || referenced.contains(name)) {
                    continue;
                }
                try {
                    BasicFileAttributes attributes =
                            Files.readAttributes(file, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
                    if (!attributes.isRegularFile()
                            || !attributes.lastModifiedTime().toInstant().isBefore(now.minus(minAge))) {
                        continue;
                    }
                    if (Files.deleteIfExists(file)) {
                        deleted++;
                    }
                } catch (IOException | RuntimeException ignored) {
                    // left for a later sweep
                }
            }
        } catch (IOException | RuntimeException e) {
            LOG.debugf(e, "the import spool directory %s could not be swept", directory);
        }
        return deleted;
    }

    /** Whether {@code name} is one this spool gives: 32 lower-case hex digits, then {@code .wxr} or {@code .csv}. */
    static boolean spoolName(String name) {
        if (name.length() != 36 || !(name.endsWith(".wxr") || name.endsWith(".csv"))) {
            return false;
        }
        for (int i = 0; i < 32; i++) {
            char c = name.charAt(i);
            if (!((c >= '0' && c <= '9') || (c >= 'a' && c <= 'f'))) {
                return false;
            }
        }
        return true;
    }

    private static FileAttribute<Set<PosixFilePermission>> ownerOnly(boolean directory) {
        return PosixFilePermissions.asFileAttribute(
                PosixFilePermissions.fromString(directory ? "rwx------" : "rw-------"));
    }

    private static void deleteQuietly(Path file) {
        try {
            Files.deleteIfExists(file);
        } catch (IOException | RuntimeException ignored) {
            // a file that cannot be deleted is left; it holds no state a job reads again
        }
    }
}
