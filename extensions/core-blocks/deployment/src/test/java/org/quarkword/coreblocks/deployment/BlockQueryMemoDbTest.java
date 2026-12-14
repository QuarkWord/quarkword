package org.quarkword.coreblocks.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.node.TextNode;
import io.quarkus.hibernate.orm.PersistenceUnit;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.blocksrender.runtime.Pipeline;
import org.quarkword.blocksrender.runtime.ScopeAccess;
import org.quarkword.core.PostId;
import org.quarkword.core.RenderContext;
import org.quarkword.core.RenderPost;
import org.quarkword.core.SiteId;
import org.quarkword.persistence.SiteScope;
import org.quarkword.posts.PostMeta;
import org.quarkword.posts.PostSnapshot;
import org.quarkword.posts.Posts;
import org.quarkword.security.RunAs;
import org.quarkword.security.SystemIdentity;

/**
 * The request's block queries are read once, as WordPress's query cache answers an identical {@code WP_Query} of the
 * same request without SQL (php: a post-template with a total, two totals, a post-template with pagination, total and
 * no-results, and two Query blocks with the same settings each run what one post-template runs; two latest-posts lists
 * run what one runs, without the found-rows count). Queries with other settings, a random order, another viewer or a
 * write in between are read again.
 */
class BlockQueryMemoDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = CoreBlocksApp.with(
            BlockQueryMemoDbTest.class,
            CoreRenders.class,
            TestMainQueries.class,
            PostFixtures.class,
            PostFixtures.Provisioner.class,
            Jdbc.class);

    static final String TEMPLATE = "<!-- wp:post-template --><!-- wp:post-title /--><!-- /wp:post-template -->";

    static final String TOTAL = "<!-- wp:query-total /-->";

    static final String PAGINATION = "<!-- wp:query-pagination --><!-- wp:query-pagination-previous /-->"
            + "<!-- wp:query-pagination-numbers /--><!-- wp:query-pagination-next /--><!-- /wp:query-pagination -->";

    static final String NO_RESULTS = "<!-- wp:query-no-results --><!-- wp:paragraph --><p>None</p>"
            + "<!-- /wp:paragraph --><!-- /wp:query-no-results -->";

    static final String LATEST = "<!-- wp:latest-posts {\"postsToShow\":3} /-->";

    @Inject
    PostFixtures fixtures;

    @Inject
    TestMainQueries queries;

    @Inject
    Pipeline pipeline;

    @Inject
    Posts posts;

    @Inject
    PostMeta postMeta;

    @Inject
    SiteScope sites;

    @Inject
    SystemIdentity system;

    @Inject
    RunAs runAs;

    @Inject
    @PersistenceUnit("quarkword")
    SessionFactory sessions;

    PostFixtures.ListSite site;

    @BeforeEach
    void site() throws Exception {
        site = fixtures.listSite();
    }

    @AfterEach
    void cleanUp() throws Exception {
        fixtures.cleanUp();
    }

    /** A Query block of {@code perPage} posts a page, newest first, holding {@code inner}. */
    static String query(int id, int perPage, String order, String inner) {
        return "<!-- wp:query {\"queryId\":" + id + ",\"query\":{\"perPage\":" + perPage + ",\"pages\":0,"
                + "\"offset\":0,\"postType\":\"post\",\"order\":\"desc\",\"orderBy\":\"" + order + "\",\"author\":\"\","
                + "\"search\":\"\",\"exclude\":[],\"sticky\":\"\",\"inherit\":false}} --><div class=\"wp-block-query\">"
                + inner + "</div><!-- /wp:query -->";
    }

    static String query(String inner) {
        return query(1, 3, "date", inner);
    }

    @Test
    void aQueryBlockReadsItsPostsOnce() {
        // the first render reads what every render of the site reads once
        render(query(TEMPLATE + TOTAL));
        long template = statements(() -> render(query(TEMPLATE)));
        long total = statements(() -> render(query(TOTAL)));
        assertThat(template).isPositive();
        assertThat(total).isPositive();
        // php: post-template + total 14, as post-template alone; two totals 12, as one
        assertThat(statements(() -> render(query(TEMPLATE + TOTAL)))).isEqualTo(template);
        assertThat(statements(() -> render(query(TOTAL + TOTAL)))).isEqualTo(total);
        // php: post-template, previous, numbers, next, total and no-results 14
        String all = render(query(TEMPLATE + PAGINATION + TOTAL + NO_RESULTS));
        assertThat(found(all)).isPositive();
        assertThat(all).doesNotContain("None");
        assertThat(statements(() -> render(query(TEMPLATE + PAGINATION + TOTAL + NO_RESULTS))))
                .isEqualTo(statements(() -> render(query(TEMPLATE + PAGINATION))));
        // php: two Query blocks with the same settings (another queryId) 14, as one
        String two = render(query(1, 3, "date", TEMPLATE + TOTAL) + query(2, 3, "date", TEMPLATE + TOTAL));
        assertThat(count(two, found(two) + " results found")).isEqualTo(2);
        assertThat(statements(() -> render(query(1, 3, "date", TEMPLATE + TOTAL) + query(2, 3, "date", TEMPLATE))))
                .isEqualTo(template);
    }

    @Test
    void otherSettingsAndARandomOrderAreReadAgain() {
        render(query(TOTAL));
        long total = statements(() -> render(query(TOTAL)));
        // php: two Query blocks of 3 and 4 a page run two queries
        assertThat(statements(() -> render(query(1, 3, "date", TOTAL) + query(2, 4, "date", TOTAL))))
                .isGreaterThan(total);
        // php: a random order is never kept: two totals run two queries
        render(query(1, 3, "rand", TOTAL));
        long random = statements(() -> render(query(1, 3, "rand", TOTAL)));
        assertThat(statements(() -> render(query(1, 3, "rand", TOTAL + TOTAL)))).isGreaterThan(random);
    }

    @Test
    void latestPostsListsAreReadOnceWithoutACount() {
        render(LATEST);
        long one = statements(() -> render(LATEST));
        // php: two lists of the same query run what one runs (9 statements for a list of titles)
        assertThat(statements(
                        () -> render(LATEST + "<!-- wp:latest-posts {\"postsToShow\":3,\"displayAuthor\":true} /-->")))
                .isEqualTo(one);
        // php: get_posts passes no_found_rows: the list's query is one statement; its posts, authors and terms are
        // read once more for the list
        assertThat(one).isEqualTo(LATEST_STATEMENTS);
    }

    /** The statements of a three-post latest-posts list of titles: its query, then what the list primes. */
    static final long LATEST_STATEMENTS = 10;

    @Test
    void writesInTheRequestAreSeen() throws Exception {
        List<String> seen = new ArrayList<>();
        request(() -> {
            seen.add(pipeline.doBlocks(query(TEMPLATE + TOTAL), context()));
            PostSnapshot newest =
                    fixtures.create(PostFixtures.post("Newest", "<p>New.</p>").status("publish"));
            seen.add(pipeline.doBlocks(query(TEMPLATE + TOTAL), context()));
            fixtures.sticky(site.post("alpha"));
            seen.add(pipeline.doBlocks(query(TEMPLATE + TOTAL), context()));
            system.call(() -> posts.trash(newest.id()));
            seen.add(pipeline.doBlocks(query(TEMPLATE + TOTAL), context()));
            seen.add(pipeline.doBlocks(LATEST, context()));
            return null;
        });
        long before = found(seen.get(0));
        assertThat(seen.get(0)).doesNotContain("Newest").doesNotContain(">Alpha<");
        // php: a post inserted in the request is listed by the next render
        assertThat(found(seen.get(1))).isEqualTo(before + 1);
        assertThat(seen.get(1)).contains(">Newest<").doesNotContain(">Alpha<");
        // a post stuck in the request joins the first page
        assertThat(found(seen.get(2))).isEqualTo(before + 1);
        assertThat(seen.get(2)).contains(">Alpha<", ">Newest<");
        // and a trashed one is gone, from the latest posts too
        assertThat(found(seen.get(3))).isEqualTo(before);
        assertThat(seen.get(3)).doesNotContain("Newest");
        assertThat(seen.get(4)).doesNotContain("Newest");
    }

    @Test
    void aMetaWriteInTheRequestReadsTheQueryAgain() throws Exception {
        long[] counts = new long[2];
        request(() -> {
            pipeline.doBlocks(query(TOTAL), context());
            counts[0] = statements(() -> pipeline.doBlocks(query(TOTAL), context()));
            system.call(() -> postMeta.update(site.post("alpha").id(), "colour", TextNode.valueOf("red")));
            counts[1] = statements(() -> pipeline.doBlocks(query(TOTAL), context()));
            return null;
        });
        // a kept query reads nothing; php: after update_post_meta of a listed post WordPress runs the query again
        assertThat(counts[0]).isZero();
        assertThat(counts[1]).isPositive();
    }

    @Test
    void viewersAreKeptApart() throws Exception {
        List<String> seen = new ArrayList<>();
        request(() -> {
            seen.add(pipeline.doBlocks(query(TEMPLATE + TOTAL), context()));
            seen.add(runAs.call(site.bob().id(), () -> pipeline.doBlocks(query(TEMPLATE + TOTAL), context())));
            seen.add(pipeline.doBlocks(query(TEMPLATE + TOTAL), context()));
            return null;
        });
        // an editor reads the private post a visitor does not, in the same request
        assertThat(seen.get(0)).doesNotContain("Foxtrot");
        assertThat(found(seen.get(1))).isEqualTo(found(seen.get(0)) + 1);
        assertThat(seen.get(2)).isEqualTo(seen.get(0));
    }

    // ---- helpers

    /** {@code work} in one request of the main site, with alpha as the page shown, so writes join the request. */
    private void request(java.util.concurrent.Callable<Object> work) throws Exception {
        sites.call(
                PostFixtures.MAIN,
                () -> ScopeAccess.run(() -> {
                    queries.set(TestMainQueries.singular(site.post("alpha")));
                    try {
                        return work.call();
                    } catch (Exception e) {
                        throw new IllegalStateException(e);
                    }
                }));
    }

    /** {@code markup} on alpha's page, for a visitor, in a request of its own. */
    private String render(String markup) {
        return CoreRenders.inRequest(scope -> {
                    queries.set(TestMainQueries.singular(site.post("alpha")));
                    return pipeline.doBlocks(markup, context());
                })
                .html();
    }

    /** The statements {@code work} prepared. */
    private long statements(Supplier<String> work) {
        Statistics statistics = sessions.getStatistics();
        statistics.setStatisticsEnabled(true);
        try {
            long start = statistics.getPrepareStatementCount();
            work.get();
            return statistics.getPrepareStatementCount() - start;
        } finally {
            statistics.setStatisticsEnabled(false);
        }
    }

    /** A visitor's render context on the main site, with alpha as the global post. */
    private RenderContext context() {
        RenderPost global = site.post("alpha").renderPost();
        return new RenderContext() {
            @Override
            public SiteId site() {
                return PostFixtures.MAIN;
            }

            @Override
            public Optional<RenderPost> post() {
                return Optional.of(global);
            }

            @Override
            public boolean passwordGiven(PostId id) {
                return false;
            }
        };
    }

    /** The number of a total's "N results found". */
    private static long found(String html) {
        int end = html.indexOf(" results found");
        assertThat(end).as(html).isPositive();
        int start = end;
        while (start > 0 && Character.isDigit(html.charAt(start - 1))) {
            start--;
        }
        return Long.parseLong(html.substring(start, end));
    }

    private static int count(String text, String part) {
        int n = 0;
        for (int at = text.indexOf(part); at >= 0; at = text.indexOf(part, at + 1)) {
            n++;
        }
        return n;
    }
}
