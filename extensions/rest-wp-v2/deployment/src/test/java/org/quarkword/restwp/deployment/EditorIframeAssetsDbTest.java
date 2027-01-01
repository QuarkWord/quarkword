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
import java.util.UUID;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.core.PostId;
import org.quarkword.core.SiteId;
import org.quarkword.core.UserId;
import org.quarkword.restwp.runtime.RestJson;

/**
 * What the editor route hands the block editor's canvas and block style registry from the active theme, as WordPress
 * 7.1.3's edit screen placed it for the PHP twins of QuarkWord's own test themes (php run of the edit screen): the
 * settings' {@code __unstableResolvedAssets}, {@code {"styles": <the theme's canvas elements>, "scripts": ""}}, right
 * after {@code spacingSizes}, and the route's {@code blockStyles}, the {@code wp.blocks.registerBlockStyle} calls in
 * the registry's order as {@code {block, style}} objects. The theme's assets are the test double
 * {@link FakeEditorThemeAssets} (the theme module's values for those themes), the global styles data
 * {@link FakeGlobalStylesData}; each test uses sites of its own. The super admin alice and the author carol edit drafts
 * of their own.
 */
class EditorIframeAssetsDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = RestApp.network(
            EditorIframeAssetsDbTest.class,
            FakeGlobalStylesData.class,
            FakeGlobalStylesData.Installed.class,
            FakeEditorThemeAssets.class,
            PostFixtures.class,
            PostFixtures.Builder.class);

    private static final ObjectMapper MAPPER = new ObjectMapper();

    static AgroalDataSource data;
    static long alice;
    static long carol;

    @BeforeAll
    static void users() {
        data = Jdbc.dataSource();
        alice = TestData.profile(data, "administrator").value();
        TestData.superAdmin(data, UserId.of(alice));
        carol = TestData.profile(data, "author").value();
    }

    /**
     * {@code __unstableResolvedAssets} holds the theme's canvas elements and no script, between {@code spacingSizes}
     * and {@code __unstableIsBlockBasedTheme}: on the block theme its block style's inline CSS, on the classic theme
     * supporting {@code wp-block-styles} the block library's theme sheet under the site's URL, on the classic theme
     * without either nothing.
     */
    @Test
    void hc43ResolvedAssetsShape() {
        for (long user : List.of(alice, carol)) {
            Edited rest = edit("qwrest", user);
            JsonNode settings = rest.body().get("settings");
            assertThat(settings.get("__unstableResolvedAssets").toString())
                    .isEqualTo("{\"styles\":\"<style id=\\\"wp-block-library-inline-css\\\">\\n"
                            + ".is-style-qwrest-check{list-style:square}\\n/*# sourceURL=wp-block-library-inline-css"
                            + " */\\n</style>\\n\",\"scripts\":\"\"}");
            List<String> keys = names(settings);
            assertThat(keys.get(keys.indexOf("spacingSizes") + 1)).isEqualTo("__unstableResolvedAssets");
            assertThat(keys.get(keys.indexOf("__unstableResolvedAssets") + 1)).isEqualTo("__unstableIsBlockBasedTheme");
        }
        Edited classic = edit("qwedclassic", alice);
        assertThat(classic.body().at("/settings/__unstableResolvedAssets").toString())
                .isEqualTo("{\"styles\":\"<link rel='stylesheet' id='wp-block-library-theme-css' href='"
                        + classic.siteUrl() + "/wp-includes/css/dist/block-library/theme.min.css?ver=7.1.3'"
                        + " media='all' />\\n\",\"scripts\":\"\"}");
        Edited plain = edit("quarkword", alice);
        assertThat(plain.body().at("/settings/__unstableResolvedAssets").toString())
                .isEqualTo("{\"styles\":\"\",\"scripts\":\"\"}");
    }

    /**
     * The route's {@code blockStyles}, beside the block definitions: the theme's declared style, then its style
     * partials, each {@code {"block", "style": {"name", "label"}}}, for every caller; none for a theme without block
     * styles.
     */
    @Test
    void blockStylesInRegistryOrder() {
        for (long user : List.of(alice, carol)) {
            Edited rest = edit("qwrest", user);
            assertThat(names(rest.body()))
                    .containsExactly("settings", "preload", "blockDefinitions", "blockStyles", "dateSettings");
            assertThat(rest.body().get("blockStyles").toString())
                    .isEqualTo("[{\"block\":\"core/list\",\"style\":{\"name\":\"qwrest-check\",\"label\":\"Check\"}},"
                            + "{\"block\":\"core/group\",\"style\":{\"name\":\"card\",\"label\":\"Card\"}},"
                            + "{\"block\":\"core/group\",\"style\":{\"name\":\"band\",\"label\":\"Band\"}}]");
        }
        assertThat(edit("quarkword", alice).body().get("blockStyles").toString())
                .isEqualTo("[]");
    }

    // ---- helpers

    /** The editor route's answer for a new draft of {@code user} on a new site whose active theme is {@code theme}. */
    private static Edited edit(String stylesheet, long user) {
        SiteId site = TestData.siteIn(data, "UTC");
        TestData.siteOption(
                data, site, "stylesheet", RestJson.NODES.textNode(stylesheet).toString());
        TestData.member(data, site, UserId.of(alice), "[\"administrator\"]");
        TestData.member(data, site, UserId.of(carol), "[\"author\"]");
        String host = Jdbc.strings(data, "select domain from qw_site where id = ?", site.value())
                .get(0);
        PostId draft = PostFixtures.builder(site)
                .status("draft")
                .author(user)
                .title("Drafted " + UUID.randomUUID())
                .publishedAt(null)
                .insert(data);
        Response answer = Http.at(host, "test-" + user).get("/wp-json/quarkword/v1/editor/post/" + draft.value());
        answer.then().statusCode(200);
        return new Edited(host, json(answer.asString()));
    }

    private static List<String> names(JsonNode node) {
        List<String> names = new ArrayList<>();
        node.fieldNames().forEachRemaining(names::add);
        return names;
    }

    private static JsonNode json(String text) {
        try {
            return MAPPER.readTree(text);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** One editor route answer and its site's host. */
    record Edited(String host, JsonNode body) {
        String siteUrl() {
            return "http://" + host;
        }
    }
}
