package org.quarkword.posts.runtime;

import io.quarkus.arc.All;
import io.quarkus.arc.InstanceHandle;
import io.quarkus.hibernate.orm.panache.PanacheQuery;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.quarkword.core.Filters;
import org.quarkword.core.PostId;
import org.quarkword.core.SiteContext;
import org.quarkword.core.SiteId;
import org.quarkword.persistence.runtime.TenantIds;
import org.quarkword.posts.PostSlugFilter;
import org.quarkword.posts.PostTypes;
import org.quarkword.posts.SlugContext;
import org.quarkword.posts.TemplateSlugScope;

/**
 * Unique slugs against the site's stored posts, then the slug filters. The writers' lookups are locking reads, so
 * inside a longer transaction they still see posts other writers committed (the site's post lock orders the writers);
 * a reader that only asks what slug a post would get looks up without locks and never waits for a writer. Templates
 * and template parts are made unique within their theme by the {@link TemplateSlugScope}.
 */
@ApplicationScoped
public class PostSlugs {

    /** The types whose slugs are unique per theme. */
    static final Set<String> TEMPLATE_TYPES = Set.of("wp_template", "wp_template_part");

    @Inject
    PostRepository posts;

    @Inject
    PostTypes types;

    @Inject
    SiteContext site;

    @Inject
    TemplateSlugScope templates;

    @Inject
    @All
    List<InstanceHandle<PostSlugFilter>> filters;

    /** The slug a post being written gets, looked up under share locks. */
    public String unique(
            SiteId siteId,
            String slug,
            Optional<PostId> post,
            Optional<String> storedSlug,
            String status,
            String type,
            Optional<PostId> parent) {
        return unique(siteId, slug, post, storedSlug, status, type, parent, Optional.empty(), true);
    }

    /**
     * The slug a post being written gets, looked up under share locks; a template or template part the caller will
     * give the {@code wp_theme} term {@code callerTheme} is checked against that theme's.
     */
    public String unique(
            SiteId siteId,
            String slug,
            Optional<PostId> post,
            Optional<String> storedSlug,
            String status,
            String type,
            Optional<PostId> parent,
            Optional<String> callerTheme) {
        return unique(siteId, slug, post, storedSlug, status, type, parent, callerTheme, true);
    }

    /** The slug a post would get, looked up without locks: a read that never waits for a writer. */
    public String uniqueWithoutLock(
            SiteId siteId,
            String slug,
            Optional<PostId> post,
            Optional<String> storedSlug,
            String status,
            String type,
            Optional<PostId> parent) {
        return unique(siteId, slug, post, storedSlug, status, type, parent, Optional.empty(), false);
    }

    private String unique(
            SiteId siteId,
            String slug,
            Optional<PostId> post,
            Optional<String> storedSlug,
            String status,
            String type,
            Optional<PostId> parent,
            Optional<String> callerTheme,
            boolean locking) {
        if (UniqueSlugs.exempt(status, type)) {
            return slug;
        }
        String unique;
        if (TEMPLATE_TYPES.contains(type)) {
            String theme = templates.theme(post, callerTheme);
            unique = UniqueSlugs.uniqueAmong(slug, candidate -> templates.taken(candidate, type, theme, post, locking));
        } else {
            unique = UniqueSlugs.unique(
                    slug,
                    post,
                    storedSlug,
                    type,
                    parent,
                    types.hierarchical(type),
                    site.options().string("permalink_structure", ""),
                    lookup(siteId, locking));
        }
        SlugContext context = new SlugContext(siteId, post, type, status, parent, slug);
        return Filters.apply(Filters.ordered(filters), unique, (filter, value) -> filter.apply(value, context));
    }

    private UniqueSlugs.Lookup lookup(SiteId siteId, boolean locking) {
        Object site = TenantIds.param(siteId);
        return new UniqueSlugs.Lookup() {
            @Override
            public boolean anyType(String slug, Optional<PostId> exclude) {
                return taken(locking, "siteId = ?1 and slug = ?2 and id <> ?3", site, slug, excluded(exclude));
            }

            @Override
            public boolean sameType(String slug, String type, Optional<PostId> exclude) {
                return taken(
                        locking,
                        "siteId = ?1 and slug = ?2 and id <> ?3 and type = ?4",
                        site,
                        slug,
                        excluded(exclude),
                        type);
            }

            @Override
            public boolean sameTypeOrAttachmentUnder(
                    String slug, String type, Optional<PostId> parent, Optional<PostId> exclude) {
                String sameParent = parent.isPresent() ? "parentId = ?5" : "parentId is null";
                String where = "siteId = ?1 and slug = ?2 and id <> ?3 and (type = ?4 or type = 'attachment') and "
                        + sameParent;
                return parent.isPresent()
                        ? taken(
                                locking,
                                where,
                                site,
                                slug,
                                excluded(exclude),
                                type,
                                parent.get().value())
                        : taken(locking, where, site, slug, excluded(exclude), type);
            }
        };
    }

    private boolean taken(boolean locking, String where, Object... params) {
        PanacheQuery<PostEntity> query = posts.find(where, params);
        if (locking) {
            query = query.withLock(LockModeType.PESSIMISTIC_READ);
        }
        return query.firstResultOptional().isPresent();
    }

    private static long excluded(Optional<PostId> post) {
        return post.map(PostId::value).orElse(-1L);
    }
}
