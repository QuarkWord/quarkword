package org.quarkword.taxonomy.runtime;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.context.ContextNotActiveException;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;
import java.util.List;
import java.util.Optional;
import org.quarkword.core.PostId;
import org.quarkword.core.SiteContext;
import org.quarkword.core.SiteId;
import org.quarkword.persistence.runtime.TenantIds;
import org.quarkword.taxonomy.ThemeTermPosts;

/**
 * The theme's posts read past every capability: the {@code wp_theme} terms of the site whose name equals the
 * stylesheet, compared in Java so the database's collation (MySQL's ignores case and accents) never widens the match,
 * then the newest published post of the type in one of them.
 */
@ApplicationScoped
public class JpaThemeTermPosts implements ThemeTermPosts {

    static final String TAXONOMY = "wp_theme";

    /** The longest term name the table holds: a longer stylesheet names no term. */
    static final int NAME_LENGTH = 200;

    @Inject
    SiteContext site;

    @Inject
    TermRepository terms;

    @Override
    @Transactional
    public Optional<PostId> newestPublished(String postType, String stylesheet) {
        if (postType == null
                || stylesheet == null
                || stylesheet.isEmpty()
                || stylesheet.length() > NAME_LENGTH
                || stylesheet.indexOf('\u0000') >= 0
                || postType.indexOf('\u0000') >= 0) {
            return Optional.empty();
        }
        SiteId siteId;
        try {
            if (!site.isResolved()) {
                return Optional.empty();
            }
            siteId = site.siteId();
        } catch (ContextNotActiveException e) {
            return Optional.empty();
        }
        List<Long> named = terms.getEntityManager()
                .createQuery(
                        "select t.id, t.name from TermEntity t where t.siteId = :site and t.taxonomy = :taxonomy"
                                + " and t.name = :name",
                        Object[].class)
                .setParameter("site", TenantIds.param(siteId))
                .setParameter("taxonomy", TAXONOMY)
                .setParameter("name", stylesheet)
                .getResultStream()
                .filter(row -> stylesheet.equals(row[1]))
                .map(row -> (Long) row[0])
                .toList();
        if (named.isEmpty()) {
            return Optional.empty();
        }
        return terms.getEntityManager()
                .createQuery(
                        "select p.id from PostEntity p, TermAssignmentEntity a where p.siteId = :site"
                                + " and a.siteId = :site and a.postId = p.id and a.termId in :terms"
                                + " and p.type = :type and p.status = 'publish'"
                                + " order by coalesce(p.publishedAt, p.modifiedAt) desc, p.id desc",
                        Long.class)
                .setParameter("site", TenantIds.param(siteId))
                .setParameter("terms", named)
                .setParameter("type", postType)
                .setMaxResults(1)
                .getResultStream()
                .findFirst()
                .map(PostId::of);
    }
}
