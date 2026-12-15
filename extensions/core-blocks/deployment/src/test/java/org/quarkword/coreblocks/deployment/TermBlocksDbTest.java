package org.quarkword.coreblocks.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.arc.Arc;
import io.quarkus.hibernate.orm.PersistenceUnit;
import io.quarkus.security.identity.CurrentIdentityAssociation;
import io.quarkus.security.runtime.QuarkusPrincipal;
import io.quarkus.security.runtime.QuarkusSecurityIdentity;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import java.util.ArrayList;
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
import org.quarkword.blocksrender.BlockRenders;
import org.quarkword.blocksrender.MainQuery;
import org.quarkword.blocksrender.Queried;
import org.quarkword.blocksrender.runtime.Pipeline;
import org.quarkword.core.PostId;
import org.quarkword.core.RenderContext;
import org.quarkword.core.RenderPost;
import org.quarkword.core.SiteId;
import org.quarkword.core.TermId;
import org.quarkword.core.UserId;
import org.quarkword.lib.wpblocks.WpBlocks;
import org.quarkword.posts.LinkBuilder;
import org.quarkword.posts.PostSnapshot;
import org.quarkword.security.QuarkWordPrincipal;
import org.quarkword.taxonomy.TermSnapshot;

/**
 * The term blocks (term-template under the static terms-query, term-name, term-count and term-description) on both
 * databases, on the list blocks' site, with what WordPress 7.1.3 writes for the same blocks, values and requests. The
 * main queries are set as the front end sets them; the render parity family checks the front end's own.
 */
class TermBlocksDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = CoreBlocksApp.with(
            TermBlocksDbTest.class,
            CoreRenders.class,
            TestMainQueries.class,
            PostFixtures.class,
            PostFixtures.Provisioner.class,
            Jdbc.class,
            Bounded.class);

    static final String OPEN =
            "<div class=\"wp-block-terms-query is-layout-flow wp-block-terms-query-is-layout-flow\">";

    static final String UL =
            "<ul class=\"wp-block-term-template is-layout-flow wp-block-term-template-is-layout-flow\">";

    static final String NAME_ONLY = "<!-- wp:term-template --><!-- wp:term-name /--><!-- /wp:term-template -->";

    static final String NAME_COUNT =
            "<!-- wp:term-template --><!-- wp:term-name /--><!-- wp:term-count /--><!-- /wp:term-template -->";

    /** The block's saved defaults, each a JSON text. */
    static final Map<String, String> DEFAULTS = defaults();

    private static final ObjectMapper JSON = new ObjectMapper();

    @Inject
    PostFixtures fixtures;

    @Inject
    TestMainQueries queries;

    @Inject
    BlockRenders renders;

    @Inject
    Pipeline pipeline;

    @Inject
    LinkBuilder links;

    @Inject
    @DataSource("quarkword")
    AgroalDataSource dataSource;

    @Inject
    @PersistenceUnit("quarkword")
    SessionFactory sessions;

    PostFixtures.ListSite site;

    /** Term ids by key: the list site's, {@code unc} (Uncategorized) and {@code aside} (the aside format). */
    Map<String, Long> ids;

    String home;

    @BeforeEach
    void site() throws Exception {
        site = fixtures.listSite();
        ids = new LinkedHashMap<>();
        site.terms().forEach((key, term) -> ids.put(key, term.id().value()));
        ids.put("unc", termId("category", "uncategorized"));
        ids.put("aside", termId("post_format", "post-format-aside"));
        home = CoreRenders.inRequest(scope -> links.home()).html();
    }

    @AfterEach
    void cleanUp() throws Exception {
        fixtures.cleanUp();
    }

    @Test
    void defaultTermsQuery() {
        // top level only, empty terms hidden, stored counts (published posts only)
        assertThat(render(home(), tq(Map.of(), NAME_COUNT)))
                .isEqualTo(x(OPEN + UL
                        + "<li class=\"wp-block-term term-{news} category taxonomy-category\"><p class=\"wp-block-term-name\">News</p><div class=\"wp-block-term-count\">(1)</div></li>"
                        + "<li class=\"wp-block-term term-{unc} category taxonomy-category\"><p class=\"wp-block-term-name\">Uncategorized</p><div class=\"wp-block-term-count\">(8)</div></li>"
                        + "<li class=\"wp-block-term term-{zeta} category taxonomy-category\"><p class=\"wp-block-term-name\">Zeta</p><div class=\"wp-block-term-count\">(1)</div></li>"
                        + "</ul></div>"));
        // the terms-query's own defaults, and a termQuery its schema refuses, are the same query
        for (String saved : List.of("", " {\"termQuery\":\"x\"}", " {\"termQuery\":5}", " {\"termQuery\":true}")) {
            assertThat(keys(render(
                            home(),
                            "<!-- wp:terms-query" + saved + " --><div class=\"wp-block-terms-query\">" + NAME_ONLY
                                    + "</div><!-- /wp:terms-query -->")))
                    .as(saved)
                    .containsExactly("news", "unc", "zeta");
        }
        // an empty termQuery writes nothing
        for (String saved : List.of("[]", "{}")) {
            assertThat(render(
                            home(),
                            "<!-- wp:terms-query {\"termQuery\":" + saved + "} --><div class=\"wp-block-terms-query\">"
                                    + NAME_ONLY + "</div><!-- /wp:terms-query -->"))
                    .as(saved)
                    .isEqualTo(OPEN + "</div>");
        }
    }

    @Test
    void nestedDescAndInclude() {
        // all terms, nested ones too, newest name first
        assertThat(render(
                        home(),
                        tq(Map.of("showNested", "true", "hideEmpty", "false", "order", "\"desc\""), NAME_COUNT)))
                .isEqualTo(x(OPEN + UL
                        + "<li class=\"wp-block-term term-{zeta} category taxonomy-category\"><p class=\"wp-block-term-name\">Zeta</p><div class=\"wp-block-term-count\">(1)</div></li>"
                        + "<li class=\"wp-block-term term-{unc} category taxonomy-category\"><p class=\"wp-block-term-name\">Uncategorized</p><div class=\"wp-block-term-count\">(8)</div></li>"
                        + "<li class=\"wp-block-term term-{news} category taxonomy-category\"><p class=\"wp-block-term-name\">News</p><div class=\"wp-block-term-count\">(1)</div></li>"
                        + "<li class=\"wp-block-term term-{europe} category taxonomy-category\"><p class=\"wp-block-term-name\">Europe</p><div class=\"wp-block-term-count\">(1)</div></li>"
                        + "<li class=\"wp-block-term term-{empty} category taxonomy-category\"><p class=\"wp-block-term-name\">Empty Cat</p><div class=\"wp-block-term-count\">(0)</div></li>"
                        + "</ul></div>"));
        // include: its order, ascending, whatever the order and orderBy; "x" is 0 and matches nothing
        assertThat(keys(render(
                        home(),
                        tq(Map.of(
                                "order", "\"desc\"",
                                "orderBy", "\"count\"",
                                "include", x("[\"{europe}\",\"{news}\",\"x\",\"{europe}\"]"))))))
                .containsExactly("europe", "news");
        Map<String, List<String>> include = new LinkedHashMap<>();
        include.put("[]", List.of("news", "unc", "zeta"));
        include.put("[\"x\"]", List.of());
        include.put("[\"0\"]", List.of());
        include.put("[0]", List.of());
        include.put("[-{europe}]", List.of("europe"));
        include.put("[\"-{europe}\"]", List.of("europe"));
        include.put("[{europe}.7]", List.of("europe"));
        include.put("[\"{europe}.7\"]", List.of("europe"));
        include.put("[\" {europe}\"]", List.of("europe"));
        include.put("[\"{europe}abc\"]", List.of("europe"));
        include.put("[false]", List.of());
        include.put("[null]", List.of());
        include.put("[null,{europe}]", List.of("europe"));
        include.put("[[]]", List.of());
        include.put("{\"a\":{europe},\"b\":{news}}", List.of("europe", "news"));
        include.put("null", List.of("news", "unc", "zeta"));
        include.put("\"\"", List.of("news", "unc", "zeta"));
        include.put("\"0\"", List.of("news", "unc", "zeta"));
        include.put("0", List.of("news", "unc", "zeta"));
        include.put("false", List.of("news", "unc", "zeta"));
        include.put("[{cars}]", List.of());
        include.put("[{empty}]", List.of());
        include.put("[{news},{news},{news}]", List.of("news"));
        include.put("[9223372036854775807]", List.of());
        include.put("[\"9223372036854775808\"]", List.of());
        include.put("[\"-9223372036854775808\",{europe}]", List.of("europe"));
        include.put("[1e400]", List.of());
        include.put("[-0]", List.of());
        include.put("[{news}.9]", List.of("news"));
        include.put("[{zeta},{europe},{news},{unc}]", List.of("zeta", "europe", "news", "unc"));
        include.forEach((value, expected) -> assertThat(keys(render(home(), tq(Map.of("include", x(value))))))
                .as(value)
                .containsExactlyElementsOf(expected));
        // the number still applies; empty terms stay hidden unless hideEmpty is off; other taxonomies' ids match
        // nothing
        assertThat(keys(render(home(), tq(Map.of("include", x("[{zeta},{europe},{news}]"), "perPage", "1")))))
                .containsExactly("zeta");
        assertThat(keys(render(
                        home(),
                        tq(Map.of(
                                "include", x("[{empty},{europe}]"),
                                "hideEmpty", "false",
                                "order", "\"desc\"",
                                "orderBy", "\"count\"",
                                "showNested", "true")))))
                .containsExactly("empty", "europe");
        assertThat(keys(render(home(), tq(Map.of("include", x("[{empty},{europe}]"))))))
                .containsExactly("europe");
        assertThat(keys(render(home(), tq(Map.of("include", x("[{cars},{news}]"), "taxonomy", "\"post_tag\"")))))
                .containsExactly("cars");
        assertThat(keys(render(home(), tq(Map.of("include", x("[{europe}]"), "inherit", "true")))))
                .containsExactly("europe");
        // two taxonomies with include: each item links to its own taxonomy
        assertThat(
                        render(
                                home(),
                                tq(
                                        Map.of(
                                                "taxonomy",
                                                "[\"post_tag\",\"category\"]",
                                                "include",
                                                x("[{cars},{news},{europe}]")),
                                        "<!-- wp:term-template --><!-- wp:term-name {\"isLink\":true} /--><!-- /wp:term-template -->")))
                .isEqualTo(x(OPEN + UL
                        + "<li class=\"wp-block-term term-{cars} post_tag taxonomy-post_tag\"><p class=\"wp-block-term-name\"><a href=\"{home}/?tag=cars\">Cars</a></p></li>"
                        + "<li class=\"wp-block-term term-{news} category taxonomy-category\"><p class=\"wp-block-term-name\"><a href=\"{home}/?cat={news}\">News</a></p></li>"
                        + "<li class=\"wp-block-term term-{europe} category taxonomy-category\"><p class=\"wp-block-term-name\"><a href=\"{home}/?cat={europe}\">Europe</a></p></li>"
                        + "</ul></div>"));
    }

    @Test
    void inheritOnArchives() {
        Map<String, String> inherit = Map.of("inherit", "true");
        // a category archive: its direct children, or with showNested all its descendants
        assertThat(keys(render(category("news"), tq(inherit)))).containsExactly("europe");
        assertThat(keys(render(category("news"), tq(Map.of("inherit", "true", "showNested", "true")))))
                .containsExactly("europe");
        // a tag archive lists every tag; a format archive every format
        assertThat(keys(render(tag("cars"), tq(inherit)))).containsExactly("cars", "food", "paint");
        assertThat(keys(render(tag("cars"), tq(Map.of("inherit", "true", "perPage", "1")))))
                .containsExactly("cars");
        assertThat(keys(render(format(), tq(inherit)))).containsExactly("aside");
        // the home falls back to the block's own taxonomy
        assertThat(keys(render(home(), tq(Map.of("inherit", "true", "taxonomy", "\"post_tag\"")))))
                .containsExactly("cars", "food", "paint");
        // inherit as PHP reads it; include, perPage and taxonomy do not change an inherited query
        Map<String, List<String>> news = new LinkedHashMap<>();
        news.put("true", List.of("europe"));
        news.put("1", List.of("europe"));
        news.put("\"false\"", List.of("europe"));
        news.put("\"x\"", List.of("europe"));
        news.put("\"0\"", List.of("news", "unc", "zeta"));
        news.put("[]", List.of("news", "unc", "zeta"));
        news.put("null", List.of("news", "unc", "zeta"));
        news.forEach((value, expected) -> assertThat(keys(render(category("news"), tq(Map.of("inherit", value)))))
                .as(value)
                .containsExactlyElementsOf(expected));
        for (Map<String, String> more : List.of(
                Map.of("inherit", "true", "showNested", "true", "hideEmpty", "false"),
                Map.of("inherit", "true", "include", x("[{zeta},{unc}]")),
                Map.of("inherit", "true", "perPage", "1", "hideEmpty", "false"),
                Map.of("inherit", "true", "taxonomy", "\"post_tag\""))) {
            assertThat(keys(render(category("news"), tq(more)))).as("%s", more).containsExactly("europe");
        }
        // a term without children lists nothing
        assertThat(render(category("europe"), tq(inherit))).isEqualTo(OPEN + "</div>");
        assertThat(render(category("empty"), tq(inherit))).isEqualTo(OPEN + "</div>");
        assertThat(render(main(Set.of("is_archive", "is_category"), term("unc", "category"), "kilo"), tq(inherit)))
                .isEqualTo(OPEN + "</div>");
        // off a term archive (an author, a search, a post, a date) and without a main query: the block's taxonomy
        for (MainQuery off : List.of(
                main(
                        Set.of("is_archive", "is_author"),
                        new Queried.Author(site.alice().id()),
                        "kilo"),
                main(Set.of("is_search"), null, "alpha"),
                main(Set.of("is_single", "is_singular"), new Queried.Post(site.post("alpha")), "alpha"),
                main(Set.of("is_archive", "is_date", "is_year"), null, "kilo"))) {
            assertThat(keys(render(off, tq(inherit)))).containsExactly("news", "unc", "zeta");
            assertThat(keys(render(off, tq(Map.of("inherit", "true", "showNested", "true")))))
                    .containsExactly("europe", "news", "unc", "zeta");
            assertThat(keys(render(off, tq(Map.of("inherit", "true", "include", x("[{zeta},{unc}]"))))))
                    .containsExactly("zeta", "unc");
            assertThat(keys(render(off, tq(Map.of("inherit", "true", "perPage", "1", "hideEmpty", "false")))))
                    .containsExactly("empty");
        }
        assertThat(keys(rest(tq(inherit)))).containsExactly("news", "unc", "zeta");
    }

    @Test
    void hierarchyKeepsEmptyParentsOfUsedTerms() throws Exception {
        TermSnapshot kid = fixtures.category("Kid", ids.get("empty"));
        TermSnapshot grandkid = fixtures.category("Grandkid", kid.id().value());
        TermSnapshot lonely = fixtures.category("Lonely", ids.get("europe"));
        ids.put("kid", kid.id().value());
        ids.put("grandkid", grandkid.id().value());
        ids.put("lonely", lonely.id().value());
        fixtures.terms(site.post("kilo"), "category", kid.id(), TermId.of(ids.get("unc")));
        fixtures.terms(site.post("classic"), "category", TermId.of(ids.get("unc")), grandkid.id());
        // Empty Cat stays: a descendant has posts
        assertThat(keys(render(home(), tq(Map.of())))).containsExactly("empty", "news", "unc", "zeta");
        assertThat(keys(render(home(), tq(Map.of("showNested", "true")))))
                .containsExactly("empty", "europe", "grandkid", "kid", "news", "unc", "zeta");
        assertThat(keys(render(home(), tq(Map.of("showNested", "true", "hideEmpty", "false")))))
                .containsExactly("empty", "europe", "grandkid", "kid", "lonely", "news", "unc", "zeta");
        assertThat(keys(render(home(), tq(Map.of("perPage", "1"))))).containsExactly("empty");
        assertThat(keys(render(home(), tq(Map.of("perPage", "2", "showNested", "true")))))
                .containsExactly("empty", "europe");
        assertThat(keys(render(home(), tq(Map.of("order", "\"desc\"", "showNested", "true")))))
                .containsExactly("zeta", "unc", "news", "kid", "grandkid", "europe", "empty");
        // inherited on the empty parent: its children, or all its descendants
        assertThat(keys(render(category("empty"), tq(Map.of("inherit", "true")))))
                .containsExactly("kid");
        assertThat(keys(render(category("empty"), tq(Map.of("inherit", "true", "showNested", "true")))))
                .containsExactly("kid", "grandkid");
        assertThat(keys(render(
                        category("empty"), tq(Map.of("inherit", "true", "showNested", "true", "hideEmpty", "false")))))
                .containsExactly("kid", "grandkid");
    }

    @Test
    void storedParentLoopsEnd() throws Exception {
        // two categories each other's parent, as an import can store them: WordPress runs out of memory walking them;
        // the walk ends at the first term seen again (the taxonomy module's D28), and each term is listed once
        TermSnapshot a = fixtures.category("Loop A", 0);
        TermSnapshot b = fixtures.category("Loop B", a.id().value());
        ids.put("loopa", a.id().value());
        ids.put("loopb", b.id().value());
        fixtures.terms(site.post("kilo"), "category", a.id());
        Jdbc.update(dataSource, "update qw_term set parent_id = ? where id = ?", b.id().value(), a.id().value());
        try {
            assertThat(keys(render(home(), tq(Map.of("showNested", "true")))))
                    .containsExactly("europe", "loopa", "loopb", "news", "unc", "zeta");
            assertThat(keys(render(home(), tq(Map.of("showNested", "true", "hideEmpty", "false")))))
                    .containsExactly("empty", "europe", "loopa", "loopb", "news", "unc", "zeta");
            assertThat(keys(render(home(), tq(Map.of())))).containsExactly("news", "unc", "zeta");
            assertThat(keys(render(home(), tq(Map.of("include", x("[{loopb},{loopa}]"))))))
                    .containsExactly("loopb", "loopa");
            // the loop term's own archive: its child, or its descendants, each once
            assertThat(keys(render(category("loopa"), tq(Map.of("inherit", "true")))))
                    .containsExactly("loopb");
            assertThat(keys(render(category("loopa"), tq(Map.of("inherit", "true", "showNested", "true")))))
                    .containsExactly("loopb");
        } finally {
            // the clean-up deletes the terms through the API, which needs a chain without the loop
            Jdbc.update(dataSource, "update qw_term set parent_id = null where id = ?", a.id().value());
        }
    }

    @Test
    void sanitisingAndLimits() {
        // perPage as PHP's absint reads it; 0 and every "all" are capped (D51), here above the site's five
        Map<String, Integer> perPage = new LinkedHashMap<>();
        for (String all : List.of(
                "0",
                "\"1e1\"",
                "-0",
                "9223372036854775807",
                "9223372036854775808",
                "1e400",
                "-1e400",
                "false",
                "null",
                "[]",
                "\"x\"",
                "\"\"",
                "\"0x1A\"",
                "\"9223372036854775808\"",
                "1e15",
                "2147483648",
                "\"\\u00002\"",
                "99999999999")) {
            perPage.put(all, 5);
        }
        perPage.put("-1", 1);
        perPage.put("-3", 3);
        perPage.put("1", 1);
        perPage.put("2", 2);
        perPage.put("\"2\"", 2);
        perPage.put("\"3.7\"", 3);
        perPage.put("\" 2\"", 2);
        perPage.put("\"2abc\"", 2);
        perPage.put("true", 1);
        perPage.put("[2]", 1);
        perPage.put("{\"a\":1}", 1);
        perPage.put("2.9", 2);
        perPage.put("\"-2\"", 2);
        perPage.put("-2.5", 2);
        perPage.put("\" 2 \"", 2);
        perPage.put("\"2\\u0000\"", 2);
        List<String> five = List.of("empty", "europe", "news", "unc", "zeta");
        perPage.forEach((value, count) -> assertThat(
                        keys(render(home(), tq(Map.of("perPage", value, "hideEmpty", "false", "showNested", "true")))))
                .as(value)
                .containsExactlyElementsOf(five.subList(0, count)));
        // order: ascending only for asc in any letter case
        Map<String, List<String>> order = new LinkedHashMap<>();
        List<String> up = List.of("cars", "food", "paint");
        List<String> down = List.of("paint", "food", "cars");
        for (String asc : List.of("\"asc\"", "\"ASC\"", "\"Asc\"")) {
            order.put(asc, up);
        }
        for (String desc : List.of(
                "\"desc\"",
                "\"bogus\"",
                "\"\"",
                "\" asc\"",
                "5",
                "true",
                "false",
                "null",
                "\"asc\\u0000\"",
                "\"0\"",
                "[]",
                "[\"asc\"]",
                "{\"a\":\"asc\"}",
                "\"a\u017fc\"")) {
            order.put(desc, down);
        }
        order.forEach((value, expected) -> assertThat(
                        keys(render(home(), tq(Map.of("order", value, "taxonomy", "\"post_tag\"")))))
                .as(value)
                .containsExactlyElementsOf(expected));
        // orderBy as a term query reads it (descending here): an unknown name is the name, empty the id
        Map<String, List<String>> orderBy = new LinkedHashMap<>();
        for (String name : List.of(
                "\"name\"",
                "\"slug\"",
                "\"include\"",
                "\"slug__in\"",
                "\"NAME\"",
                "\"name; DROP TABLE x\"",
                "5",
                "true",
                "\"rand\"",
                "\"meta_value\"",
                "\"count \"")) {
            orderBy.put(name, List.of("paint", "food", "cars"));
        }
        for (String id : List.of("\"term_id\"", "\"id\"", "\"ID\"", "\"\"", "null", "false", "\"term_order\"")) {
            orderBy.put(id, List.of("food", "paint", "cars"));
        }
        orderBy.put("\"count\"", List.of("cars", "paint", "food"));
        orderBy.put("\"Count\"", List.of("cars", "paint", "food"));
        orderBy.forEach((value, expected) -> assertThat(keys(
                        render(home(), tq(Map.of("orderBy", value, "order", "\"desc\"", "taxonomy", "\"post_tag\"")))))
                .as(value)
                .containsExactlyElementsOf(expected));
        // hideEmpty and showNested as PHP's truthiness reads them
        for (String truthy : List.of("true", "1", "\"false\"", "[\"x\"]", "\"x\"", "\"0.0\"")) {
            assertThat(keys(render(home(), tq(Map.of("hideEmpty", truthy)))))
                    .as(truthy)
                    .containsExactly("news", "unc", "zeta");
            assertThat(keys(render(home(), tq(Map.of("showNested", truthy, "hideEmpty", "false")))))
                    .as(truthy)
                    .containsExactly("empty", "europe", "news", "unc", "zeta");
        }
        for (String falsy : List.of("false", "0", "\"0\"", "\"\"", "null", "[]", "0.0", "{}")) {
            assertThat(keys(render(home(), tq(Map.of("hideEmpty", falsy)))))
                    .as(falsy)
                    .containsExactly("empty", "news", "unc", "zeta");
            assertThat(keys(render(home(), tq(Map.of("showNested", falsy, "hideEmpty", "false")))))
                    .as(falsy)
                    .containsExactly("empty", "news", "unc", "zeta");
        }
        // an orderBy injection, a bogus order and a perPage of 0 on the tags
        assertThat(keys(render(
                        home(),
                        tq(Map.of(
                                "perPage", "0",
                                "taxonomy", "\"post_tag\"",
                                "order", "\"bogus\"",
                                "orderBy", "\"name; DROP TABLE x\"")))))
                .containsExactly("paint", "food", "cars");
        // the post formats are listed, by their labels
        assertThat(render(home(), tq(Map.of("taxonomy", "\"post_format\""), NAME_COUNT)))
                .isEqualTo(x(OPEN + UL
                        + "<li class=\"wp-block-term term-{aside} post_format taxonomy-post_format\"><p class=\"wp-block-term-name\">Aside</p><div class=\"wp-block-term-count\">(1)</div></li>"
                        + "</ul></div>"));
    }

    @Test
    void missingKeysPassNull() {
        // php: a termQuery without perPage, orderBy or hideEmpty (WordPress warns for each, its output well-formed):
        // the top-level terms, empty ones included, by id, descending without an order; the page size capped (D51)
        assertThat(render(
                        home(),
                        "<!-- wp:terms-query {\"termQuery\":{\"taxonomy\":\"category\"}} -->"
                                + "<div class=\"wp-block-terms-query\">" + NAME_ONLY
                                + "</div><!-- /wp:terms-query -->"))
                .isEqualTo(x(OPEN + UL
                        + "<li class=\"wp-block-term term-{zeta} category taxonomy-category\"><p class=\"wp-block-term-name\">Zeta</p></li>"
                        + "<li class=\"wp-block-term term-{empty} category taxonomy-category\"><p class=\"wp-block-term-name\">Empty Cat</p></li>"
                        + "<li class=\"wp-block-term term-{news} category taxonomy-category\"><p class=\"wp-block-term-name\">News</p></li>"
                        + "<li class=\"wp-block-term term-{unc} category taxonomy-category\"><p class=\"wp-block-term-name\">Uncategorized</p></li>"
                        + "</ul></div>"));
        // php: with only the taxonomy and an ascending order, by id
        assertThat(keys(render(
                        home(),
                        "<!-- wp:terms-query {\"termQuery\":{\"taxonomy\":\"post_tag\",\"order\":\"asc\"}} -->"
                                + "<div class=\"wp-block-terms-query\">" + NAME_ONLY
                                + "</div><!-- /wp:terms-query -->")))
                .containsExactly("cars", "paint", "food");
    }

    @Test
    void wrongTypesCountAsAbsent() {
        // WordPress stops the page with a TypeError for each (D53): an include that is not a list counts as none
        for (String include : List.of("\"2\"", "2", "true", "\"x\"", "1.5")) {
            assertThat(keys(render(home(), tq(Map.of("include", include)))))
                    .as(include)
                    .containsExactly("news", "unc", "zeta");
        }
        // an orderBy that is a list or an object counts as none, so the terms come by id
        for (String orderBy : List.of("[]", "[\"count\"]", "{\"a\":\"count\"}")) {
            assertThat(keys(render(home(), tq(Map.of("orderBy", orderBy, "taxonomy", "\"post_tag\"")))))
                    .as(orderBy)
                    .containsExactly("cars", "paint", "food");
        }
    }

    @Test
    void noContextOrUnknownTaxonomy() {
        // a term template outside a terms query writes nothing
        assertThat(render(home(), NAME_ONLY)).isEmpty();
        assertThat(render(home(), tq(Map.of("taxonomy", "\"nope\"")))).isEqualTo(OPEN + "</div>");
        // taxonomy values as WordPress reads them
        Map<String, List<String>> taxonomy = new LinkedHashMap<>();
        List<String> none = List.of();
        for (String nothing : List.of(
                "\"\"",
                "\"nav_menu\"",
                "\"wp_theme\"",
                "\"wp_template_part_area\"",
                "\"wp_pattern_category\"",
                "\" category\"",
                "5",
                "true",
                "false",
                "0",
                "\"0\"",
                "0.0",
                "[\"nope\"]",
                "[5]",
                "[\"\"]",
                "[null]")) {
            taxonomy.put(nothing, none);
        }
        // a name that matches only in another letter case or with a trailing blank or NUL names none (D62)
        for (String unmatched : List.of("\"CATEGORY\"", "\"Category\"", "\"category \"", "\"category\\u0000\"")) {
            taxonomy.put(unmatched, none);
        }
        taxonomy.put("[\"category\",\"nope\"]", List.of("europe", "news", "unc", "zeta"));
        taxonomy.put("[\"category\",\"category\"]", List.of("europe", "news", "unc", "zeta"));
        taxonomy.put("[\"post_tag\"]", List.of("cars", "food", "paint"));
        taxonomy.put("{\"a\":\"post_tag\"}", List.of("cars", "food", "paint"));
        taxonomy.put(
                "{\"a\":\"category\",\"b\":\"post_tag\"}",
                List.of("cars", "europe", "food", "news", "paint", "unc", "zeta"));
        taxonomy.forEach((value, expected) -> assertThat(keys(render(home(), tq(Map.of("taxonomy", value)))))
                .as(value)
                .containsExactlyElementsOf(expected));
        // every taxonomy, flat, for none
        for (String every : List.of("null", "[]")) {
            assertThat(keys(render(home(), tq(Map.of("taxonomy", every, "hideEmpty", "false")))))
                    .as(every)
                    .containsExactly("cars", "empty", "europe", "food", "news", "paint", "aside", "unc", "zeta");
        }
        assertThat(keys(render(home(), tq(Map.of("taxonomy", "[\"category\",\"post_tag\"]", "hideEmpty", "false")))))
                .containsExactly("cars", "empty", "europe", "food", "news", "paint", "unc", "zeta");
    }

    @Test
    void termName() {
        // levels: p for the integer 0, h1 to h6, else the default p (D59), where WordPress writes h0, h7, h-1, h100,
        // h10, h9223372036854775807
        String levels = "";
        for (String level : List.of(
                "0",
                "\"0\"",
                "1",
                "2",
                "\"3\"",
                "6",
                "7",
                "-1",
                "\"3x\"",
                "2.5",
                "\"2.5\"",
                "true",
                "false",
                "null",
                "[]",
                "{}",
                "\"\"",
                "100",
                "\"1e1\"",
                "\"-0\"",
                "\" 4\"",
                "4.0",
                "1e400",
                "\"h2\"",
                "9223372036854775807",
                "\"\\u00002\"")) {
            levels += "[" + level + "]<!-- wp:term-name {\"level\":" + level + "} /-->";
        }
        assertThat(render(home(), one(levels, "news")))
                .isEqualTo(x(OPEN + UL + "<li class=\"wp-block-term term-{news} category taxonomy-category\">"
                        + "[0]<p class=\"wp-block-term-name\">News</p>[\"0\"]<p class=\"wp-block-term-name\">News</p>"
                        + "[1]<h1 class=\"wp-block-term-name\">News</h1>[2]<h2 class=\"wp-block-term-name\">News</h2>"
                        + "[\"3\"]<h3 class=\"wp-block-term-name\">News</h3>[6]<h6 class=\"wp-block-term-name\">News</h6>"
                        + "[7]<p class=\"wp-block-term-name\">News</p>[-1]<p class=\"wp-block-term-name\">News</p>"
                        + "[\"3x\"]<p class=\"wp-block-term-name\">News</p>[2.5]<h2 class=\"wp-block-term-name\">News</h2>"
                        + "[\"2.5\"]<h2 class=\"wp-block-term-name\">News</h2>[true]<p class=\"wp-block-term-name\">News</p>"
                        + "[false]<p class=\"wp-block-term-name\">News</p>[null]<p class=\"wp-block-term-name\">News</p>"
                        + "[[]]<p class=\"wp-block-term-name\">News</p>[{}]<p class=\"wp-block-term-name\">News</p>"
                        + "[\"\"]<p class=\"wp-block-term-name\">News</p>[100]<p class=\"wp-block-term-name\">News</p>"
                        + "[\"1e1\"]<p class=\"wp-block-term-name\">News</p>[\"-0\"]<p class=\"wp-block-term-name\">News</p>"
                        + "[\" 4\"]<h4 class=\"wp-block-term-name\">News</h4>[4.0]<h4 class=\"wp-block-term-name\">News</h4>"
                        + "[1e400]<p class=\"wp-block-term-name\">News</p>[\"h2\"]<p class=\"wp-block-term-name\">News</p>"
                        + "[9223372036854775807]<p class=\"wp-block-term-name\">News</p>"
                        + "[\"\\u00002\"]<p class=\"wp-block-term-name\">News</p></li></ul></div>"));
        // the legacy textAlign whenever it is set
        String aligns = "";
        for (String align : List.of(
                "\"right\"",
                "\"\"",
                "\"0\"",
                "0",
                "\"x\\\" onclick=\\\"y\"",
                "\"center\"",
                "true",
                "5",
                "null",
                "\"a b\"")) {
            aligns += "[" + align + "]<!-- wp:term-name {\"textAlign\":" + align + "} /-->";
        }
        assertThat(render(home(), one(aligns, "news")))
                .isEqualTo(x(OPEN + UL + "<li class=\"wp-block-term term-{news} category taxonomy-category\">"
                        + "[\"right\"]<p class=\"has-text-align-right wp-block-term-name\">News</p>"
                        + "[\"\"]<p class=\"has-text-align- wp-block-term-name\">News</p>"
                        + "[\"0\"]<p class=\"has-text-align-0 wp-block-term-name\">News</p>"
                        + "[0]<p class=\"has-text-align-0 wp-block-term-name\">News</p>"
                        + "[\"x\\\" onclick=\\\"y\"]<p class=\"has-text-align-x&quot; onclick=&quot;y wp-block-term-name\">News</p>"
                        + "[\"center\"]<p class=\"has-text-align-center wp-block-term-name\">News</p>"
                        + "[true]<p class=\"has-text-align-1 wp-block-term-name\">News</p>"
                        + "[5]<p class=\"has-text-align-5 wp-block-term-name\">News</p>"
                        + "[null]<p class=\"wp-block-term-name\">News</p>"
                        + "[\"a b\"]<p class=\"has-text-align-a b wp-block-term-name\">News</p></li></ul></div>"));
        // isLink as PHP reads it; links for a category, a child category, a tag, a format and the default category
        String linked = "";
        for (String isLink :
                List.of("true", "false", "\"0\"", "\"false\"", "1", "0", "[]", "{}", "\"\"", "\"x\"", "null")) {
            linked += "[" + isLink + "]<!-- wp:term-name {\"isLink\":" + isLink + "} /-->";
        }
        String link = "<!-- wp:term-name {\"isLink\":true} /-->";
        assertThat(render(
                        home(),
                        one(linked, "news") + "[europe]" + one(link, "europe") + "[cars]"
                                + one(link, "cars", Map.of("taxonomy", "\"post_tag\"")) + "[aside]"
                                + one(
                                        link + "<!-- wp:term-count /--><!-- wp:term-description /-->",
                                        "aside",
                                        Map.of("taxonomy", "\"post_format\""))
                                + "[unc]" + one(link, "unc")))
                .isEqualTo(
                        x(
                                OPEN + UL + "<li class=\"wp-block-term term-{news} category taxonomy-category\">"
                                        + "[true]<p class=\"wp-block-term-name\"><a href=\"{home}/?cat={news}\">News</a></p>"
                                        + "[false]<p class=\"wp-block-term-name\">News</p>"
                                        + "[\"0\"]<p class=\"wp-block-term-name\">News</p>"
                                        + "[\"false\"]<p class=\"wp-block-term-name\"><a href=\"{home}/?cat={news}\">News</a></p>"
                                        + "[1]<p class=\"wp-block-term-name\"><a href=\"{home}/?cat={news}\">News</a></p>"
                                        + "[0]<p class=\"wp-block-term-name\">News</p>[[]]<p class=\"wp-block-term-name\">News</p>"
                                        + "[{}]<p class=\"wp-block-term-name\">News</p>[\"\"]<p class=\"wp-block-term-name\">News</p>"
                                        + "[\"x\"]<p class=\"wp-block-term-name\">News</p>[null]<p class=\"wp-block-term-name\">News</p>"
                                        + "</li></ul></div>[europe]" + OPEN + UL
                                        + "<li class=\"wp-block-term term-{europe} category taxonomy-category\"><p class=\"wp-block-term-name\"><a href=\"{home}/?cat={europe}\">Europe</a></p></li></ul></div>"
                                        + "[cars]" + OPEN + UL
                                        + "<li class=\"wp-block-term term-{cars} post_tag taxonomy-post_tag\"><p class=\"wp-block-term-name\"><a href=\"{home}/?tag=cars\">Cars</a></p></li></ul></div>"
                                        + "[aside]" + OPEN + UL
                                        + "<li class=\"wp-block-term term-{aside} post_format taxonomy-post_format\"><p class=\"wp-block-term-name\"><a href=\"{home}/?post_format=aside\">Aside</a></p><div class=\"wp-block-term-count\">(1)</div></li></ul></div>"
                                        + "[unc]" + OPEN + UL
                                        + "<li class=\"wp-block-term term-{unc} category taxonomy-category\"><p class=\"wp-block-term-name\"><a href=\"{home}/?cat={unc}\">Uncategorized</a></p></li></ul></div>"));
        // a link colour on the template and on the name; the wrapper's own supports
        assertThat(render(
                        home(),
                        one(
                                "<!-- wp:term-name {\"isLink\":true,\"level\":2,\"textAlign\":\"right\"} /-->"
                                        + "<!-- wp:term-name {\"level\":\"3x\"} /--><!-- wp:term-name {\"level\":9} /-->",
                                "news",
                                Map.of(),
                                "{\"style\":{\"elements\":{\"link\":{\"color\":{\"text\":\"#f00\"}}}}}")))
                .isEqualTo(
                        x(
                                OPEN
                                        + "<ul class=\"has-link-color wp-elements-1 wp-block-term-template is-layout-flow wp-block-term-template-is-layout-flow\">"
                                        + "<li class=\"wp-block-term term-{news} category taxonomy-category\"><h2 class=\"has-text-align-right wp-block-term-name wp-elements-1\"><a href=\"{home}/?cat={news}\">News</a></h2><p class=\"wp-block-term-name\">News</p><p class=\"wp-block-term-name\">News</p></li></ul></div>"));
        // without a term (the home, an author archive) nothing; on a term archive its term
        String blocks = "[name]<!-- wp:term-name /-->[link]<!-- wp:term-name {\"isLink\":true,\"level\":3} /-->"
                + "[count]<!-- wp:term-count /-->[angle]<!-- wp:term-count {\"bracketType\":\"angle\"} /-->"
                + "[desc]<!-- wp:term-description /-->[descal]<!-- wp:term-description {\"textAlign\":\"center\"} /-->";
        String nothing = "[name][link][count][angle][desc][descal]";
        assertThat(render(home(), blocks)).isEqualTo(nothing);
        assertThat(render(
                        main(
                                Set.of("is_archive", "is_author"),
                                new Queried.Author(site.alice().id()),
                                "kilo"),
                        blocks))
                .isEqualTo(nothing);
        assertThat(rest(blocks)).isEqualTo(nothing);
        assertThat(render(category("europe"), blocks))
                .isEqualTo(
                        x(
                                "[name]<p class=\"wp-block-term-name\">Europe</p>[link]<h3 class=\"wp-block-term-name\"><a href=\"{home}/?cat={europe}\">Europe</a></h3>[count]<div class=\"wp-block-term-count\">(1)</div>[angle]<div class=\"wp-block-term-count\"><1></div>[desc][descal]"));
        assertThat(render(category("empty"), blocks))
                .isEqualTo(
                        x(
                                "[name]<p class=\"wp-block-term-name\">Empty Cat</p>[link]<h3 class=\"wp-block-term-name\"><a href=\"{home}/?cat={empty}\">Empty Cat</a></h3>[count]<div class=\"wp-block-term-count\">(0)</div>[angle]<div class=\"wp-block-term-count\"><0></div>[desc][descal]"));
        assertThat(render(tag("cars"), blocks))
                .isEqualTo(
                        x(
                                "[name]<p class=\"wp-block-term-name\">Cars</p>[link]<h3 class=\"wp-block-term-name\"><a href=\"{home}/?tag=cars\">Cars</a></h3>[count]<div class=\"wp-block-term-count\">(3)</div>[angle]<div class=\"wp-block-term-count\"><3></div>[desc][descal]"));
        assertThat(render(format(), blocks))
                .isEqualTo(
                        x(
                                "[name]<p class=\"wp-block-term-name\">Aside</p>[link]<h3 class=\"wp-block-term-name\"><a href=\"{home}/?post_format=aside\">Aside</a></h3>[count]<div class=\"wp-block-term-count\">(1)</div>[angle]<div class=\"wp-block-term-count\"><1></div>[desc][descal]"));
    }

    @Test
    void termCount() {
        String brackets = "";
        for (String type : List.of(
                "\"none\"",
                "\"round\"",
                "\"square\"",
                "\"curly\"",
                "\"angle\"",
                "\"bogus\"",
                "\"ANGLE\"",
                "\"\"",
                "null",
                "5",
                "[]",
                "\"Round\"")) {
            brackets += "[" + type + "]<!-- wp:term-count {\"bracketType\":" + type + "} /-->";
        }
        assertThat(render(
                        home(),
                        one(brackets, "news") + "[empty]"
                                + one("<!-- wp:term-count /-->", "empty", Map.of("hideEmpty", "false"))))
                .isEqualTo(
                        x(
                                OPEN + UL + "<li class=\"wp-block-term term-{news} category taxonomy-category\">"
                                        + "[\"none\"]<div class=\"wp-block-term-count\">1</div>"
                                        + "[\"round\"]<div class=\"wp-block-term-count\">(1)</div>"
                                        + "[\"square\"]<div class=\"wp-block-term-count\">[1]</div>"
                                        + "[\"curly\"]<div class=\"wp-block-term-count\">{1}</div>"
                                        + "[\"angle\"]<div class=\"wp-block-term-count\"><1></div>"
                                        + "[\"bogus\"]<div class=\"wp-block-term-count\">(1)</div>"
                                        + "[\"ANGLE\"]<div class=\"wp-block-term-count\">(1)</div>"
                                        + "[\"\"]<div class=\"wp-block-term-count\">(1)</div>"
                                        + "[null]<div class=\"wp-block-term-count\">(1)</div>"
                                        + "[5]<div class=\"wp-block-term-count\">(1)</div>"
                                        + "[[]]<div class=\"wp-block-term-count\">(1)</div>"
                                        + "[\"Round\"]<div class=\"wp-block-term-count\">(1)</div></li></ul></div>"
                                        + "[empty]" + OPEN + UL
                                        + "<li class=\"wp-block-term term-{empty} category taxonomy-category\"><div class=\"wp-block-term-count\">(0)</div></li></ul></div>"));
        // supports: link colours add has-link-color to the name and the description, not the count; the inner blocks
        // first render, whose output is dropped, takes the element classes 1 to 3
        description("news", "News desc line one.\n\nSecond para &amp; more.");
        assertThat(render(
                        home(),
                        one(
                                "<!-- wp:term-name {\"isLink\":true,\"style\":{\"elements\":{\"link\":{\"color\":{\"text\":\"#f00\"}}},\"color\":{\"text\":\"#00f\"}},\"className\":\"my x\"} /-->"
                                        + "<!-- wp:term-count {\"style\":{\"elements\":{\"link\":{\"color\":{\"text\":\"#f00\"}}}},\"textAlign\":\"left\",\"className\":\"c\"} /-->"
                                        + "<!-- wp:term-description {\"style\":{\"elements\":{\"link\":{\"color\":{\"text\":\"#f00\"}}}},\"textAlign\":\"left\",\"className\":\"d\"} /-->",
                                "news")))
                .isEqualTo(
                        x(
                                OPEN + UL + "<li class=\"wp-block-term term-{news} category taxonomy-category\">"
                                        + "<p style=\"color:#00f\" class=\"has-link-color my x wp-elements-4 wp-block-term-name has-text-color\"><a href=\"{home}/?cat={news}\">News</a></p>"
                                        + "<div class=\"c wp-elements-5 wp-block-term-count\">(1)</div>"
                                        + "<div class=\"has-text-align-left has-link-color d wp-elements-6 wp-block-term-description\">News desc line one.\n\nSecond para &amp; more.</div></li></ul></div>"));
    }

    @Test
    void termDescription() {
        description("news", "News desc line one.\n\nSecond para &amp; more.");
        // raw in a template; through the term_description filters on the archive
        assertThat(
                        render(
                                category("news"),
                                one("<!-- wp:term-description /-->", "news")
                                        + "<!-- wp:term-description {\"textAlign\":\"center\"} /--><!-- wp:term-name /--><!-- wp:term-count /-->"))
                .isEqualTo(x(OPEN + UL
                        + "<li class=\"wp-block-term term-{news} category taxonomy-category\"><div class=\"wp-block-term-description\">News desc line one.\n\nSecond para &amp; more.</div></li></ul></div>"
                        + "<div class=\"has-text-align-center wp-block-term-description\"><p>News desc line one.</p>\n<p>Second para &amp; more.</p>\n</div>"
                        + "<p class=\"wp-block-term-name\">News</p><div class=\"wp-block-term-count\">(1)</div>"));
        String both = "[t]" + one("<!-- wp:term-description /-->", "news") + "[a]<!-- wp:term-description /-->";
        String item = OPEN + UL + "<li class=\"wp-block-term term-{news} category taxonomy-category\">";
        Map<String, String> cases = new LinkedHashMap<>();
        cases.put(
                "it's \"quoted\" -- (c) 1x2 ... & more &amp; Wordpress",
                "[t]" + item
                        + "<div class=\"wp-block-term-description\">it's \"quoted\" -- (c) 1x2 ... & more &amp; Wordpress</div></li></ul></div>"
                        + "[a]<div class=\"wp-block-term-description\"><p>it&#8217;s &#8220;quoted&#8221; &#8212; (c) 1&#215;2 &#8230; &#038; more &amp; Wordpress</p>\n</div>");
        cases.put(
                "Intro\n\n[gallery]\n\n[unknown_sc]\n\nEnd [gallery] inline",
                "[t]" + item
                        + "<div class=\"wp-block-term-description\">Intro\n\n[gallery]\n\n[unknown_sc]\n\nEnd [gallery] inline</div></li></ul></div>"
                        + "[a]<div class=\"wp-block-term-description\"><p>Intro</p>\n[gallery]\n<p>[unknown_sc]</p>\n<p>End [gallery] inline</p>\n</div>");
        cases.put(
                "<p>already</p>\n<div>block</div>\nline1\nline2",
                "[t]" + item
                        + "<div class=\"wp-block-term-description\"><p>already</p>\n<div>block</div>\nline1\nline2</div></li></ul></div>"
                        + "[a]<div class=\"wp-block-term-description\"><p>already</p>\n<div>block</div>\n<p>line1<br />\nline2</p>\n</div>");
        // php: the registered shortcode's tag keeps its quotes; the rest is texturized
        cases.put(
                "[gallery ids=\"1\"] \"Q\" & <b>x</b>\n\n[gallery]",
                "[t]" + item
                        + "<div class=\"wp-block-term-description\">[gallery ids=\"1\"] \"Q\" & <b>x</b>\n\n[gallery]</div></li></ul></div>"
                        + "[a]<div class=\"wp-block-term-description\"><p>[gallery ids=\"1\"] &#8220;Q&#8221; &#038; <b>x</b></p>\n[gallery]\n</div>");
        cases.put("0", "[t]" + item + "</li></ul></div>[a]<div class=\"wp-block-term-description\"><p>0</p>\n</div>");
        cases.put(" ", "[t]" + item + "<div class=\"wp-block-term-description\"> </div></li></ul></div>[a]");
        cases.put(
                "<script>alert('x')</script> & <b>b</b>",
                "[t]" + item
                        + "<div class=\"wp-block-term-description\"><script>alert('x')</script> & <b>b</b></div></li></ul></div>"
                        + "[a]<div class=\"wp-block-term-description\"><p><script>alert('x')</script> &#038; <b>b</b></p>\n</div>");
        cases.put(
                "<pre>x -- 'y'</pre>\n\n\"z\"",
                "[t]" + item
                        + "<div class=\"wp-block-term-description\"><pre>x -- 'y'</pre>\n\n\"z\"</div></li></ul></div>"
                        + "[a]<div class=\"wp-block-term-description\"><pre>x -- 'y'</pre>\n<p>&#8220;z&#8221;</p>\n</div>");
        if (!TestDb.kind().equals("postgresql")) {
            // PostgreSQL text holds no NUL
            cases.put(
                    "a\u0000b",
                    "[t]" + item + "<div class=\"wp-block-term-description\">a\u0000b</div></li></ul></div>"
                            + "[a]<div class=\"wp-block-term-description\"><p>a\u0000b</p>\n</div>");
        }
        cases.forEach((stored, expected) -> {
            description("news", stored);
            assertThat(render(category("news"), both)).as(stored).isEqualTo(x(expected));
        });
    }

    @Test
    void rawStoredText() {
        // a name and a description written straight to the database are printed as stored
        Jdbc.update(
                dataSource,
                "update qw_term set name = ? where id = ?",
                "Z <b>bold</b> & <script>x</script>",
                ids.get("zeta"));
        description("zeta", "<script>d</script> desc");
        assertThat(render(
                        category("zeta"),
                        one("<!-- wp:term-name {\"isLink\":true} /--><!-- wp:term-description /-->", "zeta")
                                + "<!-- wp:term-name /--><!-- wp:term-description /-->"))
                .isEqualTo(
                        x(
                                OPEN + UL
                                        + "<li class=\"wp-block-term term-{zeta} category taxonomy-category\"><p class=\"wp-block-term-name\"><a href=\"{home}/?cat={zeta}\">Z <b>bold</b> & <script>x</script></a></p><div class=\"wp-block-term-description\"><script>d</script> desc</div></li></ul></div>"
                                        + "<p class=\"wp-block-term-name\">Z <b>bold</b> & <script>x</script></p><div class=\"wp-block-term-description\"><p><script>d</script> desc</p>\n</div>"));
        String markup = "[t]"
                + one("<!-- wp:term-name /--><!-- wp:term-name {\"isLink\":true} /--><!-- wp:term-count /-->", "news")
                + "[a]<!-- wp:term-name /--><!-- wp:term-name {\"isLink\":true} /-->";
        Map<String, String> names = new LinkedHashMap<>();
        names.put("0", "0");
        names.put("", "");
        names.put("N <b>b</b> & \"q\" it's -- <script>x</script>", "N <b>b</b> & \"q\" it's -- <script>x</script>");
        names.put("&amp;&lt;b&gt;", "&amp;&lt;b&gt;");
        names.forEach((stored, shown) -> {
            Jdbc.update(dataSource, "update qw_term set name = ? where id = ?", stored, ids.get("news"));
            assertThat(render(category("news"), markup))
                    .as(stored)
                    .isEqualTo(
                            x("[t]" + OPEN + UL + "<li class=\"wp-block-term term-{news} category taxonomy-category\">"
                                            + "<p class=\"wp-block-term-name\">@</p><p class=\"wp-block-term-name\"><a href=\"{home}/?cat={news}\">@</a></p><div class=\"wp-block-term-count\">(1)</div></li></ul></div>"
                                            + "[a]<p class=\"wp-block-term-name\">@</p><p class=\"wp-block-term-name\"><a href=\"{home}/?cat={news}\">@</a></p>")
                                    .replace("@", shown));
        });
    }

    @Test
    void itemsNestAndKeepTheirPost() {
        // a terms query inside an item lists its own terms; a post block in an item without a post writes nothing
        assertThat(
                        render(
                                home(),
                                tq(
                                                Map.of("include", x("[{news},{zeta}]")),
                                                "<!-- wp:term-template --><!-- wp:term-name /-->"
                                                        + tq(Map.of("taxonomy", "\"post_tag\""))
                                                        + "<!-- wp:term-count /--><!-- /wp:term-template -->")
                                        + "[pt]"
                                        + tq(
                                                Map.of("include", x("[{news}]")),
                                                "<!-- wp:term-template --><!-- wp:post-title /--><!-- wp:paragraph --><p>static</p><!-- /wp:paragraph --><!-- /wp:term-template -->")))
                .isEqualTo(
                        x(
                                OPEN + UL
                                        + "<li class=\"wp-block-term term-{news} category taxonomy-category\"><p class=\"wp-block-term-name\">News</p>"
                                        + OPEN + UL + tags()
                                        + "</ul></div><div class=\"wp-block-term-count\">(1)</div></li>"
                                        + "<li class=\"wp-block-term term-{zeta} category taxonomy-category\"><p class=\"wp-block-term-name\">Zeta</p>"
                                        + OPEN + UL + tags()
                                        + "</ul></div><div class=\"wp-block-term-count\">(1)</div></li></ul></div>"
                                        + "[pt]" + OPEN + UL
                                        + "<li class=\"wp-block-term term-{news} category taxonomy-category\"><p class=\"wp-block-paragraph\">static</p></li></ul></div>"));
        // inside a post template, an item's post blocks show the post of the post template's item
        assertThat(render(
                        home(),
                        "<!-- wp:query {\"queryId\":1,\"query\":{\"perPage\":2,\"pages\":0,\"offset\":0,\"postType\":\"post\",\"order\":\"asc\",\"orderBy\":\"title\",\"author\":\"\",\"search\":\"\",\"exclude\":[],\"sticky\":\"ignore\",\"inherit\":false}} -->"
                                + "<div class=\"wp-block-query\"><!-- wp:post-template --><!-- wp:post-title /-->"
                                + tq(
                                        Map.of("include", x("[{news}]")),
                                        "<!-- wp:term-template --><!-- wp:term-name /--><!-- wp:post-title /--><!-- /wp:term-template -->")
                                + "<!-- /wp:post-template --></div><!-- /wp:query -->"))
                .contains(
                        x(
                                OPEN + UL
                                        + "<li class=\"wp-block-term term-{news} category taxonomy-category\"><p class=\"wp-block-term-name\">News</p><h2 class=\"wp-block-post-title\">Alpha</h2></li></ul></div></li>"));
        // the template's own markup and attributes
        assertThat(
                        render(
                                home(),
                                tq(
                                        Map.of("include", x("[{news}]")),
                                        "<!-- wp:term-template {\"align\":\"wide\",\"className\":\"x y\"} -->text<!-- wp:term-name /--><!-- /wp:term-template -->")))
                .isEqualTo(
                        x(
                                OPEN
                                        + "<ul class=\"alignwide x y wp-block-term-template is-layout-flow wp-block-term-template-is-layout-flow\"><li class=\"wp-block-term term-{news} category taxonomy-category\">text<p class=\"wp-block-term-name\">News</p></li></ul></div>"));
    }

    @Test
    void privateTaxonomiesShowNothing() throws Exception {
        // WordPress lists template part areas and menus to anyone (D61)
        TermSnapshot header = fixtures.term("wp_template_part_area", "Header", 0);
        ids.put("header", header.id().value());
        String markup = "[area]" + tq(Map.of("taxonomy", "\"wp_template_part_area\"", "hideEmpty", "false"))
                + "[menu]" + tq(Map.of("taxonomy", "\"nav_menu\"", "hideEmpty", "false"))
                + "[name]"
                + one(
                        "<!-- wp:term-name /-->",
                        "header",
                        Map.of("taxonomy", "\"wp_template_part_area\"", "hideEmpty", "false"));
        assertThat(render(home(), markup))
                .isEqualTo("[area]" + OPEN + "</div>[menu]" + OPEN + "</div>[name]" + OPEN + "</div>");
        // an administrator may read them
        assertThat(renderAs(site.alice().id(), markup))
                .isEqualTo(
                        x(
                                "[area]" + OPEN + UL
                                        + "<li class=\"wp-block-term term-{header} wp_template_part_area taxonomy-wp_template_part_area\"><p class=\"wp-block-term-name\">Header</p></li></ul></div>"
                                        + "[menu]" + OPEN + "</div>[name]" + OPEN + UL
                                        + "<li class=\"wp-block-term term-{header} wp_template_part_area taxonomy-wp_template_part_area\"><p class=\"wp-block-term-name\">Header</p></li></ul></div>"));
    }

    @Test
    void termBlocksOfAPrivateTaxonomysTermShowNothing() throws Exception {
        // php: WordPress writes a template part area's name, count and description for anyone (D61)
        TermSnapshot header = fixtures.term("wp_template_part_area", "Header", 0);
        Jdbc.update(
                dataSource,
                "update qw_term set description = 'Area desc' where id = ?",
                header.id().value());
        Map<String, String> blocks = new LinkedHashMap<>();
        blocks.put("<!-- wp:term-name /-->", "<p class=\"wp-block-term-name\">Header</p>");
        blocks.put("<!-- wp:term-count /-->", "<div class=\"wp-block-term-count\">(0)</div>");
        blocks.put("<!-- wp:term-description /-->", "<div class=\"wp-block-term-description\">Area desc</div>");
        String context = "{\"termId\":" + header.id().value() + ",\"taxonomy\":\"wp_template_part_area\"}";
        blocks.forEach((block, shown) -> {
            // a visitor sees nothing
            assertThat(inContext(Optional.empty(), block, context)).as(block).isEmpty();
            // an administrator sees the term
            assertThat(inContext(Optional.of(site.alice().id()), block, context))
                    .as(block)
                    .isEqualTo(shown);
        });
    }

    @Test
    void statementsStayFlat() throws Exception {
        String markup = tq(
                Map.of("taxonomy", "\"post_tag\"", "hideEmpty", "false", "perPage", "0"),
                "<!-- wp:term-template --><!-- wp:term-name {\"isLink\":true} /--><!-- wp:term-count /-->"
                        + "<!-- wp:term-description /--><!-- /wp:term-template -->");
        long few = statements(markup, 3);
        for (int i = 0; i < 40; i++) {
            fixtures.term("post_tag", "Extra " + i, 0);
        }
        long many = statements(markup, 43);
        assertThat(many).isEqualTo(few);
        assertThat(few).isBetween(1L, 6L);
    }

    @Test
    void hostileValuesStayBounded() {
        // a description of a megabyte, in a template and on the archive
        String big = "<b>x</b> \"q\" & it's\n\n".repeat(50_000);
        description("news", big);
        String twoPaths = one("<!-- wp:term-description /-->", "news") + "<!-- wp:term-description /-->";
        // once unbounded, so the bound measures the render and not the first run's warm-up
        renderHere(category("news"), twoPaths);
        // three renders of it: the template item's, the archive's, and the template's dropped first render of its
        // inner blocks, which on the archive filters the queried term's description as WordPress does
        String html = Bounded.bounded(
                "term description of 1 MB", 3L * big.length(), () -> renderHere(category("news"), twoPaths));
        assertThat(html).contains(big).contains("<p><b>x</b> &#8220;q&#8221; &#038; it&#8217;s</p>\n");
        // an include of a megabyte of distinct ids keeps its first 10,000 (D60)
        StringBuilder ids = new StringBuilder("[").append(this.ids.get("zeta"));
        for (int i = 1; i <= 150_000; i++) {
            ids.append(',').append(4_000_000_000L + i);
        }
        String include = ids.append(']').toString();
        assertThat(keys(Bounded.bounded(
                        "term template including 150,000 ids",
                        include.length(),
                        () -> renderHere(home(), tq(Map.of("include", include))))))
                .containsExactly("zeta");
        // a taxonomy name of a megabyte names none
        String taxonomy = "\"" + "c".repeat(1_000_000) + "\"";
        assertThat(Bounded.bounded(
                        "term template of a 1 MB taxonomy",
                        taxonomy.length(),
                        () -> renderHere(home(), tq(Map.of("taxonomy", taxonomy)))))
                .isEqualTo(OPEN + "</div>");
        // NUL bytes in a level, a bracket type and an alignment
        assertThat(render(
                        home(),
                        one(
                                "<!-- wp:term-name {\"level\":\"2\\u0000\"} /--><!-- wp:term-count {\"bracketType\":\"angle\\u0000\"} /-->"
                                        + "<!-- wp:term-name {\"textAlign\":\"c\\u0000d\"} /-->",
                                "news")))
                .isEqualTo(x(OPEN + UL + "<li class=\"wp-block-term term-{news} category taxonomy-category\">"
                        + "<p class=\"wp-block-term-name\">News</p><div class=\"wp-block-term-count\">(1)</div>"
                        + "<p class=\"has-text-align-c\u0000d wp-block-term-name\">News</p></li></ul></div>"));
    }

    // helpers

    /** The three tags as a term template lists them, name only. */
    private String tags() {
        return x(
                "<li class=\"wp-block-term term-{cars} post_tag taxonomy-post_tag\"><p class=\"wp-block-term-name\">Cars</p></li>"
                        + "<li class=\"wp-block-term term-{food} post_tag taxonomy-post_tag\"><p class=\"wp-block-term-name\">Food</p></li>"
                        + "<li class=\"wp-block-term term-{paint} post_tag taxonomy-post_tag\"><p class=\"wp-block-term-name\">Paint</p></li>");
    }

    private void description(String key, String text) {
        Jdbc.update(dataSource, "update qw_term set description = ? where id = ?", text, ids.get(key));
    }

    /** The statements {@code markup} runs on the home, after checking it lists {@code terms} terms. */
    private long statements(String markup, int terms) {
        Statistics statistics = sessions.getStatistics();
        statistics.setStatisticsEnabled(true);
        try {
            long start = statistics.getPrepareStatementCount();
            String html = render(home(), markup);
            long count = statistics.getPrepareStatementCount() - start;
            assertThat(count(html, "<li ")).isEqualTo(terms);
            return count;
        } finally {
            statistics.setStatisticsEnabled(false);
        }
    }

    private static int count(String text, String part) {
        int n = 0;
        for (int at = text.indexOf(part); at >= 0; at = text.indexOf(part, at + 1)) {
            n++;
        }
        return n;
    }

    private long termId(String taxonomy, String slug) {
        List<String> row = Jdbc.firstRow(
                dataSource, "select id from qw_term where site_id = 1 and taxonomy = ? and slug = ?", taxonomy, slug);
        return Long.parseLong(row.get(0));
    }

    /** {@code text} with {@code {key}} as the key's term id and {@code {home}} as the home URL. */
    private String x(String text) {
        String out = text.replace("{home}", home);
        for (Map.Entry<String, Long> entry : ids.entrySet()) {
            out = out.replace("{" + entry.getKey() + "}", Long.toString(entry.getValue()));
        }
        return out;
    }

    /** The keys of the terms a term template lists in {@code html}, in order (an unknown id as itself). */
    private List<String> keys(String html) {
        List<String> found = new ArrayList<>();
        String open = "<li class=\"wp-block-term term-";
        for (int at = html.indexOf(open); at >= 0; at = html.indexOf(open, at + 1)) {
            int start = at + open.length();
            String id = html.substring(start, html.indexOf(' ', start));
            String key = id;
            for (Map.Entry<String, Long> entry : ids.entrySet()) {
                if (Long.toString(entry.getValue()).equals(id)) {
                    key = entry.getKey();
                }
            }
            found.add(key);
        }
        return found;
    }

    private static Map<String, String> defaults() {
        Map<String, String> defaults = new LinkedHashMap<>();
        defaults.put("perPage", "10");
        defaults.put("taxonomy", "\"category\"");
        defaults.put("order", "\"asc\"");
        defaults.put("orderBy", "\"name\"");
        defaults.put("include", "[]");
        defaults.put("hideEmpty", "true");
        defaults.put("showNested", "false");
        defaults.put("inherit", "false");
        return defaults;
    }

    /** A terms query of the saved defaults with {@code overrides} (JSON texts), holding a term-name template. */
    static String tq(Map<String, String> overrides) {
        return tq(overrides, NAME_ONLY);
    }

    static String tq(Map<String, String> overrides, String inner) {
        Map<String, String> values = new LinkedHashMap<>(DEFAULTS);
        values.putAll(overrides);
        StringBuilder json = new StringBuilder();
        values.forEach((key, value) -> json.append(json.isEmpty() ? "" : ",")
                .append('"')
                .append(key)
                .append("\":")
                .append(value));
        return "<!-- wp:terms-query {\"termQuery\":{" + json + "}} --><div class=\"wp-block-terms-query\">" + inner
                + "</div><!-- /wp:terms-query -->";
    }

    /** A terms query including only the term of {@code key}, its template holding {@code inner}. */
    private String one(String inner, String key) {
        return one(inner, key, Map.of());
    }

    private String one(String inner, String key, Map<String, String> overrides) {
        return one(inner, key, overrides, "");
    }

    private String one(String inner, String key, Map<String, String> overrides, String templateAttributes) {
        Map<String, String> values = new LinkedHashMap<>(overrides);
        values.putIfAbsent("include", "[" + ids.get(key) + "]");
        return tq(
                values,
                "<!-- wp:term-template " + (templateAttributes.isEmpty() ? "" : templateAttributes + " ") + "-->"
                        + inner + "<!-- /wp:term-template -->");
    }

    private MainQuery home() {
        return main(Set.of("is_home", "is_front_page"), null, "kilo");
    }

    private MainQuery category(String key) {
        return main(Set.of("is_archive", "is_category"), term(key, "category"), "alpha");
    }

    private MainQuery tag(String key) {
        return main(Set.of("is_archive", "is_tag"), term(key, "post_tag"), "alpha");
    }

    private MainQuery format() {
        return main(Set.of("is_archive", "is_tax"), term("aside", "post_format"), "delta");
    }

    private Queried term(String key, String taxonomy) {
        return new Queried.Term(TermId.of(ids.get(key)), taxonomy);
    }

    private MainQuery main(Set<String> conditionals, Queried queried, String global) {
        PostSnapshot post = global == null ? null : site.post(global);
        List<PostSnapshot> posts = post == null ? List.of() : List.of(post);
        return new MainQuery(
                posts,
                posts.size(),
                posts.isEmpty() ? 0 : 1,
                0,
                0,
                conditionals,
                Optional.ofNullable(queried),
                Map.of(),
                Optional.ofNullable(post),
                "/",
                Map.of());
    }

    private String render(MainQuery main, String markup) {
        return CoreRenders.inRequest(scope -> renderIn(main, markup)).html();
    }

    /** {@link #render} on the calling thread, so that a bound covers it. */
    private String renderHere(MainQuery main, String markup) {
        return CoreRenders.inRequestOnThisThread(scope -> renderIn(main, markup))
                .html();
    }

    private String renderIn(MainQuery main, String markup) {
        queries.set(main);
        queries.requestUri(main.requestUri());
        return pipeline.doBlocks(markup, context(main.globalPost().map(PostSnapshot::renderPost)));
    }

    /** {@code markup} on the home, for the logged-in {@code user}. */
    private String renderAs(UserId user, String markup) {
        return CoreRenders.inRequest(scope -> {
                    String subject = "user-" + user.value();
                    Arc.container()
                            .instance(CurrentIdentityAssociation.class)
                            .get()
                            .setIdentity(QuarkusSecurityIdentity.builder()
                                    .setPrincipal(new QuarkusPrincipal(subject))
                                    .addAttribute(QuarkWordPrincipal.ATTRIBUTE, new QuarkWordPrincipal(user, subject))
                                    .build());
                    return renderIn(home(), markup);
                })
                .html();
    }

    /**
     * The one block of {@code markup} as WordPress's {@code new WP_Block(parsed, context)} renders it on the home, with
     * {@code context} (JSON) as its available context, for {@code user} or a visitor.
     */
    private String inContext(Optional<UserId> user, String markup, String context) {
        return CoreRenders.inRequest(scope -> {
                    user.ifPresent(id -> {
                        String subject = "user-" + id.value();
                        Arc.container()
                                .instance(CurrentIdentityAssociation.class)
                                .get()
                                .setIdentity(QuarkusSecurityIdentity.builder()
                                        .setPrincipal(new QuarkusPrincipal(subject))
                                        .addAttribute(QuarkWordPrincipal.ATTRIBUTE, new QuarkWordPrincipal(id, subject))
                                        .build());
                    });
                    MainQuery main = home();
                    queries.set(main);
                    queries.requestUri(main.requestUri());
                    try {
                        return renders.render(WpBlocks.parse(markup).get(0), (ObjectNode) JSON.readTree(context), true);
                    } catch (java.io.IOException e) {
                        throw new java.io.UncheckedIOException(e);
                    }
                })
                .html();
    }

    /** {@code markup} without a main query, as a REST render has none. */
    private String rest(String markup) {
        return CoreRenders.inRequest(scope -> pipeline.doBlocks(markup, context(Optional.empty())))
                .html();
    }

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
}
