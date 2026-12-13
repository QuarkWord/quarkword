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

    @Test
    void tenThousandTerms() throws Exception {
        // a term template over 10,000 tags lists at most 100 (D51), whatever perPage asks, with the term blocks of
        // each item read from the query: what it reads, runs and allocates is the same over 100 tags and 10,000
        String inner = "<!-- wp:term-template --><!-- wp:term-name {\"isLink\":true} /--><!-- wp:term-count /-->"
                + "<!-- wp:term-description /--><!-- /wp:term-template -->";
        List<String> markups = List.of(
                termsQuery("0", inner),
                termsQuery("99999999999", inner),
                termsQuery("-1e400", inner),
                termsQuery("[]", inner));
        Statistics statistics = sessions.getStatistics();
        statistics.setStatisticsEnabled(true);
        try {
            insertTags(0, 100);
            long[] statements = new long[markups.size()];
            long[] allocated = new long[markups.size()];
            for (int i = 0; i < markups.size(); i++) {
                String markup = markups.get(i);
                // once first, so that neither measure counts the first run's warm-up
                terms(markup);
                long start = statistics.getPrepareStatementCount();
                long bytes = allocatedBytes();
                assertThat(count(terms(markup), "<li class=\"wp-block-term ")).isEqualTo(100);
                allocated[i] = allocatedBytes() - bytes;
                statements[i] = statistics.getPrepareStatementCount() - start;
            }
            insertTags(100, POSTS);
            for (int i = 0; i < markups.size(); i++) {
                String markup = markups.get(i);
                terms(markup);
                long start = statistics.getPrepareStatementCount();
                long bytes = allocatedBytes();
                // three dynamic blocks an item, each about 200 KB with the block supports' copies of the type's
                // supports
                String html = Bounded.bounded(
                        "term template " + i + " over 10,000 tags", 3 * 100 * 1_000, () -> terms(markup));
                long grown = allocatedBytes() - bytes - allocated[i];
                long run = statistics.getPrepareStatementCount() - start;
                assertThat(count(html, "<li class=\"wp-block-term ")).as(markup).isEqualTo(100);
                assertThat(html).contains(">Bulk tag 00000</a>").doesNotContain(">Bulk tag 00100</a>");
                assertThat(run).as(markup).isEqualTo(statements[i]).isBetween(1L, 6L);
                assertThat(grown).as(markup).isLessThan(2_000_000L);
            }
        } finally {
            statistics.setStatisticsEnabled(false);
            Jdbc.update(dataSource, "delete from qw_term where site_id = 1 and slug like 'bulk-tag-%'");
        }
    }

    @Test
    void dailyArchivesOverThirtyYears() throws Exception {
        // a published post a day from 1996 to 2025: a line a day, newest first, read in one go; what the lists read
        // and run is the same for ten days and for thirty years, and what they allocate grows with what they print
        List<String> markups = List.of(
                "<!-- wp:archives {\"type\":\"daily\",\"showPostCounts\":true} /-->",
                "<!-- wp:archives {\"type\":\"weekly\",\"displayAsDropdown\":true} /-->",
                "<!-- wp:archives {\"type\":\"monthly\",\"showPostCounts\":true} /-->");
        Statistics statistics = sessions.getStatistics();
        statistics.setStatisticsEnabled(true);
        try {
            insertDays(0, 10);
            long[] statements = new long[markups.size()];
            for (int i = 0; i < markups.size(); i++) {
                String markup = markups.get(i);
                terms(markup);
                long start = statistics.getPrepareStatementCount();
                terms(markup);
                statements[i] = statistics.getPrepareStatementCount() - start;
            }
            insertDays(10, DAYS);
            String[] html = new String[markups.size()];
            for (int i = 0; i < markups.size(); i++) {
                String markup = markups.get(i);
                terms(markup);
                long start = statistics.getPrepareStatementCount();
                html[i] = Bounded.bounded("archives " + i + " over thirty years", DAYS * 100L, () -> terms(markup));
                assertThat(statistics.getPrepareStatementCount() - start)
                        .as(markup)
                        .isEqualTo(statements[i])
                        .isBetween(1L, 6L);
            }
            assertThat(count(html[0], "<li>")).isEqualTo(DAYS);
            assertThat(html[0])
                    .contains("/?m=20251231'>December 31, 2025</a>&nbsp;(1)</li>")
                    .endsWith("/?m=19960101'>January 1, 1996</a>&nbsp;(1)</li>\n</ul>");
            // the weeks of thirty years, each year's first and last split from the year around it
            assertThat(count(html[1], "<option value='")).isBetween(30 * 52, 30 * 54);
            assertThat(count(html[2], "<li>")).isEqualTo(360);
            assertThat(html[2]).contains(">February 2024</a>&nbsp;(29)</li>");
        } finally {
            statistics.setStatisticsEnabled(false);
            Jdbc.update(dataSource, "delete from qw_post where site_id = 1 and slug like 'bulk-day-%'");
        }
    }

    @Test
    void postByPostOverTenThousandPosts() throws Exception {
        // archives of posts list every published post (WordPress has no limit either), read in one statement: the
        // statements are the same for ten posts and for thirty years of them, and memory grows with the list
        List<String> markups = List.of(
                "<!-- wp:archives {\"type\":\"postbypost\"} /-->",
                "<!-- wp:archives {\"type\":\"alpha\",\"displayAsDropdown\":true} /-->");
        Statistics statistics = sessions.getStatistics();
        statistics.setStatisticsEnabled(true);
        try {
            insertDays(0, 10);
            long[] statements = new long[markups.size()];
            for (int i = 0; i < markups.size(); i++) {
                String markup = markups.get(i);
                terms(markup);
                long start = statistics.getPrepareStatementCount();
                terms(markup);
                statements[i] = statistics.getPrepareStatementCount() - start;
            }
            insertDays(10, DAYS);
            for (int i = 0; i < markups.size(); i++) {
                String markup = markups.get(i);
                terms(markup);
                long start = statistics.getPrepareStatementCount();
                String html = Bounded.bounded("archives of posts " + i, DAYS * 200L, () -> terms(markup));
                assertThat(statistics.getPrepareStatementCount() - start)
                        .as(markup)
                        .isEqualTo(statements[i])
                        .isBetween(1L, 6L);
                assertThat(count(html, i == 0 ? "<li>" : "<option value='")).isGreaterThanOrEqualTo(DAYS);
            }
        } finally {
            statistics.setStatisticsEnabled(false);
            Jdbc.update(dataSource, "delete from qw_post where site_id = 1 and slug like 'bulk-day-%'");
        }
    }

    @Test
    void postByPostOfLargePosts() throws Exception {
        // 2,000 posts of 50 KB each: the lists read their titles and links, never the bodies, so what a render
        // allocates grows with the list it prints, not with the 100 MB the posts hold
        List<String> markups = List.of(
                "<!-- wp:archives {\"type\":\"postbypost\"} /-->",
                "<!-- wp:archives {\"type\":\"alpha\",\"displayAsDropdown\":true} /-->");
        try {
            insertDays(0, 2_000, 50_000);
            for (String markup : markups) {
                String html = terms(markup);
                assertThat(count(html, "Bulk day ")).as(markup).isGreaterThanOrEqualTo(2_000);
                Bounded.bounded("archives of 2,000 large posts", html.length(), () -> terms(markup));
            }
        } finally {
            Jdbc.update(dataSource, "delete from qw_post where site_id = 1 and slug like 'bulk-day-%'");
        }
    }

    /** The days from 1996-01-01 to 2025-12-31. */
    private static final int DAYS = 10_958;

    /**
     * The main site's published posts {@code Bulk day <n>} for the days {@code from} to {@code to - 1} after
     * 1996-01-01, one a day at 10:00 UTC, in one statement.
     */
    private void insertDays(int from, int to) {
        insertDays(from, to, 0);
    }

    /** {@link #insertDays(int, int)} with a content of {@code length} letters each. */
    private void insertDays(int from, int to, int length) {
        String digit = "(select 0 as i union all select 1 union all select 2 union all select 3 union all select 4"
                + " union all select 5 union all select 6 union all select 7 union all select 8 union all select 9)";
        String date = TestDb.kind().equals("postgresql")
                ? "timestamptz '1996-01-01 10:00:00+00' + n * interval '1 day'"
                : "date_add('1996-01-01 10:00:00', interval n day)";
        Jdbc.update(
                dataSource,
                "insert into qw_post (site_id, type, status, slug, title, content, excerpt, created_at, modified_at,"
                        + " published_at, comment_status, ping_status, guid) select 1, 'post', 'publish',"
                        + " concat('bulk-day-', n), concat('Bulk day ', n), repeat('x', " + length + "), '', " + date
                        + ", " + date + ", "
                        + date + ", 'closed', 'closed', concat('bulk-day-guid-', n) from (select a.i + 10 * b.i"
                        + " + 100 * c.i + 1000 * d.i + 10000 * e.i as n from " + digit + " a cross join " + digit
                        + " b cross join " + digit + " c cross join " + digit + " d cross join " + digit
                        + " e) numbers where n >= " + from + " and n < " + to);
    }

    /** The bytes the calling thread allocated so far. */
    private static long allocatedBytes() {
        return ((com.sun.management.ThreadMXBean) java.lang.management.ManagementFactory.getThreadMXBean())
                .getCurrentThreadAllocatedBytes();
    }

    @Test
    void tenThousandCategories() throws Exception {
        // categories are hierarchical, so the term query reads every matching category and the children map and cuts
        // the list afterwards, as WordPress does; what it runs stays the same over 100 categories and 10,000, and what
        // it allocates grows with the categories read, never with the items rendered
        String inner = "<!-- wp:term-template --><!-- wp:term-name /--><!-- /wp:term-template -->";
        List<String> markups = List.of(
                categoriesQuery("\"perPage\":0,\"hideEmpty\":false,\"showNested\":false", inner),
                categoriesQuery("\"perPage\":0,\"hideEmpty\":true,\"showNested\":true", inner));
        Statistics statistics = sessions.getStatistics();
        statistics.setStatisticsEnabled(true);
        try {
            insertCategories(0, 100);
            long[] statements = new long[markups.size()];
            for (int i = 0; i < markups.size(); i++) {
                String markup = markups.get(i);
                terms(markup);
                long start = statistics.getPrepareStatementCount();
                terms(markup);
                statements[i] = statistics.getPrepareStatementCount() - start;
            }
            insertCategories(100, POSTS);
            for (int i = 0; i < markups.size(); i++) {
                String markup = markups.get(i);
                terms(markup);
                long start = statistics.getPrepareStatementCount();
                // each category read is a row and an entry of the children map, with up to 100 items rendered on
                // top: about 6 KB a category, 30 units each
                String html = Bounded.bounded("categories " + i + " over 10,000", 30 * POSTS, () -> terms(markup));
                long run = statistics.getPrepareStatementCount() - start;
                assertThat(run).as(markup).isEqualTo(statements[i]).isBetween(1L, 6L);
                if (i == 0) {
                    assertThat(count(html, "<li class=\"wp-block-term ")).isEqualTo(100);
                    assertThat(html).contains(">Bulk cat 00000</p>").doesNotContain(">Bulk cat 00100</p>");
                } else {
                    // only the five with posts, nested or not
                    assertThat(html)
                            .contains(">Bulk cat 00000</p>", ">Bulk cat 00004</p>")
                            .doesNotContain(">Bulk cat 00005</p>");
                }
            }
        } finally {
            statistics.setStatisticsEnabled(false);
            Jdbc.update(dataSource, "delete from qw_term where site_id = 1 and slug like 'bulk-cat-%'");
        }
    }

    /** A terms query of the categories, by name, with {@code values} (JSON members) as given. */
    private static String categoriesQuery(String values, String inner) {
        return "<!-- wp:terms-query {\"termQuery\":{" + values + ",\"taxonomy\":\"category\",\"order\":\"asc\","
                + "\"orderBy\":\"name\",\"include\":[],\"inherit\":false}} --><div class=\"wp-block-terms-query\">"
                + inner + "</div><!-- /wp:terms-query -->";
    }

    /**
     * The main site's top-level categories {@code Bulk cat <from>} to {@code Bulk cat <to - 1>} (five digits), in one
     * statement; the first five have a stored count of 1.
     */
    private void insertCategories(int from, int to) {
        String digit = "(select 0 as i union all select 1 union all select 2 union all select 3 union all select 4"
                + " union all select 5 union all select 6 union all select 7 union all select 8 union all select 9)";
        String padded = TestDb.kind().equals("postgresql") ? "lpad(cast(n as varchar), 5, '0')" : "lpad(n, 5, '0')";
        Jdbc.update(
                dataSource,
                "insert into qw_term (site_id, taxonomy, name, slug, description, count) select 1, 'category',"
                        + " concat('Bulk cat ', " + padded + "), concat('bulk-cat-', n), '',"
                        + " case when n < 5 then 1 else 0 end"
                        + " from (select a.i + 10 * b.i + 100 * c.i + 1000 * d.i as n from " + digit + " a cross join "
                        + digit + " b cross join " + digit + " c cross join " + digit + " d) numbers where n >= "
                        + from + " and n < " + to);
    }

    /** A terms query of every tag, empty ones too, by name, {@code perPage} as given. */
    private static String termsQuery(String perPage, String inner) {
        return "<!-- wp:terms-query {\"termQuery\":{\"perPage\":" + perPage + ",\"taxonomy\":\"post_tag\","
                + "\"order\":\"asc\",\"orderBy\":\"name\",\"include\":[],\"hideEmpty\":false,\"showNested\":false,"
                + "\"inherit\":false}} --><div class=\"wp-block-terms-query\">" + inner
                + "</div><!-- /wp:terms-query -->";
    }

    /** {@code markup} rendered for a visitor on the home page, on this thread. */
    private String terms(String markup) {
        MainQuery main = new MainQuery(
                List.of(), 0, 0, 0, 0, Set.of("is_home"), Optional.empty(), Map.of(), Optional.empty(), "/", Map.of());
        return CoreRenders.inRequestOnThisThread(scope -> {
                    queries.set(main);
                    queries.requestUri("/");
                    return pipeline.doBlocks(markup, () -> SiteId.of(1));
                })
                .html();
    }

    /** The main site's tags {@code Bulk tag <from>} to {@code Bulk tag <to - 1>} (five digits), in one statement. */
    private void insertTags(int from, int to) {
        String digit = "(select 0 as i union all select 1 union all select 2 union all select 3 union all select 4"
                + " union all select 5 union all select 6 union all select 7 union all select 8 union all select 9)";
        String padded = TestDb.kind().equals("postgresql") ? "lpad(cast(n as varchar), 5, '0')" : "lpad(n, 5, '0')";
        Jdbc.update(
                dataSource,
                "insert into qw_term (site_id, taxonomy, name, slug, description) select 1, 'post_tag',"
                        + " concat('Bulk tag ', " + padded + "), concat('bulk-tag-', n), concat('Tag ', n)"
                        + " from (select a.i + 10 * b.i + 100 * c.i + 1000 * d.i as n from " + digit + " a cross join "
                        + digit + " b cross join " + digit + " c cross join " + digit + " d) numbers where n >= "
                        + from + " and n < " + to);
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
