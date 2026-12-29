package org.quarkword.taxonomy.runtime;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.context.ContextNotActiveException;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.quarkword.core.PostId;
import org.quarkword.core.SiteContext;
import org.quarkword.core.SiteId;
import org.quarkword.persistence.runtime.TenantIds;
import org.quarkword.posts.runtime.PostEntity;
import org.quarkword.posts.runtime.Slugs;
import org.quarkword.taxonomy.ThemeTermPosts;

/**
 * The theme's posts read past every capability: the {@code wp_theme} terms of the site whose name equals the
 * stylesheet, compared in Java so the database's collation never widens the match, then the newest published post of
 * the type in one of them; the published templates of a theme by slug, names and slugs compared the same way; and the
 * template rows of any status with all their theme and area terms, the names ordered in Java as WordPress's collation
 * orders them ({@link ThemeNameOrder}).
 */
@ApplicationScoped
public class JpaThemeTermPosts implements ThemeTermPosts {

    static final String TAXONOMY = "wp_theme";

    /** The taxonomy of a template part's area. */
    static final String AREA = "wp_template_part_area";

    /** The longest term name the table holds: a longer stylesheet names no term. */
    static final int NAME_LENGTH = 200;

    /** The longest slug the post table holds: a longer asked slug names no post. */
    static final int SLUG_LENGTH = 200;

    /** Names or slugs per query, well under every database's parameter limit. */
    static final int CHUNK = 1_000;

    private static final Comparator<PostEntity> NEWEST_POST_FIRST = Comparator.comparing(
                    (PostEntity post) -> post.publishedAt != null ? post.publishedAt : post.modifiedAt,
                    Comparator.nullsLast(Comparator.reverseOrder()))
            .thenComparing(post -> post.id);

    private static final Comparator<ThemeTermPost> NEWEST_FIRST = Comparator.comparing(
                    ThemeTermPost::date, Comparator.nullsLast(Comparator.reverseOrder()))
            .thenComparing(row -> row.id().value());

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
                                + " order by coalesce(p.publishedAt, p.modifiedAt) desc, p.id asc",
                        Long.class)
                .setParameter("site", TenantIds.param(siteId))
                .setParameter("terms", named)
                .setParameter("type", postType)
                .setMaxResults(1)
                .getResultStream()
                .findFirst()
                .map(PostId::of);
    }

    @Override
    @Transactional
    public List<ThemeTermPost> templates(String postType, List<String> themes, List<String> slugs, int limit) {
        if (limit < 1 || slugs == null || slugs.isEmpty()) {
            return List.of();
        }
        Set<String> asked = new LinkedHashSet<>();
        for (String slug : slugs) {
            if (slug == null) {
                continue;
            }
            String sanitized = Slugs.sanitizeTitleForQuery(slug);
            if (storable(sanitized, SLUG_LENGTH)) {
                asked.add(sanitized);
            }
        }
        if (asked.isEmpty()) {
            return List.of();
        }
        List<ThemeTermPost> found = read(postType, themes, asked);
        return found.size() > limit ? List.copyOf(found.subList(0, limit)) : found;
    }

    @Override
    @Transactional
    public List<ThemeTermPost> templates(String postType, List<String> themes) {
        return read(postType, themes, null);
    }

    /**
     * The published posts of {@code postType} on the current site under one of {@code themes}, with a slug in {@code
     * slugs} ({@code null} for any), newest first and the lower id first among equal dates. The database narrows
     * (MySQL's binary collation pads spaces, so {@code 'single '} equals {@code 'single'} there); Java compares
     * exactly.
     */
    private List<ThemeTermPost> read(String postType, List<String> themes, Set<String> slugs) {
        if (postType == null || postType.indexOf('\u0000') >= 0 || themes == null || themes.isEmpty()) {
            return List.of();
        }
        List<String> names = new ArrayList<>(new LinkedHashSet<>(themes));
        names.removeIf(name -> name == null || name.isEmpty() || !storable(name, NAME_LENGTH));
        if (names.isEmpty()) {
            return List.of();
        }
        SiteId siteId;
        try {
            if (!site.isResolved()) {
                return List.of();
            }
            siteId = site.siteId();
        } catch (ContextNotActiveException e) {
            return List.of();
        }
        Map<String, Integer> ranks = new HashMap<>();
        for (String name : names) {
            ranks.put(name, ranks.size());
        }
        Map<Long, ThemeTermPost> rows = new HashMap<>();
        for (List<String> someNames : chunks(names)) {
            if (slugs == null) {
                collect(rows, ranks, rowsOf(siteId, postType, someNames, null), null);
                continue;
            }
            for (List<String> someSlugs : chunks(new ArrayList<>(slugs))) {
                collect(rows, ranks, rowsOf(siteId, postType, someNames, someSlugs), slugs);
            }
        }
        List<ThemeTermPost> sorted = new ArrayList<>(rows.values());
        sorted.sort(NEWEST_FIRST);
        return sorted;
    }

    /** The rows of one query: id, slug, term name and date. */
    private List<Object[]> rowsOf(SiteId siteId, String postType, List<String> names, List<String> slugs) {
        var query = terms.getEntityManager()
                .createQuery(
                        "select p.id, p.slug, t.name, coalesce(p.publishedAt, p.modifiedAt)"
                                + " from PostEntity p, TermAssignmentEntity a, TermEntity t"
                                + " where p.siteId = :site and a.siteId = :site and t.siteId = :site"
                                + " and a.postId = p.id and a.termId = t.id and t.taxonomy = :taxonomy"
                                + " and t.name in :names and p.type = :type and p.status = 'publish'"
                                + (slugs == null ? "" : " and p.slug in :slugs")
                                + " order by coalesce(p.publishedAt, p.modifiedAt) desc, p.id asc",
                        Object[].class)
                .setParameter("site", TenantIds.param(siteId))
                .setParameter("taxonomy", TAXONOMY)
                .setParameter("names", names)
                .setParameter("type", postType);
        if (slugs != null) {
            query.setParameter("slugs", slugs);
        }
        return query.getResultList();
    }

    /**
     * Keeps the rows whose term name and slug are exactly asked ones; a post matched through several names is kept
     * once, as the first name in the asked order.
     */
    private static void collect(
            Map<Long, ThemeTermPost> rows, Map<String, Integer> ranks, List<Object[]> found, Set<String> slugs) {
        for (Object[] row : found) {
            String slug = (String) row[1];
            Integer rank = ranks.get((String) row[2]);
            if (rank == null || (slugs != null && !slugs.contains(slug))) {
                continue;
            }
            Long id = (Long) row[0];
            ThemeTermPost known = rows.get(id);
            if (known == null || ranks.get(known.theme()) > rank) {
                rows.put(id, new ThemeTermPost(PostId.of(id), slug, (String) row[2], (Instant) row[3]));
            }
        }
    }

    @Override
    @Transactional
    public List<TemplateRow> templateRows(
            String postType, Collection<String> statuses, List<String> themes, Optional<String> slug) {
        if (postType == null
                || postType.indexOf('\u0000') >= 0
                || statuses == null
                || statuses.isEmpty()
                || themes == null
                || slug == null
                || slug.filter(value -> !storable(value, SLUG_LENGTH)).isPresent()) {
            return List.of();
        }
        List<String> names = new ArrayList<>(new LinkedHashSet<>(themes));
        names.removeIf(name -> name == null || name.isEmpty() || !storable(name, NAME_LENGTH));
        List<String> asked = new ArrayList<>(new LinkedHashSet<>(statuses));
        asked.removeIf(status -> status == null || !storable(status, NAME_LENGTH));
        if (names.isEmpty() || asked.isEmpty()) {
            return List.of();
        }
        Optional<SiteId> siteId = resolvedSite();
        if (siteId.isEmpty()) {
            return List.of();
        }
        Set<Long> ids = new LinkedHashSet<>();
        for (List<String> someNames : chunks(names)) {
            var query = terms.getEntityManager()
                    .createQuery(
                            "select p.id, p.slug, t.name from PostEntity p, TermAssignmentEntity a, TermEntity t"
                                    + " where p.siteId = :site and a.siteId = :site and t.siteId = :site"
                                    + " and a.postId = p.id and a.termId = t.id and t.taxonomy = :taxonomy"
                                    + " and t.name in :names and p.type = :type and p.status in :statuses"
                                    + (slug.isPresent() ? " and p.slug = :slug" : ""),
                            Object[].class)
                    .setParameter("site", TenantIds.param(siteId.get()))
                    .setParameter("taxonomy", TAXONOMY)
                    .setParameter("names", someNames)
                    .setParameter("type", postType)
                    .setParameter("statuses", asked);
            slug.ifPresent(value -> query.setParameter("slug", value));
            for (Object[] row : query.getResultList()) {
                // the database narrows; names and slugs are compared exactly here
                if (someNames.contains((String) row[2])
                        && slug.map(value -> value.equals(row[1])).orElse(true)) {
                    ids.add((Long) row[0]);
                }
            }
        }
        List<PostEntity> posts = posts(siteId.get(), new ArrayList<>(ids));
        posts.removeIf(post -> !postType.equals(post.type) || !asked.contains(post.status));
        posts.sort(NEWEST_POST_FIRST);
        return withTerms(siteId.get(), posts);
    }

    @Override
    @Transactional
    public Optional<TemplateRow> templateRow(PostId post) {
        if (post == null) {
            return Optional.empty();
        }
        Optional<SiteId> siteId = resolvedSite();
        if (siteId.isEmpty()) {
            return Optional.empty();
        }
        List<PostEntity> found = posts(siteId.get(), List.of(post.value()));
        return withTerms(siteId.get(), found).stream().findFirst();
    }

    /** The current site, when one is resolved. */
    private Optional<SiteId> resolvedSite() {
        try {
            return site.isResolved() ? Optional.of(site.siteId()) : Optional.empty();
        } catch (ContextNotActiveException e) {
            return Optional.empty();
        }
    }

    /** The posts of the site with these ids, in no particular order. */
    private List<PostEntity> posts(SiteId siteId, List<Long> ids) {
        List<PostEntity> posts = new ArrayList<>();
        for (int from = 0; from < ids.size(); from += CHUNK) {
            posts.addAll(terms.getEntityManager()
                    .createQuery("select p from PostEntity p where p.siteId = :site and p.id in :ids", PostEntity.class)
                    .setParameter("site", TenantIds.param(siteId))
                    .setParameter("ids", ids.subList(from, Math.min(ids.size(), from + CHUNK)))
                    .getResultList());
        }
        return posts;
    }

    /** Each post with its theme and area term names, in the posts' order, the names in WordPress's order. */
    private List<TemplateRow> withTerms(SiteId siteId, List<PostEntity> posts) {
        Map<Long, List<Object[]>> byPost = new HashMap<>();
        List<Long> ids = posts.stream().map(post -> post.id).toList();
        for (int from = 0; from < ids.size(); from += CHUNK) {
            List<Object[]> found = terms.getEntityManager()
                    .createQuery(
                            "select a.postId, t.taxonomy, t.name, t.id from TermAssignmentEntity a, TermEntity t"
                                    + " where a.siteId = :site and t.siteId = :site and a.termId = t.id"
                                    + " and a.postId in :ids and t.taxonomy in :taxonomies",
                            Object[].class)
                    .setParameter("site", TenantIds.param(siteId))
                    .setParameter("ids", ids.subList(from, Math.min(ids.size(), from + CHUNK)))
                    .setParameter("taxonomies", List.of(TAXONOMY, AREA))
                    .getResultList();
            for (Object[] row : found) {
                byPost.computeIfAbsent((Long) row[0], id -> new ArrayList<>()).add(row);
            }
        }
        Comparator<Object[]> order = Comparator.comparing((Object[] row) -> (String) row[2], ThemeNameOrder.NAMES)
                .thenComparing(row -> (Long) row[3]);
        List<TemplateRow> rows = new ArrayList<>(posts.size());
        for (PostEntity post : posts) {
            List<Object[]> assigned = new ArrayList<>(byPost.getOrDefault(post.id, List.of()));
            assigned.sort(order);
            List<String> themeNames = new ArrayList<>();
            List<String> areaNames = new ArrayList<>();
            for (Object[] row : assigned) {
                (TAXONOMY.equals(row[1]) ? themeNames : areaNames).add((String) row[2]);
            }
            rows.add(new TemplateRow(post.toSnapshot(), themeNames, areaNames));
        }
        return rows;
    }

    /** Whether a database text column of {@code length} can hold {@code value} as it is. */
    private static boolean storable(String value, int length) {
        if (value.length() > length || value.indexOf('\u0000') >= 0) {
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

    private static List<List<String>> chunks(List<String> values) {
        List<List<String>> chunks = new ArrayList<>();
        for (int from = 0; from < values.size(); from += CHUNK) {
            chunks.add(values.subList(from, Math.min(values.size(), from + CHUNK)));
        }
        return chunks;
    }
}
