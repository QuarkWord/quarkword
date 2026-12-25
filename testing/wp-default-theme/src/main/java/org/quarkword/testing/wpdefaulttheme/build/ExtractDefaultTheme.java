package org.quarkword.testing.wpdefaulttheme.build;

import java.nio.file.Path;
import org.quarkword.testing.wpcoreblocks.build.CoreAssetExtraction;
import org.quarkword.testing.wpcoreblocks.build.ExtractCoreAssets;
import org.quarkword.testing.wporacle.PinnedDownload;
import org.quarkword.testing.wporacle.WordPressSources;

/**
 * The build step of this module: resolves the pinned WordPress release archive through testing/wp-oracle (downloaded
 * once into the source cache and SHA-256 verified there) and runs {@link CoreAssetExtraction#convertDefaultTheme} on
 * it. Arguments: {@code <expectedSums> <outDir> --root=<projectRoot> --source-dir=<wpSourceDir>}: the source cache is
 * {@code --source-dir} when it is not empty, else {@code .cache/wp-source/} of the root, as the other pinned
 * downloads use. Both travel as arguments because the class runs inside the Maven JVM, whose system properties
 * another plugin may restore while a parallel build runs.
 */
public final class ExtractDefaultTheme {

    private ExtractDefaultTheme() {}

    public static void main(String[] args) throws Exception {
        if (args.length != 4 || !args[2].startsWith("--root=") || !args[3].startsWith("--source-dir=")) {
            throw new IllegalArgumentException("usage: ExtractDefaultTheme <expectedSums> <outDir>"
                    + " --root=<projectRoot> --source-dir=<wpSourceDir>");
        }
        String root = args[2].substring("--root=".length());
        String sourceDir = args[3].substring("--source-dir=".length());
        if (root.isBlank()) {
            throw new IllegalArgumentException("--root is empty");
        }
        Path sourceRoot =
                sourceDir.isBlank() ? Path.of(root).resolve(".cache").resolve("wp-source") : Path.of(sourceDir);
        PinnedDownload pin = PinnedDownload.load(ExtractCoreAssets.PIN);
        Path zip = WordPressSources.ensureIn(pin, sourceRoot);
        CoreAssetExtraction.convertDefaultTheme(zip, pin.sha256(), Path.of(args[0]), Path.of(args[1]));
    }
}
