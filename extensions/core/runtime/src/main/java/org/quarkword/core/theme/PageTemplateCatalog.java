package org.quarkword.core.theme;

import java.util.Map;

/**
 * The page templates the current site's active theme offers, as WordPress's {@code get_page_templates} lists them.
 * Core's default offers none; a theme module offers its theme's.
 */
public interface PageTemplateCatalog {

    /**
     * WordPress's {@code get_page_templates(null, postType)}: each template's key (the value a post's
     * {@code _wp_page_template} takes) to its title, in WordPress's order. A theme module lists its Qute templates
     * with a {@code Template Name} header first (the theme's, then its parent's), each keyed as the PHP file it stands
     * for ({@code page-templates/full.php}); then the block custom templates in {@code get_block_templates} order,
     * keyed by slug, a block template taking the place of a Qute template with the same key. Empty for a {@code null}
     * post type; never throws.
     */
    Map<String, String> pageTemplates(String postType);
}
