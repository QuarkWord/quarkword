package org.quarkword.posts.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.security.identity.SecurityIdentity;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.core.PostId;
import org.quarkword.core.SiteId;
import org.quarkword.core.TermId;
import org.quarkword.core.UserId;
import org.quarkword.persistence.SiteScopedNativeSql;
import org.quarkword.posts.AdjacentPosts;
import org.quarkword.posts.PostChanges;
import org.quarkword.posts.PostSnapshot;
import org.quarkword.posts.Posts;
import org.quarkword.posts.TaxClause;
import org.quarkword.posts.TermCondition;
import org.quarkword.posts.TermConditionProvider;

/**
 * {@code get_adjacent_post} as WordPress 7.1.3 answers it on a site shaped like the recorded one (Europe/Paris):
 * {@code prev} on 1 March 2026, {@code main} and {@code sametime} (created later) both at 4 March 05:06:07, {@code
 * protected} (password) on 5 March, {@code private} (bob's) on 6 March, {@code next} (no title) on 8 March and {@code
 * next2} on 9 March, a draft, an earlier post {@code paged} on 17 February and three pages with one date. Terms come
 * from a test provider: categories {@code news}, {@code local}, {@code other}, tags {@code zeta} and {@code alpha}.
 * The large-site case writes its posts with plain JDBC, each row naming its site.
 */
@SiteScopedNativeSql
class AdjacentPostsDbTest {

    static final long NEWS = 2;
    static final long LOCAL = 3;
    static final long OTHER = 4;
    static final long ZETA = 5;
    static final long ALPHA = 6;

    /**
     * Terms by post: each post's term ids per taxonomy. {@code category} and {@code post_tag} are registered, for
     * posts only.
     */
    @ApplicationScoped
    static class TestTerms implements TermConditionProvider {

        static final Map<Long, Map<String, List<Long>>> ASSIGNED = new ConcurrentHashMap<>();

        static final Set<String> TAXONOMIES = Set.of("category", "post_tag");

        @Override
        public boolean registered(String taxonomy) {
            return TAXONOMIES.contains(taxonomy);
        }

        @Override
        public List<Long> assignedTerms(SiteId site, PostSnapshot post, String taxonomy) {
            if (!post.type().equals("post")) {
                return List.of();
            }
            return ASSIGNED.getOrDefault(post.id().value(), Map.of()).getOrDefault(taxonomy, List.of());
        }

        @Override
        public TermCondition condition(SiteId site, TaxClause clause, String postId, String paramPrefix) {
            TaxClause.Terms terms = (TaxClause.Terms) clause;
            return new TermCondition.Jpql(
                    postId + " in :" + paramPrefix + "ids", Map.of(paramPrefix + "ids", posts(terms.termIds())));
        }

        @Override
        public TermCondition withoutTerms(SiteId site, List<Long> termIds, String postId, String paramPrefix) {
            List<Long> having = posts(termIds);
            if (having.size() == 1 && having.getFirst() == 0L) {
                return new TermCondition.None();
            }
            return new TermCondition.Jpql(
                    postId + " not in :" + paramPrefix + "ids", Map.of(paramPrefix + "ids", having));
        }

        /** The posts with any of the terms, in any taxonomy; {@code [0]} for none, so the list is never empty. */
        private static List<Long> posts(List<Long> termIds) {
            List<Long> found = new ArrayList<>();
            ASSIGNED.forEach((post, byTaxonomy) -> {
                if (byTaxonomy.values().stream().flatMap(List::stream).anyMatch(termIds::contains)) {
                    found.add(post);
                }
            });
            return found.isEmpty() ? List.of(0L) : found;
        }
    }

    @RegisterExtension
    static final QuarkusExtensionTest app = PostsApp.with(AdjacentPostsDbTest.class, TestTerms.class, TestClock.class);

    @Inject
    @DataSource("quarkword")
    AgroalDataSource dataSource;

    @Inject
    Posts posts;

    @Inject
    AdjacentPosts adjacent;

    @Inject
    TestClock clock;

    SiteId site;
    UserId admin;
    UserId bob;
    UserId eve;
    final Map<String, PostSnapshot> named = new LinkedHashMap<>();

    @BeforeEach
    void setUp() throws Exception {
        clock.set(Instant.parse("2026-12-08T09:00:00Z"));
        site = TestData.siteIn(dataSource, "Europe/Paris");
        admin = member("administrator");
        bob = member("author");
        eve = member("subscriber");
        named.clear();
        TestTerms.ASSIGNED.clear();
        post("paged", "post", "publish", "Paged", "2026-02-17 10:00:00", "", admin);
        post("prev", "post", "publish", "Earlier post", "2026-03-01 10:00:00", "", bob, OTHER);
        post("main", "post", "publish", "Hello", "2026-03-04 05:06:07", "", bob, LOCAL, NEWS);
        tags("main", ZETA, ALPHA);
        post("next", "post", "publish", "", "2026-03-08 10:00:00", "", bob, OTHER);
        post("next2", "post", "publish", "Later in news", "2026-03-09 10:00:00", "", bob, NEWS);
        post("sametime", "post", "publish", "Same time", "2026-03-04 05:06:07", "", bob, LOCAL);
        post("protected", "post", "publish", "Locked", "2026-03-05 10:00:00", "secret", bob);
        post("private", "post", "private", "Mine", "2026-03-06 10:00:00", "", bob);
        post("draft", "post", "draft", "Draft one", "2026-03-07 10:00:00", "", bob);
        post("pg_grand", "page", "publish", "Grand & Co", "2026-12-08 09:29:32", "", admin);
        post("pg_parent", "page", "publish", "", "2026-12-08 09:29:32", "", admin);
        post("pg_child", "page", "publish", "Child", "2026-12-08 09:29:32", "", admin);
    }

    /** A user of {@code role}: on a single site, roles are the main site's memberships. */
    private UserId member(String role) {
        return TestData.memberOfMain(dataSource, role);
    }

    private void post(
            String name,
            String type,
            String status,
            String title,
            String date,
            String password,
            UserId author,
            long... categories)
            throws Exception {
        PostSnapshot created = Identities.onSite(
                site,
                Identities.system(),
                () -> posts.create(PostChanges.builder()
                        .type(type)
                        .status(status)
                        .title(title)
                        .content("Words of " + name + ".")
                        .password(password)
                        .author(author)
                        .date(LocalDateTime.parse(date.replace(' ', 'T')))
                        .build()));
        named.put(name, created);
        if (categories.length > 0) {
            assign(name, "category", categories);
        }
    }

    private void tags(String name, long... tags) {
        assign(name, "post_tag", tags);
    }

    private void assign(String name, String taxonomy, long... terms) {
        List<Long> ids = new ArrayList<>();
        for (long term : terms) {
            ids.add(term);
        }
        TestTerms.ASSIGNED
                .computeIfAbsent(named.get(name).id().value(), ignored -> new ConcurrentHashMap<>())
                .put(taxonomy, ids);
    }

    /** The names of the previous and the next post of {@code name}, {@code -} for none. */
    private List<String> around(
            String name, SecurityIdentity viewer, boolean inSameTerm, String taxonomy, long... excluded)
            throws Exception {
        List<TermId> terms = new ArrayList<>();
        for (long term : excluded) {
            terms.add(TermId.of(term));
        }
        PostSnapshot post = named.get(name);
        return Identities.onSite(
                site,
                viewer,
                () -> List.of(
                        nameOf(adjacent.adjacent(post, true, inSameTerm, terms, taxonomy)),
                        nameOf(adjacent.adjacent(post, false, inSameTerm, terms, taxonomy))));
    }

    private List<String> around(String name, SecurityIdentity viewer) throws Exception {
        return around(name, viewer, false, "category");
    }

    private String nameOf(Optional<PostSnapshot> post) {
        if (post.isEmpty()) {
            return "-";
        }
        PostId id = post.get().id();
        return named.entrySet().stream()
                .filter(entry -> entry.getValue().id().equals(id))
                .map(Map.Entry::getKey)
                .findFirst()
                .orElse("#" + id.value());
    }

    @Test
    void neighboursByDateWithEqualDatesOrderedById() throws Exception {
        SecurityIdentity visitor = Identities.anonymous();
        assertThat(around("main", visitor)).containsExactly("prev", "sametime");
        assertThat(around("sametime", visitor)).containsExactly("main", "protected");
        assertThat(around("prev", visitor)).containsExactly("paged", "main");
    }

    @Test
    void aProtectedPostIsAdjacentAndAPrivateOneOnlyForThoseWhoMayReadIt() throws Exception {
        assertThat(around("protected", Identities.anonymous())).containsExactly("sametime", "next");
        assertThat(around("protected", Identities.user(admin))).containsExactly("sametime", "private");
        // bob may not read others' private posts, but this one is his
        assertThat(around("protected", Identities.user(bob))).containsExactly("sametime", "private");
        assertThat(around("protected", Identities.user(eve))).containsExactly("sametime", "next");
        assertThat(around("private", Identities.user(admin))).containsExactly("protected", "next");
    }

    @Test
    void pagesAreAdjacentAmongPages() throws Exception {
        assertThat(around("pg_parent", Identities.anonymous())).containsExactly("pg_grand", "pg_child");
    }

    @Test
    void inTheSameTerm() throws Exception {
        SecurityIdentity visitor = Identities.anonymous();
        assertThat(around("main", visitor, true, "category")).containsExactly("-", "sametime");
        assertThat(around("sametime", visitor, true, "category")).containsExactly("main", "-");
        // prev has no tag, and no post shares one of main's
        assertThat(around("prev", visitor, true, "post_tag")).containsExactly("-", "-");
        assertThat(around("main", visitor, true, "post_tag")).containsExactly("-", "-");
    }

    @Test
    void anUnregisteredTaxonomyFindsNothing() throws Exception {
        SecurityIdentity visitor = Identities.anonymous();
        assertThat(around("main", visitor, true, "nope")).containsExactly("-", "-");
        assertThat(around("main", visitor, false, "nope")).containsExactly("-", "-");
    }

    @Test
    void excludedTermsSkipPostsInAnyTaxonomy() throws Exception {
        SecurityIdentity visitor = Identities.anonymous();
        assertThat(around("main", visitor, false, "category", LOCAL)).containsExactly("prev", "protected");
        assertThat(around("main", visitor, false, "category", LOCAL, ZETA)).containsExactly("prev", "protected");
        assertThat(around("main", visitor, false, "category", OTHER)).containsExactly("paged", "sametime");
        assertThat(around("main", visitor, true, "category", LOCAL)).containsExactly("-", "next2");
        assertThat(around("main", visitor, true, "category", LOCAL, NEWS)).containsExactly("-", "-");
        assertThat(around("main", visitor, false, "category", 999)).containsExactly("prev", "sametime");
    }

    /** A post of the unregistered type {@code orphan}, written past the service, published at UTC {@code date}. */
    private PostSnapshot orphan(String name, String status, String date, UserId author) throws Exception {
        PostId id = TestData.post(dataSource, site, "orphan", status, name, name);
        String at = TestDb.kind().equals("postgresql") ? "timestamptz '" + date + "+00'" : "'" + date + "'";
        Jdbc.update(
                dataSource,
                "update qw_post set published_at = " + at + ", author_id = ? where id = ?",
                author.value(),
                id.value());
        PostSnapshot post = Identities.onSite(site, Identities.system(), () -> posts.find(id))
                .orElseThrow();
        named.put(name, post);
        return post;
    }

    @Test
    void anUnregisteredTypeAsksForItsOwnReadPrivateCapability() throws Exception {
        // the administrator holds read_private_posts but not read_private_orphans, so another user's private orphan
        // is not adjacent for them; its author sees it
        orphan("o1", "publish", "2025-07-01 10:00:00", admin);
        orphan("o2", "private", "2025-07-02 10:00:00", bob);
        orphan("o3", "publish", "2025-07-03 10:00:00", admin);
        assertThat(around("o1", Identities.user(admin))).containsExactly("-", "o3");
        assertThat(around("o3", Identities.user(admin))).containsExactly("o1", "-");
        assertThat(around("o1", Identities.user(bob))).containsExactly("-", "o2");
    }

    /**
     * A site with 5,000 published posts an hour apart, two of them at the same time: every neighbour is the post next
     * by date, then by id, found by one query each that reads the type and status index in date order, so asking
     * around 200 posts stays within the time limit on a large site.
     */
    @Test
    @Timeout(120)
    void aLargeSiteFindsEachNeighbourByDate() throws Exception {
        int count = 5_000;
        SiteId large = TestData.siteIn(dataSource, "UTC");
        Instant first = Instant.parse("2020-01-01T00:00:00Z");
        List<Long> ids = new ArrayList<>();
        try (var connection = dataSource.getConnection();
                var insert = connection.prepareStatement("insert into qw_post (site_id, type, status, slug, title,"
                        + " content, excerpt, published_at, created_at, modified_at, comment_status, ping_status, guid)"
                        + " values (?, 'post', 'publish', ?, ?, '', '', " + TestDb.instant() + ", " + TestDb.now()
                        + ", " + TestDb.now() + ", 'open', 'open', ?)")) {
            for (int i = 0; i < count; i++) {
                // posts 2500 and 2501 share their date
                Instant date = first.plus(i == 2501 ? 2500 : i, ChronoUnit.HOURS);
                insert.setLong(1, large.value());
                insert.setString(2, "large-" + i);
                insert.setString(3, "Large " + i);
                insert.setString(4, TestDb.instantText(date.toString()));
                insert.setString(5, "large-guid-" + large.value() + "-" + i);
                insert.addBatch();
            }
            insert.executeBatch();
        }
        // inserted in date order, the two posts with one date in id order
        Jdbc.strings(dataSource, "select id from qw_post where site_id = ? order by id", large.value())
                .forEach(id -> ids.add(Long.parseLong(id)));
        assertThat(ids).hasSize(count);
        long started = System.nanoTime();
        Identities.onSite(large, Identities.anonymous(), () -> {
            for (int i = 1; i < count - 1; i += 25) {
                PostSnapshot post = posts.find(PostId.of(ids.get(i))).orElseThrow();
                assertThat(adjacent.adjacent(post, true, false, List.of(), "category")
                                .map(p -> p.id().value()))
                        .as("before post %d", i)
                        .contains(ids.get(i - 1));
                assertThat(adjacent.adjacent(post, false, false, List.of(), "category")
                                .map(p -> p.id().value()))
                        .as("after post %d", i)
                        .contains(ids.get(i + 1));
            }
            // the two posts with one date: by id
            PostSnapshot tieFirst = posts.find(PostId.of(ids.get(2500))).orElseThrow();
            assertThat(adjacent.adjacent(tieFirst, false, false, List.of(), "category")
                            .map(p -> p.id().value()))
                    .contains(ids.get(2501));
            PostSnapshot tieSecond = posts.find(PostId.of(ids.get(2501))).orElseThrow();
            assertThat(adjacent.adjacent(tieSecond, true, false, List.of(), "category")
                            .map(p -> p.id().value()))
                    .contains(ids.get(2500));
            // the ends of the site
            PostSnapshot oldest = posts.find(PostId.of(ids.get(0))).orElseThrow();
            assertThat(adjacent.adjacent(oldest, true, false, List.of(), "category"))
                    .isEmpty();
            return null;
        });
        assertThat(Duration.ofNanos(System.nanoTime() - started)).isLessThan(Duration.ofSeconds(60));
    }
}
