package org.quarkword.posts;

import java.util.List;
import java.util.function.Supplier;
import org.quarkword.core.SiteId;

/**
 * Turns the term filters of a {@link PostQuery} into conditions on posts; implemented by the taxonomy module as one
 * bean. A query with term filters is refused when the application has no provider.
 *
 * <p>The condition must depend only on the query and the stored data, never on other state of the request or on the
 * time: a block query's posts are kept for the rest of the request under the query, the site and the viewer, so
 * the condition is not asked again for the same query.
 */
public interface TermConditionProvider {

    /**
     * The condition for {@code clause} on the posts of {@code site}. {@code postId} is the JPQL path of the post id the
     * condition compares (such as {@code p.id}); every parameter the condition binds is named starting with {@code
     * paramPrefix}. A {@link TaxClause.Group} never reaches the provider: the query combines its clauses itself.
     */
    TermCondition condition(SiteId site, TaxClause clause, String postId, String paramPrefix);

    /**
     * Runs {@code clauses}, which asks for the conditions of every clause of one query on the current thread, so that
     * the provider may bound what the query's clauses bind together (the databases refuse a statement with too many
     * parameters). By default it just runs them.
     */
    default <T> T forQuery(Supplier<T> clauses) {
        return clauses.get();
    }

    /**
     * Whether {@code taxonomy} is registered; {@link AdjacentPosts} finds no post for one that is not. By default
     * every taxonomy counts as registered.
     */
    default boolean registered(String taxonomy) {
        return true;
    }

    /**
     * The ids of {@code post}'s terms of {@code taxonomy}, in id order, as {@link AdjacentPosts} reads them for a post
     * in the same term; empty when the taxonomy is not registered or not registered for the post's type. By default
     * none.
     */
    default List<Long> assignedTerms(SiteId site, PostSnapshot post, String taxonomy) {
        return List.of();
    }

    /**
     * The condition for posts of {@code site} that have none of {@code termIds}, whatever their taxonomy, as
     * {@link #condition} answers one ({@link TermCondition.None} when no post can have them). By default no condition.
     */
    default TermCondition withoutTerms(SiteId site, List<Long> termIds, String postId, String paramPrefix) {
        return new TermCondition.None();
    }
}
