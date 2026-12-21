package org.quarkword.coreblocks.runtime.blocks;

import io.quarkus.security.ForbiddenException;
import io.quarkus.security.UnauthorizedException;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import org.quarkword.blocksrender.BlockRenders;
import org.quarkword.blocksrender.TemplatePartFiles;
import org.quarkword.posts.PostSnapshot;
import org.quarkword.posts.Posts;
import org.quarkword.taxonomy.TermSnapshot;
import org.quarkword.taxonomy.Terms;
import org.quarkword.taxonomy.ThemeTermPosts;
import org.quarkword.taxonomy.ThemeTermPosts.ThemeTermPost;

/**
 * The template part lookup of WordPress's template-part block: a published database part of the theme first, then the
 * theme's file part, each with its content after the block-hooks pass WordPress runs when it reads a part, and its
 * area.
 */
final class TemplateParts {

    /** The area of a part without one, and of a part whose area is not one of {@link #areaTag}'s. */
    static final String UNCATEGORIZED = "uncategorized";

    private TemplateParts() {}

    /** A template part's content and area. */
    record Part(String content, String area) {

        Part {
            Objects.requireNonNull(content, "content");
            Objects.requireNonNull(area, "area");
        }
    }

    /**
     * The services the lookup reads, and {@code themes}: the {@code wp_theme} term names whose database parts are the
     * active theme's (see {@link #themeNames}).
     */
    record Sources(
            Posts posts,
            Terms terms,
            ThemeTermPosts themePosts,
            TemplatePartFiles files,
            BlockRenders renders,
            List<String> themes) {

        Sources {
            Objects.requireNonNull(posts, "posts");
            Objects.requireNonNull(terms, "terms");
            Objects.requireNonNull(themePosts, "themePosts");
            Objects.requireNonNull(files, "files");
            Objects.requireNonNull(renders, "renders");
            themes = List.copyOf(themes);
        }

        /** The same services, reading the database parts stored under {@code names}. */
        Sources withThemes(List<String> names) {
            return new Sources(posts, terms, themePosts, files, renders, names);
        }
    }

    /**
     * The {@code wp_theme} term names whose database parts are the active theme's: its stylesheet, then the stylesheet
     * it declares itself compatible with, when it declares one other than its own.
     */
    static List<String> themeNames(String stylesheet, Optional<String> compatibleWith) {
        return compatibleWith
                .filter(name -> !name.isEmpty() && !name.equals(stylesheet))
                .map(name -> List.of(stylesheet, name))
                .orElseGet(() -> List.of(stylesheet));
    }

    /**
     * Whether a block's {@code theme} names the active theme: the stylesheet, or the stylesheet the theme declares
     * itself compatible with, each exactly.
     */
    static boolean namesActiveTheme(String theme, String stylesheet, Optional<String> compatibleWith) {
        return themeNames(stylesheet, compatibleWith).contains(theme);
    }

    /**
     * The part {@code slug} of {@code theme}, the active stylesheet, as the block resolves it:
     *
     * <ul>
     *   <li>the newest published {@code wp_template_part} (the one stored first among equal dates) whose stored slug is
     *       exactly {@code slug} once sanitized as WordPress sanitizes the slugs of a query ({@code ../header},
     *       {@code HEADER} and {@code " header "} all name {@code header}) and whose {@code wp_theme} term is named
     *       exactly one of the source's {@code themes} (by name, whatever the term's slug), read as the viewer reads
     *       posts: its content after the block-hooks pass for the part, and the name of its first
     *       {@code wp_template_part_area} term (none: uncategorized);
     *   <li>else, when {@code slug} is not empty and passes WordPress's {@code validate_file}, the theme's file part,
     *       its content after the block-hooks pass without a post.
     * </ul>
     *
     * Empty when neither has it. A draft, pending, private or trashed database part is never used.
     */
    static Optional<Part> find(String theme, String slug, Sources sources) {
        Objects.requireNonNull(theme, "theme");
        Objects.requireNonNull(slug, "slug");
        Optional<Part> stored = stored(slug, sources);
        if (stored.isPresent()) {
            return stored;
        }
        if (slug.isEmpty() || validateFile(slug) != 0) {
            return Optional.empty();
        }
        return sources.files()
                .find(theme, slug)
                .map(file -> new Part(
                        sources.renders().applyBlockHooksToTemplatePart(file.content(), Optional.empty()),
                        file.area()));
    }

    /**
     * The newest published database part {@code slug} of the source's themes, as {@link #find} describes it; empty
     * when there is none, or when the viewer may not read it or its terms (as absent for this viewer, as
     * {@code RenderScope.post} reads a post it may not read).
     */
    private static Optional<Part> stored(String slug, Sources sources) {
        try {
            // WordPress asks for one row: as many as the slugs asked, counted before sanitizing
            List<ThemeTermPost> rows =
                    sources.themePosts().templates("wp_template_part", sources.themes(), List.of(slug), 1);
            if (rows.isEmpty()) {
                return Optional.empty();
            }
            Optional<PostSnapshot> found = sources.posts().find(rows.get(0).id());
            if (found.isEmpty()) {
                return Optional.empty();
            }
            PostSnapshot part = found.get();
            List<TermSnapshot> areas = sources.terms().templateTerms(part.id(), "wp_template_part_area");
            String area = areas.isEmpty() ? UNCATEGORIZED : areas.get(0).name();
            return Optional.of(
                    new Part(sources.renders().applyBlockHooksToTemplatePart(part.content(), Optional.of(part)), area));
        } catch (UnauthorizedException | ForbiddenException refused) {
            return Optional.empty();
        }
    }

    /**
     * The area WordPress renders a part of area {@code area} as: one of {@code uncategorized}, {@code header},
     * {@code footer} and {@code navigation-overlay}, compared exactly; anything else is {@code uncategorized}.
     */
    static String knownArea(String area) {
        return switch (area) {
            case "header", "footer", "navigation-overlay" -> area;
            default -> UNCATEGORIZED;
        };
    }

    /**
     * The tag of a known area, as WordPress's {@code get_allowed_block_template_part_areas()} gives it: {@code header}
     * and {@code footer} for those areas, {@code div} for the others.
     */
    static String areaTag(String area) {
        return switch (area) {
            case "header" -> "header";
            case "footer" -> "footer";
            default -> "div";
        };
    }

    /**
     * WordPress's {@code tag_escape}: every character outside {@code a-z A-Z 0-9 - _ :} removed, then the ASCII
     * letters in lower case. Linear in the text.
     */
    static String tagEscape(String text) {
        StringBuilder out = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c >= 'A' && c <= 'Z') {
                out.append((char) (c + ('a' - 'A')));
            } else if ((c >= 'a' && c <= 'z') || (c >= '0' && c <= '9') || c == '-' || c == '_' || c == ':') {
                out.append(c);
            }
        }
        return out.toString();
    }

    /**
     * WordPress's {@code validate_file(path)} without an allowed list, on the path as {@code wp_normalize_path} gives
     * it (backslashes as slashes; a run of slashes after a character other than a line feed as one slash, so a leading
     * {@code //} stays): 1 for {@code ../} alone, for more than one {@code ../}, and
     * for a {@code ../} anywhere but at the end; 2 for a {@code :} as the second character (a Windows drive); else 0
     * (the empty path included). Linear in the path.
     */
    static int validateFile(String path) {
        // wp_normalize_path: backslashes as slashes, and (?<=.)/+ as one slash: a run after a character other than a
        // line feed becomes one slash; a run at the start or after a line feed keeps its first slash, and the rest of
        // it (which follows that slash) becomes one more
        StringBuilder collapsed = new StringBuilder(path.length());
        int run = 0;
        boolean folds = false;
        for (int i = 0; i < path.length(); i++) {
            char c = path.charAt(i) == '\\' ? '/' : path.charAt(i);
            if (c != '/') {
                run = 0;
                collapsed.append(c);
                continue;
            }
            if (run == 0) {
                folds = i > 0 && path.charAt(i - 1) != '\n';
            }
            run++;
            if (run == 1 || (run == 2 && !folds)) {
                collapsed.append('/');
            }
        }
        String normalized = collapsed.toString();
        if (normalized.equals("../")) {
            return 1;
        }
        int first = normalized.indexOf("../");
        if (first >= 0 && (normalized.indexOf("../", first + 1) >= 0 || !normalized.endsWith("../"))) {
            return 1;
        }
        if (normalized.length() > 1 && normalized.charAt(1) == ':') {
            return 2;
        }
        return 0;
    }
}
