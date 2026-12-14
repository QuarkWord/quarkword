package org.quarkword.coreblocks.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.blocksrender.MainQuery;
import org.quarkword.blocksrender.runtime.Pipeline;
import org.quarkword.core.PostId;
import org.quarkword.core.RenderContext;
import org.quarkword.core.RenderPost;
import org.quarkword.core.SiteId;
import org.quarkword.posts.LinkBuilder;
import org.quarkword.posts.PostSnapshot;

/**
 * {@code core/query-pagination-numbers} on both databases, on the list blocks' site (eleven published posts and the
 * default permalink structure {@code /%year%/%monthnum%/%day%/%postname%/}), with what WordPress 7.1.3 writes for the
 * same blocks, structure and request. The inherited links start with this site's home where WordPress's start with
 * {@code http://wp.test}.
 *
 * <p>Expected items are written compactly: {@code [n]} is the current page, {@code …} the dots, and {@code n=href} a
 * link to page {@code n}.
 */
class QueryPaginationNumbersDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = CoreBlocksApp.with(
            QueryPaginationNumbersDbTest.class,
            CoreRenders.class,
            TestMainQueries.class,
            PostFixtures.class,
            PostFixtures.Provisioner.class,
            Jdbc.class,
            Bounded.class);

    static final String DIV = "<div class=\"wp-block-query is-layout-flow wp-block-query-is-layout-flow\">";

    static final String NUMBERS = "<!-- wp:query-pagination-numbers /-->";

    /** A Query block's {@code query} of {@code perPage} posts a page (none for {@code null}) and {@code pages}. */
    static String saved(String perPage, String pages, String sticky, boolean inherit) {
        return "{" + (perPage == null ? "" : "\"perPage\":" + perPage + ",") + "\"pages\":" + pages
                + ",\"offset\":0,\"postType\":\"post\",\"order\":\"desc\",\"orderBy\":\"date\",\"author\":\"\","
                + "\"search\":\"\",\"exclude\":[],\"sticky\":\"" + sticky + "\",\"inherit\":" + inherit + "}";
    }

    static final String CUSTOM = saved("3", "0", "ignore", false);

    static final String ONE = saved("1", "0", "ignore", false);

    static final String INHERIT = saved("3", "0", "", true);

    /** {@code inner} in a Query block of {@code query}; {@code head} holds the attributes before {@code query}. */
    static String query(String head, String query, String inner) {
        return "<!-- wp:query {" + head + "\"query\":" + query + "} --><div class=\"wp-block-query\">" + inner
                + "</div><!-- /wp:query -->";
    }

    static String query(String query, String inner) {
        return query("\"queryId\":1,", query, inner);
    }

    static String numbers(String attributes) {
        return "<!-- wp:query-pagination-numbers " + attributes + " /-->";
    }

    /**
     * The numbers block's output for {@code items}, written compactly ({@code [n]}, {@code …}, {@code n=href}), in a
     * {@code div} of {@code classes}; {@code ""} for no items.
     */
    static String block(String classes, String items) {
        if (items.isEmpty()) {
            return "";
        }
        List<String> out = new ArrayList<>();
        for (String item : items.split(" ")) {
            if (item.equals("…")) {
                out.add("<span class=\"page-numbers dots\">&hellip;</span>");
            } else if (item.startsWith("[")) {
                out.add("<span aria-current=\"page\" class=\"page-numbers current\">"
                        + item.substring(1, item.length() - 1) + "</span>");
            } else {
                int eq = item.indexOf('=');
                out.add("<a class=\"page-numbers\" href=\"" + item.substring(eq + 1) + "\">" + item.substring(0, eq)
                        + "</a>");
            }
        }
        return "<div class=\"" + classes + "\">" + String.join("\n", out) + "</div>";
    }

    static String block(String items) {
        return block("wp-block-query-pagination-numbers", items);
    }

    /** A Query wrapper holding the numbers block's {@code items}. */
    static String wrapped(String items) {
        return DIV + block(items) + "</div>";
    }

    @Inject
    PostFixtures fixtures;

    @Inject
    TestMainQueries queries;

    @Inject
    Pipeline pipeline;

    @Inject
    LinkBuilder links;

    @Inject
    @DataSource("quarkword")
    AgroalDataSource dataSource;

    PostFixtures.ListSite site;

    String home;

    @BeforeEach
    void site() throws Exception {
        site = fixtures.listSite();
        home = CoreRenders.inRequest(scope -> links.home()).html();
    }

    @AfterEach
    void cleanUp() throws Exception {
        try {
            Jdbc.update(dataSource, "delete from qw_post where site_id = 1 and slug like 'bulk-numbers-%'");
        } finally {
            fixtures.cleanUp();
        }
    }

    @Test
    void customNumbers() {
        // four pages of three: page 1 links its pages; off page 1 the fake argument cst
        assertThat(custom("/", query(CUSTOM, NUMBERS)))
                .isEqualTo(wrapped("[1] 2=?query-1-page=2 3=?query-1-page=3 4=?query-1-page=4"));
        assertThat(custom("/?query-1-page=2", query(CUSTOM, NUMBERS)))
                .isEqualTo(wrapped("1=?cst [2] 3=?query-1-page=3&#038;cst 4=?query-1-page=4&#038;cst"));
        assertThat(custom("/?query-1-page=4", query(CUSTOM, NUMBERS)))
                .isEqualTo(wrapped("1=?cst 2=?query-1-page=2&#038;cst 3=?query-1-page=3&#038;cst [4]"));
        // the page key's values as PHP casts them: the current page is at least 1, cst is added unless the page is 1
        Map<String, String> casts = new LinkedHashMap<>();
        casts.put("0", "[1] 2=?query-1-page=2 3=?query-1-page=3 4=?query-1-page=4");
        casts.put("", "[1] 2=?query-1-page=2 3=?query-1-page=3 4=?query-1-page=4");
        casts.put("abc", "[1] 2=?query-1-page=2&#038;cst 3=?query-1-page=3&#038;cst 4=?query-1-page=4&#038;cst");
        casts.put("-2", "[1] 2=?query-1-page=2&#038;cst 3=?query-1-page=3&#038;cst 4=?query-1-page=4&#038;cst");
        casts.put("3.7", "1=?cst 2=?query-1-page=2&#038;cst [3] 4=?query-1-page=4&#038;cst");
        casts.put(" 2", "1=?cst [2] 3=?query-1-page=3&#038;cst 4=?query-1-page=4&#038;cst");
        casts.put("2abc", "1=?cst [2] 3=?query-1-page=3&#038;cst 4=?query-1-page=4&#038;cst");
        casts.put("1e400", "[1] 2=?query-1-page=2&#038;cst 3=?query-1-page=3&#038;cst 4=?query-1-page=4&#038;cst");
        // beyond the last page the block's query finds nothing: no pages
        casts.put("1e1", "");
        casts.put("5", "");
        casts.put("9223372036854775807", "");
        casts.put("99999999999999999999", "");
        for (Map.Entry<String, String> c : casts.entrySet()) {
            String uri = "/?query-1-page=" + c.getKey().replace(" ", "%20");
            assertThat(custom(uri, Map.of("query-1-page", c.getKey()), query(CUSTOM, NUMBERS)))
                    .as(c.getKey())
                    .isEqualTo(wrapped(c.getValue()));
        }
        // a list page key reads as page 1
        assertThat(custom("/?query-1-page[]=2", Map.of("query-1-page", Map.of("0", "2")), query(CUSTOM, NUMBERS)))
                .isEqualTo(wrapped("[1] 2=?query-1-page=2 3=?query-1-page=3 4=?query-1-page=4"));
        // no queryId: the key query-page
        assertThat(custom("/?query-page=2", query("", CUSTOM, NUMBERS)))
                .isEqualTo(wrapped("1=?cst [2] 3=?query-page=3&#038;cst 4=?query-page=4&#038;cst"));
        // one page, and a query that finds nothing: no block
        assertThat(custom("/", query(saved("50", "0", "ignore", false), NUMBERS)))
                .isEqualTo(DIV + "</div>");
        assertThat(custom(
                        "/",
                        query(
                                "{\"perPage\":3,\"pages\":0,\"postType\":\"post\",\"search\":\"zzzz\","
                                        + "\"sticky\":\"ignore\",\"inherit\":false}",
                                NUMBERS)))
                .isEqualTo(DIV + "</div>");
        // outside any Query: the default query (ten a page) under query-page
        assertThat(custom("/?query-page=2", NUMBERS)).isEqualTo(block("1=?cst [2]"));
        // inside a template item the block sees only postId and postType: the default query under query-page
        assertThat(custom("/", query(CUSTOM, "<!-- wp:post-template -->" + NUMBERS + "<!-- /wp:post-template -->")))
                .contains(block("[1] 2=?query-page=2"));
        // a queryId of 1.5: PHP holds the request's keys as query-1_5-page, so the block reads page 1, and the
        // request's mangled key is the format's own
        assertThat(custom(
                        "/?query-1.5-page=2&query-1_5-page=3",
                        Map.of("query-1_5-page", "3"),
                        query("\"queryId\":1.5,", CUSTOM, NUMBERS)))
                .isEqualTo(wrapped("[1] 2=?query-1.5-page=2 3=?query-1.5-page=3 4=?query-1.5-page=4"));
    }

    @Test
    void twoQueriesOnOneAddress() {
        String two = saved("2", "0", "ignore", false);
        assertThat(custom(
                        "/?query-1-page=2&query-2-page=3",
                        Map.of("query-1-page", "2", "query-2-page", "3"),
                        query(two, NUMBERS) + query("\"queryId\":2,", two, NUMBERS)))
                .isEqualTo(wrapped("1=?cst&#038;query-2-page=3 [2] 3=?query-1-page=3&#038;cst&#038;query-2-page=3"
                                + " 4=?query-1-page=4&#038;cst&#038;query-2-page=3 …"
                                + " 6=?query-1-page=6&#038;cst&#038;query-2-page=3")
                        + wrapped("1=?cst&#038;query-1-page=2 2=?query-2-page=2&#038;cst&#038;query-1-page=2 [3]"
                                + " 4=?query-2-page=4&#038;cst&#038;query-1-page=2"
                                + " 5=?query-2-page=5&#038;cst&#038;query-1-page=2"
                                + " 6=?query-2-page=6&#038;cst&#038;query-1-page=2"));
    }

    @Test
    void midSizes() {
        // eleven pages of one, on page 6: the window as PHP's (int) reads the prepared midSize; a value the type
        // refuses (true, false, null, a list, an object) takes the default 2; below 0 counts as 2
        String c = "&#038;cst";
        String zero = "1=?cst … [6] … 11=?query-1-page=11" + c;
        String oneWide = "1=?cst … 5=?query-1-page=5" + c + " [6] 7=?query-1-page=7" + c + " … 11=?query-1-page=11" + c;
        String two = "1=?cst … 4=?query-1-page=4" + c + " 5=?query-1-page=5" + c + " [6] 7=?query-1-page=7" + c
                + " 8=?query-1-page=8" + c + " … 11=?query-1-page=11" + c;
        String three = "1=?cst … 3=?query-1-page=3" + c + " 4=?query-1-page=4" + c + " 5=?query-1-page=5" + c
                + " [6] 7=?query-1-page=7" + c + " 8=?query-1-page=8" + c + " 9=?query-1-page=9" + c
                + " … 11=?query-1-page=11" + c;
        String all = "1=?cst 2=?query-1-page=2" + c + " 3=?query-1-page=3" + c + " 4=?query-1-page=4" + c
                + " 5=?query-1-page=5" + c + " [6] 7=?query-1-page=7" + c + " 8=?query-1-page=8" + c
                + " 9=?query-1-page=9" + c + " 10=?query-1-page=10" + c + " 11=?query-1-page=11" + c;
        Map<String, String> sizes = new LinkedHashMap<>();
        sizes.put("0", zero);
        sizes.put("-1", two);
        sizes.put("1", oneWide);
        sizes.put("3", three);
        sizes.put("4", all);
        sizes.put("5", all);
        sizes.put("100", all);
        sizes.put("1000000000", all);
        sizes.put("1e9", all);
        sizes.put("1.9", oneWide);
        sizes.put("-0", zero);
        sizes.put("-0.0", zero);
        sizes.put("-1.5", two);
        sizes.put("-3", two);
        sizes.put("9223372036854775807", all);
        sizes.put("9223372036854775808", two);
        sizes.put("-9223372036854775809", two);
        sizes.put("1e400", zero);
        sizes.put("-1e400", zero);
        sizes.put("\"2\"", two);
        sizes.put("\"7\"", all);
        sizes.put("true", two);
        sizes.put("false", two);
        sizes.put("null", two);
        sizes.put("[3]", two);
        sizes.put("{\"a\":1}", two);
        for (Map.Entry<String, String> size : sizes.entrySet()) {
            assertThat(custom("/?query-1-page=6", query(ONE, numbers("{\"midSize\":" + size.getKey() + "}"))))
                    .as(size.getKey())
                    .isEqualTo(wrapped(size.getValue()));
        }
        assertThat(custom("/?query-1-page=6", query(ONE, NUMBERS))).isEqualTo(wrapped(two));
        // the window at the ends
        assertThat(custom("/", query(ONE, numbers("{\"midSize\":0}")))).isEqualTo(wrapped("[1] … 11=?query-1-page=11"));
        assertThat(custom("/?query-1-page=11", query(ONE, numbers("{\"midSize\":0}"))))
                .isEqualTo(wrapped("1=?cst … [11]"));
        assertThat(custom("/?query-1-page=2", query(ONE, numbers("{\"midSize\":1}"))))
                .isEqualTo(wrapped("1=?cst [2] 3=?query-1-page=3" + c + " … 11=?query-1-page=11" + c));
        assertThat(custom("/?query-1-page=3", query(ONE, numbers("{\"midSize\":1}"))))
                .isEqualTo(wrapped(
                        "1=?cst 2=?query-1-page=2" + c + " [3] 4=?query-1-page=4" + c + " … 11=?query-1-page=11" + c));
        assertThat(custom("/?query-1-page=4", query(ONE, numbers("{\"midSize\":1}"))))
                .isEqualTo(wrapped("1=?cst … 3=?query-1-page=3" + c + " [4] 5=?query-1-page=5" + c
                        + " … 11=?query-1-page=11" + c));
    }

    @Test
    void pagesCapTheNumbers() {
        // six pages of two, capped by the context's query.pages as PHP's (int) reads it
        String c = "&#038;cst";
        Map<String, String[]> caps = new LinkedHashMap<>();
        caps.put("2 on 2", new String[] {"2", "2", "1=?cst [2]"});
        caps.put("2 on 3", new String[] {"2", "3", "1=?cst 2=?query-1-page=2" + c});
        caps.put("-1 on 2", new String[] {"-1", "2", ""});
        caps.put("1 on 1", new String[] {"1", "1", ""});
        caps.put("3 on 5", new String[] {"3", "5", "1=?cst … 3=?query-1-page=3" + c});
        caps.put("10 on 2", new String[] {
            "10", "2", "1=?cst [2] 3=?query-1-page=3" + c + " 4=?query-1-page=4" + c + " … 6=?query-1-page=6" + c
        });
        caps.put("\"2\" on 1", new String[] {"\"2\"", "1", "[1] 2=?query-1-page=2"});
        caps.put("2.7 on 1", new String[] {"2.7", "1", "[1] 2=?query-1-page=2"});
        caps.put("true on 1", new String[] {"true", "1", ""});
        caps.put("[5] on 1", new String[] {"[5]", "1", ""});
        caps.put("\"x\" on 1", new String[] {"\"x\"", "1", "[1] 2=?query-1-page=2 3=?query-1-page=3 … 6=?query-1-page=6"
        });
        caps.put("2^63 on 1", new String[] {"9223372036854775808", "1", ""});
        for (Map.Entry<String, String[]> cap : caps.entrySet()) {
            String[] v = cap.getValue();
            assertThat(custom("/?query-1-page=" + v[1], query(saved("2", v[0], "ignore", false), NUMBERS)))
                    .as(cap.getKey())
                    .isEqualTo(wrapped(v[2]));
        }
        // a query that never pages counts two pages of the option's ten, whatever the page; far past the last page
        // nothing is current
        String unpaged = saved(null, "0", "ignore", false);
        Map<String, String> pages = new LinkedHashMap<>();
        pages.put("9223372036854775807", "1=?cst 2=?query-1-page=2" + c);
        pages.put("99999999999999999999", "1=?cst 2=?query-1-page=2" + c);
        pages.put("4294967298", "1=?cst 2=?query-1-page=2" + c);
        pages.put("2147483649", "1=?cst 2=?query-1-page=2" + c);
        pages.put("-99999999999999999999", "[1] 2=?query-1-page=2" + c);
        pages.put("2", "1=?cst [2]");
        pages.put("1", "[1] 2=?query-1-page=2");
        for (Map.Entry<String, String> page : pages.entrySet()) {
            assertThat(custom("/?query-1-page=" + page.getKey(), query(unpaged, NUMBERS)))
                    .as(page.getKey())
                    .isEqualTo(wrapped(page.getValue()));
        }
        // perPage 0 pages with the option's size
        assertThat(custom("/?query-1-page=2", query(saved("0", "0", "ignore", false), NUMBERS)))
                .isEqualTo(wrapped("1=?cst [2]"));
    }

    @Test
    void requestArguments() {
        String p3 = "&#038;paged=3";
        Map<String, String> requests = new LinkedHashMap<>();
        // paged replaces cst, even on page 1
        requests.put(
                "/?foo=b%20ar&paged=3&query-1-page=2",
                "1=?paged=3&#038;foo=b+ar [2] 3=?query-1-page=3&#038;paged=3&#038;foo=b+ar"
                        + " 4=?query-1-page=4&#038;paged=3&#038;foo=b+ar");
        requests.put("/?paged=3", "[1] 2=?query-1-page=2" + p3 + " 3=?query-1-page=3" + p3 + " 4=?query-1-page=4" + p3);
        requests.put(
                "/?paged=3&query-1-page=1",
                "[1] 2=?query-1-page=2" + p3 + " 3=?query-1-page=3" + p3 + " 4=?query-1-page=4" + p3);
        // paged as PHP's (int) reads it; 0 keeps cst
        String cst = "1=?cst [2] 3=?query-1-page=3&#038;cst 4=?query-1-page=4&#038;cst";
        requests.put("/?paged=0&query-1-page=2", cst);
        requests.put("/?paged=abc&query-1-page=2", cst);
        requests.put("/?paged=1e400&query-1-page=2", cst);
        requests.put(
                "/?paged=-1&query-1-page=2",
                "1=?paged=-1 [2] 3=?query-1-page=3&#038;paged=-1 4=?query-1-page=4&#038;paged=-1");
        requests.put(
                "/?paged=%207&query-1-page=2",
                "1=?paged=7 [2] 3=?query-1-page=3&#038;paged=7 4=?query-1-page=4&#038;paged=7");
        requests.put(
                "/?paged=2.9&query-1-page=2",
                "1=?paged=2 [2] 3=?query-1-page=3&#038;paged=2 4=?query-1-page=4&#038;paged=2");
        // the request's other arguments follow, url-encoded; a list is written with its indexes
        String y = "&#038;x=1&#038;y%5B0%5D=a&#038;y%5B1%5D=b";
        requests.put(
                "/?x=1&query-1-page=2&y[]=a&y[]=b",
                "1=?cst" + y + " [2] 3=?query-1-page=3&#038;cst" + y + " 4=?query-1-page=4&#038;cst" + y);
        String x = "&#038;x=%22%3E%3Cscript%3E";
        requests.put(
                "/?x=%22%3E%3Cscript%3E&query-1-page=2",
                "1=?cst" + x + " [2] 3=?query-1-page=3&#038;cst" + x + " 4=?query-1-page=4&#038;cst" + x);
        // the request's own cst keeps its place and gives its value
        requests.put(
                "/?query-1-page=2&cst=5", "1=?cst=5 [2] 3=?query-1-page=3&#038;cst=5 4=?query-1-page=4&#038;cst=5");
        String z = "&#038;x=a+b%2Bc&#038;z";
        requests.put(
                "/?query-1-page=2&x=a+b%2Bc&z",
                "1=?cst" + z + " [2] 3=?query-1-page=3&#038;cst" + z + " 4=?query-1-page=4&#038;cst" + z);
        requests.put("/?x=1", "[1] 2=?query-1-page=2&#038;x=1 3=?query-1-page=3&#038;x=1 4=?query-1-page=4&#038;x=1");
        requests.put("/?cst&query-1-page=3", "1=?cst 2=?query-1-page=2&#038;cst [3] 4=?query-1-page=4&#038;cst");
        // on a pretty address the path is left out
        requests.put(
                "/page/2/?query-1-page=2&x=1",
                "1=?cst&#038;x=1 [2] 3=?query-1-page=3&#038;cst&#038;x=1 4=?query-1-page=4&#038;cst&#038;x=1");
        requests.put("/page/3/?query-1-page=2", cst);
        for (Map.Entry<String, String> r : requests.entrySet()) {
            assertThat(custom(r.getKey(), query(CUSTOM, NUMBERS)))
                    .as(r.getKey())
                    .isEqualTo(wrapped(r.getValue()));
        }
        // a list paged reads as 1
        assertThat(custom(
                        "/?paged[]=2&query-1-page=2",
                        Map.of("paged", Map.of("0", "2"), "query-1-page", "2"),
                        query(CUSTOM, NUMBERS)))
                .isEqualTo(wrapped("1=?paged=1 [2] 3=?query-1-page=3&#038;paged=1 4=?query-1-page=4&#038;paged=1"));
    }

    @Test
    void inheritNumbers() {
        String h = home;
        // the home's four pages of three, on the default structure
        assertThat(inherit("/", 4, 0, Set.of("is_home"), query(INHERIT, NUMBERS)))
                .isEqualTo(wrapped("[1] 2=" + h + "/page/2/ 3=" + h + "/page/3/ 4=" + h + "/page/4/"));
        assertThat(inherit("/?paged=2", 4, 2, Set.of("is_home", "is_paged"), query(INHERIT, NUMBERS)))
                .isEqualTo(wrapped("1=" + h + "/ [2] 3=" + h + "/page/3/ 4=" + h + "/page/4/"));
        assertThat(inherit("/page/2/", 4, 2, Set.of("is_home", "is_paged"), query(INHERIT, NUMBERS)))
                .isEqualTo(wrapped("1=" + h + "/ [2] 3=" + h + "/page/3/ 4=" + h + "/page/4/"));
        // a search's five pages: the other arguments kept
        String q = "?s=o&#038;foo=bar";
        for (String uri : List.of("/?s=o&foo=bar&paged=2", "/page/2/?s=o&foo=bar")) {
            assertThat(inherit(uri, 5, 2, Set.of("is_search", "is_paged"), query(INHERIT, NUMBERS)))
                    .as(uri)
                    .isEqualTo(wrapped("1=" + h + "/" + q + " [2] 3=" + h + "/page/3/" + q + " 4=" + h + "/page/4/" + q
                            + " 5=" + h + "/page/5/" + q));
        }
        String k = "?query-1-page=3&#038;x=1";
        assertThat(inherit("/page/2/?query-1-page=3&x=1", 4, 2, Set.of("is_home", "is_paged"), query(INHERIT, NUMBERS)))
                .isEqualTo(wrapped("1=" + h + "/" + k + " [2] 3=" + h + "/page/3/" + k + " 4=" + h + "/page/4/" + k));
        assertThat(inherit(
                        "/?author=1&paged=2",
                        3,
                        2,
                        Set.of("is_author", "is_archive", "is_paged"),
                        query(INHERIT, NUMBERS)))
                .isEqualTo(wrapped("1=" + h + "/?author=1 [2] 3=" + h + "/page/3/?author=1"));
        // beyond the last page, a single post: no pages, no block
        assertThat(inherit("/?paged=9", 0, 9, Set.of("is_404", "is_paged"), query(INHERIT, NUMBERS)))
                .isEqualTo(DIV + "</div>");
        assertThat(inherit("/?p=4", 0, 0, Set.of("is_single", "is_singular"), query(INHERIT, NUMBERS)))
                .isEqualTo(DIV + "</div>");
        // the largest paged, PHP_INT_MAX as WordPress reads 99999999999999999999: nothing current
        assertThat(inherit(
                        "/?paged=99999999999999999999",
                        2,
                        Long.MAX_VALUE,
                        Set.of("is_home", "is_paged"),
                        query(INHERIT, NUMBERS)))
                .isEqualTo(wrapped("1=" + h + "/ 2=" + h + "/page/2/"));
        // the cap, on page 2 of 6
        String six = "1=" + h + "/ [2] 3=" + h + "/page/3/";
        assertThat(inherit("/?paged=2", 6, 2, Set.of("is_home", "is_paged"), query(saved("3", "3", "", true), NUMBERS)))
                .isEqualTo(wrapped(six));
        for (String cap : List.of("1", "-1", "\"1\"")) {
            assertThat(inherit(
                            "/?paged=2",
                            6,
                            2,
                            Set.of("is_home", "is_paged"),
                            query(saved("3", cap, "", true), NUMBERS)))
                    .as(cap)
                    .isEqualTo(DIV + "</div>");
        }
        // midSize 0 and 1e9 on page 3 of 6
        assertThat(inherit(
                        "/?paged=3", 6, 3, Set.of("is_home", "is_paged"), query(INHERIT, numbers("{\"midSize\":0}"))))
                .isEqualTo(wrapped("1=" + h + "/ … [3] … 6=" + h + "/page/6/"));
        assertThat(inherit(
                        "/?paged=3", 6, 3, Set.of("is_home", "is_paged"), query(INHERIT, numbers("{\"midSize\":1e9}"))))
                .isEqualTo(wrapped("1=" + h + "/ 2=" + h + "/page/2/ [3] 4=" + h + "/page/4/ 5=" + h + "/page/5/ 6=" + h
                        + "/page/6/"));
        // without a main query (a REST render) an inheriting block writes nothing
        assertThat(CoreRenders.inRequest(scope -> pipeline.doBlocks(query(INHERIT, NUMBERS), visitor()))
                        .html())
                .isEqualTo(DIV + "</div>");
    }

    @Test
    void enhancedDirectives() {
        String head = "<div data-wp-context=\"{}\" data-wp-interactive=\"core/query\" data-wp-key=\"7\""
                + " data-wp-router-region=\"query-7\" class=\"wp-block-query is-layout-flow"
                + " wp-block-query-is-layout-flow\">";
        String nav = " data-wp-on--click=\"core/query::actions.navigate\"";
        assertThat(custom("/?query-7-page=6", query("\"queryId\":7,\"enhancedPagination\":true,", ONE, NUMBERS)))
                .isEqualTo(head + "<div class=\"wp-block-query-pagination-numbers\">"
                        + "<a data-wp-key=\"index-0\"" + nav + " class=\"page-numbers\" href=\"?cst\">1</a>\n"
                        + "<span data-wp-key=\"index-1\" class=\"page-numbers dots\">&hellip;</span>\n"
                        + "<a data-wp-key=\"index-2\"" + nav
                        + " class=\"page-numbers\" href=\"?query-7-page=4&#038;cst\">4</a>\n"
                        + "<a data-wp-key=\"index-3\"" + nav
                        + " class=\"page-numbers\" href=\"?query-7-page=5&#038;cst\">5</a>\n"
                        + "<span data-wp-key=\"index-4\" aria-current=\"page\" class=\"page-numbers current\">6</span>\n"
                        + "<a data-wp-key=\"index-5\"" + nav
                        + " class=\"page-numbers\" href=\"?query-7-page=7&#038;cst\">7</a>\n"
                        + "<a data-wp-key=\"index-6\"" + nav
                        + " class=\"page-numbers\" href=\"?query-7-page=8&#038;cst\">8</a>\n"
                        + "<span data-wp-key=\"index-7\" class=\"page-numbers dots\">&hellip;</span>\n"
                        + "<a data-wp-key=\"index-8\"" + nav
                        + " class=\"page-numbers\" href=\"?query-7-page=11&#038;cst\">11</a></div></div>");
        // an enhancedPagination of 1 is truthy for the numbers, though the wrapper stays static
        assertThat(custom("/?query-7-page=2", query("\"queryId\":7,\"enhancedPagination\":1,", CUSTOM, NUMBERS)))
                .isEqualTo(DIV + "<div class=\"wp-block-query-pagination-numbers\">"
                        + "<a data-wp-key=\"index-0\"" + nav + " class=\"page-numbers\" href=\"?cst\">1</a>\n"
                        + "<span data-wp-key=\"index-1\" aria-current=\"page\" class=\"page-numbers current\">2</span>\n"
                        + "<a data-wp-key=\"index-2\"" + nav
                        + " class=\"page-numbers\" href=\"?query-7-page=3&#038;cst\">3</a>\n"
                        + "<a data-wp-key=\"index-3\"" + nav
                        + " class=\"page-numbers\" href=\"?query-7-page=4&#038;cst\">4</a></div></div>");
        // inheriting
        assertThat(inherit(
                        "/?paged=2",
                        2,
                        2,
                        Set.of("is_home", "is_paged"),
                        query("\"queryId\":7,\"enhancedPagination\":true,", INHERIT, NUMBERS)))
                .isEqualTo(head + "<div class=\"wp-block-query-pagination-numbers\">"
                        + "<a data-wp-key=\"index-0\"" + nav + " class=\"page-numbers\" href=\"" + home + "/\">1</a>\n"
                        + "<span data-wp-key=\"index-1\" aria-current=\"page\" class=\"page-numbers current\">2</span>"
                        + "</div></div>");
    }

    @Test
    void wrapperSupports() {
        assertThat(custom("/?query-1-page=2", query(CUSTOM, numbers("{\"className\":\"x y\",\"fontSize\":\"small\"}"))))
                .isEqualTo(DIV
                        + block(
                                "x y wp-block-query-pagination-numbers has-small-font-size",
                                "1=?cst [2] 3=?query-1-page=3&#038;cst 4=?query-1-page=4&#038;cst")
                        + "</div>");
    }

    @Test
    void postDataFollowsTheBlockQuery() {
        // WordPress resets the post data while the block's query stands in for the main query, so a post content
        // block after the numbers in an item shows the block query's first post: the sticky Charlie of the default
        // query, in Kilo's and in Classic's item
        String items = "<!-- wp:post-template --><!-- wp:post-title /-->" + NUMBERS
                + "<!-- wp:post-content /--><!-- /wp:post-template -->";
        String html = custom("/", query(saved("2", "0", "ignore", false), items));
        assertThat(count(html, "<p>Content of Charlie.</p>")).isEqualTo(2);
        assertThat(html).contains(">Kilo</h2>").contains(">Classic</h2>").doesNotContain("Content of Kilo");
        // without the numbers each item shows its own content
        String plain = custom(
                "/",
                query(
                        saved("2", "0", "ignore", false),
                        "<!-- wp:post-template --><!-- wp:post-title /--><!-- wp:post-content /-->"
                                + "<!-- /wp:post-template -->"));
        assertThat(plain).contains("<p>Content of Kilo.</p>").contains("<p>Content of Classic.</p>");
    }

    @Test
    void midSizeIsCapped() throws Exception {
        // 5,000 more posts: 5,011 pages of one. WordPress links every page of a window of 1e9; a window holding more
        // than 2 × 100 + 1 pages is cut to max-query-items (100) on each side, which is what WordPress writes for 100
        insertPosts(5_000);
        String markup = query(ONE, numbers("{\"midSize\":1000000000}"));
        String html =
                Bounded.bounded("midSize 1e9 over 5,011 pages", 5_011, () -> custom("/?query-1-page=2500", markup));
        assertThat(count(html, "page-numbers")).isEqualTo(2 * 1 + 2 * 100 + 1 + 2);
        assertThat(html.length()).isEqualTo(PHP_MID_100_LENGTH);
        assertThat(md5(html)).isEqualTo(PHP_MID_100_MD5);
        // a window holding few pages prints what WordPress prints, however large its midSize: a pages cap of 5 far
        // below page 300, and 150 pages from page 1
        String c = "&#038;cst";
        assertThat(custom("/?query-1-page=300", query(saved("1", "5", "ignore", false), numbers("{\"midSize\":1e9}"))))
                .isEqualTo(wrapped("1=?cst 2=?query-1-page=2" + c + " 3=?query-1-page=3" + c + " 4=?query-1-page=4" + c
                        + " 5=?query-1-page=5" + c));
        String hundredFifty = custom("/", query(saved("1", "150", "ignore", false), numbers("{\"midSize\":1e9}")));
        assertThat(count(hundredFifty, "page-numbers")).isEqualTo(150);
        assertThat(hundredFifty.length()).isEqualTo(8_476);
        assertThat(md5(hundredFifty)).isEqualTo("6a03d8190beb2319252f113ec9262b21");
        // the last of 5,011 pages, the default window
        assertThat(custom("/?query-1-page=5011", query(ONE, NUMBERS)))
                .isEqualTo(wrapped(
                        "1=?cst … 5,009=?query-1-page=5009&#038;cst 5,010=?query-1-page=5010&#038;cst" + " [5,011]"));
    }

    /** What WordPress writes for {@code midSize} 100 on page 2,500 of 5,011: its length and MD5. */
    static final int PHP_MID_100_LENGTH = 14_206;

    static final String PHP_MID_100_MD5 = "dbb335adf4cc4ae1354db260792c9bbd";

    // ---- helpers

    private void insertPosts(int count) {
        String digit = "(select 0 as i union all select 1 union all select 2 union all select 3 union all select 4"
                + " union all select 5 union all select 6 union all select 7 union all select 8 union all select 9)";
        String now = TestDb.kind().equals("postgresql") ? "now()" : "utc_timestamp(6)";
        Jdbc.update(
                dataSource,
                "insert into qw_post (site_id, type, status, slug, title, content, excerpt, created_at, modified_at,"
                        + " published_at, comment_status, ping_status, guid) select 1, 'post', 'publish',"
                        + " concat('bulk-numbers-', n), concat('Bulk ', n), '', '', " + now + ", " + now + ", " + now
                        + ", 'closed', 'closed', concat('bulk-numbers-guid-', n) from (select a.i + 10 * b.i"
                        + " + 100 * c.i + 1000 * d.i as n from " + digit + " a cross join " + digit + " b cross join "
                        + digit + " c cross join " + digit + " d) numbers where n < " + count);
    }

    /** {@code markup} for a visitor on the home's first page, requested at {@code uri}. */
    private String custom(String uri, String markup) {
        Map<String, Object> get = new LinkedHashMap<>();
        String query = uri.indexOf('?') < 0 ? "" : uri.substring(uri.indexOf('?') + 1);
        for (String pair : query.split("&")) {
            if (!pair.isEmpty()) {
                int eq = pair.indexOf('=');
                String key = eq < 0 ? pair : pair.substring(0, eq);
                String value = eq < 0 ? "" : pair.substring(eq + 1);
                get.put(decode(key), decode(value));
            }
        }
        return custom(uri, get, markup);
    }

    private static String decode(String text) {
        return java.net.URLDecoder.decode(text, StandardCharsets.UTF_8);
    }

    private String custom(String uri, Map<String, ?> get, String markup) {
        return render(main(uri, get, 2, 0, Set.of("is_home", "is_front_page")), uri, markup);
    }

    /** {@code markup} for a visitor on a listing of {@code maxPages} pages at page {@code paged}. */
    private String inherit(String uri, int maxPages, long paged, Set<String> conditionals, String markup) {
        Map<String, Object> get = new LinkedHashMap<>();
        String query = uri.indexOf('?') < 0 ? "" : uri.substring(uri.indexOf('?') + 1);
        for (String pair : query.split("&")) {
            if (!pair.isEmpty()) {
                int eq = pair.indexOf('=');
                get.put(pair.substring(0, eq), pair.substring(eq + 1));
            }
        }
        return render(main(uri, get, maxPages, paged, conditionals), uri, markup);
    }

    private MainQuery main(String uri, Map<String, ?> get, int maxPages, long paged, Set<String> conditionals) {
        List<PostSnapshot> found = maxPages == 0 ? List.of() : List.of(site.post("kilo"));
        return new MainQuery(
                found,
                found.isEmpty() ? 0 : 11,
                maxPages,
                paged,
                0,
                conditionals,
                Optional.empty(),
                Map.of(),
                found.stream().findFirst(),
                uri,
                new LinkedHashMap<String, Object>(get));
    }

    private String render(MainQuery main, String uri, String markup) {
        return CoreRenders.inRequest(scope -> {
                    queries.set(main);
                    queries.requestUri(uri);
                    Optional<RenderPost> global = main.globalPost().map(PostSnapshot::renderPost);
                    return pipeline.doBlocks(markup, context(global));
                })
                .html();
    }

    private static RenderContext visitor() {
        return context(Optional.empty());
    }

    /** A visitor's front-end render context on the main site, with {@code post} as its global post. */
    private static RenderContext context(Optional<RenderPost> post) {
        return new RenderContext() {
            @Override
            public SiteId site() {
                return PostFixtures.MAIN;
            }

            @Override
            public Optional<RenderPost> post() {
                return post;
            }

            @Override
            public boolean passwordGiven(PostId id) {
                return false;
            }
        };
    }

    private static int count(String text, String part) {
        int n = 0;
        for (int at = text.indexOf(part); at >= 0; at = text.indexOf(part, at + 1)) {
            n++;
        }
        return n;
    }

    private static String md5(String text) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("MD5").digest(text.getBytes(StandardCharsets.UTF_8)));
    }
}
