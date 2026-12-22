package org.quarkword.theme.runtime;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import org.quarkword.core.PostTypeDefinition;
import org.quarkword.core.theme.PageTemplateCatalog;
import org.quarkword.posts.PostTypes;
import org.quarkword.theme.ActiveThemeView;
import org.quarkword.theme.BlockTemplate;
import org.quarkword.theme.BlockTemplates;
import org.quarkword.theme.InstalledTheme;
import org.quarkword.theme.ThemeJsonLists.CustomTemplateEntry;
import org.quarkword.theme.ThemeRegistry;
import org.quarkword.theme.runtime.QuteTemplateHeaders.QuteTemplate;

/**
 * The page templates of the current site's active theme, as WordPress's {@code get_page_templates} lists them: first
 * the Qute templates with a {@code Template Name} header offered to the post type, the theme's, then its parent's for
 * paths the theme has no Qute file at; then, for a public post type, every custom block template the theme's
 * {@code customTemplates} entry does not keep from that type. A custom block template is neither one of WordPress's
 * default template types nor a row the Site Editor made from one of its suggestions ({@code is_wp_suggestion} not
 * empty in PHP's sense). The active theme and the database templates are read on every call; the Qute headers once
 * per installed theme.
 */
@ApplicationScoped
public class ThemePageTemplates implements PageTemplateCatalog {

    private final ThemeRegistry registry;
    private final QuteTemplateHeaders headers;
    private final BlockTemplates blockTemplates;
    private final PostTypes postTypes;

    @Inject
    public ThemePageTemplates(
            ThemeRegistry registry, QuteTemplateHeaders headers, BlockTemplates blockTemplates, PostTypes postTypes) {
        this.registry = registry;
        this.headers = headers;
        this.blockTemplates = blockTemplates;
        this.postTypes = postTypes;
    }

    @Override
    public Map<String, String> pageTemplates(String postType) {
        if (postType == null) {
            return Map.of();
        }
        ActiveThemeView view = registry.active();
        Map<String, String> offered = new LinkedHashMap<>();
        Set<String> paths = new HashSet<>();
        for (InstalledTheme theme : view.chain()) {
            for (QuteTemplate template : headers.of(theme)) {
                // the theme's own file hides its parent's of the same path, with or without a header
                if (paths.add(template.key()) && template.offeredTo(postType)) {
                    offered.put(template.key(), template.name());
                }
            }
        }
        if (isPublic(postType)) {
            Map<String, CustomTemplateEntry> custom = view.themeJsonLists().customTemplates();
            for (BlockTemplate template : blockTemplates.all()) {
                if (!template.isCustom()) {
                    continue;
                }
                // the post types of the slug's entry hold for a template with a theme file; an empty list keeps it
                // from every type
                CustomTemplateEntry entry = template.hasThemeFile() ? custom.get(template.slug()) : null;
                if (entry != null && !entry.postTypes().contains(postType)) {
                    continue;
                }
                // a same key keeps its place and takes the block template's title, as a PHP array does
                offered.put(template.slug(), template.title());
            }
        }
        return Collections.unmodifiableMap(offered);
    }

    private boolean isPublic(String postType) {
        return postTypes.find(postType).map(PostTypeDefinition::publicly).orElse(false);
    }
}
