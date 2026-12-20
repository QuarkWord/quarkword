package org.quarkword.blocksrender;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.Optional;
import java.util.OptionalInt;

/**
 * What the active theme declares, as WordPress's {@code current_theme_supports}, {@code get_theme_support} and the
 * theme globals answer. The default bean reads the current site's active theme from core's
 * {@link org.quarkword.core.theme.Themes} on every call.
 */
public interface ThemeSupports {

    /** {@code current_theme_supports(feature)}: {@code html5}, {@code responsive-embeds}, {@code align-wide}, ... */
    boolean has(String feature);

    /**
     * {@code current_theme_supports(feature, argument)}: for {@code html5}, whether {@code argument} is among the
     * declared markup kinds ({@code caption}, {@code gallery}, ...); for {@code custom-logo}, whether the named
     * setting is truthy; for a feature without arguments, {@link #has(String)}.
     */
    boolean has(String feature, String argument);

    /**
     * {@code get_theme_support(feature, key)}: the value WordPress gives ({@code custom-logo}, {@code custom-header}
     * and {@code custom-background} look up {@code key}; any other feature answers its whole stored value); empty for
     * WordPress's false.
     */
    default Optional<JsonNode> support(String feature, String key) {
        return Optional.empty();
    }

    /** The theme's {@code $content_width}; empty when the theme sets none. */
    OptionalInt contentWidth();

    /** The active stylesheet (theme directory name), WordPress's {@code get_stylesheet()}. */
    String stylesheet();

    /** Whether the theme is a block theme, WordPress's {@code wp_is_block_theme()}. */
    boolean blockTheme();
}
