package org.quarkword.globalstyles.runtime;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Supplier;
import org.quarkword.lib.wpthemejson.GlobalStylesFilter;
import org.quarkword.lib.wpthemejson.ThemeJsonEnvironment;
import org.quarkword.posts.GlobalStylesSaveFilter;
import org.quarkword.posts.SaveFilters;

/**
 * WordPress's global styles content filter on the filtered saves of every post type, with the block types and block
 * styles of the current site's active theme. A caller whose custom CSS is stripped loses the styles' {@code css} too;
 * one whose custom CSS is kept keeps every node that holds a {@code css} value as given, as WordPress does for a user
 * with {@code edit_css}. Nothing is resolved or cached for the site: the filter needs the theme's data only, and only
 * for a content that can decode to user global styles (one whose first character after JSON white space is
 * <code>{</code>); any other content is returned as it is without looking at the theme, as WordPress leaves it.
 */
@ApplicationScoped
public class GlobalStylesPostFilter implements GlobalStylesSaveFilter {

    private final Supplier<ThemeJsonEnvironment> environment;

    @Inject
    public GlobalStylesPostFilter(GlobalStylesResolver resolver) {
        this(() -> resolver.activeBundle().environment());
    }

    /** A filter reading the active theme's environment from {@code environment}, only when a content needs it. */
    GlobalStylesPostFilter(Supplier<ThemeJsonEnvironment> environment) {
        this.environment = Objects.requireNonNull(environment, "environment");
    }

    @Override
    public boolean present() {
        return true;
    }

    @Override
    public Optional<String> filter(String content, SaveFilters filters) {
        Objects.requireNonNull(content, "content");
        Objects.requireNonNull(filters, "filters");
        if (!startsAnObject(content)) {
            // PHP's json_decode gives no array holding the user global styles flag for it: kept as it is
            return Optional.of(content);
        }
        return GlobalStylesFilter.filter(environment.get(), content, !filters.stripCustomCss());
    }

    /** Whether the first character after JSON white space (space, tab, line feed, return) is <code>{</code>. */
    static boolean startsAnObject(String content) {
        for (int i = 0; i < content.length(); i++) {
            char c = content.charAt(i);
            if (c != ' ' && c != '\t' && c != '\n' && c != '\r') {
                return c == '{';
            }
        }
        return false;
    }
}
