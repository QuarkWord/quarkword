package org.quarkword.it.theme;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.equalTo;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.keycloak.client.KeycloakTestClient;
import io.restassured.http.ContentType;
import io.restassured.response.Response;
import io.restassured.specification.RequestSpecification;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * A network whose fifteen themes are packaged in the application, over HTTP with real Keycloak tokens: JVM mode here,
 * the packaged application in {@code ThemeAppIT}, a native executable in CI. The main site is {@code localhost} at
 * {@code /} and keeps the default theme {@code qwa-classic}; a test that switches a theme does it on a new site in a
 * subdirectory, as WordPress's theme switch does, by writing the site's {@code stylesheet} and {@code template}
 * options. alice is a network administrator. Every expected record is WordPress 7.1.3's for the same theme, its host
 * and REST prefix replaced by this site's address.
 */
@QuarkusTest
class ThemeAppDbTest {

    static final ObjectMapper JSON = new ObjectMapper();

    /** Obtains tokens from the Dev Services Keycloak (in the IT, Quarkus hands it the Dev Services context). */
    KeycloakTestClient keycloak = new KeycloakTestClient();

    /** A request to the network's host as {@code user}, or an anonymous one for null; redirects are not followed. */
    RequestSpecification as(String user) {
        RequestSpecification request =
                given().header("Host", "localhost").redirects().follow(false);
        return user == null ? request : request.auth().oauth2(keycloak.getAccessToken(user));
    }

    @Test
    void seedsTheDefaultTheme() {
        // the main site existed before the application started: its options are written at start-up
        assertThat(option("", "stylesheet")).isEqualTo("{\"value\":\"qwa-classic\"}");
        assertThat(option("", "template")).isEqualTo("{\"value\":\"qwa-classic\"}");
        // a new site gets them when it is created
        String site = newSite();
        assertThat(option(site, "stylesheet")).isEqualTo("{\"value\":\"qwa-classic\"}");
        assertThat(option(site, "template")).isEqualTo("{\"value\":\"qwa-classic\"}");
        assertThat(option(site, "current_theme")).isEqualTo("{}");
        // and the default theme is its active theme
        assertThat(stylesheets(as("alice").get(site + "/wp-json/wp/v2/themes?status=active")))
                .containsExactly("qwa-classic:active");
    }

    @Test
    void servesTheInstalledThemes() {
        // every installed theme, in the order WordPress lists them (by the bytes of <stylesheet>/style.css): the test
        // themes, then WordPress's default theme from the test jar
        Response all = as("alice").get("/wp-json/wp/v2/themes");
        all.then().statusCode(200).header("X-WP-Total", "15").header("X-WP-TotalPages", "1");
        assertThat(stylesheets(all))
                .containsExactly(
                        "qwa-block:inactive",
                        "qwa-child2:inactive",
                        "qwa-classic:active",
                        "qwa-five:inactive",
                        "qwa-headers:inactive",
                        "qwa-noname:inactive",
                        "qwa-sup:inactive",
                        "qwa-\u00e9:inactive",
                        "qwapiq:inactive",
                        "qwcanvas:inactive",
                        "qwhybrid:inactive",
                        "qwhybridkid:inactive",
                        "qwpatterns:inactive",
                        "qwshellq:inactive",
                        "twentytwentyfive:inactive");
        // the active theme's record, as WordPress answers it for the same theme
        Response item = as("alice").get("/wp-json/wp/v2/themes/qwa-classic");
        item.then().statusCode(200).header("Allow", "GET");
        JsonNode theme = json(item.asString());
        assertThat(theme.get("default_template_types").size()).isEqualTo(26);
        assertThat(theme.get("default_template_part_areas").size()).isEqualTo(4);
        assertThat(withoutDefaults(theme).toString()).isEqualTo(expected(CLASSIC_ITEM, "localhost"));
        // an anonymous caller may not list them
        as(null).get("/wp-json/wp/v2/themes").then().statusCode(401).body("code", equalTo("rest_cannot_view_themes"));
    }

    @Test
    void aSiteSwitchedToAChild() {
        String site = newSite();
        setOption(site, "stylesheet", "\"qwa-child2\"");
        setOption(site, "template", "\"qwa-block\"");
        String host = "localhost" + site;
        // the child is active on that site, with its parent's template URI and the block theme's supports
        Response item = as("alice").get(site + "/wp-json/wp/v2/themes/qwa-child2?context=edit");
        item.then().statusCode(200);
        assertThat(withoutDefaults(json(item.asString())).toString()).isEqualTo(expected(CHILD2_ADMIN, host));
        assertThat(stylesheets(as("alice").get(site + "/wp-json/wp/v2/themes?status=active")))
                .containsExactly("qwa-child2:active");
        // the site's index links its own active theme
        assertThat(json(as("alice").get(site + "/wp-json/").asString())
                        .at("/_links/wp:active-theme/0/href")
                        .asText())
                .isEqualTo("http://" + host + "/wp-json/wp/v2/themes/qwa-child2");
        // the main site keeps its own
        assertThat(stylesheets(as("alice").get("/wp-json/wp/v2/themes?status=active")))
                .containsExactly("qwa-classic:active");
        assertThat(json(as("alice").get("/wp-json/").asString())
                        .at("/_links/wp:active-theme/0/href")
                        .asText())
                .isEqualTo("http://localhost/wp-json/wp/v2/themes/qwa-classic");
    }

    @Test
    void themeFileRoute() {
        // an installed theme's file, with its type, length and long-lived caching; the ?ver= of its URL is ignored
        for (String path : List.of(
                "/wp-content/themes/qwa-block/assets/a.css", "/wp-content/themes/qwa-block/assets/a.css?ver=0.7")) {
            Response file = as(null).get(path);
            assertThat(file.statusCode()).as(path).isEqualTo(200);
            assertThat(file.header("Content-Type")).as(path).isEqualTo("text/css");
            assertThat(file.header("Content-Length")).as(path).isEqualTo("7");
            assertThat(file.header("X-Content-Type-Options")).as(path).isEqualTo("nosniff");
            assertThat(file.header("Cache-Control")).as(path).isEqualTo("public, max-age=31536000, immutable");
            assertThat(file.asString()).as(path).isEqualTo("body{}\n");
        }
        // a theme whose name is not ASCII, by its encoded name, also below a site's address
        for (String path :
                List.of("/wp-content/themes/qwa-%C3%A9/style.css", "/s-any/wp-content/themes/qwa-%C3%A9/style.css")) {
            Response accent = as(null).urlEncodingEnabled(false).get(path);
            assertThat(accent.statusCode()).as(path).isEqualTo(200);
            assertThat(accent.asString()).as(path).isEqualTo("/*\nTheme Name: QWA Accent\n*/\n");
        }
        // never a theme's PHP file (in any case), its Qute folder, a file that is not installed, or a dot segment
        for (String path : List.of(
                "/wp-content/themes/qwa-classic/index.php",
                "/wp-content/themes/qwa-classic/INDEX.PHP",
                "/wp-content/themes/qwa-block/qute/index.html",
                "/wp-content/themes/qwa-block/assets/b.css",
                "/wp-content/themes/QWA-Block/assets/a.css",
                "/wp-content/themes/qwa-block/%2e%2e/qwa-sup/quarkword-theme.json")) {
            Response refused = as(null).urlEncodingEnabled(false).get(path);
            assertThat(refused.statusCode()).as(path).isEqualTo(404);
            assertThat(refused.asString()).as(path).isEmpty();
            assertThat(refused.header("Cache-Control")).as(path).isNull();
        }
    }

    @Test
    void editorSettingsFollowTheTheme() {
        String site = newSite();
        setOption(site, "stylesheet", "\"qwa-five\"");
        setOption(site, "template", "\"qwa-five\"");
        long post = as("alice")
                .contentType(ContentType.JSON)
                .body(Map.of("title", "Editor " + token(), "status", "draft"))
                .post(site + "/wp-json/wp/v2/posts")
                .then()
                .statusCode(201)
                .extract()
                .jsonPath()
                .getLong("id");
        Response editor = as("alice").get(site + "/wp-json/quarkword/v1/editor/post/" + post);
        editor.then().statusCode(200);
        JsonNode settings = json(editor.asString()).get("settings");
        // a block theme with a theme.json that declares post formats: WordPress's values for the same theme
        ObjectNode nine = JSON.createObjectNode();
        for (String key : List.of(
                "alignWide",
                "disableCustomColors",
                "disableCustomFontSizes",
                "disableCustomGradients",
                "disableLayoutStyles",
                "disablePostFormats",
                "supportsLayout",
                "supportsTemplateMode",
                "__unstableIsBlockBasedTheme")) {
            nine.set(key, settings.get(key));
        }
        assertThat(nine.toString())
                .isEqualTo(
                        "{\"alignWide\":false,\"disableCustomColors\":false,\"disableCustomFontSizes\":false,"
                                + "\"disableCustomGradients\":false,\"disableLayoutStyles\":false,\"disablePostFormats\":false,"
                                + "\"supportsLayout\":true,\"supportsTemplateMode\":true,\"__unstableIsBlockBasedTheme\":true}");
    }

    /** A new site at {@code /<token>/}, created as alice; answers its path without the trailing slash. */
    String newSite() {
        String path = "/" + token();
        as("alice")
                .contentType(ContentType.JSON)
                .body(Map.of("path", path + "/", "title", "Theme site"))
                .post("/it/sites")
                .then()
                .statusCode(200);
        return path;
    }

    /** The site's option as stored, as {@code {"value":...}}, or {@code {}} when there is none. */
    String option(String site, String name) {
        Response answer = as("alice").get(site + "/it/options/" + name);
        answer.then().statusCode(200);
        return json(answer.asString()).toString();
    }

    /** Writes the site's option {@code name} as the JSON value {@code json}, as alice. */
    void setOption(String site, String name, String json) {
        as("alice")
                .contentType(ContentType.JSON)
                .body(json)
                .put(site + "/it/options/" + name)
                .then()
                .statusCode(200);
    }

    /** {@code <stylesheet>:<status>} of each theme of a collection answer, in order. */
    static List<String> stylesheets(Response collection) {
        collection.then().statusCode(200);
        List<String> items = new ArrayList<>();
        for (JsonNode theme : json(collection.asString())) {
            items.add(
                    theme.get("stylesheet").asText() + ":" + theme.get("status").asText());
        }
        return items;
    }

    static String token() {
        return "t" + UUID.randomUUID().toString().replace("-", "").substring(0, 10);
    }

    static JsonNode json(String text) {
        try {
            return JSON.readTree(text);
        } catch (JsonProcessingException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** The record without the two lists every active theme has (their sizes are checked once). */
    static ObjectNode withoutDefaults(JsonNode record) {
        ObjectNode copy = ((ObjectNode) record).deepCopy();
        copy.remove(List.of("default_template_types", "default_template_part_areas"));
        return copy;
    }

    /** WordPress's recorded record with {@code host} for its host, in the same order and form. */
    static String expected(String recorded, String host) {
        return json(recorded.replace("HOST", host)).toString();
    }

    // WordPress's records for the same themes (its host is HOST). The user global styles link, which WordPress adds
    // after writing a global styles post on the first read, and the curie that comes only with it, are left out:
    // that post is never written on a read.

    static final String CLASSIC_ITEM =
            "{\"stylesheet\":\"qwa-classic\",\"template\":\"qwa-classic\",\"requires_php\":\"\","
                    + "\"requires_wp\":\"\",\"textdomain\":\"qwa-classic\",\"version\":\"2.0\",\"screenshot\":\"\","
                    + "\"author\":{\"raw\":\"\",\"rendered\":\"Anonymous\"},\"author_uri\":{\"raw\":\"\",\"rendered\":\"\"},"
                    + "\"description\":{\"raw\":\"\",\"rendered\":\"\"},\"name\":{\"raw\":\"QWA Classic\","
                    + "\"rendered\":\"QWA Classic\"},\"tags\":{\"raw\":[],\"rendered\":\"\"},\"theme_uri\":{\"raw\":\"\","
                    + "\"rendered\":\"\"},\"status\":\"active\",\"theme_supports\":{\"align-wide\":false,"
                    + "\"automatic-feed-links\":false,\"block-templates\":false,\"block-template-parts\":false,"
                    + "\"custom-background\":false,\"custom-header\":false,\"custom-logo\":false,"
                    + "\"customize-selective-refresh-widgets\":false,\"dark-editor-style\":false,"
                    + "\"disable-custom-colors\":false,\"disable-custom-font-sizes\":false,"
                    + "\"disable-custom-gradients\":false,\"disable-layout-styles\":false,\"editor-color-palette\":false,"
                    + "\"editor-font-sizes\":false,\"editor-gradient-presets\":false,\"editor-spacing-sizes\":false,"
                    + "\"editor-styles\":false,\"html5\":false,\"formats\":[\"standard\"],\"post-thumbnails\":false,"
                    + "\"responsive-embeds\":false,\"title-tag\":false,\"wp-block-styles\":false},\"is_block_theme\":false,"
                    + "\"stylesheet_uri\":\"http://HOST/wp-content/themes/qwa-classic\","
                    + "\"template_uri\":\"http://HOST/wp-content/themes/qwa-classic\","
                    + "\"_links\":{\"self\":[{\"href\":\"http://HOST/wp-json/wp/v2/themes/qwa-classic\","
                    + "\"targetHints\":{\"allow\":[\"GET\"]}}],"
                    + "\"collection\":[{\"href\":\"http://HOST/wp-json/wp/v2/themes\"}]}}";

    static final String CHILD2_ADMIN =
            "{\"stylesheet\":\"qwa-child2\",\"template\":\"qwa-block\",\"requires_php\":\"\",\"requires_wp\":\"\","
                    + "\"textdomain\":\"qwa-child2\",\"version\":\"5.0\",\"screenshot\":\"\",\"author\":{\"raw\":\"\","
                    + "\"rendered\":\"Anonymous\"},\"author_uri\":{\"raw\":\"\",\"rendered\":\"\"},"
                    + "\"description\":{\"raw\":\"\",\"rendered\":\"\"},\"name\":{\"raw\":\"QWA Child Two\","
                    + "\"rendered\":\"QWA Child Two\"},\"tags\":{\"raw\":[],\"rendered\":\"\"},\"theme_uri\":{\"raw\":\"\","
                    + "\"rendered\":\"\"},\"status\":\"active\",\"theme_supports\":{\"align-wide\":false,"
                    + "\"automatic-feed-links\":true,\"block-templates\":true,\"block-template-parts\":false,"
                    + "\"custom-background\":false,\"custom-header\":false,\"custom-logo\":false,"
                    + "\"customize-selective-refresh-widgets\":false,\"dark-editor-style\":false,"
                    + "\"disable-custom-colors\":false,\"disable-custom-font-sizes\":false,"
                    + "\"disable-custom-gradients\":false,\"disable-layout-styles\":false,\"editor-color-palette\":false,"
                    + "\"editor-font-sizes\":false,\"editor-gradient-presets\":false,\"editor-spacing-sizes\":false,"
                    + "\"editor-styles\":true,\"html5\":[\"comment-form\",\"comment-list\",\"search-form\",\"gallery\","
                    + "\"caption\",\"style\",\"script\"],\"formats\":[\"standard\"],\"post-thumbnails\":true,"
                    + "\"responsive-embeds\":true,\"title-tag\":false,\"wp-block-styles\":false},\"is_block_theme\":true,"
                    + "\"stylesheet_uri\":\"http://HOST/wp-content/themes/qwa-child2\","
                    + "\"template_uri\":\"http://HOST/wp-content/themes/qwa-block\","
                    + "\"_links\":{\"self\":[{\"href\":\"http://HOST/wp-json/wp/v2/themes/qwa-child2\","
                    + "\"targetHints\":{\"allow\":[\"GET\"]}}],"
                    + "\"collection\":[{\"href\":\"http://HOST/wp-json/wp/v2/themes\"}],"
                    + "\"wp:export-theme\":[{\"targetHints\":{\"allow\":[\"GET\"]},"
                    + "\"href\":\"http://HOST/wp-json/wp-block-editor/v1/export\"}],\"curies\":[{\"name\":\"wp\","
                    + "\"href\":\"https://api.w.org/{rel}\",\"templated\":true}]}}";
}
