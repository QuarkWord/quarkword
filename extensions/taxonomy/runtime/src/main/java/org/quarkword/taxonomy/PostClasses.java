package org.quarkword.taxonomy;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import org.quarkword.core.PostId;
import org.quarkword.lib.wpformatting.Formatting;
import org.quarkword.lib.wpkses.Kses;
import org.quarkword.posts.PostSnapshot;

/**
 * WordPress's {@code get_post_class(extra, post)} as post-template's items print it, in this order:
 *
 * <ol>
 *   <li>the extra classes, each attribute-escaped;
 *   <li>{@code post-<id>}, {@code <type>}, {@code type-<type>} and {@code status-<status>};
 *   <li>for a type that supports post formats, {@code format-<slug>} (the post's {@code post_format} term without its
 *       {@code post-format-} prefix, through {@code sanitize_html_class}), or {@code format-standard} without one (or
 *       for a slug PHP reads as false: empty or {@code 0});
 *   <li>{@code post-password-required} while the viewer has not given the post's password, else
 *       {@code post-password-protected} for a post that has one;
 *   <li>{@code has-post-thumbnail} when the theme supports {@code post-thumbnails}, the post has a thumbnail id (the
 *       attachment need not exist), no password is required, and {@code is_attachment(post)} does not hold: on an
 *       attachment's page, a post one of whose fields names that attachment ({@link #namedBy}) has none;
 *   <li>{@code sticky} for a sticky post while the main query is the home page and not a later page of it;
 *   <li>{@code hentry};
 *   <li>a class per term of each public taxonomy of the type, the taxonomies in registration order
 *       ({@code post_format} included) and the terms in their order: {@code tag-<c>} for {@code post_tag}, and
 *       {@code sanitize_html_class("<taxonomy>-<c>")} otherwise, where {@code <c>} is the slug through
 *       {@code sanitize_html_class}, or the term id when that is empty, numeric in PHP's sense, or empty or
 *       {@code 0} once its dashes are trimmed (so a slug of percent-encoded non-ASCII letters, {@code 77},
 *       {@code 1e3} or {@code -0-} gives the id); a term whose slug PHP reads as empty ({@code ""} or {@code 0})
 *       gives none.
 * </ol>
 *
 * A class given twice is kept once, at its first place. The values follow php runs of WordPress 7.1.3. Shared by the
 * blocks that print post items (post-template) and the theme layer; {@link Facts} carries what depends on the site,
 * the theme and the request.
 */
public final class PostClasses {

    /** What the classes read besides the post and its terms: the site's, the theme's and the request's answers. */
    public interface Facts {

        /** {@code post_type_supports(type, 'post-formats')}. */
        boolean supportsFormats(String type);

        /** The public taxonomies the type has, in registration order. */
        List<String> publicTaxonomies(String type);

        /** {@code post_password_required(post)} for the request's viewer. */
        boolean passwordRequired(PostSnapshot post);

        /** {@code current_theme_supports('post-thumbnails')}. */
        boolean themeSupportsThumbnails();

        /** {@code get_post_thumbnail_id(post)}: 0 without one. */
        long thumbnailId(PostId post);

        /** {@code is_sticky(post) && is_home() && ! is_paged()}. */
        boolean stickyShown(PostId post);

        /**
         * {@code is_attachment(post)}: the request is an attachment's page and that attachment's id, title or slug is
         * one of the post's field values ({@link #namedBy}).
         */
        boolean isAttachment(PostSnapshot post);
    }

    private static final DateTimeFormatter MYSQL_DATE = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    /**
     * Whether WordPress's {@code is_attachment(post)} holds for {@code post} on the page of {@code queried}: the
     * queried attachment's id (as text), title or slug equals, as text, one of the post's field values (its id, author,
     * dates, content, title, excerpt, statuses, password, slug, the empty {@code to_ping}, {@code pinged} and
     * {@code post_content_filtered}, parent, guid, menu order, type, mime type, comment count and {@code raw} filter).
     * So an untitled attachment's page matches every post, through the empty fields, as php runs of WordPress show.
     * {@code mimeType} is the post's {@code post_mime_type} ({@code ""} for a post that is not an attachment).
     */
    public static boolean namedBy(PostSnapshot queried, PostSnapshot post, ZoneId zone, String mimeType) {
        Set<String> values = new HashSet<>(fieldValues(post, zone, mimeType));
        return values.contains(Long.toString(queried.id().value()))
                || values.contains(queried.title())
                || values.contains(queried.slug());
    }

    /**
     * The post's {@code WP_Post} field values as {@code strval} gives them, with {@code mimeType} as its
     * {@code post_mime_type}. The comment count is always {@code 0}: QuarkWord stores no comments (the import skips
     * them).
     */
    public static List<String> fieldValues(PostSnapshot post, ZoneId zone, String mimeType) {
        String never = "0000-00-00 00:00:00";
        return List.of(
                Long.toString(post.id().value()),
                post.author().map(user -> Long.toString(user.value())).orElse("0"),
                MYSQL_DATE.format(post.localDate(zone)),
                post.publishedAt()
                        .map(at -> MYSQL_DATE.format(LocalDateTime.ofInstant(at, ZoneOffset.UTC)))
                        .orElse(never),
                post.content(),
                post.title(),
                post.excerpt(),
                post.status(),
                post.commentStatus(),
                post.pingStatus(),
                post.password(),
                post.slug(),
                "",
                "",
                MYSQL_DATE.format(post.localModified(zone)),
                MYSQL_DATE.format(LocalDateTime.ofInstant(post.modifiedAt(), ZoneOffset.UTC)),
                "",
                post.parent().map(parent -> Long.toString(parent.value())).orElse("0"),
                post.guid(),
                Integer.toString(post.menuOrder()),
                post.type(),
                mimeType,
                "0",
                "raw");
    }

    private static final String FORMAT_PREFIX = "post-format-";

    private PostClasses() {}

    /**
     * The classes of {@code post}, as listed above. {@code terms} gives the post's terms of a taxonomy, in WordPress's
     * order (by name); {@code facts} answers the rest.
     */
    public static List<String> classes(
            PostSnapshot post, List<String> extra, Function<String, List<TermSnapshot>> terms, Facts facts) {
        Objects.requireNonNull(post, "post");
        Objects.requireNonNull(extra, "extra");
        Objects.requireNonNull(terms, "terms");
        Objects.requireNonNull(facts, "facts");
        LinkedHashSet<String> classes = new LinkedHashSet<>();
        for (String one : extra) {
            classes.add(Kses.escAttr(one));
        }
        classes.add("post-" + post.id().value());
        classes.add(post.type());
        classes.add("type-" + post.type());
        classes.add("status-" + post.status());
        if (facts.supportsFormats(post.type())) {
            String format = format(terms.apply("post_format"));
            classes.add("format-"
                    + (format.isEmpty() || format.equals("0") ? "standard" : Formatting.sanitizeHtmlClass(format)));
        }
        boolean passwordRequired = facts.passwordRequired(post);
        if (passwordRequired) {
            classes.add("post-password-required");
        } else if (!post.password().isEmpty()) {
            classes.add("post-password-protected");
        }
        if (facts.themeSupportsThumbnails()
                && !passwordRequired
                && !facts.isAttachment(post)
                && facts.thumbnailId(post.id()) != 0) {
            classes.add("has-post-thumbnail");
        }
        if (facts.stickyShown(post.id())) {
            classes.add("sticky");
        }
        classes.add("hentry");
        for (String taxonomy : facts.publicTaxonomies(post.type())) {
            for (TermSnapshot term : terms.apply(taxonomy)) {
                if (term.slug().isEmpty() || term.slug().equals("0")) {
                    // a slug PHP reads as empty gives no class
                    continue;
                }
                String part = termPart(term);
                if ("post_tag".equals(taxonomy)) {
                    classes.add("tag-" + part);
                } else {
                    String named = Formatting.sanitizeHtmlClass(taxonomy + "-" + part);
                    classes.add(named.isEmpty() ? taxonomy + "-" + term.id().value() : named);
                }
            }
        }
        return new ArrayList<>(classes);
    }

    /** {@code get_post_format}: the first {@code post_format} term's slug without its prefix; "" without one. */
    private static String format(List<TermSnapshot> formats) {
        if (formats.isEmpty()) {
            return "";
        }
        return formats.get(0).slug().replace(FORMAT_PREFIX, "");
    }

    /** The term's part of its class: its sanitized slug, or its id where WordPress takes the id. */
    private static String termPart(TermSnapshot term) {
        String slug = Formatting.sanitizeHtmlClass(term.slug());
        if (slug.isEmpty() || org.quarkword.core.runtime.PhpValues.isNumeric(slug) || falseWithoutDashes(slug)) {
            return Long.toString(term.id().value());
        }
        return slug;
    }

    /** PHP's falsiness of {@code trim(text, '-')}: empty or {@code 0}. */
    private static boolean falseWithoutDashes(String text) {
        int start = 0;
        int end = text.length();
        while (start < end && text.charAt(start) == '-') {
            start++;
        }
        while (end > start && text.charAt(end - 1) == '-') {
            end--;
        }
        return start == end || (end - start == 1 && text.charAt(start) == '0');
    }
}
