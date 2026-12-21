package org.quarkword.taxonomy;

import java.util.Optional;
import org.quarkword.core.PostId;

/**
 * Existence reads of the posts a theme owns through its {@code wp_theme} term (global styles, templates, template
 * parts), on the current site, whoever asks: they check no capability and give ids only, so a caller learns that a
 * post exists without reading it.
 */
public interface ThemeTermPosts {

    /**
     * The newest published post of {@code postType} on the current site whose {@code wp_theme} term is named
     * {@code stylesheet} exactly: case and accents count, so {@code QWA-Block} and {@code qwa-block\u00e9} never find the
     * posts of {@code qwa-block}. The newest is the latest post date, the highest id among equal dates. Empty when
     * there is none, for a {@code null} or empty name, and without a resolved site.
     */
    Optional<PostId> newestPublished(String postType, String stylesheet);
}
