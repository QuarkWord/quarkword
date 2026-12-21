package org.quarkword.blocksrender;

import java.util.Objects;
import java.util.Optional;

/**
 * The template parts a theme ships as files, as the template-part block reads them when no database part matches:
 * WordPress's {@code get_block_file_template(theme + "//" + slug, "wp_template_part")}. The theme module answers it;
 * without that module the default bean answers empty for every part, so a part with no database row renders as a
 * missing part does. Implementations are application-scoped beans and answer for the current site's active theme.
 */
public interface TemplatePartFiles {

    /**
     * The file part {@code slug} of {@code theme}: the file half of {@code get_block_file_template}. Its content and
     * its area (from the theme's {@code theme.json} {@code templateParts}, else {@code uncategorized}). Empty when
     * {@code theme} is not the active stylesheet or the theme has no such file. The name is resolved as the file system
     * resolves it, inside the theme's parts folder, so {@code sub/../header} can name {@code header}; WordPress's
     * {@code validate_file}, which refuses such a name, is the template-part block's check, made before it asks.
     */
    Optional<FilePart> find(String theme, String slug);

    /**
     * A theme's template part file: its block markup as the file stores it, before any block-hooks pass (the
     * template-part block runs {@code BlockRenders.applyBlockHooksToTemplatePart} over it, as over a database part's
     * content), and its area.
     */
    record FilePart(String content, String area) {

        public FilePart {
            Objects.requireNonNull(content, "content");
            Objects.requireNonNull(area, "area");
        }
    }
}
