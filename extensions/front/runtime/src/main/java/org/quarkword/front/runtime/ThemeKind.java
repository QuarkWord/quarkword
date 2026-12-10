package org.quarkword.front.runtime;

/**
 * Whether the active theme is a block theme ({@code wp_is_block_theme()}), for the markup the fallback page writes the
 * way WordPress writes it under such a theme. Without the blocks-render module no theme is a block theme.
 */
public interface ThemeKind {

    /** Whether the active theme is a block theme. */
    boolean blockTheme();
}
