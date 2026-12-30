package org.quarkword.testing.wprestparity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.node.TextNode;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.quarkword.testing.wporacle.OracleJson;
import org.quarkword.testing.wpscenario.ScenarioDatabase;
import org.quarkword.testing.wpscenario.WordPressTree;

@EnabledIfSystemProperty(named = "wp.version", matches = ".+")
class WordPressRestSiteDbTest {
    static ScenarioDatabase database;
    static WordPressRestSite site;
    static RestClient client;
    static Path tree;

    /** QuarkWord's own block theme and its child, the theme module's test themes. */
    static final Path THEMES =
            Path.of("..", "..", "extensions", "theme-qute", "deployment", "src", "test", "resources", "jar-themes");

    static final Map<String, Path> OWN_THEMES =
            Map.of("qwrest", THEMES.resolve("qwrest"), "qwrestkid", THEMES.resolve("qwrestkid"));

    @BeforeAll
    static void start() throws Exception {
        assumeTrue(ScenarioDatabase.runtimeAvailable(), "ASSUMPTION: no container runtime");
        database = ScenarioDatabase.start();
        tree = WordPressTree.ensure(System.getProperty("wp.version"));
        site = WordPressRestSite.start(tree, database, System.getProperty("wp.php", "php"))
                .withThemes(OWN_THEMES);
        client = new RestClient(site.root(), RestClient.applicationPasswords(site));
    }

    @AfterAll
    static void stop() {
        try {
            if (site != null) {
                site.close();
                // The harness's files leave the shared tree with the last site of the JVM.
                assertThat(themeDirectory()).doesNotExist();
                assertThat(muPlugin()).doesNotExist();
                for (String theme : OWN_THEMES.keySet()) {
                    assertThat(themes().resolve(theme)).doesNotExist();
                }
            }
        } finally {
            if (database != null) {
                database.close();
            }
        }
    }

    static Path themes() {
        return tree.toAbsolutePath().normalize().resolve("wp-content/themes");
    }

    static Path themeDirectory() {
        return themes().resolve(WordPressRestSite.THEME);
    }

    static Path muPlugin() {
        return tree.toAbsolutePath()
                .normalize()
                .resolve("wp-content/mu-plugins")
                .resolve(WordPressRestSite.MU_PLUGIN);
    }

    @Test
    void theHarnessThemeAndMuPluginAreInTheTreeWhileTheSiteServes() {
        for (String file : WordPressRestSite.THEME_FILES) {
            assertThat(themeDirectory().resolve(file)).isRegularFile();
        }
        assertThat(muPlugin()).isRegularFile();
    }

    @Test
    void servesTheIndexWithPrettyHrefsOnTheNetworkDomain() throws Exception {
        Exchange index = client.send(RestCall.get("anonymous", "/wp-json/"));
        assertThat(index.status()).isEqualTo(200);
        assertThat(index.headerLines("Link")).contains("<http://localhost/wp-json/>; rel=\"https://api.w.org/\"");
        assertThat(index.json().get("namespaces")).contains(TextNode.valueOf("wp/v2"));
    }

    @Test
    void everyUserAuthenticatesWithItsApplicationPasswordAndHasItsRole() throws Exception {
        Map<String, String> roles = Map.of(
                "alice", "administrator",
                "bob", "editor",
                "carol", "author",
                "dave", "contributor",
                "erin", "subscriber");
        for (String user : WordPressRestSite.USERS) {
            JsonNode me = client.send(RestCall.get(user, "/wp-json/wp/v2/users/me?context=edit"))
                    .json();
            assertThat(me.path("username").isTextual()).as("username of %s", me).isTrue();
            assertThat(me.path("username").textValue()).isEqualTo(user);
            assertThat(me.get("email").asText()).isEqualTo(user + "@quarkword.test");
            assertThat(me.get("roles")).containsExactly(TextNode.valueOf(roles.get(user)));
        }
    }

    @Test
    void theQueryFormReachesTheSameServer() throws Exception {
        Exchange namespace = client.send(RestCall.get("anonymous", "/?rest_route=/wp/v2"));
        assertThat(namespace.status()).isEqualTo(200);
        assertThat(namespace.json().get("namespace").asText()).isEqualTo("wp/v2");
    }

    @Test
    void theInstallersAdminUserIsGoneSoBothSidesHaveFiveUsers() throws Exception {
        JsonNode users = client.send(RestCall.get("alice", "/wp-json/wp/v2/users?context=edit&per_page=100"))
                .json();
        assertThat(users)
                .allSatisfy(u -> assertThat(u.path("username").isTextual())
                        .as("username of %s", u)
                        .isTrue());
        assertThat(users)
                .extracting(u -> u.path("username").textValue())
                .containsExactlyInAnyOrderElementsOf(WordPressRestSite.USERS);
    }

    @Test
    void ownThemesAreCopiedByteForByteBesideTheHarnessTheme() throws Exception {
        for (Map.Entry<String, Path> theme : OWN_THEMES.entrySet()) {
            List<Path> files;
            try (Stream<Path> walk = Files.walk(theme.getValue())) {
                files = walk.filter(Files::isRegularFile).toList();
            }
            assertThat(files).isNotEmpty();
            for (Path file : files) {
                Path copy = themes().resolve(theme.getKey())
                        .resolve(theme.getValue().relativize(file).toString());
                assertThat(copy).as("copy of %s", file).hasSameBinaryContentAs(file);
            }
        }
        // a name that is not one plain folder name, or a folder the harness did not copy, is refused
        assertThatThrownBy(() -> site.withThemes(Map.of("../x", OWN_THEMES.get("qwrest"))))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> site.withThemes(Map.of(WordPressRestSite.THEME, OWN_THEMES.get("qwrest"))))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void theThemeSwitchChoosesTheSitesThemeAndItsParent() throws Exception {
        String path = newSite("theme-switch");
        option(path, "qw_parity_theme", "qwrestkid");
        JsonNode active = client.send(RestCall.get("alice", path + "wp-json/wp/v2/themes?status=active"))
                .json();
        assertThat(active).hasSize(1);
        assertThat(active.get(0).path("stylesheet").asText()).isEqualTo("qwrestkid");
        assertThat(active.get(0).path("template").asText()).isEqualTo("qwrest");
        assertThat(active.get(0).path("is_block_theme").asBoolean()).isTrue();
        // the parent's templates are the site's
        Exchange single = client.send(RestCall.get("alice", path + "wp-json/wp/v2/templates/qwrestkid//page"));
        assertThat(single.status()).isEqualTo(200);
        assertThat(single.json().path("theme").asText()).isEqualTo("qwrestkid");
        // the main site keeps its own theme
        JsonNode main = client.send(RestCall.get("alice", "/wp-json/wp/v2/themes?status=active"))
                .json();
        assertThat(main.get(0).path("stylesheet").asText()).isNotIn("qwrest", "qwrestkid");
    }

    @Test
    void templateRowsAndGlobalStylesPostsAreWhatTheRoutesRead() throws Exception {
        String path = newSite("theme-rows");
        option(path, "qw_parity_theme", "qwrest");
        // the active theme's user post, made as WordPress makes it on its first editor read; a second call finds it
        ObjectNode user = OracleJson.MAPPER.createObjectNode().put("site", path);
        long post = site.operation("user_global_styles", user).path("id").asLong();
        assertThat(post).isPositive();
        assertThat(site.operation("user_global_styles", user).path("id").asLong())
                .isEqualTo(post);
        JsonNode active = client.send(RestCall.get("dave", path + "wp-json/wp/v2/themes?status=active"))
                .json();
        assertThat(active.at("/0/_links/wp:user-global-styles/0/href").asText())
                .endsWith(path + "wp-json/wp/v2/global-styles/" + post);
        // a stored post of another theme, as written
        ObjectNode styles = OracleJson.MAPPER
                .createObjectNode()
                .put("site", path)
                .put("as", "alice")
                .put("theme", "qwrestkid")
                .put("status", "publish")
                .put(
                        "content",
                        "{\"version\":3,\"isGlobalStylesUserThemeJSON\":true,\"styles\":{\"css\":\"p>a{x:1}\"}}");
        long kid = site.operation("global_styles", styles).path("id").asLong();
        JsonNode kidTheme = client.send(RestCall.get("alice", path + "wp-json/wp/v2/themes/qwrestkid"))
                .json();
        assertThat(kidTheme.at("/_links/wp:user-global-styles/0/href").asText())
                .endsWith(path + "wp-json/wp/v2/global-styles/" + kid);
        Exchange stored =
                client.send(RestCall.get("alice", path + "wp-json/wp/v2/global-styles/" + kid + "?context=edit"));
        assertThat(stored.json().at("/styles/css").asText()).isEqualTo("p>a{x:1}");
        // a template row under two theme terms in the given order, its area, origin and a revision of it
        ObjectNode row = OracleJson.MAPPER
                .createObjectNode()
                .put("site", path)
                .put("as", "alice")
                .put("type", "wp_template")
                .put("status", "publish")
                .put("slug", "single")
                .put("title", "Row single")
                .put("content", "<!-- wp:paragraph --><p>Row</p><!-- /wp:paragraph -->")
                .put("excerpt", "Row excerpt")
                .put("origin", "theme")
                .put("is_wp_suggestion", true);
        row.putArray("themes").add("qwrest").add("aaa");
        long single = site.operation("template", row).path("id").asLong();
        JsonNode template = client.send(
                        RestCall.get("alice", path + "wp-json/wp/v2/templates/qwrest//single" + "?context=edit"))
                .json();
        assertThat(template.path("wp_id").asLong()).isEqualTo(single);
        assertThat(template.path("source").asText()).isEqualTo("custom");
        assertThat(template.path("origin").asText()).isEqualTo("theme");
        assertThat(template.path("description").asText()).isEqualTo("Row excerpt");
        assertThat(template.at("/content/raw").asText())
                .isEqualTo("<!-- wp:paragraph --><p>Row</p><!-- /wp:paragraph -->");
        ObjectNode part = OracleJson.MAPPER
                .createObjectNode()
                .put("site", path)
                .put("as", "bob")
                .put("type", "wp_template_part")
                .put("status", "publish")
                .put("slug", "header")
                .put("title", "Row header")
                .put("area", "footer");
        part.putArray("themes").add("qwrest");
        site.operation("template", part);
        assertThat(client.send(RestCall.get("alice", path + "wp-json/wp/v2/template-parts/qwrest//header"))
                        .json()
                        .path("area")
                        .asText())
                .isEqualTo("footer");
        ObjectNode revision = OracleJson.MAPPER
                .createObjectNode()
                .put("site", path)
                .put("as", "alice")
                .put("id", single)
                .put("title", "Row single")
                .put("content", "<!-- wp:paragraph --><p>Row v2</p><!-- /wp:paragraph -->");
        long made = site.operation("revision", revision).path("id").asLong();
        JsonNode revisions = client.send(
                        RestCall.get("alice", path + "wp-json/wp/v2/templates/qwrest//single/revisions"))
                .json();
        assertThat(revisions).as("%s", revisions).hasSize(1);
        assertThat(revisions.path(0).path("wp_id").asLong()).isEqualTo(made);
        assertThat(revisions.path(0).path("parent").asLong()).isEqualTo(single);
    }

    private static String newSite(String name) throws Exception {
        ObjectNode args = OracleJson.MAPPER
                .createObjectNode()
                .put("path", "/" + name + "/")
                .put("title", name);
        return site.operation("create_site", args).path("path").asText();
    }

    private static void option(String path, String name, String value) throws Exception {
        ObjectNode args = OracleJson.MAPPER
                .createObjectNode()
                .put("site", path)
                .put("name", name)
                .put("value", value);
        site.operation("option", args);
    }
}
