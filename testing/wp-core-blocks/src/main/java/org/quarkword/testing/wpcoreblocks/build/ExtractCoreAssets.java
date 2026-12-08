package org.quarkword.testing.wpcoreblocks.build;

import java.nio.file.Path;
import org.quarkword.testing.wporacle.PinnedDownload;
import org.quarkword.testing.wporacle.WordPressSources;

/**
 * The build step of this module: resolves the pinned WordPress release archive through testing/wp-oracle (downloaded
 * once into the source cache and SHA-256 verified there) and runs {@link CoreAssetExtraction#extract} on it. Arguments:
 * {@code <expectedSums> <outDir>}. Needs the system property {@code quarkwordRoot} (the project root), and honours
 * {@code wpSourceDir}, as the other pinned downloads do.
 */
public final class ExtractCoreAssets {

    /** The pin of the release archive in testing/wp-oracle. */
    public static final String PIN = "wordpress-" + CoreAssetExtraction.VERSION + "-release";

    private ExtractCoreAssets() {}

    public static void main(String[] args) throws Exception {
        if (args.length != 2) {
            throw new IllegalArgumentException("usage: ExtractCoreAssets <expectedSums> <outDir>");
        }
        PinnedDownload pin = PinnedDownload.load(PIN);
        Path zip = WordPressSources.ensure(pin);
        CoreAssetExtraction.extract(zip, pin.sha256(), Path.of(args[0]), Path.of(args[1]));
    }
}
