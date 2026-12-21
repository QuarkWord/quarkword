package org.quarkword.theme.runtime;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.Optional;
import org.quarkword.blocksrender.TemplatePartFiles;
import org.quarkword.theme.ActiveThemeView;
import org.quarkword.theme.ThemeRegistry;
import org.quarkword.theme.ThemeTemplateParts;

/**
 * The template part files of the current site's active theme, for the template-part block: WordPress's
 * {@code get_block_file_template(theme//slug, 'wp_template_part')} when a part has no database row. It replaces
 * blocks-render's default, which knows no files. The active theme is read on every call, so each site and each request
 * sees its own; the lookup is {@link ThemeTemplateParts#file}'s.
 */
@ApplicationScoped
public class ThemeTemplatePartFiles implements TemplatePartFiles {

    private final ThemeRegistry registry;

    @Inject
    public ThemeTemplatePartFiles(ThemeRegistry registry) {
        this.registry = registry;
    }

    /**
     * The file part {@code slug} when {@code theme} is exactly the active stylesheet; empty otherwise, also when either
     * is null.
     */
    @Override
    public Optional<FilePart> find(String theme, String slug) {
        if (theme == null || slug == null) {
            return Optional.empty();
        }
        ActiveThemeView view = registry.active();
        if (!view.theme().stylesheet().equals(theme)) {
            return Optional.empty();
        }
        return ThemeTemplateParts.file(view, slug).map(part -> new FilePart(part.content(), part.area()));
    }
}
