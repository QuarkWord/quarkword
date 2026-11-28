package org.quarkword.blocksrender;

import java.util.OptionalInt;

/**
 * What the active theme declares, as WordPress's {@code current_theme_supports} and the theme globals answer. The
 * default bean reads {@code quarkword.blocks-render.theme.*}; a theme module replaces it.
 */
public interface ThemeSupports {

    /** {@code current_theme_supports(feature)}: {@code html5}, {@code responsive-embeds}, {@code align-wide}, ... */
    boolean has(String feature);

    /**
     * {@code current_theme_supports(feature, argument)}: for {@code html5}, whether {@code argument} is among the
     * declared markup kinds ({@code caption}, {@code gallery}, ...); for any other feature, {@link #has(String)}.
     */
    boolean has(String feature, String argument);

    /** The theme's {@code $content_width}; empty when the theme sets none. */
    OptionalInt contentWidth();

    /** The active stylesheet (theme directory name), WordPress's {@code get_stylesheet()}. */
    String stylesheet();

    /** Whether the theme is a block theme, WordPress's {@code wp_is_block_theme()}. */
    boolean blockTheme();
}
