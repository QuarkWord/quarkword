package org.quarkword.theme.runtime;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * One installed theme as the build indexed it.
 *
 * @param stylesheet the theme's directory name under its theme root ({@code group/theme} for a theme in a group)
 * @param template the stylesheet of its parent theme, or its own stylesheet when it has none
 * @param rawHeaders the {@code style.css} header values as written, keyed as {@link ThemeHeaderValues#STYLE_HEADERS}
 * @param jar whether the theme is packaged on the class path (else it is a directory on disk)
 * @param location the class path prefix of the theme ({@code META-INF/quarkword/themes/<stylesheet>}), or the absolute
 *     directory of a theme on disk
 * @param files every indexed file, relative to the theme with {@code /} between names, sorted by their UTF-8 bytes
 * @param sizes the size in bytes of each file of {@code files}, in the same order
 * @param templatesFolder {@code templates}, or {@code block-templates} for a theme using the old folder names
 * @param partsFolder {@code parts}, or {@code block-template-parts} for a theme using the old folder names
 * @param blockTheme whether the theme, or its parent, has a block template {@code index.html}
 * @param themeJson the text of the theme's own {@code theme.json}
 * @param declaration the text of the theme's own {@code quarkword-theme.json}
 * @param screenshot the file name of the theme's own screenshot
 */
public record RecordedTheme(
        String stylesheet,
        String template,
        Map<String, String> rawHeaders,
        boolean jar,
        String location,
        List<String> files,
        List<Long> sizes,
        String templatesFolder,
        String partsFolder,
        boolean blockTheme,
        Optional<String> themeJson,
        Optional<String> declaration,
        Optional<String> screenshot) {

    public RecordedTheme {
        rawHeaders = Collections.unmodifiableMap(new LinkedHashMap<>(rawHeaders));
        files = List.copyOf(files);
        sizes = List.copyOf(sizes);
        if (files.size() != sizes.size()) {
            throw new IllegalArgumentException("one size per file");
        }
    }
}
