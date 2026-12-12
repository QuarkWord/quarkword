package org.quarkword.coreblocks.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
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
 * {@code core/query-pagination}, {@code core/query-pagination-next} and {@code core/query-pagination-previous} on both
 * databases, on the list blocks' site (eleven published posts, three a page: four pages, and the default permalink
 * structure {@code /%year%/%monthnum%/%day%/%postname%/}), with what WordPress 7.1.3 writes for the same blocks,
 * structure and request. The inherited links start with this site's home where WordPress's start with
 * {@code http://wp.test}.
 */
class QueryPaginationDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = CoreBlocksApp.with(
            QueryPaginationDbTest.class,
            CoreRenders.class,
            TestMainQueries.class,
            PostFixtures.class,
            PostFixtures.Provisioner.class,
            Jdbc.class,
            Bounded.class);

    static final String DIV = "<div class=\"wp-block-query is-layout-flow wp-block-query-is-layout-flow\">";

    static final String NAV = "<nav class=\"wp-block-query-pagination is-layout-flex"
            + " wp-block-query-pagination-is-layout-flex\" aria-label=\"Pagination\">";

    static final String LINKS = "<!-- wp:query-pagination --><!-- wp:query-pagination-previous /-->"
            + "<!-- wp:query-pagination-next /--><!-- /wp:query-pagination -->";

    /** A Query block of three posts a page, {@code pages} and {@code sticky} as given. */
    static String saved(String pages, String sticky, boolean inherit) {
        return "{\"perPage\":3,\"pages\":" + pages + ",\"offset\":0,\"postType\":\"post\",\"order\":\"desc\","
                + "\"orderBy\":\"date\",\"author\":\"\",\"search\":\"\",\"exclude\":[],\"sticky\":\"" + sticky
                + "\",\"inherit\":" + inherit + "}";
    }

    static final String CUSTOM = saved("0", "ignore", false);

    static final String INHERIT = saved("0", "", true);

    /** {@code inner} in a Query block of {@code query}; {@code head} holds the attributes before {@code query}. */
    static String query(String head, String query, String inner) {
        return "<!-- wp:query {" + head + "\"query\":" + query + "} --><div class=\"wp-block-query\">" + inner
                + "</div><!-- /wp:query -->";
    }

    static String query(String query, String inner) {
        return query("\"queryId\":1,", query, inner);
    }

    static String previous(String href) {
        return "<a href=\"" + href + "\" class=\"wp-block-query-pagination-previous\">Previous Page</a>";
    }

    static String next(String href) {
        return "<a href=\"" + href + "\" class=\"wp-block-query-pagination-next\">Next Page</a>";
    }

    /** The Query's wrapper holding a container of {@code links}, or holding nothing without links. */
    static String nav(String links) {
        return DIV + (links.isEmpty() ? "" : NAV + links + "</nav>") + "</div>";
    }

    @Inject
    PostFixtures fixtures;

    @Inject
    TestMainQueries queries;

    @Inject
    Pipeline pipeline;

    @Inject
    LinkBuilder links;

    PostFixtures.ListSite site;

    String home;

    @BeforeEach
    void site() throws Exception {
        site = fixtures.listSite();
        home = CoreRenders.inRequest(scope -> links.home()).html();
    }

    @AfterEach
    void cleanUp() throws Exception {
        fixtures.cleanUp();
    }

    @Test
    void customNextAndPrevious() {
        String titles = "<!-- wp:post-template --><!-- wp:post-title /--><!-- /wp:post-template -->";
        // the first page: a next link only, to the request's own address with the page key
        assertThat(custom("/", Map.of(), query(saved("0", "", false), LINKS))).isEqualTo(nav(next("/?query-1-page=2")));
        // the second page writes page 1 explicitly
        assertThat(custom("/?query-1-page=2", Map.of("query-1-page", "2"), query(saved("0", "", false), LINKS)))
                .isEqualTo(nav(previous("/?query-1-page=1") + next("/?query-1-page=3")));
        // beyond the last page the block query finds nothing: no links, the sticky post still listed
        assertThat(custom(
                        "/?query-1-page=99",
                        Map.of("query-1-page", "99"),
                        query(saved("0", "", false), titles + LINKS)))
                .isEqualTo(DIV + "<ul class=\"wp-block-post-template is-layout-flow"
                        + " wp-block-post-template-is-layout-flow\"><li class=\"wp-block-post post-"
                        + site.post("charlie").id().value() + " post type-post status-publish format-standard sticky"
                        + " hentry category-uncategorized tag-cars\"><h2 class=\"wp-block-post-title\">Charlie</h2>"
                        + "</li></ul></div>");
        // page -2: a next link to page -1 and no previous link
        assertThat(custom("/?query-1-page=-2", Map.of("query-1-page", "-2"), query(saved("0", "", false), LINKS)))
                .isEqualTo(nav(next("/?query-1-page=-1")));
        // the page key's values as PHP casts them
        Map<String, String> casts = new LinkedHashMap<>();
        casts.put("0", next("/?query-1-page=2"));
        casts.put("abc", next("/?query-1-page=1"));
        casts.put("4", previous("/?query-1-page=3"));
        casts.put("5", "");
        casts.put("3.7", previous("/?query-1-page=2") + next("/?query-1-page=4"));
        casts.put(" 2", previous("/?query-1-page=1") + next("/?query-1-page=3"));
        casts.put("2abc", previous("/?query-1-page=1") + next("/?query-1-page=3"));
        casts.put("1e1", "");
        casts.put("1e400", next("/?query-1-page=1"));
        for (Map.Entry<String, String> c : casts.entrySet()) {
            String uri = "/?query-1-page=" + c.getKey().replace(" ", "%20");
            assertThat(custom(uri, Map.of("query-1-page", c.getKey()), query(CUSTOM, LINKS)))
                    .as(c.getKey())
                    .isEqualTo(nav(c.getValue()));
        }
        // a list key reads as page 1
        assertThat(custom("/?query-1-page[]=2", Map.of("query-1-page", Map.of("0", "2")), query(CUSTOM, LINKS)))
                .isEqualTo(nav(next("/?query-1-page=2")));
        // a repeated key: the last counts, and the other arguments stay
        assertThat(custom(
                        "/?query-1-page=2&query-1-page=3&paged=2",
                        Map.of("query-1-page", "3", "paged", "2"),
                        query(CUSTOM, LINKS)))
                .isEqualTo(nav(previous("/?query-1-page=2&#038;paged=2") + next("/?query-1-page=4&#038;paged=2")));
    }

    @Test
    void unpagedQueriesCountTwoPages() {
        // perPage null never pages: the option's ten posts, two pages, whatever the page; past the largest integer
        // the next page is a float as PHP prints it
        String unpaged = "{\"pages\":0,\"offset\":0,\"postType\":\"post\",\"order\":\"desc\",\"orderBy\":\"date\","
                + "\"sticky\":\"ignore\",\"inherit\":false}";
        Map<String, String> pages = new LinkedHashMap<>();
        pages.put("9223372036854775807", next("/?query-1-page=9.2233720368548E+18"));
        pages.put("99999999999999999999", next("/?query-1-page=9.2233720368548E+18"));
        pages.put("-99999999999999999999", next("/?query-1-page=-9223372036854775807"));
        pages.put("2", previous("/?query-1-page=1"));
        for (Map.Entry<String, String> c : pages.entrySet()) {
            assertThat(custom(
                            "/?query-1-page=" + c.getKey(), Map.of("query-1-page", c.getKey()), query(unpaged, LINKS)))
                    .as(c.getKey())
                    .isEqualTo(nav(c.getValue()));
        }
        // perPage 3 at the largest page: beyond the last
        assertThat(custom(
                        "/?query-1-page=99999999999999999999",
                        Map.of("query-1-page", "99999999999999999999"),
                        query(CUSTOM, LINKS)))
                .isEqualTo(nav(""));
    }

    @Test
    void pagesCapTheLinks() {
        // nine Query blocks capped at -5, -1, 0, 1, 2, 3, 4, 5 and 10 pages, on pages -2 to 5 (P: previous, N: next)
        int[] caps = {-5, -1, 0, 1, 2, 3, 4, 5, 10};
        Map<String, String> grid = new LinkedHashMap<>();
        grid.put("-2", "-- -N -N -N -N -N -N -N -N");
        grid.put("0", "-- -- -N -- -N -N -N -N -N");
        grid.put("1", "-- -- -N -- -N -N -N -N -N");
        grid.put("2", "-- -- PN -- P- PN PN PN PN");
        grid.put("3", "-- -- PN -- -- P- PN PN PN");
        grid.put("4", "-- -- P- -- -- -- P- P- P-");
        grid.put("5", "-- -- -- -- -- -- -- -- --");
        for (Map.Entry<String, String> row : grid.entrySet()) {
            String page = row.getKey();
            StringBuilder markup = new StringBuilder();
            StringBuilder uri = new StringBuilder("/?");
            Map<String, Object> get = new LinkedHashMap<>();
            for (int i = 0; i < caps.length; i++) {
                String id = Integer.toString(i + 1);
                markup.append(query(
                        "\"queryId\":" + id + ",",
                        saved(Integer.toString(caps[i]), "ignore", false),
                        "<!-- wp:query-pagination-previous {\"label\":\"P\"} /-->"
                                + "<!-- wp:query-pagination-next {\"label\":\"N\"} /-->"));
                uri.append(i == 0 ? "" : "&")
                        .append("query-")
                        .append(id)
                        .append("-page=")
                        .append(page);
                get.put("query-" + id + "-page", page);
            }
            String html = custom(uri.toString(), get, markup.toString());
            String[] expected = row.getValue().split(" ");
            String[] queries = html.split("</div>", -1);
            for (int i = 0; i < caps.length; i++) {
                String got = (queries[i].contains(">P</a>") ? "P" : "-") + (queries[i].contains(">N</a>") ? "N" : "-");
                assertThat(got).as("cap %d on page %s", caps[i], page).isEqualTo(expected[i]);
            }
        }
        // the cap read as PHP's (int): "2", 2.7, true and [5]
        assertThat(custom(
                        "/?query-1-page=3", Map.of("query-1-page", "3"), query(saved("\"2\"", "ignore", false), LINKS)))
                .isEqualTo(nav(""));
        assertThat(custom("/?query-1-page=2", Map.of("query-1-page", "2"), query(saved("2.7", "ignore", false), LINKS)))
                .isEqualTo(nav(previous("/?query-1-page=1")));
        assertThat(custom("/", Map.of(), query(saved("true", "ignore", false), LINKS)))
                .isEqualTo(nav(""));
        assertThat(custom("/?query-1-page=2", Map.of("query-1-page", "2"), query(saved("[5]", "ignore", false), LINKS)))
                .isEqualTo(nav(""));
    }

    @Test
    void hostileSavedValues() {
        // caps as PHP's (int) reads them, on pages 2 and 4 of 4 (P: previous, N: next)
        List<String> caps = List.of(
                "\"3.7\"",
                "\"1e1\"",
                "\" 7\"",
                "\"7abc\"",
                "-0",
                "-0.0",
                "9223372036854775807",
                "9223372036854775808",
                "-9223372036854775809",
                "1e400",
                "true",
                "false",
                "null",
                "[]",
                "[\"x\"]",
                "{\"a\":1}",
                "\"2\\u0000x\"",
                "\"1\"",
                "1.9");
        Map<String, String> grid = new LinkedHashMap<>();
        grid.put("2", "PN PN PN PN PN PN PN -- -- PN -- PN PN PN -- -- P- -- --");
        grid.put("4", "-- P- P- P- P- P- P- -- -- P- -- P- P- P- -- -- -- -- --");
        for (Map.Entry<String, String> row : grid.entrySet()) {
            String page = row.getKey();
            StringBuilder markup = new StringBuilder();
            StringBuilder uri = new StringBuilder("/?");
            Map<String, Object> get = new LinkedHashMap<>();
            for (int i = 0; i < caps.size(); i++) {
                String id = Integer.toString(i + 1);
                markup.append(query(
                        "\"queryId\":" + id + ",",
                        saved(caps.get(i), "ignore", false),
                        "<!-- wp:query-pagination-previous {\"label\":\"P\"} /-->"
                                + "<!-- wp:query-pagination-next {\"label\":\"N\"} /-->"));
                uri.append(i == 0 ? "" : "&")
                        .append("query-")
                        .append(id)
                        .append("-page=")
                        .append(page);
                get.put("query-" + id + "-page", page);
            }
            String html = custom(uri.toString(), get, markup.toString());
            String[] expected = row.getValue().split(" ");
            String[] queries = html.split("</div>", -1);
            for (int i = 0; i < caps.size(); i++) {
                String got = (queries[i].contains(">P</a>") ? "P" : "-") + (queries[i].contains(">N</a>") ? "N" : "-");
                assertThat(got).as("cap %s on page %s", caps.get(i), page).isEqualTo(expected[i]);
            }
        }
        // a NUL in a label is written as it is, as esc_html leaves it
        String nul = "<!-- wp:query-pagination --><!-- wp:query-pagination-previous {\"label\":\"a\\u0000b\"} /-->"
                + "<!-- wp:query-pagination-next {\"label\":\"c\\u0000d\"} /--><!-- /wp:query-pagination -->"
                + "<!-- wp:query-pagination {\"showLabel\":false} --><!-- wp:query-pagination-next {\"label\":"
                + "\"e\\u0000f\"} /--><!-- /wp:query-pagination -->";
        assertThat(custom("/?query-1-page=2", Map.of("query-1-page", "2"), query(CUSTOM, nul)))
                .isEqualTo(DIV + NAV + "<a href=\"/?query-1-page=1\" class=\"wp-block-query-pagination-previous\">"
                        + "a\u0000b</a><a href=\"/?query-1-page=3\" class=\"wp-block-query-pagination-next\">c\u0000d"
                        + "</a></nav>" + NAV + "<a href=\"/?query-1-page=3\" class=\"wp-block-query-pagination-next\""
                        + " aria-label=\"e\u0000f\"></a></nav></div>");
        // a NUL in an arrow name is no arrow
        String arrow = nul.replace("\"showLabel\":false", "\"paginationArrow\":\"arrow\\u0000\"");
        assertThat(custom("/?query-1-page=2", Map.of("query-1-page", "2"), query(CUSTOM, arrow)))
                .endsWith(NAV + next("/?query-1-page=3").replace("Next Page", "e\u0000f") + "</nav></div>");
        // about 1 MB of label: escaped once, in time linear in its length
        String big = "a<\\u0000\\\"&".repeat(100_000);
        String label = "<!-- wp:query-pagination --><!-- wp:query-pagination-next {\"label\":\"" + big + "\"} /-->"
                + "<!-- /wp:query-pagination -->";
        String html = Bounded.bounded(
                "1 MB label",
                label.length(),
                () -> custom("/?query-1-page=2", Map.of("query-1-page", "2"), query(CUSTOM, label)));
        assertThat(html)
                .isEqualTo(nav("<a href=\"/?query-1-page=3\" class=\"wp-block-query-pagination-next\">"
                        + "a&lt;\u0000&quot;&amp;".repeat(100_000) + "</a>"));
    }

    @Test
    void inheritLinks() {
        // the home's page 2 of 2: the previous link goes to the bare home
        assertThat(inherit("/?paged=2", 2, 2, Set.of("is_home", "is_paged"), query(INHERIT, LINKS)))
                .isEqualTo(nav(previous(home + "/")));
        // beyond the last page: no upper check
        assertThat(inherit("/?paged=9", 0, 9, Set.of("is_404", "is_paged"), query(INHERIT, LINKS)))
                .isEqualTo(nav(previous(home + "/page/8/")));
        // a search's page 2 of 5
        assertThat(inherit("/?s=a&paged=2", 5, 2, Set.of("is_search", "is_paged"), query(INHERIT, LINKS)))
                .isEqualTo(nav(previous(home + "/?s=a") + next(home + "/page/3/?s=a")));
        // an author's page 3 of 5
        assertThat(inherit(
                        "/?author=1&paged=3",
                        5,
                        3,
                        Set.of("is_author", "is_archive", "is_paged"),
                        query(INHERIT, LINKS)))
                .isEqualTo(nav(previous(home + "/page/2/?author=1") + next(home + "/page/4/?author=1")));
        // a single post: no links, even with paged; a page is not a single post
        assertThat(inherit("/?p=4&paged=2", 0, 2, Set.of("is_single", "is_singular"), query(INHERIT, LINKS)))
                .isEqualTo(nav(""));
        assertThat(inherit("/?page_id=18&paged=2", 0, 2, Set.of("is_page", "is_singular"), query(INHERIT, LINKS)))
                .isEqualTo(nav(previous(home + "/?page_id=18")));
        // the cap: pages 1 and -1 give no next link on the home's first page of 2; pages 3 is the main query's 2
        assertThat(inherit(
                        "/",
                        2,
                        0,
                        Set.of("is_home"),
                        query(saved("1", "", true), LINKS)
                                + query(saved("3", "", true), LINKS)
                                + query(saved("-1", "", true), LINKS)))
                .isEqualTo(nav("") + nav(next(home + "/page/2/")) + nav(""));
        // without a main query (a REST render) an inheriting link is never written
        assertThat(CoreRenders.inRequest(scope -> pipeline.doBlocks(query(INHERIT, LINKS), visitor()))
                        .html())
                .isEqualTo(nav(""));
    }

    @Test
    void labelsAndArrows() {
        // a chevron with hidden labels and a hostile label, an arrow, and an arrow name that is no arrow
        String q49 = "<!-- wp:query-pagination {\"paginationArrow\":\"chevron\",\"showLabel\":false} -->"
                + "<!-- wp:query-pagination-previous {\"label\":\"<b>Back</b> \\\"x\\\"\"} /-->"
                + "<!-- wp:query-pagination-next /--><!-- /wp:query-pagination -->"
                + "<!-- wp:query-pagination {\"paginationArrow\":\"arrow\"} --><!-- wp:query-pagination-previous"
                + " {\"label\":\"<b>Back</b>\"} /--><!-- wp:query-pagination-next /--><!-- /wp:query-pagination -->"
                + "<!-- wp:query-pagination {\"paginationArrow\":\"bogus\"} --><!-- wp:query-pagination-next /-->"
                + "<!-- /wp:query-pagination -->";
        assertThat(custom("/?query-1-page=2", Map.of("query-1-page", "2"), query(CUSTOM, q49)))
                .isEqualTo(DIV + NAV + "<a href=\"/?query-1-page=1\" class=\"wp-block-query-pagination-previous\""
                        + " aria-label=\"&lt;b&gt;Back&lt;/b&gt; &quot;x&quot;\"><span class='wp-block-query-pagination"
                        + "-previous-arrow is-arrow-chevron' aria-hidden='true'>«</span></a><a href=\"/?query-1-page=3\""
                        + " class=\"wp-block-query-pagination-next\" aria-label=\"Next Page\"><span class='wp-block-query-"
                        + "pagination-next-arrow is-arrow-chevron' aria-hidden='true'>»</span></a></nav>" + NAV
                        + "<a href=\"/?query-1-page=1\" class=\"wp-block-query-pagination-previous\"><span class='wp-"
                        + "block-query-pagination-previous-arrow is-arrow-arrow' aria-hidden='true'>←</span>&lt;b&gt;"
                        + "Back&lt;/b&gt;</a><a href=\"/?query-1-page=3\" class=\"wp-block-query-pagination-next\">Next"
                        + " Page<span class='wp-block-query-pagination-next-arrow is-arrow-arrow' aria-hidden='true'>→"
                        + "</span></a></nav>" + NAV + next("/?query-1-page=3") + "</nav></div>");
        // inherited, with hidden labels, an arrow and an ampersand
        String q50 = "<!-- wp:query-pagination {\"paginationArrow\":\"arrow\",\"showLabel\":false} -->"
                + "<!-- wp:query-pagination-previous /--><!-- wp:query-pagination-next {\"label\":\"More & more\"} /-->"
                + "<!-- /wp:query-pagination -->";
        assertThat(inherit("/?paged=2", 4, 2, Set.of("is_home", "is_paged"), query(INHERIT, q50)))
                .isEqualTo(DIV + NAV + "<a href=\"" + home + "/\" class=\"wp-block-query-pagination-previous\""
                        + " aria-label=\"Previous Page\"><span class='wp-block-query-pagination-previous-arrow"
                        + " is-arrow-arrow' aria-hidden='true'>←</span></a><a href=\"" + home + "/page/3/\""
                        + " class=\"wp-block-query-pagination-next\" aria-label=\"More &amp; more\"><span"
                        + " class='wp-block-query-pagination-next-arrow is-arrow-arrow' aria-hidden='true'>→</span>"
                        + "</a></nav></div>");
        // "0" and "" are no labels; a label is escaped once, its references kept
        String labels = "<!-- wp:query-pagination --><!-- wp:query-pagination-previous {\"label\":\"0\"} /-->"
                + "<!-- wp:query-pagination-next {\"label\":\"\"} /--><!-- /wp:query-pagination -->"
                + "<!-- wp:query-pagination --><!-- wp:query-pagination-previous {\"label\":\"A \\u0026 B \\u0022q\\u0022"
                + " \\u0027s\\u0027\"} /--><!-- wp:query-pagination-next {\"label\":\"\\u0026amp; \\u0026lt;x\\u0026gt;"
                + " \\u0026#038; \\u0026copy; \\u0026foo; \\u0026#x26;\"} /--><!-- /wp:query-pagination -->";
        assertThat(custom("/?query-1-page=2", Map.of("query-1-page", "2"), query(CUSTOM, labels)))
                .isEqualTo(DIV + NAV + previous("/?query-1-page=1") + next("/?query-1-page=3") + "</nav>" + NAV
                        + "<a href=\"/?query-1-page=1\" class=\"wp-block-query-pagination-previous\">A &amp; B &quot;q"
                        + "&quot; &#039;s&#039;</a><a href=\"/?query-1-page=3\" class=\"wp-block-query-pagination-next\">"
                        + "&amp; &lt;x&gt; &#038; &copy; &amp;foo; &#x26;</a></nav></div>");
        // labels that are no text are dropped; a showLabel of "false" shows the labels and one of 0 hides them
        String casts = "<!-- wp:query-pagination --><!-- wp:query-pagination-previous {\"label\":5} /-->"
                + "<!-- wp:query-pagination-next {\"label\":[\"x\"]} /--><!-- /wp:query-pagination -->"
                + "<!-- wp:query-pagination {\"showLabel\":0,\"paginationArrow\":5} --><!-- wp:query-pagination-previous"
                + " /--><!-- wp:query-pagination-next /--><!-- /wp:query-pagination -->"
                + "<!-- wp:query-pagination {\"showLabel\":\"false\"} --><!-- wp:query-pagination-next /-->"
                + "<!-- /wp:query-pagination -->";
        assertThat(custom("/?query-1-page=2", Map.of("query-1-page", "2"), query(CUSTOM, casts)))
                .isEqualTo(DIV + NAV + previous("/?query-1-page=1") + next("/?query-1-page=3") + "</nav>" + NAV
                        + "<a href=\"/?query-1-page=1\" class=\"wp-block-query-pagination-previous\" aria-label=\""
                        + "Previous Page\"></a><a href=\"/?query-1-page=3\" class=\"wp-block-query-pagination-next\""
                        + " aria-label=\"Next Page\"></a></nav>" + NAV + next("/?query-1-page=3") + "</nav></div>");
        // character references: the inherited links write an & that starts no short named reference as &#038;
        String references = "<!-- wp:query-pagination --><!-- wp:query-pagination-previous {\"label\":\"\\u0026sup2;"
                + " \\u0026frac12; \\u0026there4; \\u0026Alpha; x\\u0026y \\u0026 \\u0026amp; \\u0026#38;"
                + " \\u0026thetasym; \\u0026THETASYM; \\u0026zz9;\"} /--><!-- wp:query-pagination-next {\"label\":"
                + "\"\\u0026sup2; a\\u0026b\"} /--><!-- /wp:query-pagination -->";
        String inherited =
                inherit("/?paged=2&query-1-page=2", 4, 2, Set.of("is_home", "is_paged"), query(INHERIT, references));
        assertThat(inherited)
                .isEqualTo(DIV + NAV + "<a href=\"" + home + "/?query-1-page=2\" class=\"wp-block-query-pagination"
                        + "-previous\">&#038;sup2; &#038;frac12; &#038;there4; &Alpha; x&amp;y &amp; &amp; &#038;"
                        + " &thetasym; &amp;THETASYM; &amp;zz9;</a><a href=\"" + home
                        + "/page/3/?query-1-page=2\""
                        + " class=\"wp-block-query-pagination-next\">&#038;sup2; a&amp;b</a></nav></div>");
        String customRefs = custom(
                "/?paged=2&query-1-page=2", Map.of("paged", "2", "query-1-page", "2"), query(CUSTOM, references));
        assertThat(customRefs)
                .isEqualTo(DIV + NAV + "<a href=\"/?paged=2&#038;query-1-page=1\" class=\"wp-block-query-pagination"
                        + "-previous\">&sup2; &frac12; &there4; &Alpha; x&amp;y &amp; &amp; &#038; &thetasym;"
                        + " &amp;THETASYM; &amp;zz9;</a><a href=\"/?paged=2&#038;query-1-page=3\" class=\"wp-block-query"
                        + "-pagination-next\">&sup2; a&amp;b</a></nav></div>");
    }

    @Test
    void containerEmptyWhenChildrenAre() {
        String onePage = "{\"perPage\":50,\"pages\":0,\"offset\":0,\"postType\":\"post\",\"order\":\"desc\","
                + "\"orderBy\":\"date\",\"author\":\"\",\"search\":\"\",\"exclude\":[],\"sticky\":\"\","
                + "\"inherit\":false}";
        assertThat(custom(
                        "/",
                        Map.of(),
                        query(onePage, "<!-- wp:query-pagination --><!-- /wp:query-pagination -->" + LINKS)))
                .isEqualTo(DIV + "</div>");
        // white space alone is empty; other text is kept as it is
        String spaces = "<!-- wp:query-pagination -->  \n <!-- wp:query-pagination-previous /--> "
                + "<!-- /wp:query-pagination --><!-- wp:query-pagination --> x <!-- /wp:query-pagination -->";
        assertThat(custom("/", Map.of(), query(CUSTOM, spaces))).isEqualTo(DIV + NAV + " x </nav></div>");
        // PHP's empty(): a lone 0 (white space around it too) is empty, 00 is not
        String zeros = "<!-- wp:query-pagination -->0<!-- /wp:query-pagination --><!-- wp:query-pagination --> 0 "
                + "<!-- wp:query-pagination-previous /--><!-- /wp:query-pagination --><!-- wp:query-pagination -->00"
                + "<!-- /wp:query-pagination -->";
        assertThat(custom("/", Map.of(), query(CUSTOM, zeros))).isEqualTo(DIV + NAV + "00</nav></div>");
        // a link colour adds has-link-color before the other classes
        String coloured = "<!-- wp:query-pagination {\"style\":{\"elements\":{\"link\":{\"color\":{\"text\":"
                + "\"#f00\"}}}}} --><!-- wp:query-pagination-next /--><!-- /wp:query-pagination -->";
        assertThat(custom("/", Map.of(), query(CUSTOM, coloured))).startsWith(DIV + "<nav class=\"has-link-color ");
    }

    @Test
    void enhancedDirectives() {
        String enhanced = "<!-- wp:query {\"queryId\":7,\"query\":" + CUSTOM + ",\"enhancedPagination\":true} -->"
                + "<div class=\"wp-block-query\">" + LINKS + "</div><!-- /wp:query -->";
        String directives = " data-wp-on--click=\"core/query::actions.navigate\" data-wp-on--mouseenter=\"core/query::"
                + "actions.prefetch\" data-wp-watch=\"core/query::callbacks.prefetch\"";
        assertThat(custom("/?query-7-page=2", Map.of("query-7-page", "2"), enhanced))
                .isEqualTo("<div data-wp-context=\"{}\" data-wp-interactive=\"core/query\" data-wp-key=\"7\""
                        + " data-wp-router-region=\"query-7\" class=\"wp-block-query is-layout-flow wp-block-query-is-"
                        + "layout-flow\">" + NAV + "<a data-wp-key=\"query-pagination-previous\"" + directives
                        + " href=\"/?query-7-page=1\" class=\"wp-block-query-pagination-previous\">Previous Page</a>"
                        + "<a data-wp-key=\"query-pagination-next\"" + directives + " href=\"/?query-7-page=3\""
                        + " class=\"wp-block-query-pagination-next\">Next Page</a></nav></div>");
        // an inheriting enhanced query
        String inheriting = "<!-- wp:query {\"queryId\":1,\"query\":" + INHERIT + ",\"enhancedPagination\":true} -->"
                + "<div class=\"wp-block-query\">" + LINKS + "</div><!-- /wp:query -->";
        assertThat(inherit("/?paged=2", 2, 2, Set.of("is_home", "is_paged"), inheriting))
                .isEqualTo("<div data-wp-context=\"{}\" data-wp-interactive=\"core/query\" data-wp-key=\"1\""
                        + " data-wp-router-region=\"query-1\" class=\"wp-block-query is-layout-flow wp-block-query-is-"
                        + "layout-flow\">" + NAV + "<a data-wp-key=\"query-pagination-previous\"" + directives
                        + " href=\"" + home + "/\" class=\"wp-block-query-pagination-previous\">Previous Page</a></nav>"
                        + "</div>");
        // an enhancedPagination of 1 is truthy for the links, though the wrapper stays static
        String one = "<!-- wp:query {\"queryId\":1,\"query\":" + CUSTOM + ",\"enhancedPagination\":1} -->"
                + "<div class=\"wp-block-query\"><!-- wp:query-pagination-next /--></div><!-- /wp:query -->";
        assertThat(custom("/?query-1-page=2", Map.of("query-1-page", "2"), one))
                .isEqualTo(DIV + "<a data-wp-key=\"query-pagination-next\"" + directives + " href=\"/?query-1-page=3\""
                        + " class=\"wp-block-query-pagination-next\">Next Page</a></div>");
    }

    @Test
    void pageKeysAndContext() {
        // a queryId of 1.5: PHP holds the request's key as query-1_5-page, so the block reads page 1
        assertThat(custom(
                        "/?query-1.5-page=2", Map.of("query-1_5-page", "2"), query("\"queryId\":1.5,", CUSTOM, LINKS)))
                .isEqualTo(nav(next("/?query-1_5-page=2&#038;query-1.5-page=2")));
        // no queryId: the key query-page
        assertThat(custom("/?query-page=2", Map.of("query-page", "2"), query("", CUSTOM, LINKS)))
                .isEqualTo(nav(previous("/?query-page=1") + next("/?query-page=3")));
        // a link inside a template item has only postId and postType: the key query-page and the default query
        String inItems = query(
                CUSTOM, "<!-- wp:post-template --><!-- wp:query-pagination-next /-->" + "<!-- /wp:post-template -->");
        String html = custom("/", Map.of(), inItems);
        int links = 0;
        for (int at = html.indexOf(next("/?query-page=2"));
                at >= 0;
                at = html.indexOf(next("/?query-page=2"), at + 1)) {
            links++;
        }
        assertThat(links).isEqualTo(3);
        // outside any Query: the default query of ten a page, its key query-page
        assertThat(custom(
                        "/?query-page=2",
                        Map.of("query-page", "2"),
                        "<!-- wp:query-pagination-next /--><!-- wp:query-pagination-previous /-->" + LINKS))
                .isEqualTo(previous("/?query-page=1") + NAV + previous("/?query-page=1") + "</nav>");
    }

    // ---- helpers

    /** {@code markup} for a visitor on the home's first page, requested at {@code uri} with {@code get}. */
    private String custom(String uri, Map<String, ?> get, String markup) {
        return render(main(uri, get, 2, 0, Set.of("is_home", "is_front_page")), uri, markup);
    }

    /** {@code markup} for a visitor on a listing of {@code maxPages} pages at page {@code paged}. */
    private String inherit(String uri, int maxPages, int paged, Set<String> conditionals, String markup) {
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

    private MainQuery main(String uri, Map<String, ?> get, int maxPages, int paged, Set<String> conditionals) {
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
    static RenderContext context(Optional<RenderPost> post) {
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
}
