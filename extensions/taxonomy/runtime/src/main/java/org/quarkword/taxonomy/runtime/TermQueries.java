package org.quarkword.taxonomy.runtime;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.persistence.TypedQuery;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.stream.Stream;
import org.quarkword.core.PostId;
import org.quarkword.core.SiteId;
import org.quarkword.core.TaxonomyDefinition;
import org.quarkword.core.TermId;
import org.quarkword.persistence.runtime.Dialects;
import org.quarkword.persistence.runtime.TenantIds;
import org.quarkword.taxonomy.TermOrder;
import org.quarkword.taxonomy.TermQuery;
import org.quarkword.taxonomy.TermSnapshot;

/** WordPress's {@code WP_Term_Query}: the query's SQL part, then the hierarchy steps WordPress takes in PHP. */
@ApplicationScoped
public class TermQueries {

    /**
     * Term ids one padded-count statement binds: below the 65,535 bound parameters both databases allow, and large
     * enough that a categories list of 20,000 terms still reads its counts in one statement.
     */
    private static final int ID_CHUNK = 30_000;

    @Inject
    TermRepository terms;

    @Inject
    TermLookups lookups;

    @Inject
    TermSlugs slugs;

    /** WordPress's adjustments of the arguments. */
    private record Effective(
            boolean hierarchical, boolean padCounts, boolean hideEmpty, long childOf, boolean childless) {}

    /** An HQL condition list and its parameters. */
    private static final class Where {
        final StringBuilder text = new StringBuilder();
        final Map<String, Object> params = new LinkedHashMap<>();

        void and(String condition) {
            text.append(text.isEmpty() ? "" : " and ")
                    .append('(')
                    .append(condition)
                    .append(')');
        }

        String param(Object value) {
            String name = "p" + params.size();
            params.put(name, value);
            return ":" + name;
        }
    }

    public List<TermSnapshot> run(
            SiteId site, List<TaxonomyDefinition> taxonomies, boolean taxonomiesGiven, TermQuery query) {
        if (taxonomies.isEmpty()) {
            return List.of();
        }
        Effective effective = effective(taxonomies, taxonomiesGiven, query, false);
        Map<String, Map<TermId, List<TermId>>> hierarchy =
                hierarchy(site, taxonomies, taxonomiesGiven, effective, query);
        List<TaxonomyDefinition> named = taxonomiesGiven ? taxonomies : List.of();
        Map<String, Map<TermId, List<TermId>>> steps = taxonomiesGiven ? hierarchy : Map.of();
        if (noChildren(effective, query, steps)) {
            return List.of();
        }
        List<String> slugList = sanitizedSlugs(site, taxonomies, query);
        Where where = where(site, taxonomies, named, query, effective, steps, slugList);
        boolean ascending = TermOrders.ascending(query.order());
        int number = absolute(query.number());
        int offset = absolute(query.offset());
        boolean limitInSql = number > 0
                && !effective.hierarchical()
                && effective.childOf() == 0
                && query.parent().isEmpty();
        TypedQuery<TermEntity> select = terms.getEntityManager()
                .createQuery(
                        "select t from TermEntity t where " + where.text + " order by "
                                + order(query, slugList, where, ascending),
                        TermEntity.class);
        where.params.forEach(select::setParameter);
        if (limitInSql) {
            select.setFirstResult(offset).setMaxResults(number);
        }
        List<TermSnapshot> results =
                select.getResultStream().map(TermEntity::toSnapshot).toList();
        if (effective.childOf() > 0) {
            for (TaxonomyDefinition taxonomy : named) {
                Map<TermId, List<TermId>> children = steps.getOrDefault(taxonomy.key(), Map.of());
                if (!children.isEmpty()) {
                    results = descendants(TermId.of(effective.childOf()), results, children);
                }
            }
        }
        if (effective.padCounts()) {
            results = padded(site, named, results, steps);
        }
        if (effective.hierarchical() && effective.hideEmpty()) {
            results = keepCounted(site, results, hierarchy);
        }
        if (effective.hierarchical() && number > 0) {
            results = offset >= results.size()
                    ? List.of()
                    : results.subList(offset, (int) Math.min(results.size(), (long) offset + number));
        }
        return List.copyOf(results);
    }

    public long count(SiteId site, List<TaxonomyDefinition> taxonomies, boolean taxonomiesGiven, TermQuery query) {
        if (taxonomies.isEmpty()) {
            return 0;
        }
        Effective effective = effective(taxonomies, taxonomiesGiven, query, true);
        Map<String, Map<TermId, List<TermId>>> steps =
                taxonomiesGiven ? hierarchy(site, taxonomies, true, effective, query) : Map.of();
        if (noChildren(effective, query, steps)) {
            return 0;
        }
        Where where = where(
                site,
                taxonomies,
                taxonomiesGiven ? taxonomies : List.of(),
                query,
                effective,
                steps,
                sanitizedSlugs(site, taxonomies, query));
        // with posts, WordPress counts the term-post pairs among those posts, not the terms
        String select = query.posts().isEmpty()
                ? "select count(t) from TermEntity t where " + where.text
                : "select count(a) from TermEntity t, TermAssignmentEntity a where a.siteId = t.siteId"
                        + " and a.termId = t.id and a.postId in "
                        + where.param(query.posts().stream().map(PostId::value).toList()) + " and " + where.text;
        TypedQuery<Long> count = terms.getEntityManager().createQuery(select, Long.class);
        where.params.forEach(count::setParameter);
        return count.getSingleResult();
    }

    /**
     * WordPress's adjustments: no hierarchy or padding when no queried taxonomy is hierarchical (when none is named,
     * the tree is assumed); a positive parent cancels childOf; {@code all} turns hiding, hierarchy, padding, childOf
     * and childless off; posts turn hiding off; a count is never hierarchical. Hiding not set by the caller is on for
     * a query and off for a count, as in WordPress's term query and term count.
     */
    private static Effective effective(
            List<TaxonomyDefinition> taxonomies, boolean taxonomiesGiven, TermQuery query, boolean counting) {
        boolean tree = !taxonomiesGiven || taxonomies.stream().anyMatch(TaxonomyDefinition::hierarchical);
        boolean hierarchical = query.hierarchical() && tree && !counting;
        boolean padCounts = query.padCounts() && tree;
        boolean hideEmpty = query.hideEmpty().orElse(!counting) && query.posts().isEmpty();
        long childOf = query.parent().orElse(0) > 0 ? 0 : query.childOf();
        boolean childless = query.childless();
        if (query.all()) {
            return new Effective(false, false, false, 0, false);
        }
        return new Effective(hierarchical, padCounts, hideEmpty, childOf, childless);
    }

    /**
     * Each queried hierarchical taxonomy's children by parent, read only when a step of the query needs them; otherwise
     * none. The parent or childOf probe, exclude_tree, childless and padding walk only the taxonomies the query names
     * (WordPress walks none for a query without taxonomies); hiding in a hierarchical query walks each term's own.
     */
    private Map<String, Map<TermId, List<TermId>>> hierarchy(
            SiteId site,
            List<TaxonomyDefinition> taxonomies,
            boolean taxonomiesGiven,
            Effective effective,
            TermQuery query) {
        Map<String, Map<TermId, List<TermId>>> hierarchy = new HashMap<>();
        boolean steps = probe(effective, query) > 0
                || (query.include().isEmpty() && !query.excludeTree().isEmpty())
                || effective.childless()
                || effective.padCounts();
        boolean needed = (taxonomiesGiven && steps) || (effective.hierarchical() && effective.hideEmpty());
        if (!needed) {
            return hierarchy;
        }
        for (TaxonomyDefinition taxonomy : taxonomies) {
            hierarchy.put(taxonomy.key(), lookups.children(site, taxonomy));
        }
        return hierarchy;
    }

    /** The term whose children the query needs: its childOf, else its parent; 0 for none. */
    private static long probe(Effective effective, TermQuery query) {
        return effective.childOf() != 0 ? effective.childOf() : query.parent().orElse(0);
    }

    /**
     * A childOf or parent that is nobody's parent in the named taxonomies answers nothing at once (so any positive one
     * does when the query names none); a negative one is nobody's parent.
     */
    private static boolean noChildren(
            Effective effective, TermQuery query, Map<String, Map<TermId, List<TermId>>> hierarchy) {
        long probe = probe(effective, query);
        if (probe == 0) {
            return false;
        }
        if (probe < 0 || query.parent().orElse(0) < 0) {
            return true;
        }
        TermId parent = TermId.of(probe);
        return hierarchy.values().stream().noneMatch(children -> children.containsKey(parent));
    }

    /** The query's slugs, each sanitized as a slug (WordPress sanitizes them before it compares). */
    private List<String> sanitizedSlugs(SiteId site, List<TaxonomyDefinition> taxonomies, TermQuery query) {
        String key = taxonomies.isEmpty() ? "" : taxonomies.get(0).key();
        return query.slugs().stream()
                .map(slug -> slugs.sanitize(site, key, slug))
                .toList();
    }

    /**
     * The query's conditions. exclude_tree takes the descendants from the first named taxonomy (none when the query
     * names none, so only the trunks are excluded); childless excludes the parents of the named taxonomies.
     */
    private Where where(
            SiteId site,
            List<TaxonomyDefinition> taxonomies,
            List<TaxonomyDefinition> named,
            TermQuery query,
            Effective effective,
            Map<String, Map<TermId, List<TermId>>> hierarchy,
            List<String> slugList) {
        Where where = new Where();
        where.and("t.siteId = " + where.param(TenantIds.param(site)));
        where.and("t.taxonomy in "
                + where.param(taxonomies.stream().map(TaxonomyDefinition::key).toList()));
        Set<Long> exclusions = new LinkedHashSet<>();
        if (!query.include().isEmpty()) {
            where.and("t.id in " + where.param(ids(query.include())));
        } else {
            if (!query.excludeTree().isEmpty()) {
                Map<TermId, List<TermId>> first = named.isEmpty()
                        ? Map.of()
                        : hierarchy.getOrDefault(named.get(0).key(), Map.of());
                for (TermId trunk : query.excludeTree()) {
                    exclusions.add(trunk.value());
                    TermHierarchy.children(trunk, first).forEach(id -> exclusions.add(id.value()));
                }
            }
            query.exclude().forEach(id -> exclusions.add(id.value()));
        }
        if (effective.childless()) {
            hierarchy.values().forEach(children -> children.keySet().forEach(id -> exclusions.add(id.value())));
        }
        if (!exclusions.isEmpty()) {
            where.and("t.id not in " + where.param(List.copyOf(exclusions)));
        }
        if (!query.names().isEmpty()) {
            List<String> conditions = new ArrayList<>();
            for (String name : query.names()) {
                conditions.add("lower(t.name) = lower(" + where.param(TermText.name(name)) + ")");
            }
            where.and(String.join(" or ", conditions));
        }
        if (!slugList.isEmpty()) {
            where.and("t.slug in " + where.param(slugList));
        }
        query.search().ifPresent(search -> {
            String like = where.param(like(search));
            where.and("lower(t.name) like lower(" + like + ") escape '!' or lower(t.slug) like lower(" + like
                    + ") escape '!'");
        });
        query.nameLike()
                .ifPresent(text -> where.and("lower(t.name) like lower(" + where.param(like(text)) + ") escape '!'"));
        query.descriptionLike()
                .ifPresent(text ->
                        where.and("lower(t.description) like lower(" + where.param(like(text)) + ") escape '!'"));
        if (!query.posts().isEmpty()) {
            where.and("exists (select 1 from TermAssignmentEntity a where a.siteId = t.siteId and a.termId = t.id"
                    + " and a.postId in "
                    + where.param(query.posts().stream().map(PostId::value).toList()) + ")");
        }
        if (query.parent().isPresent()) {
            long parent = query.parent().getAsLong();
            where.and(parent > 0 ? "t.parentId = " + where.param(parent) : "t.parentId is null");
        }
        if (effective.hideEmpty() && !effective.hierarchical()) {
            where.and("t.termCount > 0");
        }
        return where;
    }

    /** The ORDER BY of the query: its key with WordPress's fallbacks, then the id in the same direction. */
    private String order(TermQuery query, List<String> slugList, Where where, boolean ascending) {
        TermOrder key = query.orderBy();
        if (key == TermOrder.INCLUDE && query.include().isEmpty()) {
            key = TermOrder.NAME;
        }
        if (key == TermOrder.SLUG_IN && query.slugs().isEmpty()) {
            key = TermOrder.NAME;
        }
        if (key == TermOrder.TERM_ORDER && query.posts().isEmpty()) {
            key = TermOrder.ID;
        }
        String direction = ascending ? " asc" : " desc";
        boolean postgresql = Dialects.postgresql(terms.getSession());
        String expression = switch (key) {
            case NAME -> lookups.nameOrder("t");
            case SLUG -> codePoints("t.slug", postgresql);
            case DESCRIPTION -> codePoints("lower(t.description)", postgresql);
            case TAXONOMY -> codePoints("t.taxonomy", postgresql);
            case COUNT -> "t.termCount";
            case PARENT -> "coalesce(t.parentId, 0)";
            case INCLUDE -> position("t.id", ids(query.include()), where);
            case SLUG_IN -> position("t.slug", slugList, where);
            case TERM_ORDER ->
                "(select min(a.termOrder) from TermAssignmentEntity a where a.siteId = t.siteId"
                        + " and a.termId = t.id and a.postId in "
                        + where.param(query.posts().stream().map(PostId::value).toList()) + ")";
            case ID, TERM_GROUP, NONE -> "t.id";
        };
        if (key == TermOrder.NONE) {
            return "t.id asc";
        }
        return expression + direction + ", t.id" + direction;
    }

    private static String codePoints(String expression, boolean postgresql) {
        return postgresql ? "collate(" + expression + " as ucs_basic)" : expression;
    }

    private static String position(String column, List<?> values, Where where) {
        StringBuilder position = new StringBuilder("case");
        for (int i = 0; i < values.size(); i++) {
            position.append(" when ").append(column).append(" = ").append(where.param(values.get(i)));
            position.append(" then ").append(i);
        }
        return position.append(" else ").append(values.size()).append(" end").toString();
    }

    /**
     * WordPress's childOf step: the descendants of {@code parent} among the results, depth first, siblings in result
     * order; a term already listed as a parent on the way is neither listed nor descended into again, so a stored loop
     * ends the walk. The walk keeps its own stack of pending siblings, so a hierarchy of any depth needs no thread stack,
     * and each result is looked at once under its parent, so the time is linear in the results.
     */
    static List<TermSnapshot> descendants(
            TermId parent, List<TermSnapshot> results, Map<TermId, List<TermId>> children) {
        if (!children.containsKey(parent)) {
            // the taxonomy has a hierarchy, but the term is nobody's parent in it: nothing is below it
            return List.of();
        }
        Map<TermId, List<TermSnapshot>> byParent = new HashMap<>();
        for (TermSnapshot term : results) {
            term.parent()
                    .ifPresent(of -> byParent.computeIfAbsent(of, id -> new ArrayList<>())
                            .add(term));
        }
        List<TermSnapshot> out = new ArrayList<>();
        Set<TermId> ancestors = new HashSet<>();
        ancestors.add(parent);
        Deque<Iterator<TermSnapshot>> pending = new ArrayDeque<>();
        pending.push(byParent.getOrDefault(parent, List.of()).iterator());
        while (!pending.isEmpty()) {
            Iterator<TermSnapshot> siblings = pending.peek();
            if (!siblings.hasNext()) {
                pending.pop();
                continue;
            }
            TermSnapshot term = siblings.next();
            if (ancestors.contains(term.id())) {
                continue;
            }
            out.add(term);
            if (children.containsKey(term.id())) {
                ancestors.add(term.id());
                pending.push(byParent.getOrDefault(term.id(), List.of()).iterator());
            }
        }
        return out;
    }

    /**
     * WordPress's padded counts: for each hierarchical taxonomy with a hierarchy in turn, every result term's count
     * becomes the number of distinct published posts of that taxonomy's types in it or in a result term below it. A term
     * no such post touches keeps the count it had, so a later taxonomy's pass overrides an earlier one's. Each post walks
     * up from each of its terms through the result terms and stops at a term it has already counted, so a stored loop
     * ends the walk and a post costs the terms it reaches, never a copy of a set per term.
     */
    private List<TermSnapshot> padded(
            SiteId site,
            List<TaxonomyDefinition> taxonomies,
            List<TermSnapshot> results,
            Map<String, Map<TermId, List<TermId>>> hierarchy) {
        Map<TermId, Integer> counts = new HashMap<>();
        List<Long> ids = results.stream().map(term -> term.id().value()).toList();
        for (TaxonomyDefinition taxonomy : taxonomies) {
            if (!taxonomy.hierarchical()
                    || hierarchy.getOrDefault(taxonomy.key(), Map.of()).isEmpty()
                    || ids.isEmpty()
                    || taxonomy.objectTypes().isEmpty()) {
                continue;
            }
            // each result term's place, and its parent's place among the results (-1 outside them)
            Map<TermId, Integer> place = new HashMap<>();
            for (int i = 0; i < results.size(); i++) {
                place.put(results.get(i).id(), i);
            }
            int[] parentPlace = new int[results.size()];
            for (int i = 0; i < results.size(); i++) {
                parentPlace[i] = results.get(i).parent().map(place::get).orElse(-1);
            }
            int[] touched = new int[results.size()];
            long[] countedFor = new long[results.size()];
            Arrays.fill(countedFor, -1);
            // the rows come by post: a post walks up from each of its terms and stops at a term it already counted
            Consumer<Object[]> walk = row -> {
                long post = (Long) row[1];
                Integer at = place.get(TermId.of((Long) row[0]));
                int i = at == null ? -1 : at;
                while (i >= 0 && countedFor[i] != post) {
                    countedFor[i] = post;
                    touched[i]++;
                    i = parentPlace[i];
                }
            };
            if (ids.size() <= ID_CHUNK) {
                try (Stream<Object[]> rows = assignments(site, ids, taxonomy)) {
                    rows.forEach(walk);
                }
            } else {
                // the ids in chunks, each well below the drivers' limit on bound parameters; a post's rows from every
                // chunk brought together again, so it still counts once at each term it reaches
                List<Object[]> rows = new ArrayList<>();
                for (int from = 0; from < ids.size(); from += ID_CHUNK) {
                    try (Stream<Object[]> chunk =
                            assignments(site, ids.subList(from, Math.min(ids.size(), from + ID_CHUNK)), taxonomy)) {
                        chunk.forEach(rows::add);
                    }
                }
                rows.sort(Comparator.comparingLong(row -> (Long) row[1]));
                rows.forEach(walk);
            }
            for (int i = 0; i < results.size(); i++) {
                if (touched[i] > 0) {
                    counts.put(results.get(i).id(), touched[i]);
                }
            }
        }
        if (counts.isEmpty()) {
            return results;
        }
        return results.stream()
                .map(term -> counts.containsKey(term.id())
                        ? new TermSnapshot(
                                term.id(),
                                term.site(),
                                term.taxonomy(),
                                term.name(),
                                term.slug(),
                                term.description(),
                                term.parent(),
                                counts.get(term.id()),
                                term.version())
                        : term)
                .toList();
    }

    /** The published posts of {@code taxonomy}'s types assigned to the terms {@code ids}, as (term, post) rows by post. */
    private Stream<Object[]> assignments(SiteId site, List<Long> ids, TaxonomyDefinition taxonomy) {
        return terms.getEntityManager()
                .createQuery(
                        "select a.termId, a.postId from TermAssignmentEntity a, PostEntity p where a.siteId = :site"
                                + " and p.siteId = :site and p.id = a.postId and a.termId in :ids"
                                + " and p.type in :types and p.status = 'publish' order by a.postId",
                        Object[].class)
                .setParameter("site", TenantIds.param(site))
                .setParameter("ids", ids)
                .setParameter("types", taxonomy.objectTypes())
                .getResultStream();
    }

    /**
     * WordPress's hiding in a hierarchical query: a term without count stays only when a descendant has one. The counted
     * terms of the taxonomies concerned are read once, and each marks the terms above it, stopping at a term already
     * marked (so a stored loop ends the walk): the time is linear in the taxonomy's terms, whatever its depth.
     */
    private List<TermSnapshot> keepCounted(
            SiteId site, List<TermSnapshot> results, Map<String, Map<TermId, List<TermId>>> hierarchy) {
        Set<String> concerned = new LinkedHashSet<>();
        for (TermSnapshot term : results) {
            if (term.count() == 0
                    && !hierarchy
                            .getOrDefault(term.taxonomy(), Map.of())
                            .getOrDefault(term.id(), List.of())
                            .isEmpty()) {
                concerned.add(term.taxonomy());
            }
        }
        Set<TermId> marked = new HashSet<>();
        if (!concerned.isEmpty()) {
            Map<String, Map<TermId, TermId>> parents = new HashMap<>();
            for (String taxonomy : concerned) {
                Map<TermId, TermId> up = new HashMap<>();
                hierarchy
                        .getOrDefault(taxonomy, Map.of())
                        .forEach((parent, children) -> children.forEach(child -> {
                            if (!child.equals(parent)) {
                                up.put(child, parent);
                            }
                        }));
                parents.put(taxonomy, up);
            }
            terms.getEntityManager()
                    .createQuery(
                            "select t.id, t.taxonomy from TermEntity t where t.siteId = :site"
                                    + " and t.taxonomy in :taxonomies and t.termCount > 0",
                            Object[].class)
                    .setParameter("site", TenantIds.param(site))
                    .setParameter("taxonomies", List.copyOf(concerned))
                    .getResultStream()
                    .forEach(row -> {
                        Map<TermId, TermId> up = parents.get((String) row[1]);
                        TermId above = up.get(TermId.of((Long) row[0]));
                        while (above != null && marked.add(above)) {
                            above = up.get(above);
                        }
                    });
        }
        List<TermSnapshot> kept = new ArrayList<>();
        for (TermSnapshot term : results) {
            if (term.count() > 0 || marked.contains(term.id())) {
                kept.add(term);
            }
        }
        return kept;
    }

    /** WordPress's absolute value of a count: the magnitude, never negative, capped at the largest int. */
    private static int absolute(int value) {
        return value == Integer.MIN_VALUE ? Integer.MAX_VALUE : Math.abs(value);
    }

    private static List<Long> ids(List<TermId> ids) {
        return ids.stream().map(TermId::value).toList();
    }

    /** {@code %text%} with {@code !}, {@code %} and {@code _} escaped by {@code !}, so they match literally. */
    static String like(String text) {
        StringBuilder out = new StringBuilder(text.length() + 2).append('%');
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '!' || c == '%' || c == '_') {
                out.append('!');
            }
            out.append(c);
        }
        return out.append('%').toString();
    }
}
