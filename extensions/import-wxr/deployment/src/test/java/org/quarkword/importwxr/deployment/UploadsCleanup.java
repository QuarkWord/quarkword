package org.quarkword.importwxr.deployment;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.platform.engine.TestExecutionResult;
import org.junit.platform.engine.support.descriptor.ClassSource;
import org.junit.platform.launcher.TestExecutionListener;
import org.junit.platform.launcher.TestIdentifier;

/**
 * Removes the exports the tests wrote under {@code target/import-uploads} once each test class has finished: every
 * test writes new ones, and none needs another class's. Registered for every run of the module's tests.
 */
public class UploadsCleanup implements TestExecutionListener {

    static final Path UPLOADS = Path.of("target", "import-uploads");

    @Override
    public void executionFinished(TestIdentifier identifier, TestExecutionResult result) {
        if (identifier.isContainer()
                && identifier.getSource().filter(ClassSource.class::isInstance).isPresent()) {
            clear(UPLOADS);
        }
    }

    /** Removes the files directly in {@code directory}; one that is not there is nothing to clear. */
    static void clear(Path directory) {
        if (!Files.isDirectory(directory)) {
            return;
        }
        try (DirectoryStream<Path> files = Files.newDirectoryStream(directory)) {
            for (Path file : files) {
                if (Files.isRegularFile(file)) {
                    Files.deleteIfExists(file);
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
