package org.quarkword.theme;

import java.util.List;
import java.util.Optional;
import org.quarkword.core.PostId;

/**
 * One block template of the active theme, as WordPress's {@code get_block_templates} builds it for resolution: a
 * published {@code wp_template} post of the theme, or a template file of the theme or of its parent.
 *
 * @param id {@code {stylesheet}//{slug}}, with the active theme's stylesheet
 * @param theme the active theme's stylesheet, for a file of its parent and for a row stored under the name the theme
 *     declares itself compatible with alike
 * @param slug the template's slug: a row's stored slug, or a file's path below its templates folder without
 *     {@code .html}
 * @param source {@code custom} for a database row, {@code theme} for a file
 * @param wpId the row's post id; empty for a file
 * @param hasThemeFile for a row, whether the theme or its parent has a template file of the same slug; true for a file
 * @param isCustom false for WordPress's default template types, and for a row the Site Editor made from one of its
 *     suggestions (its first {@code is_wp_suggestion} value is not empty in PHP's sense)
 * @param title a file's title (the default type's title, else its {@code customTemplates} title, else the slug); a
 *     row's post title, or, when that is empty ({@code ""} or {@code "0"}) or the slug and the row has no excerpt, the
 *     title WordPress derives for a slug of the hierarchy ({@code Post: First post}, {@code Page: About},
 *     {@code Author: Jane Doe}, {@code Category: News}, {@code Not found: Page (nosuch)},
 *     {@code Deleted author: nosuch}), derived once when the template is built
 * @param postTypes the post types of the slug's {@code customTemplates} entry: for a file, and for a row with a file
 *     of its slug; empty otherwise
 * @param content the block markup after WordPress's block-hooks pass for templates
 * @param file a file template's file, or a row's file of the same slug when it has one: the raw markup to fall back on
 */
public record BlockTemplate(
        String id,
        String theme,
        String slug,
        String source,
        Optional<PostId> wpId,
        boolean hasThemeFile,
        boolean isCustom,
        String title,
        List<String> postTypes,
        String content,
        Optional<ThemeFile> file) {

    /** A database template. */
    public static final String CUSTOM = "custom";

    /** A theme's template file. */
    public static final String THEME = "theme";

    /** Copies the post types; absent optionals become empty. */
    public BlockTemplate {
        wpId = wpId == null ? Optional.empty() : wpId;
        postTypes = postTypes == null ? List.of() : List.copyOf(postTypes);
        file = file == null ? Optional.empty() : file;
    }
}
