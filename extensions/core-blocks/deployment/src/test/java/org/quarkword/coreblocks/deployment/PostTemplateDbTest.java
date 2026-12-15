package org.quarkword.coreblocks.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.arc.Arc;
import io.quarkus.builder.BuildContext;
import io.quarkus.builder.BuildStep;
import io.quarkus.security.identity.CurrentIdentityAssociation;
import io.quarkus.security.runtime.QuarkusPrincipal;
import io.quarkus.security.runtime.QuarkusSecurityIdentity;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Alternative;
import jakarta.inject.Inject;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.blocksrender.BlockRenders;
import org.quarkword.blocksrender.BlocksRenderConfig;
import org.quarkword.blocksrender.LoopItem;
import org.quarkword.blocksrender.MainQuery;
import org.quarkword.blocksrender.Queried;
import org.quarkword.blocksrender.RenderChains;
import org.quarkword.blocksrender.ThemeSupports;
import org.quarkword.blocksrender.runtime.ConfiguredThemeSupports;
import org.quarkword.blocksrender.runtime.Pipeline;
import org.quarkword.core.PostId;
import org.quarkword.core.RenderContext;
import org.quarkword.core.RenderPost;
import org.quarkword.core.SiteId;
import org.quarkword.core.TaxonomyDefinition;
import org.quarkword.core.UserId;
import org.quarkword.core.deployment.spi.TaxonomyBuildItem;
import org.quarkword.media.MediaSnapshot;
import org.quarkword.posts.PostSnapshot;
import org.quarkword.security.QuarkWordPrincipal;
import org.quarkword.taxonomy.TermSnapshot;

/**
 * {@code core/post-template} on both databases, on the list blocks' site, with what WordPress 7.1.3 writes for the
 * same blocks, request and posts (its php runs, which name the posts by title; the ids here are this site's).
 */
class PostTemplateDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = CoreBlocksApp.with(
                    PostTemplateDbTest.class,
                    CoreRenders.class,
                    TestMainQueries.class,
                    PostFixtures.class,
                    PostFixtures.Provisioner.class,
                    Jdbc.class,
                    ThumbnailTheme.class)
            .addBuildChainCustomizer(chain -> chain.addBuildStep(new BuildStep() {
                        @Override
                        public void execute(BuildContext context) {
                            // public, but neither publicly queryable nor in REST
                            context.produce(new TaxonomyBuildItem(TaxonomyDefinition.builder("genre", List.of("post"))
                                    .publicly(true)
                                    .publiclyQueryable(false)
                                    .showInRest(false)
                                    .build()));
                            // not public, but publicly queryable and in REST
                            context.produce(new TaxonomyBuildItem(TaxonomyDefinition.builder("ledger", List.of("post"))
                                    .publicly(false)
                                    .publiclyQueryable(true)
                                    .showInRest(true)
                                    .build()));
                        }
                    })
                    .produces(TaxonomyBuildItem.class)
                    .build());

    /** The block's saved query with three posts a page. */
    static final String BASE = "\"perPage\":3,\"pages\":0,\"offset\":0,\"postType\":\"post\",\"order\":\"desc\","
            + "\"orderBy\":\"date\",\"author\":\"\",\"search\":\"\",\"exclude\":[],\"inherit\":false";

    static final String TITLES = "<!-- wp:post-template --><!-- wp:post-title /--><!-- /wp:post-template -->";

    static final String EMPTY = "<!-- wp:post-template --><!-- /wp:post-template -->";

    static final String QUERY_DIV = "<div class=\"wp-block-query is-layout-flow wp-block-query-is-layout-flow\">";

    static final String UL =
            "<ul class=\"wp-block-post-template is-layout-flow wp-block-post-template-is-layout-flow\">";

    /**
     * The theme's {@code post-thumbnails} support, as a test sets it; every other answer is the default theme's (the
     * one the module's tests otherwise run with).
     */
    @Alternative
    @Priority(1)
    @ApplicationScoped
    public static class ThumbnailTheme implements ThemeSupports {

        private volatile boolean thumbnails;

        private final ThemeSupports configured;

        @Inject
        public ThumbnailTheme(BlocksRenderConfig config) {
            this.configured = new ConfiguredThemeSupports(config);
        }

        /** Sets the theme's {@code post-thumbnails} support (through a method: the bean is reached through a proxy). */
        public void thumbnails(boolean value) {
            thumbnails = value;
        }

        @Override
        public boolean has(String feature) {
            return feature.equals("post-thumbnails") ? thumbnails : configured.has(feature);
        }

        @Override
        public boolean has(String feature, String argument) {
            return feature.equals("post-thumbnails") ? thumbnails : configured.has(feature, argument);
        }

        @Override
        public OptionalInt contentWidth() {
            return configured.contentWidth();
        }

        @Override
        public String stylesheet() {
            return configured.stylesheet();
        }

        @Override
        public boolean blockTheme() {
            return configured.blockTheme();
        }
    }

    /** A front-end request: its viewer, its main query, and the post whose password the visitor's cookie gives. */
    record Visit(Optional<UserId> user, Optional<MainQuery> main, long given) {

        static Visit anonymous(MainQuery main) {
            return new Visit(Optional.empty(), Optional.of(main), 0);
        }
    }

    @Inject
    @DataSource("quarkword")
    AgroalDataSource dataSource;

    @Inject
    PostFixtures fixtures;

    @Inject
    TestMainQueries queries;

    @Inject
    Pipeline pipeline;

    @Inject
    BlockRenders renders;

    @Inject
    RenderChains chains;

    @Inject
    ThumbnailTheme theme;

    PostFixtures.ListSite site;

    @BeforeEach
    void site() throws Exception {
        site = fixtures.listSite();
        theme.thumbnails(false);
    }

    @AfterEach
    void cleanUp() throws Exception {
        theme.thumbnails(false);
        fixtures.cleanUp();
    }

    @Test
    void customQueryItems() {
        // the sticky post first on the home page, with its sticky class
        String html = home(query("{" + BASE + ",\"sticky\":\"\"}", TITLES));
        assertThat(html)
                .isEqualTo(QUERY_DIV + UL
                        + li("charlie", "format-standard sticky hentry category-uncategorized tag-cars", "Charlie")
                        + li("kilo", "format-standard hentry category-uncategorized", "Kilo")
                        + li("classic", "format-standard hentry category-uncategorized", "Classic")
                        + li("mike", "format-standard hentry category-uncategorized", "Mike")
                        + "</ul></div>");
    }

    @Test
    void untitledItemIsAnEmptyLi() {
        // page 2 through the query's page key; the untitled post's item is empty
        String html = render(
                query("{" + BASE + ",\"sticky\":\"\"}", TITLES),
                Visit.anonymous(home(List.of("charlie"), "/?query-1-page=2", Map.of("query-1-page", "2"))));
        assertThat(html)
                .isEqualTo(QUERY_DIV + UL
                        + li("charlie", "format-standard sticky hentry category-uncategorized tag-cars", "Charlie")
                        + "<li class=\"" + classes("juliet", "format-standard hentry category-uncategorized")
                        + "\"></li>"
                        + li("india", "format-standard hentry category-uncategorized", "India")
                        + li("hotel", "format-standard hentry category-uncategorized", "Hotel")
                        + "</ul></div>");
    }

    @Test
    void noPostsRendersNothing() throws Exception {
        // a query that finds nothing writes no list; neither does an inherit one beyond the last page
        assertThat(render(
                        query("{" + BASE + ",\"sticky\":\"only\"}", TITLES),
                        Visit.anonymous(home(List.of("kilo"), "/?query-1-page=2", Map.of("query-1-page", "2")))))
                .isEqualTo(QUERY_DIV + "</div>");
        assertThat(home(query("{" + BASE + ",\"sticky\":\"ignore\",\"search\":\"nothing-like-it\"}", TITLES)))
                .isEqualTo(QUERY_DIV + "</div>");
        MainQuery beyond = main(List.of(), Set.of("is_home", "is_front_page", "is_paged", "is_404"), 9, "/?paged=9");
        assertThat(render(query("{" + BASE + ",\"inherit\":true}", TITLES), Visit.anonymous(beyond)))
                .isEqualTo(QUERY_DIV + "</div>");
        // without a main query (a REST render) an inherit query lists nothing
        assertThat(render(
                        query("{" + BASE + ",\"inherit\":true}", TITLES),
                        new Visit(Optional.empty(), Optional.empty(), 0)))
                .isEqualTo(QUERY_DIV + "</div>");
        // php: sticky only on a site without sticky posts asks for post 0 alone and lists nothing
        fixtures.unsticky(site.post("charlie"));
        assertThat(home(query("{" + BASE + ",\"sticky\":\"only\"}", TITLES))).isEqualTo(QUERY_DIV + "</div>");
    }

    @Test
    void onlyTheBlocksQueryApplies() {
        // QuarkWord has no query_loop_block_query_vars filter: the list is the block's own query, as WordPress's is
        // without one (php; a filter asking for one post a page, descending, would list Mike alone)
        assertThat(home(query(
                        "{\"perPage\":2,\"pages\":0,\"offset\":0,\"postType\":\"post\",\"order\":\"asc\","
                                + "\"orderBy\":\"title\",\"author\":\"\",\"search\":\"\",\"exclude\":[],"
                                + "\"sticky\":\"ignore\",\"inherit\":false}",
                        TITLES)))
                .isEqualTo(QUERY_DIV + UL
                        + "<li class=\"" + classes("juliet", "format-standard hentry category-uncategorized")
                        + "\"></li>"
                        + li("alpha", "format-standard hentry category-news tag-cars tag-food tag-paint", "Alpha")
                        + "</ul></div>");
    }

    @Test
    void wrapperClasses() {
        String one = "{" + BASE + ",\"perPage\":1,\"sticky\":\"ignore\"}";
        // the legacy flex columns, then the grid's columns and its responsive class
        assertThat(ulClasses(home(queryWith(
                        "{" + BASE + ",\"perPage\":2,\"sticky\":\"ignore\",\"taxQuery\":{\"category\":[\""
                                + term("zeta") + "\"]}}",
                        "<!-- wp:post-template {\"layout\":{\"type\":\"grid\",\"columnCount\":3,"
                                + "\"minimumColumnWidth\":\"12rem\"}} --><!-- wp:post-title /-->"
                                + "<!-- /wp:post-template -->",
                        ",\"displayLayout\":{\"type\":\"flex\",\"columns\":2}"))))
                .startsWith("is-flex-container columns-2 columns-3 has-native-responsive-grid wp-block-post-template"
                        + " is-layout-grid wp-container-core-post-template-is-layout-");
        // the legacy columns as PHP prints them (WordPress warns for a list, an object or a missing value)
        Map<String, String> columns = new java.util.LinkedHashMap<>();
        columns.put("[1]", "is-flex-container columns-Array wp-block-post-template");
        columns.put("{\"a\":1}", "is-flex-container columns-Array wp-block-post-template");
        columns.put("\"3.7\"", "is-flex-container columns-3.7 wp-block-post-template");
        columns.put("\"1e1\"", "is-flex-container columns-1e1 wp-block-post-template");
        columns.put("\" 7\"", "is-flex-container columns- 7 wp-block-post-template");
        columns.put("\"7abc\"", "is-flex-container columns-7abc wp-block-post-template");
        columns.put("-0", "is-flex-container columns-0 wp-block-post-template");
        columns.put("-0.0", "is-flex-container columns--0 wp-block-post-template");
        columns.put("9223372036854775807", "is-flex-container columns-9223372036854775807 wp-block-post-template");
        columns.put("9223372036854775808", "is-flex-container columns-9.2233720368548E+18 wp-block-post-template");
        columns.put("true", "is-flex-container columns-1 wp-block-post-template");
        columns.put("2.5", "is-flex-container columns-2.5 wp-block-post-template");
        columns.put("\"a\\u0000b\"", "is-flex-container columns-a\uFFFDb wp-block-post-template");
        columns.put(
                "\"x\\\" onclick=\\\"y\"", "is-flex-container columns-x&quot; onclick=&quot;y wp-block-post-template");
        columns.put("\"\"", "is-flex-container columns- wp-block-post-template");
        columns.put("null", "is-flex-container columns- wp-block-post-template");
        columns.put("false", "is-flex-container columns- wp-block-post-template");
        columns.put("1e400", "is-flex-container columns-INF wp-block-post-template");
        for (Map.Entry<String, String> c : columns.entrySet()) {
            assertThat(ulClasses(home(queryWith(
                            one, EMPTY, ",\"displayLayout\":{\"type\":\"flex\",\"columns\":" + c.getKey() + "}"))))
                    .as(c.getKey())
                    .startsWith(c.getValue() + " is-layout-flow");
        }
        assertThat(ulClasses(home(queryWith(one, EMPTY, ",\"displayLayout\":{\"type\":\"flex\"}"))))
                .startsWith("is-flex-container columns- wp-block-post-template is-layout-flow");
        assertThat(ulClasses(home(queryWith(one, EMPTY, ",\"displayLayout\":{\"type\":\"list\",\"columns\":3}"))))
                .startsWith("wp-block-post-template is-layout-flow");
        assertThat(ulClasses(home(queryWith(one, EMPTY, ",\"displayLayout\":{\"type\":[\"flex\"],\"columns\":2}"))))
                .startsWith("wp-block-post-template is-layout-flow");
        // the grid's column count through sanitize_title; an empty count writes nothing
        Map<String, String> counts = new java.util.LinkedHashMap<>();
        counts.put("\"3.7\"", "columns-3-7 has-native-responsive-grid wp-block-post-template");
        counts.put("\"1e1\"", "columns-1e1 has-native-responsive-grid wp-block-post-template");
        counts.put("\" 7\"", "columns-7 has-native-responsive-grid wp-block-post-template");
        counts.put("\"7abc\"", "columns-7abc has-native-responsive-grid wp-block-post-template");
        counts.put(
                "9223372036854775807", "columns-9223372036854775807 has-native-responsive-grid wp-block-post-template");
        counts.put(
                "9223372036854775808", "columns-9-2233720368548e18 has-native-responsive-grid wp-block-post-template");
        counts.put("true", "columns-1 has-native-responsive-grid wp-block-post-template");
        counts.put("[1,2]", "columns-array has-native-responsive-grid wp-block-post-template");
        counts.put("{\"a\":1}", "columns-array has-native-responsive-grid wp-block-post-template");
        counts.put("\"a\\u0000b\"", "columns-ab has-native-responsive-grid wp-block-post-template");
        counts.put("-2", "columns-2 has-native-responsive-grid wp-block-post-template");
        counts.put("\"X Y\"", "columns-x-y has-native-responsive-grid wp-block-post-template");
        counts.put("1e400", "columns-inf has-native-responsive-grid wp-block-post-template");
        for (String empty : List.of("-0", "-0.0", "0.0", "\"0\"", "\"\"", "null", "false")) {
            counts.put(empty, "wp-block-post-template");
        }
        for (Map.Entry<String, String> c : counts.entrySet()) {
            assertThat(ulClasses(home(query(
                            one,
                            "<!-- wp:post-template {\"layout\":{\"type\":\"grid\",\"columnCount\":" + c.getKey()
                                    + ",\"minimumColumnWidth\":\"12rem\"}} --><!-- /wp:post-template -->"))))
                    .as(c.getKey())
                    .startsWith(c.getValue() + " is-layout-grid");
        }
        // the responsive class needs both the count and the minimum width
        assertThat(ulClasses(home(query(
                        one,
                        "<!-- wp:post-template {\"layout\":{\"type\":\"grid\",\"columnCount\":3,"
                                + "\"minimumColumnWidth\":null}} --><!-- /wp:post-template -->"))))
                .startsWith("columns-3 wp-block-post-template is-layout-grid");
        assertThat(ulClasses(home(query(
                        one,
                        "<!-- wp:post-template {\"layout\":{\"type\":\"grid\",\"minimumColumnWidth\":\"12rem\"}} -->"
                                + "<!-- /wp:post-template -->"))))
                .startsWith("wp-block-post-template is-layout-grid");
        // a link colour
        assertThat(ulClasses(home(query(
                        one,
                        "<!-- wp:post-template {\"style\":{\"elements\":{\"link\":{\"color\":"
                                + "{\"text\":\"#f00\"}}}}} -->"
                                + "<!-- /wp:post-template -->"))))
                .startsWith("has-link-color wp-elements-1 wp-block-post-template is-layout-flow");
    }

    @Test
    void inheritListsTheMainQuery() {
        String inherit = query("{" + BASE + ",\"sticky\":\"\",\"inherit\":true}", TITLES);
        List<String> homePosts =
                List.of("charlie", "kilo", "classic", "mike", "juliet", "india", "hotel", "echo", "delta", "bravo");
        // the home page's first page, with the sticky class
        String first = render(inherit, Visit.anonymous(home(homePosts, "/", Map.of())));
        assertThat(first)
                .startsWith(QUERY_DIV
                        + UL
                        + li("charlie", "format-standard sticky hentry category-uncategorized tag-cars", "Charlie")
                        + li("kilo", "format-standard hentry category-uncategorized", "Kilo"))
                .contains("<li class=\"" + classes("juliet", "format-standard hentry category-uncategorized")
                        + "\"></li>")
                .contains(li(
                        "echo",
                        "format-standard post-password-required hentry category-uncategorized",
                        "Protected: Echo"))
                .contains(li("delta", "format-aside hentry category-zeta post_format-post-format-aside", "Delta"))
                .endsWith(li("bravo", "format-standard hentry category-europe tag-cars tag-paint", "Bravo")
                        + "</ul></div>");
        assertThat(count(first, "<li ")).isEqualTo(10);
        // its second page: no sticky class there
        MainQuery second = main(
                List.of(site.post("charlie"), site.post("alpha")),
                Set.of("is_home", "is_front_page", "is_paged"),
                2,
                "/?paged=2");
        assertThat(render(inherit, Visit.anonymous(second)))
                .isEqualTo(QUERY_DIV + UL
                        + li("charlie", "format-standard hentry category-uncategorized tag-cars", "Charlie")
                        + li("alpha", "format-standard hentry category-news tag-cars tag-food tag-paint", "Alpha")
                        + "</ul></div>");
        // a category archive lists what its query found (News and its child's post), no sticky class
        MainQuery news = new MainQuery(
                List.of(site.post("bravo"), site.post("charlie")),
                2,
                1,
                0,
                0,
                Set.of("is_archive", "is_category"),
                Optional.of(new Queried.Term(site.terms().get("news").id(), "category")),
                Map.of(),
                Optional.of(site.post("bravo")),
                "/?cat=" + term("news"),
                Map.of("cat", term("news")));
        assertThat(render(inherit, Visit.anonymous(news)))
                .isEqualTo(QUERY_DIV + UL
                        + li("bravo", "format-standard hentry category-europe tag-cars tag-paint", "Bravo")
                        + li("charlie", "format-standard hentry category-uncategorized tag-cars", "Charlie")
                        + "</ul></div>");
        // a single post lists itself
        assertThat(render(inherit, Visit.anonymous(TestMainQueries.singular(site.post("alpha")))))
                .isEqualTo(QUERY_DIV + UL
                        + li("alpha", "format-standard hentry category-news tag-cars tag-food tag-paint", "Alpha")
                        + "</ul></div>");
    }

    @Test
    void globalPostFollowsEachItem() {
        // each item's title and reading time are its own post's
        String html = home(query(
                "{" + BASE + ",\"perPage\":4,\"sticky\":\"ignore\"}",
                "<!-- wp:post-template --><!-- wp:post-title /--><!-- wp:post-time-to-read /-->"
                        + "<!-- /wp:post-template -->"));
        String minutes = "<div class=\"wp-block-post-time-to-read\">1–2 minutes</div>";
        assertThat(html)
                .isEqualTo(QUERY_DIV + UL
                        + "<li class=\"" + classes("kilo", "format-standard hentry category-uncategorized") + "\">"
                        + "<h2 class=\"wp-block-post-title\">Kilo</h2>" + minutes + "</li>"
                        + "<li class=\"" + classes("classic", "format-standard hentry category-uncategorized") + "\">"
                        + "<h2 class=\"wp-block-post-title\">Classic</h2>" + minutes + "</li>"
                        + "<li class=\"" + classes("mike", "format-standard hentry category-uncategorized") + "\">"
                        + "<h2 class=\"wp-block-post-title\">Mike</h2>" + minutes + "</li>"
                        + "<li class=\"" + classes("juliet", "format-standard hentry category-uncategorized") + "\">"
                        + minutes + "</li>"
                        + "</ul></div>");
    }

    @Test
    void mainQueryUntouched() {
        PostSnapshot kilo = site.post("kilo");
        MainQuery main = home(List.of("kilo", "classic", "mike"), "/", Map.of());
        String inheritQuery = query("{" + BASE + ",\"sticky\":\"ignore\",\"inherit\":true}", TITLES);
        // inside the main loop's item for Kilo: the global post, in_the_loop() and the post data stay Kilo's
        List<String> seen = new ArrayList<>();
        CoreRenders.inRequest(scope -> {
            queries.set(main);
            return renders.withLoopPost(kilo.renderPost(), LoopItem.mainLoop(), () -> {
                String html = pipeline.doBlocks(inheritQuery, context(Optional.of(kilo.renderPost()), 0));
                seen.add(scope.currentPost().map(post -> post.id().value()).orElse(0L) + " " + scope.inTheLoop() + " "
                        + scope.loopItem().orElseThrow().equals(LoopItem.mainLoop()));
                seen.add(chains.getTheContent());
                return html;
            });
        });
        assertThat(seen).containsExactly(kilo.id().value() + " true true", "<p>Content of Kilo.</p>");
        // outside the main loop: the global post is the one before, and the loop is not running afterwards
        seen.clear();
        CoreRenders.inRequest(scope -> {
            queries.set(main);
            long before = scope.currentPost().map(post -> post.id().value()).orElse(0L);
            String html = pipeline.doBlocks(inheritQuery, context(Optional.empty(), 0));
            seen.add(before + " "
                    + scope.currentPost().map(post -> post.id().value()).orElse(0L) + " " + scope.inTheLoop() + " "
                    + scope.loopItem().isPresent());
            seen.add(chains.getTheContent());
            return html;
        });
        // after the loop the post data is the main query's first post, as wp_reset_postdata() leaves it
        assertThat(seen)
                .containsExactly(
                        kilo.id().value() + " " + kilo.id().value() + " false false", "<p>Content of Kilo.</p>");
    }

    @Test
    void itemsResetToTheQueryThatSetThemUp() {
        // an inner custom loop in each item resets the post data: inside the main loop to the main loop's post, outside
        // it to the inherit item's own post (WordPress: clone and main query)
        PostSnapshot kilo = site.post("kilo");
        MainQuery main = home(List.of("classic", "mike"), "/", Map.of());
        String markup = query(
                "{" + BASE + ",\"sticky\":\"ignore\",\"inherit\":true}",
                "<!-- wp:post-template -->"
                        + query("{" + BASE + ",\"perPage\":1,\"sticky\":\"ignore\"}", TITLES)
                        + "<!-- wp:post-content /--><!-- /wp:post-template -->");
        String inLoop = CoreRenders.inRequest(scope -> {
                    queries.set(main);
                    return renders.withLoopPost(
                            kilo.renderPost(),
                            LoopItem.mainLoop(),
                            () -> pipeline.doBlocks(markup, context(Optional.of(kilo.renderPost()), 0)));
                })
                .html();
        assertThat(count(inLoop, "<p>Content of Kilo.</p>")).isEqualTo(2);
        assertThat(inLoop).doesNotContain("<p>Content of Classic.</p>", "<p>Content of Mike.</p>");
        String outside = CoreRenders.inRequest(scope -> {
                    queries.set(main);
                    return pipeline.doBlocks(markup, context(Optional.empty(), 0));
                })
                .html();
        assertThat(outside).contains("<p>Content of Classic.</p>", "<p>Content of Mike.</p>");
        assertThat(outside).doesNotContain("<p>Content of Kilo.</p>");
    }

    @Test
    void enhancedPaginationKeysTheItems() {
        // the key before the class, on a later page
        String html = render(
                queryWith("{" + BASE + ",\"sticky\":\"ignore\"}", TITLES, ",\"enhancedPagination\":true")
                        .replace("\"queryId\":1", "\"queryId\":7"),
                Visit.anonymous(home(List.of("kilo"), "/?query-7-page=2", Map.of("query-7-page", "2"))));
        assertThat(html)
                .contains("<li data-wp-key=\"post-template-item-" + id("juliet") + "\" class=\""
                        + classes("juliet", "format-standard hentry category-uncategorized") + "\"></li>")
                .contains("<li data-wp-key=\"post-template-item-" + id("hotel") + "\" class=\""
                        + classes("hotel", "format-standard hentry category-uncategorized")
                        + "\"><h2 class=\"wp-block-post-title\">Hotel</h2></li>");
        // without a queryId too; "1" counts as true, 0 and a text that is no boolean do not
        String one = "{" + BASE + ",\"perPage\":1,\"sticky\":\"ignore\"}";
        assertThat(home(queryWith(one, EMPTY, ",\"enhancedPagination\":true").replace("\"queryId\":1,", "")))
                .contains("<li data-wp-key=\"post-template-item-" + id("kilo") + "\" class=\"");
        assertThat(home(queryWith(one, EMPTY, ",\"enhancedPagination\":\"1\"")))
                .contains("<li data-wp-key=\"post-template-item-" + id("kilo") + "\" class=\"");
        for (String no : List.of("0", "\"3.7\"", "9223372036854775807", "[1,2]", "\"a\\u0000b\"", "\"0\"", "null")) {
            assertThat(home(queryWith(one, EMPTY, ",\"enhancedPagination\":" + no)))
                    .as(no)
                    .contains("<li class=\"" + classes("kilo", "format-standard hentry category-uncategorized"));
        }
    }

    @Test
    void postClassesAsWordPressWritesThem() throws Exception {
        String all = "{" + BASE + ",\"perPage\":20,\"sticky\":\"ignore\"}";
        // terms by name; a slug of non-ASCII letters, a numeric one and one like 1e3 give the term's id
        TermSnapshot cafe = fixtures.category("Café", 0);
        TermSnapshot japan = fixtures.category("日本", 0);
        TermSnapshot expo = fixtures.category("1e3", 0);
        TermSnapshot year = fixtures.term("post_tag", "2024", 0);
        TermSnapshot dotted = fixtures.term("post_tag", "3.5", 0);
        TermSnapshot umlaut = fixtures.term("post_tag", "Ünï", 0);
        TermSnapshot hex = fixtures.term("post_tag", "0x1A", 0);
        fixtures.terms(site.post("kilo"), "category", cafe.id(), japan.id(), expo.id());
        fixtures.terms(site.post("kilo"), "post_tag", year.id(), dotted.id(), umlaut.id(), hex.id());
        assertThat(home(query("{" + BASE + ",\"perPage\":1,\"sticky\":\"ignore\"}", EMPTY)))
                .contains("<li class=\""
                        + classes(
                                "kilo",
                                "format-standard hentry category-" + expo.id().value() + " category-cafe category-"
                                        + japan.id().value() + " tag-0x1a tag-"
                                        + year.id().value() + " tag-3-5 tag-uni")
                        + "\"></li>");
        // pages have no format and no terms
        assertThat(home(query(
                        "{" + BASE + ",\"perPage\":20,\"postType\":\"page\",\"orderBy\":\"title\",\"order\":\"asc\"}",
                        EMPTY)))
                .contains("<li class=\"wp-block-post post-" + id("childa") + " page type-page status-publish hentry\">")
                .contains(
                        "<li class=\"wp-block-post post-" + id("parent") + " page type-page status-publish hentry\">");
        // a featured image counts only with the theme's support, never past a required password
        MediaSnapshot pic = fixtures.image(PostFixtures.MAIN, "pic.jpg", 4, 4, "");
        fixtures.thumbnail(site.post("hotel"), pic.post().id().value());
        fixtures.thumbnail(site.post("echo"), pic.post().id().value());
        String hotelThumb = "format-standard has-post-thumbnail hentry category-uncategorized";
        assertThat(home(query(all, EMPTY)))
                .contains("<li class=\"" + classes("hotel", "format-standard hentry category-uncategorized") + "\">");
        theme.thumbnails(true);
        String locked = home(query(all, EMPTY));
        assertThat(locked)
                .contains("<li class=\"" + classes("hotel", hotelThumb) + "\">")
                .contains("<li class=\""
                        + classes("echo", "format-standard post-password-required hentry" + " category-uncategorized")
                        + "\">");
        String unlocked = render(query(all, EMPTY), new Visit(Optional.empty(), Optional.of(homeMain()), id("echo")));
        assertThat(unlocked)
                .contains("<li class=\""
                        + classes(
                                "echo",
                                "format-standard post-password-protected"
                                        + " has-post-thumbnail hentry category-uncategorized")
                        + "\">");
        // the cookie for another post unlocks nothing here
        assertThat(render(query(all, EMPTY), new Visit(Optional.empty(), Optional.of(homeMain()), id("hotel"))))
                .contains("<li class=\""
                        + classes("echo", "format-standard post-password-required hentry" + " category-uncategorized")
                        + "\">");
        // a thumbnail id naming no attachment still counts
        fixtures.thumbnail(site.post("mike"), 999_999);
        assertThat(home(query(all, EMPTY))).contains("<li class=\"" + classes("mike", hotelThumb) + "\">");
        // an attachment page: an attachment's classes, even with the theme's support
        PostSnapshot[] read = new PostSnapshot[1];
        CoreRenders.inRequest(scope -> {
            read[0] = scope.post(pic.post().id()).orElse(null);
            return "";
        });
        PostSnapshot attachment = read[0];
        assertThat(attachment).isNotNull();
        MainQuery page = new MainQuery(
                List.of(attachment),
                1,
                0,
                0,
                0,
                Set.of("is_single", "is_singular", "is_attachment"),
                Optional.of(new Queried.Post(attachment)),
                Map.of(),
                Optional.of(attachment),
                "/?attachment_id=" + attachment.id().value(),
                Map.of("attachment_id", Long.toString(attachment.id().value())));
        assertThat(render(query("{" + BASE + ",\"inherit\":true}", TITLES), Visit.anonymous(page)))
                .isEqualTo(QUERY_DIV + UL + "<li class=\"wp-block-post post-"
                        + attachment.id().value()
                        + " attachment type-attachment status-inherit hentry\"><h2 class=\"wp-block-post-title\">"
                        + attachment.title() + "</h2></li></ul></div>");
        // on that page a post titled like the attachment has no thumbnail class, while another post keeps it
        PostSnapshot namesake = fixtures.create(PostFixtures.post(attachment.title(), "<p>Namesake.</p>")
                .dateGmt(java.time.Instant.parse("2026-12-10T10:00:00Z")));
        fixtures.thumbnail(namesake, pic.post().id().value());
        fixtures.thumbnail(site.post("kilo"), pic.post().id().value());
        assertThat(render(query("{" + BASE + ",\"perPage\":2,\"sticky\":\"ignore\"}", EMPTY), Visit.anonymous(page)))
                .isEqualTo(QUERY_DIV + UL + "<li class=\"wp-block-post post-"
                        + namesake.id().value()
                        + " post type-post status-publish format-standard hentry category-uncategorized\"></li>"
                        + "<li class=\""
                        + classes(
                                "kilo",
                                "format-standard has-post-thumbnail hentry category-"
                                        + expo.id().value()
                                        + " category-cafe category-"
                                        + japan.id().value() + " tag-0x1a tag-"
                                        + year.id().value() + " tag-3-5 tag-uni")
                        + "\"></li></ul></div>");
        // php: on the page of an attachment titled like a listed attachment's type, that attachment names it through
        // its post_mime_type and has no thumbnail class; titled like another type, it keeps the class
        MediaSnapshot listed = fixtures.image(PostFixtures.MAIN, "listed.jpg", 4, 4, "");
        MediaSnapshot titled = fixtures.image(PostFixtures.MAIN, "titled.jpg", 4, 4, "");
        PostSnapshot listedPost = listed.post();
        fixtures.thumbnail(listedPost, pic.post().id().value());
        for (String type : List.of("image/jpeg", "image/gif")) {
            assertThat(Jdbc.update(
                            dataSource,
                            "update qw_post set title = ? where id = ?",
                            type,
                            titled.post().id().value()))
                    .isEqualTo(1);
            PostSnapshot[] both = new PostSnapshot[2];
            CoreRenders.inRequest(scope -> {
                both[0] = scope.post(titled.post().id()).orElse(null);
                both[1] = scope.post(listedPost.id()).orElse(null);
                return "";
            });
            MainQuery typePage = new MainQuery(
                    List.of(both[1]),
                    1,
                    0,
                    0,
                    0,
                    Set.of("is_single", "is_singular", "is_attachment"),
                    Optional.of(new Queried.Post(both[0])),
                    Map.of(),
                    Optional.of(both[0]),
                    "/?attachment_id=" + both[0].id().value(),
                    Map.of("attachment_id", Long.toString(both[0].id().value())));
            assertThat(render(query("{" + BASE + ",\"inherit\":true}", EMPTY), Visit.anonymous(typePage)))
                    .as(type)
                    .isEqualTo(QUERY_DIV + UL + "<li class=\"wp-block-post post-"
                            + listedPost.id().value()
                            + " attachment type-attachment status-inherit"
                            + (type.equals("image/jpeg") ? "" : " has-post-thumbnail") + " hentry\"></li></ul></div>");
        }
        // a custom query of attachments finds none: their status is not published
        assertThat(home(query("{" + BASE + ",\"postType\":\"attachment\",\"sticky\":\"ignore\"}", EMPTY)))
                .isEqualTo(QUERY_DIV + "</div>");
    }

    @Test
    void everyPublicTaxonomyWritesItsClassesAndNoOtherDoes() throws Exception {
        // a public taxonomy that is not publicly queryable and not in REST writes its term's class for a visitor, on
        // the home page and on a category archive; one that is not public writes none, though queryable and in REST
        TermSnapshot genre = fixtures.term("genre", "Genre Term", 0);
        TermSnapshot ledger = fixtures.term("ledger", "Ledger Term", 0);
        fixtures.terms(site.post("kilo"), "genre", genre.id());
        fixtures.terms(site.post("kilo"), "ledger", ledger.id());
        String kilo = "<li class=\"" + classes("kilo", "format-standard hentry category-uncategorized genre-genre-term")
                + "\"></li>";
        String one = "{" + BASE + ",\"perPage\":1,\"sticky\":\"ignore\"}";
        assertThat(home(query(one, EMPTY))).contains(kilo);
        MainQuery news = new MainQuery(
                List.of(site.post("alpha")),
                1,
                1,
                0,
                0,
                Set.of("is_archive", "is_category"),
                Optional.of(new Queried.Term(site.terms().get("news").id(), "category")),
                Map.of(),
                Optional.of(site.post("alpha")),
                "/?cat=" + term("news"),
                Map.of("cat", term("news")));
        assertThat(render(query(one, EMPTY), Visit.anonymous(news))).contains(kilo);
    }

    /**
     * A paragraph whose content is bound to the post data keeps its saved text in every item: block bindings are not
     * processed (blocks-render D50), where WordPress writes each item's value in its place.
     */
    @Test
    void aBoundParagraphKeepsItsSavedText() {
        String bound = "<!-- wp:post-template --><!-- wp:paragraph {\"metadata\":{\"bindings\":{\"content\":"
                + "{\"source\":\"core/post-data\",\"args\":{\"field\":\"date\"}}}}} --><p>Saved</p><!-- /wp:paragraph -->"
                + "<!-- /wp:post-template -->";
        String html = home(query("{" + BASE + ",\"sticky\":\"ignore\"}", bound));
        String saved = "<p class=\"wp-block-paragraph\">Saved</p>";
        assertThat(html)
                .isEqualTo(QUERY_DIV + UL
                        + "<li class=\"" + classes("kilo", "format-standard hentry category-uncategorized") + "\">"
                        + saved + "</li>"
                        + "<li class=\"" + classes("classic", "format-standard hentry category-uncategorized") + "\">"
                        + saved + "</li>"
                        + "<li class=\"" + classes("mike", "format-standard hentry category-uncategorized") + "\">"
                        + saved + "</li>"
                        + "</ul></div>");
    }

    @Test
    void aQueryThatIsNotInteractiveQueuesNoQueryStyle() {
        String one = "{" + BASE + ",\"perPage\":1,\"sticky\":\"ignore\"}";
        String plain = query(one, TITLES);
        String interactive = queryWith(one, TITLES, ",\"enhancedPagination\":true");
        assertThat(styles(plain)).containsExactly("wp-block-post-title", "wp-block-post-template");
        assertThat(styles("<!-- wp:query {\"queryId\":1} --><div class=\"wp-block-query\"><p>x</p></div>"
                        + "<!-- /wp:query -->"))
                .isEmpty();
        // an interactive Query queues it, and a plain one after or before it leaves it queued
        assertThat(styles(interactive)).contains("wp-block-query");
        assertThat(styles(interactive + plain)).contains("wp-block-query");
        assertThat(styles(plain + interactive)).contains("wp-block-query");
    }

    // ---- helpers

    /** The style handles {@code markup} queues on the home page. */
    private List<String> styles(String markup) {
        return CoreRenders.inRequest(scope -> {
                    queries.set(homeMain());
                    return pipeline.doBlocks(markup, context(Optional.empty(), 0));
                })
                .styles();
    }

    private long id(String key) {
        return site.post(key).id().value();
    }

    private String term(String key) {
        return Long.toString(site.terms().get(key).id().value());
    }

    /** {@code get_post_class('wp-block-post')} of a post: its id, type and status, then {@code rest}. */
    private String classes(String key, String rest) {
        return "wp-block-post post-" + id(key) + " post type-post status-publish " + rest;
    }

    /** An item holding only a post-title of {@code title}. */
    private String li(String key, String rest, String title) {
        return "<li class=\"" + classes(key, rest) + "\"><h2 class=\"wp-block-post-title\">" + title + "</h2></li>";
    }

    static String query(String query, String inner) {
        return queryWith(query, inner, "");
    }

    /** A query block of query id 1 with {@code query}, the {@code more} attributes and {@code inner} inside. */
    static String queryWith(String query, String inner, String more) {
        return "<!-- wp:query {\"queryId\":1,\"query\":" + query + more + "} --><div class=\"wp-block-query\">" + inner
                + "</div><!-- /wp:query -->";
    }

    /** The class attribute of the first {@code <ul>}. */
    private static String ulClasses(String html) {
        int at = html.indexOf("<ul class=\"");
        if (at < 0) {
            return "";
        }
        int start = at + "<ul class=\"".length();
        return html.substring(start, html.indexOf('"', start));
    }

    private MainQuery homeMain() {
        return home(List.of("kilo", "classic", "mike"), "/", Map.of());
    }

    /** {@code markup} on the home page's first page, for a visitor. */
    private String home(String markup) {
        return render(markup, Visit.anonymous(homeMain()));
    }

    private MainQuery home(List<String> keys, String uri, Map<String, Object> get) {
        List<PostSnapshot> found = keys.stream().map(site::post).toList();
        return new MainQuery(
                found,
                11,
                2,
                0,
                0,
                Set.of("is_home", "is_front_page"),
                Optional.empty(),
                Map.of(),
                found.stream().findFirst(),
                uri,
                get);
    }

    private static MainQuery main(List<PostSnapshot> found, Set<String> conditionals, int paged, String uri) {
        return new MainQuery(
                found,
                found.size(),
                found.isEmpty() ? 0 : 2,
                paged,
                0,
                conditionals,
                Optional.empty(),
                Map.of("paged", Integer.toString(paged)),
                found.stream().findFirst(),
                uri,
                Map.of("paged", Integer.toString(paged)));
    }

    private String render(String markup, Visit visit) {
        return CoreRenders.inRequest(scope -> {
                    visit.user()
                            .ifPresent(user -> Arc.container()
                                    .instance(CurrentIdentityAssociation.class)
                                    .get()
                                    .setIdentity(identity(user)));
                    visit.main().ifPresent(queries::set);
                    Optional<RenderPost> global =
                            visit.main().flatMap(MainQuery::globalPost).map(PostSnapshot::renderPost);
                    return pipeline.doBlocks(markup, context(global, visit.given()));
                })
                .html();
    }

    /** A front-end render's context: the main site, its global post, and the post whose password was given. */
    private static RenderContext context(Optional<RenderPost> post, long given) {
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
                return id.value() == given;
            }
        };
    }

    /** The identity a logged-in user's request has. */
    static QuarkusSecurityIdentity identity(UserId user) {
        String subject = "user-" + user.value();
        return QuarkusSecurityIdentity.builder()
                .setPrincipal(new QuarkusPrincipal(subject))
                .addAttribute(QuarkWordPrincipal.ATTRIBUTE, new QuarkWordPrincipal(user, subject))
                .build();
    }

    static int count(String text, String part) {
        int n = 0;
        for (int at = text.indexOf(part); at >= 0; at = text.indexOf(part, at + part.length())) {
            n++;
        }
        return n;
    }
}
