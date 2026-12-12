package org.quarkword.coreblocks.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.hibernate.orm.PersistenceUnit;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import java.util.Optional;
import java.util.OptionalLong;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.blocks.BlockRenderContext;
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
