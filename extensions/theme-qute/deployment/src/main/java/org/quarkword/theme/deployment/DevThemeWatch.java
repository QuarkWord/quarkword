package org.quarkword.theme.deployment;

import io.quarkus.deployment.annotations.BuildProducer;
import io.quarkus.deployment.annotations.BuildStep;
import io.quarkus.deployment.builditem.HotDeploymentWatchedFileBuildItem;
import io.quarkus.deployment.builditem.LaunchModeBuildItem;
import io.quarkus.runtime.LaunchMode;
import java.io.IOException;
import java.nio.file.FileVisitOption;
import java.nio.file.FileVisitResult;
import java.nio.file.FileVisitor;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import org.quarkword.theme.runtime.ThemeBuildConfig;

/**
 * In development mode, a file added to or removed from a directory theme, and a theme folder added to a configured
 * directory, restart the application, which indexes the themes again. Each existing file is already watched for its
 * content ({@link ThemeQuteProcessor}); a watched directory restarts the application only for an entry added, removed
 * or renamed directly in it, so every directory under each configured root is watched, the root included (watched even
 * while it does not exist: it restarts the application when it appears). Outside development mode nothing is watched
 * and the themes are indexed only when the application is built.
 */
class DevThemeWatch {

    /** The most directories watched under one configured root. */
    static final int MOST_DIRECTORIES = ThemeIndexer.Limits.DEFAULT.entries();

    /** The deepest directory watched under a root: a group, a theme, then the theme's own levels. */
    static final int DEPTH = 2 + ThemeIndexer.Limits.DEFAULT.depth();

    @BuildStep
    void watchThemeDirectories(
            LaunchModeBuildItem launchMode,
            ThemeBuildConfig config,
            BuildProducer<HotDeploymentWatchedFileBuildItem> watched) {
        if (launchMode.getLaunchMode() != LaunchMode.DEVELOPMENT) {
            return;
        }
        for (String directory : config.directories().orElse(List.of())) {
            Path root = Path.of(directory).toAbsolutePath().normalize();
            for (Path watchedDirectory : directories(root)) {
                watched.produce(new HotDeploymentWatchedFileBuildItem(watchedDirectory.toString(), true));
            }
        }
    }

    /**
     * {@code root} and the directories under it, at most {@link #MOST_DIRECTORIES} of them and {@link #DEPTH} levels
     * down, without following a link and without those whose name starts with a dot (which hold no theme file).
     */
    static List<Path> directories(Path root) {
        return directories(root, MOST_DIRECTORIES, DEPTH);
    }

    /** {@code root} and the directories under it, at most {@code most} in all and {@code depth} levels down. */
    static List<Path> directories(Path root, int most, int depth) {
        List<Path> found = new ArrayList<>();
        found.add(root);
        if (!Files.isDirectory(root)) {
            return found;
        }
        try {
            // the walk hands a directory at its last level to visitFile: one level more reaches the deepest directory
            Files.walkFileTree(root, EnumSet.noneOf(FileVisitOption.class), depth + 1, new FileVisitor<>() {
                @Override
                public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attributes) {
                    if (dir.equals(root)) {
                        return FileVisitResult.CONTINUE;
                    }
                    Path name = dir.getFileName();
                    if (name == null || name.toString().startsWith(".")) {
                        return FileVisitResult.SKIP_SUBTREE;
                    }
                    if (found.size() >= most) {
                        return FileVisitResult.TERMINATE;
                    }
                    found.add(dir);
                    return FileVisitResult.CONTINUE;
                }

                @Override
                public FileVisitResult visitFile(Path file, BasicFileAttributes attributes) {
                    return FileVisitResult.CONTINUE;
                }

                @Override
                public FileVisitResult visitFileFailed(Path file, IOException e) {
                    return FileVisitResult.CONTINUE;
                }

                @Override
                public FileVisitResult postVisitDirectory(Path dir, IOException e) {
                    return FileVisitResult.CONTINUE;
                }
            });
        } catch (IOException | RuntimeException e) {
            // what was found so far is watched; the build reports a root it cannot read
        }
        return found;
    }
}
