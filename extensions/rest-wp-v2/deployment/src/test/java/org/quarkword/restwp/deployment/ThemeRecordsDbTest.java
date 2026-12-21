package org.quarkword.restwp.deployment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.equalTo;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.agroal.api.AgroalDataSource;
import io.quarkus.test.QuarkusExtensionTest;
import io.restassured.response.Response;
import io.restassured.specification.RequestSpecification;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.core.PostId;
import org.quarkword.core.SiteId;
import org.quarkword.core.UserId;
import org.quarkword.restwp.runtime.RestJson;

/**
 * The themes routes over installed themes, as WordPress answers them with the same themes: each record's fields, the
 * active theme's supports, URIs and links, the inactive themes' rich fields, the collection and its statuses, the
 * permission table, odd and hostile stylesheets, field selection, the request's scheme, the user global styles link
 * (only when its post exists, never written on a read), the index's active theme link, and each site's own active
 * theme. The themes are {@link FixedThemes}; every expected value is WordPress's, with the site's host and WordPress's
 * REST prefix replaced by this site's. Members of each site: alice (administrator and super admin), the editor bob,
 * the author carol, the contributor dave and the subscriber erin.
 */
class ThemeRecordsDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = RestApp.network(ThemeRecordsDbTest.class, FixedThemes.class)
            .overrideConfigKey("quarkus.http.proxy.proxy-address-forwarding", "true")
            .overrideConfigKey("quarkus.http.proxy.allow-x-forwarded", "true");

    static AgroalDataSource data;
    static long alice;
    static long bob;
    static long carol;
    static long dave;
    static long erin;

    @BeforeAll
    static void users() {
        data = Jdbc.dataSource();
        alice = TestData.profile(data, "administrator").value();
        TestData.superAdmin(data, UserId.of(alice));
        bob = TestData.profile(data, "editor").value();
        carol = TestData.profile(data, "author").value();
        dave = TestData.profile(data, "contributor").value();
        erin = TestData.profile(data, "subscriber").value();
    }

    /** A new site whose {@code stylesheet} option names {@code stylesheet}, with the five members; its host. */
    static String site(String stylesheet) {
        SiteId site = TestData.siteIn(data, "UTC");
        TestData.siteOption(
                data, site, "stylesheet", RestJson.NODES.textNode(stylesheet).toString());
        TestData.member(data, site, UserId.of(alice), "[\"administrator\"]");
        TestData.member(data, site, UserId.of(bob), "[\"editor\"]");
        TestData.member(data, site, UserId.of(carol), "[\"author\"]");
        TestData.member(data, site, UserId.of(dave), "[\"contributor\"]");
        TestData.member(data, site, UserId.of(erin), "[\"subscriber\"]");
        return host(site);
    }

    static String host(SiteId site) {
        return Jdbc.strings(data, "select domain from qw_site where id = ?", site.value())
                .get(0);
    }

    static SiteId siteOf(String host) {
        return SiteId.of(Jdbc.count(data, "select id from qw_site where domain = ?", host));
    }

    /** A request to the site as the user, or anonymous for 0. */
    static RequestSpecification as(String host, long user) {
        return Http.at(host, user == 0 ? null : "test-" + user);
    }

    @Test
    void classicDeclaringNothing() {
        String host = site("qwa-classic");
        Response item = as(host, alice).get("/wp-json/wp/v2/themes/qwa-classic");
        item.then().statusCode(200).header("Allow", "GET");
        JsonNode theme = json(item.asString());
        // the default template types and template part areas are WordPress's own lists, whatever the theme
        assertThat(theme.get("default_template_types").size()).isEqualTo(26);
        assertThat(theme.at("/default_template_types/0/slug").asText()).isEqualTo("index");
        assertThat(theme.get("default_template_part_areas").size()).isEqualTo(4);
        // no user global styles link: no global styles post exists, and the read writes none
        assertThat(php(withoutDefaults(theme))).isEqualTo(php(CLASSIC_ITEM, host));
    }

    @Test
    void supportsEncodedAsWordPress() {
        String host = site("qwa-sup");
        assertThat(php(json(as(host, alice)
                                .get("/wp-json/wp/v2/themes/qwa-sup?_fields=theme_supports")
                                .asString())
                        .get("theme_supports")))
                .isEqualTo(php(SUP_SUPPORTS, host));
    }

    @Test
    void childActive() {
        String host = site("qwa-child2");
        // the parent's template_uri; a block theme by its parent; the export link GET for an administrator
        assertActive(host, alice, "qwa-child2", CHILD2_ADMIN);
        // a contributor sees the same record; the export link allows nothing
        assertActive(host, dave, "qwa-child2", CHILD2_CONTRIBUTOR);
    }

    @Test
    void blockActive() {
        String host = site("qwa-block");
        assertActive(host, alice, "qwa-block", BLOCK_ADMIN);
        assertActive(host, dave, "qwa-block", BLOCK_CONTRIBUTOR);
        assertThat(json(as(host, dave).get("/wp-json/wp/v2/themes/qwa-block").asString())
                        .at("/_links/wp:export-theme/0")
                        .toString())
                .isEqualTo("{\"targetHints\":{\"allow\":[]},\"href\":\"http://" + host
                        + "/wp-json/wp-block-editor/v1/export\"}");
        // an editor may view the active theme but not export it: nothing allowed either
        assertThat(json(as(host, bob).get("/wp-json/wp/v2/themes/qwa-block").asString())
                        .at("/_links/wp:export-theme/0")
                        .toString())
                .isEqualTo("{\"targetHints\":{\"allow\":[]},\"href\":\"http://" + host
                        + "/wp-json/wp-block-editor/v1/export\"}");
    }

    /** The active theme's item and its one-item list (context edit) are both WordPress's {@code expected}. */
    private void assertActive(String host, long user, String stylesheet, String expected) {
        Response item = as(host, user).get("/wp-json/wp/v2/themes/" + stylesheet + "?context=edit");
        item.then().statusCode(200);
        assertThat(php(withoutDefaults(json(item.asString())))).isEqualTo(php(expected, host));
        Response list = as(host, user).get("/wp-json/wp/v2/themes?status=active&context=edit");
        list.then().statusCode(200).header("X-WP-Total", "1").header("X-WP-TotalPages", "1");
        JsonNode listed = json(list.asString());
        assertThat(listed.size()).isEqualTo(1);
        assertThat(php(withoutDefaults(listed.get(0)))).isEqualTo(php(expected, host));
    }

    @Test
    void inactiveRichFields() {
        String host = site("qwa-classic");
        // raw is the header value, rendered the displayed one: marked up, texturised, linked; tags with gaps
        Map<String, String> expected = new LinkedHashMap<>();
        expected.put("qwa-headers", HEADERS_ITEM);
        expected.put("qwa-noname", NONAME_ITEM);
        expected.put("qwa-sup", SUP_INACTIVE);
        expected.put("qwa-group/qwa-nested", NESTED_INACTIVE);
        expected.put("qwa-\u00e9", ACCENT_INACTIVE);
        expected.put("qwa-block", BLOCK_INACTIVE);
        expected.put("qwa-child2", CHILD2_INACTIVE);
        expected.forEach((stylesheet, record) -> {
            Response item = as(host, alice).get("/wp-json/wp/v2/themes/" + stylesheet + "?context=edit");
            item.then().statusCode(200);
            assertThat(php(json(item.asString()))).as(stylesheet).isEqualTo(php(record, host));
        });
    }

    @Test
    void collectionAsWordPress() {
        String host = site("qwa-classic");
        // every installed theme in discovery order, the active one with its supports; one page
        Response all = as(host, alice).get("/wp-json/wp/v2/themes");
        all.then().statusCode(200).header("X-WP-Total", "10").header("X-WP-TotalPages", "1");
        List<String> items = new ArrayList<>();
        for (JsonNode theme : json(all.asString())) {
            items.add(
                    theme.get("stylesheet").asText() + ":" + theme.get("status").asText()
                            + (theme.has("theme_supports") ? ":supports" : "") + ":" + fieldNames(theme.get("_links")));
        }
        assertThat(items)
                .containsExactly(
                        "qwa-block:inactive:[self, collection]",
                        "qwa-child2:inactive:[self, collection]",
                        "qwa-classic:active:supports:[self, collection]",
                        "qwa-group/qwa-nested:inactive:[self, collection]",
                        "qwa-headers:inactive:[self, collection]",
                        "qwa-hybrid:inactive:[self, collection]",
                        "qwa-noname:inactive:[self, collection]",
                        "qwa-sup:inactive:[self, collection]",
                        "qwa-wide:inactive:[self, collection]",
                        "qwa-\u00e9:inactive:[self, collection]");
        Response inactive = as(host, alice).get("/wp-json/wp/v2/themes?status=inactive");
        inactive.then().statusCode(200).header("X-WP-Total", "9").header("X-WP-TotalPages", "1");
        assertThat(json(inactive.asString()).findValuesAsText("status")).doesNotContain("active");
        as(host, alice)
                .get("/wp-json/wp/v2/themes?status[]=active&status[]=inactive")
                .then()
                .statusCode(200)
                .header("X-WP-Total", "10");
        // the listed record is the item's
        assertThat(php(json(all.asString()).get(6))).isEqualTo(php(NONAME_ITEM, host));
    }

    @Test
    void oddStylesheets() {
        String host = site("qwa-classic");
        // a theme in a group directory, by its raw and its encoded slash; an accented one, raw and encoded
        for (String path : List.of("qwa-group/qwa-nested", "qwa-group%2Fqwa-nested")) {
            Response nested = as(host, alice).urlEncodingEnabled(false).get("/wp-json/wp/v2/themes/" + path);
            nested.then().statusCode(200);
            assertThat(php(json(nested.asString()))).as(path).isEqualTo(php(NESTED_INACTIVE, host));
        }
        for (String path : List.of("qwa-\u00e9", "qwa-%C3%A9")) {
            Response accent =
                    as(host, alice).urlEncodingEnabled(!path.contains("%")).get("/wp-json/wp/v2/themes/" + path);
            accent.then().statusCode(200);
            assertThat(php(json(accent.asString()))).as(path).isEqualTo(php(ACCENT_INACTIVE, host));
        }
        // a theme that is not installed
        as(host, alice)
                .get("/wp-json/wp/v2/themes/qwa-gone")
                .then()
                .statusCode(404)
                .header("Allow", "GET")
                .body(equalTo("{\"code\":\"rest_theme_not_found\",\"message\":\"Theme not found.\","
                        + "\"data\":{\"status\":404}}"));
    }

    @Test
    void hostileStylesheetsAreNotFound() {
        String host = site("qwa-classic");
        // names that are not exactly an installed theme: another case, a space, dot segments, a group directory
        // (with or without the trailing slash the API path drops), a grouped theme without its group or in another
        // case, NUL, a backslash, 2,000 characters; each is the administrator's 404 and the contributor's 403, never a
        // failure
        long started = System.nanoTime();
        List<String> paths = List.of(
                "QWA-Classic",
                "qwa-classic%20",
                "%2E%2E%2Fthemes",
                "qwa-classic%2F%2E%2E",
                "qwa-group",
                "qwa-group/",
                "qwa-nested",
                "qwa-group/QWA-NESTED",
                "qwa-classic%00",
                "qwa-classic%2500",
                "%2e%2e%5cqwa-classic",
                "a".repeat(2_000));
        Map<String, String> answers = new LinkedHashMap<>();
        Map<String, String> expected = new LinkedHashMap<>();
        for (String path : paths) {
            String shown = path.length() > 40 ? "a x " + path.length() : path;
            answers.put(shown, answer(as(host, alice), path) + " " + answer(as(host, dave), path));
            expected.put(shown, "404/rest_theme_not_found 403/rest_cannot_view_themes");
        }
        assertThat(answers).isEqualTo(expected);
        // a lone dot segment leaves the themes route (the path is normalised before routing): no route, for anyone
        for (long user : List.of(alice, dave)) {
            assertThat(answer(as(host, user), "%2E%2E")).isEqualTo("404/rest_no_route");
        }
        // 10,000 characters are refused by the HTTP server before any route: 414, no body
        Response long10k = as(host, alice).urlEncodingEnabled(false).get("/wp-json/wp/v2/themes/" + "a".repeat(10_000));
        assertThat(long10k.statusCode()).isEqualTo(414);
        assertThat(Duration.ofNanos(System.nanoTime() - started)).isLessThan(Duration.ofSeconds(10));
    }

    private static String answer(RequestSpecification request, String path) {
        Response response = request.urlEncodingEnabled(false).get("/wp-json/wp/v2/themes/" + path);
        String code = response.statusCode() >= 400
                ? "/" + json(response.asString()).path("code").asText()
                : "";
        return response.statusCode() + code;
    }

    @Test
    void permissionsAsWordPress() {
        String host = site("qwa-classic");
        Map<String, String> requests = new LinkedHashMap<>();
        requests.put("list", "/wp-json/wp/v2/themes");
        requests.put("list active", "/wp-json/wp/v2/themes?status[]=active");
        requests.put("list inactive", "/wp-json/wp/v2/themes?status[]=inactive");
        requests.put("list \"active\" (string)", "/wp-json/wp/v2/themes?status=active");
        requests.put("list active,inactive", "/wp-json/wp/v2/themes?status[]=active&status[]=inactive");
        requests.put("list bogus", "/wp-json/wp/v2/themes?status[]=bogus");
        requests.put("item active", "/wp-json/wp/v2/themes/qwa-classic");
        requests.put("item inactive", "/wp-json/wp/v2/themes/qwa-block");
        requests.put("item missing", "/wp-json/wp/v2/themes/qwa-gone");
        Map<String, Long> users = new LinkedHashMap<>();
        users.put("anon", 0L);
        users.put("subscriber", erin);
        users.put("contributor", dave);
        users.put("author", carol);
        users.put("editor", bob);
        users.put("admin", alice);
        Map<String, String> answers = new LinkedHashMap<>();
        requests.forEach((name, path) -> {
            List<String> row = new ArrayList<>();
            users.forEach((user, id) -> {
                Response response = as(host, id).get(path);
                String cell = user + "=" + response.statusCode();
                if (response.statusCode() >= 400) {
                    cell += "/" + json(response.asString()).path("code").asText();
                } else if (json(response.asString()).isArray()) {
                    cell += "/n" + json(response.asString()).size();
                }
                row.add(cell);
            });
            answers.put(name, String.join(" ", row));
        });
        // WordPress's table; the administrator's counts are this installation's (eight themes, seven inactive)
        Map<String, String> expected = new LinkedHashMap<>();
        expected.put(
                "list",
                "anon=401/rest_cannot_view_themes subscriber=403/rest_cannot_view_themes"
                        + " contributor=403/rest_cannot_view_themes author=403/rest_cannot_view_themes"
                        + " editor=403/rest_cannot_view_themes admin=200/n10");
        expected.put(
                "list active",
                "anon=401/rest_cannot_view_active_theme subscriber=403/rest_cannot_view_active_theme"
                        + " contributor=200/n1 author=200/n1 editor=200/n1 admin=200/n1");
        expected.put(
                "list inactive",
                "anon=401/rest_cannot_view_themes subscriber=403/rest_cannot_view_themes"
                        + " contributor=403/rest_cannot_view_themes author=403/rest_cannot_view_themes"
                        + " editor=403/rest_cannot_view_themes admin=200/n9");
        expected.put(
                "list \"active\" (string)",
                "anon=401/rest_cannot_view_active_theme subscriber=403/rest_cannot_view_active_theme"
                        + " contributor=200/n1 author=200/n1 editor=200/n1 admin=200/n1");
        expected.put(
                "list active,inactive",
                "anon=401/rest_cannot_view_themes subscriber=403/rest_cannot_view_themes"
                        + " contributor=403/rest_cannot_view_themes author=403/rest_cannot_view_themes"
                        + " editor=403/rest_cannot_view_themes admin=200/n10");
        expected.put(
                "list bogus",
                "anon=400/rest_invalid_param subscriber=400/rest_invalid_param contributor=400/rest_invalid_param"
                        + " author=400/rest_invalid_param editor=400/rest_invalid_param admin=400/rest_invalid_param");
        expected.put(
                "item active",
                "anon=401/rest_cannot_view_active_theme subscriber=403/rest_cannot_view_active_theme"
                        + " contributor=200 author=200 editor=200 admin=200");
        expected.put(
                "item inactive",
                "anon=401/rest_cannot_view_themes subscriber=403/rest_cannot_view_themes"
                        + " contributor=403/rest_cannot_view_themes author=403/rest_cannot_view_themes"
                        + " editor=403/rest_cannot_view_themes admin=200");
        expected.put(
                "item missing",
                "anon=401/rest_cannot_view_themes subscriber=403/rest_cannot_view_themes"
                        + " contributor=403/rest_cannot_view_themes author=403/rest_cannot_view_themes"
                        + " editor=403/rest_cannot_view_themes admin=404/rest_theme_not_found");
        assertThat(answers).isEqualTo(expected);
    }

    @Test
    void fieldsSelection() {
        String host = site("qwa-classic");
        as(host, alice)
                .get("/wp-json/wp/v2/themes/qwa-classic?_fields=stylesheet,theme_supports.formats")
                .then()
                .statusCode(200)
                .body(equalTo("{\"stylesheet\":\"qwa-classic\",\"theme_supports\":{\"formats\":[\"standard\"]}}"));
        as(host, alice)
                .get("/wp-json/wp/v2/themes?status=active&_fields=theme_supports.formats,stylesheet")
                .then()
                .statusCode(200)
                .header("X-WP-Total", "1")
                .body(equalTo("[{\"stylesheet\":\"qwa-classic\",\"theme_supports\":{\"formats\":[\"standard\"]}}]"));
    }

    @Test
    void urisFollowTheRequestScheme() {
        String host = site("qwa-sup");
        Response secure =
                as(host, alice).header("X-Forwarded-Proto", "https").get("/wp-json/wp/v2/themes/qwa-sup?context=edit");
        secure.then().statusCode(200);
        ObjectNode record = withoutDefaults(json(secure.asString()));
        record.remove("_links");
        assertThat(php(record)).isEqualTo(php(SUP_HTTPS_RECORD, host));
        Response plain = as(host, alice).get("/wp-json/wp/v2/themes/qwa-sup?context=edit");
        record = withoutDefaults(json(plain.asString()));
        record.remove("_links");
        assertThat(php(record)).isEqualTo(php(SUP_HTTP_RECORD, host));
        // an inactive theme's screenshot and URIs follow the scheme too
        String classic = site("qwa-classic");
        JsonNode inactive = json(as(classic, alice)
                .header("X-Forwarded-Proto", "https")
                .get("/wp-json/wp/v2/themes/qwa-sup")
                .asString());
        assertThat(inactive.get("screenshot").asText())
                .isEqualTo("https://" + classic + "/wp-content/themes/qwa-sup/screenshot.png");
        assertThat(inactive.get("stylesheet_uri").asText())
                .isEqualTo("https://" + classic + "/wp-content/themes/qwa-sup");
    }

    @Test
    void userGlobalStylesOnlyWhenStored() {
        String host = site("qwa-classic");
        SiteId site = siteOf(host);
        long before = posts();
        // no global styles post: no link, and the read writes none (WordPress creates the post here)
        for (long user : List.of(alice, dave)) {
            assertThat(fieldNames(json(as(host, user)
                                    .get("/wp-json/wp/v2/themes/qwa-classic")
                                    .asString())
                            .get("_links")))
                    .containsExactly("self", "collection");
        }
        assertThat(posts()).isEqualTo(before);
        // a draft, a post of another theme's term and a term differing by case do not count
        stylesPost(site, "draft", "qwa-classic");
        stylesPost(site, "publish", "QWA-Classic");
        stylesPost(site, "publish", "qwa-block");
        assertThat(fieldNames(json(as(host, alice)
                                .get("/wp-json/wp/v2/themes/qwa-classic")
                                .asString())
                        .get("_links")))
                .containsExactly("self", "collection");
        // the published post of the theme's own term: linked by its id, then the curie
        PostId styles = stylesPost(site, "publish", "qwa-classic");
        long stored = posts();
        JsonNode links = json(as(host, dave)
                        .get("/wp-json/wp/v2/themes?status=active")
                        .asString())
                .at("/0/_links");
        assertThat(links.toString())
                .isEqualTo("{\"self\":[{\"href\":\"http://" + host + "/wp-json/wp/v2/themes/qwa-classic\","
                        + "\"targetHints\":{\"allow\":[\"GET\"]}}],\"collection\":[{\"href\":\"http://" + host
                        + "/wp-json/wp/v2/themes\"}],\"wp:user-global-styles\":[{\"href\":\"http://" + host
                        + "/wp-json/wp/v2/global-styles/" + styles.value() + "\"}],\"curies\":[{\"name\":\"wp\","
                        + "\"href\":\"https://api.w.org/{rel}\",\"templated\":true}]}");
        // an inactive theme with a stored post is linked too
        PostId blockStyles = stylesPost(site, "publish", "qwa-block");
        assertThat(json(as(host, alice).get("/wp-json/wp/v2/themes/qwa-block").asString())
                        .at("/_links/wp:user-global-styles/0/href")
                        .asText())
                .isEqualTo("http://" + host + "/wp-json/wp/v2/global-styles/" + blockStyles.value());
        assertThat(posts()).isEqualTo(stored + 1);
        // another site's post is not this site's
        String other = site("qwa-classic");
        assertThat(fieldNames(json(as(other, alice)
                                .get("/wp-json/wp/v2/themes/qwa-classic")
                                .asString())
                        .get("_links")))
                .containsExactly("self", "collection");
    }

    /** A {@code wp_global_styles} post of {@code status} whose {@code wp_theme} term is named {@code theme}. */
    private static PostId stylesPost(SiteId site, String status, String theme) {
        PostId post = TestData.post(
                data, site, "wp_global_styles", status, "wp-global-styles-" + System.nanoTime(), "Custom Styles");
        Jdbc.update(data, "update qw_post set published_at = created_at where id = ?", post.value());
        String slug = "t-" + System.nanoTime();
        Jdbc.update(
                data,
                "insert into qw_term (site_id, taxonomy, name, slug, parent_id, description) values (?, 'wp_theme', ?,"
                        + " ?, null, '')",
                site.value(),
                theme,
                slug);
        long term = TestData.termId(data, site, "wp_theme", slug);
        Jdbc.update(
                data,
                "insert into qw_term_assignment (site_id, post_id, term_id) values (?, ?, ?)",
                site.value(),
                post.value(),
                term);
        return post;
    }

    private static long posts() {
        return Jdbc.count(data, "select count(*) from qw_post");
    }

    @Test
    void indexLinksTheActiveTheme() {
        // the active theme's stylesheet as it is (slash and accent unencoded), for the callers who may view it
        for (String stylesheet : List.of("qwa-group/qwa-nested", "qwa-\u00e9", "qwa-classic")) {
            String host = site(stylesheet);
            for (long user : List.of(alice, bob, carol, dave)) {
                JsonNode index = json(as(host, user).get("/wp-json/").asString());
                assertThat(index.at("/_links/wp:active-theme").toString())
                        .as(stylesheet)
                        .isEqualTo("[{\"href\":\"http://" + host + "/wp-json/wp/v2/themes/" + stylesheet + "\"}]");
                assertThat(index.at("/_links/curies").toString())
                        .isEqualTo("[{\"name\":\"wp\",\"href\":\"https://api.w.org/{rel}\",\"templated\":true}]");
            }
            for (long user : List.of(erin, 0L)) {
                assertThat(json(as(host, user).get("/wp-json/").asString())
                                .at("/_links")
                                .has("wp:active-theme"))
                        .isFalse();
            }
            // the item's self link names it the same way, with the caller's target hints
            JsonNode self = json(as(host, dave)
                            .get("/wp-json/wp/v2/themes?status=active")
                            .asString())
                    .at("/0/_links/self/0");
            assertThat(self.toString())
                    .isEqualTo("{\"href\":\"http://" + host + "/wp-json/wp/v2/themes/" + stylesheet + "\","
                            + "\"targetHints\":{\"allow\":[\"GET\"]}}");
        }
    }

    @Test
    void eachSiteItsOwnActiveTheme() throws Exception {
        String block = site("qwa-block");
        String child = site("qwa-child2");
        // stored values naming no installed theme read as the default theme, qwa-classic
        String unknown = site("qwa-gone");
        String upper = site("QWA-Block");
        Map<String, String> active = new LinkedHashMap<>();
        active.put(block, "qwa-block");
        active.put(child, "qwa-child2");
        active.put(unknown, "qwa-classic");
        active.put(upper, "qwa-classic");
        List<java.util.concurrent.Callable<Object>> reads = new ArrayList<>();
        for (int round = 0; round < 4; round++) {
            active.forEach((host, stylesheet) -> reads.add(() -> {
                JsonNode listed = json(as(host, dave)
                        .get("/wp-json/wp/v2/themes?status=active&_fields=stylesheet,template_uri")
                        .asString());
                return host + " " + listed.toString();
            }));
        }
        List<String> expected = new ArrayList<>();
        for (int round = 0; round < 4; round++) {
            active.forEach((host, stylesheet) -> expected.add(host + " [{\"stylesheet\":\"" + stylesheet
                    + "\",\"template_uri\":\"http://" + host + "/wp-content/themes/"
                    + (stylesheet.equals("qwa-child2") ? "qwa-block" : stylesheet) + "\"}]"));
        }
        assertThat(Races.run(reads)).containsExactlyElementsOf(new ArrayList<Object>(expected));
        // the other site's active theme is inactive here: the contributor may not read it
        as(block, dave)
                .get("/wp-json/wp/v2/themes/qwa-child2")
                .then()
                .statusCode(403)
                .body("code", equalTo("rest_cannot_view_themes"));
        as(child, dave).get("/wp-json/wp/v2/themes/qwa-child2").then().statusCode(200);
        assertThat(json(as(block, alice).get("/wp-json/").asString())
                        .at("/_links/wp:active-theme/0/href")
                        .asText())
                .isEqualTo("http://" + block + "/wp-json/wp/v2/themes/qwa-block");
        assertThat(json(as(child, alice).get("/wp-json/").asString())
                        .at("/_links/wp:active-theme/0/href")
                        .asText())
                .isEqualTo("http://" + child + "/wp-json/wp/v2/themes/qwa-child2");
    }

    /** The record without the two lists every active theme has (checked once, in the classic case). */
    private static ObjectNode withoutDefaults(JsonNode record) {
        ObjectNode copy = ((ObjectNode) record).deepCopy();
        copy.remove(List.of("default_template_types", "default_template_part_areas"));
        return copy;
    }

    /** The JSON as WordPress writes it: PHP's encoder over the parsed value. */
    static String php(JsonNode value) {
        return new String(RestJson.encode(value, false), StandardCharsets.UTF_8);
    }

    /** WordPress's recorded JSON, its host replaced with this site's, as WordPress writes it. */
    static String php(String recorded, String host) {
        return php(json(recorded.replace("HOST", host)));
    }

    static List<String> fieldNames(JsonNode node) {
        List<String> names = new ArrayList<>();
        node.fieldNames().forEachRemaining(names::add);
        return names;
    }

    static JsonNode json(String text) {
        try {
            return RestJson.READER.readTree(text);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    // WordPress's records (recorded with the same themes; WordPress's host and REST prefix are HOST and /wp-json/,
    // its user global styles link and the curie that comes only with it removed: that post is never written on a read)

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

    static final String SUP_SUPPORTS = "{\"align-wide\":true,\"automatic-feed-links\":false,\"block-templates\":false,"
            + "\"block-template-parts\":false,\"custom-background\":{\"default-image\":\"\","
            + "\"default-preset\":\"default\",\"default-position-x\":\"left\",\"default-position-y\":\"top\","
            + "\"default-size\":\"auto\",\"default-repeat\":\"repeat\",\"default-attachment\":\"scroll\","
            + "\"default-color\":\"ffffff\"},\"custom-header\":{\"default-image\":\"\",\"random-default\":false,"
            + "\"width\":1200,\"height\":300,\"flex-height\":false,\"flex-width\":false,\"default-text-color\":\"\","
            + "\"header-text\":true,\"uploads\":true,\"video\":false},\"custom-logo\":{\"width\":0,\"height\":100,"
            + "\"flex-width\":false,\"flex-height\":false,\"header-text\":[\"site-title\",\"bad class!\"],"
            + "\"unlink-homepage-logo\":true},\"customize-selective-refresh-widgets\":false,"
            + "\"dark-editor-style\":false,\"disable-custom-colors\":true,\"disable-custom-font-sizes\":false,"
            + "\"disable-custom-gradients\":false,\"disable-layout-styles\":false,"
            + "\"editor-color-palette\":[{\"name\":\"Red\",\"slug\":\"red\",\"color\":\"#f00\"}],"
            + "\"editor-font-sizes\":[{\"name\":\"Big\",\"slug\":\"big\",\"size\":40}],"
            + "\"editor-gradient-presets\":false,\"editor-spacing-sizes\":false,\"editor-styles\":false,"
            + "\"html5\":[\"search-form\",\"gallery\",\"gallery\",\"caption\"],\"formats\":[\"standard\",\"aside\","
            + "\"video\"],\"post-thumbnails\":[\"post\",\"page\"],\"responsive-embeds\":true,\"title-tag\":true,"
            + "\"wp-block-styles\":false}";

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

    static final String CHILD2_CONTRIBUTOR =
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
                    + "\"wp:export-theme\":[{\"targetHints\":{\"allow\":[]},"
                    + "\"href\":\"http://HOST/wp-json/wp-block-editor/v1/export\"}],\"curies\":[{\"name\":\"wp\","
                    + "\"href\":\"https://api.w.org/{rel}\",\"templated\":true}]}}";

    static final String BLOCK_ADMIN =
            "{\"stylesheet\":\"qwa-block\",\"template\":\"qwa-block\",\"requires_php\":\"\",\"requires_wp\":\"\","
                    + "\"textdomain\":\"qwa-block\",\"version\":\"0.7\",\"screenshot\":\"\",\"author\":{\"raw\":\"\","
                    + "\"rendered\":\"Anonymous\"},\"author_uri\":{\"raw\":\"\",\"rendered\":\"\"},"
                    + "\"description\":{\"raw\":\"\",\"rendered\":\"\"},\"name\":{\"raw\":\"QWA Block\","
                    + "\"rendered\":\"QWA Block\"},\"tags\":{\"raw\":[\"full-site-editing\"],"
                    + "\"rendered\":\"full-site-editing\"},\"theme_uri\":{\"raw\":\"\",\"rendered\":\"\"},"
                    + "\"status\":\"active\",\"theme_supports\":{\"align-wide\":false,\"automatic-feed-links\":true,"
                    + "\"block-templates\":true,\"block-template-parts\":false,\"custom-background\":false,"
                    + "\"custom-header\":false,\"custom-logo\":false,\"customize-selective-refresh-widgets\":false,"
                    + "\"dark-editor-style\":false,\"disable-custom-colors\":false,\"disable-custom-font-sizes\":false,"
                    + "\"disable-custom-gradients\":false,\"disable-layout-styles\":false,\"editor-color-palette\":false,"
                    + "\"editor-font-sizes\":false,\"editor-gradient-presets\":false,\"editor-spacing-sizes\":false,"
                    + "\"editor-styles\":true,\"html5\":[\"comment-form\",\"comment-list\",\"search-form\",\"gallery\","
                    + "\"caption\",\"style\",\"script\"],\"formats\":[\"standard\"],\"post-thumbnails\":true,"
                    + "\"responsive-embeds\":true,\"title-tag\":false,\"wp-block-styles\":false},\"is_block_theme\":true,"
                    + "\"stylesheet_uri\":\"http://HOST/wp-content/themes/qwa-block\","
                    + "\"template_uri\":\"http://HOST/wp-content/themes/qwa-block\","
                    + "\"_links\":{\"self\":[{\"href\":\"http://HOST/wp-json/wp/v2/themes/qwa-block\","
                    + "\"targetHints\":{\"allow\":[\"GET\"]}}],"
                    + "\"collection\":[{\"href\":\"http://HOST/wp-json/wp/v2/themes\"}],"
                    + "\"wp:export-theme\":[{\"targetHints\":{\"allow\":[\"GET\"]},"
                    + "\"href\":\"http://HOST/wp-json/wp-block-editor/v1/export\"}],\"curies\":[{\"name\":\"wp\","
                    + "\"href\":\"https://api.w.org/{rel}\",\"templated\":true}]}}";

    static final String BLOCK_CONTRIBUTOR =
            "{\"stylesheet\":\"qwa-block\",\"template\":\"qwa-block\",\"requires_php\":\"\",\"requires_wp\":\"\","
                    + "\"textdomain\":\"qwa-block\",\"version\":\"0.7\",\"screenshot\":\"\",\"author\":{\"raw\":\"\","
                    + "\"rendered\":\"Anonymous\"},\"author_uri\":{\"raw\":\"\",\"rendered\":\"\"},"
                    + "\"description\":{\"raw\":\"\",\"rendered\":\"\"},\"name\":{\"raw\":\"QWA Block\","
                    + "\"rendered\":\"QWA Block\"},\"tags\":{\"raw\":[\"full-site-editing\"],"
                    + "\"rendered\":\"full-site-editing\"},\"theme_uri\":{\"raw\":\"\",\"rendered\":\"\"},"
                    + "\"status\":\"active\",\"theme_supports\":{\"align-wide\":false,\"automatic-feed-links\":true,"
                    + "\"block-templates\":true,\"block-template-parts\":false,\"custom-background\":false,"
                    + "\"custom-header\":false,\"custom-logo\":false,\"customize-selective-refresh-widgets\":false,"
                    + "\"dark-editor-style\":false,\"disable-custom-colors\":false,\"disable-custom-font-sizes\":false,"
                    + "\"disable-custom-gradients\":false,\"disable-layout-styles\":false,\"editor-color-palette\":false,"
                    + "\"editor-font-sizes\":false,\"editor-gradient-presets\":false,\"editor-spacing-sizes\":false,"
                    + "\"editor-styles\":true,\"html5\":[\"comment-form\",\"comment-list\",\"search-form\",\"gallery\","
                    + "\"caption\",\"style\",\"script\"],\"formats\":[\"standard\"],\"post-thumbnails\":true,"
                    + "\"responsive-embeds\":true,\"title-tag\":false,\"wp-block-styles\":false},\"is_block_theme\":true,"
                    + "\"stylesheet_uri\":\"http://HOST/wp-content/themes/qwa-block\","
                    + "\"template_uri\":\"http://HOST/wp-content/themes/qwa-block\","
                    + "\"_links\":{\"self\":[{\"href\":\"http://HOST/wp-json/wp/v2/themes/qwa-block\","
                    + "\"targetHints\":{\"allow\":[\"GET\"]}}],"
                    + "\"collection\":[{\"href\":\"http://HOST/wp-json/wp/v2/themes\"}],"
                    + "\"wp:export-theme\":[{\"targetHints\":{\"allow\":[]},"
                    + "\"href\":\"http://HOST/wp-json/wp-block-editor/v1/export\"}],\"curies\":[{\"name\":\"wp\","
                    + "\"href\":\"https://api.w.org/{rel}\",\"templated\":true}]}}";

    static final String HEADERS_ITEM =
            "{\"stylesheet\":\"qwa-headers\",\"template\":\"qwa-headers\",\"requires_php\":\"7.4\","
                    + "\"requires_wp\":\"6.5\",\"textdomain\":\"qwa-headers\",\"version\":\"1.0 beta\",\"screenshot\":\"\","
                    + "\"author\":{\"raw\":\"Jo <a href=\\\"https://example.com\\\">Doe</a> bold\","
                    + "\"rendered\":\"<a href=\\\"https://example.com/a%20b?x=y\\\">Jo <a href=\\\"https://example.com\\\">Doe</a> bold</a>\"},"
                    + "\"author_uri\":{\"raw\":\"https://example.com/a%20b?x=y\","
                    + "\"rendered\":\"https://example.com/a%20b?x=y\"},"
                    + "\"description\":{\"raw\":\"It's \\\"quoted\\\" -- with <strong>strong</strong>  and <a href=\\\"https://e.x\\\">a link</a>\","
                    + "\"rendered\":\"It&#8217;s &#8220;quoted&#8221; &#8212; with <strong>strong</strong>  and <a href=\\\"https://e.x\\\">a link</a>\"},"
                    + "\"name\":{\"raw\":\"QWA <em>Headers</em> alert(1) link\","
                    + "\"rendered\":\"QWA <em>Headers</em> alert(1) link\"},\"tags\":{\"raw\":{\"0\":\"blog\","
                    + "\"2\":\"one-column\",\"3\":\"wide-blocks\",\"4\":\"blog\",\"5\":\"custom-colors\"},"
                    + "\"rendered\":\"blog, one-column, wide-blocks, blog, custom-colors\"},\"theme_uri\":{\"raw\":\"\","
                    + "\"rendered\":\"\"},\"status\":\"inactive\",\"is_block_theme\":false,"
                    + "\"stylesheet_uri\":\"http://HOST/wp-content/themes/qwa-headers\","
                    + "\"template_uri\":\"http://HOST/wp-content/themes/qwa-headers\","
                    + "\"_links\":{\"self\":[{\"href\":\"http://HOST/wp-json/wp/v2/themes/qwa-headers\","
                    + "\"targetHints\":{\"allow\":[\"GET\"]}}],"
                    + "\"collection\":[{\"href\":\"http://HOST/wp-json/wp/v2/themes\"}]}}";

    static final String NONAME_ITEM =
            "{\"stylesheet\":\"qwa-noname\",\"template\":\"qwa-noname\",\"requires_php\":\"\",\"requires_wp\":\"\","
                    + "\"textdomain\":\"\",\"version\":\"1\",\"screenshot\":\"\",\"author\":{\"raw\":\"Nobody\","
                    + "\"rendered\":\"Nobody\"},\"author_uri\":{\"raw\":\"\",\"rendered\":\"\"},"
                    + "\"description\":{\"raw\":\"\",\"rendered\":\"\"},\"name\":{\"raw\":\"\",\"rendered\":\"qwa-noname\"},"
                    + "\"tags\":{\"raw\":[],\"rendered\":\"\"},\"theme_uri\":{\"raw\":\"\",\"rendered\":\"\"},"
                    + "\"status\":\"inactive\",\"is_block_theme\":false,"
                    + "\"stylesheet_uri\":\"http://HOST/wp-content/themes/qwa-noname\","
                    + "\"template_uri\":\"http://HOST/wp-content/themes/qwa-noname\","
                    + "\"_links\":{\"self\":[{\"href\":\"http://HOST/wp-json/wp/v2/themes/qwa-noname\","
                    + "\"targetHints\":{\"allow\":[\"GET\"]}}],"
                    + "\"collection\":[{\"href\":\"http://HOST/wp-json/wp/v2/themes\"}]}}";

    static final String SUP_INACTIVE =
            "{\"stylesheet\":\"qwa-sup\",\"template\":\"qwa-sup\",\"requires_php\":\"\",\"requires_wp\":\"\","
                    + "\"textdomain\":\"\",\"version\":\"1.2\","
                    + "\"screenshot\":\"http://HOST/wp-content/themes/qwa-sup/screenshot.png\",\"author\":{\"raw\":\"\","
                    + "\"rendered\":\"Anonymous\"},\"author_uri\":{\"raw\":\"\",\"rendered\":\"\"},"
                    + "\"description\":{\"raw\":\"\",\"rendered\":\"\"},\"name\":{\"raw\":\"QWA Supports\","
                    + "\"rendered\":\"QWA Supports\"},\"tags\":{\"raw\":[],\"rendered\":\"\"},\"theme_uri\":{\"raw\":\"\","
                    + "\"rendered\":\"\"},\"status\":\"inactive\",\"is_block_theme\":false,"
                    + "\"stylesheet_uri\":\"http://HOST/wp-content/themes/qwa-sup\","
                    + "\"template_uri\":\"http://HOST/wp-content/themes/qwa-sup\","
                    + "\"_links\":{\"self\":[{\"href\":\"http://HOST/wp-json/wp/v2/themes/qwa-sup\","
                    + "\"targetHints\":{\"allow\":[\"GET\"]}}],"
                    + "\"collection\":[{\"href\":\"http://HOST/wp-json/wp/v2/themes\"}]}}";

    static final String NESTED_INACTIVE =
            "{\"stylesheet\":\"qwa-group/qwa-nested\",\"template\":\"qwa-group/qwa-nested\",\"requires_php\":\"\","
                    + "\"requires_wp\":\"\",\"textdomain\":\"\",\"version\":\"1.1\",\"screenshot\":\"\","
                    + "\"author\":{\"raw\":\"\",\"rendered\":\"Anonymous\"},\"author_uri\":{\"raw\":\"\",\"rendered\":\"\"},"
                    + "\"description\":{\"raw\":\"\",\"rendered\":\"\"},\"name\":{\"raw\":\"QWA Nested\","
                    + "\"rendered\":\"QWA Nested\"},\"tags\":{\"raw\":[],\"rendered\":\"\"},\"theme_uri\":{\"raw\":\"\","
                    + "\"rendered\":\"\"},\"status\":\"inactive\",\"is_block_theme\":false,"
                    + "\"stylesheet_uri\":\"http://HOST/wp-content/themes/qwa-group/qwa-nested\","
                    + "\"template_uri\":\"http://HOST/wp-content/themes/qwa-group/qwa-nested\","
                    + "\"_links\":{\"self\":[{\"href\":\"http://HOST/wp-json/wp/v2/themes/qwa-group/qwa-nested\","
                    + "\"targetHints\":{\"allow\":[\"GET\"]}}],"
                    + "\"collection\":[{\"href\":\"http://HOST/wp-json/wp/v2/themes\"}]}}";

    static final String ACCENT_INACTIVE =
            "{\"stylesheet\":\"qwa-\u00e9\",\"template\":\"qwa-\u00e9\",\"requires_php\":\"\",\"requires_wp\":\"\","
                    + "\"textdomain\":\"\",\"version\":\"\",\"screenshot\":\"\",\"author\":{\"raw\":\"\","
                    + "\"rendered\":\"Anonymous\"},\"author_uri\":{\"raw\":\"\",\"rendered\":\"\"},"
                    + "\"description\":{\"raw\":\"\",\"rendered\":\"\"},\"name\":{\"raw\":\"QWA Accent\","
                    + "\"rendered\":\"QWA Accent\"},\"tags\":{\"raw\":[],\"rendered\":\"\"},\"theme_uri\":{\"raw\":\"\","
                    + "\"rendered\":\"\"},\"status\":\"inactive\",\"is_block_theme\":false,"
                    + "\"stylesheet_uri\":\"http://HOST/wp-content/themes/qwa-%C3%A9\","
                    + "\"template_uri\":\"http://HOST/wp-content/themes/qwa-%C3%A9\","
                    + "\"_links\":{\"self\":[{\"href\":\"http://HOST/wp-json/wp/v2/themes/qwa-\u00e9\","
                    + "\"targetHints\":{\"allow\":[\"GET\"]}}],"
                    + "\"collection\":[{\"href\":\"http://HOST/wp-json/wp/v2/themes\"}]}}";

    static final String BLOCK_INACTIVE =
            "{\"stylesheet\":\"qwa-block\",\"template\":\"qwa-block\",\"requires_php\":\"\",\"requires_wp\":\"\","
                    + "\"textdomain\":\"qwa-block\",\"version\":\"0.7\",\"screenshot\":\"\",\"author\":{\"raw\":\"\","
                    + "\"rendered\":\"Anonymous\"},\"author_uri\":{\"raw\":\"\",\"rendered\":\"\"},"
                    + "\"description\":{\"raw\":\"\",\"rendered\":\"\"},\"name\":{\"raw\":\"QWA Block\","
                    + "\"rendered\":\"QWA Block\"},\"tags\":{\"raw\":[\"full-site-editing\"],"
                    + "\"rendered\":\"full-site-editing\"},\"theme_uri\":{\"raw\":\"\",\"rendered\":\"\"},"
                    + "\"status\":\"inactive\",\"is_block_theme\":true,"
                    + "\"stylesheet_uri\":\"http://HOST/wp-content/themes/qwa-block\","
                    + "\"template_uri\":\"http://HOST/wp-content/themes/qwa-block\","
                    + "\"_links\":{\"self\":[{\"href\":\"http://HOST/wp-json/wp/v2/themes/qwa-block\","
                    + "\"targetHints\":{\"allow\":[\"GET\"]}}],"
                    + "\"collection\":[{\"href\":\"http://HOST/wp-json/wp/v2/themes\"}]}}";

    static final String CHILD2_INACTIVE =
            "{\"stylesheet\":\"qwa-child2\",\"template\":\"qwa-block\",\"requires_php\":\"\",\"requires_wp\":\"\","
                    + "\"textdomain\":\"qwa-child2\",\"version\":\"5.0\",\"screenshot\":\"\",\"author\":{\"raw\":\"\","
                    + "\"rendered\":\"Anonymous\"},\"author_uri\":{\"raw\":\"\",\"rendered\":\"\"},"
                    + "\"description\":{\"raw\":\"\",\"rendered\":\"\"},\"name\":{\"raw\":\"QWA Child Two\","
                    + "\"rendered\":\"QWA Child Two\"},\"tags\":{\"raw\":[],\"rendered\":\"\"},\"theme_uri\":{\"raw\":\"\","
                    + "\"rendered\":\"\"},\"status\":\"inactive\",\"is_block_theme\":true,"
                    + "\"stylesheet_uri\":\"http://HOST/wp-content/themes/qwa-child2\","
                    + "\"template_uri\":\"http://HOST/wp-content/themes/qwa-block\","
                    + "\"_links\":{\"self\":[{\"href\":\"http://HOST/wp-json/wp/v2/themes/qwa-child2\","
                    + "\"targetHints\":{\"allow\":[\"GET\"]}}],"
                    + "\"collection\":[{\"href\":\"http://HOST/wp-json/wp/v2/themes\"}]}}";

    static final String SUP_HTTPS_RECORD =
            "{\"stylesheet\":\"qwa-sup\",\"template\":\"qwa-sup\",\"requires_php\":\"\",\"requires_wp\":\"\","
                    + "\"textdomain\":\"\",\"version\":\"1.2\","
                    + "\"screenshot\":\"https://HOST/wp-content/themes/qwa-sup/screenshot.png\",\"author\":{\"raw\":\"\","
                    + "\"rendered\":\"Anonymous\"},\"author_uri\":{\"raw\":\"\",\"rendered\":\"\"},"
                    + "\"description\":{\"raw\":\"\",\"rendered\":\"\"},\"name\":{\"raw\":\"QWA Supports\","
                    + "\"rendered\":\"QWA Supports\"},\"tags\":{\"raw\":[],\"rendered\":\"\"},\"theme_uri\":{\"raw\":\"\","
                    + "\"rendered\":\"\"},\"status\":\"active\",\"theme_supports\":{\"align-wide\":true,"
                    + "\"automatic-feed-links\":false,\"block-templates\":false,\"block-template-parts\":false,"
                    + "\"custom-background\":{\"default-image\":\"\",\"default-preset\":\"default\","
                    + "\"default-position-x\":\"left\",\"default-position-y\":\"top\",\"default-size\":\"auto\","
                    + "\"default-repeat\":\"repeat\",\"default-attachment\":\"scroll\",\"default-color\":\"ffffff\"},"
                    + "\"custom-header\":{\"default-image\":\"\",\"random-default\":false,\"width\":1200,\"height\":300,"
                    + "\"flex-height\":false,\"flex-width\":false,\"default-text-color\":\"\",\"header-text\":true,"
                    + "\"uploads\":true,\"video\":false},\"custom-logo\":{\"width\":0,\"height\":100,\"flex-width\":false,"
                    + "\"flex-height\":false,\"header-text\":[\"site-title\",\"bad class!\"],\"unlink-homepage-logo\":true},"
                    + "\"customize-selective-refresh-widgets\":false,\"dark-editor-style\":false,"
                    + "\"disable-custom-colors\":true,\"disable-custom-font-sizes\":false,\"disable-custom-gradients\":false,"
                    + "\"disable-layout-styles\":false,\"editor-color-palette\":[{\"name\":\"Red\",\"slug\":\"red\","
                    + "\"color\":\"#f00\"}],\"editor-font-sizes\":[{\"name\":\"Big\",\"slug\":\"big\",\"size\":40}],"
                    + "\"editor-gradient-presets\":false,\"editor-spacing-sizes\":false,\"editor-styles\":false,"
                    + "\"html5\":[\"search-form\",\"gallery\",\"gallery\",\"caption\"],\"formats\":[\"standard\",\"aside\","
                    + "\"video\"],\"post-thumbnails\":[\"post\",\"page\"],\"responsive-embeds\":true,\"title-tag\":true,"
                    + "\"wp-block-styles\":false},\"is_block_theme\":false,"
                    + "\"stylesheet_uri\":\"https://HOST/wp-content/themes/qwa-sup\","
                    + "\"template_uri\":\"https://HOST/wp-content/themes/qwa-sup\"}";

    static final String SUP_HTTP_RECORD =
            "{\"stylesheet\":\"qwa-sup\",\"template\":\"qwa-sup\",\"requires_php\":\"\",\"requires_wp\":\"\","
                    + "\"textdomain\":\"\",\"version\":\"1.2\","
                    + "\"screenshot\":\"http://HOST/wp-content/themes/qwa-sup/screenshot.png\",\"author\":{\"raw\":\"\","
                    + "\"rendered\":\"Anonymous\"},\"author_uri\":{\"raw\":\"\",\"rendered\":\"\"},"
                    + "\"description\":{\"raw\":\"\",\"rendered\":\"\"},\"name\":{\"raw\":\"QWA Supports\","
                    + "\"rendered\":\"QWA Supports\"},\"tags\":{\"raw\":[],\"rendered\":\"\"},\"theme_uri\":{\"raw\":\"\","
                    + "\"rendered\":\"\"},\"status\":\"active\",\"theme_supports\":{\"align-wide\":true,"
                    + "\"automatic-feed-links\":false,\"block-templates\":false,\"block-template-parts\":false,"
                    + "\"custom-background\":{\"default-image\":\"\",\"default-preset\":\"default\","
                    + "\"default-position-x\":\"left\",\"default-position-y\":\"top\",\"default-size\":\"auto\","
                    + "\"default-repeat\":\"repeat\",\"default-attachment\":\"scroll\",\"default-color\":\"ffffff\"},"
                    + "\"custom-header\":{\"default-image\":\"\",\"random-default\":false,\"width\":1200,\"height\":300,"
                    + "\"flex-height\":false,\"flex-width\":false,\"default-text-color\":\"\",\"header-text\":true,"
                    + "\"uploads\":true,\"video\":false},\"custom-logo\":{\"width\":0,\"height\":100,\"flex-width\":false,"
                    + "\"flex-height\":false,\"header-text\":[\"site-title\",\"bad class!\"],\"unlink-homepage-logo\":true},"
                    + "\"customize-selective-refresh-widgets\":false,\"dark-editor-style\":false,"
                    + "\"disable-custom-colors\":true,\"disable-custom-font-sizes\":false,\"disable-custom-gradients\":false,"
                    + "\"disable-layout-styles\":false,\"editor-color-palette\":[{\"name\":\"Red\",\"slug\":\"red\","
                    + "\"color\":\"#f00\"}],\"editor-font-sizes\":[{\"name\":\"Big\",\"slug\":\"big\",\"size\":40}],"
                    + "\"editor-gradient-presets\":false,\"editor-spacing-sizes\":false,\"editor-styles\":false,"
                    + "\"html5\":[\"search-form\",\"gallery\",\"gallery\",\"caption\"],\"formats\":[\"standard\",\"aside\","
                    + "\"video\"],\"post-thumbnails\":[\"post\",\"page\"],\"responsive-embeds\":true,\"title-tag\":true,"
                    + "\"wp-block-styles\":false},\"is_block_theme\":false,"
                    + "\"stylesheet_uri\":\"http://HOST/wp-content/themes/qwa-sup\","
                    + "\"template_uri\":\"http://HOST/wp-content/themes/qwa-sup\"}";
}
