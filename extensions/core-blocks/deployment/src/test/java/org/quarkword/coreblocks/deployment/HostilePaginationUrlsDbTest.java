package org.quarkword.coreblocks.deployment;

import static org.assertj.core.api.Assertions.assertThat;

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
import org.quarkword.core.RenderContext;
import org.quarkword.lib.wphtml.HtmlTagProcessor;
import org.quarkword.posts.LinkBuilder;
import org.quarkword.posts.PostSnapshot;

/**
 * Hostile request addresses reflected into the pagination links, on both databases: raw markup and quotes, a
 * {@code javascript:} path, an argument holding a NUL and about 1 MB, an overflowing {@code paged}, a list page key and
 * a fractional query id. Each render parses into exactly the tags and attribute names WordPress 7.1.3 writes for the
 * same request on the site's default permalink structure {@code /%year%/%monthnum%/%day%/%postname%/}, with WordPress's addresses (for the 1 MB ones, their length, start and MD5), in time and memory
 * linear in the address.
 */
class HostilePaginationUrlsDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = CoreBlocksApp.with(
            HostilePaginationUrlsDbTest.class,
            CoreRenders.class,
            TestMainQueries.class,
            PostFixtures.class,
            PostFixtures.Provisioner.class,
            Jdbc.class,
            Bounded.class);

    static final String CUSTOM = "<!-- wp:query {\"queryId\":1,\"query\":{\"perPage\":3,\"pages\":0,\"offset\":0,"
            + "\"postType\":\"post\",\"order\":\"desc\",\"orderBy\":\"date\",\"sticky\":\"ignore\",\"inherit\":false}}"
            + " --><div class=\"wp-block-query\"><!-- wp:query-pagination --><!-- wp:query-pagination-previous /-->"
            + "<!-- wp:query-pagination-next /--><!-- /wp:query-pagination --></div><!-- /wp:query -->";

    static final String INHERIT = CUSTOM.replace("\"inherit\":false", "\"inherit\":true");

    /** The tags of one Query with one or two links. */
    static final String ONE_LINK = "DIV(class) NAV(class,aria-label) A(href,class)";

    static final String TWO_LINKS = ONE_LINK + " A(href,class)";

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
    void requestUrisNeverBreakTheLinks() throws Exception {
        // raw markup after the page key, slashed as WordPress's magic quotes leave it
        Parsed raw = render(
                "/?query-1-page=2&x=\\\"><script>",
                get("query-1-page", "2", "x", "\\\"><script>"),
                0,
                CUSTOM + INHERIT);
        assertThat(raw.tags()).isEqualTo(TWO_LINKS + " " + ONE_LINK);
        assertThat(raw.hrefs())
                .containsExactly(
                        "/?query-1-page=1&x=%5C%22%3E%3Cscript%3E",
                        "/?query-1-page=3&x=%5C%22%3E%3Cscript%3E",
                        home + "/page/2/?query-1-page=2&x=%5C%22%3E%3Cscript%3E");
        // raw markup and quotes before the page key
        Parsed quotes = render(
                "/?x=\\\"><script>a</script>&y=\\'z&query-1-page=2",
                get("x", "\\\"><script>a</script>", "y", "\\'z", "query-1-page", "2"),
                0,
                CUSTOM);
        assertThat(quotes.tags()).isEqualTo(TWO_LINKS);
        assertThat(quotes.hrefs())
                .containsExactly(
                        "/?x=%5C%22%3E%3Cscript%3Ea%3C%2Fscript%3E&y=%5C%27z&query-1-page=1",
                        "/?x=%5C%22%3E%3Cscript%3Ea%3C%2Fscript%3E&y=%5C%27z&query-1-page=3");
        // a javascript: path stays a path
        Parsed path = render("/javascript:alert(1)/?query-1-page=2", get("query-1-page", "2"), 0, CUSTOM);
        assertThat(path.tags()).isEqualTo(TWO_LINKS);
        assertThat(path.hrefs())
                .containsExactly("/javascript:alert(1)/?query-1-page=1", "/javascript:alert(1)/?query-1-page=3");
        Parsed inheritedPath = render("/javascript:alert(1)/?paged=2", get("paged", "2"), 2, INHERIT);
        assertThat(inheritedPath.tags()).isEqualTo(ONE_LINK);
        assertThat(inheritedPath.hrefs()).containsExactly(home + "/javascript:alert(1)/");
        // an overflowing paged is kept as an argument; the main query reads it as 0
        Parsed overflow =
                render("/?paged=1e400&query-1-page=2", get("paged", "1e400", "query-1-page", "2"), 0, CUSTOM + INHERIT);
        assertThat(overflow.tags()).isEqualTo(TWO_LINKS + " " + ONE_LINK);
        assertThat(overflow.hrefs())
                .containsExactly(
                        "/?paged=1e400&query-1-page=1",
                        "/?paged=1e400&query-1-page=3",
                        home + "/page/2/?query-1-page=2");
        // list page keys read as page 1
        for (String uri : List.of("/?query-1-page[]=2", "/?query-1-page[]=3")) {
            Parsed list = render(uri, Map.of("query-1-page", Map.of("0", uri.substring(uri.length() - 1))), 0, CUSTOM);
            assertThat(list.tags()).as(uri).isEqualTo(ONE_LINK);
            assertThat(list.hrefs()).as(uri).containsExactly("/?query-1-page=2");
        }
        // a fractional query id: PHP holds the request's keys under other names
        Parsed fraction = render(
                "/?query-1.5-page=2&query-1.0E+20-page=3",
                get("query-1_5-page", "2", "query-1_0E_20-page", "3"),
                0,
                CUSTOM.replace("\"queryId\":1,", "\"queryId\":1.5,")
                        + CUSTOM.replace("\"queryId\":1,", "\"queryId\":1e20,"));
        assertThat(fraction.tags()).isEqualTo(ONE_LINK + " " + ONE_LINK);
        assertThat(fraction.hrefs())
                .containsExactly(
                        "/?query-1_5-page=2&query-1_0E_20-page=3&query-1.5-page=2",
                        "/?query-1_5-page=2&query-1_0E_20-page=3&query-1.0E+20-page=2");
        // an encoded hash and line feed in the path: the line feed is dropped
        Parsed encoded = render("/a%23b%0Ac/?query-1-page=2", get("query-1-page", "2"), 0, CUSTOM);
        assertThat(encoded.hrefs()).containsExactly("/a%23bc/?query-1-page=1", "/a%23bc/?query-1-page=3");
    }

    @Test
    void megabyteArgumentsStayLinear() throws Exception {
        String big = "b".repeat(1_000_000);
        // an encoded NUL and 1 MB: the custom links keep both
        Parsed nul = Bounded.bounded(
                "a NUL and 1 MB",
                2_000_000,
                () -> render("/?query-1-page=2&x=a%00" + big, get("query-1-page", "2", "x", "a\\0" + big), 0, CUSTOM));
        assertThat(nul.tags()).isEqualTo(TWO_LINKS);
        assertThat(nul.hrefs().get(0)).hasSize(1_000_023).startsWith("/?query-1-page=1&x=a%00bbb");
        assertThat(md5(nul.hrefs().get(0))).isEqualTo("86e87c4b2d4b3fab4a7e158828c62984");
        assertThat(md5(nul.hrefs().get(1))).isEqualTo("3d57769cdfa582493fc23d3e0a7cd248");
        // inherited, just under the size where WordPress's query-string match gives up: the same address
        String under = "b".repeat(999_980);
        Parsed justUnder = Bounded.bounded(
                "an inherited argument just under 1 MB",
                1_000_000,
                () -> render("/?paged=2&x=" + under, get("paged", "2", "x", under), 2, INHERIT));
        assertThat(justUnder.hrefs()).containsExactly(home + "/?x=" + under);
        // inherited: the main query's address without paged. WordPress's query-string match gives up on a query of
        // about 1,000,000 bytes and then writes a trailing slash after it; QuarkWord splits it (lib-php-url README D5)
        Parsed inherited = Bounded.bounded(
                "an inherited NUL and 1 MB",
                2_000_000,
                () -> render("/?paged=2&x=a%00" + big, get("paged", "2", "x", "a\\0" + big), 2, INHERIT));
        assertThat(inherited.tags()).isEqualTo(ONE_LINK);
        assertThat(inherited.hrefs()).containsExactly(home + "/?x=a%00" + big);
        // 300,000 raw quotes, each slashed: every one written %5C%22
        String slashed = "\\\"".repeat(300_000);
        Parsed manyQuotes = Bounded.bounded(
                "300,000 quotes",
                3_600_000,
                () -> render("/?query-1-page=2&x=" + slashed, get("query-1-page", "2", "x", slashed), 0, CUSTOM));
        assertThat(manyQuotes.tags()).isEqualTo(TWO_LINKS);
        assertThat(manyQuotes.hrefs().get(0)).hasSize(1_800_019);
        assertThat(md5(manyQuotes.hrefs().get(0))).isEqualTo("9224ed6df2054218c448a3674bbf2433");
        assertThat(md5(manyQuotes.hrefs().get(1))).isEqualTo("5198b90276b0c293688fa3caf12dc329");
    }

    static final String NUMBERS = "<!-- wp:query {\"queryId\":1,\"query\":{\"perPage\":3,\"pages\":0,\"offset\":0,"
            + "\"postType\":\"post\",\"order\":\"desc\",\"orderBy\":\"date\",\"sticky\":\"ignore\",\"inherit\":false}}"
            + " --><div class=\"wp-block-query\"><!-- wp:query-pagination-numbers /--></div><!-- /wp:query -->";

    static final String INHERIT_NUMBERS = NUMBERS.replace("\"inherit\":false", "\"inherit\":true");

    /** The tags of a custom numbers block on page 2 of 4. */
    static final String FOUR_NUMBERS =
            "DIV(class) DIV(class) A(class,href) SPAN(aria-current,class) A(class,href) A(class,href)";

    /** The tags of an inheriting numbers block on page 1 of 2. */
    static final String TWO_NUMBERS = "DIV(class) DIV(class) SPAN(aria-current,class) A(class,href)";

    @Test
    void requestUrisNeverBreakTheNumbers() throws Exception {
        // raw markup after the page key, slashed as WordPress's magic quotes leave it
        Parsed raw = render(
                "/?query-1-page=2&x=\\\"><script>",
                get("query-1-page", "2", "x", "\\\"><script>"),
                0,
                NUMBERS + INHERIT_NUMBERS);
        assertThat(raw.tags()).isEqualTo(FOUR_NUMBERS + " " + TWO_NUMBERS);
        String x = "&x=%5C%22%3E%3Cscript%3E";
        assertThat(raw.hrefs())
                .containsExactly(
                        "?cst" + x,
                        "?query-1-page=3&cst" + x,
                        "?query-1-page=4&cst" + x,
                        home + "/page/2/?query-1-page=2" + x);
        // raw markup and quotes before the page key
        Parsed quotes = render(
                "/?x=\\\"><script>a</script>&y=\\'z&query-1-page=2",
                get("x", "\\\"><script>a</script>", "y", "\\'z", "query-1-page", "2"),
                0,
                NUMBERS);
        assertThat(quotes.tags()).isEqualTo(FOUR_NUMBERS);
        String xy = "&x=%5C%22%3E%3Cscript%3Ea%3C%2Fscript%3E&y=%5C%27z";
        assertThat(quotes.hrefs()).containsExactly("?cst" + xy, "?query-1-page=3&cst" + xy, "?query-1-page=4&cst" + xy);
        // a javascript: path and an encoded hash and line feed are left out: the links have no path
        for (String uri : List.of("/javascript:alert(1)/?query-1-page=2", "/a%23b%0Ac/?query-1-page=2")) {
            Parsed path = render(uri, get("query-1-page", "2"), 0, NUMBERS);
            assertThat(path.tags()).as(uri).isEqualTo(FOUR_NUMBERS);
            assertThat(path.hrefs()).as(uri).containsExactly("?cst", "?query-1-page=3&cst", "?query-1-page=4&cst");
        }
        // an overflowing paged reads as 0: cst stays, and the main query's page is 1
        Parsed overflow = render(
                "/?paged=1e400&query-1-page=2",
                get("paged", "1e400", "query-1-page", "2"),
                0,
                NUMBERS + INHERIT_NUMBERS);
        assertThat(overflow.tags()).isEqualTo(FOUR_NUMBERS + " " + TWO_NUMBERS);
        assertThat(overflow.hrefs())
                .containsExactly(
                        "?cst", "?query-1-page=3&cst", "?query-1-page=4&cst", home + "/page/2/?query-1-page=2");
        // a list page key reads as page 1
        Parsed list = render("/?query-1-page[]=3", Map.of("query-1-page", Map.of("0", "3")), 0, NUMBERS);
        assertThat(list.tags())
                .isEqualTo("DIV(class) DIV(class) SPAN(aria-current,class) A(class,href) A(class,href)"
                        + " A(class,href)");
        assertThat(list.hrefs()).containsExactly("?query-1-page=2", "?query-1-page=3", "?query-1-page=4");
        // fractional query ids: PHP holds the request's keys under other names, which the links keep
        Parsed fraction = render(
                "/?query-1.5-page=2&query-1.0E+20-page=3",
                get("query-1_5-page", "2", "query-1_0E_20-page", "3"),
                0,
                NUMBERS.replace("\"queryId\":1,", "\"queryId\":1.5,")
                        + NUMBERS.replace("\"queryId\":1,", "\"queryId\":1e20,"));
        assertThat(fraction.hrefs())
                .containsExactly(
                        "?query-1_5-page=2&query-1_0E_20-page=3",
                        "?query-1_5-page=3&query-1_0E_20-page=3",
                        "?query-1_5-page=4&query-1_0E_20-page=3",
                        "?query-1_0E_20-page=2&query-1_5-page=2",
                        "?query-1_0E_20-page=3&query-1_5-page=2",
                        "?query-1_0E_20-page=4&query-1_5-page=2");
    }

    @Test
    void megabyteArgumentsInTheNumbersStayLinear() throws Exception {
        // an encoded NUL and just under 1 MB: WordPress's addresses exactly
        String under = "b".repeat(999_900);
        Parsed nul = Bounded.bounded(
                "a NUL and just under 1 MB",
                2_000_000,
                () -> render(
                        "/?query-1-page=2&x=a%00" + under, get("query-1-page", "2", "x", "a\\0" + under), 0, NUMBERS));
        assertThat(nul.tags()).isEqualTo(FOUR_NUMBERS);
        assertThat(nul.hrefs().get(0)).hasSize(999_911);
        assertThat(md5(nul.hrefs().get(0))).isEqualTo("5bdeecff1480cef34b7c9bf39909c98c");
        assertThat(md5(nul.hrefs().get(1))).isEqualTo("85e1dad55a909629d076d5f20bceea57");
        assertThat(md5(nul.hrefs().get(2))).isEqualTo("1a62efb0628a8b931be9793c151fa823");
        // 1 MB: WordPress's query-string match gives up and its links end with %2F; QuarkWord keeps the argument as
        // it came (lib-php-url README D5)
        String big = "b".repeat(1_000_000);
        Parsed megabyte = Bounded.bounded(
                "a NUL and 1 MB",
                2_000_000,
                () -> render(
                        "/?query-1-page=2&x=a%00" + big,
                        get("query-1-page", "2", "x", "a\\0" + big),
                        0,
                        NUMBERS + INHERIT_NUMBERS));
        assertThat(megabyte.tags()).isEqualTo(FOUR_NUMBERS + " " + TWO_NUMBERS);
        assertThat(megabyte.hrefs())
                .containsExactly(
                        "?cst&x=a%00" + big,
                        "?query-1-page=3&cst&x=a%00" + big,
                        "?query-1-page=4&cst&x=a%00" + big,
                        home + "/page/2/?query-1-page=2&x=a%00" + big);
        // 150,000 raw quotes, each slashed: every one written %5C%22
        String slashed = "\\\"".repeat(150_000);
        Parsed manyQuotes = Bounded.bounded(
                "150,000 quotes",
                1_800_000,
                () -> render("/?query-1-page=2&x=" + slashed, get("query-1-page", "2", "x", slashed), 0, NUMBERS));
        assertThat(manyQuotes.tags()).isEqualTo(FOUR_NUMBERS);
        assertThat(manyQuotes.hrefs().get(0)).hasSize(900_007);
        assertThat(md5(manyQuotes.hrefs().get(0))).isEqualTo("e12e33a2dd99a8d6e40e77c3c49ade70");
        assertThat(md5(manyQuotes.hrefs().get(1))).isEqualTo("77bde71cee0827876ceefe9ceadfd1e9");
        assertThat(md5(manyQuotes.hrefs().get(2))).isEqualTo("05ccb13895a65d9a2b6f2859ffae3eac");
    }

    // ---- helpers

    /** The tags of a render with their attribute names, as {@code TAG(name,…)} joined by spaces, and its hrefs. */
    record Parsed(String tags, List<String> hrefs) {}

    private Parsed render(String uri, Map<String, Object> get, int paged, String markup) {
        String html = CoreRenders.inRequest(scope -> {
                    queries.set(main(uri, get, paged));
                    queries.requestUri(uri);
                    return pipeline.doBlocks(markup, visitor());
                })
                .html();
        HtmlTagProcessor processor = new HtmlTagProcessor(html);
        List<String> tags = new ArrayList<>();
        List<String> hrefs = new ArrayList<>();
        while (processor.nextTag()) {
            tags.add(processor.getTag() + "(" + String.join(",", processor.getAttributeNamesWithPrefix("")) + ")");
            if (processor.getTag().equals("A")) {
                hrefs.add(processor.getAttribute("href"));
            }
        }
        assertThat(processor.pausedAtIncompleteToken()).isFalse();
        return new Parsed(String.join(" ", tags), hrefs);
    }

    /** The home's listing of two pages at page {@code paged}, requested at {@code uri} with {@code get}. */
    private MainQuery main(String uri, Map<String, Object> get, int paged) {
        PostSnapshot kilo = site.post("kilo");
        return new MainQuery(
                List.of(kilo),
                11,
                2,
                paged,
                0,
                paged > 1 ? Set.of("is_home", "is_paged") : Set.of("is_home", "is_front_page"),
                Optional.empty(),
                Map.of(),
                Optional.of(kilo),
                uri,
                get);
    }

    private static Map<String, Object> get(String... pairs) {
        Map<String, Object> get = new LinkedHashMap<>();
        for (int i = 0; i < pairs.length; i += 2) {
            get.put(pairs[i], pairs[i + 1]);
        }
        return get;
    }

    private static RenderContext visitor() {
        return () -> PostFixtures.MAIN;
    }

    private static String md5(String text) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("MD5").digest(text.getBytes(StandardCharsets.UTF_8)));
    }
}
