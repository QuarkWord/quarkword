package org.quarkword.testing.wprestparity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The importer's copy in a WordPress tree: its files where the import operation loads them, and gone again after. */
class ImporterPluginTest {

    @TempDir
    Path work;

    @Test
    void theCopyKeepsTheRepositoryPathsAndIsRemovedWhole() throws IOException {
        Path tree = Files.createDirectories(work.resolve("wordpress/wp-content/plugins"))
                .getParent()
                .getParent();
        Path source = source("src/wordpress-importer.php", "src/php-toolkit/load.php");

        Path dir =
                ImporterPlugin.install(tree, source, List.of("src/wordpress-importer.php", "src/php-toolkit/load.php"));

        assertThat(dir).isEqualTo(tree.resolve("wp-content/plugins/wordpress-importer"));
        assertThat(dir.resolve("src/wordpress-importer.php")).hasContent("src/wordpress-importer.php");
        assertThat(dir.resolve("src/php-toolkit/load.php")).hasContent("src/php-toolkit/load.php");

        ImporterPlugin.remove(dir);

        assertThat(dir).doesNotExist();
        assertThat(tree.resolve("wp-content/plugins")).isDirectory();
    }

    @Test
    void aLeftoverCopyIsReplaced() throws IOException {
        Path tree = work.resolve("wordpress");
        Path source = source("src/a.php", "src/b.php");
        Path dir = ImporterPlugin.install(tree, source, List.of("src/a.php", "src/b.php"));

        ImporterPlugin.install(tree, source, List.of("src/a.php"));

        assertThat(dir.resolve("src/a.php")).exists();
        assertThat(dir.resolve("src/b.php")).doesNotExist();
    }

    @Test
    void aDirectoryTheHarnessDidNotWriteIsLeftAlone() throws IOException {
        Path tree = work.resolve("wordpress");
        Path own = Files.createDirectories(tree.resolve("wp-content/plugins/wordpress-importer"));
        Files.writeString(own.resolve("wordpress-importer.php"), "installed by hand");

        assertThatThrownBy(() -> ImporterPlugin.install(tree, source("src/a.php"), List.of("src/a.php")))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("refusing");
        assertThat(own.resolve("wordpress-importer.php")).hasContent("installed by hand");
    }

    @Test
    void pathsOutsideTheImporterAreRefused() throws IOException {
        Path tree = work.resolve("wordpress");
        Path source = source("src/a.php");

        assertThatThrownBy(() -> ImporterPlugin.install(tree, source, List.of("../../escape.php")))
                .isInstanceOf(IllegalArgumentException.class);
    }

    /** A source directory holding each file with its own path as its content. */
    private Path source(String... files) throws IOException {
        Path source = work.resolve("source");
        for (String file : files) {
            Path path = source.resolve(file);
            Files.createDirectories(path.getParent());
            Files.writeString(path, file);
        }
        return source;
    }
}
