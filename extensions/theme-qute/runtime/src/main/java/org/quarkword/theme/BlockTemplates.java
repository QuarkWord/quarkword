package org.quarkword.theme;

import java.util.List;

/**
 * The block templates of the current site's active theme, as WordPress's {@code get_block_templates} finds them for
 * the template loader: the theme's published database templates, then its template files, then its parent's. The
 * active theme is read on every call, and the database rows are the current site's.
 */
public interface BlockTemplates {

    /**
     * WordPress's {@code get_block_templates(['slug__in' => slugs], 'wp_template')}, sorted as its template resolution
     * sorts the result: by the last position of each template's slug in {@code slugs} (a repeated slug sorts where it
     * last appears), stably.
     *
     * <ul>
     *   <li>Database rows: the published {@code wp_template} posts of the site under a {@code wp_theme} term named
     *       exactly the active stylesheet or the name the theme itself declares compatible (never its parent's
     *       declaration), whose stored slug is one of the asked slugs once each is sanitised as WordPress sanitises a
     *       {@code post_name__in} query; the newest first, the lower id first among equal dates; at most as many rows
     *       as there are distinct asked slugs, counted before sanitising, as in WordPress, so newer rows of one slug
     *       can hide another slug's row. A row whose slug is not itself in {@code slugs} sorts at position 0.
     *   <li>Then the theme's template files whose slug is, exactly, one of {@code slugs} and has no row; then its
     *       parent's, for slugs neither has. The registered templates of plugins come last in WordPress; QuarkWord
     *       has none.
     * </ul>
     *
     * Empty when the active theme does not support block templates (neither block templates nor a
     * {@code theme.json}, in the theme or its parent), and for a {@code null} or empty list. Never throws for any
     * slug.
     */
    List<BlockTemplate> find(List<String> slugs);

    /**
     * WordPress's {@code get_block_templates()} for {@code wp_template}: every published database template of the
     * active theme (as {@link #find} reads them, without a slug list or a row limit), then the theme's template files
     * without a row, then its parent's for slugs neither has. Each theme's files are listed in the order of its file
     * index (folder by folder, by the bytes of each name), where WordPress lists them in the order the directory gives.
     * Empty when the active theme does not support block templates.
     */
    List<BlockTemplate> all();
}
