package org.quarkword.posts.runtime;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;
import jakarta.persistence.TypedQuery;
import jakarta.transaction.Transactional;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import org.quarkword.core.SiteId;
import org.quarkword.core.TermId;
import org.quarkword.core.UserId;
import org.quarkword.persistence.runtime.TenantIds;
import org.quarkword.posts.AdjacentPosts;
import org.quarkword.posts.OrderKey;
import org.quarkword.posts.PostSnapshot;
import org.quarkword.posts.PostStatuses;
import org.quarkword.posts.PostTypes;
import org.quarkword.posts.TaxClause;
import org.quarkword.posts.TermCondition;
import org.quarkword.posts.TermConditionProvider;

/**
 * {@code get_adjacent_post} over the site's posts: one query, ordered by the post date and then the id, limited to one
 * row. Term facts come from the application's {@link TermConditionProvider}; without one no taxonomy is checked, no
 * post has terms (so a post in the same term is never found) and excluded terms exclude nothing.
 */
@ApplicationScoped
public class JpaAdjacentPosts implements AdjacentPosts {

    /** The status every visitor sees adjacent posts of. */
    private static final String PUBLISH = "publish";

    @Inject
    PostRepository posts;

    @Inject
    PostTypes types;

    @Inject
    PostStatuses statuses;

    @Inject
    Acting acting;

    @Inject
    Instance<TermConditionProvider> termConditions;

    @Override
    @Transactional
    public Optional<PostSnapshot> adjacent(
            PostSnapshot post, boolean previous, boolean inSameTerm, List<TermId> excludedTerms, String taxonomy) {
        Objects.requireNonNull(post, "post");
        Objects.requireNonNull(excludedTerms, "excludedTerms");
        Objects.requireNonNull(taxonomy, "taxonomy");
        Optional<TermConditionProvider> provider =
                termConditions.isResolvable() ? Optional.of(termConditions.get()) : Optional.empty();
        if (provider.isPresent() && !provider.get().registered(taxonomy)) {
            return Optional.empty();
        }
        return provider.map(terms -> terms.forQuery(
                        () -> find(post, previous, inSameTerm, excludedTerms, taxonomy, Optional.of(terms))))
                .orElseGet(() -> find(post, previous, inSameTerm, excludedTerms, taxonomy, Optional.empty()));
    }

    private Optional<PostSnapshot> find(
            PostSnapshot post,
            boolean previous,
            boolean inSameTerm,
            List<TermId> excludedTerms,
            String taxonomy,
            Optional<TermConditionProvider> provider) {
        SiteId site = post.site();
        Set<Long> excluded = new LinkedHashSet<>();
        excludedTerms.forEach(term -> excluded.add(term.value()));
        Map<String, Object> params = new LinkedHashMap<>();
        String date = dateColumn();
        StringBuilder where = new StringBuilder("p.siteId = :site and p.type = :type");
        params.put("site", TenantIds.param(site));
        params.put("type", post.type());
        where.append(" and (")
                .append(date)
                .append(previous ? " < " : " > ")
                .append(":date or (")
                .append(date)
                .append(" = :date and p.id")
                .append(previous ? " < " : " > ")
                .append(":id))");
        params.put("date", post.publishedAt().orElse(post.modifiedAt()));
        params.put("id", post.id().value());
        where.append(" and ").append(statusCondition(site, post.type(), params));
        if (inSameTerm) {
            List<Long> shared = new ArrayList<>(provider.map(terms -> terms.assignedTerms(site, post, taxonomy))
                    .orElse(List.of()));
            shared.removeAll(excluded);
            if (shared.isEmpty()) {
                return Optional.empty();
            }
            TermCondition same = provider.orElseThrow()
                    .condition(
                            site,
                            new TaxClause.Terms(taxonomy, shared, false, TaxClause.Operator.IN),
                            "p.id",
                            "adjacentSame");
            if (!add(same, where, params)) {
                return Optional.empty();
            }
        }
        if (!excluded.isEmpty() && provider.isPresent()) {
            TermCondition without =
                    provider.get().withoutTerms(site, List.copyOf(excluded), "p.id", "adjacentExcluded");
            if (!add(without, where, params)) {
                return Optional.empty();
            }
        }
        String direction = previous ? " desc" : " asc";
        TypedQuery<PostEntity> query = posts.getEntityManager()
                .createQuery(
                        "select p from PostEntity p where " + where + " order by " + date + direction + ", p.id"
                                + direction,
                        PostEntity.class);
        params.forEach(query::setParameter);
        return query.setMaxResults(1).getResultList().stream().findFirst().map(PostEntity::toSnapshot);
    }

    /**
     * The post date the query compares and orders by. WordPress compares {@code post_date}; a post of a status whose
     * date does not float (published, private) always has its GMT date, so the stored date itself is compared, and
     * the type and status index gives the rows in date order. Only when a registered status the query reads floats
     * does the modification date stand in for a missing one, as the date order of the post queries does.
     */
    private String dateColumn() {
        boolean floating = statuses.floating(PUBLISH)
                || statuses.privateStatuses().stream().anyMatch(statuses::floating);
        return floating ? PostQueries.expression(OrderKey.DATE) : "p.publishedAt";
    }

    /**
     * Published posts for a visitor who is not logged in; for a logged-in viewer also the posts of every private
     * status, all of them with the type's {@code read_private_posts} ({@code read_private_<type>s} for a type that is
     * not registered), else the viewer's own.
     */
    private String statusCondition(SiteId site, String type, Map<String, Object> params) {
        params.put("publish", PUBLISH);
        Optional<UserId> user = acting.user();
        List<String> privates = statuses.privateStatuses();
        if (user.isEmpty() || privates.isEmpty()) {
            return "p.status = :publish";
        }
        params.put("privates", privates);
        // an unregistered type has no capability object: WordPress then asks for read_private_<type>s
        String readPrivate =
                types.capabilities(type).map(names -> names.readPrivatePosts()).orElse("read_private_" + type + "s");
        if (acting.can(site, readPrivate, Optional.empty())) {
            return "(p.status = :publish or p.status in :privates)";
        }
        params.put("viewer", user.get().value());
        return "(p.status = :publish or (p.status in :privates and p.authorId = :viewer))";
    }

    /** Adds a term condition to the query; false when it matches no post. */
    private static boolean add(TermCondition condition, StringBuilder where, Map<String, Object> params) {
        return switch (condition) {
            case TermCondition.Nothing nothing -> false;
            case TermCondition.None none -> true;
            case TermCondition.Jpql jpql -> {
                where.append(" and (").append(jpql.text()).append(')');
                params.putAll(jpql.params());
                yield true;
            }
        };
    }
}
