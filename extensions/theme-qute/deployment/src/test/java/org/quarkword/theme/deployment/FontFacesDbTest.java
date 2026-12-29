package org.quarkword.theme.deployment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import com.fasterxml.jackson.databind.node.IntNode;
import com.fasterxml.jackson.databind.node.TextNode;
import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.test.QuarkusExtensionTest;
import io.quarkus.test.common.http.TestHTTPResource;
import jakarta.inject.Inject;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Stream;
import org.jboss.shrinkwrap.api.asset.StringAsset;
import org.jboss.shrinkwrap.api.spec.JavaArchive;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.core.PostId;
import org.quarkword.globalstyles.runtime.GlobalStylesResolver;
import org.quarkword.globalstyles.runtime.ResolutionLog;
import org.quarkword.media.Media;
import org.quarkword.multisite.Sites;
import org.quarkword.persistence.SiteScope;
import org.quarkword.persistence.runtime.OptionWrites;
import org.quarkword.security.SystemIdentity;
import org.quarkword.theme.PageContext;
import org.quarkword.theme.runtime.head.FontFacesStyle;

/**
 * The font faces' element ({@code <style class="wp-fonts-local">}) on each kind of page, on both databases, where and
 * as WordPress 7.1 prints it: at {@code wp_head} 50 on a block theme's canvas (after the block-level settings' rules,
 * before the site icon), on a block theme's page printed by a Qute template and on a classic theme's page with a
 * {@code theme.json} (on the REST API link's line when no canonical or shortlink line comes between them), from the
 * font families of the site's merged settings: the theme's, then those of the user's styles (a selected style
 * variation), with no de-duplication; theme files resolved to the child theme's file when it has one, else the
 * parent's, without a version. WordPress strips tags from the faces before printing them, so a theme source holding
 * {@code </style><script>} prints without them and cannot end the element; a face without a source is left out with a
 * notice, logged once per build of the site's front styles.
 *
 * <p>The themes are QuarkWord's own: {@code qwvarblock} (a block theme whose {@code theme.json} declares the families
 * {@code Qw Sans} (two faces), {@code Qw Mono} (one face whose sources are a URL, a {@code data:} URL, a theme file
 * and a URL with a query string) and {@code System} (no face), and whose style variation {@code 01-dark.json} adds
 * {@code Qw Serif}), its child {@code qwvarchild} (holding one of the parent's font files), {@code qwvarclassic} (a
 * classic Qute theme with the same {@code theme.json}), {@code qwvarhostile} (a family whose sources try to close the
 * element) and {@code qwvarnosrc}, built here from {@code qwvarblock} with a family one of whose faces has no source.
 * Each expectation is WordPress 7.1.3's page for the PHP twins of these themes with the same request, every stylesheet
 * linked and no site icon; the host and the posts' ids are this test's own.
 */
class FontFacesDbTest {

    static final String OPEN = "<style class=\"wp-fonts-local\">\n";
    static final String CLOSE = "\n</style>\n";

    /** The theme {@code qwvarnosrc}'s {@code theme.json}: a family whose second face has no source. */
    static final String NOSRC_THEME_JSON = "{\n\t\"version\": 3,\n\t\"settings\": {\n\t\t\"typography\": {"
            + " \"fontFamilies\": [\n\t\t\t{ \"name\": \"Qw Plain\", \"slug\": \"qw-plain\", \"fontFamily\": \"\\\"Qw"
            + " Plain\\\", sans-serif\", \"fontFace\": [\n\t\t\t\t{ \"fontFamily\": \"Qw Plain\", \"fontWeight\":"
            + " \"400\", \"src\": [ \"file:./assets/fonts/qw-sans.woff2\" ] },\n\t\t\t\t{ \"fontFamily\": \"Qw"
            + " Plain\", \"fontWeight\": \"700\" }\n\t\t\t] }\n\t\t] }\n\t}\n}\n";

    static final String NOSRC_STYLE = "/*\nTheme Name: QW Var No Src\nText Domain: qwvarnosrc\nVersion: 1.0\n*/\n";

    /** The user styles of the theme's style variation {@code 01-dark.json}, as selecting it writes them. */
    static final String DARK = "{\"version\":3,\"isGlobalStylesUserThemeJSON\":true,\"settings\":{\"color\":"
            + "{\"palette\":[{\"slug\":\"base\",\"color\":\"#000000\",\"name\":\"Base\"},"
            + "{\"slug\":\"contrast\",\"color\":\"#eeeeee\",\"name\":\"Contrast\"}]},"
            + "\"typography\":{\"fontFamilies\":[{\"name\":\"Qw Serif\",\"slug\":\"qw-serif\","
            + "\"fontFamily\":\"\\\"Qw Serif\\\", serif\",\"fontFace\":[{\"fontFamily\":\"Qw Serif\","
            + "\"fontWeight\":\"400\",\"src\":[\"file:./assets/fonts/qw-serif.woff2\"]}]}]}},"
            + "\"styles\":{\"color\":{\"background\":\"var:preset|color|base\"},"
            + "\"typography\":{\"fontFamily\":\"var:preset|font-family|qw-serif\"}}}";

    /** One paragraph without a style. */
    static final String PLAIN = "<!-- wp:paragraph -->\n<p>Plain</p>\n<!-- /wp:paragraph -->";

    /** A group with block-level settings: its preset rules print in the head, before the font faces. */
    static final String SETTINGS = "<!-- wp:group {\"settings\":{\"color\":{\"palette\":{\"custom\":[{\"slug\":\"x\","
            + "\"color\":\"#123456\",\"name\":\"X\"}]}}}} -->\n<div class=\"wp-block-group\"><!-- wp:paragraph -->\n"
            + "<p>Settings</p>\n<!-- /wp:paragraph --></div>\n<!-- /wp:group -->";

    /** The block-level settings' rules of {@link #SETTINGS}, under WordPress's hash of its settings. */
    static final String SETTINGS_STYLE = "<style>.wp-settings-b962f966df6d1a3c47f245dc1acc0b19 :root{--wp--preset--"
            + "color--x: #123456;}:where(.wp-settings-b962f966df6d1a3c47f245dc1acc0b19 :root).has-x-color{color: var("
            + "--wp--preset--color--x) !important;}:where(.wp-settings-b962f966df6d1a3c47f245dc1acc0b19 :root).has-x-b"
            + "ackground-color{background-color: var(--wp--preset--color--x) !important;}:where(.wp-settings-b962f966"
            + "df6d1a3c47f245dc1acc0b19 :root).has-x-border-color{border-color: var(--wp--preset--color--x) !important"
            + ";}</style>\n";

    @RegisterExtension
    static final QuarkusExtensionTest app = ThemeApp.with(
                    FontFacesDbTest::themes,
                    FontFacesDbTest.class,
                    PageSites.class,
                    Jdbc.class,
                    RawHttp.class,
                    VarBlockTypes.class,
                    VarBlockTypes.Types.class,
                    VarBlockTypes.BoxRenderer.class,
                    VarBlockTypes.BoxedRenderer.class)
            .overrideConfigKey("quarkword.theme.default", "qwvarblock")
            .overrideConfigKey("quarkword.theme.inline-styles-limit", "0")
            .setLogRecordPredicate(record -> record.getLoggerName().equals(ResolutionLog.class.getName())
                    && record.getMessage().contains("Font src must be"))
            .assertLogRecords(records -> {
                // one notice per build of the site's front styles: the first page, then the page after the site's
                // styles were resolved again; the pages in between read the kept front styles
                assertThat(records).hasSize(2);
                assertThat(records)
                        .allSatisfy(record -> assertThat(record.getMessage())
                                .contains(", theme qwvarnosrc, pages of http://qwvarnosrc-")
                                .endsWith(": Font src must be a non-empty string or an array of strings."));
            });

    static void themes(JavaArchive jar) {
        PageSites.theme(jar, "qwvarblock", Map.of());
        PageSites.theme(jar, "qwvarchild", Map.of());
        PageSites.theme(jar, "qwvarclassic", Map.of());
        PageSites.theme(jar, "qwvarhostile", Map.of());
        Path root = Path.of(PageSites.JAR_THEMES + "qwvarblock");
        Map<String, String> replaced = Map.of("style.css", NOSRC_STYLE, "theme.json", NOSRC_THEME_JSON);
        try (Stream<Path> files = Files.walk(root)) {
            files.filter(Files::isRegularFile)
                    .map(file -> root.relativize(file).toString())
                    .filter(file -> !replaced.containsKey(file))
                    .forEach(file ->
                            jar.addAsResource(root.resolve(file).toFile(), PageSites.THEMES + "qwvarnosrc/" + file));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        replaced.forEach(
                (path, text) -> jar.addAsResource(new StringAsset(text), PageSites.THEMES + "qwvarnosrc/" + path));
    }

    // ---- the faces, as WordPress printed them for the twins (the host is the site's)

    /** The folder of a theme's font files under {@code h}. */
    private static String fonts(String h, String theme) {
        return h + "/wp-content/themes/" + theme + "/assets/fonts/";
    }

    /** {@code Qw Sans}'s first face: its two theme files, the woff2 before the ttf. */
    private static String sans(String woff2, String ttf) {
        return "@font-face{font-family:\"Qw Sans\";font-style:normal;font-weight:200 800;font-display:swap;src:url('"
                + woff2 + "qw-sans.woff2') format('woff2'), url('" + ttf + "qw-sans.ttf') format('truetype');"
                + "unicode-range:U+0000-00FF, U+0131;}";
    }

    /** {@code Qw Sans}'s italic face: {@code bogus} display as fallback, the zero size adjustment left out. */
    private static String sansItalic(String folder) {
        return "@font-face{font-family:\"Qw Sans\";font-style:italic;font-weight:400;font-display:fallback;src:url('"
                + folder + "qw-sans-italic.woff2') format('woff2');font-variation-settings:'wght' 400;"
                + "font-stretch:normal;ascent-override:90%;}";
    }

    /** {@code Qw Mono}'s face: the {@code data:} URL first, then by format; the query-string source left out. */
    private static String mono(String folder) {
        return "@font-face{font-family:QwMono;font-style:normal;font-weight:400;font-display:fallback;src:"
                + "url(data:font/woff2;base64,AAAA), url('https://cdn.example/qwmono.woff') format('woff'), url('"
                + folder + "qwmono.otf') format('opentype');}";
    }

    /** The element of a theme with {@code qwvarblock}'s {@code theme.json}, its files in {@code theme}'s folder. */
    static String themeFonts(String h, String theme) {
        String folder = fonts(h, theme);
        return OPEN + sans(folder, folder) + "\n" + sansItalic(folder) + "\n" + mono(folder) + CLOSE;
    }

    /** The element of {@code qwvarhostile}: the tags in its sources stripped. */
    static String hostileFonts(String h) {
        String folder = fonts(h, "qwvarhostile");
        return OPEN + "@font-face{font-family:\"Qw Bad\";font-style:normal;font-weight:700;font-display:fallback;"
                + "src:url('" + folder + "x.woff2') format('woff2'), url('" + folder + "z.woff') format('woff');}"
                + CLOSE;
    }

    private static String restLink(String h) {
        return "<link rel=\"https://api.w.org/\" href=\"" + h + "/wp-json/\" />";
    }

    private static String shortlink(String h, PostId id) {
        return "<link rel='shortlink' href='" + h + "/?p=" + id.value() + "' />\n";
    }

    // ---- the tests

    @Test
    void hb28CanvasPrintsTheElementAtHeadFifty() throws Exception {
        PageSites.Site site = sites().site("qwvarblock");
        String h = site.home;
        PostId settings = site.post("settings", "Settings", SETTINGS);
        String page = page(site, "/2026/01/05/settings/");
        // after the shortlink and the block-level settings' rules, the last item of the head
        assertThat(page).contains(shortlink(h, settings) + SETTINGS_STYLE + themeFonts(h, "qwvarblock") + "</head>\n");
        assertThat(count(page, OPEN)).isEqualTo(1);
        // before the site icon
        site.option("site_icon", IntNode.valueOf((int) site.image));
        String withIcon = page(site, "/2026/01/05/settings/");
        String icon = "<link rel=\"icon\" href=\"";
        assertThat(withIcon).contains(SETTINGS_STYLE + themeFonts(h, "qwvarblock") + icon);
        assertThat(withIcon.indexOf(icon)).isGreaterThan(withIcon.indexOf(OPEN));
    }

    @Test
    void hb22QutePageAndClassicPrintIt() throws Exception {
        // a block theme's page printed by a Qute template: in its head, after the shortlink
        PageSites.Site block = sites().site("qwvarblock");
        PostId contact = block.post("contact", "Contact", PLAIN);
        Jdbc.update(dataSource, "update qw_post set type = 'page' where id = ?", contact.value());
        assertThat(page(block, "/contact/"))
                .contains(shortlink(block.home, contact) + themeFonts(block.home, "qwvarblock") + "</head>\n");
        // a classic theme with a theme.json: on its single page after the shortlink, on its front page on the line
        // of the REST API link
        PageSites.Site classic = sites().site("qwvarclassic");
        String h = classic.home;
        PostId plain = classic.post("plain", "Plain", PLAIN);
        assertThat(page(classic, "/2026/01/05/plain/"))
                .contains(shortlink(h, plain) + themeFonts(h, "qwvarclassic") + "</head>\n");
        String front = page(classic, "/");
        assertThat(front).contains(restLink(h) + themeFonts(h, "qwvarclassic"));
        assertThat(front.indexOf(OPEN)).isLessThan(front.indexOf("</head>"));
    }

    @Test
    void hb26DeclarationOrder() throws Exception {
        // font-family, font-style, font-weight, font-display, then the face's own keys in their order; an unknown
        // display reads as fallback; a value PHP reads as empty and a key that is no property are left out
        PageSites.Site site = sites().site("qwvarblock");
        String folder = fonts(site.home, "qwvarblock");
        assertThat(page(site, "/"))
                .contains(
                        "\n@font-face{font-family:\"Qw Sans\";font-style:italic;font-weight:400;font-display:fallback;"
                                + "src:url('" + folder
                                + "qw-sans-italic.woff2') format('woff2');font-variation-settings:'wght'"
                                + " 400;font-stretch:normal;ascent-override:90%;}\n")
                .doesNotContain("size-adjust")
                .doesNotContain("notAProperty");
    }

    @Test
    void hb27SourceOrderAndQueryStringDropped() throws Exception {
        PageSites.Site site = sites().site("qwvarblock");
        assertThat(page(site, "/"))
                .contains("src:url(data:font/woff2;base64,AAAA), url('https://cdn.example/qwmono.woff') format('woff'),"
                        + " url('" + fonts(site.home, "qwvarblock") + "qwmono.otf') format('opentype');}\n</style>\n")
                .doesNotContain("qwmono.woff2");
    }

    @Test
    void hb25ChildFileResolvesToTheChild() throws Exception {
        // the child holds qw-sans.woff2 only: that file is the child's, every other one the parent's, no version
        PageSites.Site site = sites().site("qwvarblock");
        site.option("stylesheet", TextNode.valueOf("qwvarchild"));
        String h = site.home;
        String child = fonts(h, "qwvarchild");
        String parent = fonts(h, "qwvarblock");
        assertThat(page(site, "/"))
                .contains(restLink(h) + OPEN + sans(child, parent) + "\n" + sansItalic(parent) + "\n" + mono(parent)
                        + CLOSE + "</head>\n");
    }

    @Test
    void hb23SelectedVariationAddsItsFamiliesAfterTheTheme() throws Exception {
        // the selected variation's family comes from the user's styles, after every family of the theme
        PageSites.Site site = sites().site("qwvarblock");
        String h = site.home;
        selectDark(site);
        PostId plain = site.post("plain", "Plain", PLAIN);
        String folder = fonts(h, "qwvarblock");
        String serif = "@font-face{font-family:\"Qw Serif\";font-style:normal;font-weight:400;font-display:fallback;"
                + "src:url('" + folder + "qw-serif.woff2') format('woff2');}";
        String expected = themeFonts(h, "qwvarblock").replace(CLOSE, "\n" + serif + CLOSE);
        assertThat(page(site, "/2026/01/05/plain/")).contains(shortlink(h, plain) + expected + "</head>\n");
    }

    @Test
    void fontsFollowEachSitesStyles() throws Exception {
        // two sites, each page with its own theme's faces; a theme switch and a selected variation show on the next
        // page
        PageSites.Site block = sites().site("qwvarblock");
        PageSites.Site hostile = sites().site("qwvarhostile");
        for (int round = 0; round < 2; round++) {
            String blockPage = page(block, "/");
            assertThat(blockPage).contains(themeFonts(block.home, "qwvarblock")).doesNotContain("Qw Bad");
            String hostilePage = page(hostile, "/");
            assertThat(hostilePage).contains(hostileFonts(hostile.home)).doesNotContain("Qw Sans");
        }
        selectDark(block);
        assertThat(page(block, "/")).contains("font-family:\"Qw Serif\"");
        assertThat(page(hostile, "/")).doesNotContain("Qw Serif");
        hostile.option("stylesheet", TextNode.valueOf("qwvarblock"));
        hostile.option("template", TextNode.valueOf("qwvarblock"));
        assertThat(page(hostile, "/"))
                .contains(themeFonts(hostile.home, "qwvarblock"))
                .doesNotContain("Qw Bad")
                .doesNotContain("Qw Serif");
        assertThat(page(block, "/")).contains("font-family:\"Qw Serif\"");
    }

    @Test
    void droppedFacesWarnOncePerVersion() throws Exception {
        // the face without a source is left out with WordPress's notice, logged once per build of the front styles
        // (checked when the application stops); the other face prints
        PageSites.Site site = sites().site("qwvarnosrc");
        String expected = OPEN + "@font-face{font-family:\"Qw Plain\";font-style:normal;font-weight:400;"
                + "font-display:fallback;src:url('" + fonts(site.home, "qwvarnosrc")
                + "qw-sans.woff2') format('woff2');}"
                + CLOSE;
        for (int i = 0; i < 3; i++) {
            assertThat(page(site, "/")).contains(restLink(site.home) + expected + "</head>\n");
        }
        resolver.drop(site.id);
        for (int i = 0; i < 2; i++) {
            assertThat(page(site, "/")).contains(expected);
        }
    }

    @Test
    void hostileFontSourceCannotCloseTheElement() throws Exception {
        PageSites.Site site = sites().site("qwvarhostile");
        String page = assertTimeoutPreemptively(Duration.ofSeconds(10), () -> page(site, "/"));
        // the tags in the sources are stripped as WordPress strips them: the element ends where it should
        assertThat(page).contains(restLink(site.home) + hostileFonts(site.home) + "</head>\n");
        assertThat(count(page, "</style")).isEqualTo(count(page, "<style"));
        assertThat(page).doesNotContain("alert(5)").doesNotContain("</STYLE");
    }

    @Test
    void outsideARequestNothingPrints() throws Exception {
        AtomicReference<Object> answer = new AtomicReference<>();
        Thread thread = new Thread(() -> {
            try {
                answer.set(fontFaces.head(new PageContext(null, null, null, null, null, "http://example.org")));
            } catch (Throwable t) {
                answer.set(t);
            }
        });
        thread.start();
        thread.join();
        assertThat(answer.get()).isEqualTo("");
    }

    // ---- helpers

    /** The site's user styles become the dark style variation's, and its styles are resolved again. */
    private void selectDark(PageSites.Site site) {
        int updated = Jdbc.update(
                dataSource,
                "update qw_post set content = ? where site_id = ? and type = 'wp_global_styles' and id in (select"
                        + " a.post_id from qw_term_assignment a join qw_term t on t.id = a.term_id where t.taxonomy"
                        + " = 'wp_theme' and t.name = ?)",
                DARK,
                site.id.value(),
                "qwvarblock");
        assertThat(updated).isEqualTo(1);
        resolver.drop(site.id);
    }

    private static String page(PageSites.Site site, String path) throws Exception {
        RawHttp.Answer answer = site.get(path, "");
        assertThat(answer.status()).isEqualTo(200);
        return answer.text();
    }

    private static int count(String text, String part) {
        int n = 0;
        for (int at = text.indexOf(part); at >= 0; at = text.indexOf(part, at + 1)) {
            n++;
        }
        return n;
    }

    // ---- the fixture

    @TestHTTPResource("/")
    URL server;

    @Inject
    @DataSource("quarkword")
    AgroalDataSource dataSource;

    @Inject
    Sites sites;

    @Inject
    SiteScope scope;

    @Inject
    OptionWrites options;

    @Inject
    SystemIdentity system;

    @Inject
    Media media;

    @Inject
    GlobalStylesResolver resolver;

    @Inject
    FontFacesStyle fontFaces;

    private PageSites sites() {
        return new PageSites(server, dataSource, sites, scope, options, system, media);
    }
}
