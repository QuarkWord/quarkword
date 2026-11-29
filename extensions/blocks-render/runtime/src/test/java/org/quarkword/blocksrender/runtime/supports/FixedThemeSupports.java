package org.quarkword.blocksrender.runtime.supports;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.Objects;
import java.util.OptionalInt;
import org.quarkword.blocksrender.ThemeSupports;

/**
 * The theme supports WordPress dumped for one theme ({@link ThemeFixture}): the raw {@code $_wp_theme_features}
 * map (a feature's value is {@code true} or the list of argument lists {@code add_theme_support} received), the
 * stylesheet, whether the theme is a block theme and its {@code $content_width}.
 */
public final class FixedThemeSupports implements ThemeSupports {

    private final JsonNode features;
    private final String stylesheet;
    private final boolean blockTheme;
    private final OptionalInt contentWidth;

    public FixedThemeSupports(JsonNode features, String stylesheet, boolean blockTheme, OptionalInt contentWidth) {
        this.features = Objects.requireNonNull(features, "features").deepCopy();
        this.stylesheet = Objects.requireNonNull(stylesheet, "stylesheet");
        this.blockTheme = blockTheme;
        this.contentWidth = Objects.requireNonNull(contentWidth, "contentWidth");
    }

    @Override
    public boolean has(String feature) {
        Objects.requireNonNull(feature, "feature");
        return features.has(feature);
    }

    /**
     * {@code current_theme_supports(feature, argument)}: for {@code html5} (and the other features WordPress checks
     * by argument), whether the first argument list holds {@code argument}; a feature declared without arguments or
     * any other feature answers {@link #has(String)}.
     */
    @Override
    public boolean has(String feature, String argument) {
        Objects.requireNonNull(argument, "argument");
        if (!has(feature)) {
            return false;
        }
        JsonNode value = features.get(feature);
        if (!value.isArray() || value.isEmpty() || !value.get(0).isArray()) {
            return true;
        }
        for (JsonNode declared : value.get(0)) {
            if (declared.isTextual() && argument.equals(declared.textValue())) {
                return true;
            }
        }
        return false;
    }

    @Override
    public OptionalInt contentWidth() {
        return contentWidth;
    }

    @Override
    public String stylesheet() {
        return stylesheet;
    }

    @Override
    public boolean blockTheme() {
        return blockTheme;
    }
}
