package org.quarkword.coreblocks.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.quarkus.arc.Arc;
import io.quarkus.security.identity.CurrentIdentityAssociation;
import io.quarkus.security.runtime.QuarkusPrincipal;
import io.quarkus.security.runtime.QuarkusSecurityIdentity;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Set;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.blocks.BlockRenderContext;
import org.quarkword.blocksrender.MainQuery;
import org.quarkword.core.UserId;
import org.quarkword.coreblocks.runtime.blocks.BlockQueries;
import org.quarkword.posts.PostPage;
import org.quarkword.posts.PostSnapshot;
import org.quarkword.security.QuarkWordPrincipal;

/**
 * The Query block's custom query on both databases, on the list blocks' site, with the posts WordPress 7.1.3 lists for
 * the same context and page (its php runs, which name the posts by title; the untitled post is {@code juliet}).
 */
class BlockQueriesDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = CoreBlocksApp.with(
            BlockQueriesDbTest.class,
            CoreRenders.class,
            TestMainQueries.class,
            PostFixtures.class,
            PostFixtures.Provisioner.class,
            Jdbc.class);

    private static final ObjectMapper JSON = new ObjectMapper();

    /** The block's saved defaults with three posts a page. */
    private static final String BASE =
            "\"perPage\":3,\"pages\":0,\"offset\":0,\"postType\":\"post\",\"order\":\"desc\","
                    + "\"orderBy\":\"date\",\"author\":\"\",\"search\":\"\",\"exclude\":[],\"inherit\":false";

    @Inject
    PostFixtures fixtures;

    @Inject
    TestMainQueries queries;

    @Inject
    BlockQueries blockQueries;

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
    void stickyPostsComeOnEveryPage() throws Exception {
        String query = "{" + BASE + ",\"sticky\":\"\"}";
        assertThat(keys(query, 1)).isEqualTo("charlie kilo classic mike");
        assertThat(keys(query, 2)).isEqualTo("charlie juliet india hotel");
        // beyond the last page only the sticky post is left, and the query counts nothing
        assertThat(keys(query, 99)).isEqualTo("charlie");
        PostPage beyond = page(query, 99, Optional.empty());
        assertThat(beyond.found()).isZero();
        assertThat(beyond.maxPages()).isZero();
        // page −2 starts at 9, page 0 at 3
        assertThat(keys(query, -2)).isEqualTo("charlie bravo alpha");
        assertThat(keys(query, 0)).isEqualTo("charlie juliet india hotel");
        // a start beyond any database's offset: beyond the last page
        assertThat(keys(query, 3_000_000_000L)).isEqualTo("charlie");
        assertThat(keys(query, Long.MAX_VALUE)).isEqualTo("charlie");
        PostPage first = page(query, 1, Optional.empty());
        assertThat(first.found()).isEqualTo(11);
        assertThat(first.maxPages()).isEqualTo(4);
    }

    @Test
    void perPageAndOffset() throws Exception {
        // 0 takes the option (10); null and "abc" never page
        String ten = "kilo classic mike juliet india hotel echo delta charlie bravo";
        assertThat(keys("{" + BASE + ",\"sticky\":\"ignore\",\"perPage\":0}", 1))
                .isEqualTo(ten);
        assertThat(keys("{" + BASE + ",\"sticky\":\"ignore\",\"perPage\":0}", 2))
                .isEqualTo(ten);
        assertThat(keys("{" + BASE + ",\"sticky\":\"ignore\",\"perPage\":null}", 2))
                .isEqualTo(ten);
        assertThat(keys("{" + BASE + ",\"sticky\":\"ignore\",\"perPage\":\"abc\"}", 2))
                .isEqualTo(ten);
        assertThat(keys("{" + BASE + ",\"sticky\":\"ignore\",\"offset\":2}", 2)).isEqualTo("hotel echo delta");
        assertThat(keys("{" + BASE + ",\"sticky\":\"ignore\",\"offset\":-2,\"perPage\":-2}", 1))
                .isEqualTo("mike juliet");
        assertThat(keys("{" + BASE + ",\"sticky\":\"ignore\",\"perPage\":\"3.7\",\"offset\":\"1e1\"}", 1))
                .isEqualTo("alpha");
        assertThat(keys("{" + BASE + ",\"sticky\":\"ignore\",\"perPage\":\"1e1\"}", 2))
                .isEqualTo("alpha");
        // WordPress lists all eleven; capped at 100 here, which lists them too
        assertThat(keys("{" + BASE + ",\"sticky\":\"ignore\",\"perPage\":100000000000}", 1))
                .isEqualTo(ten + " alpha");
    }

    @Test
    void stickyChoices() throws Exception {
        assertThat(keys("{" + BASE + ",\"sticky\":\"only\"}", 1)).isEqualTo("charlie");
        assertThat(keys("{" + BASE + ",\"sticky\":\"exclude\"}", 1)).isEqualTo("kilo classic mike");
        assertThat(keys("{" + BASE + ",\"sticky\":\"ignore\"}", 1)).isEqualTo("kilo classic mike");
        assertThat(keys("{" + BASE + ",\"sticky\":\"only\"}", 2)).isEmpty();
        // a post list key among others takes its direction (sticky option 5, 6 in WordPress's run)
        fixtures.sticky(site.post("bravo"));
        assertThat(keys("{" + BASE + ",\"sticky\":\"only\",\"perPage\":20,\"orderBy\":\"post__in title\"}", 1))
                .isEqualTo("charlie bravo");
        assertThat(keys("{" + BASE + ",\"sticky\":\"only\",\"perPage\":20,\"orderBy\":\"post__in\"}", 1))
                .isEqualTo("bravo charlie");
        assertThat(keys(
                        "{" + BASE + ",\"sticky\":\"only\",\"perPage\":20,\"orderBy\":\"title post__in\","
                                + "\"order\":\"asc\"}",
                        1))
                .isEqualTo("bravo charlie");
    }

    @Test
    void whenTheStickyPostsComeFirst() throws Exception {
        // a not-exists clause at the top level is an archive: no sticky post
        assertThat(keys("{" + BASE + ",\"sticky\":\"\",\"format\":[\"standard\"]}", 1))
                .isEqualTo("kilo classic mike");
        // two groups never are: the sticky post is added although it matches neither
        assertThat(keys(
                        "{" + BASE + ",\"sticky\":\"\",\"format\":[\"aside\"],\"taxQuery\":{\"post_tag\":["
                                + term("paint") + "]}}",
                        1))
                .isEqualTo("charlie");
        assertThat(keys("{" + BASE + ",\"sticky\":\"\",\"taxQuery\":{\"category\":[" + term("news") + "]}}", 1))
                .isEqualTo("alpha");
        assertThat(keys(
                        "{" + BASE + ",\"sticky\":\"\",\"taxQuery\":{\"exclude\":{\"category\":[" + term("news")
                                + "]}}}",
                        1))
                .isEqualTo("charlie kilo classic mike");
        // one author is an author's archive; a list of authors is not
        long bob = site.bob().id().value();
        assertThat(keys("{" + BASE + ",\"sticky\":\"\",\"author\":" + bob + "}", 1))
                .isEqualTo("bravo");
        assertThat(keys("{" + BASE + ",\"sticky\":\"\",\"author\":[" + bob + "]}", 1))
                .isEqualTo("charlie bravo");
        // a search puts none first
        assertThat(keys("{" + BASE + ",\"sticky\":\"\",\"search\":\"alpha\"}", 1))
                .isEqualTo("alpha");
        assertThat(keys("{" + BASE + ",\"sticky\":\"\",\"search\":[\"alpha\"]}", 1))
                .isEqualTo("kilo classic mike");
        // the search loses its slashes, as WP_Query strips them
        assertThat(keys("{" + BASE + ",\"sticky\":\"\",\"search\":\"al\\\\pha\"}", 1))
                .isEqualTo("alpha");
        // a non-viewable or unknown type is post
        assertThat(keys("{" + BASE + ",\"sticky\":\"\",\"postType\":\"wp_block\",\"perPage\":1}", 1))
                .isEqualTo("charlie kilo");
        assertThat(keys("{" + BASE + ",\"sticky\":\"\",\"postType\":\"nope\",\"perPage\":1,\"parents\":[5]}", 1))
                .isEqualTo("charlie kilo");
    }

    @Test
    void ordersAuthorsAndTerms() throws Exception {
        assertThat(keys("{" + BASE + ",\"sticky\":\"ignore\",\"orderBy\":\"post_title DESC, (SELECT SLEEP(1))\"}", 1))
                .isEqualTo("mike kilo india");
        assertThat(keys("{" + BASE + ",\"sticky\":\"ignore\",\"orderBy\":\"title date\",\"order\":\"bogus\"}", 1))
                .isEqualTo("mike kilo india");
        assertThat(keys("{" + BASE + ",\"sticky\":\"ignore\",\"orderBy\":\"title\",\"order\":\"asc\"}", 1))
                .isEqualTo("juliet alpha bravo");
        long carol = site.carol().id().value();
        assertThat(keys("{" + BASE + ",\"sticky\":\"ignore\",\"author\":\"" + carol + ",x,0\"}", 1))
                .isEqualTo("charlie");
        assertThat(keys("{" + BASE + ",\"sticky\":\"ignore\",\"author\":-1}", 1))
                .isEqualTo("kilo classic mike");
        assertThat(keys("{" + BASE + ",\"sticky\":\"ignore\",\"taxQuery\":{\"category\":[" + term("news") + "]}}", 1))
                .isEqualTo("alpha");
        assertThat(keys(
                        "{" + BASE + ",\"sticky\":\"ignore\",\"taxQuery\":{\"include\":{\"post_tag\":[" + term("cars")
                                + "]},\"exclude\":{\"category\":[" + term("europe") + "]}}}",
                        1))
                .isEqualTo("charlie alpha");
        assertThat(keys(
                        "{" + BASE + ",\"sticky\":\"ignore\",\"taxQuery\":{\"nav_menu\":[1],\"bogus\":[2]},"
                                + "\"categoryIds\":[" + term("news") + "]}",
                        1))
                .isEqualTo("alpha");
        assertThat(keys("{" + BASE + ",\"sticky\":\"ignore\",\"perPage\":20,\"format\":[\"aside\"]}", 1))
                .isEqualTo("delta");
        assertThat(keys("{" + BASE + ",\"sticky\":\"ignore\",\"perPage\":20,\"format\":{\"a\":\"aside\"}}", 1))
                .isEqualTo("delta");
        assertThat(keys("{" + BASE + ",\"sticky\":\"ignore\",\"perPage\":2,\"format\":[\"bogus\"]}", 1))
                .isEqualTo("kilo classic");
        assertThat(keys(
                        "{" + BASE + ",\"sticky\":\"ignore\",\"format\":[\"standard\",\"aside\"],\"taxQuery\":"
                                + "{\"category\":[" + term("zeta") + "]}}",
                        1))
                .isEqualTo("delta");
        // a list whose ids are all 0 matches nothing; an exclusion of none excludes nothing
        assertThat(keys("{" + BASE + ",\"sticky\":\"ignore\",\"perPage\":20,\"categoryIds\":[\"x\"]}", 1))
                .isEmpty();
        assertThat(keys(
                        "{" + BASE + ",\"sticky\":\"ignore\",\"perPage\":20,\"taxQuery\":{\"exclude\":"
                                + "{\"category\":[\"x\"]}}}",
                        1))
                .isEqualTo("kilo classic mike juliet india hotel echo delta charlie bravo alpha");
    }

    @Test
    void idsAreReadAsWordPressReadsThem() throws Exception {
        long kilo = site.post("kilo").id().value();
        long classic = site.post("classic").id().value();
        long mike = site.post("mike").id().value();
        // "<id>abc" is the id, and a negative id its absolute value
        assertThat(keys(
                        "{" + BASE + ",\"sticky\":\"ignore\",\"exclude\":[" + kilo + ",\"x\",-" + mike + ",\"" + classic
                                + "abc\"]}",
                        1))
                .isEqualTo("juliet india hotel");
        long parent = site.post("parent").id().value();
        // "x" is 0: the top-level pages too
        String pages = "\"postType\":\"page\",\"orderBy\":\"menu_order\",\"order\":\"asc\"";
        assertThat(keys(
                        "{" + BASE + ",\"sticky\":\"\"," + pages + ",\"parents\":[" + parent + "," + parent
                                + ",\"x\"]}",
                        1))
                .isEqualTo("parent other childb");
        String byTitle = "\"postType\":\"page\",\"orderBy\":\"title\",\"order\":\"asc\"";
        assertThat(keys("{" + BASE + ",\"sticky\":\"\"," + byTitle + ",\"perPage\":20,\"parents\":[\"x\"]}", 1))
                .isEqualTo("other parent");
        assertThat(keys("{" + BASE + ",\"sticky\":\"\"," + byTitle + ",\"perPage\":20,\"parents\":[0]}", 1))
                .isEqualTo("other parent");
        assertThat(keys(
                        "{" + BASE + ",\"sticky\":\"\"," + byTitle + ",\"perPage\":20,\"parents\":[-" + parent + "]}",
                        1))
                .isEqualTo("childa childb");
        long bob = site.bob().id().value();
        assertThat(keys("{" + BASE + ",\"sticky\":\"ignore\",\"perPage\":20,\"author\":[-" + bob + "]}", 1))
                .isEqualTo("bravo");
        assertThat(keys(
                        "{" + BASE + ",\"sticky\":\"ignore\",\"perPage\":20,\"taxQuery\":{\"include\":"
                                + "{\"post_tag\":[-" + term("paint") + "]}}}",
                        1))
                .isEqualTo("bravo alpha");
    }

    @Test
    void excludeCurrentAndWhatTheViewerMayRead() throws Exception {
        PostSnapshot mike = site.post("mike");
        assertThat(keys(
                        "{" + BASE + ",\"sticky\":\"ignore\",\"excludeCurrent\":true}",
                        1,
                        Optional.of(TestMainQueries.singular(mike)),
                        Optional.of(mike),
                        Optional.empty()))
                .isEqualTo("kilo classic juliet");
        // on the home page the global post is the main query's first, the sticky post
        PostSnapshot charlie = site.post("charlie");
        assertThat(keys(
                        "{" + BASE + ",\"sticky\":\"ignore\",\"excludeCurrent\":true}",
                        1,
                        Optional.of(home(charlie)),
                        Optional.of(charlie),
                        Optional.empty()))
                .isEqualTo("kilo classic mike");
        String all = "{" + BASE + ",\"sticky\":\"ignore\",\"perPage\":20}";
        assertThat(keys(all, 1)).isEqualTo("kilo classic mike juliet india hotel echo delta charlie bravo alpha");
        assertThat(keys(
                        all,
                        1,
                        Optional.empty(),
                        Optional.empty(),
                        Optional.of(site.alice().id())))
                .isEqualTo("kilo classic mike juliet india hotel foxtrot echo delta charlie bravo alpha");
    }

    // ---- helpers

    private String term(String key) {
        return Long.toString(site.terms().get(key).id().value());
    }

    private static MainQuery home(PostSnapshot first) {
        return new MainQuery(
                List.of(first),
                11,
                2,
                0,
                0,
                Set.of("is_home", "is_front_page"),
                Optional.empty(),
                Map.of(),
                Optional.of(first),
                "/",
                Map.of());
    }

    private String keys(String query, long page) throws Exception {
        return keys(query, page, Optional.empty(), Optional.empty(), Optional.empty());
    }

    private PostPage page(String query, long page, Optional<UserId> user) throws Exception {
        PostPage[] result = new PostPage[1];
        render(query, page, Optional.empty(), Optional.empty(), user, found -> result[0] = found);
        return result[0];
    }

    /** The keys of the posts {@code query} lists at {@code page}, separated by spaces. */
    private String keys(
            String query, long page, Optional<MainQuery> main, Optional<PostSnapshot> global, Optional<UserId> user)
            throws Exception {
        PostPage[] result = new PostPage[1];
        render(query, page, main, global, user, found -> result[0] = found);
        return result[0].posts().stream().map(post -> site.key(post.id())).collect(Collectors.joining(" "));
    }

    private void render(
            String query,
            long page,
            Optional<MainQuery> main,
            Optional<PostSnapshot> global,
            Optional<UserId> user,
            Consumer<PostPage> found)
            throws Exception {
        ObjectNode blockContext = JSON.createObjectNode();
        blockContext.put("queryId", 1);
        blockContext.set("query", JSON.readTree(query));
        BlockRenderContext context = new BlockRenderContext(
                "core/post-template",
                JSON.createObjectNode(),
                OptionalLong.empty(),
                "",
                blockContext,
                Optional.empty());
        CoreRenders.inRequest(scope -> {
            user.ifPresent(id -> Arc.container()
                    .instance(CurrentIdentityAssociation.class)
                    .get()
                    .setIdentity(identity(id)));
            main.ifPresent(queries::set);
            return scope.withPost(global.map(PostSnapshot::renderPost), () -> {
                found.accept(blockQueries.custom(context, page));
                return "";
            });
        });
    }

    /** The identity a logged-in user's request has. */
    private static QuarkusSecurityIdentity identity(UserId user) {
        String subject = "user-" + user.value();
        return QuarkusSecurityIdentity.builder()
                .setPrincipal(new QuarkusPrincipal(subject))
                .addAttribute(QuarkWordPrincipal.ATTRIBUTE, new QuarkWordPrincipal(user, subject))
                .build();
    }
}
