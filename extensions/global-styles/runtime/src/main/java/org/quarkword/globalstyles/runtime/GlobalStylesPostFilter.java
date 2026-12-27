package org.quarkword.globalstyles.runtime;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.Objects;
import java.util.Optional;
import org.quarkword.lib.wpthemejson.GlobalStylesFilter;
import org.quarkword.posts.GlobalStylesSaveFilter;
import org.quarkword.posts.SaveFilters;

/**
 * WordPress's global styles content filter on the filtered saves of every post type, with the block types and block
 * styles of the current site's active theme. A caller whose custom CSS is stripped loses the styles' {@code css} too;
 * one whose custom CSS is kept keeps every node that holds a {@code css} value as given, as WordPress does for a user
 * with {@code edit_css}. Nothing is resolved or cached for the site: the filter needs the theme's data only.
 */
@ApplicationScoped
public class GlobalStylesPostFilter implements GlobalStylesSaveFilter {

    private final GlobalStylesResolver resolver;

    @Inject
    public GlobalStylesPostFilter(GlobalStylesResolver resolver) {
        this.resolver = resolver;
    }

    @Override
    public boolean present() {
        return true;
    }

    @Override
    public Optional<String> filter(String content, SaveFilters filters) {
        Objects.requireNonNull(content, "content");
        Objects.requireNonNull(filters, "filters");
        return GlobalStylesFilter.filter(resolver.activeBundle().environment(), content, !filters.stripCustomCss());
    }
}
