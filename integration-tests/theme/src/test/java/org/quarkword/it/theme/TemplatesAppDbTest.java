package org.quarkword.it.theme;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.keycloak.client.KeycloakTestClient;
import io.restassured.http.ContentType;
import io.restassured.response.Response;
import io.restassured.specification.RequestSpecification;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import org.junit.jupiter.api.Test;

/**
 * Templates and template parts in the theme application, on both databases: sites of the network switched to the
 * hybrid theme {@code qwhybrid} (Qute templates beside block templates and parts) or its child {@code qwhybridkid}
 * (a {@code style.css} only), as WordPress's theme switch does. Each expected value is the one WordPress 7.1.3 gave
 * for the same theme files and request, a recorded PHP winner written as its Qute template
 * ({@code qwhybrid/single.php} as {@code qute/single.html} of {@code qwhybrid}). The resolved template and a rendered
 * block are read through the application's test probe, since no page prints them yet; the REST checks go through
 * WordPress's REST API. {@code ThemeAppIT} repeats the template resolution on the packaged application.
 */
@QuarkusTest
class TemplatesAppDbTest {

    /** Obtains tokens from the Dev Services Keycloak. */
    KeycloakTestClient keycloak = new KeycloakTestClient();

    /** A request to the network's host as {@code user}, or an anonymous one for null; redirects are not followed. */
    RequestSpecification as(String user) {
        RequestSpecification request =
                given().header("Host", "localhost").redirects().follow(false);
        return user == null ? request : request.auth().oauth2(keycloak.getAccessToken(user));
    }

    @Test
    void resolvesHybridTemplates() {
        resolvesHybridTemplates(this::as);
    }

    @Test
    void theProbeRefusesVisitors() {
        // the probe is test scaffolding for callers with manage_options: a visitor gets 403, on any site
        String site = themeSite(this::as, "qwhybrid", "qwhybrid");
        for (String prefix : List.of("", site)) {
            as(null).queryParam("path", prefix + "/hello-world/")
                    .get(prefix + "/it/probe/template")
                    .then()
                    .statusCode(403);
            as(null).queryParam("markup", "<!-- wp:template-part {\"slug\":\"header\"} /-->")
                    .get(prefix + "/it/probe/blocks")
                    .then()
                    .statusCode(403);
        }
    }

    @Test
    void aChildThemeRendersItsParentsTemplatePart() {
        String site = themeSite(this::as, "qwhybridkid", "qwhybrid");
        // the parent's part file, with the area its theme.json gives, the child having no theme.json of its own
        assertThat(rendered(this::as, site, "<!-- wp:template-part {\"slug\":\"header\"} /-->"))
                .isEqualTo("<header class=\"wp-block-template-part\"><p class=\"wp-block-paragraph\">qwhybrid part"
                        + " header</p>\n</header>");
        // the parent's own name is another theme while its child is active
        assertThat(rendered(this::as, site, "<!-- wp:template-part {\"slug\":\"header\",\"theme\":\"qwhybrid\"} /-->"))
                .isEmpty();
    }

    @Test
    void restChecksAPagesTemplateAgainstTheThemesOffer() {
        String site = themeSite(this::as, "qwhybrid", "qwhybrid");
        long page = as("alice")
                .contentType(ContentType.JSON)
                .body(Map.of("title", "Templates", "status", "publish"))
                .post(site + "/wp-json/wp/v2/pages")
                .then()
                .statusCode(201)
                .extract()
                .jsonPath()
                .getLong("id");
        // a template the theme does not offer to pages is refused, with the list of those it does
        Response refused = as("alice")
                .contentType(ContentType.JSON)
                .body(Map.of("template", "nope"))
                .put(site + "/wp-json/wp/v2/pages/" + page);
        assertThat(refused.statusCode()).isEqualTo(400);
        JsonNode body = ThemeAppDbTest.json(refused.asString());
        assertThat(body.get("code").asText()).isEqualTo("rest_invalid_param");
        assertThat(body.get("message").asText()).isEqualTo("Invalid parameter(s): template");
        assertThat(fileOrderFree(body.at("/data/params/template").asText()))
                .isEqualTo(fileOrderFree("template is not one of page-templates/classic-tpl.php, tpl-unlisted,"
                        + " category-news, tpl-default."));
        // one it offers to pages is stored and answered
        Response accepted = as("alice")
                .contentType(ContentType.JSON)
                .body(Map.of("template", "tpl-default"))
                .put(site + "/wp-json/wp/v2/pages/" + page);
        assertThat(accepted.statusCode()).isEqualTo(200);
        assertThat(ThemeAppDbTest.json(accepted.asString()).get("template").asText())
                .isEqualTo("tpl-default");
        assertThat(ThemeAppDbTest.json(as("alice")
                                .get(site + "/wp-json/wp/v2/pages/" + page + "?context=edit")
                                .asString())
                        .get("template")
                        .asText())
                .isEqualTo("tpl-default");
    }

    /**
     * A single post and a category archive on a {@code qwhybrid} site: the post's Qute template, and the category's
     * block template file, which WordPress prefers to the theme's general Qute category template.
     */
    static void resolvesHybridTemplates(Function<String, RequestSpecification> as) {
        String site = themeSite(as, "qwhybrid", "qwhybrid");
        long news = as.apply("alice")
                .contentType(ContentType.JSON)
                .body(Map.of("name", "News", "slug", "news"))
                .post(site + "/wp-json/wp/v2/categories")
                .then()
                .statusCode(201)
                .extract()
                .jsonPath()
                .getLong("id");
        as.apply("alice")
                .contentType(ContentType.JSON)
                .body(Map.of(
                        "title",
                        "Hello world!",
                        "slug",
                        "hello-world",
                        "status",
                        "publish",
                        "categories",
                        List.of(news)))
                .post(site + "/wp-json/wp/v2/posts")
                .then()
                .statusCode(201);

        assertThat(template(as, site, "/hello-world/"))
                .isEqualTo(
                        "{\"type\":\"single\",\"kind\":\"qute\",\"theme\":\"qwhybrid\",\"file\":\"qute/single.html\"}");
        assertThat(template(as, site, "/category/news/"))
                .isEqualTo("{\"type\":\"category\",\"kind\":\"block\",\"id\":\"qwhybrid//category-news\","
                        + "\"source\":\"theme\",\"content\":\"<!-- wp:paragraph --><p>qwhybrid file category-news</p>"
                        + "<!-- /wp:paragraph -->\\n\"}");
    }

    /**
     * A new site of the network whose active theme is {@code stylesheet} with its {@code template}, with
     * {@code /%postname%/} permalinks; answers its path without the trailing slash.
     */
    static String themeSite(Function<String, RequestSpecification> as, String stylesheet, String template) {
        String site = "/" + ThemeAppDbTest.token();
        as.apply("alice")
                .contentType(ContentType.JSON)
                .body(Map.of("path", site + "/", "title", "Templates"))
                .post("/it/sites")
                .then()
                .statusCode(200);
        setOption(as, site, "stylesheet", "\"" + stylesheet + "\"");
        setOption(as, site, "template", "\"" + template + "\"");
        setOption(as, site, "permalink_structure", "\"/%postname%/\"");
        return site;
    }

    /** The template a visitor's request for {@code path} below the site resolves to, as the probe answers it. */
    static String template(Function<String, RequestSpecification> as, String site, String path) {
        Response answer = as.apply("alice").queryParam("path", site + path).get(site + "/it/probe/template");
        answer.then().statusCode(200);
        return ThemeAppDbTest.json(answer.asString()).toString();
    }

    /** {@code markup} rendered on the site as a visitor, through the probe. */
    static String rendered(Function<String, RequestSpecification> as, String site, String markup) {
        Response answer = as.apply("alice").queryParam("markup", markup).get(site + "/it/probe/blocks");
        answer.then().statusCode(200);
        return ThemeAppDbTest.json(answer.asString()).get("html").asText();
    }

    static void setOption(Function<String, RequestSpecification> as, String site, String name, String json) {
        as.apply("alice")
                .contentType(ContentType.JSON)
                .body(json)
                .put(site + "/it/options/" + name)
                .then()
                .statusCode(200);
    }

    /**
     * A refusal's list of templates with the theme's block template files that end it sorted: WordPress lists those
     * files in the order its directory listing gives, which depends on the file system, and QuarkWord sorts them.
     */
    static String fileOrderFree(String message) {
        String prefix = "template is not one of ";
        assertThat(message).startsWith(prefix).endsWith(".");
        List<String> keys = new ArrayList<>(
                List.of(message.substring(prefix.length(), message.length() - 1).split(", ")));
        List<String> files = List.of("tpl-unlisted", "category-news", "tpl-default", "tpl-posts");
        int first = keys.size();
        while (first > 0 && files.contains(keys.get(first - 1))) {
            first--;
        }
        List<String> free = new ArrayList<>(keys.subList(0, first));
        free.addAll(keys.subList(first, keys.size()).stream().sorted().toList());
        return prefix + String.join(", ", free) + ".";
    }
}
