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
 * request's own address, and a calendar that reads the request's {@code w}; the block renderer renders a server-side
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

    private <T> T as(UserId user, Callable<T> work) throws Exception {
        return siteScope.call(MAIN, () -> runAs.call(user, work));
    }

    private <T> T asSystem(Callable<T> work) throws Exception {
        return siteScope.call(MAIN, () -> system.call(work));
    }
}
