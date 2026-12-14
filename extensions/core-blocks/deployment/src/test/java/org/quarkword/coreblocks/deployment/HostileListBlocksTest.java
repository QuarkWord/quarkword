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
                // three dynamic blocks an item for 100 items: within the fixed part of the bound now that a type's
                // supports are read without a copy (each dynamic block's copies of them came to about 200 KB)
                String html = Bounded.bounded("term template " + i + " over 10,000 tags", 3 * 100, () -> terms(markup));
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
    void tenThousandTags() throws Exception {
        // a tag cloud shows at most 100 tags (the block type's most), the most used read in one statement sorted
        // by the database: what it reads, runs and allocates is the same over 100 tags and 10,000
        List<String> markups = List.of(
                "<!-- wp:tag-cloud /-->", "<!-- wp:tag-cloud {\"numberOfTags\":100,\"showTagCounts\":true} /-->");
        int[] shown = {45, 100};
        Statistics statistics = sessions.getStatistics();
        statistics.setStatisticsEnabled(true);
        try {
            insertCountedTags(0, 100);
            long[] statements = new long[markups.size()];
            long[] allocated = new long[markups.size()];
            for (int i = 0; i < markups.size(); i++) {
                String markup = markups.get(i);
                terms(markup);
                long start = statistics.getPrepareStatementCount();
                long bytes = allocatedBytes();
                assertThat(count(terms(markup), "class=\"tag-cloud-link ")).isEqualTo(shown[i]);
                allocated[i] = allocatedBytes() - bytes;
                statements[i] = statistics.getPrepareStatementCount() - start;
            }
            insertCountedTags(100, POSTS);
            for (int i = 0; i < markups.size(); i++) {
                String markup = markups.get(i);
                terms(markup);
                long start = statistics.getPrepareStatementCount();
                long bytes = allocatedBytes();
                // at most 100 links of about 250 bytes each
                String html = Bounded.bounded("tag cloud " + i + " over 10,000 tags", 100 * 250, () -> terms(markup));
                long grown = allocatedBytes() - bytes - allocated[i];
                long run = statistics.getPrepareStatementCount() - start;
                assertThat(count(html, "class=\"tag-cloud-link ")).as(markup).isEqualTo(shown[i]);
                // the most used: 9,999 has the highest count
                assertThat(html).contains(">Cloud tag 09999<");
                assertThat(run).as(markup).isEqualTo(statements[i]).isBetween(1L, 3L);
                assertThat(grown).as(markup).isLessThan(2_000_000L);
            }
        } finally {
            statistics.setStatisticsEnabled(false);
            Jdbc.update(dataSource, "delete from qw_term where site_id = 1 and slug like 'cloud-tag-%'");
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
    void calendarOverThirtyYearsOfDays() throws Exception {
        // a published post a day from 1996 to 2025: a calendar reads at most four statements (whether there is a
        // published post, the month's days grouped by the database, each neighbour) whatever the site holds, and what
        // it allocates is the size of one month's table
        List<String> markups = List.of(
                "<!-- wp:calendar /-->",
                "<!-- wp:calendar {\"textColor\":\"base\",\"style\":{\"color\":{\"background\":\"#fff\"}}} /-->");
        Statistics statistics = sessions.getStatistics();
        statistics.setStatisticsEnabled(true);
        try {
            insertDays(0, 10);
            insertDays(DAYS - 31, DAYS);
            long[] statements = new long[markups.size()];
            for (int i = 0; i < markups.size(); i++) {
                String markup = markups.get(i);
                calendar(markup, "202512");
                long start = statistics.getPrepareStatementCount();
                calendar(markup, "202512");
                statements[i] = statistics.getPrepareStatementCount() - start;
            }
            insertDays(10, DAYS - 31);
            for (int i = 0; i < markups.size(); i++) {
                String markup = markups.get(i);
                calendar(markup, "202512");
                long start = statistics.getPrepareStatementCount();
                // a table of 31 linked days and its neighbours: about 6 KB
                String html = Bounded.bounded("calendar " + i, 8_000, () -> calendar(markup, "202512"));
                assertThat(statistics.getPrepareStatementCount() - start)
                        .as(markup)
                        .isEqualTo(statements[i])
                        .isBetween(1L, 5L);
                assertThat(count(html, "aria-label=\"Posts published on December "))
                        .isEqualTo(31);
                assertThat(html).contains("<caption>December 2025</caption>", "/?m=202511\">&laquo; Nov</a>");
            }
            // a month in the middle of the thirty years reads as much as the last one
            long start = statistics.getPrepareStatementCount();
            assertThat(count(calendar(markups.get(0), "200806"), "aria-label=\"Posts published on June "))
                    .isEqualTo(30);
            assertThat(statistics.getPrepareStatementCount() - start).isBetween(1L, 5L);
        } finally {
            statistics.setStatisticsEnabled(false);
            Jdbc.update(dataSource, "delete from qw_post where site_id = 1 and slug like 'bulk-day-%'");
        }
    }

    @Test
    void calendarOfHostileValues() {
        // php: a megabyte colour is printed once, as WordPress prints it; a NUL, a list or an object as the month is
        // dropped by the block type, and a megabyte month text too; a month past PHP's integers is not used (D66):
        // each render stays the size of its output
        insertDays(DAYS - 1, DAYS);
        try {
            String mega = "a".repeat(1 << 20);
            String colour = "<!-- wp:calendar {\"style\":{\"color\":{\"text\":\"" + mega + "\"}}} /-->";
            String html = Bounded.bounded("calendar colour", 1 << 20, () -> calendar(colour, "202512"));
            assertThat(count(html, mega)).isEqualTo(1);
            assertThat(html).startsWith("<div class=\"wp-block-calendar\"><table style=\"color:aaaa");
            // a megabyte that adds a declaration counts as absent (D58)
            String twice = "<!-- wp:calendar {\"style\":{\"color\":{\"background\":\"red;" + mega + "\"}}} /-->";
            assertThat(Bounded.bounded("calendar declaration", 10_000, () -> calendar(twice, "202512")))
                    .startsWith(
                            "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">");
            for (String month :
                    List.of("\"3\\u0000\"", "[3]", "{\"a\":3}", "\"" + mega + "\"", "9223372036854775808")) {
                String markup = "<!-- wp:calendar {\"month\":" + month + ",\"year\":2025} /-->";
                String out = Bounded.bounded("calendar month", 10_000, () -> calendar(markup, "202512"));
                assertThat(out)
                        .contains(
                                "<caption>December 2025</caption>",
                                "aria-label=\"Posts published on December 31, 2025\"");
            }
        } finally {
            Jdbc.update(dataSource, "delete from qw_post where site_id = 1 and slug like 'bulk-day-%'");
        }
    }

    /** A calendar block rendered for a visitor on the month archive {@code m}, on this thread, as one request. */
    private String calendar(String markup, String m) {
        MainQuery main = new MainQuery(
                List.of(),
                0,
                0,
                0,
                0,
                Set.of("is_archive", "is_date", "is_month"),
                Optional.empty(),
                Map.of("m", m),
                Optional.empty(),
                "/?m=" + m,
                Map.of("m", m));
        return CoreRenders.inRequestOnThisThread(scope -> {
                    queries.set(main);
                    queries.requestUri("/?m=" + m);
                    return pipeline.doBlocks(markup, () -> SiteId.of(1));
                })
                .html();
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

    @Test
    void categoriesTwentyThousandDeep() throws Exception {
        // a chain of 20,000 categories, each the parent of the next, with a published post in every fourth one (5,000
        // posts): nested lists and dropdowns hiding empties (each kept for the posts below it) and padding counts (the
        // top one counts all 5,000), a flat list, and a nested list without counts, where the 15,000 empty ones are
        // kept by the stored counts below them. On a 256 KB thread a walk that recursed once per level would
        // overflow; what the blocks run is the same for a chain of 100; what they write grows with the chain, the
        // indentation stopping at 100 levels (D64), and what they allocate with what they write
        List<String> markups = List.of(
                "<!-- wp:categories {\"showHierarchy\":true,\"showPostCounts\":true} /-->",
                "<!-- wp:categories {\"showHierarchy\":true,\"showPostCounts\":true,\"displayAsDropdown\":true}"
                        + " /-->",
                "<!-- wp:categories {\"showPostCounts\":true,\"showEmpty\":true} /-->",
                "<!-- wp:categories {\"showHierarchy\":true} /-->");
        Statistics statistics = sessions.getStatistics();
        statistics.setStatisticsEnabled(true);
        try {
            insertChain(0, 100);
            long[] statements = new long[markups.size()];
            for (int i = 0; i < markups.size(); i++) {
                String markup = markups.get(i);
                categories(markup);
                long start = statistics.getPrepareStatementCount();
                assertThat(count(categories(markup), "Deep cat 00099")).isEqualTo(1);
                statements[i] = statistics.getPrepareStatementCount() - start;
            }
            insertChain(100, 20_000);
            for (int i = 0; i < markups.size(); i++) {
                String markup = markups.get(i);
                String warm = categories(markup);
                long start = statistics.getPrepareStatementCount();
                String html = Bounded.boundedOnStack(
                        "categories " + i + " 20,000 deep", warm.length(), 256 * 1024, () -> categories(markup));
                long run = statistics.getPrepareStatementCount() - start;
                assertThat(html).isEqualTo(warm);
                assertThat(run).as(markup).isEqualTo(statements[i]).isBetween(1L, 8L);
                assertThat(count(html, "Deep cat ")).isEqualTo(20_000);
                // each line holds at most 100 levels of indentation
                assertThat((long) html.length()).isLessThan(20_000L * 2_000L);
                if (i == 0) {
                    assertThat(html)
                            .contains(">Deep cat 00000</a> (5,000)\n<ul class='children'>\n")
                            .contains(">Deep cat 19996</a> (1)\n")
                            .contains(">Deep cat 19999</a> (1)\n</li>\n" + "\t".repeat(100) + "</ul>\n</li>\n");
                } else if (i == 1) {
                    assertThat(html)
                            .contains("<option class=\"level-19999\" value=\"deep-cat-19999\">" + "&nbsp;".repeat(300)
                                    + "Deep cat 19999&nbsp;&nbsp;(1)</option>");
                } else if (i == 2) {
                    // flat: the stored counts
                    assertThat(html).contains(">Deep cat 19998</a> (0)\n", ">Deep cat 19999</a> (1)\n");
                } else {
                    // nested without counts: the stored counts decide what is hidden, and nothing is
                    assertThat(html)
                            .contains(">Deep cat 00000</a>\n<ul class='children'>\n")
                            .contains(">Deep cat 19999</a>\n</li>\n" + "\t".repeat(100) + "</ul>\n</li>\n");
                }
            }
        } finally {
            statistics.setStatisticsEnabled(false);
            Jdbc.update(dataSource, "delete from qw_post where site_id = 1 and slug like 'deep-post-%'");
            Jdbc.update(dataSource, "update qw_term set parent_id = null where site_id = 1 and slug like 'deep-cat-%'");
            Jdbc.update(dataSource, "delete from qw_term where site_id = 1 and slug like 'deep-cat-%'");
        }
    }

    /** {@code markup} for a visitor on the home page, on this thread. */
    private String categories(String markup) {
        return terms(markup);
    }

    /**
     * The main site's categories {@code Deep cat <from>} to {@code Deep cat <to - 1>} (five digits, slug
     * {@code deep-cat-<n>}), each under the one before, and a published post (slug {@code deep-post-<n>}) in every
     * fourth, {@code n % 4 == 3}, which counts it; written in four statements.
     */
    private void insertChain(int from, int to) {
        boolean postgresql = TestDb.kind().equals("postgresql");
        String digit = "(select 0 as i union all select 1 union all select 2 union all select 3 union all select 4"
                + " union all select 5 union all select 6 union all select 7 union all select 8 union all select 9)";
        String numbers = "(select a.i + 10 * b.i + 100 * c.i + 1000 * d.i + 10000 * e.i as n from " + digit
                + " a cross join " + digit + " b cross join " + digit + " c cross join " + digit + " d cross join "
                + digit + " e) numbers where n >= " + from + " and n < " + to;
        String padded = postgresql ? "lpad(cast(n as varchar), 5, '0')" : "lpad(n, 5, '0')";
        Jdbc.update(
                dataSource,
                "insert into qw_term (site_id, taxonomy, name, slug, description, count) select 1, 'category',"
                        + " concat('Deep cat ', " + padded + "), concat('deep-cat-', n), '',"
                        + " case when mod(n, 4) = 3 then 1 else 0 end from " + numbers);
        String number = postgresql ? "cast(substring(c.slug from 10) as int)" : "cast(substring(c.slug, 10) as signed)";
        Jdbc.update(
                dataSource,
                postgresql
                        ? "update qw_term c set parent_id = p.id from qw_term p where c.site_id = 1 and p.site_id = 1"
                                + " and c.slug like 'deep-cat-%' and c.parent_id is null and " + number + " > 0"
                                + " and p.slug = concat('deep-cat-', " + number + " - 1)"
                        : "update qw_term c join qw_term p on p.site_id = c.site_id"
                                + " and p.slug = concat('deep-cat-', " + number + " - 1)"
                                + " set c.parent_id = p.id where c.site_id = 1 and c.slug like 'deep-cat-%'"
                                + " and c.parent_id is null and " + number + " > 0");
        Jdbc.update(
                dataSource,
                "insert into qw_post (site_id, type, status, slug, title, content, excerpt, created_at, modified_at,"
                        + " published_at, comment_status, ping_status, guid) select 1, 'post', 'publish',"
                        + " concat('deep-post-', n), concat('Deep post ', n), '', '', " + now() + ", " + now() + ", "
                        + now() + ", 'closed', 'closed', concat('deep-post-guid-', n) from " + numbers
                        + " and mod(n, 4) = 3");
        Jdbc.update(
                dataSource,
                "insert into qw_term_assignment (site_id, post_id, term_id) select 1, p.id, t.id from qw_post p,"
                        + " qw_term t where p.site_id = 1 and t.site_id = 1 and p.slug like 'deep-post-%'"
                        + " and t.slug = concat('deep-cat-', substring(p.slug, 11)) and not exists (select 1 from"
                        + " qw_term_assignment a where a.post_id = p.id)");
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

    /**
     * The main site's tags {@code Cloud tag <from>} to {@code Cloud tag <to - 1>} (five digits), each with the stored
     * count {@code 1 + n}, in one statement.
     */
    private void insertCountedTags(int from, int to) {
        String digit = "(select 0 as i union all select 1 union all select 2 union all select 3 union all select 4"
                + " union all select 5 union all select 6 union all select 7 union all select 8 union all select 9)";
        String padded = TestDb.kind().equals("postgresql") ? "lpad(cast(n as varchar), 5, '0')" : "lpad(n, 5, '0')";
        Jdbc.update(
                dataSource,
                "insert into qw_term (site_id, taxonomy, name, slug, description, count) select 1, 'post_tag',"
                        + " concat('Cloud tag ', " + padded + "), concat('cloud-tag-', n), '', n + 1"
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
