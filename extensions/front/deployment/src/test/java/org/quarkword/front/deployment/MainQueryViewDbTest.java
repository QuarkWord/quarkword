package org.quarkword.front.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.test.QuarkusExtensionTest;
import io.restassured.RestAssured;
import io.restassured.specification.RequestSpecification;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.blocks.BlockRenderContext;
import org.quarkword.blocks.BlockRenderer;
import org.quarkword.blocks.BlockType;
import org.quarkword.blocks.BlockTypeProvider;
import org.quarkword.blocksrender.MainQuery;
import org.quarkword.blocksrender.MainQueryView;
import org.quarkword.blocksrender.Queried;
import org.quarkword.blocksrender.RenderScope;
import org.quarkword.blocksrender.runtime.Pipeline;
import org.quarkword.core.PostId;
import org.quarkword.core.RenderContext;
import org.quarkword.core.SiteContext;
import org.quarkword.core.SiteId;
import org.quarkword.core.TermId;
import org.quarkword.core.UserId;
import org.quarkword.front.FrontAnswer;
import org.quarkword.front.FrontRenderer;
import org.quarkword.front.FrontRequest;
import org.quarkword.front.Viewer;
import org.quarkword.posts.PostSnapshot;
import org.quarkword.taxonomy.Taxonomy;

/**
 * The main-query view the front end fills for the block renderers, over HTTP on both databases: a page renders a probe
 * block that prints what it reads (the main query, its conditional tags by WordPress name, the queried object, the
 * query string as {@code $_GET}, the global post and the top-level block context, {@code get_pagenum_link}, the login
 * URL and the invalid-password notice), and a REST resource renders the same block with no main query. The cast
 * follows the fixture of the WordPress runs (published posts, a sticky one, a protected one, a private one, a draft, a
 * scheduled one, a page, a News category with a child category, an author); the expected values are those php runs of
 * WordPress 7.1.3 with plain permalinks, their post, term and user ids mapped to this cast's and their host to the
 * test's.
 */
class MainQueryViewDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = FrontApp.withBlocksRender(
            MainQueryViewDbTest.class,
            Types.class,
            Probe.class,
            ProbePage.class,
            RestProbe.class,
            Genre.class,
            Topic.class);

    /** A public custom taxonomy on posts, as the WordPress runs register {@code genre}. */
    @Taxonomy(key = "genre", objectTypes = "post")
    static final class Genre {}

    /** A public hierarchical custom taxonomy on posts, with query variable {@code topic}. */
    @Taxonomy(key = "topic", objectTypes = "post", hierarchical = true)
    static final class Topic {}

    static final ObjectMapper JSON = new ObjectMapper();

    /** The probe block. */
    static final String BLOCK = "<!-- wp:qw-test/main-query /-->";

    @Inject
    @DataSource("quarkword")
    AgroalDataSource dataSource;

    static String host;
    static String home;
    static Cast cast;
    static long tag;
    static long genre;
    static long tech;
    static long java;

    /** The cast's ids by the names the WordPress fixture gives them. */
    record Cast(
            long alpha,
            long bravo,
            long charlie,
            long delta,
            long echo,
            long hotel,
            long india,
            long juliet,
            long mike,
            long classic,
            long kilo,
            long parent,
            long other,
            long foxtrot,
            long news,
            long europe,
            long bob,
            long carol,
            long aside) {}

    @ApplicationScoped
    public static class Types implements BlockTypeProvider {
        @Override
        public List<BlockType> blockTypes() {
            return List.of(BlockType.builder("qw-test/main-query").build());
        }
    }

    /** Prints what a block reads of the request, as JSON. */
    @ApplicationScoped
    public static class Probe implements BlockRenderer {

        @Inject
        RenderScope scope;

        @Inject
        MainQueryView view;

        @Override
        public String blockName() {
            return "qw-test/main-query";
        }

        @Override
        public String render(BlockRenderContext context) {
            ObjectNode out = JSON.createObjectNode();
            Optional<MainQuery> main = scope.mainQuery();
            out.put("hasMainQuery", main.isPresent());
            main.ifPresent(query -> {
                ArrayNode conditionals = out.putArray("conditionals");
                query.conditionals().stream().sorted().forEach(conditionals::add);
                out.put("paged", query.paged());
                out.put("page", query.page());
                out.put("found", query.found());
                out.put("maxPages", query.maxPages());
                ArrayNode posts = out.putArray("posts");
                query.posts().forEach(post -> posts.add(post.id().value()));
                query.queried().ifPresent(queried -> out.set("queried", queried(queried)));
                query.globalPost()
                        .ifPresent(post -> out.put("globalPost", post.id().value()));
                out.put("requestUri", query.requestUri());
                out.set("get", JSON.valueToTree(query.get()));
                out.put("cat", query.queryVar("cat").orElse(""));
                out.set("vars", JSON.valueToTree(query.queryVars()));
                out.put(
                        "invalid",
                        query.globalPost()
                                .map(PostSnapshot::id)
                                .map(view::passwordFormInvalid)
                                .orElse(false));
            });
            context.postId().ifPresent(id -> out.put("postId", id));
            out.put("pagenum1", view.pagenumLink(1));
            out.put("pagenum2", view.pagenumLink(2));
            out.put("login", view.loginUrl());
            // the login/out block's current address: the request's scheme and host, then its slashed request URI
            out.put("logout", view.logoutUrl("http://example.org" + view.requestUri()));
            return out.toString();
        }

        private static ObjectNode queried(Queried queried) {
            ObjectNode node = JSON.createObjectNode();
            switch (queried) {
                case Queried.Post post -> node.put("post", post.post().id().value());
                case Queried.Term term -> node.put("term", term.term().value()).put("taxonomy", term.taxonomy());
                case Queried.Author author -> node.put("author", author.user().value());
                case Queried.PostType type -> node.put("postType", type.postType());
            }
            return node;
        }
    }

    /** A theme's page: the probe block rendered at the top of the page, with no post of its own. */
    @ApplicationScoped
    public static class ProbePage implements FrontRenderer {

        @Inject
        Pipeline pipeline;

        @Inject
        SiteContext site;

        @Override
        public FrontAnswer render(FrontRequest request, Viewer viewer, PasswordState password) {
            SiteId id = site.siteId();
            RenderContext context = () -> id;
            return new FrontAnswer(
                    200,
                    Map.of("Content-Type", List.of("application/json")),
                    pipeline.doBlocks(BLOCK, context).getBytes(StandardCharsets.UTF_8));
        }
    }

    /** A REST resource rendering the probe block: no front-end page, so no main query. */
    @Path("/probe/main-query")
    @Produces(MediaType.APPLICATION_JSON)
    public static class RestProbe {

        @Inject
        Pipeline pipeline;

        @Inject
        SiteContext site;

        @GET
        public String render() {
            SiteId id = site.siteId();
            return pipeline.doBlocks(BLOCK, () -> id);
        }
    }

    @BeforeEach
    void cast() {
        if (cast != null) {
            return;
        }
        host = "localhost:" + RestAssured.port;
        home = "http://" + host;
        TestData.textOption(dataSource, TestData.MAIN, "home", home);
        TestData.textOption(dataSource, TestData.MAIN, "siteurl", home);
        TestData.textOption(dataSource, TestData.MAIN, "permalink_structure", "");
        TestData.textOption(dataSource, TestData.MAIN, "show_on_front", "posts");
        UserId bob = TestData.profile(dataSource, "Bob Editor", "bob-main-query");
        TestData.member(dataSource, TestData.MAIN, bob, "[\"editor\"]");
        TermId news = TestData.term(dataSource, TestData.MAIN, "category", "News", "news", null);
        TermId europe = TestData.term(dataSource, TestData.MAIN, "category", "Europe", "europe", news);
        TermId zeta = TestData.term(dataSource, TestData.MAIN, "category", "Zeta", "zeta", null);
        PostId alpha = post("alpha", "publish", "2025-01-05T10:00:00Z", null);
        PostId bravo = post("bravo", "publish", "2025-01-20T10:00:00Z", bob);
        PostId charlie = post("charlie", "publish", "2025-02-10T10:00:00Z", null);
        PostId delta = post("delta", "publish", "2025-03-03T10:00:00Z", null);
        PostId echo = post("echo", "publish", "2025-03-15T10:00:00Z", null);
        PostId foxtrot = post("foxtrot", "private", "2025-04-01T10:00:00Z", null);
        post("golf", "draft", "2025-04-02T10:00:00Z", null);
        PostId hotel = post("hotel", "publish", "2025-05-05T10:00:00Z", null);
        PostId india = post("india", "publish", "2025-05-20T10:00:00Z", null);
        PostId juliet = post("juliet", "publish", "2025-06-06T10:00:00Z", null);
        PostId mike = post("mike", "publish", "2025-07-07T10:00:00Z", null);
        PostId classic = post("classic", "publish", "2025-07-08T10:00:00Z", null);
        PostId kilo = post("kilo", "publish", "2026-12-03T10:00:00Z", null);
        post("lima", "future", "2027-01-01T10:00:00Z", null);
        PostId parent = TestData.post(
                dataSource, TestData.MAIN, "page", "publish", "parent-page", null, null, "2025-01-01T09:00:00Z", false);
        TestData.assign(dataSource, TestData.MAIN, alpha, news);
        TestData.assign(dataSource, TestData.MAIN, bravo, europe);
        PostId other = TestData.post(
                dataSource, TestData.MAIN, "page", "publish", "other-page", null, null, "2025-01-04T09:00:00Z", false);
        TestData.assign(dataSource, TestData.MAIN, delta, zeta);
        TermId cars = TestData.term(dataSource, TestData.MAIN, "post_tag", "Cars", "cars", null);
        for (PostId tagged : List.of(alpha, bravo, charlie)) {
            TestData.assign(dataSource, TestData.MAIN, tagged, cars);
        }
        TermId rock = TestData.term(dataSource, TestData.MAIN, "genre", "Rock", "rock", null);
        TestData.assign(dataSource, TestData.MAIN, alpha, rock);
        TestData.assign(dataSource, TestData.MAIN, bravo, rock);
        TermId techTopic = TestData.term(dataSource, TestData.MAIN, "topic", "Tech", "tech", null);
        TermId javaTopic = TestData.term(dataSource, TestData.MAIN, "topic", "Java", "java", techTopic);
        TestData.assign(dataSource, TestData.MAIN, hotel, techTopic);
        TestData.assign(dataSource, TestData.MAIN, charlie, javaTopic);
        tech = techTopic.value();
        java = javaTopic.value();
        tag = cars.value();
        genre = rock.value();
        // alice writes the posts nobody else wrote, carol writes charlie, and delta is an aside, as in the WordPress
        // fixture
        UserId alice = TestData.profile(dataSource, "alice", "alice-main-query");
        TestData.member(dataSource, TestData.MAIN, alice, "[\"administrator\"]");
        for (PostId written :
                List.of(alpha, charlie, delta, echo, foxtrot, hotel, india, juliet, mike, classic, kilo)) {
            Jdbc.update(dataSource, "update qw_post set author_id = ? where id = ?", alice.value(), written.value());
        }
        UserId carol = TestData.profile(dataSource, "Carol Author", "carol-main-query");
        TestData.member(dataSource, TestData.MAIN, carol, "[\"author\"]");
        Jdbc.update(dataSource, "update qw_post set author_id = ? where id = ?", carol.value(), charlie.value());
        TermId aside =
                TestData.term(dataSource, TestData.MAIN, "post_format", "post-format-aside", "post-format-aside", null);
        TestData.assign(dataSource, TestData.MAIN, delta, aside);
        Jdbc.update(dataSource, "update qw_post set sticky = true where id = ?", charlie.value());
        Jdbc.update(dataSource, "update qw_post set password = ? where id = ?", "pw", echo.value());
        cast = new Cast(
                alpha.value(),
                bravo.value(),
                charlie.value(),
                delta.value(),
                echo.value(),
                hotel.value(),
                india.value(),
                juliet.value(),
                mike.value(),
                classic.value(),
                kilo.value(),
                parent.value(),
                other.value(),
                foxtrot.value(),
                news.value(),
                europe.value(),
                bob.value(),
                carol.value(),
                aside.value());
    }

    private PostId post(String slug, String status, String date, UserId author) {
        return TestData.post(dataSource, TestData.MAIN, "post", status, slug, author, null, date, false);
    }

    private static RequestSpecification http() {
        return Http.at(host, null);
    }

    private static JsonNode probe(String target) throws Exception {
        return probe(http(), target);
    }

    private static JsonNode probe(RequestSpecification request, String target) throws Exception {
        io.restassured.response.Response response =
                request.urlEncodingEnabled(false).get(target);
        assertThat(response.statusCode())
                .as("status of %s (Location %s)", target, response.header("Location"))
                .isEqualTo(200);
        return JSON.readTree(response.asString());
    }

    private static List<String> strings(JsonNode array) {
        List<String> values = new ArrayList<>();
        array.forEach(value -> values.add(value.asText()));
        return values;
    }

    private static List<Long> longs(JsonNode array) {
        List<Long> values = new ArrayList<>();
        array.forEach(value -> values.add(value.asLong()));
        return values;
    }

    @Test
    void homePageTwo() throws Exception {
        TestData.siteOption(dataSource, TestData.MAIN, "posts_per_page", "3");
        try {
            JsonNode view = probe("/?paged=2");
            assertThat(view.get("hasMainQuery").asBoolean()).isTrue();
            assertThat(strings(view.get("conditionals")))
                    .containsExactlyInAnyOrder("is_home", "is_front_page", "is_paged");
            assertThat(view.get("paged").asInt()).isEqualTo(2);
            assertThat(view.get("page").asInt()).isZero();
            assertThat(view.get("found").asLong()).isEqualTo(11);
            assertThat(view.get("maxPages").asInt()).isEqualTo(4);
            assertThat(longs(view.get("posts"))).containsExactly(cast.juliet(), cast.india(), cast.hotel());
            assertThat(view.has("queried")).isFalse();
            assertThat(view.get("globalPost").asLong()).isEqualTo(cast.juliet());
            assertThat(view.get("postId").asLong()).isEqualTo(cast.juliet());
            assertThat(view.get("requestUri").asText()).isEqualTo("/?paged=2");
            assertThat(view.get("get")).isEqualTo(JSON.readTree("{\"paged\":\"2\"}"));
            assertThat(view.get("pagenum2").asText()).isEqualTo(home + "/?paged=2");
            assertThat(view.get("pagenum1").asText()).isEqualTo(home + "/");
            assertThat(view.get("login").asText()).isEqualTo(home + "/wp-login.php");
        } finally {
            TestData.dropOption(dataSource, TestData.MAIN, "posts_per_page");
        }
    }

    @Test
    void categoryArchive() throws Exception {
        JsonNode view = probe("/?cat=" + cast.news());
        assertThat(strings(view.get("conditionals"))).containsExactlyInAnyOrder("is_archive", "is_category");
        assertThat(view.get("paged").asInt()).isZero();
        assertThat(view.get("found").asLong()).isEqualTo(2);
        assertThat(view.get("maxPages").asInt()).isEqualTo(1);
        // the child category's post is listed too
        assertThat(longs(view.get("posts"))).containsExactly(cast.bravo(), cast.alpha());
        assertThat(view.get("queried"))
                .isEqualTo(JSON.readTree("{\"term\":" + cast.news() + ",\"taxonomy\":\"category\"}"));
        assertThat(view.get("cat").asText()).isEqualTo(Long.toString(cast.news()));
        assertThat(view.get("globalPost").asLong()).isEqualTo(cast.bravo());
        assertThat(view.get("pagenum2").asText()).isEqualTo(home + "/?cat=" + cast.news() + "&#038;paged=2");
        assertThat(view.get("pagenum1").asText()).isEqualTo(home + "/?cat=" + cast.news());
    }

    @Test
    void categoryArchivePageTwoOfOne() throws Exception {
        TestData.siteOption(dataSource, TestData.MAIN, "posts_per_page", "1");
        try {
            JsonNode view = probe("/?cat=" + cast.news() + "&paged=2");
            assertThat(strings(view.get("conditionals")))
                    .containsExactlyInAnyOrder("is_archive", "is_category", "is_paged");
            assertThat(view.get("paged").asInt()).isEqualTo(2);
            assertThat(view.get("found").asLong()).isEqualTo(2);
            assertThat(view.get("maxPages").asInt()).isEqualTo(2);
            assertThat(longs(view.get("posts"))).containsExactly(cast.alpha());
            assertThat(view.get("get")).isEqualTo(JSON.readTree("{\"cat\":\"" + cast.news() + "\",\"paged\":\"2\"}"));
            assertThat(view.get("pagenum2").asText()).isEqualTo(home + "/?cat=" + cast.news() + "&#038;paged=2");
            assertThat(view.get("pagenum1").asText()).isEqualTo(home + "/?cat=" + cast.news());
        } finally {
            TestData.dropOption(dataSource, TestData.MAIN, "posts_per_page");
        }
    }

    @Test
    void categoryNameArchiveListsThePostsOfChildCategories() throws Exception {
        // /category/news/ asks for category_name=news: the child category's post is listed too
        JsonNode news = probe("/?category_name=news");
        assertThat(strings(news.get("conditionals"))).containsExactlyInAnyOrder("is_archive", "is_category");
        assertThat(news.get("found").asLong()).isEqualTo(2);
        assertThat(news.get("maxPages").asInt()).isEqualTo(1);
        assertThat(longs(news.get("posts"))).containsExactly(cast.bravo(), cast.alpha());
        assertThat(news.get("queried"))
                .isEqualTo(JSON.readTree("{\"term\":" + cast.news() + ",\"taxonomy\":\"category\"}"));

        // a path names its last segment, which lists that category and its own children
        JsonNode path = probe("/?category_name=news/europe");
        assertThat(longs(path.get("posts"))).containsExactly(cast.bravo());
        assertThat(path.get("queried"))
                .isEqualTo(JSON.readTree("{\"term\":" + cast.europe() + ",\"taxonomy\":\"category\"}"));

        // any of the listed categories, each with its children
        JsonNode list = probe("/?category_name=zeta,news");
        assertThat(list.get("found").asLong()).isEqualTo(3);
        assertThat(longs(list.get("posts"))).containsExactly(cast.delta(), cast.bravo(), cast.alpha());

        // the same list by id
        JsonNode byId = probe("/?cat=" + cast.news());
        assertThat(longs(byId.get("posts"))).containsExactly(cast.bravo(), cast.alpha());
    }

    @Test
    void categoryNameArchiveCountsAndPagesThePostsOfChildCategories() throws Exception {
        TestData.siteOption(dataSource, TestData.MAIN, "posts_per_page", "1");
        try {
            JsonNode first = probe("/?category_name=news");
            assertThat(first.get("found").asLong()).isEqualTo(2);
            assertThat(first.get("maxPages").asInt()).isEqualTo(2);
            assertThat(longs(first.get("posts"))).containsExactly(cast.bravo());
            JsonNode second = probe("/?category_name=news&paged=2");
            assertThat(strings(second.get("conditionals")))
                    .containsExactlyInAnyOrder("is_archive", "is_category", "is_paged");
            assertThat(second.get("found").asLong()).isEqualTo(2);
            assertThat(longs(second.get("posts"))).containsExactly(cast.alpha());
        } finally {
            TestData.dropOption(dataSource, TestData.MAIN, "posts_per_page");
        }
    }

    @Test
    void hierarchicalCustomTaxonomyArchiveListsThePostsOfChildTerms() throws Exception {
        for (String target : List.of("/?topic=tech", "/?taxonomy=topic&term=tech")) {
            JsonNode view = probe(target);
            assertThat(strings(view.get("conditionals"))).as(target).containsExactlyInAnyOrder("is_archive", "is_tax");
            assertThat(view.get("found").asLong()).as(target).isEqualTo(2);
            assertThat(longs(view.get("posts"))).as(target).containsExactly(cast.hotel(), cast.charlie());
            assertThat(view.get("queried"))
                    .as(target)
                    .isEqualTo(JSON.readTree("{\"term\":" + tech + ",\"taxonomy\":\"topic\"}"));
        }
        assertThat(longs(probe("/?topic=java").get("posts"))).containsExactly(cast.charlie());
        // a flat taxonomy has no children: the tag archive lists its own posts only
        assertThat(longs(probe("/?tag=cars").get("posts"))).containsExactly(cast.charlie(), cast.bravo(), cast.alpha());
    }

    @Test
    void queryPageKeyIsRaw() throws Exception {
        String query = "query-1-page=abc&query-2-page%5B%5D=1&query-3-page=99999999999999999999";
        JsonNode view = probe("/?" + query);
        assertThat(strings(view.get("conditionals"))).containsExactlyInAnyOrder("is_home", "is_front_page");
        assertThat(view.get("found").asLong()).isEqualTo(11);
        assertThat(view.get("maxPages").asInt()).isEqualTo(2);
        // the sticky post first on the first page
        assertThat(longs(view.get("posts")))
                .containsExactly(
                        cast.charlie(),
                        cast.kilo(),
                        cast.classic(),
                        cast.mike(),
                        cast.juliet(),
                        cast.india(),
                        cast.hotel(),
                        cast.echo(),
                        cast.delta(),
                        cast.bravo());
        assertThat(view.get("globalPost").asLong()).isEqualTo(cast.charlie());
        assertThat(view.get("requestUri").asText()).isEqualTo("/?" + query);
        // PHP's list ["1"] is the map {"0":"1"} here
        assertThat(view.get("get"))
                .isEqualTo(JSON.readTree("{\"query-1-page\":\"abc\",\"query-2-page\":{\"0\":\"1\"},"
                        + "\"query-3-page\":\"99999999999999999999\"}"));
        assertThat(view.get("pagenum2").asText())
                .isEqualTo(home + "/?query-1-page=abc&#038;query-2-page%5B0%5D=1&#038;query-3-page=99999999999999999999"
                        + "&#038;paged=2");
        assertThat(view.get("pagenum1").asText())
                .isEqualTo(
                        home + "/?query-1-page=abc&#038;query-2-page%5B0%5D=1&#038;query-3-page=99999999999999999999");
    }

    @Test
    void singularGlobalPost() throws Exception {
        JsonNode view = probe("/?p=" + cast.alpha());
        assertThat(strings(view.get("conditionals"))).containsExactlyInAnyOrder("is_singular", "is_single");
        assertThat(view.get("found").asLong()).isEqualTo(1);
        assertThat(view.get("maxPages").asInt()).isZero();
        assertThat(longs(view.get("posts"))).containsExactly(cast.alpha());
        assertThat(view.get("queried")).isEqualTo(JSON.readTree("{\"post\":" + cast.alpha() + "}"));
        assertThat(view.get("globalPost").asLong()).isEqualTo(cast.alpha());
        assertThat(view.get("postId").asLong()).isEqualTo(cast.alpha());
        assertThat(view.get("pagenum2").asText()).isEqualTo(home + "/?p=" + cast.alpha() + "&#038;paged=2");
        assertThat(view.get("pagenum1").asText()).isEqualTo(home + "/?p=" + cast.alpha());
    }

    @Test
    void logoutUrl() throws Exception {
        JsonNode view = probe("/?p=" + cast.alpha() + "&x=%3Ca%3E");
        // wp_logout_url(current address) without its nonce, as the login/out block writes it before esc_url
        assertThat(view.get("logout").asText())
                .isEqualTo(home + "/wp-login.php?action=logout&redirect_to=http%3A%2F%2Fexample.org%2F%3Fp%3D"
                        + cast.alpha() + "%26x%3D%253Ca%253E");
    }

    @Test
    void pageAndAuthorArchive() throws Exception {
        JsonNode page = probe("/?page_id=" + cast.parent());
        assertThat(strings(page.get("conditionals"))).containsExactlyInAnyOrder("is_singular", "is_page");
        assertThat(page.get("queried")).isEqualTo(JSON.readTree("{\"post\":" + cast.parent() + "}"));
        assertThat(page.get("maxPages").asInt()).isZero();

        JsonNode author = probe("/?author=" + cast.bob());
        assertThat(strings(author.get("conditionals"))).containsExactlyInAnyOrder("is_archive", "is_author");
        assertThat(author.get("queried")).isEqualTo(JSON.readTree("{\"author\":" + cast.bob() + "}"));
        assertThat(longs(author.get("posts"))).containsExactly(cast.bravo());
        assertThat(author.get("found").asLong()).isEqualTo(1);
        assertThat(author.get("maxPages").asInt()).isEqualTo(1);
    }

    @Test
    void wrongPasswordNoticeFollowsTheReferrerAndTheCookie() throws Exception {
        String target = "/?p=" + cast.echo();
        String permalink = home + target;
        // the cookie WordPress names wp-postpass_ and the MD5 of the site URL, holding a wrong password's hash
        String cookie = "wp-postpass_"
                + HexFormat.of()
                        .formatHex(MessageDigest.getInstance("MD5").digest(home.getBytes(StandardCharsets.UTF_8)))
                + "=%24P%24Bwrong";
        assertThat(probe(http().header("Cookie", cookie).header("Referer", permalink), target)
                        .get("invalid")
                        .asBoolean())
                .isTrue();
        assertThat(probe(http().header("Cookie", cookie), target).get("invalid").asBoolean())
                .isFalse();
        assertThat(probe(http().header("Referer", permalink), target)
                        .get("invalid")
                        .asBoolean())
                .isFalse();
        assertThat(probe(http().header("Cookie", cookie).header("Referer", home + "/"), target)
                        .get("invalid")
                        .asBoolean())
                .isFalse();
    }

    @Test
    void getAndPagenumLinksAreSlashedAsWordPressSlashesTheRequest() throws Exception {
        String query = "q=a%27b&r%5B%5D=c%22d&s=x%5Cy&query-1-page=2%27";
        JsonNode view = probe("/?" + query);
        // wp_magic_quotes: every value slashed, a list ["c\"d"] here the map {"0": ...}
        assertThat(view.get("get"))
                .isEqualTo(JSON.readTree("{\"q\":\"a\\\\'b\",\"r\":{\"0\":\"c\\\\\\\"d\"},"
                        + "\"s\":\"x\\\\\\\\y\",\"query-1-page\":\"2\\\\'\"}"));
        assertThat(view.get("get").get("q").asText()).isEqualTo("a\\'b");
        // percent-encoded quotes are not slashed in the address
        assertThat(view.get("pagenum2").asText())
                .isEqualTo(home + "/?q=a%27b&#038;r%5B0%5D=c%22d&#038;s=x%5Cy&#038;query-1-page=2%27&#038;paged=2");
    }

    @Test
    void notFoundSingularIsRedirectedBeforeAnyBlockRenders() {
        // a post asked for a page it does not have is a 404 that found the post (FrontMainQueryViewTest pins what the
        // view gives for it), but WordPress's canonical redirect answers first, here as in WordPress
        http().get("/?p=" + cast.alpha() + "&page=5")
                .then()
                .statusCode(301)
                .header("Location", home + "/?p=" + cast.alpha());
    }

    @Test
    void privatePostCountsAsFoundForAVisitor() throws Exception {
        JsonNode view = probe("/?p=" + cast.foxtrot());
        assertThat(strings(view.get("conditionals"))).containsExactly("is_404");
        assertThat(view.get("found").asLong()).isEqualTo(1);
        assertThat(view.get("maxPages").asInt()).isZero();
        assertThat(longs(view.get("posts"))).isEmpty();
        assertThat(view.has("globalPost")).isFalse();
        assertThat(view.has("postId")).isFalse();
        assertThat(view.has("queried")).isFalse();
    }

    @Test
    void notFoundQueriedObjectIsKeptOnlyForAPagePathOrThePostsPage() throws Exception {
        TestData.siteOption(dataSource, TestData.MAIN, "posts_per_page", "3");
        try {
            JsonNode beyond = probe("/?cat=" + cast.news() + "&paged=5");
            assertThat(strings(beyond.get("conditionals"))).containsExactly("is_404");
            assertThat(beyond.has("queried")).isFalse();
            assertThat(beyond.get("vars").get("category_name").asText()).isEqualTo("news");

            JsonNode author = probe("/?author=" + cast.bob() + "&paged=2");
            assertThat(strings(author.get("conditionals"))).containsExactly("is_404");
            assertThat(author.has("queried")).isFalse();

            TestData.textOption(dataSource, TestData.MAIN, "show_on_front", "page");
            TestData.siteOption(dataSource, TestData.MAIN, "page_on_front", Long.toString(cast.parent()));
            TestData.siteOption(dataSource, TestData.MAIN, "page_for_posts", Long.toString(cast.other()));
            JsonNode postsPage = probe("/?pagename=other-page&paged=9");
            assertThat(strings(postsPage.get("conditionals"))).containsExactly("is_404");
            assertThat(postsPage.get("queried")).isEqualTo(JSON.readTree("{\"post\":" + cast.other() + "}"));
            assertThat(postsPage.get("found").asLong()).isZero();
            assertThat(postsPage.has("globalPost")).isFalse();
        } finally {
            TestData.dropOption(dataSource, TestData.MAIN, "posts_per_page");
            TestData.textOption(dataSource, TestData.MAIN, "show_on_front", "posts");
            TestData.dropOption(dataSource, TestData.MAIN, "page_on_front");
            TestData.dropOption(dataSource, TestData.MAIN, "page_for_posts");
        }
    }

    @Test
    void queryVarsCarryWordPressWriteBacks() throws Exception {
        JsonNode category = probe("/?cat=" + cast.news()).get("vars");
        assertThat(category.get("cat").asText()).isEqualTo(Long.toString(cast.news()));
        assertThat(category.get("category_name").asText()).isEqualTo("news");

        JsonNode tagged = probe("/?tag=cars");
        assertThat(strings(tagged.get("conditionals"))).containsExactlyInAnyOrder("is_archive", "is_tag");
        assertThat(tagged.get("vars").get("tag").asText()).isEqualTo("cars");
        assertThat(tagged.get("vars").get("tag_id").asText()).isEqualTo(Long.toString(tag));
        assertThat(tagged.get("queried")).isEqualTo(JSON.readTree("{\"term\":" + tag + ",\"taxonomy\":\"post_tag\"}"));

        JsonNode genred = probe("/?genre=rock");
        assertThat(strings(genred.get("conditionals"))).containsExactlyInAnyOrder("is_archive", "is_tax");
        assertThat(genred.get("vars").get("genre").asText()).isEqualTo("rock");
        assertThat(genred.get("vars").get("taxonomy").asText()).isEqualTo("genre");
        assertThat(genred.get("vars").get("term").asText()).isEqualTo("rock");
        assertThat(longs(genred.get("posts"))).containsExactly(cast.bravo(), cast.alpha());

        JsonNode byName = probe("/?author_name=bob-main-query");
        assertThat(strings(byName.get("conditionals"))).containsExactlyInAnyOrder("is_archive", "is_author");
        assertThat(byName.get("vars").get("author").asText()).isEqualTo(Long.toString(cast.bob()));
        assertThat(byName.get("vars").get("author_name").asText()).isEqualTo("bob-main-query");

        JsonNode search = probe("/?s=a");
        assertThat(strings(search.get("conditionals"))).containsExactly("is_search");
        assertThat(search.get("vars").get("s").asText()).isEqualTo("a");
        assertThat(search.get("vars").get("post_type").asText()).isEqualTo("any");
    }

    @Test
    void pagesBeyondPhpIntegersStartWhereWordPressStarts() throws Exception {
        // php: /?paged=99999999999999999999 reads PHP_INT_MAX; (page - 1) * 10 leaves the integer range, the cast takes
        // it modulo 2^64 to 0, so WordPress lists the first page (no sticky post first: the page is not 1) and counts
        // 11 posts on 2 pages
        JsonNode huge = probe("/?paged=99999999999999999999");
        assertThat(strings(huge.get("conditionals"))).containsExactlyInAnyOrder("is_home", "is_front_page", "is_paged");
        assertThat(huge.get("paged").asLong()).isEqualTo(Long.MAX_VALUE);
        assertThat(huge.get("found").asLong()).isEqualTo(11);
        assertThat(huge.get("maxPages").asInt()).isEqualTo(2);
        assertThat(longs(huge.get("posts")))
                .containsExactly(
                        cast.kilo(),
                        cast.classic(),
                        cast.mike(),
                        cast.juliet(),
                        cast.india(),
                        cast.hotel(),
                        cast.echo(),
                        cast.delta(),
                        cast.charlie(),
                        cast.bravo());
        assertThat(huge.get("pagenum2").asText()).isEqualTo(home + "/?paged=2");
        // php: the same through 2^64 / 10 + 1 and on a category
        assertThat(probe("/?paged=1844674407370955162").get("found").asLong()).isEqualTo(11);
        JsonNode category = probe("/?cat=" + cast.news() + "&paged=99999999999999999999");
        assertThat(longs(category.get("posts"))).containsExactly(cast.bravo(), cast.alpha());
        assertThat(category.get("found").asLong()).isEqualTo(2);
        // php: a start that fits PHP's integers is beyond the posts: a 404
        JsonNode beyond = probe("/?paged=922337203685477581");
        assertThat(strings(beyond.get("conditionals"))).containsExactly("is_404");
        assertThat(beyond.get("found").asLong()).isZero();
        assertThat(beyond.get("paged").asLong()).isEqualTo(922337203685477581L);
        // php: a start the cast takes to PHP's smallest integer, whose absolute value is a float again, which the
        // database refuses: no posts, a 404
        JsonNode refused = probe("/?paged=922337203685477582");
        assertThat(strings(refused.get("conditionals"))).containsExactly("is_404");
        assertThat(refused.get("found").asLong()).isZero();
    }

    @Test
    void postsPerPageIsReadAsPhpCastsIt() throws Exception {
        // php: the option is read with (int): "12abc" is 12, "abc" is 0 and so 1, " 5" is 5, "1e2" is 100
        // (found, max_num_pages, posts listed)
        Map<String, List<Integer>> sizes = Map.of(
                "12abc", List.of(11, 1, 11),
                "abc", List.of(11, 11, 2),
                " 5", List.of(11, 3, 6),
                "1e2", List.of(11, 1, 11),
                "-5", List.of(11, 3, 6));
        try {
            for (Map.Entry<String, List<Integer>> size : sizes.entrySet()) {
                TestData.textOption(dataSource, TestData.MAIN, "posts_per_page", size.getKey());
                JsonNode view = probe("/");
                assertThat(view.get("found").asInt())
                        .as(size.getKey())
                        .isEqualTo(size.getValue().get(0));
                assertThat(view.get("maxPages").asInt())
                        .as(size.getKey())
                        .isEqualTo(size.getValue().get(1));
                // the sticky post comes first, on top of the page's posts
                assertThat(view.get("posts").size())
                        .as(size.getKey())
                        .isEqualTo(size.getValue().get(2));
                assertThat(view.get("posts").get(0).asLong()).as(size.getKey()).isEqualTo(cast.charlie());
            }
        } finally {
            TestData.dropOption(dataSource, TestData.MAIN, "posts_per_page");
        }
    }

    @Test
    void postFormatsByTheirSlugAlone() throws Exception {
        // php: ?post_format=aside and /type/aside/ query the term post-format-aside; standard has no term (a 404)
        JsonNode aside = probe("/?post_format=aside");
        assertThat(strings(aside.get("conditionals"))).containsExactlyInAnyOrder("is_archive", "is_tax");
        assertThat(longs(aside.get("posts"))).containsExactly(cast.delta());
        assertThat(aside.get("queried"))
                .isEqualTo(JSON.readTree("{\"term\":" + cast.aside() + ",\"taxonomy\":\"post_format\"}"));
        assertThat(aside.get("vars").get("post_format").asText()).isEqualTo("post-format-aside");
        assertThat(aside.get("vars").get("term").asText()).isEqualTo("post-format-aside");
        assertThat(longs(probe("/?post_format=post-format-aside").get("posts"))).containsExactly(cast.delta());
        assertThat(strings(probe("/?post_format=standard").get("conditionals"))).containsExactly("is_404");
        // the slug is not changed otherwise: a capital letter, or the taxonomy pair
        assertThat(strings(probe("/?post_format=Aside").get("conditionals"))).containsExactly("is_404");
        assertThat(strings(probe("/?taxonomy=post_format&term=aside").get("conditionals")))
                .containsExactly("is_404");
        // php: a post_format variable, even empty, makes the types WordPress's post, whatever post_type says
        JsonNode typed = probe("/?post_format=aside&post_type=page");
        assertThat(longs(typed.get("posts"))).containsExactly(cast.delta());
        assertThat(typed.get("vars").has("post_type")).isFalse();
        assertThat(strings(probe("/?post_format=gallery&post_type=page").get("conditionals")))
                .containsExactly("is_404");
        assertThat(strings(probe("/?page_id=" + cast.other() + "&post_format=aside")
                        .get("conditionals")))
                .containsExactly("is_404");
        assertThat(probe("/?s=other").get("found").asLong()).isEqualTo(1);
        JsonNode searched = probe("/?s=other&post_format=");
        assertThat(strings(searched.get("conditionals"))).containsExactly("is_search");
        assertThat(searched.get("found").asLong()).isZero();
        assertThat(searched.get("vars").has("post_type")).isFalse();
        JsonNode home = probe("/?post_type=page&post_format=");
        assertThat(strings(home.get("conditionals"))).containsExactlyInAnyOrder("is_home", "is_front_page");
        assertThat(home.get("found").asLong()).isEqualTo(11);
        assertThat(longs(probe("/?p=" + cast.mike() + "&post_format=").get("posts")))
                .containsExactly(cast.mike());
        TestData.textOption(dataSource, TestData.MAIN, "permalink_structure", "/%postname%/");
        try {
            JsonNode pretty = probe("/type/aside/");
            assertThat(longs(pretty.get("posts"))).containsExactly(cast.delta());
            assertThat(pretty.get("vars").get("post_format").asText()).isEqualTo("post-format-aside");
            assertThat(longs(probe("/type/post-format-aside/").get("posts"))).containsExactly(cast.delta());
        } finally {
            TestData.textOption(dataSource, TestData.MAIN, "permalink_structure", "");
        }
    }

    @Test
    void authorListsAreSortedAndMeetAnAuthorName() throws Exception {
        long low = Math.min(cast.bob(), cast.carol());
        long high = Math.max(cast.bob(), cast.carol());
        // php: author=3,2 is written back sorted, "2,3", and names the user of its first id
        JsonNode pair = probe("/?author=" + high + "," + low);
        assertThat(strings(pair.get("conditionals"))).containsExactlyInAnyOrder("is_archive", "is_author");
        assertThat(pair.get("vars").get("author").asText()).isEqualTo(low + "," + high);
        assertThat(pair.get("queried")).isEqualTo(JSON.readTree("{\"author\":" + low + "}"));
        assertThat(longs(pair.get("posts"))).containsExactlyInAnyOrder(cast.charlie(), cast.bravo());
        // php: repeats go, an empty last piece is 0 (no author condition, no queried user)
        assertThat(probe("/?author=" + high + "," + high + "," + low)
                        .get("vars")
                        .get("author")
                        .asText())
                .isEqualTo(low + "," + high);
        JsonNode trailing = probe("/?author=" + cast.carol() + ",");
        assertThat(trailing.get("vars").get("author").asText()).isEqualTo("0," + cast.carol());
        assertThat(trailing.has("queried")).isFalse();
        assertThat(trailing.get("found").asLong()).isEqualTo(11);
        // php: author=3,-2 sorts to "-2,3": no queried user, bob's posts left out
        JsonNode excluded = probe("/?author=" + cast.carol() + ",-" + cast.bob());
        assertThat(excluded.get("vars").get("author").asText()).isEqualTo("-" + cast.bob() + "," + cast.carol());
        assertThat(excluded.has("queried")).isFalse();
        assertThat(longs(excluded.get("posts"))).doesNotContain(cast.bravo()).contains(cast.charlie());
        assertThat(excluded.get("found").asLong()).isEqualTo(10);
        // php: author_name with author: both conditions hold, the name's user is queried and written back
        JsonNode both = probe("/?author_name=bob-main-query&author=" + cast.carol());
        assertThat(strings(both.get("conditionals"))).containsExactlyInAnyOrder("is_archive", "is_author");
        assertThat(both.get("found").asLong()).isZero();
        assertThat(both.get("queried")).isEqualTo(JSON.readTree("{\"author\":" + cast.bob() + "}"));
        assertThat(both.get("vars").get("author").asText()).isEqualTo(Long.toString(cast.bob()));
        JsonNode met = probe("/?author=" + cast.carol() + "," + cast.bob() + "&author_name=bob-main-query");
        assertThat(longs(met.get("posts"))).containsExactly(cast.bravo());
        // php: an excluded list with author_name: post_author NOT IN (list) AND post_author = (the named user)
        JsonNode excludedNamed = probe("/?author=-" + cast.bob() + "&author_name=bob-main-query");
        assertThat(excludedNamed.get("found").asLong()).isZero();
        assertThat(excludedNamed.get("queried")).isEqualTo(JSON.readTree("{\"author\":" + cast.bob() + "}"));
        assertThat(longs(probe("/?author=-" + cast.carol() + "&author_name=bob-main-query")
                        .get("posts")))
                .containsExactly(cast.bravo());
        assertThat(longs(probe("/?author=" + cast.bob() + ",-" + cast.carol() + "&author_name=bob-main-query")
                        .get("posts")))
                .containsExactly(cast.bravo());
        // php: a list that is 0 as PHP compares it with '0' is not written back and is no author archive
        for (String zero : List.of("00", "-0")) {
            JsonNode view = probe("/?author=" + zero);
            assertThat(view.get("vars").get("author").asText()).as(zero).isEqualTo(zero);
            assertThat(strings(view.get("conditionals")))
                    .as(zero)
                    .containsExactlyInAnyOrder("is_home", "is_front_page");
        }
        assertThat(probe("/?author=0,0").get("vars").get("author").asText()).isEqualTo("0");
    }

    @Test
    void bytesThatAreNotUtf8FollowWordPressInEveryValue() throws Exception {
        // php: the slug sanitizer drops such a byte from a name; a category and a tag keep it and miss
        JsonNode name = probe("/?name=alpha%FF");
        assertThat(strings(name.get("conditionals"))).containsExactlyInAnyOrder("is_single", "is_singular");
        assertThat(longs(name.get("posts"))).containsExactly(cast.alpha());
        JsonNode author = probe("/?author_name=bob-main-query%FF");
        assertThat(author.get("queried")).isEqualTo(JSON.readTree("{\"author\":" + cast.bob() + "}"));
        assertThat(longs(author.get("posts"))).containsExactly(cast.bravo());
        for (String missing : List.of("/?category_name=news%FF", "/?tag=cars%FF")) {
            assertThat(strings(probe(missing).get("conditionals"))).as(missing).containsExactly("is_404");
        }
        // php: an unknown parameter holding one is ignored: the home
        assertThat(probe("/?foo=%FF").get("found").asLong()).isEqualTo(11);
    }

    @Test
    void searchesAsWordPressReadsThem() throws Exception {
        int everything = probe("/?s=").get("found").asInt();
        // php: an s array is an empty search
        JsonNode array = probe("/?s%5B%5D=x");
        assertThat(strings(array.get("conditionals"))).containsExactly("is_search");
        assertThat(array.get("found").asInt()).isEqualTo(everything);
        assertThat(array.get("vars").get("s").asText()).isEmpty();
        assertThat(array.get("vars").get("post_type").asText()).isEqualTo("any");
        assertThat(probe("/?s=alpha&s%5B%5D=x").get("found").asInt()).isEqualTo(everything);
        // php: bytes that are not UTF-8 are still a search, which finds nothing and is written nowhere
        for (String invalid : List.of("%C3%28", "a%FFb", "%C3%28alpha")) {
            JsonNode view = probe("/?s=" + invalid);
            assertThat(strings(view.get("conditionals"))).as(invalid).containsExactly("is_search");
            assertThat(view.get("found").asInt()).as(invalid).isZero();
            assertThat(view.get("vars").get("s").asText()).as(invalid).isEmpty();
            assertThat(view.get("vars").get("post_type").asText()).as(invalid).isEqualTo("any");
        }
        // php: line breaks are dropped
        assertThat(probe("/?s=al%0Apha").get("vars").get("s").asText()).isEqualTo("alpha");
        assertThat(probe("/?s=%0D%0Aalpha").get("vars").get("s").asText()).isEqualTo("alpha");
        assertThat(probe("/?s=%0A").get("vars").get("s").asText()).isEmpty();
        // php: the 1,600-byte limit counts the slashed text: 1,599 letters and a quote are 1,601 bytes slashed
        String letters = "a".repeat(1599);
        assertThat(probe("/?s=" + letters + "%27").get("vars").get("s").asText())
                .isEmpty();
        assertThat(probe("/?s=" + letters.substring(1) + "%27")
                        .get("vars")
                        .get("s")
                        .asText())
                .isEqualTo(letters.substring(1) + "'");
        assertThat(probe("/?s=" + letters + "%5C").get("vars").get("s").asText())
                .isEmpty();
        assertThat(probe("/?s=" + "%C3%A9".repeat(800)).get("vars").get("s").asText())
                .isEqualTo("\u00e9".repeat(800));
        // php: an address of 4,800 characters is read (its search is over the limit)
        JsonNode long4800 = probe("/?s=" + "b".repeat(4800));
        assertThat(strings(long4800.get("conditionals"))).containsExactly("is_search");
        assertThat(long4800.get("vars").get("s").asText()).isEmpty();
        TestData.textOption(dataSource, TestData.MAIN, "permalink_structure", "/%postname%/");
        try {
            // php: a search from the path is decoded once, after the slashes go, and limited before both
            assertThat(probe("/search/a%3Cb/").get("vars").get("s").asText()).isEqualTo("a<b");
            assertThat(probe("/search/a%2527b/").get("vars").get("s").asText()).isEqualTo("a%27b");
            assertThat(probe("/search/a+b/").get("vars").get("s").asText()).isEqualTo("a b");
            assertThat(probe("/search/a%5Cb/").get("vars").get("s").asText()).isEqualTo("a\\b");
            // php: the path is slashed as REQUEST_URI is: a raw quote counts twice for the limit and stays (a raw
            // backslash, which no HTTP client here sends, in MainQueryTest)
            assertThat(probe("/search/al'pha/").get("vars").get("s").asText()).isEqualTo("al'pha");
            assertThat(probe("/search/" + "a".repeat(1599) + "'/")
                            .get("vars")
                            .get("s")
                            .asText())
                    .isEmpty();
            assertThat(probe("/search/" + "a".repeat(1598) + "'/")
                            .get("vars")
                            .get("s")
                            .asText())
                    .isEqualTo("a".repeat(1598) + "'");
            assertThat(probe("/search/a%0Ab/").get("vars").get("s").asText()).isEqualTo("ab");
            assertThat(probe("/search/" + "a".repeat(1600) + "/")
                            .get("vars")
                            .get("s")
                            .asText())
                    .isEqualTo("a".repeat(1600));
            assertThat(probe("/search/" + "a".repeat(1601) + "/")
                            .get("vars")
                            .get("s")
                            .asText())
                    .isEmpty();
            assertThat(probe("/search/" + "a".repeat(1598) + "%27/")
                            .get("vars")
                            .get("s")
                            .asText())
                    .isEmpty();
            assertThat(probe("/search/" + "a".repeat(1597) + "%27/")
                            .get("vars")
                            .get("s")
                            .asText())
                    .isEqualTo("a".repeat(1597) + "'");
        } finally {
            TestData.textOption(dataSource, TestData.MAIN, "permalink_structure", "");
        }
        // a NUL stays outside QuarkWord's bounds, answered as not found without reading the query (WordPress
        // searches for it)
        JsonNode nul = probe("/?s=a%00b");
        assertThat(strings(nul.get("conditionals"))).containsExactly("is_404");
        assertThat(nul.get("get").size()).isZero();
    }

    @Test
    void wordPressPrivateTaxonomiesAreIgnored() throws Exception {
        // php: nav_menu and link_category are registered by WordPress and not publicly queryable: dropped, the home;
        // an unknown taxonomy stays and finds nothing
        for (String taxonomy : List.of("nav_menu", "link_category")) {
            JsonNode view = probe("/?taxonomy=" + taxonomy + "&term=x");
            assertThat(strings(view.get("conditionals")))
                    .as(taxonomy)
                    .containsExactlyInAnyOrder("is_home", "is_front_page");
            assertThat(view.get("found").asLong()).as(taxonomy).isEqualTo(11);
        }
        assertThat(longs(probe("/?taxonomy=nav_menu&term=x&cat=" + cast.news()).get("posts")))
                .containsExactly(cast.bravo(), cast.alpha());
        assertThat(strings(probe("/?taxonomy=nope&term=x").get("conditionals"))).containsExactly("is_404");
    }

    @Test
    void impossibleMonthsAndPagesOfOnePagePostsAreRedirected() {
        // php: WordPress answers these with its 404 and then its canonical redirect, as here
        http().get("/?year=2025&monthnum=13").then().statusCode(301).header("Location", home + "/?m=2025");
        http().get("/?p=" + cast.mike() + "&page=2")
                .then()
                .statusCode(301)
                .header("Location", home + "/?p=" + cast.mike());
        http().get("/?p=" + cast.mike() + "&page=1")
                .then()
                .statusCode(301)
                .header("Location", home + "/?p=" + cast.mike());
    }

    @Test
    void restRenderHasNoMainQuery() throws Exception {
        JsonNode view = probe("/probe/main-query?context=edit&a%5Bb%5D=1");
        assertThat(view.get("hasMainQuery").asBoolean()).isFalse();
        assertThat(view.has("postId")).isFalse();
        assertThat(view.get("pagenum1").asText()).isEqualTo(home + "/probe/main-query?context=edit&#038;a%5Bb%5D=1");
        assertThat(view.get("pagenum2").asText())
                .isEqualTo(home + "/probe/main-query?context=edit&#038;a%5Bb%5D=1&#038;paged=2");
        assertThat(view.get("login").asText()).isEqualTo(home + "/wp-login.php");
        assertThat(view.get("logout").asText())
                .isEqualTo(
                        home + "/wp-login.php?action=logout&redirect_to=http%3A%2F%2Fexample.org%2Fprobe%2Fmain-query"
                                + "%3Fcontext%3Dedit%26a%255Bb%255D%3D1");
    }
}
