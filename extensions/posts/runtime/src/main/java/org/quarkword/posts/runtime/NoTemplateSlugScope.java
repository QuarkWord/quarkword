package org.quarkword.posts.runtime;

import io.quarkus.arc.DefaultBean;
import io.quarkus.hibernate.orm.panache.PanacheQuery;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.quarkword.core.PostId;
import org.quarkword.core.SiteContext;
import org.quarkword.persistence.runtime.TenantIds;
import org.quarkword.posts.TemplateSlugScope;

/**
 * The template slug scope when no module knows themes: every template (or part) is checked against the other posts of
 * its type on the site, whatever their status, as a post of any other flat type is.
 */
@ApplicationScoped
@DefaultBean
public class NoTemplateSlugScope implements TemplateSlugScope {

    @Inject
    PostRepository posts;

    @Inject
    SiteContext site;

    @Override
    public String theme(Optional<PostId> post, Optional<String> callerTheme) {
        return "";
    }

    @Override
    public boolean taken(String slug, String type, String theme, Optional<PostId> exclude, boolean locking) {
        PanacheQuery<PostEntity> query = posts.find(
                "siteId = ?1 and slug = ?2 and id <> ?3 and type = ?4",
                TenantIds.param(site.siteId()),
                slug,
                exclude.map(PostId::value).orElse(-1L),
                type);
        if (locking) {
            query = query.withLock(LockModeType.PESSIMISTIC_READ);
        }
        return query.firstResultOptional().isPresent();
    }
}
