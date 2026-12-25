package org.quarkword.lib.wpthemejson;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * What the theme origin is built from, as the caller read it.
 *
 * @param childThemeJson the active theme's {@code theme.json} text, or its parent's when the active theme has none
 *     (empty when neither has one)
 * @param parentThemeJson the parent theme's {@code theme.json} text when the active theme has a parent whose file is
 *     another file than {@code childThemeJson}'s (empty otherwise)
 * @param supports the theme-supports document ({@link ThemeSupportsData#toThemeJson}); empty to build the origin
 *     without it
 * @param partials the theme's style variations ({@link StyleVariations#list}); the block style partials among them
 *     are copied under the blocks they name
 * @param styleData the block style registry's styles that carry style data: block type, then style name, then data,
 *     in registry order
 */
public record ThemeSources(
        Optional<String> childThemeJson,
        Optional<String> parentThemeJson,
        Optional<ThemeJson> supports,
        List<StyleVariation> partials,
        Map<String, Map<String, JsonNode>> styleData) {

    public ThemeSources {
        Objects.requireNonNull(childThemeJson, "childThemeJson");
        Objects.requireNonNull(parentThemeJson, "parentThemeJson");
        Objects.requireNonNull(supports, "supports");
        partials = List.copyOf(Objects.requireNonNull(partials, "partials"));
        Map<String, Map<String, JsonNode>> copy = new LinkedHashMap<>();
        Objects.requireNonNull(styleData, "styleData").forEach((block, styles) -> {
            Map<String, JsonNode> inner = new LinkedHashMap<>();
            styles.forEach((name, data) -> inner.put(
                    Objects.requireNonNull(name, "name"), PhpArrays.copy(Objects.requireNonNull(data, "data"))));
            copy.put(Objects.requireNonNull(block, "block"), java.util.Collections.unmodifiableMap(inner));
        });
        styleData = java.util.Collections.unmodifiableMap(copy);
    }

    /** A theme's sources without partials or style data. */
    public static ThemeSources of(
            Optional<String> childThemeJson, Optional<String> parentThemeJson, Optional<ThemeJson> supports) {
        return new ThemeSources(childThemeJson, parentThemeJson, supports, List.of(), Map.of());
    }
}
