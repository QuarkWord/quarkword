package org.quarkword.theme.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * The directories development mode watches under a configured theme root: the root, every directory down to the
 * deepest a grouped theme may have, none behind a link or a name starting with a dot, and no more than the bound.
 */
class DevThemeWatchTest {

    private static final Path WORK = Path.of("target/dev-theme-watch").toAbsolutePath();

    private static Path root(String name) throws IOException {
        Path root = WORK.resolve(name);
        ThemeApp.deleteTree(root);
        Files.createDirectories(root);
        return root;
    }

    @Test
    void watchesDownToTheDeepestThemeDirectory() throws IOException {
        Path root = root("deep");
        // a group, a theme, then the theme's own 32 levels: 34 under the root, and one more
        Path dir = root;
        for (int level = 1; level <= DevThemeWatch.DEPTH + 1; level++) {
            dir = dir.resolve("d" + level);
        }
        Files.createDirectories(dir);
        List<Path> watched = DevThemeWatch.directories(root);
        assertThat(watched).hasSize(1 + DevThemeWatch.DEPTH).first().isEqualTo(root);
        assertThat(watched).contains(dir.getParent()).doesNotContain(dir);
        assertThat(root.relativize(dir.getParent()).getNameCount()).isEqualTo(34);
    }

    @Test
    void skipsDotDirectoriesAndLinks() throws IOException {
        Path root = root("skips");
        Files.createDirectories(root.resolve("theme/qute"));
        Files.createDirectories(root.resolve("theme/.git/objects"));
        Files.createDirectories(root.resolve(".hidden/qute"));
        Files.createSymbolicLink(root.resolve("linked"), root.resolve("theme"));
        Files.createDirectories(WORK.resolve("outside/qute"));
        Files.createSymbolicLink(root.resolve("theme/out"), WORK.resolve("outside"));
        assertThat(DevThemeWatch.directories(root))
                .containsExactlyInAnyOrder(root, root.resolve("theme"), root.resolve("theme/qute"));
    }

    @Test
    void stopsAtTheBound() throws IOException {
        Path root = root("bound");
        for (int i = 0; i < 5; i++) {
            Files.createDirectories(root.resolve("t" + i));
        }
        List<Path> watched = DevThemeWatch.directories(root, 3, DevThemeWatch.DEPTH);
        assertThat(watched).hasSize(3).first().isEqualTo(root);
        assertThat(DevThemeWatch.MOST_DIRECTORIES).isEqualTo(20_000);
        assertThat(DevThemeWatch.directories(root)).hasSize(6);
    }

    @Test
    void watchesARootThatDoesNotExistYet() {
        Path absent = WORK.resolve("absent-root");
        ThemeApp.deleteTree(absent);
        assertThat(DevThemeWatch.directories(absent)).containsExactly(absent);
    }
}
