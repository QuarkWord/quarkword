package org.quarkword.blocksrender.supports;

import com.fasterxml.jackson.databind.JsonNode;

/**
 * The stylesheet of one block style variation instance, which WordPress renders from theme.json when a block's class
 * names a variation the theme styles ({@code is-style-section-1} on a group of Twenty Twenty-Five): every rule scoped
 * to the instance class {@code .is-style-<instance>}, the variation's own styles on the block's selector, its
 * {@code elements} and its {@code blocks} as descendants. The block support asks for it once per instance, adds a
 * non-empty answer as the inline style of {@code block-style-variation-styles} and gives the block the instance class;
 * an empty answer gives neither.
 *
 * <p>The shipped bean answers {@code ""} for every variation: a theme-styles module that renders theme.json
 * stylesheets replaces it.
 */
public interface BlockStyleVariationCss {

    /**
     * The CSS of one instance, {@code ""} for none.
     *
     * @param blockName the block's name, such as {@code core/group}
     * @param instance the instance name, the variation name followed by {@code --} and the request's next unique id
     *     ({@code section-1--1}); the class is {@code is-style-} followed by it
     * @param variation the variation's styles from the theme's merged styles, its {@code ref} values resolved, without
     *     its {@code elements} and {@code blocks}
     * @param elements the variation's {@code elements}, an empty object when it has none
     * @param blocks the variation's {@code blocks}, an empty object when it has none
     * @param viewport the theme's {@code settings.viewport}, a JSON null when it sets none
     */
    String css(
            String blockName,
            String instance,
            JsonNode variation,
            JsonNode elements,
            JsonNode blocks,
            JsonNode viewport);
}
