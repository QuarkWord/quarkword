package org.quarkword.taxonomy.runtime;

import io.quarkus.hibernate.orm.panache.PanacheRepositoryBase;
import jakarta.enterprise.context.ApplicationScoped;
import java.util.List;
import java.util.Optional;
import org.quarkword.core.PostId;
import org.quarkword.core.SiteId;
import org.quarkword.core.TermId;
import org.quarkword.persistence.runtime.TenantIds;

/** Assignments of terms to posts. Every query names the site, on top of the site filter. */
@ApplicationScoped
public class TermAssignmentRepository implements PanacheRepositoryBase<TermAssignmentEntity, Long> {

    /** The post's assignments in every taxonomy, by ascending term id. */
    public List<TermAssignmentEntity> ofPost(SiteId site, PostId post) {
        return list("siteId = ?1 and postId = ?2 order by termId", TenantIds.param(site), post.value());
    }

    /** The posts in a term, by ascending id. */
    public List<PostId> postsOf(SiteId site, TermId term) {
        return getEntityManager()
                .createQuery(
                        "select a.postId from TermAssignmentEntity a where a.siteId = :site and a.termId = :term"
                                + " order by a.postId",
                        Long.class)
                .setParameter("site", TenantIds.param(site))
                .setParameter("term", term.value())
                .getResultStream()
                .map(PostId::of)
                .toList();
    }

    /** The ids of the terms, of any taxonomy, that any of the posts is in, each once. */
    public List<Long> termsOf(SiteId site, List<PostId> posts) {
        if (posts.isEmpty()) {
            return List.of();
        }
        return getEntityManager()
                .createQuery(
                        "select distinct a.termId from TermAssignmentEntity a where a.siteId = :site"
                                + " and a.postId in :posts",
                        Long.class)
                .setParameter("site", TenantIds.param(site))
                .setParameter("posts", posts.stream().map(PostId::value).toList())
                .getResultList();
    }

    /** The post's assignment to the term. */
    public Optional<TermAssignmentEntity> find(SiteId site, PostId post, TermId term) {
        return find("siteId = ?1 and postId = ?2 and termId = ?3", TenantIds.param(site), post.value(), term.value())
                .firstResultOptional();
    }
}
