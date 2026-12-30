package org.quarkword.globalstyles.deployment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.quarkword.globalstyles.deployment.Styles.bean;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.sun.management.ThreadMXBean;
import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import java.lang.management.ManagementFactory;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.core.SiteId;
import org.quarkword.core.theme.GlobalStylesData;
import org.quarkword.core.theme.GlobalStylesData.EditorStyleEntry;
import org.quarkword.core.theme.GlobalStylesData.ThemeFileLink;
import org.quarkword.globalstyles.GlobalStyles;
import org.quarkword.globalstyles.ResolvedStyles;
import org.quarkword.globalstyles.ResolvedStyles.BlockStyleLabel;

/**
 * What the global styles module gives the REST routes and the block editor through core's read interface: the theme
 * file links of theme, variation and user data, the editor's global styles entries, the duotone entries over every
 * preset, the iframe's two font elements and the block styles the theme's style partials register with their labels.
 * Expected values are WordPress's for the same own themes and user posts; where the bytes hold WordPress's core data
 * they are compared by length and SHA-256 only.
 */
class RestDataDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = GlobalStylesApp.withThemes(RestDataDbTest.class);

    static final String SITE_URL = "http://example.org";
    static final String REST = "qwrest";
    static final String KID = "qwrestkid";
    static final String DUOTONE = "qwgs-duotone";
    static final String THEMES = SITE_URL + "/wp-content/themes/";

    /** A user post with the global styles custom CSS and a duotone preset of its own. */
    static final String EDITOR_USER = "{\"version\":3,\"isGlobalStylesUserThemeJSON\":true,\"settings\":{\"color\":"
            + "{\"duotone\":[{\"slug\":\"qw-user\",\"colors\":[\"#ff0000\",\"#0000ff\"],\"name\":\"QW User\"}]}},"
            + "\"styles\":{\"css\":\"p{margin:0}\"}}";

    /** A user post that turns the default duotone presets off. */
    static final String NO_DEFAULT_DUOTONE = "{\"version\":3,\"isGlobalStylesUserThemeJSON\":true,\"settings\":"
            + "{\"color\":{\"defaultDuotone\":false}}}";

    /** A user post with theme file backgrounds: the root's, two blocks', odd characters, ignored values. */
    static final String LINKS_USER = "{\"version\":3,\"isGlobalStylesUserThemeJSON\":true,\"styles\":{\"background\":"
            + "{\"backgroundImage\":{\"url\":\"file:./assets/user.png\"}},\"blocks\":{\"core/group\":{\"background\":"
            + "{\"backgroundImage\":{\"url\":\"file:./assets/group.png\"}}},\"core/paragraph\":{\"background\":"
            + "{\"backgroundImage\":{\"url\":\"https://example.com/x.png\"}}},\"core/cover\":{\"background\":"
            + "{\"backgroundImage\":{\"url\":\"file:./a b<i>'q.png\"}}},\"core/columns\":{\"background\":"
            + "{\"backgroundImage\":{\"url\":\"file:./file:./twice.png\"}}},\"core/quote\":{\"background\":"
            + "{\"backgroundImage\":{\"url\":7}}}}}}";

    /** A user post holding values the user-origin guard leaves out: a palette colour and a heading font family. */
    static final String HOSTILE_USER = "{\"version\":3,\"isGlobalStylesUserThemeJSON\":true,\"settings\":{\"color\":"
            + "{\"palette\":[{\"slug\":\"bad\",\"color\":\"red;}body{x:1\",\"name\":\"Bad\"}]}},\"styles\":"
            + "{\"elements\":{\"heading\":{\"typography\":{\"fontFamily\":\"x;}body{y:1\"}}}}}";

    @Inject
    @DataSource("quarkword")
    AgroalDataSource dataSource;

    private static <T> T onSite(SiteId site, Callable<T> work) throws Exception {
        return Identities.onSite(site, Identities.anonymous(), work);
    }

    private static GlobalStylesData data() {
        return bean(GlobalStylesData.class);
    }

    private static ObjectNode withStyles(JsonNode styles) {
        ObjectNode data = JsonNodeFactory.instance.objectNode();
        data.set("styles", styles);
        return data;
    }

    /** The length and SHA-256 of a text, as a digest of bytes that hold WordPress's core data. */
    static String digest(String text) throws Exception {
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        return bytes.length + " "
                + HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
    }

    private SiteId site(String theme, String userContent) {
        SiteId site = TestData.site(dataSource, theme);
        if (userContent != null) {
            TestData.stylesPost(dataSource, site, theme, "publish", "2026-02-01T09:00:00Z", userContent);
        }
        return site;
    }

    @Test
    void theModuleResolvesTheData() throws Exception {
        SiteId site = site(REST, null);
        assertThat(onSite(site, () -> data().resolved())).isTrue();
    }

    @Test
    void hc8ThemeFileLinksOfTheChild() throws Exception {
        SiteId kid = site(KID, null);
        List<ThemeFileLink> links = onSite(
                kid, () -> data().themeFileLinks(withStyles(data().themeStyles().styles()), SITE_URL));
        // the child's root image is its own file; the parent's block image is the parent's
        assertThat(links)
                .containsExactly(
                        new ThemeFileLink(
                                "file:./assets/bg.png",
                                "styles.background.backgroundImage.url",
                                THEMES + "qwrestkid/assets/bg.png"),
                        new ThemeFileLink(
                                "file:./assets/group.png",
                                "styles.blocks.core/group.background.backgroundImage.url",
                                THEMES + "qwrest/assets/group.png"));
        SiteId parent = site(REST, null);
        assertThat(onSite(
                        parent,
                        () -> data().themeFileLinks(
                                        withStyles(data().themeStyles().styles()), SITE_URL)))
                .containsExactly(new ThemeFileLink(
                        "file:./assets/group.png",
                        "styles.blocks.core/group.background.backgroundImage.url",
                        THEMES + "qwrest/assets/group.png"));
    }

    @Test
    void hc12VariationLinks() throws Exception {
        for (String theme : List.of(REST, KID)) {
            SiteId site = site(theme, null);
            Map<String, List<ThemeFileLink>> byTitle = onSite(site, () -> {
                Map<String, List<ThemeFileLink>> out = new java.util.LinkedHashMap<>();
                for (JsonNode variation : data().styleVariations()) {
                    out.put(variation.path("title").asText(), data().themeFileLinks(variation, SITE_URL));
                }
                return out;
            });
            byTitle.forEach((title, links) -> {
                if (title.equals("Day")) {
                    // the parent's file, also with the child active
                    assertThat(links)
                            .as(theme)
                            .containsExactly(new ThemeFileLink(
                                    "file:./assets/day.png",
                                    "styles.background.backgroundImage.url",
                                    THEMES + "qwrest/assets/day.png"));
                } else {
                    assertThat(links).as(theme + " " + title).isEmpty();
                }
            });
            assertThat(byTitle).as(theme).containsKey("Day");
        }
    }

    @Test
    void hc12VariationsAreTheThemeScopeOnly() throws Exception {
        // the block style partials (blockTypes set in the file) are not listed, a versionless one included; a file
        // whose blockTypes is null is a variation, and so is a file that does not decode (titled by its name); the
        // child's own file comes last (php runs)
        Map<String, List<String>> expected = Map.of(
                REST,
                List.of("Night", "Day", "Warm", "Serif"),
                KID,
                List.of("Night", "Day", "Warm", "Serif", "Kid Dark"),
                "qwgs-db-partials",
                List.of("broken", "Null Types"),
                "qwgs-db-partials-kid",
                List.of("broken", "Null Types"));
        for (String theme : List.of(REST, KID, "qwgs-db-partials", "qwgs-db-partials-kid")) {
            SiteId site = site(theme, null);
            List<String> titles = onSite(
                    site,
                    () -> data().styleVariations().stream()
                            .map(variation -> variation.path("title").asText())
                            .toList());
            assertThat(titles).as(theme).isEqualTo(expected.get(theme));
        }
    }

    @Test
    void hc18UserLinksResolveAgainstTheActiveTheme() throws Exception {
        SiteId site = site(KID, null);
        List<ThemeFileLink> links = onSite(
                site,
                () -> data().themeFileLinks(
                                withStyles(data().userStyles(LINKS_USER).styles()), SITE_URL));
        // a file neither theme has resolves to the parent's folder, as get_theme_file_uri does
        assertThat(links)
                .containsExactly(
                        new ThemeFileLink(
                                "file:./assets/user.png",
                                "styles.background.backgroundImage.url",
                                THEMES + "qwrest/assets/user.png"),
                        new ThemeFileLink(
                                "file:./assets/group.png",
                                "styles.blocks.core/group.background.backgroundImage.url",
                                THEMES + "qwrest/assets/group.png"),
                        new ThemeFileLink(
                                "file:./a b<i>'q.png",
                                "styles.blocks.core/cover.background.backgroundImage.url",
                                THEMES + "qwrest/a%20bi'q.png"),
                        new ThemeFileLink(
                                "file:./file:./twice.png",
                                "styles.blocks.core/columns.background.backgroundImage.url",
                                THEMES + "qwrest/twice.png"));
        assertThat(onSite(site, () -> data().themeFileLinks(JsonNodeFactory.instance.arrayNode(), SITE_URL)))
                .isEmpty();
        // an empty name and "0" are the active theme's own folder, the child's
        String folders = "{\"styles\":{\"blocks\":{\"core/quote\":{\"background\":{\"backgroundImage\":{\"url\":"
                + "\"file:./\"}}},\"core/image\":{\"background\":{\"backgroundImage\":{\"url\":\"file:./0\"}}}}}}";
        JsonNode folderData = new com.fasterxml.jackson.databind.ObjectMapper().readTree(folders);
        assertThat(onSite(site, () -> data().themeFileLinks(folderData, SITE_URL)))
                .extracting(ThemeFileLink::href)
                .containsExactly(THEMES + "qwrestkid", THEMES + "qwrestkid");
    }

    @Test
    void hc38EditorEntriesInOrder() throws Exception {
        SiteId bare = site(REST, null);
        List<EditorStyleEntry> entries = onSite(bare, () -> data().editorGlobalStyles(SITE_URL));
        assertThat(entries).extracting(EditorStyleEntry::type).containsExactly("presets", "presets", "theme", "user");
        assertThat(entries).allMatch(EditorStyleEntry::isGlobalStyles);
        List<String> digests = new ArrayList<>();
        for (EditorStyleEntry entry : entries.subList(0, 3)) {
            digests.add(digest(entry.css()));
        }
        assertThat(digests)
                .containsExactly(
                        "3245 54574699da4ad8f266e3a31c2677dd9c6439583d15936114206d8d48b60acb1f",
                        "5804 c9a3903fd6bfe95db1065afed2c5890672708cd5d9e7b6770e67d88fdd8c89b9",
                        "2977 672941e2c91e74263ead8390a044505e908469c189c60bbdf623dc02986f3ad0");
        // the block's theme file background, resolved for the address
        assertThat(entries.get(2).css())
                .contains(":root :where(.wp-block-group){background-image: url('" + THEMES
                        + "qwrest/assets/group.png');}");
        assertThat(entries.get(3).css()).isEmpty();

        SiteId withUser = site(REST, EDITOR_USER);
        List<EditorStyleEntry> user = onSite(withUser, () -> data().editorGlobalStyles(SITE_URL));
        assertThat(user.subList(0, 3)).isEqualTo(entries.subList(0, 3));
        assertThat(user.get(3)).isEqualTo(new EditorStyleEntry("p{margin:0}", "user", true));

        SiteId duotone = site(DUOTONE, null);
        List<String> own = new ArrayList<>();
        for (EditorStyleEntry entry : onSite(duotone, () -> data().editorGlobalStyles(SITE_URL))) {
            own.add(entry.type() + " " + digest(entry.css()));
        }
        assertThat(own)
                .containsExactly(
                        "presets 3222 3f3618a4a3848331fd990133b9079ee4acac03566a0b6710107274f960a6b65e",
                        "presets 5400 98a318dccfada72f7987eb37b2c65b2429ad3c8fdd93a604db0e800b4af9421d",
                        "theme 2755 79f2b2934f0ef02c5862e6e46f2605ab269e602926a5413151cf697625873a5d",
                        "user 0 e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855");
    }

    /**
     * WordPress prints a user's values that end a rule into the editor's entries (its entries 1-3 then measure 3285,
     * 6032 and 3026 bytes); the user-origin guard leaves them out, so the entries are the theme's own.
     */
    @Test
    void hostileUserValuesStayOutOfTheEditorEntries() throws Exception {
        SiteId site = site(REST, HOSTILE_USER);
        List<EditorStyleEntry> entries = onSite(site, () -> data().editorGlobalStyles(SITE_URL));
        List<String> digests = new ArrayList<>();
        for (EditorStyleEntry entry : entries.subList(0, 3)) {
            assertThat(entry.css()).doesNotContain("red;}body{x:1").doesNotContain("x;}body{y:1");
            digests.add(digest(entry.css()));
        }
        assertThat(digests)
                .containsExactly(
                        "3245 54574699da4ad8f266e3a31c2677dd9c6439583d15936114206d8d48b60acb1f",
                        "5804 c9a3903fd6bfe95db1065afed2c5890672708cd5d9e7b6770e67d88fdd8c89b9",
                        "2977 672941e2c91e74263ead8390a044505e908469c189c60bbdf623dc02986f3ad0");
        assertThat(entries.get(3)).isEqualTo(new EditorStyleEntry("", "user", true));
        // the global styles item reads the post as stored
        assertThat(onSite(site, () -> data().userStyles(HOSTILE_USER).styles().toString()))
                .isEqualTo("{\"elements\":{\"heading\":{\"typography\":{\"fontFamily\":\"x;}body{y:1\"}}}}");
    }

    @Test
    void hc38DuotoneEntriesCoverEveryPreset() throws Exception {
        record Case(String theme, String user, String svgs, String css) {}
        List<Case> cases = List.of(
                new Case(
                        REST,
                        null,
                        "5965 0a2283af2b74e5e7026b6060bf13e4aa2bb7372b9aaf6974af50b9d4ff6794c8",
                        "521 9109f7d1999727a26c8d8efbb8e2e7db0a54e7938bceb0f62f4a59ce3a439f5d"),
                new Case(
                        REST,
                        EDITOR_USER,
                        "6665 7c74ae9e1964790d98eee18bb2848aa8a342412f224931d75828ffd9e72c7744",
                        "577 9cc971ac98652e8e5bed37bab7a98bbd39636348ad03f8a78fc198437ee4c6b7"),
                new Case(
                        DUOTONE,
                        null,
                        "7490 7e3daf6337c41c8de5f51a5221301bee9298fef4ae77de5b84771431bede1abe",
                        "628 6645411e10e353fa007bf43b6e570f49cb5d1836dcef6c2b3973257b8b25dad6"),
                new Case(
                        DUOTONE,
                        EDITOR_USER,
                        "8190 51aace953bc3f046bf325997b21cb67e9eb7dfe1253855282d4466e802b65112",
                        "684 bfcfe86bdedc202c55507343c2269c74c58a48b6322456733de9c9a174e42636"),
                // the default presets print also when the user turns them off
                new Case(
                        DUOTONE,
                        NO_DEFAULT_DUOTONE,
                        "7490 7e3daf6337c41c8de5f51a5221301bee9298fef4ae77de5b84771431bede1abe",
                        "628 6645411e10e353fa007bf43b6e570f49cb5d1836dcef6c2b3973257b8b25dad6"));
        for (Case c : cases) {
            SiteId site = site(c.theme(), c.user());
            GlobalStylesData.EditorDuotone duotone = onSite(site, () -> data().editorDuotone());
            assertThat(digest(duotone.svgs())).as(c.toString()).isEqualTo(c.svgs());
            assertThat(digest(duotone.css())).as(c.toString()).isEqualTo(c.css());
        }
        // the own presets come last, the theme's before the user's, every one with its filter
        GlobalStylesData.EditorDuotone own = onSite(site(DUOTONE, EDITOR_USER), () -> data().editorDuotone());
        assertThat(own.css())
                .endsWith("--wp--preset--duotone--qw-ink:url(#wp-duotone-qw-ink);"
                        + "--wp--preset--duotone--qwSea:url(#wp-duotone-qw-sea);"
                        + "--wp--preset--duotone--qw-user:url(#wp-duotone-qw-user);}");
        assertThat(own.svgs())
                .endsWith("<filter id=\"wp-duotone-qw-user\"><feColorMatrix color-interpolation-filters=\"sRGB\""
                        + " type=\"matrix\" values=\" .299 .587 .114 0 0 .299 .587 .114 0 0 .299 .587 .114 0 0 .299"
                        + " .587 .114 0 0 \" /><feComponentTransfer color-interpolation-filters=\"sRGB\" ><feFuncR"
                        + " type=\"table\" tableValues=\"1 0\" /><feFuncG type=\"table\" tableValues=\"0 0\" />"
                        + "<feFuncB type=\"table\" tableValues=\"0 1\" /><feFuncA type=\"table\" tableValues=\"1 1\""
                        + " /></feComponentTransfer><feComposite in2=\"SourceGraphic\" operator=\"in\" /></filter>"
                        + "</defs></svg>");
    }

    @Test
    void hb24TwoFontElements() throws Exception {
        SiteId site = site(DUOTONE, null);
        GlobalStylesData.FontElements fonts = onSite(site, () -> data().iframeFontElements(SITE_URL));
        assertThat(fonts.merged())
                .isEqualTo("<style class=\"wp-fonts-local\">\n@font-face{font-family:\"QW Duo\";font-style:normal;"
                        + "font-weight:400;font-display:fallback;src:url('" + THEMES
                        + "qwgs-duotone/assets/fonts/qw-duo.woff2') format('woff2');}\n</style>\n");
        assertThat(fonts.variations())
                .isEqualTo("<style class=\"wp-fonts-local\">\n@font-face{font-family:\"QW Alt\";font-style:normal;"
                        + "font-weight:700;font-display:fallback;src:url('" + THEMES
                        + "qwgs-duotone/assets/fonts/qw-alt.woff2') format('woff2');}\n</style>\n");
        // a theme whose only variation family has no faces prints neither element
        SiteId rest = site(REST, null);
        assertThat(onSite(rest, () -> data().iframeFontElements(SITE_URL)))
                .isEqualTo(new GlobalStylesData.FontElements("", ""));
    }

    @Test
    void hb41PartialLabels() throws Exception {
        SiteId site = site(REST, null);
        ResolvedStyles styles = Styles.current(site);
        assertThat(styles.blockStylePartials())
                .isEqualTo(Map.of(
                        "core/group",
                        List.of(new BlockStyleLabel("card", "Card"), new BlockStyleLabel("band", "Band"))));
        assertThat(styles.blockStyleRegistry())
                .isEqualTo(Map.of("core/list", List.of("qwrest-check"), "core/group", List.of("card", "band")));
        assertThat(styles.hasBlockStyle("core/list", "qwrest-check")).isTrue();
        assertThat(styles.hasBlockStyle("core/group", "band")).isTrue();
        assertThat(styles.hasBlockStyle("core/group", "qwrest-check")).isFalse();
        assertThat(styles.hasBlockStyle("core/quote", "card")).isFalse();
        // a theme without partials registers none
        assertThat(Styles.current(site(DUOTONE, null)).blockStylePartials()).isEmpty();
    }

    @Test
    void hasBlockStyleDoesNotCopy() throws Exception {
        ResolvedStyles styles = Styles.current(site(REST, null));
        ThreadMXBean threads = (ThreadMXBean) ManagementFactory.getThreadMXBean();
        long thread = Thread.currentThread().threadId();
        // warm up, then count what the calls allocate: a copy of the registry per call would take megabytes
        for (int i = 0; i < 10_000; i++) {
            styles.hasBlockStyle("core/group", "band");
        }
        long before = threads.getThreadAllocatedBytes(thread);
        int found = 0;
        for (int i = 0; i < 100_000; i++) {
            if (styles.hasBlockStyle("core/group", i % 2 == 0 ? "band" : "nosuch")) {
                found++;
            }
        }
        long allocated = threads.getThreadAllocatedBytes(thread) - before;
        assertThat(found).isEqualTo(50_000);
        assertThat(allocated).isLessThan(1_000_000);
    }

    @Test
    void readsWriteNothing() throws Exception {
        SiteId site = site(REST, LINKS_USER);
        SiteId bare = TestData.site(dataSource, DUOTONE);
        String counts = "select (select count(*) from qw_post) + 1000000 * (select count(*) from qw_term)"
                + " + 1000 * (select count(*) from qw_term_assignment)";
        long before = Jdbc.count(dataSource, counts);
        long[] modified = new long[2];
        modified[0] = Jdbc.count(
                dataSource,
                "select count(*) from qw_post where modified_at > created_at and site_id = ?",
                site.value());
        for (SiteId each : List.of(site, bare)) {
            onSite(each, () -> {
                GlobalStylesData data = data();
                data.resolved();
                data.themeFileLinks(withStyles(data.themeStyles().styles()), SITE_URL);
                data.editorGlobalStyles(SITE_URL);
                data.editorDuotone();
                data.iframeFontElements(SITE_URL);
                ResolvedStyles styles = bean(GlobalStyles.class).current();
                styles.editorEntries(SITE_URL);
                styles.blockStylePartials();
                styles.hasBlockStyle("core/group", "card");
                styles.variationFontFaces(SITE_URL);
                return null;
            });
        }
        assertThat(Jdbc.count(dataSource, counts)).isEqualTo(before);
        modified[1] = Jdbc.count(
                dataSource,
                "select count(*) from qw_post where modified_at > created_at and site_id = ?",
                site.value());
        assertThat(modified[1]).isEqualTo(modified[0]);
    }

    @Test
    void eachSiteGetsItsOwnData() throws Exception {
        SiteId rest = site(REST, EDITOR_USER);
        SiteId duotone = site(DUOTONE, null);
        for (int round = 0; round < 2; round++) {
            assertThat(onSite(
                            rest,
                            () -> data().editorGlobalStyles(SITE_URL).get(3).css()))
                    .isEqualTo("p{margin:0}");
            assertThat(onSite(
                            duotone,
                            () -> data().editorGlobalStyles(SITE_URL).get(3).css()))
                    .isEmpty();
            assertThat(onSite(rest, () -> data().editorDuotone().css()))
                    .contains("qw-user")
                    .doesNotContain("qwSea");
            assertThat(onSite(duotone, () -> data().editorDuotone().css()))
                    .contains("qwSea")
                    .doesNotContain("qw-user");
            assertThat(onSite(rest, () -> data().iframeFontElements(SITE_URL).merged()))
                    .isEmpty();
            assertThat(onSite(duotone, () -> data().iframeFontElements(SITE_URL).merged()))
                    .contains("QW Duo");
            assertThat(onSite(rest, () -> bean(GlobalStyles.class).current().blockStylePartials()))
                    .containsKey("core/group");
            assertThat(onSite(duotone, () -> bean(GlobalStyles.class).current().blockStylePartials()))
                    .isEmpty();
            assertThat(onSite(
                            rest,
                            () -> data().themeFileLinks(
                                            withStyles(data().themeStyles().styles()), SITE_URL)))
                    .hasSize(1);
            assertThat(onSite(
                            duotone,
                            () -> data().themeFileLinks(
                                            withStyles(data().themeStyles().styles()), SITE_URL)))
                    .isEmpty();
        }
    }
}
