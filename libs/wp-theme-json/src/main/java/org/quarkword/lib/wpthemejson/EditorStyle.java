package org.quarkword.lib.wpthemejson;

import java.util.Objects;

/**
 * One entry of the block editor settings' {@code styles} list.
 *
 * @param css the stylesheet text
 * @param type the entry's {@code __unstableType}: {@code presets}, {@code theme} or {@code user}
 * @param isGlobalStyles the entry's {@code isGlobalStyles} flag
 */
public record EditorStyle(String css, String type, boolean isGlobalStyles) {

    public EditorStyle {
        Objects.requireNonNull(css, "css");
        Objects.requireNonNull(type, "type");
    }
}
