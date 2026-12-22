package org.quarkword.taxonomy.runtime;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.persistence.LockModeType;
import jakarta.persistence.TypedQuery;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.quarkword.core.PostId;
import org.quarkword.core.SiteContext;
import org.quarkword.core.SiteId;
import org.quarkword.core.UserId;
import org.quarkword.core.theme.Themes;
import org.quarkword.persistence.runtime.TenantIds;
import org.quarkword.posts.PostStatuses;
import org.quarkword.posts.PostTypes;
import org.quarkword.posts.TemplateSlugScope;
import org.quarkword.posts.runtime.Acting;
import org.quarkword.posts.runtime.PostEntity;

/**
 * WordPress's per-theme slug check for templates and template parts, through the {@code wp_theme} terms of the current
 * site. Theme names and slugs are compared exactly: the database narrows the rows and Java compares again, so neither
 * database's collation widens a match. A write's lookups are locking reads, so behind the site's post lock they see
 * the templates and terms other writers committed.
 */
@ApplicationScoped
public class ThemeTemplateSlugScope implements TemplateSlugScope {

    static final String TAXONOMY = "wp_theme";

    /** The longest term name or slug the tables hold: a longer text names nothing. */
    static final int LENGTH = 200;

    @Inject
    SiteContext site;

    @Inject
    Themes themes;

    @Inject
    TermRepository terms;

    @Inject
    Acting acting;

    @Inject
    PostTypes types;

    @Inject
    PostStatuses statuses;

    @Override
    public String theme(Optional<PostId> post, Optional<String> callerTheme) {
        Optional<String> given = callerTheme.filter(name -> !name.isEmpty());
        if (given.isPresent()) {
            return given.get();
        }
        if (post.isPresent() && site.isResolved()) {
            Optional<String> first = terms.getEntityManager()
                    .createQuery(
                            "select t.name from TermEntity t, TermAssignmentEntity a where t.siteId = :site"
                                    + " and a.siteId = :site and a.termId = t.id and a.postId = :post"
                                    + " and t.taxonomy = :taxonomy",
                            String.class)
                    .setParameter("site", TenantIds.param(site.siteId()))
                    .setParameter("post", post.get().value())
                    .setParameter("taxonomy", TAXONOMY)
                    .getResultStream()
                    .sorted()
                    .findFirst();
            if (first.isPresent()) {
                return first.get();
            }
        }
        return themes.active().stylesheet();
    }

    @Override
    public boolean taken(String slug, String type, String theme, Optional<PostId> exclude, boolean locking) {
        if (slug == null
                || slug.isEmpty()
                || type == null
                || theme == null
                || theme.isEmpty()
                || !storable(slug)
                || !storable(theme)
                || type.indexOf('\u0000') >= 0
                || !site.isResolved()) {
            return false;
        }
        SiteId siteId = site.siteId();
        Object siteParam = TenantIds.param(siteId);
        TypedQuery<TermEntity> named = terms.getEntityManager()
                .createQuery(
                        "select t from TermEntity t where t.siteId = :site and t.taxonomy = :taxonomy"
                                + " and t.name = :name",
                        TermEntity.class)
                .setParameter("site", siteParam)
                .setParameter("taxonomy", TAXONOMY)
                .setParameter("name", theme);
        if (locking) {
            named.setLockMode(LockModeType.PESSIMISTIC_READ);
        }
        List<Long> themeTerms = named.getResultStream()
                .filter(term -> theme.equals(term.name))
                .map(term -> term.id)
                .toList();
        if (themeTerms.isEmpty()) {
            return false;
        }
        List<String> seen = new ArrayList<>();
        seen.add("p.status in :public");
        Optional<UserId> user = acting.user();
        boolean anyPrivate = false;
        boolean ownPrivate = false;
        if (user.isPresent()
                && types.registered(type)
                && !statuses.privateStatuses().isEmpty()) {
            if (acting.can(siteId, types.capabilitiesOrPost(type).readPrivatePosts(), Optional.empty())) {
                anyPrivate = true;
                seen.add("p.status in :private");
            } else {
                ownPrivate = true;
                seen.add("(p.status in :private and p.authorId = :user)");
            }
        }
        TypedQuery<PostEntity> found = terms.getEntityManager()
                .createQuery(
                        "select p from PostEntity p, TermAssignmentEntity a where p.siteId = :site"
                                + " and a.siteId = :site and a.postId = p.id and a.termId in :terms"
                                + " and p.type = :type and p.slug = :slug and p.id <> :exclude and ("
                                + String.join(" or ", seen) + ")",
                        PostEntity.class)
                .setParameter("site", siteParam)
                .setParameter("terms", themeTerms)
                .setParameter("type", type)
                .setParameter("slug", slug)
                .setParameter("exclude", exclude.map(PostId::value).orElse(-1L))
                .setParameter("public", statuses.publicStatuses());
        if (anyPrivate || ownPrivate) {
            found.setParameter("private", statuses.privateStatuses());
        }
        if (ownPrivate) {
            found.setParameter("user", user.get().value());
        }
        if (locking) {
            found.setLockMode(LockModeType.PESSIMISTIC_READ);
        }
        return found.getResultStream().anyMatch(post -> slug.equals(post.slug));
    }

    /** Whether a text column of {@link #LENGTH} characters can hold {@code value} as it is. */
    private static boolean storable(String value) {
        if (value.length() > LENGTH || value.indexOf('\u0000') >= 0) {
            return false;
        }
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (Character.isLowSurrogate(c)) {
                return false;
            }
            if (Character.isHighSurrogate(c)) {
                if (i + 1 == value.length() || !Character.isLowSurrogate(value.charAt(i + 1))) {
                    return false;
                }
                i++;
            }
        }
        return true;
    }
}
