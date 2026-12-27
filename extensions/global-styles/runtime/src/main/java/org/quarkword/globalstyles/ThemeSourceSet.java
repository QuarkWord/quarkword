package org.quarkword.globalstyles;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import org.quarkword.core.theme.ThemeSupportSet;
import org.quarkword.lib.wpthemejson.VariationFile;

/**
 * What the resolver reads of one installed theme. The lists and maps are copied, so a set never changes.
 *
 * @param stylesheet the theme's stylesheet
 * @param template its parent's stylesheet, or {@code stylesheet} without a parent
 * @param blockTheme whether WordPress's {@code wp_is_block_theme()} is true for it
 * @param hasThemeJson WordPress's {@code wp_theme_has_theme_json()}: a {@code theme.json} exists in the theme or its
 *     parent, decodable or not
 * @param compatibleWith the stylesheet the theme declares itself compatible with, when it declares one
 * @param supports the theme supports, as WordPress holds them once the theme has loaded
 * @param themeJson the theme's {@code theme.json} text, or its parent's when it has none (as
 *     {@code WP_Theme::get_file_path} finds it)
 * @param themeJsonFromParent whether {@code themeJson} is the parent's file: the theme is a child theme without a
 *     {@code theme.json} of its own whose parent has one
 * @param parentThemeJson the parent's text, when the theme has a parent and a {@code theme.json} of its own
 * @param styles the theme's own files below {@code styles/} whose name ends in {@code .json} in any case, each path
 *     relative to {@code styles/}
 * @param parentStyles the same for the parent; empty without one
 * @param declaredBlockStyles the block styles the theme's code registers before the resolver runs (the registry
 *     WordPress holds at {@code init}): block type to style names, both in registration order
 */
public record ThemeSourceSet(
        String stylesheet,
        String template,
        boolean blockTheme,
        boolean hasThemeJson,
        Optional<String> compatibleWith,
        ThemeSupportSet supports,
        Optional<String> themeJson,
        boolean themeJsonFromParent,
        Optional<String> parentThemeJson,
        List<VariationFile> styles,
        List<VariationFile> parentStyles,
        Map<String, List<String>> declaredBlockStyles) {

    /** Copies the lists and the map; every component is required. */
    public ThemeSourceSet {
        Objects.requireNonNull(stylesheet, "stylesheet");
        Objects.requireNonNull(template, "template");
        Objects.requireNonNull(compatibleWith, "compatibleWith");
        Objects.requireNonNull(supports, "supports");
        Objects.requireNonNull(themeJson, "themeJson");
        Objects.requireNonNull(parentThemeJson, "parentThemeJson");
        styles = List.copyOf(styles);
        parentStyles = List.copyOf(parentStyles);
        declaredBlockStyles = copy(declaredBlockStyles);
    }

    private static Map<String, List<String>> copy(Map<String, List<String>> styles) {
        Map<String, List<String>> copy = new LinkedHashMap<>();
        styles.forEach((type, names) -> copy.put(Objects.requireNonNull(type, "block type"), List.copyOf(names)));
        return Collections.unmodifiableMap(copy);
    }
}
