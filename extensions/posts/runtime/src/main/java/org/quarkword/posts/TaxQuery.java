package org.quarkword.posts;

import java.util.List;
import java.util.Objects;

/**
 * The term filters of a query, as WordPress's tax query: clauses combined by {@code relation}. The conditions come from
 * the application's {@link TermConditionProvider}; see {@link PostQuery} for how they combine. No clauses means no
 * term filter.
 */
public record TaxQuery(TaxClause.Relation relation, List<TaxClause> clauses) {

    /** No term filter. */
    public static final TaxQuery NONE = new TaxQuery(TaxClause.Relation.AND, List.of());

    public TaxQuery {
        Objects.requireNonNull(relation, "relation");
        clauses = List.copyOf(clauses);
    }

    /** Whether the query has no clause. */
    public boolean isEmpty() {
        return clauses.isEmpty();
    }

    /**
     * Whether a clause asks for posts that have terms (an in or all-of terms clause, a slugs clause, or a group holding
     * one): the query is then an archive, which puts no sticky posts first.
     */
    public boolean positive() {
        return clauses.stream().anyMatch(TaxClause::positive);
    }

    /**
     * Whether WordPress's query parser makes the query an archive of terms: a clause at the top level whose operator is
     * not {@code NOT IN}. A terms clause counts unless it excludes, a slugs clause naming a slug counts (one naming
     * none adds no clause), and so does a not-exists clause (its operator is {@code NOT EXISTS}); a {@link
     * TaxClause.Group} never does, since it has no operator of its own. An archive puts no sticky posts first. This is
     * the rule WordPress applies to a query built from a Query block's settings; {@link #positive()} is the one the
     * main query's conditionals use.
     */
    public boolean archive() {
        return clauses.stream().anyMatch(clause -> switch (clause) {
            case TaxClause.Terms terms -> terms.operator() != TaxClause.Operator.NOT_IN;
            case TaxClause.Slugs slugs -> !slugs.slugs().isEmpty();
            case TaxClause.NotExists notExists -> true;
            case TaxClause.Group group -> false;
        });
    }
}
