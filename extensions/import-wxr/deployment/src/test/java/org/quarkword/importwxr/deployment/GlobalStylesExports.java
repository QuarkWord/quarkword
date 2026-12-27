package org.quarkword.importwxr.deployment;

import org.quarkword.importwxr.ImportSource;

/** An export holding one site's user global styles, for the global styles import tests. */
final class GlobalStylesExports {

    /**
     * The exported styles, as an export holds them: a palette colour that ends a CSS rule, a script URL as background,
     * custom CSS that closes the style element, a registered block's colour.
     */
    static final String STYLES = "{\"version\":3,\"isGlobalStylesUserThemeJSON\":true,\"settings\":{\"color\":"
            + "{\"palette\":{\"custom\":[{\"slug\":\"bad\",\"color\":\"red;}body{background:red\",\"name\":\"Bad\"},"
            + "{\"slug\":\"ok\",\"color\":\"#00ff00\",\"name\":\"Ok\"}]}}},\"styles\":{\"color\":{\"background\":"
            + "\"url(javascript:alert(1))\",\"text\":\"#0000ff\"},\"css\":\"body{color:red}</style><script>alert(1)"
            + "</script>\",\"blocks\":{\"core/paragraph\":{\"color\":{\"text\":\"#010101\"}}}}}";

    private GlobalStylesExports() {}

    /** An export of one published global styles post, id 500, under the {@code wp_theme} term {@code stylesheet}. */
    static ImportSource styles(String stylesheet) {
        return ItemWorld.export(
                "http://styles.example.test",
                ItemWorld.item(
                        500L,
                        "wp_global_styles",
                        "publish",
                        "Custom Styles",
                        STYLES,
                        ItemWorld.term("wp_theme", stylesheet, stylesheet)));
    }
}
