package org.quarkword.it.restwp;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import io.quarkus.test.keycloak.client.KeycloakTestClient;
import io.restassured.http.ContentType;
import io.restassured.path.json.JsonPath;
import io.restassured.specification.RequestSpecification;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * A REST collection sets each post's post data up before its content renders, as WordPress's posts controller does
 * with {@code setup_postdata} for every post it answers: a custom loop in one post's content leaves the post data on
 * its item for the rest of that post (WordPress has no main query post to reset to in a REST request), and the next
 * posts show their own. Each post prints {@code get_the_content()} without a post through the {@code qw-it/post-data}
 * block ({@link ItPostDataBlocks}); the expected texts are a php run's of WordPress 7.1.3 on the same posts, with this
 * application's addresses put in.
 */
@QuarkusTest
@TestProfile(PostDataCollectionDbTest.PostDataBlocks.class)
class PostDataCollectionDbTest {

    /** An application with the {@link ItPostDataBlocks} blocks, kept apart from the parity comparison's. */
    public static class PostDataBlocks implements QuarkusTestProfile {
        @Override
        public Map<String, String> getConfigOverrides() {
            return Map.of(ItPostDataBlocks.PROFILE, "true");
        }
    }

    KeycloakTestClient keycloak = new KeycloakTestClient();

    private RequestSpecification as(String user) {
        RequestSpecification request = given().header("Host", "localhost");
        return user == null ? request : request.auth().oauth2(keycloak.getAccessToken(user));
    }

    @Test
    void eachPostOfACollectionShowsItsOwnPostData() {
        Map<String, String> shown = collection("");
        String bet = shown.get("link:Bet");
        assertThat(shown.get("Alef")).isEqualTo("Xenon one two three");
        assertThat(shown.get("Bet"))
                .isEqualTo("Bet teaser words  <a href=\"" + bet + "#more-" + shown.get("id:Bet")
                        + "\" class=\"more-link\"><span aria-label=\"Continue reading Bet\">(more&hellip;)</span></a>");
        assertThat(shown.get("Gimel")).isEqualTo("Gimel own words");
    }

    /**
     * The loop's item is a password-protected page the visitor has not unlocked: its own password form shows in the
     * post that holds the loop, never its content (WordPress shows the content), and the next posts show their own.
     */
    @Test
    void aProtectedLoopItemShowsItsPasswordFormOnly() {
        Map<String, String> shown = collection("pw");
        assertThat(shown.get("Alef"))
                .startsWith("<form action=\"")
                .contains("class=\"post-password-form\"")
                .contains("pwbox-" + shown.get("id:Xenon"))
                .doesNotContain("Xenon one");
        assertThat(shown.get("Bet")).startsWith("Bet teaser words  <a href=");
        assertThat(shown.get("Gimel")).isEqualTo("Gimel own words");
    }

    /**
     * Writes the page Xenon (with {@code password}) and the posts Alef (a loop over Xenon, then the probe), Bet and
     * Gimel (each two content pages, the probe on the second), then reads the three posts in that order as a visitor.
     * Answers each post's probe text by title, plus {@code id:<title>} and {@code link:<title>}.
     */
    private Map<String, String> collection(String password) {
        String token = "t" + UUID.randomUUID().toString().replace("-", "").substring(0, 10);
        int xenon = create(
                "pages",
                Map.of(
                        "title",
                        "Xenon " + token,
                        "content",
                        "Xenon one two three<!--nextpage-->Xenon page two",
                        "status",
                        "publish",
                        "password",
                        password));
        Map<String, String> contents = new LinkedHashMap<>();
        contents.put("Alef", "<!-- wp:qw-it/loop {\"post\":" + xenon + "} /--><!-- wp:qw-it/post-data /-->");
        contents.put(
                "Bet", "Bet teaser words <!--more--> Bet rest<!--nextpage-->Bet page two<!-- wp:qw-it/post-data /-->");
        contents.put("Gimel", "Gimel own words<!--nextpage-->Gimel two<!-- wp:qw-it/post-data /-->");
        Map<String, Integer> ids = new LinkedHashMap<>();
        contents.forEach((title, content) ->
                ids.put(title, create("posts", Map.of("title", title, "content", content, "status", "publish"))));
        JsonPath answer = as(null).get("/wp-json/wp/v2/posts?orderby=include&include="
                        + ids.values().stream()
                                .map(String::valueOf)
                                .reduce((a, b) -> a + "," + b)
                                .orElseThrow())
                .then()
                .statusCode(200)
                .extract()
                .jsonPath();
        Map<String, String> shown = new LinkedHashMap<>();
        shown.put("id:Xenon", Integer.toString(xenon));
        List<Map<String, Object>> items = answer.getList("$");
        assertThat(items).hasSize(3);
        for (Map<String, Object> item : items) {
            @SuppressWarnings("unchecked")
            String title = ((Map<String, String>) item.get("title")).get("rendered");
            @SuppressWarnings("unchecked")
            String rendered = ((Map<String, String>) item.get("content")).get("rendered");
            shown.put(title, probe(rendered));
            shown.put("id:" + title, item.get("id").toString());
            shown.put("link:" + title, (String) item.get("link"));
        }
        assertThat(List.copyOf(shown.keySet()))
                .contains("Alef", "Bet", "Gimel")
                .containsSubsequence("Alef", "Bet", "Gimel");
        return shown;
    }

    /** The text between the probe's {@code [[PD} and {@code PD]]}. */
    private static String probe(String rendered) {
        int start = rendered.indexOf("[[PD");
        int end = rendered.indexOf("PD]]", start + 4);
        return start < 0 || end < 0 ? "(no probe) " + rendered : rendered.substring(start + 4, end);
    }

    private int create(String route, Map<String, Object> body) {
        return as("alice")
                .contentType(ContentType.JSON)
                .body(body)
                .post("/wp-json/wp/v2/" + route)
                .then()
                .statusCode(201)
                .extract()
                .path("id");
    }
}
