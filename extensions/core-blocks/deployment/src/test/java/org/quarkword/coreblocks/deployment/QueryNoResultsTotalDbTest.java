package org.quarkword.coreblocks.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.hibernate.orm.PersistenceUnit;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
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
import org.quarkword.posts.PostSnapshot;

/**
 * {@code core/query-no-results} and {@code core/query-total} on both databases, on the list blocks' site (eleven
 * published posts, Charlie sticky, four pages), with what WordPress 7.1.3 writes for the same blocks and request. The
 * range's dash is U+2013, as WordPress's text holds it.
 */
class QueryNoResultsTotalDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = CoreBlocksApp.with(
            QueryNoResultsTotalDbTest.class,
            CoreRenders.class,
            TestMainQueries.class,
            PostFixtures.class,
            PostFixtures.Provisioner.class,
            Jdbc.class,
            Bounded.class);

    static final String DIV = "<div class=\"wp-block-query is-layout-flow wp-block-query-is-layout-flow\">";

    static final String DASH = " \u2013 ";

    static final String NOTHING = "<!-- wp:paragraph --><p>Nothing</p><!-- /wp:paragraph -->";

    static final String NO_RESULTS = noResults("", NOTHING);

    static final String SHOWN =
            "<div class=\"wp-block-query-no-results\"><p class=\"wp-block-paragraph\">Nothing</p></div>";

    static final String BOTH = "<!-- wp:query-total /--><!-- wp:query-total {\"displayType\":\"range-display\"} /-->";

    /** A Query block's {@code query} of {@code perPage} posts a page (none for {@code null}). */
    static String saved(String perPage, String sticky, boolean inherit, String extra) {
        return "{" + (perPage == null ? "" : "\"perPage\":" + perPage + ",")
                + "\"pages\":0,\"offset\":0,\"postType\":\"post\",\"order\":\"desc\",\"orderBy\":\"date\","
                + "\"author\":\"\",\"search\":\"\",\"exclude\":[],\"sticky\":\"" + sticky + "\",\"inherit\":" + inherit
                + extra + "}";
    }

    static final String CUSTOM = saved("3", "ignore", false, "");

    static final String UNPAGED = saved(null, "ignore", false, "");

    static final String INHERIT = saved("3", "", true, "");

    static String query(String head, String query, String inner) {
        return "<!-- wp:query {" + head + "\"query\":" + query + "} --><div class=\"wp-block-query\">" + inner
                + "</div><!-- /wp:query -->";
    }

    static String query(String query, String inner) {
        return query("\"queryId\":1,", query, inner);
    }

    static String noResults(String attributes, String inner) {
        return "<!-- wp:query-no-results " + (attributes.isEmpty() ? "" : attributes + " ") + "-->" + inner
                + "<!-- /wp:query-no-results -->";
    }

    static String total(String attributes) {
        return "<!-- wp:query-total " + (attributes.isEmpty() ? "" : attributes + " ") + "/-->";
    }

    /** The two totals (the count, then the range) in a Query wrapper. */
    static String totals(String count, String range) {
        return DIV + totalDiv(count) + totalDiv(range) + "</div>";
    }

    static String totalDiv(String text) {
        return "<div class=\"wp-block-query-total\">" + text + "</div>";
    }

    @Inject
    PostFixtures fixtures;

    @Inject
    TestMainQueries queries;

    @Inject
    Pipeline pipeline;

    @Inject
    @DataSource("quarkword")
    AgroalDataSource dataSource;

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
        try {
            Jdbc.update(dataSource, "delete from qw_post where site_id = 1 and slug like 'bulk-totals-%'");
            Jdbc.update(dataSource, "delete from qw_option where site_id = 1 and name = 'posts_per_page'");
        } finally {
            fixtures.cleanUp();
        }
    }

    @Test
    void noResultsOnlyWithoutPosts() {
        // the custom query lists posts: nothing; it finds none: the content
        assertThat(custom("/", query(CUSTOM, NO_RESULTS))).isEqualTo(DIV + "</div>");
        assertThat(custom("/", query(saved("3", "ignore", false, ",\"search\":\"zzzz\""), NO_RESULTS)))
                .isEqualTo(DIV + SHOWN + "</div>");
        // beyond the last page: the sticky post WordPress adds there keeps the block hidden
        assertThat(custom("/?query-1-page=99", query(saved("3", "", false, ""), NO_RESULTS)))
                .isEqualTo(DIV + "</div>");
        assertThat(custom("/?query-1-page=99", query(CUSTOM, NO_RESULTS))).isEqualTo(DIV + SHOWN + "</div>");
        // content empty in PHP's sense after its trim: nothing; other content as rendered, untrimmed
        for (String inner : List.of("", " \n\t ", "0")) {
            assertThat(custom("/?query-1-page=99", query(CUSTOM, noResults("", inner))))
                    .as("[%s]", inner)
                    .isEqualTo(DIV + "</div>");
        }
        assertThat(custom("/?query-1-page=99", query(CUSTOM, noResults("", "  x  "))))
                .isEqualTo(DIV + "<div class=\"wp-block-query-no-results\">  x  </div></div>");
        // the page key as post-template reads it: empty values and "0" are page 1, others PHP's (int)
        Map<String, Boolean> shown = new LinkedHashMap<>();
        shown.put("abc", false);
        shown.put("-2", false);
        shown.put("0", false);
        shown.put("", false);
        shown.put("3.7", false);
        shown.put(" 7", true);
        shown.put("7abc", true);
        shown.put("1e1", true);
        shown.put("1e400", false);
        shown.put("4", false);
        shown.put("5", true);
        shown.put("9223372036854775807", true);
        shown.put("99999999999999999999", true);
        shown.put("-99999999999999999999", true);
        for (Map.Entry<String, Boolean> c : shown.entrySet()) {
            assertThat(custom("/?query-1-page=x", Map.of("query-1-page", c.getKey()), query(CUSTOM, NO_RESULTS)))
                    .as("[%s]", c.getKey())
                    .isEqualTo(DIV + (c.getValue() ? SHOWN : "") + "</div>");
        }
        assertThat(custom("/?query-1-page[]=9", Map.of("query-1-page", Map.of("0", "9")), query(CUSTOM, NO_RESULTS)))
                .isEqualTo(DIV + "</div>");
        // perPage 11 on the page "abc" (0): the offset passes every post; on "0" (page 1) it does not
        assertThat(custom("/?query-1-page=abc", query(saved("11", "ignore", false, ""), NO_RESULTS)))
                .isEqualTo(DIV + SHOWN + "</div>");
        assertThat(custom("/?query-1-page=0", query(saved("11", "ignore", false, ""), NO_RESULTS)))
                .isEqualTo(DIV + "</div>");
        // a query that never pages lists its posts on any page
        assertThat(custom("/?query-1-page=99999999999999999999", query(UNPAGED, NO_RESULTS)))
                .isEqualTo(DIV + "</div>");
        // outside any Query and in a template item: the default query, which lists posts
        assertThat(custom("/", NO_RESULTS)).isEmpty();
        assertThat(custom("/", query(CUSTOM, "<!-- wp:post-template -->" + NO_RESULTS + "<!-- /wp:post-template -->")))
                .doesNotContain("Nothing");
        // the empty second Query of a search that finds nothing: its wrapper only
        String miss = saved("3", "", false, ",\"search\":\"zzzz\"");
        assertThat(custom(
                        "/",
                        query(
                                        miss,
                                        "<!-- wp:post-template --><!-- wp:post-title /--><!-- /wp:post-template -->"
                                                + noResults(
                                                        "", "<!-- wp:paragraph --><p>None</p><!-- /wp:paragraph -->"))
                                + query(miss, noResults("", ""))))
                .isEqualTo(DIV + "<div class=\"wp-block-query-no-results\"><p class=\"wp-block-paragraph\">None</p>"
                        + "</div></div>" + DIV + "</div>");
    }

    @Test
    void noResultsInheritsTheMainQuery() {
        // beyond the last page, and a search that finds nothing (with a link colour): the content
        assertThat(inherit("/?paged=9", List.of(), 0, 9, Set.of("is_404", "is_paged"), query(INHERIT, NO_RESULTS)))
                .isEqualTo(DIV + SHOWN + "</div>");
        assertThat(inherit(
                        "/?s=zzzz",
                        List.of(),
                        0,
                        0,
                        Set.of("is_search"),
                        query(
                                INHERIT,
                                noResults(
                                        "{\"style\":{\"elements\":{\"link\":{\"color\":{\"text\":\"#f00\"}}}}}",
                                        NOTHING))))
                .isEqualTo(DIV + "<div class=\"has-link-color wp-elements-1 wp-block-query-no-results\">"
                        + "<p class=\"wp-block-paragraph\">Nothing</p></div></div>");
        // the home lists posts: nothing
        assertThat(inherit(
                        "/",
                        List.of(site.post("charlie"), site.post("kilo")),
                        11,
                        0,
                        Set.of("is_home"),
                        query(INHERIT, NO_RESULTS)))
                .isEqualTo(DIV + "</div>");
        // without a main query (a REST render) the inheriting block counts no post, and shows its content; a custom
        // one reads page 1
        assertThat(rest(query(INHERIT, NO_RESULTS))).isEqualTo(DIV + SHOWN + "</div>");
        assertThat(rest(query(CUSTOM, NO_RESULTS))).isEqualTo(DIV + "</div>");
    }

    @Test
    void totals() {
        assertThat(custom("/", query(CUSTOM, BOTH)))
                .isEqualTo(totals("11 results found", "Displaying 1" + DASH + "3 of 11"));
        assertThat(custom("/?query-1-page=4", query(CUSTOM, BOTH)))
                .isEqualTo(totals("11 results found", "Displaying 10" + DASH + "11 of 11"));
        // beyond the last page nothing is found, with or without the sticky post WordPress adds there
        assertThat(custom("/?query-1-page=9", query(CUSTOM, BOTH)))
                .isEqualTo(totals("0 results found", "Displaying 0 of 0"));
        assertThat(custom("/?query-1-page=9", query(saved("3", "", false, ""), BOTH)))
                .isEqualTo(totals("0 results found", "Displaying 0 of 0"));
        // the added sticky post is not counted; the offset moves the posts, not the range
        assertThat(custom("/", query(saved("3", "", false, ""), BOTH)))
                .isEqualTo(totals("11 results found", "Displaying 1" + DASH + "3 of 11"));
        String offset2 = "{\"perPage\":3,\"pages\":0,\"offset\":2,\"postType\":\"post\",\"order\":\"desc\","
                + "\"orderBy\":\"date\",\"author\":\"\",\"search\":\"\",\"exclude\":[],\"sticky\":\"ignore\","
                + "\"inherit\":false}";
        assertThat(custom("/?query-1-page=2", query(offset2, BOTH)))
                .isEqualTo(totals("11 results found", "Displaying 4" + DASH + "6 of 11"));
        assertThat(custom("/?query-1-page=4", query(offset2, BOTH)))
                .isEqualTo(totals("0 results found", "Displaying 0 of 0"));
        // perPage null: never paged, the option's ten
        assertThat(custom("/", query(UNPAGED, BOTH)))
                .isEqualTo(totals("11 results found", "Displaying 1" + DASH + "10 of 11"));
        // nothing found; one found; the sticky posts only; all but them
        assertThat(custom("/", query(saved("3", "ignore", false, ",\"search\":\"zzz\""), BOTH)))
                .isEqualTo(totals("0 results found", "Displaying 0 of 0"));
        assertThat(custom("/", query(saved("3", "ignore", false, ",\"search\":\"Kilo\""), BOTH)))
                .isEqualTo(totals("1 result found", "Displaying 1 of 1"));
        assertThat(custom("/", query(saved("3", "only", false, ""), BOTH)))
                .isEqualTo(totals("1 result found", "Displaying 1 of 1"));
        assertThat(custom("/?query-1-page=4", query(saved("3", "exclude", false, ""), BOTH)))
                .isEqualTo(totals("10 results found", "Displaying 10 of 10"));
        // pages caps the links, not the range
        String pages2 = "{\"perPage\":3,\"pages\":2,\"offset\":0,\"postType\":\"post\",\"sticky\":\"ignore\","
                + "\"inherit\":false}";
        assertThat(custom("/?query-1-page=3", query(pages2, BOTH)))
                .isEqualTo(totals("11 results found", "Displaying 7" + DASH + "9 of 11"));
        // pages
        assertThat(custom(
                        "/",
                        query(
                                "{\"perPage\":2,\"pages\":0,\"postType\":\"page\",\"sticky\":\"\",\"inherit\":false}",
                                BOTH)))
                .isEqualTo(totals("4 results found", "Displaying 1" + DASH + "2 of 4"));
        // the saved page sizes as the query reads them, on page 2
        Map<String, String> sizes = new LinkedHashMap<>();
        sizes.put("0", "Displaying 11 of 11");
        sizes.put("\"0\"", "Displaying 11 of 11");
        sizes.put("1", "Displaying 2 of 11");
        sizes.put("11", "Displaying 0 of 0");
        sizes.put("-2", "Displaying 3" + DASH + "4 of 11");
        sizes.put("\"3.7\"", "Displaying 4" + DASH + "6 of 11");
        sizes.put("\"1e1\"", "Displaying 11 of 11");
        sizes.put("\"abc\"", "Displaying 11 of 11");
        sizes.put("true", "Displaying 11 of 11");
        sizes.put("[3]", "Displaying 11 of 11");
        sizes.put("100000000000", "Displaying 0 of 0");
        for (Map.Entry<String, String> c : sizes.entrySet()) {
            assertThat(custom(
                            "/?query-1-page=2",
                            query(
                                    saved(c.getKey(), "ignore", false, ""),
                                    total("{\"displayType\":\"range-display\"}"))))
                    .as(c.getKey())
                    .isEqualTo(DIV + totalDiv(c.getValue()) + "</div>");
        }
        // two queries on one address; no queryId; outside any Query and in a template item: the default query
        assertThat(custom(
                        "/?query-1-page=2&query-2-page=3",
                        query(saved("2", "ignore", false, ""), BOTH)
                                + query("\"queryId\":2,", saved("4", "ignore", false, ""), BOTH)))
                .isEqualTo(totals("11 results found", "Displaying 3" + DASH + "4 of 11")
                        + totals("11 results found", "Displaying 9" + DASH + "11 of 11"));
        assertThat(custom("/?query-page=2", query("", CUSTOM, BOTH)))
                .isEqualTo(totals("11 results found", "Displaying 4" + DASH + "6 of 11"));
        assertThat(custom("/?query-page=2", BOTH))
                .isEqualTo(totalDiv("11 results found") + totalDiv("Displaying 11 of 11"));
        String items = custom(
                "/?query-page=2",
                query(
                        saved("2", "ignore", false, ""),
                        "<!-- wp:post-template -->" + total("{\"displayType\":\"range-display\"}")
                                + "<!-- /wp:post-template -->"));
        assertThat(count(items, totalDiv("Displaying 11 of 11"))).isEqualTo(2);
    }

    @Test
    void totalPageCasts() {
        // query-total reads (int) ($_GET[key] ?? 1): "", "0" and "abc" are page 0, and the query runs at that page
        Map<String, String[]> casts = new LinkedHashMap<>();
        casts.put("abc", new String[] {"11 results found", "-2" + DASH + "0 of 11", "-9" + DASH + "0 of 11"});
        casts.put("-2", new String[] {"11 results found", "-8" + DASH + "-6 of 11", "-29" + DASH + "-20 of 11"});
        casts.put("0", new String[] {"11 results found", "-2" + DASH + "0 of 11", "-9" + DASH + "0 of 11"});
        casts.put("", new String[] {"11 results found", "-2" + DASH + "0 of 11", "-9" + DASH + "0 of 11"});
        casts.put("3.7", new String[] {"11 results found", "7" + DASH + "9 of 11", "21" + DASH + "11 of 11"});
        casts.put(" 7", new String[] {"0 results found", "0 of 0", "61" + DASH + "11 of 11"});
        casts.put("7abc", new String[] {"0 results found", "0 of 0", "61" + DASH + "11 of 11"});
        casts.put("1e1", new String[] {"0 results found", "0 of 0", "91" + DASH + "11 of 11"});
        casts.put("1e400", new String[] {"11 results found", "-2" + DASH + "0 of 11", "-9" + DASH + "0 of 11"});
        casts.put("-1", new String[] {"11 results found", "-5" + DASH + "-3 of 11", "-19" + DASH + "-10 of 11"});
        casts.put("2", new String[] {"11 results found", "4" + DASH + "6 of 11", "11 of 11"});
        casts.put(
                "9223372036854775807",
                new String[] {"0 results found", "0 of 0", "9.2233720368548E+19" + DASH + "11 of 11"});
        casts.put(
                "99999999999999999999",
                new String[] {"0 results found", "0 of 0", "9.2233720368548E+19" + DASH + "11 of 11"});
        casts.put("-99999999999999999999", new String[] {"0 results found", "0 of 0", "-9.2233720368548E+19 of 11"});
        casts.put("\u0000", new String[] {"11 results found", "-2" + DASH + "0 of 11", "-9" + DASH + "0 of 11"});
        casts.put("2\u0000x", new String[] {"11 results found", "4" + DASH + "6 of 11", "11 of 11"});
        casts.put("2" + "a".repeat(1_000_000), new String[] {"11 results found", "4" + DASH + "6 of 11", "11 of 11"});
        casts.put(
                "9".repeat(1_000_000),
                new String[] {"11 results found", "-2" + DASH + "0 of 11", "-9" + DASH + "0 of 11"});
        for (Map.Entry<String, String[]> c : casts.entrySet()) {
            String label = c.getKey().substring(0, Math.min(c.getKey().length(), 24));
            Map<String, Object> get = Map.of("query-1-page", c.getKey());
            String[] v = c.getValue();
            String unpagedCount = v[0].equals("0 results found") ? "11 results found" : v[0];
            assertThat(custom("/?query-1-page=x", get, query(CUSTOM, BOTH)))
                    .as("paged %s", label)
                    .isEqualTo(totals(v[0], "Displaying " + v[1]));
            assertThat(custom("/?query-1-page=x", get, query(UNPAGED, BOTH)))
                    .as("unpaged %s", label)
                    .isEqualTo(totals(unpagedCount, "Displaying " + v[2]));
        }
        // a list is page 1; no key is page 1
        assertThat(custom("/?query-1-page[]=2", Map.of("query-1-page", Map.of("0", "2")), query(CUSTOM, BOTH)))
                .isEqualTo(totals("11 results found", "Displaying 1" + DASH + "3 of 11"));
        assertThat(custom("/?x=1", query(CUSTOM, BOTH)))
                .isEqualTo(totals("11 results found", "Displaying 1" + DASH + "3 of 11"));
        // perPage 11: on "0" the query runs at page 0, whose offset passes every post; on "1" it lists them
        assertThat(custom("/?query-1-page=0", query(saved("11", "ignore", false, ""), BOTH)))
                .isEqualTo(totals("0 results found", "Displaying 0 of 0"));
        assertThat(custom("/?query-1-page=1", query(saved("11", "ignore", false, ""), BOTH)))
                .isEqualTo(totals("11 results found", "Displaying 1" + DASH + "11 of 11"));
        // outside any Query, a junk key: the default query on page 0
        assertThat(custom("/?query-page=abc", BOTH))
                .isEqualTo(totalDiv("11 results found") + totalDiv("Displaying -9" + DASH + "0 of 11"));
    }

    @Test
    void displayTypes() {
        // only the exact text range-display writes the range
        Map<String, String> types = new LinkedHashMap<>();
        types.put("\"range-display\"", "Displaying 4" + DASH + "6 of 11");
        for (String other : List.of(
                "\"total-results\"",
                "\"bogus\"",
                "\"\"",
                "null",
                "1",
                "true",
                "[\"range-display\"]",
                "{\"a\":1}",
                "\"Range-Display\"",
                "\"range-display\\u0000x\"",
                "\"" + "x".repeat(1_000_000) + "\"")) {
            types.put(other, "11 results found");
        }
        for (Map.Entry<String, String> t : types.entrySet()) {
            assertThat(custom("/?query-1-page=2", query(CUSTOM, total("{\"displayType\":" + t.getKey() + "}"))))
                    .as(t.getKey().substring(0, Math.min(t.getKey().length(), 24)))
                    .isEqualTo(DIV + totalDiv(t.getValue()) + "</div>");
        }
    }

    @Test
    void totalsInheritTheMainQuery() {
        // the main query's count and paged, the posts_per_page option's ten
        List<PostSnapshot> some = List.of(site.post("kilo"));
        assertThat(inherit("/", some, 11, 0, Set.of("is_home"), query(INHERIT, BOTH)))
                .isEqualTo(totals("11 results found", "Displaying 1" + DASH + "10 of 11"));
        assertThat(inherit("/?paged=2", some, 11, 2, Set.of("is_home", "is_paged"), query(INHERIT, BOTH)))
                .isEqualTo(totals("11 results found", "Displaying 11 of 11"));
        assertThat(inherit("/?paged=3", List.of(), 0, 3, Set.of("is_404", "is_paged"), query(INHERIT, BOTH)))
                .isEqualTo(totals("0 results found", "Displaying 0 of 0"));
        assertThat(inherit("/?p=4", some, 1, 0, Set.of("is_single", "is_singular"), query(INHERIT, BOTH)))
                .isEqualTo(totals("1 result found", "Displaying 1 of 1"));
        assertThat(inherit("/?s=o", some, 14, 0, Set.of("is_search"), query(INHERIT, BOTH)))
                .isEqualTo(totals("14 results found", "Displaying 1" + DASH + "10 of 14"));
        assertThat(inherit("/?cat=2", some, 2, 0, Set.of("is_category", "is_archive"), query(INHERIT, BOTH)))
                .isEqualTo(totals("2 results found", "Displaying 1" + DASH + "2 of 2"));
        // php: the page 99999999999999999999 reads as PHP_INT_MAX (the front lists the first page there): its first
        // post is a float past the integer range
        assertThat(inherit(
                        "/?paged=99999999999999999999",
                        some,
                        11,
                        Long.MAX_VALUE,
                        Set.of("is_home", "is_paged"),
                        query(INHERIT, BOTH)))
                .isEqualTo(totals("11 results found", "Displaying 9.2233720368548E+19" + DASH + "11 of 11"));
        // the page key is not read
        assertThat(inherit("/?query-1-page=3", some, 11, 0, Set.of("is_home"), query(INHERIT, BOTH)))
                .isEqualTo(totals("11 results found", "Displaying 1" + DASH + "10 of 11"));
        // a large count: no thousands separator
        assertThat(inherit("/?paged=120", some, 1245, 120, Set.of("is_home", "is_paged"), query(INHERIT, BOTH)))
                .isEqualTo(totals("1245 results found", "Displaying 1191" + DASH + "1200 of 1245"));
        // without a main query (a REST render): WordPress's query that never ran, nothing found and a size of 0
        assertThat(rest(query(INHERIT, BOTH))).isEqualTo(totals("0 results found", "Displaying 0" + DASH + "-1 of 0"));
        assertThat(rest(query(CUSTOM, BOTH))).isEqualTo(totals("11 results found", "Displaying 1" + DASH + "3 of 11"));
        assertThat(rest(BOTH)).isEqualTo(totalDiv("11 results found") + totalDiv("Displaying 1" + DASH + "10 of 11"));
    }

    @Test
    void postDataStaysWithTheItem() {
        // neither block resets the post data: a post content block after them in an item shows the item's own post
        for (String block : List.of(NO_RESULTS, total(""))) {
            String html = custom(
                    "/",
                    query(
                            saved("2", "ignore", false, ""),
                            "<!-- wp:post-template --><!-- wp:post-title /-->" + block
                                    + "<!-- wp:post-content /--><!-- /wp:post-template -->"));
            assertThat(html)
                    .as(block)
                    .contains("<p>Content of Kilo.</p>")
                    .contains("<p>Content of Classic.</p>")
                    .doesNotContain("Content of Charlie");
            assertThat(html).as(block).contains(">Kilo</h2>").contains(">Classic</h2>");
        }
    }

    @Test
    void wrapperSupports() {
        assertThat(custom(
                        "/?query-1-page=99",
                        query(
                                CUSTOM,
                                noResults(
                                        "{\"className\":\"x y\",\"textColor\":\"red\",\"fontSize\":\"small\","
                                                + "\"style\":{\"spacing\":{\"padding\":{\"top\":\"1px\"}}}}",
                                        NOTHING))))
                .isEqualTo(DIV + "<div class=\"x y wp-block-query-no-results has-text-color has-red-color"
                        + " has-small-font-size\"><p class=\"wp-block-paragraph\">Nothing</p></div></div>");
        assertThat(custom(
                        "/",
                        query(
                                CUSTOM,
                                total(
                                        "{\"displayType\":\"range-display\",\"className\":\"x y\",\"textAlign\":\"center\","
                                                + "\"fontSize\":\"small\",\"style\":{\"elements\":{\"link\":{\"color\":"
                                                + "{\"text\":\"#f00\"}}},\"color\":{\"text\":\"#00f\"}}}"))))
                .isEqualTo(DIV + "<div style=\"color:#00f\" class=\"x y wp-elements-1 wp-block-query-total"
                        + " has-text-color has-small-font-size\">Displaying 1" + DASH + "3 of 11</div></div>");
    }

    @Test
    void anOptionOfEveryPostIgnoresTheOffset() {
        // with the posts_per_page option at -1 a perPage of 0 takes it, and WordPress then pages nothing: neither a
        // limit nor the offset, so every post is listed and counted (the query here is capped at 100)
        String json = TestDb.kind().equals("postgresql") ? "cast(? as json)" : "?";
        Jdbc.update(dataSource, "delete from qw_option where site_id = 1 and name = 'posts_per_page'");
        Jdbc.update(
                dataSource,
                "insert into qw_option (site_id, name, value, autoload) values (1, 'posts_per_page', " + json
                        + ", true)",
                "-1");
        for (String perPage : List.of("0", "\"0\"")) {
            for (String offset : List.of("20", "2")) {
                String context = "{\"perPage\":" + perPage + ",\"pages\":0,\"offset\":" + offset
                        + ",\"postType\":\"post\",\"sticky\":\"ignore\",\"inherit\":false}";
                String html = custom(
                        "/",
                        query(
                                context,
                                BOTH + NO_RESULTS
                                        + "<!-- wp:post-template --><!-- wp:post-title /--><!-- /wp:post-template -->"));
                String label = perPage + " offset " + offset;
                assertThat(html)
                        .as(label)
                        .startsWith(DIV + totalDiv("11 results found") + totalDiv("Displaying 1" + DASH + "-1 of 11"))
                        .doesNotContain("Nothing");
                assertThat(count(html, "<li class=\"wp-block-post ")).as(label).isEqualTo(11);
            }
        }
    }

    @Test
    void aTotalRunsItsQueryOnce() {
        // a total builds and runs its query once: as many statements as a no-results block, which runs it once too
        String total = query(CUSTOM, total(""));
        String noResults = query(CUSTOM, NO_RESULTS);
        custom("/", total);
        custom("/", noResults);
        Statistics statistics = sessions.getStatistics();
        statistics.setStatisticsEnabled(true);
        try {
            long before = statistics.getPrepareStatementCount();
            custom("/", noResults);
            long noResultsStatements = statistics.getPrepareStatementCount() - before;
            before = statistics.getPrepareStatementCount();
            custom("/", total);
            long totalStatements = statistics.getPrepareStatementCount() - before;
            assertThat(noResultsStatements).isPositive();
            assertThat(totalStatements).isEqualTo(noResultsStatements);
        } finally {
            statistics.setStatisticsEnabled(false);
        }
    }

    @Test
    void largeCounts() {
        // 1,234 more posts: 1,245 published; counts without a thousands separator
        insertPosts(1_234);
        assertThat(custom("/", query(CUSTOM, BOTH)))
                .isEqualTo(totals("1245 results found", "Displaying 1" + DASH + "3 of 1245"));
        assertThat(custom("/?query-1-page=400", query(CUSTOM, BOTH)))
                .isEqualTo(totals("1245 results found", "Displaying 1198" + DASH + "1200 of 1245"));
        assertThat(custom("/?query-page=125", BOTH))
                .isEqualTo(totalDiv("1245 results found") + totalDiv("Displaying 1241" + DASH + "1245 of 1245"));
        // a perPage above max-query-items (100) pages by 100, and the range counts by the page shown; WordPress
        // writes the ranges 1 to 500 and 501 to 1000
        assertThat(custom("/", query(saved("500", "ignore", false, ""), BOTH)))
                .isEqualTo(totals("1245 results found", "Displaying 1" + DASH + "100 of 1245"));
        assertThat(custom("/?query-1-page=2", query(saved("500", "ignore", false, ""), BOTH)))
                .isEqualTo(totals("1245 results found", "Displaying 101" + DASH + "200 of 1245"));
    }

    // ---- helpers

    private void insertPosts(int count) {
        String digit = "(select 0 as i union all select 1 union all select 2 union all select 3 union all select 4"
                + " union all select 5 union all select 6 union all select 7 union all select 8 union all select 9)";
        String old = TestDb.kind().equals("postgresql") ? "timestamp '2001-01-01 00:00:00'" : "'2001-01-01 00:00:00'";
        Jdbc.update(
                dataSource,
                "insert into qw_post (site_id, type, status, slug, title, content, excerpt, created_at, modified_at,"
                        + " published_at, comment_status, ping_status, guid) select 1, 'post', 'publish',"
                        + " concat('bulk-totals-', n), concat('Bulk ', n), '', '', " + old + ", " + old + ", " + old
                        + ", 'closed', 'closed', concat('bulk-totals-guid-', n) from (select a.i + 10 * b.i"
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
        List<PostSnapshot> home = List.of(site.post("charlie"), site.post("kilo"));
        return render(main(uri, get, home, 11, 2, 0, Set.of("is_home", "is_front_page")), markup);
    }

    /** {@code markup} for a visitor on a listing of {@code posts}, {@code found} in all, at page {@code paged}. */
    private String inherit(
            String uri, List<PostSnapshot> posts, long found, long paged, Set<String> conditionals, String markup) {
        return render(main(uri, Map.of(), posts, found, posts.isEmpty() ? 0 : 2, paged, conditionals), markup);
    }

    private MainQuery main(
            String uri,
            Map<String, ?> get,
            List<PostSnapshot> posts,
            long found,
            int maxPages,
            long paged,
            Set<String> conditionals) {
        return new MainQuery(
                posts,
                found,
                maxPages,
                paged,
                0,
                conditionals,
                Optional.empty(),
                Map.of(),
                posts.stream().findFirst(),
                uri,
                new LinkedHashMap<String, Object>(get));
    }

    private String render(MainQuery main, String markup) {
        return CoreRenders.inRequest(scope -> {
                    queries.set(main);
                    queries.requestUri(main.requestUri());
                    Optional<RenderPost> global = main.globalPost().map(PostSnapshot::renderPost);
                    return pipeline.doBlocks(markup, context(global));
                })
                .html();
    }

    /** {@code markup} without a main query, as a REST render has none. */
    private String rest(String markup) {
        return CoreRenders.inRequest(scope -> pipeline.doBlocks(markup, context(Optional.empty())))
                .html();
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
}
