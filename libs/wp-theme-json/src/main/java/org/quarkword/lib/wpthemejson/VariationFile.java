package org.quarkword.lib.wpthemejson;

import java.util.Objects;

/**
 * One file of a theme's {@code styles/} folder as the caller read it.
 *
 * @param path the file's path below {@code styles/}, folders separated by {@code /} ({@code blocks/card.json})
 * @param text the file's text
 */
public record VariationFile(String path, String text) {

    public VariationFile {
        Objects.requireNonNull(path, "path");
        Objects.requireNonNull(text, "text");
    }
}
