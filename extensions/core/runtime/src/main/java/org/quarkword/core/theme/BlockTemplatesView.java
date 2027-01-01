package org.quarkword.core.theme;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import org.quarkword.core.PostId;
import org.quarkword.core.UserId;

/**
 * The block templates and template parts of the current site, as the block editor's REST routes read them:
 * WordPress's {@code get_block_templates}, {@code get_block_template}, {@code get_block_file_template}, the template
 * lookup and the template object built from a stored post. Every call reads the current site's rows and active theme.
 * Core's default answers none, as WordPress answers for a theme without templates and a site without rows; a theme
 * module replaces it.
 *
 * <p>A {@code null} argument throws {@link NullPointerException}; any text of an id, slug or prefix is answered, never
 * thrown on.
 */
public interface BlockTemplatesView {

    /** The post type of block templates. */
    String TEMPLATE = "wp_template";

    /** The post type of template parts. */
    String PART = "wp_template_part";

    /**
     * WordPress's {@code get_block_templates(query, type)}: the list the REST collection shows, {@code type} being
     * {@value #TEMPLATE} or {@value #PART} (any other type lists nothing).
     */
    List<TemplateView> templates(String type, TemplateQuery query);

    /**
     * WordPress's {@code get_block_template(id, type)}, or {@code get_block_file_template(id, type)} when
     * {@code fileOnly} is set.
     */
    Optional<TemplateView> template(String id, String type, boolean fileOnly);

    /**
     * The template a lookup of {@code slug} resolves to (the REST lookup's {@code get_template_fallback}): always a
     * {@value #TEMPLATE}, also when the REST route asking is the template parts'.
     */
    Optional<TemplateView> lookup(String slug, boolean isCustom, Optional<String> templatePrefix);

    /**
     * WordPress's {@code _build_block_template_result_from_post} for a stored post of {@code type}, or for a revision
     * of one: the revision's own status, author, dates, title, excerpt and content, the template's slug, theme terms
     * and meta. Empty for any other post, a post of another site and a template without a theme term.
     */
    Optional<TemplateView> fromPost(PostId post, String type);

    /**
     * WordPress's {@code _build_block_template_result_from_post} for a revision or autosave of the stored template
     * {@code parent} of {@code type}: the parent's slug, theme terms, area and meta, the revision's status
     * ({@code inherit}), author, dates, title, excerpt and content (through the same block-hooks pass as the parent's),
     * and the revision's id as {@code wp_id}. Empty when {@code parent} is no stored template of {@code type} on the
     * current site, or one without a theme term. The default answers empty, as for a site without templates.
     */
    default Optional<TemplateView> fromRevision(PostId parent, String type, TemplateRevision revision) {
        Objects.requireNonNull(parent, "parent");
        Objects.requireNonNull(type, "type");
        Objects.requireNonNull(revision, "revision");
        return Optional.empty();
    }

    /**
     * The filters of the REST collection.
     *
     * @param wpId one stored template by its post id, whatever its theme ({@code wp_id})
     * @param area the area of the listed parts ({@code area}; ignored for templates)
     * @param postType the post type a listed template is offered for ({@code post_type}; ignored for parts)
     * @param storedOnly a {@code wp_id} of zero or less: the active theme's stored templates of every status a
     *     {@code wp_id} lists ({@code auto-draft}, {@code draft}, {@code publish}) and no theme file, the other
     *     filters applied as usual; ignored when {@code wpId} is given
     */
    record TemplateQuery(Optional<PostId> wpId, Optional<String> area, Optional<String> postType, boolean storedOnly) {

        /** Absent filters become empty. */
        public TemplateQuery {
            wpId = wpId == null ? Optional.empty() : wpId;
            area = area == null ? Optional.empty() : area;
            postType = postType == null ? Optional.empty() : postType;
        }

        /** The filters without a {@code wp_id} of zero or less. */
        public TemplateQuery(Optional<PostId> wpId, Optional<String> area, Optional<String> postType) {
            this(wpId, area, postType, false);
        }

        /** No filter. */
        public static TemplateQuery none() {
            return new TemplateQuery(Optional.empty(), Optional.empty(), Optional.empty());
        }
    }

    /**
     * A revision or autosave of a stored template, as the revisions module keeps it.
     *
     * @param id the revision's id
     * @param author the revision's author
     * @param title the revision's title
     * @param excerpt the revision's excerpt (the template's description)
     * @param content the revision's content as stored
     * @param time when the revision was saved: its date and its modification time
     */
    record TemplateRevision(
            long id, Optional<UserId> author, String title, String excerpt, String content, Instant time) {

        /** Every component is required; an absent author is empty. */
        public TemplateRevision {
            Objects.requireNonNull(author, "author");
            Objects.requireNonNull(title, "title");
            Objects.requireNonNull(excerpt, "excerpt");
            Objects.requireNonNull(content, "content");
            Objects.requireNonNull(time, "time");
        }
    }

    /**
     * One {@code WP_Block_Template}. A theme file's template has no post id, author or dates.
     *
     * @param id {@code <theme>//<slug>}
     * @param theme a file's active stylesheet; a stored template's first {@code wp_theme} term in WordPress's order
     * @param content the block markup after WordPress's block-hooks pass
     * @param slug the template's slug
     * @param source {@code theme} for a file, {@code custom} for a stored template
     * @param origin a stored template's {@code origin} meta
     * @param type {@value #TEMPLATE} or {@value #PART}
     * @param description the template's description
     * @param title the template's title
     * @param status the stored post's status; {@code publish} for a file
     * @param wpId the stored post
     * @param hasThemeFile whether the active theme or its parent ships the template's file
     * @param isCustom false for WordPress's default template types and the Site Editor's suggestions; true for parts
     * @param author the stored post's author
     * @param area a part's area; empty for a template and for a stored part without an area term
     * @param modified the stored post's modification time, in the site's time zone
     * @param date the stored post's date, in the site's time zone
     * @param postTypes the post types the template's {@code customTemplates} entry offers it for
     */
    record TemplateView(
            String id,
            String theme,
            String content,
            String slug,
            String source,
            Optional<String> origin,
            String type,
            String description,
            String title,
            String status,
            Optional<PostId> wpId,
            boolean hasThemeFile,
            boolean isCustom,
            Optional<UserId> author,
            Optional<String> area,
            Optional<LocalDateTime> modified,
            Optional<LocalDateTime> date,
            List<String> postTypes) {

        /** Absent optionals become empty; the post types are copied. */
        public TemplateView {
            origin = origin == null ? Optional.empty() : origin;
            wpId = wpId == null ? Optional.empty() : wpId;
            author = author == null ? Optional.empty() : author;
            area = area == null ? Optional.empty() : area;
            modified = modified == null ? Optional.empty() : modified;
            date = date == null ? Optional.empty() : date;
            postTypes = postTypes == null ? List.of() : List.copyOf(postTypes);
        }
    }
}
