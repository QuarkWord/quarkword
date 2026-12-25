package org.quarkword.lib.wpthemejson;

import com.fasterxml.jackson.databind.JsonNode;

/**
 * The options of {@link ThemeJson#stylesheet}: {@code get_stylesheet}'s options, the block-node filter core adds on the
 * front end, the {@code disable-layout-styles} theme support and the site's settings. Immutable; the settings are
 * copied in and out.
 *
 * @param scope a selector every node's selector is scoped to, or {@code null} (WordPress's {@code scope})
 * @param rootSelector the selector of the root styles in place of {@code body}, or {@code null}
 *     ({@code root_selector})
 * @param includeBlockStyleVariations whether block style variations print with their blocks
 *     ({@code include_block_style_variations})
 * @param skipRootLayoutStyles whether the root layout rules are left out ({@code skip_root_layout_styles})
 * @param baseLayoutStyles whether only the base layout rules a theme without theme.json gets print: no root alignment
 *     rules and no flow or constrained base rules ({@code base_layout_styles})
 * @param excludeBlockNodes whether the block nodes are left out, as core's block-node filter leaves them out of the
 *     front end's stylesheet
 * @param disableLayoutStyles whether the theme declares {@code disable-layout-styles}: no layout rules at all
 * @param siteSettings the site's merged settings ({@code wp_get_global_settings()}), which fluid font sizes and block
 *     feature rules read, or {@code null} for the document's own settings
 */
public record StylesheetOptions(
        String scope,
        String rootSelector,
        boolean includeBlockStyleVariations,
        boolean skipRootLayoutStyles,
        boolean baseLayoutStyles,
        boolean excludeBlockNodes,
        boolean disableLayoutStyles,
        JsonNode siteSettings) {

    public StylesheetOptions {
        siteSettings = siteSettings == null ? null : PhpArrays.copy(siteSettings);
    }

    /** No option set: no scope, the root on {@code body}, every rule, the document's own settings. */
    public static StylesheetOptions defaults() {
        return new StylesheetOptions(null, null, false, false, false, false, false, null);
    }

    /** The site's settings, a copy, or {@code null}. */
    @Override
    public JsonNode siteSettings() {
        return siteSettings == null ? null : PhpArrays.copy(siteSettings);
    }

    /** These options with another scope ({@code null}: none). */
    public StylesheetOptions withScope(String value) {
        return new StylesheetOptions(
                value,
                rootSelector,
                includeBlockStyleVariations,
                skipRootLayoutStyles,
                baseLayoutStyles,
                excludeBlockNodes,
                disableLayoutStyles,
                siteSettings);
    }

    /** These options with another root selector ({@code null}: {@code body}). */
    public StylesheetOptions withRootSelector(String value) {
        return new StylesheetOptions(
                scope,
                value,
                includeBlockStyleVariations,
                skipRootLayoutStyles,
                baseLayoutStyles,
                excludeBlockNodes,
                disableLayoutStyles,
                siteSettings);
    }

    /** These options with block style variations printed or not. */
    public StylesheetOptions withIncludeBlockStyleVariations(boolean value) {
        return new StylesheetOptions(
                scope,
                rootSelector,
                value,
                skipRootLayoutStyles,
                baseLayoutStyles,
                excludeBlockNodes,
                disableLayoutStyles,
                siteSettings);
    }

    /** These options with the root layout rules left out or not. */
    public StylesheetOptions withSkipRootLayoutStyles(boolean value) {
        return new StylesheetOptions(
                scope,
                rootSelector,
                includeBlockStyleVariations,
                value,
                baseLayoutStyles,
                excludeBlockNodes,
                disableLayoutStyles,
                siteSettings);
    }

    /** These options with only the base layout rules of a theme without theme.json, or not. */
    public StylesheetOptions withBaseLayoutStyles(boolean value) {
        return new StylesheetOptions(
                scope,
                rootSelector,
                includeBlockStyleVariations,
                skipRootLayoutStyles,
                value,
                excludeBlockNodes,
                disableLayoutStyles,
                siteSettings);
    }

    /** These options with the block nodes left out or not. */
    public StylesheetOptions withExcludeBlockNodes(boolean value) {
        return new StylesheetOptions(
                scope,
                rootSelector,
                includeBlockStyleVariations,
                skipRootLayoutStyles,
                baseLayoutStyles,
                value,
                disableLayoutStyles,
                siteSettings);
    }

    /** These options with the layout rules disabled or not. */
    public StylesheetOptions withDisableLayoutStyles(boolean value) {
        return new StylesheetOptions(
                scope,
                rootSelector,
                includeBlockStyleVariations,
                skipRootLayoutStyles,
                baseLayoutStyles,
                excludeBlockNodes,
                value,
                siteSettings);
    }

    /** These options with the site's settings ({@code null}: the document's own). */
    public StylesheetOptions withSiteSettings(JsonNode value) {
        return new StylesheetOptions(
                scope,
                rootSelector,
                includeBlockStyleVariations,
                skipRootLayoutStyles,
                baseLayoutStyles,
                excludeBlockNodes,
                disableLayoutStyles,
                value);
    }
}
