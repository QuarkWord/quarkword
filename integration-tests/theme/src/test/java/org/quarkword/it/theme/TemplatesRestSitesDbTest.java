package org.quarkword.it.theme;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.arc.Arc;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.keycloak.client.KeycloakTestClient;
import io.restassured.http.ContentType;
import io.restassured.response.Response;
import io.restassured.specification.RequestSpecification;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.quarkword.persistence.SiteScopedNativeSql;

/**
 * The template and template part routes on two sites of the network, one on QuarkWord's own block theme
 * {@code qwrest} and one on its child {@code qwrestkid}, each with stored templates of its own: every list, item (by
 * id and by {@code wp_id}), lookup and the global styles theme item answers from the site's own rows and active theme,
 * none of those reads writes anything, and after a theme switch the next request shows the new theme.
 */
@QuarkusTest
// the reads-write-nothing check counts the network's whole tables, past the site filter
@SiteScopedNativeSql
class TemplatesRestSitesDbTest {

    /** Obtains tokens from the Dev Services Keycloak. */
    KeycloakTestClient keycloak = new KeycloakTestClient();

    /** A request to the network's host as {@code user}, or an anonymous one for null; redirects are not followed. */
    RequestSpecification as(String user) {
        RequestSpecification request =
                given().header("Host", "localhost").redirects().follow(false).urlEncodingEnabled(false);
        return user == null ? request : request.auth().oauth2(keycloak.getAccessToken(user));
    }

    @Test
    void rowsNeverCrossSites() {
        String a = TemplatesAppDbTest.themeSite(this::as, "qwrest", "qwrest");
        String b = TemplatesAppDbTest.themeSite(this::as, "qwrestkid", "qwrest");
        long aSingle = template(a, "wp_template", "single", "A single", "qwrest");
        long aHeader = template(a, "wp_template_part", "header", "A header", "qwrest");
        long bPage = template(b, "wp_template", "page", "B page", "qwrestkid");
        long bSingle = template(b, "wp_template", "single", "B single", "qwrest");
        // no read below writes: the posts, revisions and term assignments stay as they are, once the global styles
        // posts the two sites' theme switches seed (after their commits, on threads of their own) are there
        as("alice").get(a + "/it/global-styles/user").then().statusCode(200);
        as("alice").get(b + "/it/global-styles/user").then().statusCode(200);
        String before = settledCounts();

        // the lists: each site's rows under its active theme's name, then its theme's files
        List<String> aList = ids(get(a, "/templates"));
        assertThat(aList).startsWith("qwrest//single").contains("qwrest//home").doesNotContain("qwrestkid//page");
        assertThat(wpIds(get(a, "/templates"))).contains(aSingle).doesNotContain(bPage, bSingle);
        assertThat(ids(get(a, "/template-parts"))).startsWith("qwrest//header");
        List<String> bList = ids(get(b, "/templates"));
        assertThat(bList).startsWith("qwrestkid//page").contains("qwrestkid//single", "qwrestkid//home");
        assertThat(wpIds(get(b, "/templates"))).containsOnlyOnce(bPage).doesNotContain(aSingle, bSingle);
        assertThat(wpIds(get(b, "/template-parts"))).doesNotContain(aHeader);

        // items by id: rows of any theme name, but only the site's own
        assertThat(json(get(a, "/templates/qwrest//single")).get("wp_id").asLong())
                .isEqualTo(aSingle);
        assertThat(json(get(b, "/templates/qwrest//single")).get("wp_id").asLong())
                .isEqualTo(bSingle);
        assertThat(get(a, "/templates/qwrestkid//page").statusCode()).isEqualTo(404);
        assertThat(get(b, "/template-parts/qwrest//header").statusCode()).isEqualTo(404);

        // by wp_id: whatever the theme, never another site's row
        assertThat(wpIds(get(a, "/templates?wp_id=" + aSingle))).containsExactly(aSingle);
        assertThat(ids(get(a, "/templates?wp_id=" + bPage))).isEmpty();
        assertThat(ids(get(b, "/templates?wp_id=" + aSingle))).isEmpty();
        assertThat(wpIds(get(b, "/templates?wp_id=" + bSingle))).containsExactly(bSingle);
        assertThat(ids(get(b, "/template-parts?wp_id=" + aHeader))).isEmpty();

        // lookups resolve through each site's rows and theme
        assertThat(json(get(a, "/templates/lookup?slug=single-post-first-post"))
                        .get("wp_id")
                        .asLong())
                .isEqualTo(aSingle);
        assertThat(json(get(b, "/templates/lookup?slug=single-post-first-post"))
                        .get("id")
                        .asText())
                .isEqualTo("qwrestkid//single");
        assertThat(json(get(b, "/templates/lookup?slug=page-sample-page"))
                        .get("wp_id")
                        .asLong())
                .isEqualTo(bPage);

        // the global styles theme item of each site's active theme only
        assertThat(get(a, "/global-styles/themes/qwrest").statusCode()).isEqualTo(200);
        assertThat(get(b, "/global-styles/themes/qwrest").statusCode()).isEqualTo(404);
        assertThat(get(b, "/global-styles/themes/qwrestkid").statusCode()).isEqualTo(200);

        assertThat(counts()).isEqualTo(before);

        // a theme switch shows on the next request: the child's files under its name, the parent's rows unlisted
        TemplatesAppDbTest.setOption(this::as, a, "stylesheet", "\"qwrestkid\"");
        List<String> switched = ids(get(a, "/templates"));
        assertThat(switched).contains("qwrestkid//single", "qwrestkid//home").doesNotContain("qwrest//single");
        assertThat(get(a, "/templates/qwrest//home").statusCode()).isEqualTo(404);
        assertThat(json(get(a, "/templates/qwrest//single"))
                        .get("has_theme_file")
                        .asBoolean())
                .isFalse();
        assertThat(get(a, "/global-styles/themes/qwrestkid").statusCode()).isEqualTo(200);
        TemplatesAppDbTest.setOption(this::as, a, "stylesheet", "\"qwrest\"");
        assertThat(json(get(a, "/templates/qwrest//single"))
                        .get("has_theme_file")
                        .asBoolean())
                .isTrue();
    }

    /** Stores a published template of {@code type} on {@code site}, written by alice; answers its id. */
    long template(String site, String type, String slug, String title, String theme) {
        long alice = json(as("alice").get(site + "/it/me")).get("user").asLong();
        Response created = as("alice")
                .contentType(ContentType.JSON)
                .body(Map.of(
                        "type", type,
                        "status", "publish",
                        "slug", slug,
                        "title", title,
                        "author", alice,
                        "themes", List.of(theme),
                        "content", "<!-- wp:paragraph -->\n<p>" + title + "</p>\n<!-- /wp:paragraph -->"))
                .post(site + "/it/templates");
        created.then().statusCode(200);
        return json(created).get("id").asLong();
    }

    /** {@link #counts()} once two readings a second apart agree (at most 30 seconds). */
    static String settledCounts() {
        String last = counts();
        for (int i = 0; i < 30; i++) {
            try {
                Thread.sleep(1_000);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException(e);
            }
            String now = counts();
            if (now.equals(last)) {
                return now;
            }
            last = now;
        }
        throw new IllegalStateException("the tables kept changing: " + last);
    }

    /** The rows of the posts, revisions and term assignments tables, past the services. */
    static String counts() {
        AgroalDataSource dataSource = Arc.container()
                .instance(AgroalDataSource.class, new DataSource.DataSourceLiteral("quarkword"))
                .get();
        StringBuilder counts = new StringBuilder();
        for (String table : List.of("qw_post", "qw_revision", "qw_term_assignment", "qw_term")) {
            try (Connection connection = dataSource.getConnection();
                    PreparedStatement statement = connection.prepareStatement("select count(*) from " + table);
                    ResultSet result = statement.executeQuery()) {
                result.next();
                counts.append(table).append('=').append(result.getLong(1)).append(' ');
            } catch (SQLException e) {
                throw new IllegalStateException(e);
            }
        }
        return counts.toString();
    }

    Response get(String site, String route) {
        Response answer = as("alice").get(site + "/wp-json/wp/v2" + route);
        assertThat(answer.statusCode()).as(site + route).isIn(200, 404);
        return answer;
    }

    static JsonNode json(Response answer) {
        return ThemeAppDbTest.json(answer.asString());
    }

    static List<String> ids(Response list) {
        List<String> ids = new ArrayList<>();
        json(list).forEach(item -> ids.add(item.get("id").asText()));
        return ids;
    }

    static List<Long> wpIds(Response list) {
        List<Long> ids = new ArrayList<>();
        json(list).forEach(item -> ids.add(item.get("wp_id").asLong()));
        return ids;
    }
}
