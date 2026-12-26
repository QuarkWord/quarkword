package org.quarkword.globalstyles;

import java.util.Map;
import java.util.Optional;

/**
 * Where the global styles resolver reads themes. The default bean answers from core's installed themes: their
 * headers and the active theme's supports, and no file. A theme module replaces it with the files of the themes it
 * installs.
 */
public interface ThemeSourceFiles {

    /** WordPress's {@code get_stylesheet()} for the current site; without a resolved site, the default theme's. */
    String activeStylesheet();

    /** Every installed theme's stylesheet with the stylesheet it declares compatible, in discovery order. */
    Map<String, Optional<String>> installed();

    /** What the resolver reads of the installed theme {@code stylesheet}; empty for a name no theme has. */
    Optional<ThemeSourceSet> read(String stylesheet);

    /**
     * WordPress's {@code get_theme_file_uri(path)} for the theme {@code stylesheet} under {@code siteUrl}: the
     * child's file when it has one, else its parent's.
     */
    String themeFileUri(String stylesheet, String siteUrl, String path);
}
