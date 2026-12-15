package org.quarkword.coreblocks.runtime.blocks;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import org.quarkword.blocksrender.BlockRenders;
import org.quarkword.blocksrender.TemplatePartFiles;
import org.quarkword.posts.OrderKey;
import org.quarkword.posts.PostQuery;
import org.quarkword.posts.PostSnapshot;
import org.quarkword.posts.Posts;
import org.quarkword.taxonomy.TermSnapshot;
import org.quarkword.taxonomy.Terms;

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

    /** The services the lookup reads. */
    record Sources(Posts posts, Terms terms, TemplatePartFiles files, BlockRenders renders) {

        Sources {
            Objects.requireNonNull(posts, "posts");
            Objects.requireNonNull(terms, "terms");
            Objects.requireNonNull(files, "files");
            Objects.requireNonNull(renders, "renders");
        }
    }

    /**
     * The part {@code slug} of {@code theme}, which the caller has checked is the active stylesheet, as the block
     * resolves it:
     *
     * <ul>
     *   <li>the newest published {@code wp_template_part} whose slug is {@code slug} once sanitized as a slug from a
     *       URL ({@code ../header}, {@code HEADER} and {@code " header "} all name {@code header}) and whose
     *       {@code wp_theme} term is named {@code theme} (by name, whatever the term's slug, and ignoring case, as
     *       WordPress's query on MySQL's default collation compares it), read as the viewer reads posts: its content after the block-hooks pass
     *       for the part, and the name of its first {@code wp_template_part_area} term (none: uncategorized);
     *   <li>else, when {@code slug} is not empty and passes WordPress's {@code validate_file}, the theme's file part,
     *       its content after the block-hooks pass without a post.
     * </ul>
     *
     * Empty when neither has it. A draft, pending, private or trashed database part is never used.
     */
    static Optional<Part> find(String theme, String slug, Sources sources) {
        Objects.requireNonNull(theme, "theme");
        Objects.requireNonNull(slug, "slug");
        // WordPress's query names the wp_theme term by name (its collation ignores case); the newest published part of
        // that slug whose theme
        // term is named theme is the one shown (QuarkWord keeps a slug for one post of a type, so there is one at most)
        List<PostSnapshot> found = sources.posts()
                .query(PostQuery.builder()
                        .types("wp_template_part")
                        .statuses("publish")
                        .nameIn(slug)
                        .orderBy(OrderKey.DATE, false)
                        .perPage(-1)
                        .noFoundRows(true)
                        .build())
                .posts();
        for (PostSnapshot part : found) {
            if (sources.terms().templateTerms(part.id(), "wp_theme").stream()
                    .noneMatch(term -> term.name().equalsIgnoreCase(theme))) {
                continue;
            }
            List<TermSnapshot> areas = sources.terms().templateTerms(part.id(), "wp_template_part_area");
            String area = areas.isEmpty() ? UNCATEGORIZED : areas.get(0).name();
            return Optional.of(
                    new Part(sources.renders().applyBlockHooksToTemplatePart(part.content(), Optional.of(part)), area));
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
    /**
     * WordPress's {@code validate_file(path)} without an allowed list, on the path as {@code wp_normalize_path} gives
     * it (backslashes as slashes; a run of slashes after a character other than a line feed as one slash, so a leading
     * {@code //} stays): 1 for {@code ../} alone, for more than one {@code ../}, and
     * for a {@code ../} anywhere but at the end; 2 for a {@code :} as the second character (a Windows drive); else 0
     * (the empty path included). Linear in the path.
     */
    /**
     * Whether the slash at {@code i} of {@code path} (backslashes counting as slashes) is folded into a run: the
     * character before it is a slash, and the run starts after a character other than a line feed.
     */
    private static boolean folds(String path, int i) {
        if (i == 0 || !slash(path.charAt(i - 1))) {
            return false;
        }
        int start = i - 1;
        while (start > 0 && slash(path.charAt(start - 1))) {
            start--;
        }
        return start > 0 && path.charAt(start - 1) != '\n';
    }

    private static boolean slash(char c) {
        return c == '/' || c == '\\';
    }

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
