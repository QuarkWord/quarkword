package org.quarkword.theme.deployment;

import java.nio.file.Path;

/**
 * A directory that holds themes, as WordPress's {@code wp-content/themes} does.
 *
 * @param origin how the build names the root in its messages: an absolute directory, or an archive followed by
 *     {@code !/META-INF/quarkword/themes}
 * @param base the directory, on disk or inside a mounted archive
 * @param jar whether the themes are on the class path (else they are read from disk when the application runs)
 */
record ThemeRoot(String origin, Path base, boolean jar) {}
