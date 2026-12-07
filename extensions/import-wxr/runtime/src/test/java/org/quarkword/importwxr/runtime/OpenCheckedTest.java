package org.quarkword.importwxr.runtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.quarkword.importwxr.ImportException;

class OpenCheckedTest {

    @TempDir
    Path dir;

    @Test
    void aRegularFileIsOpened() throws Exception {
        Path file = Files.writeString(dir.resolve("export.xml"), "<rss/>");
        try (InputStream in = JpaWxrImports.openChecked(file)) {
            assertThat(new String(in.readAllBytes(), StandardCharsets.UTF_8)).isEqualTo("<rss/>");
        }
    }

    @Test
    void aLinkADirectoryOrAMissingFileIsRefused() throws Exception {
        Path target = Files.writeString(dir.resolve("elsewhere.xml"), "<rss/>");
        // a name swapped for a link after the check: the link is not followed
        Path link = Files.createSymbolicLink(dir.resolve("link.xml"), target);
        for (Path path : new Path[] {link, dir, dir.resolve("missing.xml")}) {
            assertThatThrownBy(() -> JpaWxrImports.openChecked(path))
                    .as(path.toString())
                    .isInstanceOfSatisfying(
                            ImportException.class,
                            refused -> assertThat(refused.code()).isEqualTo(ImportException.PATH_NOT_ALLOWED));
        }
    }
}
