package org.quarkword.restwp.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.agroal.api.AgroalDataSource;
import io.quarkus.test.QuarkusExtensionTest;
import io.restassured.response.Response;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.core.SiteId;
import org.quarkword.core.UserId;

/**
 * {@code GET /wp-block-editor/v1/navigation-fallback}: WordPress's refusal for every caller who may not create menus,
 * the newest published menu for an administrator, and the "Navigation" menu it creates when there is none, once
 * however many administrators ask at the same moment.
 */
class NavigationFallbackDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = RestApp.network(NavigationFallbackDbTest.class);

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private static final String ROUTE = "/wp-json/wp-block-editor/v1/navigation-fallback";

    private static final String CANNOT_CREATE = "Sorry, you are not allowed to create Navigation Menus as this user.";

    private record Site(AgroalDataSource data, SiteId id, String host, long admin, long editor) {}

    private static Site site() {
        AgroalDataSource data = Jdbc.dataSource();
        SiteId site = TestData.site(data);
        String host = Jdbc.strings(data, "select domain from qw_site where id = ?", site.value())
                .get(0);
        UserId admin = TestData.profile(data, "admin");
        TestData.member(data, site, admin, "[\"administrator\"]");
        UserId editor = TestData.profile(data, "editor");
        TestData.member(data, site, editor, "[\"editor\"]");
        return new Site(data, site, host, admin.value(), editor.value());
    }

    private static Response get(Site site, Long user, String target) {
        return Http.at(site.host(), user == null ? null : "test-" + user).get(target);
    }

    private static long menus(Site site) {
        return Jdbc.count(
                site.data(),
                "select count(*) from qw_post where site_id = ? and type = 'wp_navigation'",
                site.id().value());
    }

    private static JsonNode json(Response response) {
        try {
            return MAPPER.readTree(response.asString());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Test
    void whoMayNotCreateMenusIsRefusedAndNothingIsWritten() {
        Site site = site();
        Response anonymous = get(site, null, ROUTE);
        assertThat(anonymous.statusCode()).isEqualTo(401);
        assertThat(json(anonymous).toString())
                .isEqualTo("{\"code\":\"rest_cannot_create\",\"message\":\"" + CANNOT_CREATE
                        + "\",\"data\":{\"status\":401}}");
        // an editor publishes posts but holds no edit_theme_options
        Response editor = get(site, site.editor(), ROUTE);
        assertThat(editor.statusCode()).isEqualTo(403);
        assertThat(json(editor).path("code").textValue()).isEqualTo("rest_cannot_create");
        assertThat(menus(site)).isZero();
    }

    @Test
    void concurrentAdministratorsCreateOneMenu() throws Exception {
        for (int round = 0; round < 3; round++) {
            Site site = site();
            List<Callable<Object>> callers = new ArrayList<>();
            for (int i = 0; i < 4; i++) {
                callers.add(() -> get(site, site.admin(), ROUTE));
            }
            List<Object> answers = Races.run(callers);
            List<Long> ids = new ArrayList<>();
            for (Object answer : answers) {
                assertThat(answer).isInstanceOf(Response.class);
                Response response = (Response) answer;
                assertThat(response.statusCode()).as(response.asString()).isEqualTo(200);
                ids.add(json(response).path("id").longValue());
            }
            assertThat(ids).containsOnly(ids.get(0));
            assertThat(menus(site)).isEqualTo(1);
            long id = ids.get(0);
            assertThat(Jdbc.strings(
                            site.data(),
                            "select concat(title, '|', slug, '|', status, '|', content) from qw_post where id = ?",
                            id))
                    .containsExactly("Navigation|navigation|publish|<!-- wp:page-list /-->");
            assertThat(Jdbc.count(site.data(), "select author_id from qw_post where id = ?", id))
                    .isEqualTo(site.admin());
            // WordPress's answer: the id and the menu's route as an embeddable self link
            JsonNode answer = json((Response) answers.get(0));
            assertThat(answer.at("/_links/self/0/href").textValue())
                    .isEqualTo("http://" + site.host() + "/wp-json/wp/v2/navigation/" + id);
            assertThat(answer.at("/_links/self/0/embeddable").booleanValue()).isTrue();
        }
    }

    @Test
    void theNewestPublishedMenuIsAnsweredAndEmbedded() {
        Site site = site();
        TestData.post(site.data(), site.id(), UserId.of(site.admin()), "wp_navigation", "draft");
        long menu = TestData.post(site.data(), site.id(), UserId.of(site.admin()), "wp_navigation", "publish")
                .value();
        Response answer = get(site, site.admin(), ROUTE + "?_embed");
        assertThat(answer.statusCode()).isEqualTo(200);
        JsonNode body = json(answer);
        assertThat(body.path("id").longValue()).isEqualTo(menu);
        // the menu embedded in the embed context, which WordPress widens for menus: status, raw title and content
        JsonNode embedded = body.at("/_embedded/self/0");
        assertThat(embedded.path("id").longValue()).isEqualTo(menu);
        assertThat(embedded.path("status").textValue()).isEqualTo("publish");
        assertThat(embedded.at("/title/raw").isTextual()).isTrue();
        assertThat(embedded.at("/content/raw").isTextual()).isTrue();
        assertThat(embedded.at("/content/block_version").isIntegralNumber()).isTrue();
        assertThat(embedded.has("date_gmt")).isFalse();
        assertThat(menus(site)).isEqualTo(2);
        // the menu's item GET declares no excerpt_length: menus have no excerpt
        JsonNode item = json(Http.at(site.host(), "test-" + site.admin()).options("/wp-json/wp/v2/navigation/" + menu));
        List<String> args = new ArrayList<>();
        item.at("/endpoints/0/args").fieldNames().forEachRemaining(args::add);
        assertThat(args).containsExactly("id", "context", "password");
        // _fields=id: the id alone
        assertThat(json(get(site, site.admin(), ROUTE + "?_fields=id")).toString())
                .isEqualTo("{\"id\":" + menu + "}");
    }
}
