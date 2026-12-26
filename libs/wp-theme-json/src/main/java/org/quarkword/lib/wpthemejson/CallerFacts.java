package org.quarkword.lib.wpthemejson;

/**
 * What WordPress's global stylesheet callers read about the active theme besides its data.
 *
 * @param blockTheme {@code wp_is_block_theme()}: the theme (or its parent) has a block template index
 * @param hasThemeJson {@code wp_theme_has_theme_json()}: the theme or its parent has a {@code theme.json} file
 * @param disableLayoutStyles the theme declares the {@code disable-layout-styles} support
 */
public record CallerFacts(boolean blockTheme, boolean hasThemeJson, boolean disableLayoutStyles) {}
