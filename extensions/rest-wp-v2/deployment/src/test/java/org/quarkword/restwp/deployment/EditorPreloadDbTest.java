package org.quarkword.restwp.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.agroal.api.AgroalDataSource;
import io.quarkus.test.QuarkusExtensionTest;
import io.restassured.response.Response;
import io.restassured.specification.RequestSpecification;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.core.PostId;
import org.quarkword.core.SiteId;
import org.quarkword.core.UserId;
import org.quarkword.posts.PostType;
import org.quarkword.restwp.runtime.RestJson;

/**
 * The editor route's {@code preload} map, {@code GET /quarkword/v1/editor/<type>/<id>}: the requests WordPress's edit
 * screen preloads (php run of WordPress 7.1.3's edit screen on the twins of QuarkWord's own test themes), keyed by
 * WordPress's paths verbatim in WordPress's order (fact v08), the single {@code OPTIONS} key where the first OPTIONS
 * request falls, each entry the caller's own answer with only the answer's headers, nothing but 200s, the settings
 * read for administrators only, the theme's global styles and variations, the site's user global styles post (in the
 * edit context for a caller with {@code edit_theme_options}, else the view context) when the site has one, the two
 * template lookups, and the author entry only for a type supporting authors. The global styles data is the test double
 * {@link FakeGlobalStylesData} (the user post is the one a site option names), the installed themes its
 * {@link FakeGlobalStylesData.Installed}. Members of the site: the super admin alice, the site administrator sam, the
 * editor bob (Bob Baker) and the contributor dave; carol is an author on the sites a test makes.
 */
class EditorPreloadDbTest {

    /** A type in REST with an admin screen (else the editor refuses it) and without author support. */
    @PostType(
            key = "note",
            name = "Notes",
            singularName = "Note",
            restBase = "notes",
            showUi = true,
            supports = {"title", "editor"})
    public static final class NoteType {
        private NoteType() {}
    }

    @RegisterExtension
    static final QuarkusExtensionTest app = RestApp.network(
            EditorPreloadDbTest.class,
            NoteType.class,
            FakeGlobalStylesData.class,
            FakeGlobalStylesData.Installed.class,
            FakeEditorThemeAssets.class,
            PostFixtures.class,
            PostFixtures.Builder.class);

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private static final String EDITOR = "/wp-json/quarkword/v1/editor/";

    private static final String INDEX_FIELDS = "description,gmt_offset,home,image_max_bit_depth,image_sizes,"
            + "image_size_threshold,image_strip_meta,name,site_icon,site_icon_url,site_logo,timezone_string,url,"
            + "page_for_posts,page_on_front,show_on_front";

    static AgroalDataSource data;
    static SiteId site;
    static String host;
    static long alice;
    static long sam;
    static long bob;
    static long dave;
    static long carol;

    @BeforeAll
    static void members() {
        data = Jdbc.dataSource();
        site = TestData.site(data);
        host = Jdbc.strings(data, "select domain from qw_site where id = ?", site.value())
                .get(0);
        alice = member("alice", "Alice Adams", "alice@example.com", "administrator");
        TestData.superAdmin(data, UserId.of(alice));
        sam = member("sam", "Sam Site", "sam@example.com", "administrator");
        bob = member("bob", "Bob Baker", "bob@example.com", "editor");
        dave = member("dave", "Dave Diaz", "dave@example.com", "contributor");
        carol = TestData.profile(data, "carol", "Carol Cole", "carol@example.com")
                .value();
    }

    private static long member(String nicename, String displayName, String email, String role) {
        UserId user = TestData.profile(data, nicename, displayName, email);
        TestData.member(data, site, user, "[\"" + role + "\"]");
        return user.value();
    }

    /**
     * Fact v08: the keys for bob on post {@code id} of the test site (the classic theme {@code quarkword}, no user
     * post), in WordPress's order, with the author entry (bob).
     */
    private static List<String> keysForBob(PostId post) {
        return List.of(
                "/wp/v2/types?context=view",
                "/wp/v2/taxonomies?context=view",
                "/wp/v2/posts/" + post.value() + "?context=edit",
                "/wp/v2/types/post?context=edit",
                "/wp/v2/users/me",
                "OPTIONS",
                "/wp/v2/posts/" + post.value() + "/autosaves?context=edit",
                "/wp/v2/global-styles/themes/quarkword?context=view",
                "/wp/v2/global-styles/themes/quarkword/variations?context=view",
                "/wp/v2/themes?context=edit&status=active",
                "/wp/v2/block-patterns/categories",
                "/?_fields=" + INDEX_FIELDS,
                "/wp/v2/templates/lookup?slug=single-post-" + slugOf(post),
                "/wp/v2/templates/lookup?slug=front-page",
                "/wp/v2/taxonomies?context=edit",
                "/wp/v2/users/" + bob + "?context=view&_fields=id,name");
    }

    @Test
    void keysAndOrderForBob() {
        PostId post = publishedOf(bob);
        Response answer = as(bob).get(EDITOR + "post/" + post.value());
        answer.then().statusCode(200).header("Allow", "GET");
        JsonNode body = json(answer);
        assertThat(names(body))
                .containsExactly("settings", "preload", "blockDefinitions", "blockStyles", "dateSettings");
        JsonNode preload = body.get("preload");
        assertThat(names(preload)).containsExactlyElementsOf(keysForBob(post));
        // the OPTIONS key right after /wp/v2/users/me holds the OPTIONS answers, the posts route last
        assertThat(names(preload.get("OPTIONS")))
                .containsExactly(
                        "/wp/v2/media",
                        "/wp/v2/pages",
                        "/wp/v2/blocks",
                        "/wp/v2/templates",
                        "/wp/v2/settings",
                        "/wp/v2/posts");
        // every entry is {body, headers}
        for (String key : names(preload)) {
            if (key.equals("OPTIONS")) {
                for (String route : names(preload.get("OPTIONS"))) {
                    assertThat(names(preload.get("OPTIONS").get(route)))
                            .as(route)
                            .containsExactly("body", "headers");
                }
            } else {
                assertThat(names(preload.get(key))).as(key).containsExactly("body", "headers");
            }
        }
    }

    @Test
    void entriesAreTheCallersOwnAnswers() {
        PostId bobs = publishedOf(bob);
        PostId daves = draftOf(dave);
        for (long user : List.of(bob, dave)) {
            PostId post = user == bob ? bobs : daves;
            JsonNode preload = preload(user, "post", post);
            for (String key : names(preload)) {
                if (key.equals("OPTIONS")) {
                    for (String route : names(preload.get("OPTIONS"))) {
                        Response http = as(user).options("/wp-json" + route);
                        http.then().statusCode(200);
                        JsonNode entry = preload.get("OPTIONS").get(route);
                        assertThat(entry.get("body"))
                                .as("OPTIONS %s as %s", route, user)
                                .isEqualTo(json(http));
                        assertThat(entry.at("/headers/Allow").textValue())
                                .as("Allow of OPTIONS %s", route)
                                .isEqualTo(http.header("Allow"));
                    }
                    continue;
                }
                Response http = as(user).get("/wp-json" + key);
                http.then().statusCode(200);
                JsonNode entry = preload.get(key);
                assertThat(entry.get("body")).as("%s as %s", key, user).isEqualTo(json(http));
                assertThat(entry.at("/headers/Allow").textValue())
                        .as("Allow of %s", key)
                        .isEqualTo(http.header("Allow"));
            }
        }
        // the post item's own headers: the alternate Link before Allow (fact v08); dave's entry is dave's draft
        JsonNode bobsPreload = preload(bob, "post", bobs);
        JsonNode item = bobsPreload.get("/wp/v2/posts/" + bobs.value() + "?context=edit");
        assertThat(names(item.get("headers"))).containsExactly("Link", "Allow");
        assertThat(item.at("/headers/Link").textValue())
                .isEqualTo(as(bob).get("/wp-json/wp/v2/posts/" + bobs.value() + "?context=edit")
                        .header("Link"));
        assertThat(item.at("/headers/Allow").textValue()).isEqualTo("GET, POST, PUT, PATCH, DELETE");
        assertThat(item.at("/body/content/raw").isTextual()).isTrue();
        JsonNode davesPreload = preload(dave, "post", daves);
        assertThat(davesPreload
                        .get("/wp/v2/posts/" + daves.value() + "?context=edit")
                        .at("/body/status")
                        .textValue())
                .isEqualTo("draft");
        assertThat(davesPreload.at("/~1wp~1v2~1users~1me/body/id").longValue()).isEqualTo(dave);
        assertThat(bobsPreload.at("/~1wp~1v2~1users~1me/body/id").longValue()).isEqualTo(bob);
        // the themes collection: the totals as JSON numbers, then Allow (fact v08)
        JsonNode themes = bobsPreload.get("/wp/v2/themes?context=edit&status=active");
        assertThat(names(themes.get("headers"))).containsExactly("X-WP-Total", "X-WP-TotalPages", "Allow");
        assertThat(themes.at("/headers/X-WP-Total").isIntegralNumber()).isTrue();
        assertThat(themes.at("/headers/X-WP-Total").intValue()).isEqualTo(1);
        assertThat(themes.at("/headers/X-WP-TotalPages").intValue()).isEqualTo(1);
        assertThat(themes.at("/headers/Allow").textValue()).isEqualTo("GET");
        assertThat(themes.at("/body/0/stylesheet").textValue()).isEqualTo("quarkword");
        // elsewhere only Allow
        assertThat(names(bobsPreload.get("/wp/v2/types?context=view").get("headers")))
                .containsExactly("Allow");
        assertThat(names(bobsPreload.get("OPTIONS").get("/wp/v2/posts").get("headers")))
                .containsExactly("Allow");
        assertThat(bobsPreload
                        .get("OPTIONS")
                        .get("/wp/v2/posts")
                        .at("/headers/Allow")
                        .textValue())
                .isEqualTo("GET, POST");
        // the index entry carries the requested fields only, the autosaves none
        assertThat(names(bobsPreload.get("/?_fields=" + INDEX_FIELDS).get("body")))
                .contains("description", "name", "url", "home", "gmt_offset", "timezone_string")
                .doesNotContain("namespaces", "routes");
        assertThat(bobsPreload
                        .get("/wp/v2/posts/" + bobs.value() + "/autosaves?context=edit")
                        .get("body")
                        .toString())
                .isEqualTo("[]");
    }

    @Test
    void nonAdministratorsLoseSettings() {
        PostId bobs = publishedOf(bob);
        PostId daves = draftOf(dave);
        for (long user : List.of(bob, dave)) {
            JsonNode preload = preload(user, "post", user == bob ? bobs : daves);
            assertThat(names(preload)).as("%s", user).doesNotContain("/wp/v2/settings");
            // the OPTIONS entry stays, a 200 whose caller has no method: "headers": [] (facts v08, v09)
            JsonNode options = preload.get("OPTIONS").get("/wp/v2/settings");
            assertThat(options).as("%s", user).isNotNull();
            assertThat(options.get("headers").toString()).isEqualTo("[]");
            assertThat(options.at("/body/namespace").textValue()).isEqualTo("wp/v2");
        }
        for (long administrator : List.of(alice, sam)) {
            PostId post = publishedOf(administrator);
            JsonNode preload = preload(administrator, "post", post);
            List<String> keys = names(preload);
            assertThat(keys).as("%s", administrator).contains("/wp/v2/settings");
            // right after the autosaves, before the theme's global styles (fact v08)
            assertThat(keys.indexOf("/wp/v2/settings"))
                    .isEqualTo(keys.indexOf("/wp/v2/posts/" + post.value() + "/autosaves?context=edit") + 1);
            assertThat(keys.get(keys.indexOf("/wp/v2/settings") + 1))
                    .isEqualTo("/wp/v2/global-styles/themes/quarkword?context=view");
            JsonNode settings = preload.get("/wp/v2/settings");
            assertThat(settings.at("/headers/Allow").textValue()).isEqualTo("GET, POST, PUT, PATCH");
            assertThat(settings.at("/body/title").isTextual()).isTrue();
            assertThat(preload.get("OPTIONS")
                            .get("/wp/v2/settings")
                            .at("/headers/Allow")
                            .textValue())
                    .isEqualTo("GET, POST, PUT, PATCH");
        }
    }

    /** The user global styles post's content of the map tests: custom CSS that would close a script element. */
    static final String SCRIPT_CSS =
            "{\"version\":3,\"isGlobalStylesUserThemeJSON\":true,\"styles\":{\"css\":\"p{color:red}</script><script>"
                    + "alert(9)</script>\"}}";

    /**
     * WordPress's whole list on a block theme with a user post, per role: the templates OPTIONS after the blocks', the
     * theme's global styles and variations in the view context after the settings, the themes entry, the user post's
     * OPTIONS and its item (edit context for the administrator, view context for the editor and the author), the
     * lookups of the post's own template ({@code single-post-<slug>}, {@code page-<slug>} for a page) and of the front
     * page after the site index; the settings dropped for the editor and the author (403). The author's user post entry
     * is the view shape; a user post holding {@code </script>} in its CSS is JSON text in the map.
     */
    @Test
    void hc37PreloadMapInWordPressOrder() {
        Themed site = themed("qwrest", SCRIPT_CSS);
        PostId post = PostFixtures.builder(site.id())
                .author(carol)
                .slug("carols-post")
                .title("Carol's post")
                .insert(data);
        String user = "/wp/v2/global-styles/" + site.userPost();
        for (long caller : List.of(sam, bob, carol)) {
            JsonNode preload = preload(site, caller, "post", post);
            boolean admin = caller == sam;
            List<String> keys = new ArrayList<>(List.of(
                    "/wp/v2/types?context=view",
                    "/wp/v2/taxonomies?context=view",
                    "/wp/v2/posts/" + post.value() + "?context=edit",
                    "/wp/v2/types/post?context=edit",
                    "/wp/v2/users/me",
                    "OPTIONS",
                    "/wp/v2/posts/" + post.value() + "/autosaves?context=edit"));
            if (admin) {
                keys.add("/wp/v2/settings");
            }
            keys.addAll(List.of(
                    "/wp/v2/global-styles/themes/qwrest?context=view",
                    "/wp/v2/global-styles/themes/qwrest/variations?context=view",
                    "/wp/v2/themes?context=edit&status=active",
                    user + (admin ? "?context=edit" : "?context=view"),
                    "/wp/v2/block-patterns/categories",
                    "/?_fields=" + INDEX_FIELDS,
                    "/wp/v2/templates/lookup?slug=single-post-carols-post",
                    "/wp/v2/templates/lookup?slug=front-page",
                    "/wp/v2/taxonomies?context=edit",
                    "/wp/v2/users/" + carol + "?context=view&_fields=id,name"));
            assertThat(names(preload)).as("keys of %s", caller).containsExactlyElementsOf(keys);
            JsonNode options = preload.get("OPTIONS");
            assertThat(names(options))
                    .as("OPTIONS of %s", caller)
                    .containsExactly(
                            "/wp/v2/media",
                            "/wp/v2/pages",
                            "/wp/v2/blocks",
                            "/wp/v2/templates",
                            "/wp/v2/settings",
                            user,
                            "/wp/v2/posts");
            assertThat(options.at("/~1wp~1v2~1templates/headers").toString())
                    .isEqualTo(admin ? "{\"Allow\":\"GET, POST\"}" : "{\"Allow\":\"GET\"}");
            assertThat(options.get(user).get("headers").toString())
                    .isEqualTo(admin ? "{\"Allow\":\"GET, POST, PUT, PATCH\"}" : "{\"Allow\":\"GET\"}");
            assertThat(options.at("/~1wp~1v2~1settings/headers").toString())
                    .isEqualTo(admin ? "{\"Allow\":\"GET, POST, PUT, PATCH\"}" : "[]");
            assertThat(options.at("/~1wp~1v2~1pages/headers").toString())
                    .isEqualTo(caller == carol ? "{\"Allow\":\"GET\"}" : "{\"Allow\":\"GET, POST\"}");
            JsonNode item = preload.get(user + (admin ? "?context=edit" : "?context=view"));
            // the stored CSS, closing a script element, is a JSON string of the map, never markup
            assertThat(item.at("/body/styles/css").isTextual()).isTrue();
            assertThat(item.at("/body/styles/css").textValue())
                    .isEqualTo("p{color:red}</script><script>alert(9)</script>");
            assertThat(item.at("/body/id").longValue()).isEqualTo(site.userPost());
            if (caller == carol) {
                // the view shape, as WordPress preloads it for an author: the raw title kept, no custom CSS action
                assertThat(item.at("/body/title/raw").textValue()).isEqualTo("Custom Styles");
                assertThat(names(item.at("/body/_links"))).doesNotContain("wp:action-edit-css");
                assertThat(item.get("headers").toString()).isEqualTo("{\"Allow\":\"GET\"}");
                assertThat(item.get("body"))
                        .isEqualTo(
                                json(Http.at(site.host(), "test-" + carol).get("/wp-json" + user + "?context=view")));
            }
        }
        // a page: the lookup of page-<slug>, the pages OPTIONS kept in its first place
        PostId page = PostFixtures.builder(site.id())
                .type("page")
                .author(sam)
                .slug("sample-page")
                .title("Sample Page")
                .insert(data);
        JsonNode pagePreload = preload(site, sam, "page", page);
        assertThat(names(pagePreload))
                .contains("/wp/v2/templates/lookup?slug=page-sample-page", "/wp/v2/templates/lookup?slug=front-page")
                .doesNotContain("/wp/v2/templates/lookup?slug=single-page-sample-page");
        assertThat(names(pagePreload.get("OPTIONS")))
                .containsExactly(
                        "/wp/v2/media", "/wp/v2/pages", "/wp/v2/blocks", "/wp/v2/templates", "/wp/v2/settings", user);
        // a draft without a slug looks up single-post alone
        PostId draft = PostFixtures.builder(site.id())
                .status("draft")
                .author(carol)
                .slug("")
                .title("No name yet")
                .publishedAt(null)
                .insert(data);
        assertThat(names(preload(site, carol, "post", draft)))
                .contains("/wp/v2/templates/lookup?slug=single-post")
                .noneMatch(key -> key.startsWith("/wp/v2/templates/lookup?slug=single-post-"));
    }

    /**
     * Each site's map follows its own active theme and user post: two sites with different themes preload their own
     * global styles, variations and user posts, and after a theme switch the next map shows the new theme.
     */
    @Test
    void preloadFollowsEachSitesTheme() {
        Themed parent = themed("qwrest", "{\"version\":3,\"isGlobalStylesUserThemeJSON\":true}");
        Themed child = themed("qwrestkid", "{\"version\":3,\"isGlobalStylesUserThemeJSON\":true}");
        PostId parentPost = PostFixtures.builder(parent.id()).author(sam).insert(data);
        PostId childPost = PostFixtures.builder(child.id()).author(sam).insert(data);
        List<String> parentKeys = names(preload(parent, sam, "post", parentPost));
        List<String> childKeys = names(preload(child, sam, "post", childPost));
        assertThat(parentKeys)
                .contains(
                        "/wp/v2/global-styles/themes/qwrest?context=view",
                        "/wp/v2/global-styles/themes/qwrest/variations?context=view",
                        "/wp/v2/global-styles/" + parent.userPost() + "?context=edit")
                .noneMatch(key -> key.contains("qwrestkid") || key.contains("/" + child.userPost() + "?"));
        assertThat(childKeys)
                .contains(
                        "/wp/v2/global-styles/themes/qwrestkid?context=view",
                        "/wp/v2/global-styles/themes/qwrestkid/variations?context=view",
                        "/wp/v2/global-styles/" + child.userPost() + "?context=edit")
                .noneMatch(key -> key.contains("themes/qwrest?") || key.contains("/" + parent.userPost() + "?"));
        // the parent's site switches to the classic theme
        TestData.siteOption(data, parent.id(), "stylesheet", "\"quarkword\"");
        assertThat(names(preload(parent, sam, "post", parentPost)))
                .contains(
                        "/wp/v2/global-styles/themes/quarkword?context=view",
                        "/wp/v2/global-styles/themes/quarkword/variations?context=view")
                .noneMatch(key -> key.contains("themes/qwrest"));
    }

    /**
     * The editor route and its preloads write nothing, for every role: the site's posts (their meta and modification
     * times too), options, revisions, terms and term assignments stay as they were. A site without its user post
     * preloads neither user post entry and creates none.
     */
    @Test
    void preloadWritesNothing() {
        Themed seeded = themed("qwrest", SCRIPT_CSS);
        Themed missing = themed("qwrest", null);
        for (Themed site : List.of(seeded, missing)) {
            PostId post = PostFixtures.builder(site.id()).author(carol).insert(data);
            List<Object> before = counts(site.id());
            for (long caller : List.of(sam, bob, carol)) {
                JsonNode preload = preload(site, caller, "post", post);
                List<String> keys = new ArrayList<>(names(preload));
                keys.addAll(names(preload.get("OPTIONS")));
                if (site == missing) {
                    assertThat(keys)
                            .as("%s", caller)
                            .noneMatch(key -> key.startsWith("/wp/v2/global-styles/")
                                    && !key.startsWith("/wp/v2/global-styles/themes/"));
                } else {
                    assertThat(keys).as("%s", caller).contains("/wp/v2/global-styles/" + site.userPost());
                }
                assertThat(counts(site.id())).as("rows after %s", caller).isEqualTo(before);
            }
            // a contributor cannot edit carol's post: refused, nothing written either
            Http.at(site.host(), "test-" + dave)
                    .get(EDITOR + "post/" + post.value())
                    .then()
                    .statusCode(403);
            assertThat(counts(site.id())).isEqualTo(before);
        }
    }

    @Test
    void authorEntryOnlyForAuthorTypes() {
        PostId page = PostFixtures.builder(site)
                .type("page")
                .author(bob)
                .title("Page " + UUID.randomUUID())
                .insert(data);
        JsonNode preload = preload(bob, "page", page);
        String author = "/wp/v2/users/" + bob + "?context=view&_fields=id,name";
        List<String> keys = names(preload);
        assertThat(keys).endsWith("/wp/v2/taxonomies?context=edit", author);
        assertThat(preload.get(author).get("body").toString()).isEqualTo("{\"id\":" + bob + ",\"name\":\"Bob Baker\"}");
        assertThat(preload.get(author).at("/headers/Allow").textValue()).isEqualTo("GET, POST, PUT, PATCH");
        assertThat(keys)
                .contains("/wp/v2/pages/" + page.value() + "?context=edit", "/wp/v2/types/page?context=edit")
                .doesNotContain("/wp/v2/posts/" + page.value() + "?context=edit");
        assertThat(names(preload.get("OPTIONS")))
                .containsExactly(
                        "/wp/v2/media", "/wp/v2/pages", "/wp/v2/blocks", "/wp/v2/templates", "/wp/v2/settings");
        // a type without author support preloads no author (its posts route is the OPTIONS base)
        PostId note = PostFixtures.builder(site)
                .type("note")
                .author(bob)
                .title("Note " + UUID.randomUUID())
                .insert(data);
        JsonNode notes = preload(bob, "note", note);
        assertThat(names(notes))
                .noneMatch(key -> key.startsWith("/wp/v2/users/" + bob))
                .endsWith("/wp/v2/taxonomies?context=edit")
                .contains("/wp/v2/notes/" + note.value() + "?context=edit", "/wp/v2/types/note?context=edit");
        assertThat(names(notes.get("OPTIONS")))
                .containsExactly(
                        "/wp/v2/media",
                        "/wp/v2/pages",
                        "/wp/v2/blocks",
                        "/wp/v2/templates",
                        "/wp/v2/settings",
                        "/wp/v2/notes");
        // the autosaves entry is preloaded whatever the type supports (the client then never asks)
        assertThat(names(notes)).contains("/wp/v2/notes/" + note.value() + "/autosaves?context=edit");
    }

    // ---- helpers

    /** A request to the test site as the user with this id, or anonymous when null. */
    private static RequestSpecification as(Long user) {
        return Http.at(host, user == null ? null : "test-" + user);
    }

    private static JsonNode preload(long user, String type, PostId post) {
        Response answer = as(user).get(EDITOR + type + "/" + post.value());
        answer.then().statusCode(200);
        return json(answer).get("preload");
    }

    /** The preload map of {@code user} for the post on the themed site. */
    private static JsonNode preload(Themed site, long user, String type, PostId post) {
        Response answer = Http.at(site.host(), "test-" + user).get(EDITOR + type + "/" + post.value());
        answer.then().statusCode(200);
        return json(answer).get("preload");
    }

    /** The post's stored slug. */
    private static String slugOf(PostId post) {
        return Jdbc.strings(data, "select slug from qw_post where id = ?", post.value())
                .get(0);
    }

    /** A new site of the test network: its id, its host and its user global styles post (0 for none). */
    record Themed(SiteId id, String host, long userPost) {}

    /**
     * A new site whose active theme is {@code stylesheet}, sam its administrator, bob its editor, carol its author and
     * dave its contributor; with {@code content}, a user global styles post of that content, which the site names as
     * its user post.
     */
    private static Themed themed(String stylesheet, String content) {
        SiteId id = TestData.siteIn(data, "UTC");
        TestData.siteOption(
                data, id, "stylesheet", RestJson.NODES.textNode(stylesheet).toString());
        TestData.member(data, id, UserId.of(sam), "[\"administrator\"]");
        TestData.member(data, id, UserId.of(bob), "[\"editor\"]");
        TestData.member(data, id, UserId.of(carol), "[\"author\"]");
        TestData.member(data, id, UserId.of(dave), "[\"contributor\"]");
        long userPost = 0;
        if (content != null) {
            userPost = PostFixtures.builder(id)
                    .type("wp_global_styles")
                    .slug("wp-global-styles-" + stylesheet)
                    .title("Custom Styles")
                    .content(content)
                    .insert(data)
                    .value();
            TestData.siteOption(data, id, FakeGlobalStylesData.USER_POST, String.valueOf(userPost));
        }
        String host = Jdbc.strings(data, "select domain from qw_site where id = ?", id.value())
                .get(0);
        return new Themed(id, host, userPost);
    }

    /**
     * The site's rows a read must leave alone: posts, options, revisions, terms and term assignments counted, and each
     * post's meta and modification time.
     */
    private static List<Object> counts(SiteId site) {
        return List.of(
                Jdbc.strings(data, "select meta from qw_post where site_id = ? order by id", site.value()),
                Jdbc.strings(data, "select modified_at from qw_post where site_id = ? order by id", site.value()),
                Jdbc.count(data, "select count(*) from qw_post where site_id = ?", site.value()),
                Jdbc.count(data, "select count(*) from qw_option where site_id = ?", site.value()),
                Jdbc.count(
                        data,
                        "select count(*) from qw_revision r join qw_post p on p.id = r.post_id where p.site_id = ?",
                        site.value()),
                Jdbc.count(data, "select count(*) from qw_term where site_id = ?", site.value()),
                Jdbc.count(
                        data,
                        "select count(*) from qw_term_assignment a join qw_post p on p.id = a.post_id"
                                + " where p.site_id = ?",
                        site.value()));
    }

    private static PostId publishedOf(long author) {
        return PostFixtures.builder(site)
                .author(author)
                .title("Edited " + UUID.randomUUID())
                .insert(data);
    }

    private static PostId draftOf(long author) {
        return PostFixtures.builder(site)
                .status("draft")
                .author(author)
                .title("Drafted " + UUID.randomUUID())
                .publishedAt(null)
                .insert(data);
    }

    private static List<String> names(JsonNode node) {
        List<String> names = new ArrayList<>();
        node.fieldNames().forEachRemaining(names::add);
        return names;
    }

    private static JsonNode json(Response response) {
        try {
            return MAPPER.readTree(response.asString());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
