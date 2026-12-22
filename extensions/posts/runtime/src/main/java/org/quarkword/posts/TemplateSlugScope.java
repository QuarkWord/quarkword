package org.quarkword.posts;

import java.util.Optional;
import org.quarkword.core.PostId;

/**
 * WordPress's slug check for templates and template parts ({@code wp_template}, {@code wp_template_part}): a slug is
 * unique among the posts of its type under one theme, not among every post of the type. The posts module asks this
 * scope for every such post whose status takes a unique slug (draft, pending and auto-draft posts keep theirs), and
 * adds {@code -2}, {@code -3}, and so on to a taken slug within 200 bytes. Feed names are never refused here, as in
 * WordPress. The default scope, used when no module knows themes, checks the type alone, as for any other type.
 */
public interface TemplateSlugScope {

    /**
     * The theme a slug check uses. On insert it is the theme the caller names ({@link PostChanges#templateTheme}),
     * else the current site's active stylesheet. On update it is the name of the post's first {@code wp_theme} term,
     * by name, else the active stylesheet.
     *
     * @param post the post being saved; empty on insert
     * @param callerTheme the theme the caller will give a new post; empty when not given
     */
    String theme(Optional<PostId> post, Optional<String> callerTheme);

    /**
     * Whether a post of {@code type} other than {@code exclude}, under a {@code wp_theme} term named exactly
     * {@code theme}, has exactly {@code slug} on the current site, among the posts WordPress's query sees: published
     * ones, and private ones the caller may read.
     *
     * @param locking whether the lookup takes share locks (a write), or reads without waiting for writers
     */
    boolean taken(String slug, String type, String theme, Optional<PostId> exclude, boolean locking);
}
