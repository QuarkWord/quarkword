package org.quarkword.taxonomy.runtime;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.persistence.TypedQuery;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.function.Predicate;
import org.quarkword.core.SiteId;
import org.quarkword.core.TaxonomyDefinition;
import org.quarkword.core.TermId;
import org.quarkword.persistence.runtime.Dialects;
import org.quarkword.persistence.runtime.TenantIds;
import org.quarkword.taxonomy.Taxonomies;

/**
 * The reads of the term write path. Names compare ignoring case through the databases' {@code lower()} (accents
 * count); slugs compare exactly; names are ordered by the code points of their lower-cased form, then by id.
 *
 * <p>Every lookup by name or slug is answered from an index: {@code (site_id, lower(name), taxonomy)} for names,
 * the unique {@code (site_id, taxonomy, slug)} and {@code (site_id, slug)} for slugs, {@code (site_id, taxonomy,
 * name)} for an exact name. A lookup by name reads the terms that hold the name, never the taxonomy: at most
 * {@value #NAME_READ} of them at once, and in id order when more hold it.
 */
@ApplicationScoped
public class TermLookups {

    @Inject
    TermRepository terms;

    @Inject
    TermSlugs slugs;

    @Inject
    Taxonomies taxonomies;

    public Optional<TermEntity> find(SiteId site, TermId id, String taxonomy) {
        return terms.findTerm(site, id, taxonomy);
    }

    /** How many terms holding one name a lookup reads at once. */
    public static final int NAME_READ = 1_000;

    /** A term as a lookup by name reads it. */
    private record Named(long id, String name, String slug, Long parentId) {

        DuplicateNames.Stored stored() {
            return new DuplicateNames.Stored(
                    TermId.of(id), name, slug, Optional.ofNullable(parentId).map(TermId::of));
        }
    }

    /**
     * The terms the duplicate-name check of a new term needs, of the taxonomy's terms under {@code parent} (top level
     * when empty): the term with the lowest id whose name equals {@code name} after lowering the letters A to Z, and
     * the term with the lowest id that holds the exact name, when that is another one. Empty when no term under the
     * parent has the name. The database's {@code lower()} finds the terms to compare, so it must lower A to Z, as
     * every locale does but those with a dotless i.
     */
    public List<DuplicateNames.Stored> nameCandidates(
            SiteId site, String taxonomy, Optional<TermId> parent, String name) {
        OptionalLong under = OptionalLong.of(parent.map(TermId::value).orElse(0L));
        String folded = TermText.asciiLower(name);
        Optional<Named> match = lowestNamed(
                site,
                taxonomy,
                name,
                under,
                term -> TermText.asciiLower(term.name()).equals(folded));
        if (match.isEmpty()) {
            return List.of();
        }
        if (match.get().name().equals(name)) {
            return List.of(match.get().stored());
        }
        Optional<Named> exact =
                lowestNamed(site, taxonomy, name, under, term -> term.name().equals(name));
        return exact.isPresent()
                ? List.of(match.get().stored(), exact.get().stored())
                : List.of(match.get().stored());
    }

    /**
     * The term with the lowest id among the taxonomy's terms whose lowered name is the lowered {@code name} and that
     * {@code accepted} takes; with {@code parent}, only terms with that parent (0: the top level).
     */
    private Optional<Named> lowestNamed(
            SiteId site, String taxonomy, String name, OptionalLong parent, Predicate<Named> accepted) {
        Predicate<Named> wanted = underParent(parent).and(accepted);
        // without an order the database finds the rows through the name's index, whatever it believes about the table
        List<Named> holders = named(site, taxonomy, name, false, 0);
        if (holders.size() < NAME_READ) {
            return holders.stream().filter(wanted).min(Comparator.comparingLong(Named::id));
        }
        // more terms hold the name than one read takes: in id order, a read at a time
        for (int from = 0; ; from += NAME_READ) {
            List<Named> page = named(site, taxonomy, name, true, from);
            Optional<Named> found = page.stream().filter(wanted).findFirst();
            if (found.isPresent() || page.size() < NAME_READ) {
                return found;
            }
        }
    }

    /** Whether a term has the parent a lookup asks for: any without one, none for 0, else that term. */
    private static Predicate<Named> underParent(OptionalLong parent) {
        if (parent.isEmpty()) {
            return term -> true;
        }
        long wanted = parent.getAsLong();
        return wanted > 0
                ? term -> term.parentId() != null && term.parentId() == wanted
                : term -> term.parentId() == null;
    }

    /**
     * The taxonomy's terms whose lowered name is the lowered {@code name}, under any parent, at most
     * {@value #NAME_READ} from {@code from} on. The parent is left to the caller on purpose: with the name as the
     * only narrow condition, the name's index is the only way to the rows, also before the database has statistics
     * about the table.
     */
    private List<Named> named(SiteId site, String taxonomy, String name, boolean inIdOrder, int from) {
        TypedQuery<Object[]> query = terms.getEntityManager()
                .createQuery(
                        "select t.id, t.name, t.slug, t.parentId from TermEntity t where t.siteId = :site"
                                + " and t.taxonomy = :taxonomy and lower(t.name) = lower(:name)"
                                + (inIdOrder ? " order by t.id" : ""),
                        Object[].class)
                .setParameter("site", TenantIds.param(site))
                .setParameter("taxonomy", taxonomy)
                .setParameter("name", name)
                .setFirstResult(from)
                .setMaxResults(NAME_READ);
        return query.getResultStream()
                .map(row -> new Named((Long) row[0], (String) row[1], (String) row[2], (Long) row[3]))
                .toList();
    }

    /** The taxonomy's term holding {@code slug} exactly. */
    public Optional<TermEntity> bySlug(SiteId site, String taxonomy, String slug) {
        return terms.find("siteId = ?1 and taxonomy = ?2 and slug = ?3", TenantIds.param(site), taxonomy, slug)
                .firstResultOptional();
    }

    /**
     * The taxonomy's first term (lowest id) whose name equals {@code text} filtered as WordPress filters a name it
     * looks up (see {@link TermText#probeName}), ignoring case.
     */
    public Optional<TermEntity> byName(SiteId site, String taxonomy, String text) {
        return byName(site, taxonomy, text, OptionalLong.empty());
    }

    /**
     * WordPress's {@code term_exists} for text: the text trimmed (a NUL too), looked up as a slug (made as for a stored
     * name's slug), then as a name; the lowest id wins; empty text finds nothing. With {@code parent} (0: top level),
     * only terms with that parent count; as in WordPress, any other parent finds nothing in a flat taxonomy, and a
     * negative one finds nothing anywhere.
     */
    public Optional<TermEntity> exists(SiteId site, String taxonomy, String text, OptionalLong parent) {
        String probe = TermText.trimmed(text);
        if (probe.isEmpty() || !parentPossible(taxonomy, parent)) {
            return Optional.empty();
        }
        TypedQuery<TermEntity> bySlug = terms.getEntityManager()
                .createQuery(
                        "select t from TermEntity t where t.siteId = :site and t.taxonomy = :taxonomy"
                                + " and t.slug = :slug" + parentCondition(parent) + " order by t.id",
                        TermEntity.class)
                .setParameter("site", TenantIds.param(site))
                .setParameter("taxonomy", taxonomy)
                .setParameter("slug", slugs.generate(site, taxonomy, probe))
                .setMaxResults(1);
        bindParent(bySlug, parent);
        Optional<TermEntity> found = bySlug.getResultStream().findFirst();
        return found.isPresent() ? found : byName(site, taxonomy, probe, parent);
    }

    private boolean parentPossible(String taxonomy, OptionalLong parent) {
        if (parent.isEmpty() || parent.getAsLong() == 0) {
            return true;
        }
        return parent.getAsLong() > 0
                && taxonomies
                        .find(taxonomy)
                        .map(TaxonomyDefinition::hierarchical)
                        .orElse(false);
    }

    private Optional<TermEntity> byName(SiteId site, String taxonomy, String text, OptionalLong parent) {
        String name = TermText.probeName(text);
        if (name.isEmpty()) {
            return Optional.empty();
        }
        return lowestNamed(site, taxonomy, name, parent, term -> true)
                .flatMap(term -> terms.findTerm(site, TermId.of(term.id()), taxonomy));
    }

    private static String parentCondition(OptionalLong parent) {
        if (parent.isEmpty()) {
            return "";
        }
        return parent.getAsLong() > 0 ? " and t.parentId = :parent" : " and t.parentId is null";
    }

    private static void bindParent(TypedQuery<?> query, OptionalLong parent) {
        if (parent.isPresent() && parent.getAsLong() > 0) {
            query.setParameter("parent", parent.getAsLong());
        }
    }

    /** The reads of the unique-slug rule for terms of {@code taxonomy} on {@code site}. */
    public UniqueTermSlugs.Lookup uniqueLookup(SiteId site, String taxonomy) {
        return new UniqueTermSlugs.Lookup() {
            @Override
            public boolean takenInTaxonomy(String slug) {
                return bySlug(site, taxonomy, slug).isPresent();
            }

            @Override
            public Optional<UniqueTermSlugs.Parent> parent(TermId id) {
                return terms.findTerm(site, id, taxonomy)
                        .map(term -> new UniqueTermSlugs.Parent(
                                term.slug, Optional.ofNullable(term.parentId).map(TermId::of)));
            }

            @Override
            public boolean existsAnywhere(String slugOrName) {
                String probe = TermText.trimmed(slugOrName);
                if (probe.isEmpty()) {
                    return false;
                }
                // two reads, so that each is answered from its index
                return terms.count(
                                        "siteId = ?1 and slug = ?2",
                                        TenantIds.param(site),
                                        slugs.generate(site, taxonomy, probe))
                                > 0
                        || terms.count(
                                        "siteId = ?1 and lower(name) = lower(?2)",
                                        TenantIds.param(site),
                                        TermText.probeName(probe))
                                > 0;
            }

            @Override
            public boolean slugTakenAnywhere(String slug, Optional<TermId> except) {
                return except.isPresent()
                        ? terms.count(
                                        "siteId = ?1 and slug = ?2 and id <> ?3",
                                        TenantIds.param(site),
                                        slug,
                                        except.get().value())
                                > 0
                        : terms.count("siteId = ?1 and slug = ?2", TenantIds.param(site), slug) > 0;
            }
        };
    }

    /**
     * The children of each term of a hierarchical taxonomy, by ascending id; empty for a flat taxonomy, as WordPress
     * keeps no hierarchy for one.
     */
    public Map<TermId, List<TermId>> children(SiteId site, TaxonomyDefinition taxonomy) {
        Map<TermId, List<TermId>> children = new LinkedHashMap<>();
        if (!taxonomy.hierarchical()) {
            return children;
        }
        terms.getEntityManager()
                .createQuery(
                        "select t.id, t.parentId from TermEntity t where t.siteId = :site and t.taxonomy = :taxonomy"
                                + " and t.parentId is not null order by t.id",
                        Object[].class)
                .setParameter("site", TenantIds.param(site))
                .setParameter("taxonomy", taxonomy.key())
                .getResultStream()
                .forEach(row -> children.computeIfAbsent(TermId.of((Long) row[1]), parent -> new ArrayList<>())
                        .add(TermId.of((Long) row[0])));
        children.replaceAll((parent, list) -> List.copyOf(list));
        return children;
    }

    /**
     * The stored parent of a term of the taxonomy; empty for a top-level term, for a term of another taxonomy and for
     * a parent that is not a term of the same taxonomy.
     */
    public Optional<TermId> storedParent(SiteId site, String taxonomy, TermId term) {
        return terms.findTerm(site, term, taxonomy)
                .flatMap(row -> Optional.ofNullable(row.parentId))
                .map(TermId::of)
                .filter(parent -> terms.findTerm(site, parent, taxonomy).isPresent());
    }

    /**
     * The name order of WordPress's term queries as QuarkWord keeps it on both databases: the code points of the
     * lower-cased name (MySQL's columns compare that way; PostgreSQL compares under {@code ucs_basic}).
     */
    public String nameOrder(String alias) {
        String lower = "lower(" + alias + ".name)";
        return Dialects.postgresql(terms.getSession()) ? "collate(" + lower + " as ucs_basic)" : lower;
    }
}
