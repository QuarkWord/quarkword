package org.quarkword.core.theme;

import java.util.List;
import java.util.Optional;
import org.quarkword.core.PostId;

/**
 * The block templates and template parts of the current site's active theme, as the block editor's REST routes read
 * them. Core's default answers none; a theme module replaces it.
 */
public interface BlockTemplatesView {

    /**
     * WordPress's {@code get_block_templates(array(), type)}: {@code type} is {@code wp_template} or
     * {@code wp_template_part}.
     */
    List<TemplateView> templates(String type);

    /** WordPress's {@code get_block_template(id, type)}. */
    Optional<TemplateView> template(String id, String type);

    /**
     * One template as WordPress's {@code WP_Block_Template} holds it.
     *
     * @param id {@code <theme>//<slug>}
     * @param theme the stylesheet the template belongs to
     * @param slug the template's slug
     * @param type {@code wp_template} or {@code wp_template_part}
     * @param source {@code theme}, {@code plugin} or {@code custom}
     * @param wpId the post that stores the template, when one does
     * @param hasThemeFile whether the theme ships a file for it
     * @param title the template's title
     * @param content the template's block markup
     */
    record TemplateView(
            String id,
            String theme,
            String slug,
            String type,
            String source,
            Optional<PostId> wpId,
            boolean hasThemeFile,
            String title,
            String content) {}
}
