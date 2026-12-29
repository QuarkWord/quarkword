package org.quarkword.theme;

import java.nio.charset.StandardCharsets;
import java.util.Optional;
import java.util.Set;
import org.quarkword.theme.ThemeJsonLists.TemplatePartEntry;

/**
 * The template parts the active theme ships as files: the file half of WordPress's
 * {@code get_block_file_template(stylesheet//slug, 'wp_template_part')}.
 *
 * <p>The part {@code slug} is the file {@code {parts folder}/{slug}.html} of the theme, else of its parent, each with
 * its own parts folder ({@code parts}, or {@code block-template-parts} in a theme that uses the older names). The name
 * is resolved as the file system resolves it, over the theme's indexed files: a {@code .} or empty segment stays where
 * it is and {@code ..} goes up, each only after a folder the theme has, and the result must lie inside that theme's
 * parts folder. So {@code sub/../header} is {@code parts/header.html} when the theme has a {@code parts/sub} folder,
 * and {@code nosuch/../header}, {@code ../templates/index} and {@code sub/../../x} are nothing. A file name is matched
 * exactly ({@code HEADER} is not {@code header.html}, and {@code header.HTML} is no part). Dot-named files and folders
 * are never part of an installed theme, so {@code .hidden} is never a part, and neither is a name holding a NUL or
 * longer than the file system takes.
 *
 * <p>The area and title come from the entry of the merged {@code theme.json} {@code templateParts} named exactly
 * {@code slug}: the area when it is {@code header}, {@code footer}, {@code uncategorized} or
 * {@code navigation-overlay}, else {@code uncategorized}; the title when it is neither empty nor {@code "0"}, else the
 * slug. Without an entry the area is {@code uncategorized} and the title the slug.
 *
 * <p>Every call reads the view it is given, and the file's bytes then: nothing is kept between calls.
 */
public final class ThemeTemplateParts {

    /** The area of a part without a known one. */
    public static final String UNCATEGORIZED = "uncategorized";

    /** The areas a part's {@code theme.json} entry may give it. */
    private static final Set<String> AREAS = Set.of("header", "footer", UNCATEGORIZED, "navigation-overlay");

    private static final String SUFFIX = ".html";

    private ThemeTemplateParts() {}

    /**
     * The file part {@code slug} of the theme {@code view} shows: its own file, else its parent's. Empty when neither
     * has the file, or when {@code view} or {@code slug} is null. Never throws for any slug.
     */
    public static Optional<PartFile> file(ActiveThemeView view, String slug) {
        if (view == null || slug == null) {
            return Optional.empty();
        }
        for (InstalledTheme theme : view.chain()) {
            String folder = theme.partsFolder();
            Optional<ThemeFile> file = theme.resolvedFile(folder, folder + "/" + slug + SUFFIX);
            if (file.isEmpty()) {
                continue;
            }
            Optional<PartFile> part = fromFile(view, slug, file.get(), theme);
            if (part.isPresent()) {
                return part;
            }
        }
        return Optional.empty();
    }

    /**
     * The part {@code slug} whose file is {@code file} of the theme {@code from} (the theme {@code view} shows or its
     * parent), its area and title from the merged {@code templateParts} entry: what WordPress builds for a part file
     * it lists. Empty when the file can no longer be read, or an argument is null.
     */
    public static Optional<PartFile> fromFile(ActiveThemeView view, String slug, ThemeFile file, InstalledTheme from) {
        if (view == null || slug == null || file == null || from == null) {
            return Optional.empty();
        }
        Optional<byte[]> bytes = file.read();
        if (bytes.isEmpty()) {
            // the file can no longer be read: as if it were not there
            return Optional.empty();
        }
        TemplatePartEntry entry = view.themeJsonLists().templateParts().get(slug);
        return Optional.of(new PartFile(
                slug,
                view.theme().stylesheet(),
                title(entry, slug),
                area(entry),
                new String(bytes.get(), StandardCharsets.UTF_8),
                from));
    }

    /** The entry's area when it is a known one, else {@value #UNCATEGORIZED}. */
    private static String area(TemplatePartEntry entry) {
        return entry != null && AREAS.contains(entry.area()) ? entry.area() : UNCATEGORIZED;
    }

    /** The entry's title when PHP takes it as true (neither empty nor {@code "0"}), else the slug. */
    private static String title(TemplatePartEntry entry, String slug) {
        if (entry == null || entry.title().isEmpty() || entry.title().equals("0")) {
            return slug;
        }
        return entry.title();
    }

    /**
     * One template part file of the active theme.
     *
     * @param slug the slug asked for, as given
     * @param theme the active stylesheet, also for a part read from its parent
     * @param title its title
     * @param area its area: {@code header}, {@code footer}, {@code uncategorized} or {@code navigation-overlay}
     * @param content its block markup as the file stores it (UTF-8; a byte sequence that is not UTF-8 reads as
     *     U+FFFD), before any block-hooks pass
     * @param from the theme whose file it is: the active theme or its parent
     */
    public record PartFile(String slug, String theme, String title, String area, String content, InstalledTheme from) {}
}
