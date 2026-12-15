package org.quarkword.it.coreblocks;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

import io.quarkus.test.junit.QuarkusTest;
import io.restassured.response.Response;
import jakarta.inject.Inject;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import org.junit.jupiter.api.Test;
import org.quarkword.core.PostId;
import org.quarkword.core.SiteId;
import org.quarkword.core.UserId;
import org.quarkword.persistence.SiteScope;
import org.quarkword.posts.PostChanges;
import org.quarkword.posts.PostSnapshot;
import org.quarkword.posts.Posts;
import org.quarkword.security.Memberships;
import org.quarkword.security.NewUser;
import org.quarkword.security.RunAs;
import org.quarkword.security.SystemIdentity;
import org.quarkword.security.UserProfile;
import org.quarkword.security.runtime.ProfileProvisioning;

/**
 * Core blocks rendered end to end through the REST API, as WordPress 7.1.3 renders them (php runs of the REST routes):
 * a post's {@code content.rendered} holds the paragraph's class, a custom query's pagination link made on the REST
 * request's own address, a custom query at the page the REST request's page key names, and a calendar that reads the
 * request's {@code w}; the block renderer renders a server-side
 * core block for an editor and answers {@code block_invalid} for a block without a render callback. The posts and the
 * user are this test's own; the posts are deleted afterwards so no other test lists them.
 */
@QuarkusTest
class RestRenderDbTest {

    private static final SiteId MAIN = SiteId.of(1);

    private static final String QUERY =
            "<!-- wp:query {\"queryId\":7,\"query\":{\"perPage\":2,\"pages\":0,\"offset\":0,"
                    + "\"postType\":\"post\",\"order\":\"asc\",\"orderBy\":\"title\",\"author\":\"\",\"search\":\"\","
                    + "\"exclude\":[],\"sticky\":\"\",\"inherit\":false}} --><div class=\"wp-block-query\">"
                    + "<!-- wp:query-pagination --><!-- wp:query-pagination-previous /--><!-- wp:query-pagination-next /-->"
                    + "<!-- /wp:query-pagination --></div><!-- /wp:query -->";

    @Inject
    SiteScope siteScope;

    @Inject
    SystemIdentity system;

    @Inject
    RunAs runAs;

    @Inject
    Posts posts;

    @Inject
    Memberships memberships;

    @Inject
    ProfileProvisioning profiles;

    @Test
    void coreBlocksRenderThroughThePostsRouteAndTheBlockRenderer() throws Exception {
        String login = "rest-render-" + UUID.randomUUID().toString().substring(0, 8);
        UserProfile editor = asSystem(() -> profiles.provisionImported(
                login,
                new NewUser(
                        login,
                        Optional.empty(),
                        login,
                        Optional.empty(),
                        Optional.empty(),
                        Optional.empty(),
                        Set.of(),
                        "")));
        asSystem(() -> memberships.add(MAIN, editor.id(), "editor"));
        List<PostId> made = new ArrayList<>();
        try {
            PostSnapshot host = as(
                    editor.id(),
                    () -> posts.create(PostChanges.builder()
                            .title("Rest render host")
                            .status("publish")
                            .content("<!-- wp:paragraph --><p>Hello</p><!-- /wp:paragraph -->" + QUERY
                                    + "<!-- wp:calendar /-->")
                            .build()));
            made.add(host.id());
            for (String title : List.of("Rest render one", "Rest render two")) {
                made.add(as(
                                editor.id(),
                                () -> posts.create(PostChanges.builder()
                                        .title(title)
                                        .status("publish")
                                        .content("x")
                                        .build()))
                        .id());
            }
            String path = "/wp-json/wp/v2/posts/" + host.id().value();

            // php: the paragraph's class; the next link of a custom query on the REST request's address, and no
            // previous link on its first page
            String rendered = given().get(path).then().statusCode(200).extract().path("content.rendered");
            assertThat(rendered)
                    .contains("<p class=\"wp-block-paragraph\">Hello</p>")
                    .contains("<a href=\"" + path + "?query-7-page=2\" class=\"wp-block-query-pagination-next\">"
                            + "Next Page</a>")
                    .doesNotContain("wp-block-query-pagination-previous");

            // php: the same post asked for by its rest_route address: the link is made on that address
            String byRoute = given().get(
                            "/?rest_route=/wp/v2/posts/" + host.id().value())
                    .then()
                    .statusCode(200)
                    .extract()
                    .path("content.rendered");
            assertThat(byRoute)
                    .contains("<a href=\"/?rest_route=%2Fwp%2Fv2%2Fposts%2F"
                            + host.id().value()
                            + "&#038;query-7-page=2\" class=\"wp-block-query-pagination-next\">Next Page</a>");

            // php: the query string reaches the content: a calendar reads w (week 10 of an empty year is
            // December 2000), and the pagination links keep it
            String withWeek =
                    given().get(path + "?w=10").then().statusCode(200).extract().path("content.rendered");
            assertThat(withWeek)
                    .contains("<caption>December 2000</caption>")
                    .contains("<a href=\"" + path
                            + "?w=10&#038;query-7-page=2\" class=\"wp-block-query-pagination-next\">");

            // php: the block renderer renders a server-side core block with the request's w; a block without a
            // render callback is block_invalid
            Response calendar = given().header(
                            "Authorization", "Bearer it-" + editor.id().value())
                    .get("/wp-json/wp/v2/block-renderer/core/calendar?context=edit&w=20");
            calendar.then().statusCode(200);
            assertThat(calendar.jsonPath().getString("rendered"))
                    .startsWith(
                            "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">")
                    .contains("<caption>February 2000</caption>");
            Response paragraph = given().header(
                            "Authorization", "Bearer it-" + editor.id().value())
                    .get("/wp-json/wp/v2/block-renderer/core/paragraph?context=edit");
            paragraph.then().statusCode(404);
            assertThat(paragraph.jsonPath().getString("code")).isEqualTo("block_invalid");
            assertThat(paragraph.jsonPath().getString("message")).isEqualTo("Invalid block.");
        } finally {
            for (PostId post : made) {
                asSystem(() -> posts.delete(post, true));
            }
        }
    }

    @Test
    void aCustomQueryPagesByTheRestRequestsPageKey() throws Exception {
        String token = "Rrp" + UUID.randomUUID().toString().replace("-", "").substring(0, 10);
        String login = "rest-page-" + token.toLowerCase(java.util.Locale.ROOT);
        UserProfile editor = asSystem(() -> profiles.provisionImported(
                login,
                new NewUser(
                        login,
                        Optional.empty(),
                        login,
                        Optional.empty(),
                        Optional.empty(),
                        Optional.empty(),
                        Set.of(),
                        "")));
        asSystem(() -> memberships.add(MAIN, editor.id(), "editor"));
        // one post a page, the search finding the three posts named by the token and the host, whose content holds it
        String query = "<!-- wp:query {\"queryId\":7,\"query\":{\"perPage\":1,\"pages\":0,\"offset\":0,"
                + "\"postType\":\"post\",\"order\":\"asc\",\"orderBy\":\"title\",\"author\":\"\",\"search\":\""
                + token + "\",\"exclude\":[],\"sticky\":\"\",\"inherit\":false}} --><div class=\"wp-block-query\">"
                + "<!-- wp:post-template --><!-- wp:post-title /--><!-- /wp:post-template -->"
                + "<!-- wp:query-pagination --><!-- wp:query-pagination-previous /-->"
                + "<!-- wp:query-pagination-numbers /--><!-- wp:query-pagination-next /-->"
                + "<!-- /wp:query-pagination --><!-- wp:query-total /--></div><!-- /wp:query -->";
        List<PostId> made = new ArrayList<>();
        try {
            PostSnapshot host = as(
                    editor.id(),
                    () -> posts.create(PostChanges.builder()
                            .title("Zz rest page host")
                            .status("publish")
                            .content(query)
                            .build()));
            made.add(host.id());
            for (String title : List.of(token + " 1", token + " 2", token + " 3")) {
                made.add(as(
                                editor.id(),
                                () -> posts.create(PostChanges.builder()
                                        .title(title)
                                        .status("publish")
                                        .content("x")
                                        .build()))
                        .id());
            }
            String path = "/wp-json/wp/v2/posts/" + host.id().value();

            // php: the REST request's query-7-page=2 is the custom query's page: its posts, the previous link to
            // page 1 and the next to page 3 on the REST request's address, and 2 as the current number, the other
            // numbers carrying cst
            String two = given().get(path + "?query-7-page=2")
                    .then()
                    .statusCode(200)
                    .extract()
                    .path("content.rendered");
            assertThat(two)
                    .contains("<h2 class=\"wp-block-post-title\">" + token + " 2</h2>")
                    .doesNotContain(token + " 1</h2>")
                    .doesNotContain(token + " 3</h2>")
                    .contains("<a href=\"" + path + "?query-7-page=1\" class=\"wp-block-query-pagination-previous\">"
                            + "Previous Page</a>")
                    .contains(
                            "<div class=\"wp-block-query-pagination-numbers\"><a class=\"page-numbers\" href=\"?cst\">1"
                                    + "</a>\n<span aria-current=\"page\" class=\"page-numbers current\">2</span>\n"
                                    + "<a class=\"page-numbers\" href=\"?query-7-page=3&#038;cst\">3</a>\n"
                                    + "<a class=\"page-numbers\" href=\"?query-7-page=4&#038;cst\">4</a></div>")
                    .contains("<a href=\"" + path + "?query-7-page=3\" class=\"wp-block-query-pagination-next\">"
                            + "Next Page</a>")
                    .contains("<div class=\"wp-block-query-total\">4 results found</div>");

            // php: page 3 the same way
            String three = given().get(path + "?query-7-page=3")
                    .then()
                    .statusCode(200)
                    .extract()
                    .path("content.rendered");
            assertThat(three)
                    .contains("<h2 class=\"wp-block-post-title\">" + token + " 3</h2>")
                    .doesNotContain(token + " 2</h2>")
                    .contains("<a href=\"" + path + "?query-7-page=2\" class=\"wp-block-query-pagination-previous\">")
                    .contains("<span aria-current=\"page\" class=\"page-numbers current\">3</span>")
                    .contains("<a href=\"" + path + "?query-7-page=4\" class=\"wp-block-query-pagination-next\">");

            // php: the REST request's paged takes the place of cst in the numbers' links
            String paged = given().get(path + "?query-7-page=2&paged=5")
                    .then()
                    .statusCode(200)
                    .extract()
                    .path("content.rendered");
            assertThat(paged)
                    .contains("<a class=\"page-numbers\" href=\"?paged=5\">1</a>\n"
                            + "<span aria-current=\"page\" class=\"page-numbers current\">2</span>\n"
                            + "<a class=\"page-numbers\" href=\"?query-7-page=3&#038;paged=5\">3</a>")
                    .contains("<a href=\"" + path
                            + "?query-7-page=3&#038;paged=5\" class=\"wp-block-query-pagination-next\">");
        } finally {
            for (PostId post : made) {
                asSystem(() -> posts.delete(post, true));
            }
        }
    }

    private <T> T as(UserId user, Callable<T> work) throws Exception {
        return siteScope.call(MAIN, () -> runAs.call(user, work));
    }

    private <T> T asSystem(Callable<T> work) throws Exception {
        return siteScope.call(MAIN, () -> system.call(work));
    }
}
