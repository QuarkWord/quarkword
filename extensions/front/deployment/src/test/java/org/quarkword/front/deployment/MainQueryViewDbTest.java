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
            long bob) {}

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
                bob.value());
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
    void restRenderHasNoMainQuery() throws Exception {
        JsonNode view = probe("/probe/main-query?context=edit&a%5Bb%5D=1");
        assertThat(view.get("hasMainQuery").asBoolean()).isFalse();
        assertThat(view.has("postId")).isFalse();
        assertThat(view.get("pagenum1").asText()).isEqualTo(home + "/probe/main-query?context=edit&#038;a%5Bb%5D=1");
        assertThat(view.get("pagenum2").asText())
                .isEqualTo(home + "/probe/main-query?context=edit&#038;a%5Bb%5D=1&#038;paged=2");
        assertThat(view.get("login").asText()).isEqualTo(home + "/wp-login.php");
    }
}
