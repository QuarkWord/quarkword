package org.quarkword.coreblocks.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.quarkus.hibernate.orm.PersistenceUnit;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Set;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.blocks.BlockRenderContext;
import org.quarkword.blocksrender.MainQuery;
import org.quarkword.blocksrender.runtime.Pipeline;
import org.quarkword.core.RenderContext;
import org.quarkword.coreblocks.runtime.blocks.BlockQueries;
import org.quarkword.coreblocks.runtime.blocks.LatestPostsRenderer;
import org.quarkword.posts.PostPage;
import org.quarkword.posts.PostSnapshot;

/**
 * Query block contexts saved to hurt the site, as an author without {@code unfiltered_html} can save them, run through
 * the block query for a visitor on both databases, with the cap on a page at 4: the query never fails, never lists more
 * than the cap plus the sticky post, never lists a post the visitor may not read, and runs the same few statements
 * for a list of about 1 MB as for a short one.
 */
class HostileQueryContextDbTest {

    private static final int CAP = 4;

    /**
     * The most statements one block query runs: the sticky option, the terms of the term clauses, the page, its count
     * and the sticky posts' fetch.
     */
    private static final long STATEMENTS = 8;

    @RegisterExtension
    static final QuarkusExtensionTest app = CoreBlocksApp.with(
                    HostileQueryContextDbTest.class,
                    LatestPostsLists.class,
                    CoreRenders.class,
                    TestMainQueries.class,
                    PostFixtures.class,
                    PostFixtures.Provisioner.class,
                    Jdbc.class,
                    Bounded.class)
            .overrideConfigKey("quarkword.blocks.max-query-items", Integer.toString(CAP));

    private static final ObjectMapper JSON = new ObjectMapper();

    /** The posts a visitor may not read: private, draft and scheduled. */
    private static final Set<String> HIDDEN = Set.of("foxtrot", "golf", "lima");

    @Inject
    PostFixtures fixtures;

    @Inject
    BlockQueries blockQueries;

    @Inject
    LatestPostsRenderer latest;

    @Inject
    TestMainQueries queries;

    @Inject
    Pipeline pipeline;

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

    @Test
    void savedQueryContextStaysBounded() throws Exception {
        // a NUL-laden taxonomy name of about 1 MB, longer than a JSON parser's default limit for a name
        String nulName = "nav\u0000menu".repeat(110_000);
        String hurt = "\"perPage\":100000000000,\"offset\":-2,\"order\":[\"x\"],"
                + "\"orderBy\":\"post_title DESC, (SELECT SLEEP(1))\",\"exclude\":[16,\"x\",-3,\"15abc\"],"
                + "\"parents\":[\"x\"],\"author\":\"3,x,0\",\"postType\":\"wp_block\",\"sticky\":\"\","
                + "\"taxQuery\":{\"nav_menu\":[1]}";
        Map<String, String> cases = new LinkedHashMap<>();
        cases.put("every hostile value", "{" + hurt + "}");
        cases.put("hostile values without an author", "{" + hurt.replace("\"author\":\"3,x,0\",", "") + "}");
        cases.put("a NUL in the search", "{\"search\":\"al\\u0000pha\"}");
        cases.put("a NUL in an id and a type", "{\"exclude\":[\"16\\u0000\"],\"postType\":\"pa\\u0000ge\"}");
        cases.put("a 1 MB search", "{\"search\":\"" + "alpha ".repeat(175_000) + "\"}");
        cases.put(
                "a 1 MB order",
                "{\"orderBy\":\"" + "title ".repeat(175_000) + "\",\"order\":\"" + "a".repeat(1_000_000) + "\"}");
        // values of the wrong type, each a type error in WordPress
        cases.put("exclude text", "{\"exclude\":\"5\"}");
        cases.put("parents text", "{\"postType\":\"page\",\"parents\":\"18\"}");
        cases.put("categoryIds text", "{\"categoryIds\":\"2\"}");
        cases.put("tagIds text", "{\"tagIds\":\"6\"}");
        cases.put("old taxQuery text", "{\"taxQuery\":{\"category\":\"2\"}}");
        cases.put("new taxQuery text", "{\"taxQuery\":{\"include\":{\"category\":\"2\"}}}");
        cases.put("order object", "{\"order\":{\"a\":\"asc\"}}");
        for (Map.Entry<String, String> c : cases.entrySet()) {
            JsonNode query = JSON.readTree(c.getValue());
            if (query.get("taxQuery") instanceof ObjectNode taxQuery && taxQuery.has("nav_menu")) {
                taxQuery.set(nulName, JSON.readTree("[2]"));
            }
            for (long page : new long[] {1, 2, -2, Long.MAX_VALUE, Long.MIN_VALUE}) {
                String label = c.getKey() + " on page " + page;
                PostPage found =
                        Bounded.bounded(label, c.getValue().length() + nulName.length(), () -> custom(query, page));
                assertListed(label, found);
            }
        }
    }

    @Test
    void savedPostTemplateContextStaysWellFormed() throws Exception {
        // the hostile saved query above, a NUL-laden taxonomy name of about 1 MB and about 1 MB of hostile layout
        // values, rendered through the blocks on pages read from hostile requests
        String nulName = "nav\\u0000menu".repeat(110_000);
        String hurt = "\"perPage\":100000000000,\"offset\":-2,\"order\":[\"x\"],"
                + "\"orderBy\":\"post_title DESC, (SELECT SLEEP(1))\",\"exclude\":[16,\"x\",-3,\"15abc\"],"
                + "\"parents\":[\"x\"],\"author\":\"3,x,0\",\"postType\":\"wp_block\",\"sticky\":\"\","
                + "\"taxQuery\":{\"nav_menu\":[1],\"" + nulName + "\":[2]}";
        String columns = "x\\\"<\\u0000".repeat(150_000);
        Map<String, String> markups = new LinkedHashMap<>();
        markups.put(
                "a hostile query, layout and key",
                "<!-- wp:query {\"queryId\":\"1\\\"><x\",\"query\":{" + hurt + "},\"enhancedPagination\":\"1\\\"><x\","
                        + "\"displayLayout\":{\"type\":\"flex\",\"columns\":\"" + columns + "\"}} -->"
                        + "<div class=\"wp-block-query\"><!-- wp:post-template {\"layout\":{\"type\":\"grid\","
                        + "\"columnCount\":\"" + columns + "\",\"minimumColumnWidth\":\"" + columns + "\"}} -->"
                        + "<!-- wp:post-title /--><!-- /wp:post-template --></div><!-- /wp:query -->");
        markups.put(
                "an inherit query on a hostile request",
                "<!-- wp:query {\"queryId\":1,\"query\":{\"inherit\":true," + hurt + "},\"enhancedPagination\":true}"
                        + " --><div class=\"wp-block-query\"><!-- wp:post-template --><!-- wp:post-title /-->"
                        + "<!-- /wp:post-template --></div><!-- /wp:query -->");
        markups.put(
                "a template outside a query",
                "<!-- wp:post-template --><!-- wp:post-title /--><!-- /wp:post-template -->");
        List<Map<String, Object>> requests = List.of(
                Map.of(),
                Map.of("query-1\"><x-page", "99999999999999999999", "query-1-page", "-2"),
                Map.of("query-1\"><x-page", Map.of("0", "2"), "query-1-page", Map.of("0", "2")),
                Map.of("query-1\"><x-page", "2\u0000" + "9".repeat(1_000_000), "query-page", "1e400"));
        for (Map.Entry<String, String> m : markups.entrySet()) {
            for (Map<String, Object> get : requests) {
                String label = m.getKey() + " on " + get.keySet();
                String html = Bounded.bounded(
                        label,
                        m.getValue().length()
                                + get.values().stream()
                                        .mapToInt(v -> v.toString().length())
                                        .sum(),
                        () -> CoreRenders.inRequestOnThisThread(scope -> {
                                    queries.set(home(get));
                                    return pipeline.doBlocks(m.getValue(), visitor());
                                })
                                .html());
                assertWellFormedList(label, html);
            }
        }
    }

    @Test
    void savedPaginationContextStaysWellFormed() throws Exception {
        // the hostile saved query, hostile caps, about 1 MB of hostile label and arrow, a hostile key, on pages read
        // from hostile requests: the next and previous links stay well-formed and bounded
        String nulName = "nav\\u0000menu".repeat(110_000);
        String hurt = "\"perPage\":100000000000,\"offset\":-2,\"order\":[\"x\"],"
                + "\"orderBy\":\"post_title DESC, (SELECT SLEEP(1))\",\"exclude\":[16,\"x\",-3,\"15abc\"],"
                + "\"parents\":[\"x\"],\"author\":\"3,x,0\",\"postType\":\"wp_block\",\"sticky\":\"\","
                + "\"taxQuery\":{\"nav_menu\":[1],\"" + nulName + "\":[2]}";
        String label = "x\\\"<\\u0000&amp;".repeat(30_000);
        String links = "<!-- wp:query-pagination {\"paginationArrow\":\"" + label + "\",\"showLabel\":\"" + label
                + "\"} --><!-- wp:query-pagination-previous {\"label\":\"" + label + "\"} /-->"
                + "<!-- wp:query-pagination-next {\"label\":\"" + label + "\"} /--><!-- /wp:query-pagination -->"
                + "<!-- wp:query-pagination {\"showLabel\":false,\"paginationArrow\":\"chevron\"} -->"
                + "<!-- wp:query-pagination-previous {\"label\":\"" + label + "\"} /-->"
                + "<!-- wp:query-pagination-next {\"label\":\"" + label + "\"} /--><!-- /wp:query-pagination -->";
        Map<String, String> markups = new LinkedHashMap<>();
        for (String pages : List.of(
                "0",
                "\"1e400\"",
                "1e400",
                "9223372036854775808",
                "-9223372036854775809",
                "[\"x\"]",
                "\"" + "9".repeat(1_000_000) + "\"")) {
            markups.put(
                    "custom, pages " + pages.substring(0, Math.min(pages.length(), 24)),
                    "<!-- wp:query {\"queryId\":\"1\\\"><x\",\"query\":{\"pages\":" + pages + "," + hurt + "},"
                            + "\"enhancedPagination\":\"1\\\"><x\"} --><div class=\"wp-block-query\">" + links
                            + "</div><!-- /wp:query -->");
        }
        markups.put(
                "inherit",
                "<!-- wp:query {\"queryId\":1,\"query\":{\"inherit\":true,\"pages\":-1," + hurt + "},"
                        + "\"enhancedPagination\":true} --><div class=\"wp-block-query\">" + links
                        + "</div><!-- /wp:query -->");
        markups.put("outside a query", links);
        List<Map<String, Object>> requests = List.of(
                Map.of(),
                Map.of("query-1\"><x-page", "99999999999999999999", "query-page", "-2"),
                Map.of("query-1\"><x-page", Map.of("0", "2"), "query-page", Map.of("0", "2")),
                Map.of("query-1\"><x-page", "2\u0000" + "9".repeat(1_000_000), "query-page", "1e400"));
        for (Map.Entry<String, String> m : markups.entrySet()) {
            for (Map<String, Object> get : requests) {
                String what = m.getKey() + " on " + get.keySet();
                String html = Bounded.bounded(
                        what,
                        m.getValue().length()
                                + get.values().stream()
                                        .mapToInt(v -> v.toString().length())
                                        .sum(),
                        () -> CoreRenders.inRequestOnThisThread(scope -> {
                                    queries.set(home(get));
                                    return pipeline.doBlocks(m.getValue(), visitor());
                                })
                                .html());
                // a NUL in a label is written as it is, as WordPress's esc_html leaves it
                assertThat(html).as(what).doesNotContain("<x");
                assertThat(count(html, "\"")).as(what).isEven();
                assertThat(count(html, "<nav ")).as(what).isEqualTo(count(html, "</nav>"));
                assertThat(count(html, "<a ")).as(what).isEqualTo(count(html, "</a>"));
                for (int at = html.indexOf('<'); at >= 0; at = html.indexOf('<', at + 1)) {
                    int from = at;
                    assertThat(PAGINATION_TAGS.stream().anyMatch(tag -> html.startsWith(tag, from)))
                            .as("%s at %d: %s", what, at, html.substring(at, Math.min(html.length(), at + 40)))
                            .isTrue();
                }
                for (int at = html.indexOf(" href=\""); at >= 0; at = html.indexOf(" href=\"", at + 1)) {
                    assertThat(html.startsWith(" href=\"/?", at) || html.startsWith(" href=\"http", at))
                            .as("%s: %s", what, html.substring(at, Math.min(html.length(), at + 40)))
                            .isTrue();
                }
            }
        }
    }

    @Test
    void savedNumbersContextStaysWellFormed() throws Exception {
        // the hostile saved query, hostile caps and window sizes (about 1 MB of digits, a NUL, overflowing numbers, a
        // list and an object), a hostile key, on pages read from hostile requests: the numbers stay well-formed,
        // bounded, and at most the configured items on each side of the current page
        String nulName = "nav\\u0000menu".repeat(110_000);
        String hurt = "\"perPage\":1,\"offset\":-2,\"order\":[\"x\"],"
                + "\"orderBy\":\"post_title DESC, (SELECT SLEEP(1))\",\"exclude\":[16,\"x\",-3,\"15abc\"],"
                + "\"parents\":[\"x\"],\"postType\":\"post\",\"sticky\":\"\","
                + "\"taxQuery\":{\"nav_menu\":[1],\"" + nulName + "\":[2]}";
        StringBuilder numbers = new StringBuilder();
        for (String size : List.of(
                "\"" + "9".repeat(1_000_000) + "\"",
                "\"3\\u0000x\"",
                "1e9",
                "1e400",
                "9223372036854775807",
                "9223372036854775808",
                "-9223372036854775809",
                "[3]",
                "{\"a\":1}")) {
            numbers.append("<!-- wp:query-pagination-numbers {\"midSize\":")
                    .append(size)
                    .append("} /-->");
        }
        Map<String, String> markups = new LinkedHashMap<>();
        for (String pages :
                List.of("0", "\"1e400\"", "9223372036854775808", "[\"x\"]", "\"" + "9".repeat(1_000_000) + "\"")) {
            markups.put(
                    "custom, pages " + pages.substring(0, Math.min(pages.length(), 24)),
                    "<!-- wp:query {\"queryId\":\"1\\\"><x\",\"query\":{\"pages\":" + pages + "," + hurt + "},"
                            + "\"enhancedPagination\":true} --><div class=\"wp-block-query\">" + numbers
                            + "</div><!-- /wp:query -->");
        }
        markups.put(
                "inherit",
                "<!-- wp:query {\"queryId\":1,\"query\":{\"inherit\":true,\"pages\":-1," + hurt + "},"
                        + "\"enhancedPagination\":true} --><div class=\"wp-block-query\">" + numbers
                        + "</div><!-- /wp:query -->");
        markups.put("outside a query", numbers.toString());
        List<Map<String, Object>> requests = List.of(
                Map.of(),
                Map.of("query-page", "-2", "paged", "99999999999999999999"),
                Map.of("query-page", Map.of("0", "2"), "paged", Map.of("0", "2")),
                Map.of("query-page", "6\u0000" + "9".repeat(1_000_000), "paged", "1e400"));
        for (Map.Entry<String, String> m : markups.entrySet()) {
            for (int r = 0; r < requests.size(); r++) {
                Map<String, Object> get = requests.get(r);
                String what = m.getKey() + " on " + get.keySet();
                String html = Bounded.bounded(
                        what,
                        m.getValue().length()
                                + get.values().stream()
                                        .mapToInt(v -> v.toString().length())
                                        .sum(),
                        () -> CoreRenders.inRequestOnThisThread(scope -> {
                                    queries.set(home(get));
                                    return pipeline.doBlocks(m.getValue(), visitor());
                                })
                                .html());
                assertThat(html).as(what).doesNotContain("<x").doesNotContain("\u0000");
                assertThat(count(html, "\"")).as(what).isEven();
                assertThat(count(html, "<div ")).as(what).isEqualTo(count(html, "</div>"));
                assertThat(count(html, "<a ")).as(what).isEqualTo(count(html, "</a>"));
                for (int at = html.indexOf('<'); at >= 0; at = html.indexOf('<', at + 1)) {
                    int from = at;
                    assertThat(PAGINATION_TAGS.stream().anyMatch(tag -> html.startsWith(tag, from)))
                            .as("%s at %d: %s", what, at, html.substring(at, Math.min(html.length(), at + 40)))
                            .isTrue();
                }
                for (int at = html.indexOf(" href=\""); at >= 0; at = html.indexOf(" href=\"", at + 1)) {
                    assertThat(html.startsWith(" href=\"?", at) || html.startsWith(" href=\"http", at))
                            .as("%s: %s", what, html.substring(at, Math.min(html.length(), at + 40)))
                            .isTrue();
                }
                // each numbers block: on page 1 (the first three requests) page 1, at most the cap after it, the dots
                // and the last page; on page 6 the two ends, two windows of at most the cap, the current page and the
                // dots
                int blocks = count(html, "wp-block-query-pagination-numbers");
                if (m.getKey().equals("custom, pages 0")) {
                    // the hostile query still lists posts: every numbers block writes its pages
                    assertThat(blocks).as(what).isEqualTo(9);
                }
                int most = r < 3 ? CAP + 3 : 2 + 2 * CAP + 3;
                for (int at = html.indexOf("wp-block-query-pagination-numbers");
                        at >= 0;
                        at = html.indexOf("wp-block-query-pagination-numbers", at + 1)) {
                    String block = html.substring(at, html.indexOf("</div>", at));
                    assertThat(count(block, "page-numbers")).as(what).isLessThanOrEqualTo(most);
                }
            }
        }
    }

    @Test
    void savedNoResultsAndTotalContextStaysWellFormed() throws Exception {
        // the hostile saved query with hostile page sizes, hostile display types (about 1 MB, a NUL, a list), a hostile
        // key, on pages read from hostile requests: each total is one of the block's texts in its own div, and the
        // no-results content is the saved paragraph or nothing
        String nulName = "nav\\u0000menu".repeat(110_000);
        String hurt = "\"offset\":-2,\"order\":[\"x\"],\"orderBy\":\"post_title DESC, (SELECT SLEEP(1))\","
                + "\"exclude\":[16,\"x\",-3,\"15abc\"],\"parents\":[\"x\"],\"postType\":\"wp_block\",\"sticky\":\"\","
                + "\"author\":\"3,x,0\",\"taxQuery\":{\"nav_menu\":[1],\"" + nulName + "\":[2]}";
        StringBuilder inner = new StringBuilder();
        for (String type : List.of(
                "\"range-display\"",
                "\"total-results\"",
                "\"" + "x".repeat(1_000_000) + "\"",
                "\"range-display\\u0000x\"",
                "[\"range-display\"]",
                "{\"a\":1}")) {
            inner.append("<!-- wp:query-total {\"displayType\":").append(type).append("} /-->");
        }
        inner.append("<!-- wp:query-no-results --><!-- wp:paragraph --><p>None</p><!-- /wp:paragraph -->"
                + "<!-- /wp:query-no-results -->");
        Map<String, String> markups = new LinkedHashMap<>();
        for (String perPage : List.of(
                "100000000000",
                "-9223372036854775809",
                "1e400",
                "null",
                "\"3\\u0000x\"",
                "[3]",
                "\"" + "9".repeat(1_000_000) + "\"")) {
            markups.put(
                    "custom, perPage " + perPage.substring(0, Math.min(perPage.length(), 24)),
                    "<!-- wp:query {\"queryId\":\"1\\\"><x\",\"query\":{\"perPage\":" + perPage + "," + hurt
                            + "}} --><div class=\"wp-block-query\">" + inner + "</div><!-- /wp:query -->");
        }
        markups.put(
                "inherit",
                "<!-- wp:query {\"queryId\":1,\"query\":{\"inherit\":true," + hurt + "}} -->"
                        + "<div class=\"wp-block-query\">" + inner + "</div><!-- /wp:query -->");
        markups.put("outside a query", inner.toString());
        List<Map<String, Object>> requests = List.of(
                Map.of(),
                Map.of("query-page", "-99999999999999999999", "paged", "99999999999999999999"),
                Map.of("query-page", Map.of("0", "2"), "paged", Map.of("0", "2")),
                Map.of("query-page", "6\u0000" + "9".repeat(1_000_000), "paged", "1e400"));
        String text = "(\\d+ results? found|Displaying -?[0-9.E+]+( \u2013 -?[0-9.E+]+)? of \\d+)";
        for (Map.Entry<String, String> m : markups.entrySet()) {
            for (Map<String, Object> get : requests) {
                String what = m.getKey() + " on " + get.keySet();
                String html = Bounded.bounded(
                        what,
                        m.getValue().length()
                                + get.values().stream()
                                        .mapToInt(v -> v.toString().length())
                                        .sum(),
                        () -> CoreRenders.inRequestOnThisThread(scope -> {
                                    queries.set(home(get));
                                    return pipeline.doBlocks(m.getValue(), visitor());
                                })
                                .html());
                assertThat(html).as(what).doesNotContain("<x").doesNotContain("\u0000");
                String totals = m.getKey().equals("outside a query")
                        ? html
                        : html.substring(html.indexOf('>') + 1, html.length() - "</div>".length());
                assertThat(totals)
                        .as(what)
                        .matches("(<div class=\"wp-block-query-total\">" + text + "</div>){6}"
                                + "(<div class=\"wp-block-query-no-results\"><p class=\"wp-block-paragraph\">None</p>"
                                + "</div>)?");
            }
        }
        // a page that does not fit PHP's integer (WordPress saturates it): beyond the last page, so nothing is found;
        // the sticky post WordPress adds there is listed, so no-results stays hidden
        String beyond = CoreRenders.inRequestOnThisThread(scope -> {
                    queries.set(home(Map.of("query-1-page", "99999999999999999999")));
                    return pipeline.doBlocks(
                            "<!-- wp:query {\"queryId\":1,\"query\":{\"perPage\":3,\"sticky\":\"\"}} -->"
                                    + "<div class=\"wp-block-query\">" + inner + "</div><!-- /wp:query -->",
                            visitor());
                })
                .html();
        assertThat(beyond)
                .isEqualTo("<div class=\"wp-block-query is-layout-flow wp-block-query-is-layout-flow\">"
                        + "<div class=\"wp-block-query-total\">Displaying 0 of 0</div>"
                        + "<div class=\"wp-block-query-total\">0 results found</div>".repeat(5) + "</div>");
    }

    /** The tags a Query with the pagination links writes. */
    private static final List<String> PAGINATION_TAGS =
            List.of("<div ", "</div>", "<nav ", "</nav>", "<a ", "</a>", "<span ", "</span>");

    private void assertWellFormedList(String label, String html) {
        int items = 0;
        for (int at = html.indexOf("<li"); at >= 0; at = html.indexOf("<li", at + 3)) {
            items++;
            assertThat(html.startsWith("<li class=\"wp-block-post post-", at)
                            || html.startsWith("<li data-wp-key=\"post-template-item-", at))
                    .as(label)
                    .isTrue();
        }
        assertThat(items).as(label).isLessThanOrEqualTo(CAP + 1);
        assertThat(html).as(label).doesNotContain("<x", "Foxtrot", "Golf", "Lima");
        assertThat(count(html, "<ul ")).as(label).isEqualTo(count(html, "</ul>"));
        assertThat(count(html, "\"")).as(label).isEven();
        // every tag is one the blocks write: a saved value never opens or breaks one
        for (int at = html.indexOf('<'); at >= 0; at = html.indexOf('<', at + 1)) {
            int from = at;
            assertThat(TAGS.stream().anyMatch(tag -> html.startsWith(tag, from)))
                    .as("%s at %d: %s", label, at, html.substring(at, Math.min(html.length(), at + 40)))
                    .isTrue();
        }
        assertThat(html).as(label).doesNotContain("\u0000");
    }

    /** The tags a Query with post-template and post-title writes. */
    private static final List<String> TAGS =
            List.of("<div ", "</div>", "<ul ", "</ul>", "<li ", "</li>", "<h2 ", "</h2>");

    private static int count(String text, String part) {
        int n = 0;
        for (int at = text.indexOf(part); at >= 0; at = text.indexOf(part, at + part.length())) {
            n++;
        }
        return n;
    }

    /** The home page's main query, with {@code get} as its request's parameters; its global post the newest. */
    private MainQuery home(Map<String, Object> get) {
        PostSnapshot kilo = site.post("kilo");
        return new MainQuery(
                List.of(kilo),
                11,
                3,
                0,
                0,
                Set.of("is_home", "is_front_page"),
                Optional.empty(),
                Map.of(),
                Optional.of(kilo),
                "/",
                get);
    }

    private static RenderContext visitor() {
        return () -> PostFixtures.MAIN;
    }

    @Test
    void largeIdListsRunTheSameFewStatements() throws Exception {
        Map<String, String> lists = new LinkedHashMap<>();
        lists.put("exclude", "{\"exclude\":%s}");
        lists.put("parents", "{\"postType\":\"page\",\"parents\":%s}");
        lists.put("author", "{\"author\":%s}");
        lists.put("author text", "{\"author\":\"%s\"}");
        lists.put("categoryIds", "{\"categoryIds\":%s}");
        lists.put("old taxQuery", "{\"taxQuery\":{\"category\":%s}}");
        lists.put("new taxQuery", "{\"taxQuery\":{\"include\":{\"post_tag\":%s},\"exclude\":{\"category\":%s}}}");
        lists.put(
                "every term list",
                "{\"categoryIds\":%s,\"tagIds\":%s,\"taxQuery\":{\"category\":%s,\"post_tag\":%s,"
                        + "\"post_format\":%s}}");
        lists.put(
                "every list",
                "{\"postType\":\"page\",\"exclude\":%s,\"parents\":%s,\"author\":%s,\"orderBy\":"
                        + "\"post_parent__in title\",\"taxQuery\":{\"include\":{\"category\":%s},\"exclude\":"
                        + "{\"post_tag\":%s}}}");
        // the site's own term ids first, so that a short list and a long one resolve the same terms
        StringBuilder known = new StringBuilder();
        for (var term : site.terms().values()) {
            known.append(known.isEmpty() ? "" : ",").append(term.id().value());
        }
        String small = "[" + known + ",1,2,3]";
        String smallText = known + ",1,2,3";
        StringBuilder large = new StringBuilder("[").append(known);
        StringBuilder largeText = new StringBuilder(known);
        for (int i = 1; i <= 150_000; i++) {
            large.append(',').append(i);
            largeText.append(',').append(i);
        }
        large.append(']');
        Statistics statistics = sessions.getStatistics();
        statistics.setStatisticsEnabled(true);
        try {
            for (Map.Entry<String, String> list : lists.entrySet()) {
                boolean text = list.getKey().endsWith("text");
                JsonNode few = JSON.readTree(list.getValue().replace("%s", text ? smallText : small));
                String manyText = list.getValue().replace("%s", text ? largeText : large);
                JsonNode many = JSON.readTree(manyText);
                long before = statistics.getPrepareStatementCount();
                assertListed(list.getKey() + " (three ids)", custom(few, 1));
                long fewStatements = statistics.getPrepareStatementCount() - before;
                before = statistics.getPrepareStatementCount();
                PostPage found = Bounded.bounded(list.getKey(), manyText.length(), () -> custom(many, 1));
                long manyStatements = statistics.getPrepareStatementCount() - before;
                assertListed(list.getKey(), found);
                // the same few statements, whatever the list's length (the count runs only when a row is found)
                assertThat(fewStatements).as(list.getKey()).isBetween(1L, STATEMENTS);
                assertThat(manyStatements).as(list.getKey()).isBetween(1L, STATEMENTS);
            }
        } finally {
            statistics.setStatisticsEnabled(false);
        }
    }

    @Test
    void savedLatestPostsStayBounded() throws Exception {
        // a latest posts list saved to hurt the site: never more than the cap, never a post a visitor may not read,
        // never a tag or attribute WordPress would not write, and the same few statements whatever the lists hold
        StringBuilder ids = new StringBuilder("[");
        for (var term : site.terms().values()) {
            ids.append("{\"id\":").append(term.id().value()).append("},");
        }
        for (int i = 1; i <= 150_000; i++) {
            ids.append("{\"id\":").append(i).append(i < 150_000 ? "}," : "}]");
        }
        Map<String, String> cases = new LinkedHashMap<>();
        for (String size : List.of(
                "-1",
                "1000000000",
                "100000000000",
                "\"9223372036854775808\"",
                "0",
                "-1.5",
                "9223372036854775808",
                "1e400")) {
            cases.put("postsToShow " + size, "{\"postsToShow\":" + size + "}");
        }
        cases.put(
                "an injected order",
                "{\"postsToShow\":-1,\"orderBy\":\"post_title DESC, (SELECT SLEEP(1))\"," + "\"order\":\"x\"}");
        cases.put(
                "a 1 MB order",
                "{\"postsToShow\":-1,\"orderBy\":\"" + "title ".repeat(175_000) + "\",\"order\":\""
                        + "a".repeat(1_000_000) + "\"}");
        cases.put("a 1 MB category text", "{\"postsToShow\":-1,\"categories\":\"2" + "9".repeat(1_000_000) + "\"}");
        cases.put("a 1 MB author", "{\"postsToShow\":-1,\"selectedAuthor\":\"-" + "9".repeat(1_000_000) + "\"}");
        cases.put(
                "NULs",
                "{\"postsToShow\":-1,\"orderBy\":\"title\\u0000\",\"categories\":\"2\\u0000\","
                        + "\"selectedAuthor\":\"3\\u0000\",\"featuredImageSizeSlug\":\"x\\u0000\","
                        + "\"displayFeaturedImage\":true,\"postLayout\":\"grid\",\"columns\":\"2\\u00003\"}");
        cases.put(
                "every display at once",
                "{\"postsToShow\":-1,\"displayAuthor\":true,\"displayPostDate\":true,"
                        + "\"displayPostContent\":true,\"excerptLength\":9223372036854775807,\"displayFeaturedImage\":true,"
                        + "\"addLinkToFeaturedImage\":true,\"featuredImageSizeWidth\":1e400,\"featuredImageAlign\":\"x\\\"\"}");
        cases.put(
                "full content",
                "{\"postsToShow\":-1,\"displayPostContent\":true," + "\"displayPostContentRadio\":\"full_post\"}");
        // the first render loads the classes and statements of the path; the bounds are for the renders after it
        renderLatest("<!-- wp:latest-posts {\"postsToShow\":-1,\"displayPostContent\":true} /-->");
        Statistics statistics = sessions.getStatistics();
        statistics.setStatisticsEnabled(true);
        try {
            for (Map.Entry<String, String> c : cases.entrySet()) {
                String markup = "<!-- wp:latest-posts " + c.getValue() + " /-->";
                long before = statistics.getPrepareStatementCount();
                String html = Bounded.bounded(c.getKey(), markup.length(), () -> renderLatest(markup));
                long statements = statistics.getPrepareStatementCount() - before;
                assertThat(statements).as(c.getKey()).isLessThanOrEqualTo(20);
                assertThat(LatestPostsLists.titles(html)).as(c.getKey()).hasSizeLessThanOrEqualTo(CAP);
                assertThat(html).as(c.getKey()).doesNotContain("Foxtrot", "Golf", "Lima", "\u0000");
                for (int at = html.indexOf('<'); at >= 0; at = html.indexOf('<', at + 1)) {
                    int from = at;
                    assertThat(LATEST_TAGS.stream().anyMatch(tag -> html.startsWith(tag, from)))
                            .as("%s at %d: %s", c.getKey(), at, html.substring(at, Math.min(html.length(), at + 40)))
                            .isTrue();
                }
            }
            // 150,000 categories: the list's own query keeps the first 10,000 distinct ids and runs the same few
            // statements as for the site's own ones (the page's parse and attribute checks of a 2 MB list of objects
            // are the pipeline's, measured apart)
            ObjectNode few = (ObjectNode) JSON.readTree("{\"postsToShow\":-1,\"categories\":[{\"id\":"
                    + site.terms().get("news").id().value() + "}]}");
            ObjectNode many = (ObjectNode) JSON.readTree("{\"postsToShow\":-1,\"categories\":" + ids + "}");
            long before = statistics.getPrepareStatementCount();
            List<PostSnapshot> one = latestPosts(few);
            long fewStatements = statistics.getPrepareStatementCount() - before;
            before = statistics.getPrepareStatementCount();
            List<PostSnapshot> listed = Bounded.bounded("150,000 categories", ids.length(), () -> latestPosts(many));
            long manyStatements = statistics.getPrepareStatementCount() - before;
            assertThat(one).extracting(PostSnapshot::title).containsExactly("Alpha");
            assertThat(listed)
                    .hasSizeLessThanOrEqualTo(CAP)
                    .extracting(PostSnapshot::title)
                    .doesNotContain("Foxtrot", "Golf", "Lima");
            assertThat(manyStatements).isEqualTo(fewStatements).isBetween(1L, STATEMENTS);
        } finally {
            statistics.setStatisticsEnabled(false);
        }
    }

    @Test
    void aTwoMegabyteListOfObjectsRendersWithinTheBound() throws Exception {
        // the page's parse of the block, the attribute checks of each of 150,000 objects against the type's schema
        // (an array of objects with an integer id), the wrapper's and the list's own reads stay within 200 times the
        // markup's size; so does the same list in an attribute the type does not declare. Measured: 378 MB of the
        // 408 MB bound. Three things keep it there, each over the bound when undone: the parsed block holds the tree
        // the attribute reader built without copying it (430 MB without), the render's prepared attributes take the
        // fresh copy's values (BlockAttributes.prepareTaking; 418 MB without), and the wrapper supports read the node
        // the render prepared instead of preparing and checking again (PreparedAttributes; 465 MB without)
        StringBuilder ids = new StringBuilder("[");
        for (int i = 1; i <= 150_000; i++) {
            ids.append("{\"id\":").append(i).append(i < 150_000 ? "}," : "}]");
        }
        // the first render loads the classes of the path; the bound is for the renders after it
        renderLatest("<!-- wp:latest-posts {\"categories\":[{\"id\":1}]} /-->");
        for (String attribute : List.of("categories", "qwUndeclared")) {
            String markup = "<!-- wp:latest-posts {\"postsToShow\":-1,\"" + attribute + "\":" + ids + "} /-->";
            String html = Bounded.bounded(
                    "a 2 MB list of objects in " + attribute, markup.length(), () -> renderLatest(markup));
            assertThat(html).startsWith("<ul class=\"wp-block-latest-posts__list");
        }
    }

    /** The latest posts block's posts for the prepared {@code attributes}, for a visitor, on this thread. */
    private List<PostSnapshot> latestPosts(ObjectNode attributes) {
        List<List<PostSnapshot>> result = new java.util.ArrayList<>();
        CoreRenders.inRequestOnThisThread(scope -> {
            queries.set(home(Map.of()));
            result.add(latest.posts(attributes));
            return "";
        });
        return result.get(0);
    }

    /** The tags a latest posts list writes. */
    private static final List<String> LATEST_TAGS = List.of(
            "<ul ",
            "</ul>",
            "<li>",
            "</li>",
            "<a ",
            "</a>",
            "<div class=\"wp-block-latest-posts__",
            "</div>",
            "<time ",
            "</time>",
            "<p",
            "</p>",
            "<span class=\"screen-reader-text\">",
            "</span>");

    /** {@code markup} on the home page, for a visitor, on this thread. */
    private String renderLatest(String markup) {
        return CoreRenders.inRequestOnThisThread(scope -> {
                    queries.set(home(Map.of()));
                    return pipeline.doBlocks(markup, visitor());
                })
                .html();
    }

    private void assertListed(String label, PostPage found) {
        List<String> keys =
                found.posts().stream().map(PostSnapshot::id).map(site::key).toList();
        assertThat(keys).as(label).hasSizeLessThanOrEqualTo(CAP + 1);
        assertThat(keys).as(label).doesNotContainAnyElementsOf(HIDDEN);
    }

    /** The block query of {@code query} at {@code page}, for a visitor, on this thread. */
    private PostPage custom(JsonNode query, long page) {
        ObjectNode blockContext = JSON.createObjectNode();
        blockContext.put("queryId", "1\"><x");
        blockContext.set("query", query);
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
