package org.quarkword.core.theme;

import java.util.List;
import java.util.Optional;

/**
 * The installed themes and the current site's active theme. Core's default implementation is a synthetic theme
 * configured by {@code quarkword.theme.synthetic.*}; a theme module replaces it with the themes it installs.
 */
public interface Themes {

    /** WordPress's {@code wp_get_themes()}: every installed theme in discovery order; a broken theme is never one. */
    List<ThemeInfo> installed();

    /** The installed theme whose stylesheet is exactly {@code stylesheet} (case-sensitive). */
    Optional<ThemeInfo> find(String stylesheet);

    /** The current site's active theme; without a resolved site (start-up), the default theme. */
    ActiveTheme active();
}
