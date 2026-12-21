package org.quarkword.taxonomy;

import java.time.Instant;
import java.util.List;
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

    /**
     * WordPress's database read of {@code get_block_templates} for a list of slugs: the published posts of
     * {@code postType} on the current site whose {@code wp_theme} term is named, exactly, one of {@code themes} (a post
     * with several terms matches through any of them) and whose stored slug is, exactly, one of {@code slugs} once each
     * is sanitized as WordPress sanitizes the slugs of a {@code post_name__in} query (a block's {@code HEADER} asks for
     * {@code header}), repeats removed. Case, accents and trailing spaces of the stored names and slugs count on every
     * database. The newest post date first, the lower id first among equal dates; at most {@code limit} rows. The
     * caller passes the limit: WordPress's is the number of distinct asked slugs, counted before sanitising
     * ({@code HEADER} and {@code header} count 2), so a crowd of newer rows of one slug can hide another slug's row.
     * Whoever asks: no capability is checked and no content comes back, as for the template loader. Empty for an empty or
     * {@code null} theme or slug list, a limit below 1, and without a resolved site; a {@code null}, empty or overlong
     * name, a name with a NUL character, and a slug that is still overlong or holds a lone surrogate once sanitized,
     * finds nothing.
     */
    List<ThemeTermPost> templates(String postType, List<String> themes, List<String> slugs, int limit);

    /**
     * {@code get_block_templates} without a slug list, its database half: every published post of {@code postType} on
     * the current site whose {@code wp_theme} term is named, exactly, one of {@code themes}, the newest first, the lower
     * id first among equal dates, with no limit (WordPress lists them all). Empty for an empty or {@code null} theme
     * list and without a resolved site.
     */
    List<ThemeTermPost> templates(String postType, List<String> themes);

    /**
     * One post of a {@code templates} read: its id, its stored slug, the theme name it matched (the first in the asked order
     * when it matched several) and its post date (GMT).
     */
    record ThemeTermPost(PostId id, String slug, String theme, Instant date) {}
}
