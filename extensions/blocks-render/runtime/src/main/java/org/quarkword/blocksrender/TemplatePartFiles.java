package org.quarkword.blocksrender;

import java.util.Objects;
import java.util.Optional;

/**
 * The template parts a theme ships as files, as the template-part block reads them when no database part matches:
 * WordPress's {@code get_block_file_template(theme + "//" + slug, "wp_template_part")}. The theme engine answers it;
 * until one is installed the default bean answers empty for every part, so a part with no database row renders as a
 * missing part does. Implementations are application-scoped beans and answer for the current site's active theme.
 */
public interface TemplatePartFiles {

    /**
     * The file part {@code slug} of {@code theme}: its content and its area (from the theme's {@code theme.json}
     * {@code templateParts}, else {@code uncategorized}). Empty when {@code theme} is not the active stylesheet, the
     * theme has no such file, or {@code slug} fails WordPress's {@code validate_file} (a path that climbs out of the
     * parts folder, such as {@code ../header}).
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
