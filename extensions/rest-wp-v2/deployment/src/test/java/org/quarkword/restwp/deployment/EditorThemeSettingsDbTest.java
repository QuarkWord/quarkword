package org.quarkword.restwp.deployment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.agroal.api.AgroalDataSource;
import io.quarkus.test.QuarkusExtensionTest;
import io.restassured.response.Response;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.Duration;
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
 * The block editor's settings built from the site's global styles, as WordPress 7.1.3's edit screen built them for the
 * PHP twins of QuarkWord's own test themes (php run of the edit screen at the last priority of
 * {@code block_editor_settings_all}): the {@code styles} entries in WordPress's order with their flags, the merged
 * settings without the keys moved out of them, the preset lists from the {@code custom}, else {@code theme}, else
 * {@code default} origin, the classic theme's presets at their early places, the template part areas of a block
 * theme, the theme flags, and every key where WordPress puts it. The global styles data and the editor style files are
 * the test doubles {@link FakeGlobalStylesData} and {@link FakeEditorThemeAssets}, each answering for the site's active
 * theme; each test uses sites of its own. The super admin alice edits a draft of hers; carol is an author.
 */
class EditorThemeSettingsDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = RestApp.network(
            EditorThemeSettingsDbTest.class,
            FakeGlobalStylesData.class,
            FakeGlobalStylesData.Installed.class,
            FakeEditorThemeAssets.class,
            PostFixtures.class,
            PostFixtures.Builder.class);

    private static final ObjectMapper MAPPER = new ObjectMapper();

    /** The keys of the block theme's settings, in WordPress's order, without the three QuarkWord does not serve. */
    static final List<String> BLOCK_THEME_KEYS = List.of(
            "alignWide",
            "allowedBlockTypes",
            "allowedMimeTypes",
            "blockCategories",
            "isRTL",
            "imageDefaultSize",
            "imageDimensions",
            "imageEditing",
            "imageSizes",
            "maxUploadFileSize",
            "__experimentalDashboardLink",
            "__unstableGalleryWithImageBlocks",
            "disableCustomColors",
            "disableCustomFontSizes",
            "disableCustomGradients",
            "disableLayoutStyles",
            "enableCustomLineHeight",
            "enableCustomSpacing",
            "enableCustomUnits",
            "availableTemplates",
            "disablePostFormats",
            "titlePlaceholder",
            "bodyPlaceholder",
            "autosaveInterval",
            "richEditingEnabled",
            "postLock",
            "supportsLayout",
            "supportsTemplateMode",
            "enableCustomFields",
            "__experimentalAdditionalBlockPatterns",
            "__experimentalAdditionalBlockPatternCategories",
            "defaultTemplatePartAreas",
            "__experimentalBlockBindingsSupportedAttributes",
            "styles",
            "__experimentalFeatures",
            "colors",
            "gradients",
            "fontSizes",
            "disableCustomSpacingSizes",
            "spacingSizes",
            "__unstableResolvedAssets",
            "__unstableIsBlockBasedTheme",
            "localAutosaveInterval",
            "__experimentalDiscussionSettings",
            "canUpdateBlockBindings",
            "canEditCSS");

    /**
     * The keys of the classic theme's settings: its palette and font sizes before {@code availableTemplates}, no
     * template part areas.
     */
    static final List<String> CLASSIC_THEME_KEYS = List.of(
            "alignWide",
            "allowedBlockTypes",
            "allowedMimeTypes",
            "blockCategories",
            "isRTL",
            "imageDefaultSize",
            "imageDimensions",
            "imageEditing",
            "imageSizes",
            "maxUploadFileSize",
            "__experimentalDashboardLink",
            "__unstableGalleryWithImageBlocks",
            "disableCustomColors",
            "disableCustomFontSizes",
            "disableCustomGradients",
            "disableLayoutStyles",
            "enableCustomLineHeight",
            "enableCustomSpacing",
            "enableCustomUnits",
            "colors",
            "fontSizes",
            "availableTemplates",
            "disablePostFormats",
            "titlePlaceholder",
            "bodyPlaceholder",
            "autosaveInterval",
            "richEditingEnabled",
            "postLock",
            "supportsLayout",
            "supportsTemplateMode",
            "enableCustomFields",
            "__experimentalAdditionalBlockPatterns",
            "__experimentalAdditionalBlockPatternCategories",
            "__experimentalBlockBindingsSupportedAttributes",
            "styles",
            "__experimentalFeatures",
            "gradients",
            "disableCustomSpacingSizes",
            "spacingSizes",
            "__unstableResolvedAssets",
            "__unstableIsBlockBasedTheme",
            "localAutosaveInterval",
            "__experimentalDiscussionSettings",
            "canUpdateBlockBindings",
            "canEditCSS");

    /** The four template part areas, WordPress's texts. */
    static final String AREAS = "[{\"area\":\"uncategorized\",\"label\":\"General\",\"description\":\"General templates"
            + " often perform a specific role like displaying post content, and are not tied to any particular"
            + " area.\",\"icon\":\"layout\",\"area_tag\":\"div\"},{\"area\":\"header\",\"label\":\"Header\","
            + "\"description\":\"The Header template defines a page area that typically contains a title, logo, and"
            + " main navigation.\",\"icon\":\"header\",\"area_tag\":\"header\"},{\"area\":\"footer\",\"label\":"
            + "\"Footer\",\"description\":\"The Footer template defines a page area that typically contains site"
            + " credits, social links, or any other combination of blocks.\",\"icon\":\"footer\",\"area_tag\":"
            + "\"footer\"},{\"area\":\"navigation-overlay\",\"label\":\"Navigation Overlay\",\"description\":\"The"
            + " Navigation Overlay template defines an overlay area that typically contains navigation links and can"
            + " be toggled open and closed.\",\"icon\":\"navigation-overlay\",\"area_tag\":\"div\"}]";

    /** The duotone filter's two entries, from the global styles data's own SVG filters and variables. */
    static final String DUOTONE = "{\"assets\":\"<svg class=\\\"qw-test\\\"></svg>\",\"__unstableType\":\"svgs\","
            + "\"isGlobalStyles\":false},{\"css\":\":root{--wp--preset--duotone--qw:url(#wp-duotone-qw);}\","
            + "\"__unstableType\":\"presets\",\"isGlobalStyles\":false}";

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
     * The eight kinds of entries in WordPress's order: the global styles entries, the Customizer's (always empty), the
     * global styles custom CSS (always present), the theme's editor style files with their {@code baseURL}, then the
     * SVG filters and the duotone variables.
     */
    @Test
    void hc38StylesEntriesInOrder() {
        Edited rest = edit("qwrest", false);
        assertThat(rest.settings().get("styles").toString())
                .isEqualTo("[{\"css\":\":root{--qw-test:1}\",\"__unstableType\":\"presets\",\"isGlobalStyles\":true},"
                        + "{\"css\":\".has-base-color{color:#ffffff}\",\"__unstableType\":\"presets\","
                        + "\"isGlobalStyles\":true},{\"css\":\"body{background:url('" + rest.siteUrl()
                        + "/x.png')}\",\"__unstableType\":\"theme\",\"isGlobalStyles\":true},{\"css\":\"\","
                        + "\"__unstableType\":\"user\",\"isGlobalStyles\":false},{\"css\":\"\",\"__unstableType\":"
                        + "\"user\",\"isGlobalStyles\":true},{\"css\":\".editor-styles-wrapper{color:#111111}\\n\","
                        + "\"baseURL\":\"" + rest.siteUrl() + "/wp-content/themes/qwrest/assets/editor.css\","
                        + "\"__unstableType\":\"theme\",\"isGlobalStyles\":false}," + DUOTONE + "]");
        // the user's custom CSS in its own entry, the Customizer's still empty
        Edited user = edit("qwrest", true);
        assertThat(user.settings().at("/styles/3").toString())
                .isEqualTo("{\"css\":\"\",\"__unstableType\":\"user\",\"isGlobalStyles\":false}");
        assertThat(user.settings().at("/styles/4").toString())
                .isEqualTo("{\"css\":\"p{margin:0}\",\"__unstableType\":\"user\",\"isGlobalStyles\":true}");
    }

    /** A theme whose global styles print no CSS and which has no editor style file: the four entries that remain. */
    @Test
    void hc38EmptyEntriesAreLeftOut() {
        Edited plain = edit("quarkword", false);
        assertThat(plain.settings().get("styles").toString())
                .isEqualTo("[{\"css\":\"\",\"__unstableType\":\"user\",\"isGlobalStyles\":false},{\"css\":\"\","
                        + "\"__unstableType\":\"user\",\"isGlobalStyles\":true}," + DUOTONE + "]");
    }

    /**
     * The merged settings without the moved keys, each moved key's value under its setting, and the preset lists: the
     * theme's palette over the default one, the user's over the theme's, the child's replacing its parent's, the
     * default lists where no other origin has one.
     */
    @Test
    void hc39MovedKeysAndPresetOrigins() {
        JsonNode rest = edit("qwrest", false).settings();
        JsonNode features = rest.get("__experimentalFeatures");
        assertThat(features.get("color").toString())
                .isEqualTo("{\"customDuotone\":true,\"defaultPalette\":true,\"gradients\":{\"default\":"
                        + FakeGlobalStylesData.DEFAULT_GRADIENTS + "},\"palette\":{\"default\":"
                        + FakeGlobalStylesData.DEFAULT_PALETTE + ",\"theme\":[{\"slug\":\"base\",\"color\":"
                        + "\"#ffffff\",\"name\":\"Base\"},{\"slug\":\"contrast\",\"color\":\"#111111\",\"name\":"
                        + "\"Contrast\"}]}}");
        assertThat(features.get("spacing").toString())
                .isEqualTo("{\"spacingSizes\":{\"default\":" + FakeGlobalStylesData.DEFAULT_SPACING + "}}");
        assertThat(features.get("typography").toString())
                .isEqualTo("{\"fontSizes\":{\"default\":" + FakeGlobalStylesData.DEFAULT_FONT_SIZES + "}}");
        assertThat(features.get("layout").toString()).isEqualTo("{\"contentSize\":\"640px\",\"wideSize\":\"1100px\"}");
        assertThat(rest.get("colors").toString())
                .isEqualTo("[{\"slug\":\"base\",\"color\":\"#ffffff\",\"name\":\"Base\"},{\"slug\":\"contrast\","
                        + "\"color\":\"#111111\",\"name\":\"Contrast\"}]");
        assertThat(rest.get("gradients").toString()).isEqualTo(FakeGlobalStylesData.DEFAULT_GRADIENTS);
        assertThat(rest.get("fontSizes").toString()).isEqualTo(FakeGlobalStylesData.DEFAULT_FONT_SIZES);
        assertThat(rest.get("spacingSizes").toString()).isEqualTo(FakeGlobalStylesData.DEFAULT_SPACING);
        assertThat(edit("qwrest", true).settings().get("colors").toString())
                .isEqualTo(FakeGlobalStylesData.USER_COLORS);
        assertThat(edit("qwrestkid", false).settings().get("colors").toString())
                .isEqualTo("[{\"slug\":\"kid\",\"color\":\"#00aa00\",\"name\":\"Kid\"}]");
        // a moved key's value passes as it is, a negated one as its opposite
        JsonNode hostile = edit("qwgshostile", false).settings();
        assertThat(flags(hostile))
                .isEqualTo("{\"disableCustomColors\":true,\"disableCustomFontSizes\":true,\"disableCustomGradients\":"
                        + "true,\"disableLayoutStyles\":false,\"enableCustomLineHeight\":true,\"enableCustomSpacing\":"
                        + "true,\"enableCustomUnits\":[\"px\",\"em\"],\"disableCustomSpacingSizes\":true}");
    }

    /** A block theme's flags from its merged settings: the four {@code disableCustom*} and the three enablers. */
    @Test
    void hc39BlockThemeFlags() {
        assertThat(flags(edit("qwrest", false).settings()))
                .isEqualTo("{\"disableCustomColors\":false,\"disableCustomFontSizes\":false,\"disableCustomGradients\":"
                        + "false,\"disableLayoutStyles\":false,\"enableCustomLineHeight\":false,"
                        + "\"enableCustomSpacing\":false,\"enableCustomUnits\":false,"
                        + "\"disableCustomSpacingSizes\":false}");
    }

    /**
     * A classic theme declaring a palette and font sizes: both at their early places with the theme origin's lists
     * (each entry in the support's {@code name, slug, ...} order, the sizes as WordPress's merged data writes them),
     * the default gradients and spacing sizes, no layout support, no template mode, no template part areas.
     */
    @Test
    void hc40ClassicTheme() {
        Edited edited = edit("qwedclassic", false);
        JsonNode classic = edited.settings();
        assertThat(keys(classic)).containsExactlyElementsOf(CLASSIC_THEME_KEYS);
        assertThat(classic.get("colors").toString()).isEqualTo(FakeGlobalStylesData.CLASSIC_COLORS);
        assertThat(classic.get("fontSizes").toString()).isEqualTo(FakeGlobalStylesData.CLASSIC_FONT_SIZES);
        assertThat(classic.get("gradients").toString()).isEqualTo(FakeGlobalStylesData.DEFAULT_GRADIENTS);
        assertThat(classic.get("enableCustomLineHeight").asBoolean()).isFalse();
        assertThat(classic.get("enableCustomSpacing").asBoolean()).isFalse();
        assertThat(classic.get("enableCustomUnits").asBoolean()).isFalse();
        assertThat(classic.get("supportsLayout").asBoolean()).isFalse();
        assertThat(classic.get("supportsTemplateMode").asBoolean()).isFalse();
        assertThat(classic.get("__unstableIsBlockBasedTheme").asBoolean()).isFalse();
        assertThat(classic.has("defaultTemplatePartAreas")).isFalse();
        assertThat(classic.at("/styles/2").toString())
                .isEqualTo("{\"css\":\"body{color:#123456}\\n\",\"baseURL\":\"" + edited.siteUrl()
                        + "/wp-content/themes/qwedclassic/editor.css\",\"__unstableType\":\"theme\","
                        + "\"isGlobalStyles\":false}");
    }

    /** A block theme supporting {@code block-templates} gets the four areas, the child too. */
    @Test
    void hc41TemplatePartAreas() {
        assertThat(edit("qwrest", false)
                        .settings()
                        .get("defaultTemplatePartAreas")
                        .toString())
                .isEqualTo(AREAS);
        assertThat(edit("qwrestkid", false)
                        .settings()
                        .get("defaultTemplatePartAreas")
                        .toString())
                .isEqualTo(AREAS);
        assertThat(edit("quarkword", false).settings().has("defaultTemplatePartAreas"))
                .isFalse();
    }

    /** The theme flags and the caller's CSS capability: the super admin may edit CSS, the author may not. */
    @Test
    void hc44Flags() {
        JsonNode block = edit("qwrest", false).settings();
        assertThat(block.get("supportsLayout").asBoolean()).isTrue();
        assertThat(block.get("supportsTemplateMode").asBoolean()).isTrue();
        assertThat(block.get("__unstableIsBlockBasedTheme").asBoolean()).isTrue();
        assertThat(block.get("disableLayoutStyles").asBoolean()).isFalse();
        assertThat(block.get("alignWide").asBoolean()).isFalse();
        assertThat(block.get("canEditCSS").asBoolean()).isTrue();
        assertThat(edit("qwrest", false, carol).settings().get("canEditCSS").asBoolean())
                .isFalse();
    }

    /** Every key where WordPress puts it: the block theme's order, with an autosave link before the areas. */
    @Test
    void keysSitWhereWordPressPutsThem() {
        Edited rest = edit("qwrest", false);
        assertThat(keys(rest.settings())).containsExactlyElementsOf(BLOCK_THEME_KEYS);
        // a newer autosave's link sits after the pattern lists, before the template part areas
        PostId post = PostFixtures.builder(rest.site())
                .author(alice)
                .title("Autosaved")
                .modifiedAt("2026-10-18T10:00:00Z")
                .insert(data);
        autosaveRow(rest.site(), post, alice, "2026-10-18T11:00:00Z");
        List<String> withAutosave = new ArrayList<>(BLOCK_THEME_KEYS);
        withAutosave.add(withAutosave.indexOf("defaultTemplatePartAreas"), "autosave");
        assertThat(keys(settings(new Edited(rest.site(), rest.host(), post, null), alice)))
                .containsExactlyElementsOf(withAutosave);
    }

    /** 5,000 theme colours and a custom CSS closing its element come back as JSON data, within the bound. */
    @Test
    void hostileThemeDataStaysJsonText() {
        assertTimeoutPreemptively(Duration.ofSeconds(HOSTILE_BOUND_SECONDS), () -> {
            JsonNode hostile = edit("qwgshostile", false).settings();
            assertThat(hostile.get("colors").size()).isEqualTo(5000);
            assertThat(hostile.at("/colors/4999").toString())
                    .isEqualTo("{\"slug\":\"h4999\",\"color\":\"#001387\",\"name\":\"H4999\"}");
            assertThat(hostile.at("/styles/1/css").textValue()).isEqualTo("a{}</style><script>alert(2)</script>");
        });
    }

    /** The bound of the hostile request: 8 times the time measured on the development host, in whole seconds. */
    static final long HOSTILE_BOUND_SECONDS = 8;

    // ---- helpers

    /** The settings of a new draft of alice's on a new site whose active theme is {@code stylesheet}. */
    private static Edited edit(String stylesheet, boolean userPalette) {
        return edit(stylesheet, userPalette, alice);
    }

    private static Edited edit(String stylesheet, boolean userPalette, long user) {
        SiteId site = TestData.siteIn(data, "UTC");
        TestData.siteOption(
                data, site, "stylesheet", RestJson.NODES.textNode(stylesheet).toString());
        if (userPalette) {
            TestData.siteOption(data, site, FakeGlobalStylesData.USER_PALETTE, "\"1\"");
        }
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
        Edited edited = new Edited(site, host, draft, null);
        return new Edited(site, host, draft, settings(edited, user));
    }

    private static JsonNode settings(Edited edited, long user) {
        Response answer = Http.at(edited.host(), "test-" + user)
                .get("/wp-json/quarkword/v1/editor/post/" + edited.post().value());
        answer.then().statusCode(200);
        return json(answer.asString()).get("settings");
    }

    /** An autosave row of {@code author} on the post, written past the services. */
    private static void autosaveRow(SiteId site, PostId post, long author, String createdAt) {
        Jdbc.update(
                data,
                "insert into qw_revision (site_id, post_id, author_id, title, content, excerpt, meta, autosave,"
                        + " autosave_owner, created_at) values (?, ?, ?, ?, ?, ?, " + TestDb.json() + ", ?, ?, "
                        + PostFixtures.instant() + ")",
                site.value(),
                post.value(),
                author,
                "",
                "newer words",
                "",
                "{}",
                true,
                author,
                PostFixtures.instantText(createdAt));
    }

    private static List<String> keys(JsonNode settings) {
        List<String> keys = new ArrayList<>();
        settings.fieldNames().forEachRemaining(keys::add);
        return keys;
    }

    /** The four {@code disableCustom*} flags, the three enablers and the spacing sizes flag, in their order. */
    private static String flags(JsonNode settings) {
        StringBuilder out = new StringBuilder("{");
        for (String key : List.of(
                "disableCustomColors",
                "disableCustomFontSizes",
                "disableCustomGradients",
                "disableLayoutStyles",
                "enableCustomLineHeight",
                "enableCustomSpacing",
                "enableCustomUnits",
                "disableCustomSpacingSizes")) {
            if (out.length() > 1) {
                out.append(',');
            }
            out.append('"').append(key).append("\":").append(settings.get(key));
        }
        return out.append('}').toString();
    }

    private static JsonNode json(String text) {
        try {
            return MAPPER.readTree(text);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** One edited draft: its site, the site's host, the draft and the settings the editor route answered. */
    record Edited(SiteId site, String host, PostId post, JsonNode settings) {
        String siteUrl() {
            return "http://" + host;
        }
    }
}
