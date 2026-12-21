package org.quarkword.restwp.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.agroal.api.AgroalDataSource;
import io.quarkus.test.QuarkusExtensionTest;
import io.restassured.response.Response;
import io.restassured.specification.RequestSpecification;
import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Alternative;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.core.PostId;
import org.quarkword.core.SiteId;
import org.quarkword.core.UserId;
import org.quarkword.core.theme.PageTemplateCatalog;

/**
 * The {@code template} field of a post or page write and the block editor's {@code availableTemplates}, against the
 * page templates the active theme offers (a catalog each test sets): a value empty in PHP's sense, the stored
 * template or an offered key passes, anything else is refused with WordPress's message listing the offered keys; a
 * create stores an offered key and {@code ""} for anything else; the editor gets the offer after WordPress's default
 * entry, or {@code []} when nothing is offered. The offers are WordPress's own lists for a page and a post of a
 * hybrid test theme, and every answer is the one WordPress gave for the same request.
 */
class TemplateFieldDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = RestApp.network(
            TemplateFieldDbTest.class, OfferedTemplates.class, PostFixtures.class, PostFixtures.Builder.class);

    private static final ObjectMapper MAPPER = new ObjectMapper();

    /** What the test catalog offers, per post type; empty for a type it does not name. */
    @Alternative
    @Priority(1)
    @ApplicationScoped
    public static class OfferedTemplates implements PageTemplateCatalog {

        static volatile Map<String, Map<String, String>> offered = Map.of();

        @Override
        public Map<String, String> pageTemplates(String postType) {
            return offered.getOrDefault(postType, Map.of());
        }
    }

    static AgroalDataSource data;
    static SiteId site;
    static String host;
    static long alice;

    @BeforeAll
    static void members() {
        data = Jdbc.dataSource();
        site = TestData.siteIn(data, "UTC");
        host = Jdbc.strings(data, "select domain from qw_site where id = ?", site.value())
                .get(0);
        UserId user = TestData.profile(data, "administrator");
        TestData.member(data, site, user, "[\"administrator\"]");
        alice = user.value();
    }

    @BeforeEach
    void hybridOffer() {
        Map<String, Map<String, String>> offered = new LinkedHashMap<>();
        offered.put(
                "page",
                ordered(
                        "page-templates/classic-tpl.php",
                        "Classic Tpl",
                        "tpl-unlisted",
                        "tpl-unlisted",
                        "category-news",
                        "category-news",
                        "tpl-default",
                        "Default Types"));
        offered.put(
                "post",
                ordered(
                        "page-templates/classic-tpl.php",
                        "Classic Tpl",
                        "tpl-posts",
                        "For Posts",
                        "tpl-unlisted",
                        "tpl-unlisted",
                        "category-news",
                        "category-news"));
        offered.put("attachment", ordered("tpl-unlisted", "tpl-unlisted", "category-news", "category-news"));
        OfferedTemplates.offered = offered;
    }

    @Test
    void acceptsOfferedTemplates() {
        assertCreated("pages", "\"tpl-default\"", "tpl-default", "tpl-default");
        assertCreated(
                "pages",
                "\"page-templates/classic-tpl.php\"",
                "page-templates/classic-tpl.php",
                "page-templates/classic-tpl.php");
        assertCreated("pages", "\"category-news\"", "category-news", "category-news");
        assertCreated("posts", "\"tpl-posts\"", "tpl-posts", "tpl-posts");
        assertCreated("posts", "\"tpl-unlisted\"", "tpl-unlisted", "tpl-unlisted");
        // empty in PHP's sense: nothing to check, and a create stores the empty template
        assertCreated("pages", "\"\"", "", "");
        assertCreated("posts", "\"0\"", "", "");
        assertUpdated("page", "pages", null, "\"tpl-default\"", "tpl-default", "tpl-default");
        assertUpdated("post", "posts", null, "\"tpl-posts\"", "tpl-posts", "tpl-posts");
        assertUpdated("page", "pages", null, "\"\"", "", "");
        // an update stores "0" as given, and the field answers it as no template
        assertUpdated("page", "pages", null, "\"0\"", "", "0");
        assertUpdated("post", "posts", null, "\"0\"", "", "0");
        // a key PHP holds as a number matches the same digits sent as text or as a number
        Map<String, Map<String, String>> numeric = new LinkedHashMap<>(OfferedTemplates.offered);
        numeric.put(
                "page",
                ordered(
                        "page-templates/classic-tpl.php",
                        "Classic Tpl",
                        "123",
                        "Numeric",
                        "tpl-unlisted",
                        "tpl-unlisted",
                        "category-news",
                        "category-news",
                        "tpl-default",
                        "Default Types"));
        OfferedTemplates.offered = numeric;
        assertCreated("pages", "\"123\"", "123", "123");
        assertCreated("pages", "123", "123", "123");
        assertUpdated("page", "pages", null, "123", "123", "123");
        assertRefused(
                send(null, "pages", "124"),
                "template is not one of page-templates/classic-tpl.php, 123, tpl-unlisted, category-news, "
                        + "tpl-default.");
    }

    @Test
    void refusesOthersWithTheList() {
        String page =
                "template is not one of page-templates/classic-tpl.php, tpl-unlisted, category-news, tpl-default.";
        String post = "template is not one of page-templates/classic-tpl.php, tpl-posts, tpl-unlisted, category-news.";
        for (String value : new String[] {"tpl-posts", "single", "nope", "default"}) {
            assertRefused(send(null, "pages", "\"" + value + "\""), page);
            assertRefused(send(stored("page", null), "pages", "\"" + value + "\""), page);
        }
        for (String value : new String[] {"tpl-default", "single", "nope", "default"}) {
            assertRefused(send(null, "posts", "\"" + value + "\""), post);
            assertRefused(send(stored("post", null), "posts", "\"" + value + "\""), post);
        }
        // nothing offered: the list is empty
        OfferedTemplates.offered = Map.of();
        for (String value : new String[] {"nope", "default"}) {
            assertRefused(send(null, "pages", "\"" + value + "\""), "template is not one of .");
            assertRefused(send(stored("post", null), "posts", "\"" + value + "\""), "template is not one of .");
        }
        assertCreated("pages", "\"\"", "", "");
        assertUpdated("post", "posts", null, "\"\"", "", "");
    }

    @Test
    void storedValueStaysValid() {
        // a stored template no theme offers may be sent again, exactly as stored
        assertUpdated("page", "pages", "nope", "\"nope\"", "nope", "nope");
        assertUpdated("post", "posts", "nope", "\"nope\"", "nope", "nope");
        assertRefused(
                send(stored("page", "nope"), "pages", "\"Nope\""),
                "template is not one of page-templates/classic-tpl.php, tpl-unlisted, category-news, tpl-default.");
        assertRefused(
                send(stored("post", "nope"), "posts", "\"other\""),
                "template is not one of page-templates/classic-tpl.php, tpl-posts, tpl-unlisted, category-news.");
        // the stored value may be left for an offered one or for none
        assertUpdated("page", "pages", "nope", "\"tpl-default\"", "tpl-default", "tpl-default");
        assertUpdated("post", "posts", "nope", "\"\"", "", "");
        // only a text equals the stored value: the number 77 is not the stored "77"
        assertRefused(
                send(stored("page", "77"), "pages", "77"),
                "template is not one of page-templates/classic-tpl.php, tpl-unlisted, category-news, tpl-default.");
        assertUpdated("page", "pages", "77", "\"77\"", "77", "77");
        // null and false are empty in PHP's sense: the stored template is cleared
        assertUpdated("page", "pages", "tpl-default", "null", "", "");
        assertUpdated("page", "pages", "tpl-default", "false", "", "");
        // a stored "default" reads as no template, so "default" itself is not the stored value
        assertRefused(
                send(stored("page", "default"), "pages", "\"default\""),
                "template is not one of page-templates/classic-tpl.php, tpl-unlisted, category-news, tpl-default.");
    }

    @Test
    void mediaAndAutosavesCheckTheOffer() {
        // an attachment is offered the custom templates
        long image = MediaFixturesForRest.upload(site, UserId.of(alice), "t" + UUID.randomUUID() + ".jpg", false)
                .post()
                .id()
                .value();
        for (String value : new String[] {"\"nope\"", "\"tpl-default\"", "\"page-templates/classic-tpl.php\""}) {
            assertRefused(
                    as(alice).body("{\"template\":" + value + "}").patch("/wp-json/wp/v2/media/" + image),
                    "template is not one of tpl-unlisted, category-news.");
        }
        Response cleared = as(alice).body("{\"template\":\"\"}").patch("/wp-json/wp/v2/media/" + image);
        cleared.then().statusCode(200);
        assertThat(json(cleared.asString()).get("template").asText()).isEmpty();
        // an autosave checks the value as an update does, and leaves the stored template alone
        PostId page = stored("page", "gone.php");
        as(alice)
                .body("{\"template\":\"gone.php\"}")
                .post("/wp-json/wp/v2/pages/" + page.value() + "/autosaves")
                .then()
                .statusCode(200);
        assertRefused(
                as(alice).body("{\"template\":\"nope\"}").post("/wp-json/wp/v2/pages/" + page.value() + "/autosaves"),
                "template is not one of page-templates/classic-tpl.php, tpl-unlisted, category-news, tpl-default.");
        assertThat(storedTemplate(page.value())).isEqualTo("gone.php");
    }

    @Test
    void editorListsTheOffer() {
        assertThat(availableTemplates("page"))
                .isEqualTo("{\"\":\"Default template\",\"page-templates/classic-tpl.php\":\"Classic Tpl\","
                        + "\"tpl-unlisted\":\"tpl-unlisted\",\"category-news\":\"category-news\","
                        + "\"tpl-default\":\"Default Types\"}");
        assertThat(availableTemplates("post"))
                .isEqualTo("{\"\":\"Default template\",\"page-templates/classic-tpl.php\":\"Classic Tpl\","
                        + "\"tpl-posts\":\"For Posts\",\"tpl-unlisted\":\"tpl-unlisted\","
                        + "\"category-news\":\"category-news\"}");
        OfferedTemplates.offered = Map.of("page", ordered("page-templates/full.php", "Full Width"));
        assertThat(availableTemplates("page"))
                .isEqualTo("{\"\":\"Default template\",\"page-templates/full.php\":\"Full Width\"}");
        // nothing offered: an empty list, not an object
        assertThat(availableTemplates("post")).isEqualTo("[]");
    }

    // ---- helpers

    private static Map<String, String> ordered(String... keysAndTitles) {
        Map<String, String> map = new LinkedHashMap<>();
        for (int i = 0; i < keysAndTitles.length; i += 2) {
            map.put(keysAndTitles[i], keysAndTitles[i + 1]);
        }
        return map;
    }

    private static RequestSpecification as(long user) {
        return Http.at(host, "test-" + user).contentType("application/json");
    }

    /** A draft of {@code type} by alice, with {@code template} stored as its page template unless it is null. */
    private static PostId stored(String type, String template) {
        PostId post = PostFixtures.builder(site)
                .type(type)
                .status("draft")
                .author(alice)
                .title("Stored " + UUID.randomUUID())
                .publishedAt(null)
                .insert(data);
        if (template != null) {
            ObjectNode meta = MAPPER.createObjectNode();
            meta.putArray("_wp_page_template").add(template);
            Jdbc.update(
                    data,
                    "update qw_post set meta = " + TestDb.json() + " where id = ?",
                    meta.toString(),
                    post.value());
        }
        return post;
    }

    /** A create of {@code base} (when {@code post} is null) or an update of {@code post}, sending {@code template}. */
    private static Response send(PostId post, String base, String template) {
        String body = "{\"title\":\"x\",\"status\":\"publish\",\"template\":" + template + "}";
        return post == null
                ? as(alice).body(body).post("/wp-json/wp/v2/" + base)
                : as(alice).body("{\"template\":" + template + "}").put("/wp-json/wp/v2/" + base + "/" + post.value());
    }

    private static void assertCreated(String base, String template, String answered, String meta) {
        Response created = send(null, base, template);
        created.then().statusCode(201);
        JsonNode body = json(created.asString());
        assertThat(body.get("template").asText()).as(base + " " + template).isEqualTo(answered);
        assertThat(storedTemplate(body.get("id").asLong()))
                .as(base + " " + template)
                .isEqualTo(meta);
    }

    private static void assertUpdated(
            String type, String base, String before, String template, String answered, String meta) {
        PostId post = stored(type, before);
        Response updated = send(post, base, template);
        updated.then().statusCode(200);
        assertThat(json(updated.asString()).get("template").asText())
                .as(base + " " + template)
                .isEqualTo(answered);
        assertThat(storedTemplate(post.value())).as(base + " " + template).isEqualTo(meta);
    }

    private static void assertRefused(Response answer, String message) {
        answer.then().statusCode(400);
        // compared as JSON: the body escapes each slash, as WordPress's does
        assertThat(json(answer.asString()))
                .isEqualTo(json("{\"code\":\"rest_invalid_param\",\"message\":\"Invalid parameter(s): template\","
                        + "\"data\":{\"status\":400,\"params\":{\"template\":\"" + message + "\"},"
                        + "\"details\":{\"template\":{\"code\":\"rest_invalid_param\",\"message\":\"" + message
                        + "\",\"data\":null}}}}"));
    }

    /** The stored page template of {@code post}: the meta's value, or "(none)" without one. */
    private static String storedTemplate(long post) {
        String meta = Jdbc.strings(data, "select meta from qw_post where id = ?", post)
                .get(0);
        JsonNode values = meta == null ? null : json(meta).get("_wp_page_template");
        return values == null ? "(none)" : values.get(0).asText();
    }

    /** The editor's {@code availableTemplates} for a new draft of {@code type}, as alice. */
    private static String availableTemplates(String type) {
        PostId draft = stored(type, null);
        Response answer =
                Http.at(host, "test-" + alice).get("/wp-json/quarkword/v1/editor/" + type + "/" + draft.value());
        answer.then().statusCode(200);
        return json(answer.asString()).get("settings").get("availableTemplates").toString();
    }

    private static JsonNode json(String text) {
        try {
            return MAPPER.readTree(text);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
