package org.quarkword.restwp.deployment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.quarkword.restwp.deployment.TestData.MAIN;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.agroal.api.AgroalDataSource;
import io.quarkus.test.QuarkusExtensionTest;
import io.restassured.response.Response;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.core.PostId;

/**
 * The global styles routes on a single site, as WordPress answers them for QuarkWord's own test themes (php run of the
 * routes on the same themes and posts): the theme item and its variations per role, odd stylesheets, contexts and
 * fields, the theme file links; a global styles post per role and context, its links, OPTIONS and odd ids; its
 * revisions; and that no read writes. The theme data comes from {@link FakeGlobalStylesData}, so the core data
 * WordPress merges into a theme's is left out of these bodies and compared by the REST parity runs instead. Members of
 * the site: the administrator alice, the editor bob, the author carol, the contributor dave and the subscriber erin.
 */
class GlobalStylesRoutesDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = RestApp.singleSite(
            GlobalStylesRoutesDbTest.class,
            FakeGlobalStylesData.class,
            FakeGlobalStylesData.Installed.class,
            PostFixtures.class);

    static final ObjectMapper MAPPER = new ObjectMapper();

    static final String CANNOT_READ = "{\"code\":\"rest_cannot_read_global_styles\",\"message\":\"Sorry, you are not"
            + " allowed to access the global styles on this site.\",\"data\":{\"status\":%d}}";

    static final String THEME_NOT_FOUND =
            "{\"code\":\"rest_theme_not_found\",\"message\":\"Theme not found.\",\"data\":{\"status\":404}}";

    static final String NO_ROUTE = "{\"code\":\"rest_no_route\",\"message\":\"No route was found matching the URL and"
            + " request method.\",\"data\":{\"status\":404}}";

    static final String NOT_FOUND = "{\"code\":\"rest_global_styles_not_found\",\"message\":\"No global styles"
            + " config exists with that ID.\",\"data\":{\"status\":404}}";

    static final String CANNOT_VIEW = "{\"code\":\"rest_cannot_view\",\"message\":\"Sorry, you are not allowed to view"
            + " this global style.\",\"data\":{\"status\":%d}}";

    static final String FORBIDDEN_CONTEXT = "{\"code\":\"rest_forbidden_context\",\"message\":\"Sorry, you are not"
            + " allowed to edit this global style.\",\"data\":{\"status\":%d}}";

    static final String NOT_INTEGER = "{\"code\":\"rest_invalid_param\",\"message\":\"Invalid parameter(s): id\","
            + "\"data\":{\"status\":400,\"params\":{\"id\":\"id is not of type integer.\"},\"details\":{\"id\":"
            + "{\"code\":\"rest_invalid_type\",\"message\":\"id is not of type integer.\",\"data\":{\"param\":"
            + "\"id\"}}}}}";

    static final String CURIES =
            "\"curies\":[{\"name\":\"wp\",\"href\":\"https://api.w.org/{rel}\"," + "\"templated\":true}]";

    /** The own user data of a global styles post (a title key inside is not a field). */
    static final String OWN = "{\"version\":3,\"isGlobalStylesUserThemeJSON\":true,\"title\":\"ignored\",\"settings\":"
            + "{\"color\":{\"palette\":{\"custom\":[{\"slug\":\"mine\",\"color\":\"#00ff00\",\"name\":\"Mine\"}]}}},"
            + "\"styles\":{\"color\":{\"text\":\"#111111\"},\"css\":\"p{margin:0}\",\"blocks\":{\"core/paragraph\":"
            + "{\"color\":{\"text\":\"#222222\"}}}}}";

    static final String OWN_FIELDS = "\"settings\":{\"color\":{\"palette\":{\"custom\":[{\"slug\":\"mine\",\"color\":"
            + "\"#00ff00\",\"name\":\"Mine\"}]}}},\"styles\":{\"color\":{\"text\":\"#111111\"},\"css\":"
            + "\"p{margin:0}\",\"blocks\":{\"core/paragraph\":{\"color\":{\"text\":\"#222222\"}}}}";

    /** The content WordPress writes for a user post created by someone who may post unfiltered HTML. */
    static final String SEEDED = "{\"version\": 3, \"isGlobalStylesUserThemeJSON\": true }";

    /** A user post whose file backgrounds have an unknown, an upper-case, an HTML, an SVG and no extension. */
    static final String TYPED_FILES = "{\"version\":3,\"isGlobalStylesUserThemeJSON\":true,\"styles\":"
            + "{\"background\":{\"backgroundImage\":{\"url\":\"file:./assets/a.qwx\"}},\"blocks\":"
            + "{\"core/group\":{\"background\":{\"backgroundImage\":{\"url\":\"file:./assets/B.PNG\"}}},"
            + "\"core/quote\":{\"background\":{\"backgroundImage\":{\"url\":\"file:./assets/c.html\"}}},"
            + "\"core/cover\":{\"background\":{\"backgroundImage\":{\"url\":\"file:./assets/d.svg\"}}},"
            + "\"core/image\":{\"background\":{\"backgroundImage\":{\"url\":\"file:./assets/noext\"}}},"
            + "\"core/columns\":{\"background\":{\"backgroundImage\":{\"url\":"
            + "\"file:./assets/e.jpeg?x=1\"}}}}}}";

    /** A user post whose styles name a root and two block file backgrounds. */
    static final String FILES = "{\"version\":3,\"isGlobalStylesUserThemeJSON\":true,\"styles\":"
            + "{\"background\":{\"backgroundImage\":{\"url\":\"file:./assets/bg.png\"}},\"blocks\":"
            + "{\"core/group\":{\"background\":{\"backgroundImage\":{\"url\":\"file:./assets/group.png\"}}},"
            + "\"core/quote\":{\"background\":{\"backgroundImage\":{\"url\":\"file:./assets/note.txt\"}}}}}}";

    /** Their links with the child active: the child's own background, the parent's for the files it lacks. */
    static final String FILE_LINKS = "[{\"name\":\"file:./assets/bg.png\",\"target\":"
            + "\"styles.background.backgroundImage.url\",\"type\":\"image/png\",\"href\":"
            + "\"{site}/wp-content/themes/qwrestkid/assets/bg.png\"},{\"name\":\"file:./assets/group.png\","
            + "\"target\":\"styles.blocks.core/group.background.backgroundImage.url\",\"type\":\"image/png\","
            + "\"href\":\"{site}/wp-content/themes/qwrest/assets/group.png\"},{\"name\":\"file:./assets/note.txt\","
            + "\"target\":\"styles.blocks.core/quote.background.backgroundImage.url\",\"type\":\"text/plain\","
            + "\"href\":\"{site}/wp-content/themes/qwrest/assets/note.txt\"}]";

    static final String ID_AND_STYLES = "{\"id\":{id},\"styles\":{\"color\":{\"text\":\"#111111\"},\"css\":"
            + "\"p{margin:0}\",\"blocks\":{\"core/paragraph\":{\"color\":{\"text\":\"#222222\"}}}}}";

    static AgroalDataSource data;
    static long alice;
    static long bob;
    static long carol;
    static long dave;
    static long erin;

    /** The site's URL, standing for the php run's {@code http://example.org}. */
    static String site;

    @BeforeAll
    static void members() {
        data = Jdbc.dataSource();
        alice = TestData.memberOfMain(data, "administrator").value();
        bob = TestData.memberOfMain(data, "editor").value();
        carol = TestData.memberOfMain(data, "author").value();
        dave = TestData.memberOfMain(data, "contributor").value();
        erin = TestData.memberOfMain(data, "subscriber").value();
    }

    @Test
    void hc4ThemeItemPermissionPerRole() {
        activate("qwrest");
        for (String route : List.of("/themes/qwrest", "/themes/qwrest/variations")) {
            assertAnswer(get(0, route), 401, String.format(CANNOT_READ, 401), null);
            assertAnswer(get(erin, route), 403, String.format(CANNOT_READ, 403), null);
            for (long reader : List.of(dave, carol, bob, alice)) {
                Response answer = get(reader, route);
                assertThat(answer.statusCode()).as(route).isEqualTo(200);
                assertThat(answer.header("Allow")).isEqualTo("GET");
            }
        }
        // an unknown stylesheet is refused before it is looked up; three segments match no route at all
        assertAnswer(get(0, "/themes/nosuch"), 401, String.format(CANNOT_READ, 401), null);
        assertAnswer(get(erin, "/themes/a/b/c"), 404, NO_ROUTE, null);
    }

    @Test
    void hc5OnlyTheActiveStylesheet() {
        activate("qwrest");
        for (String other : List.of("qwrestkid", "nosuch", "QWREST", "a/b", "qw+rest", "%2571wrest")) {
            assertAnswer(get(alice, "/themes/" + other), 404, THEME_NOT_FOUND, "GET");
            assertAnswer(get(alice, "/themes/" + other + "/variations"), 404, THEME_NOT_FOUND, "GET");
        }
        assertAnswer(get(alice, "/themes/a/b/c"), 404, NO_ROUTE, null);
        assertAnswer(get(alice, "/themes/"), 404, NO_ROUTE, null);
        assertAnswer(get(alice, "/themes"), 404, NO_ROUTE, null);
        assertAnswer(get(alice, "/themes/a/b/c/variations"), 404, THEME_NOT_FOUND, "GET");
        assertAnswer(get(alice, "/themes/a:b/variations"), 404, NO_ROUTE, null);
        assertThat(Http.as(bearer(alice))
                        .post("/wp-json/wp/v2/global-styles/themes/qwrest")
                        .statusCode())
                .isEqualTo(404);
        // the item's stylesheet is decoded once, as the request path is: a doubly encoded name is not the active one
        assertThat(get(alice, "/themes/%71wrest").statusCode()).isEqualTo(200);
        // the parent of the active child is not the active stylesheet
        activate("qwrestkid");
        assertAnswer(get(alice, "/themes/qwrest"), 404, THEME_NOT_FOUND, "GET");
        assertAnswer(get(alice, "/themes/qwrest/variations"), 404, THEME_NOT_FOUND, "GET");
    }

    @Test
    void hc6BodyKeysAndOrder() {
        activate("qwrest");
        for (long reader : List.of(dave, carol, bob, alice)) {
            JsonNode body = json(get(reader, "/themes/qwrest").asString());
            assertThat(fieldNames(body)).containsExactly("settings", "styles", "_links");
            assertThat(body.get("settings").toString()).isEqualTo(FakeGlobalStylesData.REST_SETTINGS);
            assertThat(body.get("styles").toString()).isEqualTo(FakeGlobalStylesData.REST_STYLES);
        }
    }

    @Test
    void hc7ContextsAndFields() {
        activate("qwrest");
        String view = get(alice, "/themes/qwrest").asString();
        assertThat(get(alice, "/themes/qwrest?context=edit").asString()).isEqualTo(view);
        String links = "{\"_links\":{\"self\":[{\"href\":\"{site}/wp-json/wp/v2/global-styles/themes/qwrest\","
                + "\"targetHints\":{\"allow\":[\"GET\"]}}],\"wp:theme-file\":[{\"name\":\"file:./assets/group.png\","
                + "\"target\":\"styles.blocks.core/group.background.backgroundImage.url\",\"type\":\"image/png\","
                + "\"href\":\"{site}/wp-content/themes/qwrest/assets/group.png\"}]," + CURIES + "}}";
        assertThat(compact(get(alice, "/themes/qwrest?context=embed"))).isEqualTo(expected(links));
        assertThat(compact(get(alice, "/themes/qwrest?context=bogus"))).isEqualTo(expected(links));
        assertThat(compact(get(alice, "/themes/qwrest?_fields=settings")))
                .isEqualTo("{\"settings\":" + FakeGlobalStylesData.REST_SETTINGS + "}");
        Response head = Http.as(bearer(alice)).head("/wp-json/wp/v2/global-styles/themes/qwrest");
        assertThat(head.statusCode()).isEqualTo(200);
        assertThat(head.header("Allow")).isEqualTo("GET");
    }

    @Test
    void hc8SelfLinkAndThemeFiles() {
        activate("qwrestkid");
        String kid = "{\"self\":[{\"href\":\"{site}/wp-json/wp/v2/global-styles/themes/qwrestkid\",\"targetHints\":"
                + "{\"allow\":[\"GET\"]}}],\"wp:theme-file\":[{\"name\":\"file:./assets/bg.png\",\"target\":"
                + "\"styles.background.backgroundImage.url\",\"type\":\"image/png\",\"href\":"
                + "\"{site}/wp-content/themes/qwrestkid/assets/bg.png\"},{\"name\":\"file:./assets/group.png\","
                + "\"target\":\"styles.blocks.core/group.background.backgroundImage.url\",\"type\":\"image/png\","
                + "\"href\":\"{site}/wp-content/themes/qwrest/assets/group.png\"}]," + CURIES + "}";
        for (long reader : List.of(dave, alice)) {
            assertThat(json(get(reader, "/themes/qwrestkid").asString())
                            .get("_links")
                            .toString())
                    .isEqualTo(expected(kid));
        }
        // a user post's files: types by the caller's file types, false for an extension none of them has
        activate("qwrest");
        PostId post = stylesPost("publish", "Custom Styles", TYPED_FILES);
        for (long reader : List.of(bob, alice, dave)) {
            List<String> types = new ArrayList<>();
            json(get(reader, "/" + post.value()).asString())
                    .at("/_links/wp:theme-file")
                    .forEach(link -> types.add(link.get("type").toString()));
            String html = reader == dave ? "false" : "\"text/html\"";
            assertThat(types)
                    .as("as " + reader)
                    .containsExactly("false", "\"image/png\"", html, "false", "false", "false");
        }
    }

    @Test
    void hc9ClassicThemeAnswers() {
        activate("quarkword");
        Response item = get(dave, "/themes/quarkword");
        assertThat(item.statusCode()).isEqualTo(200);
        assertThat(compact(item))
                .isEqualTo(expected("{\"settings\":" + FakeGlobalStylesData.CLASSIC_SETTINGS + ",\"styles\":{},"
                        + "\"_links\":{\"self\":[{\"href\":\"{site}/wp-json/wp/v2/global-styles/themes/quarkword\","
                        + "\"targetHints\":{\"allow\":[\"GET\"]}}]}}"));
        Response variations = get(dave, "/themes/quarkword/variations");
        assertThat(variations.statusCode()).isEqualTo(200);
        assertThat(variations.asString()).isEqualTo("[]");
    }

    @Test
    void hc12VariationsList() {
        activate("qwrestkid");
        JsonNode list = json(get(carol, "/themes/qwrestkid/variations").asString());
        List<String> titles = new ArrayList<>();
        list.forEach(variation -> titles.add(variation.get("title").textValue()));
        assertThat(titles).containsExactly("Night", "Day", "Warm", "Serif", "Kid Dark");
        // only the element with a file background has links: the parent's file, also with the child active
        assertThat(list.get(1).get("_links").toString())
                .isEqualTo(expected("{\"wp:theme-file\":[{\"name\":\"file:./assets/day.png\",\"target\":"
                        + "\"styles.background.backgroundImage.url\",\"type\":\"image/png\",\"href\":"
                        + "\"{site}/wp-content/themes/qwrest/assets/day.png\"}]," + CURIES + "}"));
        for (int i : new int[] {0, 2, 3, 4}) {
            assertThat(list.get(i).has("_links")).isFalse();
        }
        assertThat(list.get(4).toString()).isEqualTo(FakeGlobalStylesData.KID_VARIATION);
        // the context changes nothing; the fields pick each element's
        assertThat(get(carol, "/themes/qwrestkid/variations?context=embed").asString())
                .isEqualTo(get(carol, "/themes/qwrestkid/variations").asString());
        assertThat(compact(get(alice, "/themes/qwrestkid/variations?_fields=title")))
                .isEqualTo("[{\"title\":\"Night\"},{\"title\":\"Day\"},{\"title\":\"Warm\"},{\"title\":\"Serif\"},"
                        + "{\"title\":\"Kid Dark\"}]");
    }

    @Test
    void hc17ItemPermissionPerContext() {
        activate("qwrest");
        PostId post = stylesPost("publish", "Custom Styles", OWN);
        String item = "/" + post.value();
        assertAnswer(get(0, item), 401, String.format(CANNOT_VIEW, 401), null);
        assertAnswer(get(erin, item), 403, String.format(CANNOT_VIEW, 403), null);
        assertAnswer(get(0, item + "?context=edit"), 401, String.format(FORBIDDEN_CONTEXT, 401), null);
        for (long caller : List.of(erin, dave, carol, bob)) {
            assertAnswer(get(caller, item + "?context=edit"), 403, String.format(FORBIDDEN_CONTEXT, 403), null);
        }
        assertThat(get(alice, item + "?context=edit").statusCode()).isEqualTo(200);
        assertThat(get(alice, item + "?context=edit").asString())
                .isEqualTo(get(alice, item).asString());
        assertAnswer(get(0, item + "?context=embed"), 401, String.format(CANNOT_VIEW, 401), null);
    }

    @Test
    void hc18ItemBodyAndLinksPerRole() {
        activate("qwrest");
        PostId post = stylesPost("publish", "Custom Styles", OWN);
        String head = "{\"id\":{id},\"title\":{\"raw\":\"Custom Styles\",\"rendered\":\"Custom Styles\"},";
        String self = "\"_links\":{\"self\":[{\"href\":\"{site}/wp-json/wp/v2/global-styles/{id}\",\"targetHints\":"
                + "{\"allow\":[%s]}}],\"about\":[{\"href\":\"{site}/wp-json/wp/v2/types/wp_global_styles\"}],"
                + "\"version-history\":[{\"count\":0,\"href\":\"{site}/wp-json/wp/v2/global-styles/{id}/revisions\"}]";
        String publish = ",\"wp:action-publish\":[{\"href\":\"{site}/wp-json/wp/v2/global-styles/{id}\"}]";
        String css = ",\"wp:action-edit-css\":[{\"href\":\"{site}/wp-json/wp/v2/global-styles/{id}\"}]";
        String reader = String.format(self, "\"GET\"");
        String writer = String.format(self, "\"GET\",\"POST\",\"PUT\",\"PATCH\"");
        assertItem(post, dave, "", head + OWN_FIELDS + "," + reader + "}}", "GET");
        assertItem(post, carol, "", head + OWN_FIELDS + "," + reader + publish + "," + CURIES + "}}", "GET");
        assertItem(post, bob, "", head + OWN_FIELDS + "," + reader + publish + css + "," + CURIES + "}}", "GET");
        assertItem(
                post,
                alice,
                "",
                head + OWN_FIELDS + "," + writer + publish + css + "," + CURIES + "}}",
                "GET, POST, PUT, PATCH");
        // embed keeps the id and the title; fields drop the links unless asked for
        assertItem(post, dave, "?context=embed", head + reader + "}}", "GET");
        assertThat(compact(get(alice, "/" + post.value() + "?_fields=id,styles")))
                .isEqualTo(expected(ID_AND_STYLES).replace("{id}", Long.toString(post.value())));
        assertThat(json(get(alice, "/" + post.value() + "?context=bogus").asString())
                        .has("id"))
                .isFalse();
        // a seeded post has no user data; a marked-up title renders as the posts routes render a post's title
        String marked = "A & \"B\" -- <b>c</b> publish";
        PostId seeded = stylesPost("publish", marked, SEEDED);
        JsonNode body = json(get(alice, "/" + seeded.value()).asString());
        assertThat(body.get("settings").toString()).isEqualTo("{}");
        assertThat(body.get("styles").toString()).isEqualTo("{}");
        PostId article = TestData.post(data, MAIN, "post", "publish", "marked-" + System.nanoTime(), marked);
        JsonNode rendered = json(Http.as(bearer(alice))
                        .get("/wp-json/wp/v2/posts/" + article.value())
                        .asString())
                .at("/title/rendered");
        assertThat(body.at("/title/raw").textValue()).isEqualTo(marked);
        assertThat(body.at("/title/rendered")).isEqualTo(rendered);
        // a post of another theme is served as well
        PostId other = stylesPost(
                "publish",
                "Custom Styles",
                "{\"version\":3,\"isGlobalStylesUserThemeJSON\":true,"
                        + "\"styles\":{\"color\":{\"background\":\"#ff0000\"}}}");
        assertThat(json(get(dave, "/" + other.value()).asString()).get("styles").toString())
                .isEqualTo("{\"color\":{\"background\":\"#ff0000\"}}");
    }

    @Test
    void hc18ItemThemeFilesAgainstTheActiveTheme() {
        activate("qwrestkid");
        PostId post = stylesPost("publish", "Custom Styles", FILES);
        assertThat(json(get(alice, "/" + post.value()).asString())
                        .at("/_links/wp:theme-file")
                        .toString())
                .isEqualTo(expected(FILE_LINKS));
    }

    @Test
    void hc18ReadsFollowEachStatus() {
        activate("qwrest");
        for (String status : List.of("draft", "pending", "private", "trash", "future")) {
            PostId post = stylesPost(status, "Custom Styles", OWN);
            Jdbc.update(data, "update qw_post set author_id = ? where id = ?", carol, post.value());
            // the author reads its own post in any status; a contributor never; an editor only a private one
            assertThat(get(carol, "/" + post.value()).statusCode()).as(status).isEqualTo(200);
            assertAnswer(get(dave, "/" + post.value()), 403, String.format(CANNOT_VIEW, 403), null);
            int editor = status.equals("private") ? 200 : 403;
            assertThat(get(bob, "/" + post.value()).statusCode()).as(status).isEqualTo(editor);
            assertThat(get(alice, "/" + post.value()).statusCode()).as(status).isEqualTo(200);
        }
    }

    @Test
    void hc19Options() {
        activate("qwrest");
        PostId post = stylesPost("publish", "Custom Styles", OWN);
        String body = null;
        for (long caller : List.of(0L, erin, dave, carol, bob, alice)) {
            Response options = Http.as(bearer(caller)).options("/wp-json/wp/v2/global-styles/" + post.value());
            assertThat(options.statusCode()).isEqualTo(200);
            String allow = caller == alice ? "GET, POST, PUT, PATCH" : caller == 0 || caller == erin ? null : "GET";
            assertThat(options.header("Allow")).as("as " + caller).isEqualTo(allow);
            body = body == null ? options.asString() : body;
            assertThat(options.asString()).isEqualTo(body);
        }
        assertThat(compact(body)).isEqualTo(ITEM_OPTIONS);
        // the theme routes describe their one argument, without a schema
        for (String route : List.of("/themes/qwrest", "/themes/qwrest/variations")) {
            Response options = Http.as(bearer(alice)).options("/wp-json/wp/v2/global-styles" + route);
            assertThat(compact(options)).isEqualTo(THEME_OPTIONS);
            assertThat(options.header("Allow")).isEqualTo("GET");
            assertThat(Http.as(null)
                            .options("/wp-json/wp/v2/global-styles" + route)
                            .header("Allow"))
                    .isNull();
        }
    }

    @Test
    void hc20OddIds() {
        activate("qwrest");
        PostId post = stylesPost("publish", "Custom Styles", OWN);
        PostId other = TestData.post(data, MAIN, "post", "publish", "a-post-" + System.nanoTime(), "A post");
        for (long caller : List.of(0L, erin, dave, alice)) {
            for (String id : List.of("0", "99999999", Long.toString(other.value()))) {
                assertAnswer(get(caller, "/" + id), 404, NOT_FOUND, null);
            }
            assertAnswer(get(caller, "/abc"), 404, NO_ROUTE, null);
            for (String id : List.of("1+" + post.value(), "7/" + post.value())) {
                Response answer = get(caller, "/" + id);
                assertThat(answer.statusCode()).isEqualTo(400);
                assertThat(compact(answer)).isEqualTo(NOT_INTEGER);
            }
        }
        assertAnswer(get(alice, ""), 404, NO_ROUTE, null);
        assertAnswer(
                Http.as(bearer(alice)).delete("/wp-json/wp/v2/global-styles/" + post.value()), 404, NO_ROUTE, null);
        assertAnswer(get(alice, "/" + post.value() + "/autosaves"), 404, NO_ROUTE, null);
        // a leading zero still names the post
        assertThat(json(get(alice, "/0" + post.value()).asString()).get("id").asLong())
                .isEqualTo(post.value());
        assertThat(get(alice, "/" + post.value() + "?_embed=1").asString())
                .isEqualTo(get(alice, "/" + post.value()).asString());
    }

    @Test
    void hc22Revisions() {
        activate("qwrest");
        PostId post = stylesPost("publish", "Custom Styles", OWN);
        String list = "/" + post.value() + "/revisions";
        // no revision yet: an empty list with zero totals
        Response empty = get(alice, list);
        assertThat(empty.asString()).isEqualTo("[]");
        assertThat(empty.header("X-WP-Total")).isEqualTo("0");
        assertThat(empty.header("X-WP-TotalPages")).isEqualTo("0");
        long first = revision(
                post,
                "{\"version\":3,\"isGlobalStylesUserThemeJSON\":true,\"styles\":{\"color\":"
                        + "{\"text\":\"#010101\"}}}",
                "2026-12-30 16:41:25");
        long second = revision(
                post,
                "{\"version\":3,\"isGlobalStylesUserThemeJSON\":true,\"styles\":{\"color\":"
                        + "{\"text\":\"#020202\"}}}",
                "2026-12-30 16:41:26");
        String revision = "{\"settings\":{},\"styles\":{\"color\":{\"text\":\"%s\"}},\"author\":0,\"date\":"
                + "\"%s\",\"date_gmt\":\"%s\",\"id\":%d,\"modified\":\"%s\",\"modified_gmt\":\"%s\",\"parent\":%d}";
        String newest = String.format(
                revision,
                "#020202",
                "2026-12-30T16:41:26",
                "2026-12-30T16:41:26",
                second,
                "2026-12-30T16:41:26",
                "2026-12-30T16:41:26",
                post.value());
        String older = String.format(
                revision,
                "#010101",
                "2026-12-30T16:41:25",
                "2026-12-30T16:41:25",
                first,
                "2026-12-30T16:41:25",
                "2026-12-30T16:41:25",
                post.value());
        Response both = get(alice, list);
        assertThat(compact(both)).isEqualTo("[" + newest + "," + older + "]");
        assertThat(both.header("X-WP-Total")).isEqualTo("2");
        assertThat(both.header("X-WP-TotalPages")).isEqualTo("1");
        assertThat(both.header("Allow")).isEqualTo("GET");
        assertThat(compact(get(alice, list + "/" + second))).isEqualTo(newest);
        Response page = get(alice, list + "?per_page=1&page=3");
        assertThat(page.statusCode()).isEqualTo(400);
        assertThat(compact(page))
                .isEqualTo("{\"code\":\"rest_revision_invalid_page_number\",\"message\":\"The page number requested is"
                        + " larger than the number of pages available.\",\"data\":{\"status\":400}}");
        // only the administrator may read them; the parent is looked up first
        String cannotRead = "{\"code\":\"rest_cannot_read\",\"message\":\"Sorry, you are not allowed to view"
                + " revisions of this post.\",\"data\":{\"status\":%d}}";
        assertAnswer(get(0, list), 401, String.format(cannotRead, 401), null);
        for (long caller : List.of(erin, dave, carol, bob)) {
            assertAnswer(get(caller, list), 403, String.format(cannotRead, 403), null);
            assertAnswer(get(caller, list + "/" + second), 403, String.format(cannotRead, 403), null);
        }
        PostId notStyles = TestData.post(data, MAIN, "post", "publish", "p-" + System.nanoTime(), "P");
        String invalidParent = "{\"code\":\"rest_post_invalid_parent\",\"message\":\"Invalid post parent ID.\","
                + "\"data\":{\"status\":404}}";
        assertAnswer(get(0, "/" + notStyles.value() + "/revisions"), 404, invalidParent, null);
        assertAnswer(get(alice, "/99999999/revisions"), 404, invalidParent, null);
        // a parent whose content is not user global styles has none, after the capability
        PostId unflagged =
                stylesPost("publish", "Custom Styles", "{\"version\":3,\"styles\":{\"color\":{\"text\":\"#123123\"}}}");
        assertAnswer(
                get(alice, "/" + unflagged.value() + "/revisions"),
                404,
                "{\"code\":\"rest_global_styles_not_found\",\"message\":\"Cannot find user global styles revisions.\","
                        + "\"data\":{\"status\":404}}",
                "GET");
        assertAnswer(get(bob, "/" + unflagged.value() + "/revisions"), 403, String.format(cannotRead, 403), null);
        assertThat(json(get(alice, "/" + post.value()).asString())
                        .at("/_links/version-history/0/count")
                        .asLong())
                .isEqualTo(2);
    }

    @Test
    void hc22RevisionContents() {
        activate("qwrest");
        PostId post = stylesPost("publish", "Custom Styles", OWN);
        long unflagged =
                revision(post, "{\"version\":3,\"styles\":{\"color\":{\"text\":\"#0a0a0a\"}}}", "2026-12-30 16:44:50");
        long invalid = revision(post, "{\"version\":3,\"isGlobalStylesUserThemeJSON\":true,", "2026-12-30 16:44:51");
        long settingsOnly = revision(
                post,
                "{\"version\":3,\"isGlobalStylesUserThemeJSON\":true,\"settings\":{\"color\":{\"custom\":false}}}",
                "2026-12-30 16:44:52");
        long empty = revision(
                post,
                "{\"version\":3,\"isGlobalStylesUserThemeJSON\":true,\"settings\":[],\"styles\":{}}",
                "2026-12-30 16:44:53");
        long truthy = revision(
                post,
                "{\"version\":3,\"isGlobalStylesUserThemeJSON\":\"yes\",\"styles\":{\"color\":{\"text\":"
                        + "\"#0b0b0b\"}}}",
                "2026-12-30 16:44:54");
        long seeded = revision(post, SEEDED, "2026-12-30 16:44:55");
        String dates = "\"author\":0,\"date\":\"2026-12-30T16:44:5%1$d\",\"date_gmt\":\"2026-12-30T16:44:5%1$d\","
                + "\"id\":%2$d,\"modified\":\"2026-12-30T16:44:5%1$d\",\"modified_gmt\":\"2026-12-30T16:44:5%1$d\","
                + "\"parent\":%3$d}";
        String error = "{\"errors\":{\"rest_global_styles_not_found\":[\"Cannot find user global styles revisions.\"]},"
                + "\"error_data\":{\"rest_global_styles_not_found\":{\"status\":404}}}";
        long parent = post.value();
        assertThat(compact(get(alice, "/" + parent + "/revisions")))
                .isEqualTo("[{" + String.format(dates, 5, seeded, parent) + "," + error + ",{"
                        + String.format(dates, 3, empty, parent) + ",{\"settings\":{\"color\":{\"custom\":false}},"
                        + "\"styles\":{}," + String.format(dates, 2, settingsOnly, parent) + "," + error + "," + error
                        + "]");
        String noRevisions = "{\"code\":\"rest_global_styles_not_found\",\"message\":\"Cannot find user global styles"
                + " revisions.\",\"data\":{\"status\":404}}";
        for (long id : List.of(unflagged, invalid, truthy)) {
            assertAnswer(get(alice, "/" + parent + "/revisions/" + id), 404, noRevisions, "GET");
        }
        assertThat(compact(get(alice, "/" + parent + "/revisions/" + settingsOnly)))
                .isEqualTo("{\"settings\":{\"color\":{\"custom\":false}},\"styles\":{},"
                        + String.format(dates, 2, settingsOnly, parent));
        assertThat(compact(get(alice, "/" + parent + "/revisions/" + empty)))
                .isEqualTo("{" + String.format(dates, 3, empty, parent));
    }

    @Test
    void readsWriteNothing() {
        activate("qwrest");
        PostId post = stylesPost("publish", "Custom Styles", SEEDED);
        revision(post, OWN, "2026-12-30 16:41:26");
        List<String> routes = List.of(
                "/themes/qwrest",
                "/themes/qwrest/variations",
                "/" + post.value(),
                "/" + post.value() + "?context=edit",
                "/" + post.value() + "/revisions",
                "/" + post.value() + "/revisions?per_page=1",
                "/99999999");
        String before = counts();
        for (long caller : List.of(0L, erin, dave, carol, bob, alice)) {
            for (String route : routes) {
                get(caller, route);
                Http.as(bearer(caller)).head("/wp-json/wp/v2/global-styles" + route);
                Http.as(bearer(caller)).options("/wp-json/wp/v2/global-styles" + route);
            }
        }
        Http.as(bearer(dave)).get("/wp-json/wp/v2/themes?status=active");
        assertThat(counts()).isEqualTo(before);
    }

    @Test
    void themeDataIsServedAsWordPressPrintsIt() {
        activate("qwgshostile");
        Response item = assertTimeoutPreemptively(
                Duration.ofSeconds(ITEM_BOUND_SECONDS), () -> get(alice, "/themes/qwgshostile"));
        assertThat(item.statusCode()).isEqualTo(200);
        String raw = item.asString();
        // WordPress's bytes for the hostile values: slashes escaped, nothing else changed (php run, served bytes)
        assertThat(raw)
                .contains("\"color\":{\"text\":\"<\\/script><script>alert(1)<\\/script>\",\"background\":"
                        + "\"red;}body{x:1\"}")
                .contains("\"css\":\"a{}<\\/style><script>alert(2)<\\/script>\"")
                .contains("\"typography\":{\"fontFamily\":\"x<\\/style><style>y\"}")
                .contains("\"core\\/group\":{\"color\":{\"background\":\"<\\/style>\"}}");
        int start = raw.indexOf("\"theme\":[") + "\"theme\":".length();
        int end = raw.indexOf("]", start) + 1;
        String palette = raw.substring(start, end);
        assertThat(palette.length()).isEqualTo(247781);
        assertThat(sha256(palette)).isEqualTo("f6d3e2131cfc07ce0ed79a51be52b6676deeac755a95034d06b78744542987d3");
        activate("qwmany");
        Response variations = assertTimeoutPreemptively(
                Duration.ofSeconds(VARIATIONS_BOUND_SECONDS), () -> get(alice, "/themes/qwmany/variations"));
        assertThat(json(variations.asString()).size()).isEqualTo(500);
    }

    /** The bound of the hostile theme item: eight times this host's time, in whole seconds. */
    static final long ITEM_BOUND_SECONDS = 2;

    /** The bound of the 500 variations: eight times this host's time, in whole seconds. */
    static final long VARIATIONS_BOUND_SECONDS = 2;

    /** WordPress's OPTIONS of the item route, the same for every caller (php run, 1,711 bytes). */
    static final String ITEM_OPTIONS = "{\"namespace\":\"wp/v2\",\"methods\":[\"GET\",\"POST\",\"PUT\",\"PATCH\"],"
            + "\"endpoints\":[{\"methods\":[\"GET\"],\"allow_batch\":{\"v1\":false},\"args\":{\"id\":{\"description\":"
            + "\"ID of global styles config.\",\"type\":\"integer\",\"required\":false}}},{\"methods\":[\"POST\","
            + "\"PUT\",\"PATCH\"],\"allow_batch\":{\"v1\":false},\"args\":{\"styles\":{\"description\":\"Global"
            + " styles.\",\"type\":[\"object\"],\"required\":false},\"settings\":{\"description\":\"Global"
            + " settings.\",\"type\":[\"object\"],\"required\":false},\"title\":{\"description\":\"Title of the global"
            + " styles variation.\",\"type\":[\"object\",\"string\"],\"properties\":{\"raw\":{\"description\":"
            + "\"Title for the global styles variation, as it exists in the database.\",\"type\":\"string\","
            + "\"context\":[\"view\",\"edit\",\"embed\"]},\"rendered\":{\"description\":\"HTML title for the post,"
            + " transformed for display.\",\"type\":\"string\",\"context\":[\"view\",\"edit\",\"embed\"],"
            + "\"readonly\":true}},\"required\":false}}}],\"schema\":{\"$schema\":"
            + "\"http://json-schema.org/draft-04/schema#\",\"title\":\"wp_global_styles\",\"type\":\"object\","
            + "\"properties\":{\"id\":{\"description\":\"ID of global styles config.\",\"type\":\"integer\","
            + "\"context\":[\"embed\",\"view\",\"edit\"],\"readonly\":true},\"styles\":{\"description\":\"Global"
            + " styles.\",\"type\":[\"object\"],\"context\":[\"view\",\"edit\"]},\"settings\":{\"description\":"
            + "\"Global settings.\",\"type\":[\"object\"],\"context\":[\"view\",\"edit\"]},\"title\":{\"description\":"
            + "\"Title of the global styles variation.\",\"type\":[\"object\",\"string\"],\"default\":\"\","
            + "\"context\":[\"embed\",\"view\",\"edit\"],\"properties\":{\"raw\":{\"description\":\"Title for the"
            + " global styles variation, as it exists in the database.\",\"type\":\"string\",\"context\":[\"view\","
            + "\"edit\",\"embed\"]},\"rendered\":{\"description\":\"HTML title for the post, transformed for"
            + " display.\",\"type\":\"string\",\"context\":[\"view\",\"edit\",\"embed\"],\"readonly\":true}}}}}}";

    /** WordPress's OPTIONS of the theme routes (php run, 194 bytes). */
    static final String THEME_OPTIONS = "{\"namespace\":\"wp/v2\",\"methods\":[\"GET\"],\"endpoints\":[{\"methods\":"
            + "[\"GET\"],\"allow_batch\":{\"v1\":false},\"args\":{\"stylesheet\":{\"description\":\"The theme"
            + " identifier\",\"type\":\"string\",\"required\":false}}}]}";

    // ---- helpers

    static void activate(String stylesheet) {
        Jdbc.option(MAIN, "stylesheet", "\"" + stylesheet + "\"");
    }

    static String bearer(long user) {
        return user == 0 ? null : "test-" + user;
    }

    /** A GET of {@code /wp-json/wp/v2/global-styles<route>} as {@code user} (0 for anonymous). */
    static Response get(long user, String route) {
        return Http.as(bearer(user)).urlEncodingEnabled(false).get("/wp-json/wp/v2/global-styles" + route);
    }

    /** A global styles post of the main site, of {@code status}, with {@code title} and {@code content}. */
    static PostId stylesPost(String status, String title, String content) {
        PostId post =
                TestData.post(data, MAIN, "wp_global_styles", status, "wp-global-styles-" + System.nanoTime(), title);
        Jdbc.update(
                data, "update qw_post set content = ?, published_at = created_at where id = ?", content, post.value());
        return post;
    }

    /**
     * A revision of {@code post} with {@code content}, written by nobody at {@code createdAt} ({@code Y-m-d H:i:s},
     * UTC).
     */
    static long revision(PostId post, String content, String createdAt) {
        String marker = "gs-" + System.nanoTime();
        Jdbc.update(
                data,
                "insert into qw_revision (site_id, post_id, author_id, title, content, excerpt, meta, autosave,"
                        + " autosave_owner, created_at) values (?, ?, null, 'Custom Styles', ?, ?, " + TestDb.json()
                        + ", false, null, " + PostFixtures.instant() + ")",
                MAIN.value(),
                post.value(),
                content,
                marker,
                "{}",
                PostFixtures.instantText(createdAt.replace(' ', 'T') + "Z"));
        long id = Jdbc.count(data, "select id from qw_revision where excerpt = ?", marker);
        Jdbc.update(data, "update qw_revision set excerpt = '' where id = ?", id);
        return id;
    }

    /** The posts, revisions and term assignments of the database. */
    static String counts() {
        return Jdbc.count(data, "select count(*) from qw_post") + "/"
                + Jdbc.count(data, "select count(*) from qw_revision") + "/"
                + Jdbc.count(data, "select count(*) from qw_term_assignment");
    }

    static void assertAnswer(Response answer, int status, String body, String allow) {
        assertThat(answer.statusCode()).isEqualTo(status);
        assertThat(compact(answer)).isEqualTo(body);
        assertThat(answer.header("Allow")).isEqualTo(allow);
    }

    void assertItem(PostId post, long caller, String query, String expected, String allow) {
        Response answer = get(caller, "/" + post.value() + query);
        assertThat(answer.statusCode()).isEqualTo(200);
        assertThat(answer.header("Allow")).isEqualTo(allow);
        assertThat(compact(answer)).isEqualTo(expected(expected).replace("{id}", Long.toString(post.value())));
    }

    static String expected(String template) {
        if (site == null) {
            site = json(Http.as(null).get("/wp-json/").asString()).get("url").textValue();
        }
        return template.replace("{site}", site);
    }

    static String compact(Response answer) {
        return compact(answer.asString());
    }

    static String compact(String body) {
        return json(body).toString();
    }

    static JsonNode json(String text) {
        try {
            return MAPPER.readTree(text);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    static List<String> fieldNames(JsonNode node) {
        List<String> names = new ArrayList<>();
        node.fieldNames().forEachRemaining(names::add);
        return names;
    }

    static String sha256(String text) {
        try {
            return HexFormat.of()
                    .formatHex(MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
