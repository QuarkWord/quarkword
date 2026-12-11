package org.quarkword.posts.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.core.PostId;
import org.quarkword.core.SiteId;
import org.quarkword.posts.OrderKey;
import org.quarkword.posts.PostChanges;
import org.quarkword.posts.PostOrder;
import org.quarkword.posts.PostOrders;
import org.quarkword.posts.PostQuery;
import org.quarkword.posts.PostSnapshot;
import org.quarkword.posts.Posts;

/** The random, comment-count and parent-list orderings, run on the database. */
class PostOrderKeysDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app =
            PostsApp.with(PostOrderKeysDbTest.class, Bounded.class, SqlPlaceholders.class);

    @Inject
    @DataSource("quarkword")
    AgroalDataSource dataSource;

    @Inject
    Posts posts;

    SiteId site;
    int day;

    @BeforeEach
    void setUp() {
        site = TestData.site(dataSource);
        day = 0;
    }

    private PostId create(String type, String title, PostId parent, int daysFromStart) throws Exception {
        PostChanges.Builder changes = PostChanges.builder()
                .type(type)
                .title(title)
                .status("publish")
                .dateGmt(Instant.parse("2020-01-01T00:00:00Z").plusSeconds(86_400L * daysFromStart));
        if (parent != null) {
            changes.parent(parent);
        }
        PostChanges built = changes.build();
        return Identities.onSite(site, Identities.system(), () -> posts.create(built))
                .id();
    }

    private List<PostId> ids(PostQuery.Builder query) throws Exception {
        return Identities.onSite(site, Identities.anonymous(), () -> posts.query(query.build())).posts().stream()
                .map(PostSnapshot::id)
                .toList();
    }

    private static PostQuery.Builder pages() {
        return PostQuery.builder().types("page").perPage(-1);
    }

    private static PostQuery.Builder ordered(PostQuery.Builder query, List<PostOrder> orders) {
        for (PostOrder order : orders) {
            query.orderBy(order.key(), order.ascending());
        }
        return query;
    }

    private List<PostId> elevenPosts() throws Exception {
        List<PostId> created = new ArrayList<>();
        for (int i = 0; i < 11; i++) {
            // dates run against the ids, so that ordering by date and by id differ
            created.add(create("post", "Post " + i, null, 100 - i));
        }
        return created;
    }

    @Test
    void randReturnsTheSameSet() throws Exception {
        List<PostId> created = elevenPosts();
        List<PostId> byDate = ids(PostQuery.builder().perPage(-1).orderBy(OrderKey.DATE, false));
        assertThat(byDate).containsExactlyInAnyOrderElementsOf(created);
        Set<List<PostId>> orders = new HashSet<>();
        for (int run = 0; run < 10; run++) {
            List<PostId> random = ids(PostQuery.builder().perPage(-1).orderBy(OrderKey.RAND, true));
            assertThat(random).hasSize(11).containsExactlyInAnyOrderElementsOf(byDate);
            orders.add(random);
        }
        // eleven posts give 39,916,800 orders: ten runs in one order would mean the order is not random
        assertThat(orders).hasSizeGreaterThanOrEqualTo(2);
        // a page of a random order is a page of the posts
        assertThat(ids(PostQuery.builder().perPage(3).orderBy(OrderKey.RAND, false)))
                .hasSize(3)
                .doesNotHaveDuplicates()
                .isSubsetOf(created);
    }

    /**
     * About 1 MB of repeated keys, which WordPress orders by as given: only each key's first occurrence can decide, so
     * the query orders by title then date, its statement stays short and its work bounded.
     */
    @Test
    void repeatedKeysStayBounded() throws Exception {
        List<PostId> created = elevenPosts();
        String orderby = "title date ".repeat(95_325);
        SqlPlaceholders.reset();
        List<PostId> found = Bounded.bounded("1 MB of repeated order keys", orderby.length(), () -> {
            try {
                return ids(ordered(PostQuery.builder().perPage(-1), PostOrders.parse(orderby, "asc")));
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        });
        // each key is ordered by once, so the statement stays short
        assertThat(SqlPlaceholders.longest()).isLessThan(10_000);
        // titles "Post 0" … "Post 10" ascending
        assertThat(found)
                .containsExactly(
                        created.get(0),
                        created.get(1),
                        created.get(10),
                        created.get(2),
                        created.get(3),
                        created.get(4),
                        created.get(5),
                        created.get(6),
                        created.get(7),
                        created.get(8),
                        created.get(9));
    }

    /** A seeded random order is random too: the seed does not repeat an order. */
    @Test
    void seededRandomIsRandom() throws Exception {
        List<PostId> created = elevenPosts();
        Set<List<PostId>> orders = new HashSet<>();
        for (int run = 0; run < 10; run++) {
            List<PostId> random = ids(ordered(PostQuery.builder().perPage(-1), PostOrders.parse("RAND(3)", "asc")));
            assertThat(random).containsExactlyInAnyOrderElementsOf(created);
            orders.add(random);
        }
        assertThat(orders).hasSizeGreaterThanOrEqualTo(2);
    }

    /**
     * Every post counts 0 comments, so the order falls to QuarkWord's tie rule: the id in the key's direction.
     * WordPress leaves that tie to the database, which on MySQL lists ascending ids in either direction.
     */
    @Test
    void commentCountFallsToTheId() throws Exception {
        List<PostId> created = elevenPosts();
        assertThat(ids(PostQuery.builder().perPage(-1).orderBy(OrderKey.COMMENT_COUNT, false)))
                .containsExactlyElementsOf(created.reversed());
        assertThat(ids(PostQuery.builder().perPage(-1).orderBy(OrderKey.COMMENT_COUNT, true)))
                .containsExactlyElementsOf(created);
        // the next key decides when there is one
        assertThat(ids(ordered(PostQuery.builder().perPage(-1), PostOrders.parse("comment_count date", "asc"))))
                .containsExactlyElementsOf(created.reversed());
    }

    @Test
    void parentListOrdersByThePositionOfTheParent() throws Exception {
        PostId parent = create("page", "Parent Page", null, 1);
        PostId childA = create("page", "Child A", parent, 2);
        PostId childB = create("page", "Child B", parent, 3);
        PostId other = create("page", "Other Page", null, 4);

        // WordPress: FIELD(post_parent, 0, parent), top-level pages first
        assertThat(ids(ordered(pages().parentIn(0L, parent.value()), PostOrders.parse("post_parent__in", "desc"))))
                .containsExactly(parent, other, childA, childB);
        // post_title DESC, FIELD(post_parent, parent, 0) DESC
        assertThat(ids(ordered(
                        pages().parentIn(parent.value(), 0L), PostOrders.parse("title post_parent__in", "desc"))))
                .containsExactly(parent, other, childB, childA);
        // FIELD(post_parent, childA, parent) DESC, post_title DESC
        assertThat(ids(ordered(
                        pages().parentIn(childA.value(), parent.value()),
                        PostOrders.parse("post_parent__in title", "desc"))))
                .containsExactly(childB, childA);
        // FIELD(post_parent, parent, 0) DESC, post_title DESC: the top level (position 2) before the children
        assertThat(ids(ordered(
                        pages().parentIn(parent.value(), 0L), PostOrders.parse("post_parent__in title", "desc"))))
                .containsExactly(parent, other, childB, childA);
        // without the list the key is skipped: the date with no direction, ascending
        assertThat(ids(ordered(pages(), PostOrders.parse("post_parent__in", "desc"))))
                .containsExactly(parent, childA, childB, other);
    }
}
