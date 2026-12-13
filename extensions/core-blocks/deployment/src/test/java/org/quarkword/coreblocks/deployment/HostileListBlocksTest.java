package org.quarkword.coreblocks.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.hibernate.orm.PersistenceUnit;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Set;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.blocks.BlockRenderContext;
import org.quarkword.blocksrender.MainQuery;
import org.quarkword.blocksrender.runtime.Pipeline;
import org.quarkword.core.SiteId;
import org.quarkword.coreblocks.runtime.blocks.BlockQueries;
import org.quarkword.posts.PostPage;

/**
 * The list blocks on a large site: what they read and allocate grows with the page they show, never with the posts or
 * terms the site holds, and the statements they run grow with their queries only.
 */
class HostileListBlocksTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = CoreBlocksApp.with(
            HostileListBlocksTest.class, CoreRenders.class, TestMainQueries.class, Jdbc.class, Bounded.class);

    private static final ObjectMapper JSON = new ObjectMapper();

    private static final int POSTS = 10_000;

    @Inject
    BlockQueries blockQueries;

    @Inject
    Pipeline pipeline;

    @Inject
    TestMainQueries queries;

    @Inject
    @DataSource("quarkword")
    AgroalDataSource dataSource;

    @Inject
    @PersistenceUnit("quarkword")
    SessionFactory sessions;

    @Test
    void tenThousandPostsPerPageOne() throws Exception {
        String query = "{\"perPage\":1,\"sticky\":\"ignore\",\"order\":\"asc\",\"orderBy\":\"title\"}";
        long before = custom(query, 1).found();
        insertPosts();
        Statistics statistics = sessions.getStatistics();
        statistics.setStatisticsEnabled(true);
        try {
            long[] statements = new long[4];
            long[] pages = {1, 5_000, POSTS + before, POSTS + before + 1};
            PostPage[] found = new PostPage[pages.length];
            for (int i = 0; i < pages.length; i++) {
                long page = pages[i];
                long start = statistics.getPrepareStatementCount();
                found[i] = Bounded.bounded("page " + page, POSTS, () -> custom(query, page));
                statements[i] = statistics.getPrepareStatementCount() - start;
            }
            assertThat(found[0].posts()).hasSize(1);
            assertThat(found[0].found()).isEqualTo(POSTS + before);
            assertThat(found[0].maxPages()).isEqualTo(POSTS + before);
            assertThat(found[1].posts()).hasSize(1);
            assertThat(found[2].posts()).hasSize(1);
            assertThat(found[3].posts()).isEmpty();
            assertThat(found[3].found()).isZero();
            // the same statements on the first page and the 5,000th
            assertThat(statements[1]).isEqualTo(statements[0]);
            assertThat(statements[0]).isBetween(1L, 6L);
        } finally {
            statistics.setStatisticsEnabled(false);
            Jdbc.update(dataSource, "delete from qw_post where site_id = 1 and slug like 'bulk-list-%'");
        }
    }

    @Test
    void numbersOverFiveThousandPages() throws Exception {
        // a Query of one post a page over 10,000 posts, numbers with a midSize of 1e9: at most 100 pages on each side
        // of the current one, whatever the site holds, and the same statements on every page
        String markup = "<!-- wp:query {\"queryId\":1,\"query\":{\"perPage\":1,\"sticky\":\"ignore\"}} -->"
                + "<div class=\"wp-block-query\"><!-- wp:query-pagination-numbers {\"midSize\":1e9} /--></div>"
                + "<!-- /wp:query -->";
        insertPosts();
        Statistics statistics = sessions.getStatistics();
        statistics.setStatisticsEnabled(true);
        try {
            // a first render loads what every render shares, which the bounds below do not measure
            numbers(markup, 2);
            long[] pages = {1, 5_000, POSTS};
            long[] statements = new long[pages.length];
            String[] html = new String[pages.length];
            for (int i = 0; i < pages.length; i++) {
                long page = pages[i];
                long start = statistics.getPrepareStatementCount();
                html[i] = Bounded.bounded("numbers on page " + page, POSTS, () -> numbers(markup, page));
                statements[i] = statistics.getPrepareStatementCount() - start;
            }
            // page 1: the window from 1 to 101, the dots and the last page
            assertThat(count(html[0], "page-numbers")).isEqualTo(103);
            // page 5,000: the first page, the dots, 4,900 to 5,100, the dots and the last page
            assertThat(count(html[1], "page-numbers")).isEqualTo(205);
            assertThat(html[1])
                    .contains(">4,900</a>\n<a class=\"page-numbers\" href=\"?query-1-page=4901&#038;cst\">4,901</a>")
                    .doesNotContain(">4,899<")
                    .doesNotContain(">5,101<");
            assertThat(count(html[2], "page-numbers")).isLessThanOrEqualTo(205);
            assertThat(statements[1]).isEqualTo(statements[0]);
            assertThat(statements[2]).isEqualTo(statements[0]);
        } finally {
            statistics.setStatisticsEnabled(false);
            Jdbc.update(dataSource, "delete from qw_post where site_id = 1 and slug like 'bulk-list-%'");
        }
    }

    /** {@code markup} rendered for a visitor requesting the query's page {@code page}, on this thread. */
    private String numbers(String markup, long page) {
        String uri = "/?query-1-page=" + page;
        MainQuery main = new MainQuery(
                List.of(),
                0,
                0,
                0,
                0,
                Set.of("is_home"),
                Optional.empty(),
                Map.of(),
                Optional.empty(),
                uri,
                Map.of("query-1-page", Long.toString(page)));
        return CoreRenders.inRequestOnThisThread(scope -> {
                    queries.set(main);
                    queries.requestUri(uri);
                    return pipeline.doBlocks(markup, () -> SiteId.of(1));
                })
                .html();
    }

    private static int count(String text, String part) {
        int n = 0;
        for (int at = text.indexOf(part); at >= 0; at = text.indexOf(part, at + 1)) {
            n++;
        }
        return n;
    }

    /** Ten thousand published posts on the main site, in one statement. */
    private void insertPosts() {
        String digit = "(select 0 as i union all select 1 union all select 2 union all select 3 union all select 4"
                + " union all select 5 union all select 6 union all select 7 union all select 8 union all select 9)";
        Jdbc.update(
                dataSource,
                "insert into qw_post (site_id, type, status, slug, title, content, excerpt, created_at, modified_at,"
                        + " published_at, comment_status, ping_status, guid) select 1, 'post', 'publish',"
                        + " concat('bulk-list-', n), concat('Bulk ', n), '', '', " + now() + ", " + now() + ", "
                        + now() + ", 'closed', 'closed', concat('bulk-list-guid-', n) from (select a.i + 10 * b.i"
                        + " + 100 * c.i + 1000 * d.i as n from " + digit + " a cross join " + digit + " b cross join "
                        + digit + " c cross join " + digit + " d) numbers");
    }

    private static String now() {
        return TestDb.kind().equals("postgresql") ? "now()" : "utc_timestamp(6)";
    }

    /** The block query of {@code query} at {@code page}, for a visitor, on this thread. */
    private PostPage custom(String query, long page) {
        ObjectNode blockContext = JSON.createObjectNode();
        blockContext.put("queryId", 1);
        try {
            blockContext.set("query", JSON.readTree(query));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
        BlockRenderContext context = new BlockRenderContext(
                "core/post-template",
                JSON.createObjectNode(),
                OptionalLong.empty(),
                "",
                blockContext,
                Optional.empty());
        PostPage[] result = new PostPage[1];
        CoreRenders.inRequestOnThisThread(scope -> {
            result[0] = blockQueries.custom(context, page);
            return "";
        });
        return result[0];
    }
}
