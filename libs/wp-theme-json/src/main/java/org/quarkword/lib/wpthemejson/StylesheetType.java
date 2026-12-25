package org.quarkword.lib.wpthemejson;

/**
 * The parts of a theme.json stylesheet ({@code get_stylesheet}'s types). Whatever order they are asked in, they print
 * in this order: variables, styles, presets, custom CSS. {@link #BASE_LAYOUT_STYLES} prints nothing in WordPress 7.1:
 * the base layout rules are part of {@link #STYLES} and limited by {@link StylesheetOptions#baseLayoutStyles()}.
 */
public enum StylesheetType {
    /** The preset and custom CSS variables of every settings node. */
    VARIABLES("variables"),
    /** The root layout rules, then the rules of every style node. */
    STYLES("styles"),
    /** The preset classes of every settings node. */
    PRESETS("presets"),
    /** A former type that prints nothing. */
    BASE_LAYOUT_STYLES("base-layout-styles"),
    /** The root {@code styles.css}, as it is. */
    CUSTOM_CSS("custom-css");

    private final String key;

    StylesheetType(String key) {
        this.key = key;
    }

    /** WordPress's name of the type. */
    public String key() {
        return key;
    }
}
