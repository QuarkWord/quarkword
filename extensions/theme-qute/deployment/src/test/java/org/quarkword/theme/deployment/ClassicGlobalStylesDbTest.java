package org.quarkword.theme.deployment;

import static org.assertj.core.api.Assertions.assertThat;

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
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.jboss.shrinkwrap.api.asset.StringAsset;
import org.jboss.shrinkwrap.api.spec.JavaArchive;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.core.PostId;
import org.quarkword.globalstyles.runtime.GlobalStylesResolver;
import org.quarkword.media.Media;
import org.quarkword.multisite.Sites;
import org.quarkword.persistence.SiteScope;
import org.quarkword.persistence.runtime.OptionWrites;
import org.quarkword.security.SystemIdentity;
import org.quarkword.testing.wporacle.StyleElementDigest;

/**
 * The global styles of a classic theme's page, on both databases, as WordPress 7.1's hoist leaves them: the
 * {@code global-styles} element takes the place of the global styles placeholder, between the blank lines after the
 * classic theme styles and before the theme's styles. Its items are those WordPress writes when the footer starts: the
 * stylesheet without the root custom CSS of the user's styles, then the block items of the blocks whose styles were
 * queued by then (a block rendered after the footer adds none, and its style prints nowhere). The custom properties of
 * the duotone presets the blocks used stay in {@code core-block-supports-duotone} on a classic theme, with or without
 * a {@code theme.json} (the user's presets included); the blocks' custom CSS, which depends on the global styles,
 * prints before {@code </head>} with the other late styles. A block theme without a {@code theme.json} appends those
 * custom properties to its {@code global-styles} element instead and prints no {@code core-block-supports-duotone}.
 *
 * <p>The themes are QuarkWord's own: {@code qwgsclassic} (a classic Qute theme without a {@code theme.json}, supporting
 * the block styles and declaring a two-colour palette; its index renders a group with custom CSS around a paragraph and
 * an image with the duotone preset {@code qwgs-ink}, its single template the same group, a heading and the image),
 * {@code qwgsclassicfoot} ({@code qwgsclassic} whose shell renders a heading after its footer), {@code qwgsclassicjson}
 * ({@code qwgsclassic} with a {@code theme.json} of its own that only names its version) and {@code qwgsnojson}
 * (a block theme without a {@code theme.json} whose index template renders a paragraph and two images with duotone
 * presets, the user's {@code qwgs-ink} and the core {@code dark-grayscale}); {@code qwvarhybrid} ({@code qwvarclassic}
 * with a single block template printing the post's content, so its single posts are block canvases of a classic theme)
 * and {@code qwvarhybridnofoot} ({@code qwvarhybrid} whose shell prints no footer) have no user styles. On a classic
 * theme's block canvas the variation styles and the blocks' custom CSS print at the end of the head, and a shell
 * without a footer keeps every style of the canvas, as WordPress's canvas template always runs its footer. Each
 * {@code qwgs*} site has the same user global styles:
 * the duotone preset {@code qwgs-ink}, root custom CSS, custom CSS for headings and a paragraph colour. Each expected
 * head is WordPress's for the same theme files (their PHP twins print the same block markup at the same places), user
 * styles, rows and request with every stylesheet linked (an inline budget of 0, as the application is configured here)
 * and no site icon, its {@code global-styles} element written as its digest line (the page printed here is digested
 * the same way); every other byte is compared. The host and the post's id are this test's own.
 */
class ClassicGlobalStylesDbTest {

    static final String SINGLE = "/2026/01/05/first-post/";

    /** The user global styles of every site, as the site's global styles post holds them. */
    static final String USER_STYLES = "{\"version\":3,\"isGlobalStylesUserThemeJSON\":true,\"settings\":{\"color\":"
            + "{\"duotone\":[{\"name\":\"Ink\",\"slug\":\"qwgs-ink\",\"colors\":[\"#101010\",\"#f0f0f0\"]}]}},"
            + "\"styles\":{\"css\":\"body{--qwgs-user:1}\",\"blocks\":{\"core/heading\":{\"css\":\"color:olive\"},"
            + "\"core/paragraph\":{\"color\":{\"text\":\"#010203\"}}}}}";

    /** WordPress's element on the {@code qwgsclassic} front page: the stylesheet and the paragraph's item. */
    static final String FRONT_DIGEST = "<!-- global-styles-inline-css 10021 "
            + "3e996ca257a98881640d97e3857c72463a8770609feb6893f7bfe058054a1fce -->\n";

    /** WordPress's element on the {@code qwgsclassic} single post: the heading's item too. */
    static final String SINGLE_DIGEST = "<!-- global-styles-inline-css 10066 "
            + "efb839596bad5f1333bf04f53261436ff234448bc97d1890e89761565d25054f -->\n";

    /** WordPress's element on the {@code qwgsclassicjson} single post: the stylesheet of a theme with a theme.json. */
    static final String JSON_SINGLE_DIGEST = "<!-- global-styles-inline-css 10995 "
            + "5ef8a63ce4bc63c43318d628fe295b67922e168255554e7c64b107105432e4a9 -->\n";

    /** WordPress's element on the {@code qwgsnojson} front page: the stylesheet, its items and the duotone presets. */
    static final String NOJSON_DIGEST = "<!-- global-styles-inline-css 10497 "
            + "f88efc86e7085598356863f8d323d0c8785f5f66e5f4f827421c26ca6073d23d -->\n";

    static final String HEADING_ITEM = ":root :where(.wp-block-heading){color:olive}";

    static final String PARAGRAPH_ITEM = ":root :where(p){color: #010203;}";

    static final String DUOTONE_ROOT = ":root{--wp--preset--duotone--qwgs-ink:url(#wp-duotone-qwgs-ink);}";

    static final String DUOTONE_STYLE = "<style id=\"core-block-supports-duotone-inline-css\">\n" + DUOTONE_ROOT + "\n"
            + QuteGlobalStylesDbTest.DUOTONE_RULE + "\n/*# sourceURL=core-block-supports-duotone-inline-css */\n"
            + "</style>\n";

    static final String FRONT_TITLE = "<title>Test &#8211; Just another test site</title>\n";

    /** The header of {@code qwgsclassicfoot}. */
    static final String FOOT_STYLE =
            "/*\nTheme Name: QWGS Classic Foot\nText Domain: qwgsclassicfoot\nVersion: 1.0\n*/\n"
                    + "body { margin: 0; }\n";

    /** The header of {@code qwgsclassicjson}. */
    static final String JSON_STYLE =
            "/*\nTheme Name: QWGS Classic JSON\nText Domain: qwgsclassicjson\nVersion: 1.0\n*/\n"
                    + "body { margin: 0; }\n";

    /** The header of {@code qwgsclassicnofoot}. */
    static final String NOFOOT_STYLE =
            "/*\nTheme Name: QWGS Classic No Foot\nText Domain: qwgsclassicnofoot\nVersion: 1.0\n*/\n"
                    + "body { margin: 0; }\n";

    /** The start of the shell of {@code qwgsclassic}, up to its body. */
    static final String SHELL_START = "<!DOCTYPE html>\n<html {lang}>\n<head>\n<meta charset=\"{charset}\">\n"
            + "{head}</head>\n<body class=\"{bodyClass}\">\n{bodyOpen}<header class=\"site-header\"><p"
            + " class=\"site-title\">QWGS Classic</p></header>\n";

    /**
     * The shell of {@code qwgsclassic} rendering, after its footer, a heading, an image with the core duotone preset
     * {@code dark-grayscale} and a group with a constrained layout (a stored block-support style).
     */
    static final String FOOT_SHELL = SHELL_START + "{body}{footer}{blocks:render('<!-- wp:heading -->\n"
            + "<h2 class=\"wp-block-heading\">Below</h2>\n<!-- /wp:heading -->\n"
            + "<!-- wp:image {\"style\":{\"color\":{\"duotone\":\"var:preset|duotone|dark-grayscale\"}}} -->\n"
            + "<figure class=\"wp-block-image\"><img src=\"/qwgs-late.png\" alt=\"\"/></figure>\n<!-- /wp:image -->\n"
            + "<!-- wp:group {\"layout\":{\"type\":\"constrained\",\"contentSize\":\"500px\"}} -->\n"
            + "<div class=\"wp-block-group\"><!-- wp:paragraph -->\n<p>Boxed late</p>\n<!-- /wp:paragraph --></div>\n"
            + "<!-- /wp:group -->')}</body>\n</html>\n";

    /** What WordPress prints of the blocks {@link #FOOT_SHELL} renders after its footer: their markup only. */
    static final String FOOT_AFTER = "\n<h2 class=\"wp-block-heading\">Below</h2>\n\n\n<figure class=\"wp-block-image"
            + " wp-duotone-dark-grayscale\"><img src=\"/qwgs-late.png\" alt=\"\"/></figure>\n\n\n<div"
            + " class=\"wp-block-group\"><div class=\"wp-block-group__inner-container is-layout-constrained"
            + " wp-container-core-group-is-layout-c1359bfd wp-block-group-is-layout-constrained\">\n<p"
            + " class=\"wp-block-paragraph\">Boxed late</p>\n</div></div>\n";

    /** The shell of {@code qwgsclassic} without {@code {footer}}. */
    static final String NOFOOT_SHELL = SHELL_START + "{body}</body>\n</html>\n";

    /** The header of {@code qwvarhybrid}. */
    static final String HYBRID_STYLE =
            "/*\nTheme Name: QW Var Hybrid\nText Domain: qwvarhybrid\nVersion: 1.0\n*/\nbody { margin: 0; }\n";

    /** The header of {@code qwvarhybridnofoot}. */
    static final String HYBRID_NOFOOT_STYLE = "/*\nTheme Name: QW Var Hybrid No Foot\nText Domain: qwvarhybridnofoot\n"
            + "Version: 1.0\n*/\nbody { margin: 0; }\n";

    /** {@code qwvarclassic}'s declaration with its style under the handle {@code qwvarhybrid-style}. */
    static final String HYBRID_DECLARATION = "{\"version\":1,\"supports\":[[\"title-tag\"],[\"wp-block-styles\"]],"
            + "\"styles\":[{\"handle\":\"qwvarhybrid-style\",\"src\":\"style.css\",\"path\":true}],"
            + "\"blockStyles\":[{\"block\":\"qw/box\",\"name\":\"qw-boxy\",\"label\":\"Boxy\",\"inlineStyle\":"
            + "\".is-style-qw-boxy{outline:1px solid red}\"},{\"block\":\"qw/boxed\",\"name\":\"qw-boxed-x\","
            + "\"label\":\"Boxed X\",\"inlineStyle\":\".is-style-qw-boxed-x{outline:2px solid blue}\"},{\"block\":"
            + "\"core/paragraph\",\"name\":\"qw-inline\",\"label\":\"Inline\",\"inlineStyle\":"
            + "\".is-style-qw-inline{color:teal}\"}]}\n";

    /** The single template of {@code qwvarhybrid}: the post's content. */
    static final String HYBRID_SINGLE = "<!-- wp:post-content /-->\n";

    /** The shell of {@code qwvarclassic} without {@code {footer}}. */
    static final String HYBRID_NOFOOT_SHELL = "<!DOCTYPE html>\n<html {lang}>\n<head>\n<meta charset=\"{charset}\">\n"
            + "{head}</head>\n<body class=\"{bodyClass}\">\n{bodyOpen}<header class=\"site-header\"><p"
            + " class=\"site-title\">QW Var Classic</p></header>\n{body}</body>\n</html>\n";

    /** A {@code qw-card} group with custom CSS: the page's only variation instance. */
    static final String HYBRID_FIRST =
            "<!-- wp:group {\"className\":\"is-style-qw-card\",\"style\":{\"css\":\"color:red\"}} -->\n"
                    + "<div class=\"wp-block-group is-style-qw-card\"><!-- wp:paragraph -->\n"
                    + "<p>Card with custom CSS</p>\n<!-- /wp:paragraph --></div>\n<!-- /wp:group -->";

    /** A group with custom CSS and no variation. */
    static final String HYBRID_CSS = "<!-- wp:group {\"style\":{\"css\":\"color:red\"}} -->\n"
            + "<div class=\"wp-block-group\"><!-- wp:paragraph -->\n<p>Boxed</p>\n<!-- /wp:paragraph --></div>\n"
            + "<!-- /wp:group -->";

    /** One paragraph without a style. */
    static final String HYBRID_PLAIN = "<!-- wp:paragraph -->\n<p>Plain</p>\n<!-- /wp:paragraph -->";

    /** WordPress's {@code global-styles} element on {@code qwvarhybrid}'s pages. */
    static final String HYBRID_GLOBAL = "<!-- global-styles-inline-css 12631 "
            + "68f237a1f55488bea752d5076e23b30b1f95cb45e1aca45898390d7c6e74f0c3 -->\n";

    /** WordPress's variation element on {@code qwvarhybrid}'s page of {@link #HYBRID_FIRST}: one instance. */
    static final String HYBRID_FIRST_VARIATIONS = "<!-- block-style-variation-styles-inline-css 1345 "
            + "261e2f192149666fa766381180dc7fa117bb35f1e443f63964e1ea3b9753bc64 -->\n";

    /** The paragraph's declared style, on the paragraph's own handle. */
    static final String PARAGRAPH_CSS = "<style id=\"wp-block-paragraph-inline-css\">\n"
            + ".is-style-qw-inline{color:teal}\n/*# sourceURL=wp-block-paragraph-inline-css */\n</style>\n";

    /** The declared block styles whose generated handle nobody registers, in the library's extra element. */
    static final String HYBRID_EXTRA = "<style id=\"wp-block-library-inline-css-extra\">\n"
            + ".is-style-qw-boxy{outline:1px solid red}\n.is-style-qw-boxed-x{outline:2px solid blue}\n"
            + "/*# sourceURL=wp-block-library-inline-css */\n</style>\n";

    @RegisterExtension
    static final QuarkusExtensionTest app = ThemeApp.with(
                    jar -> {
                        PageSites.theme(jar, "qwgsclassic", Map.of());
                        PageSites.theme(jar, "qwgsnojson", Map.of());
                        themeAs(
                                jar,
                                "qwgsclassic",
                                "qwgsclassicfoot",
                                Map.of("style.css", FOOT_STYLE, "qute/document.html", FOOT_SHELL));
                        themeAs(
                                jar,
                                "qwgsclassic",
                                "qwgsclassicjson",
                                Map.of("style.css", JSON_STYLE, "theme.json", "{\n\t\"version\": 3\n}\n"));
                        themeAs(
                                jar,
                                "qwgsclassic",
                                "qwgsclassicnofoot",
                                Map.of("style.css", NOFOOT_STYLE, "qute/document.html", NOFOOT_SHELL));
                        themeAs(
                                jar,
                                "qwvarclassic",
                                "qwvarhybrid",
                                Map.of(
                                        "style.css",
                                        HYBRID_STYLE,
                                        "quarkword-theme.json",
                                        HYBRID_DECLARATION,
                                        "templates/single.html",
                                        HYBRID_SINGLE));
                        themeAs(
                                jar,
                                "qwvarclassic",
                                "qwvarhybridnofoot",
                                Map.of(
                                        "style.css",
                                        HYBRID_NOFOOT_STYLE,
                                        "quarkword-theme.json",
                                        HYBRID_DECLARATION,
                                        "templates/single.html",
                                        HYBRID_SINGLE,
                                        "qute/document.html",
                                        HYBRID_NOFOOT_SHELL));
                    },
                    ClassicGlobalStylesDbTest.class,
                    GlobalStylesDigests.class,
                    HeadLines.class,
                    PageSites.class,
                    Jdbc.class,
                    RawHttp.class,
                    VarBlockTypes.class,
                    VarBlockTypes.Types.class,
                    VarBlockTypes.BoxRenderer.class,
                    VarBlockTypes.BoxedRenderer.class)
            .overrideConfigKey("quarkword.theme.default", "qwgsclassic")
            .overrideConfigKey("quarkword.theme.inline-styles-limit", "0");

    // ---- the printed lines, as WordPress printed them

    static String theme(String h, String folder) {
        return "<link rel='stylesheet' id='qwgsclassic-style-css' href='" + h + "/wp-content/themes/" + folder
                + "/style.css?ver=1.0' media='all' />\n";
    }

    /**
     * The head of a {@code qwgsclassic} page after the shell's charset line, from the title to the end; the classic
     * theme styles when the theme has no {@code theme.json}.
     */
    static String head(
            String h, String title, List<String> blocks, String digest, String folder, String links, boolean json) {
        StringBuilder out = new StringBuilder(title + HeadLines.ROBOTS + HeadLines.AUTO + HeadLines.library(h) + "\n");
        blocks.forEach(block -> out.append(HeadLines.block(h, block)));
        return out.append("\n")
                .append(json ? "" : HeadLines.classicThemeStyles(h))
                .append("\n")
                .append(digest)
                .append("\n")
                .append(theme(h, folder))
                .append(links)
                .append(QuteGlobalStylesDbTest.CUSTOM_CSS)
                .append(DUOTONE_STYLE)
                .append("\n")
                .toString();
    }

    static String singleHead(PageSites.Site site, String digest, String folder, boolean json) {
        return head(
                site.home,
                HeadLines.TITLE,
                List.of("heading", "image", "paragraph", "group"),
                digest,
                folder,
                HeadLines.singleLinks(site),
                json);
    }

    static String frontHead(PageSites.Site site, String folder) {
        return head(
                site.home,
                FRONT_TITLE,
                List.of("image", "paragraph", "group"),
                FRONT_DIGEST,
                folder,
                "<link rel=\"https://api.w.org/\" href=\"" + site.home + "/wp-json/\" />",
                false);
    }

    // ---- the tests

    @Test
    void tc41GlobalStylesTakesThePlaceholder() throws Exception {
        PageSites.Site site = site("qwgsclassic");
        String h = site.home;
        RawHttp.Answer page = site.get(SINGLE, "");
        assertThat(page.status()).isEqualTo(200);
        assertThat(head(page)).isEqualTo(singleHead(site, SINGLE_DIGEST, "qwgsclassic", false));
        // the blank line after the classic theme styles, the element, a blank line, the theme's styles
        assertThat(GlobalStylesDigests.digested(page.text()))
                .contains(HeadLines.classicThemeStyles(h) + "\n" + SINGLE_DIGEST + "\n" + theme(h, "qwgsclassic"));
        String text = page.text();
        assertThat(text.indexOf("<style id=\"global-styles-inline-css\">"))
                .isPositive()
                .isLessThan(text.indexOf("</head>"))
                .isEqualTo(text.lastIndexOf("<style id=\"global-styles-inline-css\">"));
    }

    @Test
    void hb31ItemsOfTheBlocksTheBodyRendered() throws Exception {
        PageSites.Site site = site("qwgsclassic");
        // the single post renders a heading: the heading's item follows the stylesheet, before the paragraph's
        String single = element(site.get(SINGLE, "").text());
        assertThat(single).endsWith("\n" + HEADING_ITEM + "\n" + PARAGRAPH_ITEM + QuteGlobalStylesDbTest.SOURCE_URL);
        // the front page renders none: no heading item
        RawHttp.Answer front = site.get("/", "");
        assertThat(front.status()).isEqualTo(200);
        assertThat(head(front)).isEqualTo(frontHead(site, "qwgsclassic"));
        assertThat(element(front.text()))
                .doesNotContain(HEADING_ITEM)
                .endsWith("}\n" + PARAGRAPH_ITEM + QuteGlobalStylesDbTest.SOURCE_URL);
    }

    @Test
    void hb33ClassicHasNoRootCustomCss() throws Exception {
        // the user's root custom CSS is not printed on a classic theme's page, neither in the element nor elsewhere
        PageSites.Site site = site("qwgsclassic");
        for (String path : List.of("/", SINGLE)) {
            String text = site.get(path, "").text();
            assertThat(element(text)).as(path).contains(PARAGRAPH_ITEM);
            assertThat(text).as(path).doesNotContain("--qwgs-user");
        }
    }

    @Test
    void tc44DuotoneStaysInItsOwnElement() throws Exception {
        // the user's duotone preset is read on a classic theme without a theme.json: its custom properties print in
        // core-block-supports-duotone only, never appended to the global styles
        PageSites.Site site = site("qwgsclassic");
        for (String path : List.of("/", SINGLE)) {
            String text = site.get(path, "").text();
            assertThat(text).as(path).contains("<figure class=\"wp-block-image wp-duotone-qwgs-ink\">", DUOTONE_STYLE);
            assertThat(text.indexOf(DUOTONE_ROOT)).as(path).isEqualTo(text.lastIndexOf(DUOTONE_ROOT));
            assertThat(element(text)).as(path).doesNotContain("--wp--preset--duotone--qwgs-ink:url(");
        }
    }

    @Test
    void tc44ClassicThemeWithThemeJsonKeepsDuotoneInItsOwnElement() throws Exception {
        // a classic theme with a theme.json: the whole stylesheet and the block items in the element, no classic theme
        // styles, the user's root custom CSS left out, the duotone preset's custom properties in
        // core-block-supports-duotone only
        PageSites.Site site = site("qwgsclassicjson");
        RawHttp.Answer page = site.get(SINGLE, "");
        assertThat(page.status()).isEqualTo(200);
        assertThat(head(page)).isEqualTo(singleHead(site, JSON_SINGLE_DIGEST, "qwgsclassicjson", true));
        String text = page.text();
        assertThat(text.indexOf(DUOTONE_ROOT)).isEqualTo(text.lastIndexOf(DUOTONE_ROOT));
        assertThat(element(text))
                .doesNotContain("--wp--preset--duotone--qwgs-ink:url(", "--qwgs-user")
                .endsWith("}\n" + HEADING_ITEM + "\n" + PARAGRAPH_ITEM + QuteGlobalStylesDbTest.SOURCE_URL);
    }

    @Test
    void hb31LateStylesKeepTheirOrder() throws Exception {
        // the group's custom CSS is queued before the paragraph, group, heading and image styles: those print in
        // block registry order after the library, the custom CSS after the global styles it depends on, before the
        // duotone styles and </head>
        PageSites.Site site = site("qwgsclassic");
        String h = site.home;
        String text = GlobalStylesDigests.digested(site.get(SINGLE, "").text());
        int headEnd = text.indexOf("</head>");
        int customCss = text.indexOf(QuteGlobalStylesDbTest.CUSTOM_CSS);
        assertThat(text.indexOf(HeadLines.block(h, "group"))).isPositive().isLessThan(text.indexOf(SINGLE_DIGEST));
        assertThat(text.indexOf(SINGLE_DIGEST)).isLessThan(customCss);
        assertThat(customCss).isLessThan(text.indexOf(DUOTONE_STYLE)).isLessThan(headEnd);
        assertThat(text.substring(0, headEnd))
                .endsWith(HeadLines.singleLinks(site) + QuteGlobalStylesDbTest.CUSTOM_CSS + DUOTONE_STYLE + "\n");
        assertThat(customCss).isEqualTo(text.lastIndexOf(QuteGlobalStylesDbTest.CUSTOM_CSS));
    }

    @Test
    void hb31BlocksAfterTheFooterAddNoItem() throws Exception {
        // the shell renders a heading, a duotone image and a group with a layout after its footer, after WordPress
        // wrote the global styles' items and printed its footer: the heading adds no item, and no style, stored
        // block-support rule, duotone preset or SVG filter of those blocks prints anywhere
        PageSites.Site site = site("qwgsclassicfoot");
        RawHttp.Answer page = site.get("/", "");
        assertThat(page.status()).isEqualTo(200);
        assertThat(head(page)).isEqualTo(frontHead(site, "qwgsclassicfoot"));
        String text = page.text();
        assertThat(text).doesNotContain(HEADING_ITEM, "wp-block-heading-css", "duotone--dark-grayscale", "c1359bfd >");
        assertThat(text).endsWith(QuteGlobalStylesDbTest.SVG + FOOT_AFTER + "</body>\n</html>\n");
    }

    @Test
    void classicShellWithoutFooterPrintsNoBodyStyles() throws Exception {
        // a shell that never prints its footer, as a template that never calls wp_footer(): none of the body's styles
        // prints (no block style, no global styles, no custom CSS, no duotone styles), only the head's own and the
        // blank lines where the placeholders stood
        PageSites.Site site = site("qwgsclassicnofoot");
        String h = site.home;
        RawHttp.Answer page = site.get(SINGLE, "");
        assertThat(page.status()).isEqualTo(200);
        assertThat(head(page))
                .isEqualTo(HeadLines.TITLE + HeadLines.ROBOTS + HeadLines.AUTO + HeadLines.library(h) + "\n"
                        + HeadLines.classicThemeStyles(h) + "\n" + "\n" + theme(h, "qwgsclassicnofoot")
                        + HeadLines.singleLinks(site));
        String text = page.text();
        assertThat(text)
                .endsWith("<figure class=\"wp-block-image wp-duotone-qwgs-ink\"><img src=\"/qwgs.png\" alt=\"\"/>"
                        + "</figure>\n\n</body>\n</html>\n")
                .doesNotContain("global-styles", "wp-block-custom-css", "duotone-inline-css", "<svg");
    }

    @Test
    void hb31ClassicCanvasPrintsVariationStylesAtTheHeadEnd() throws Exception {
        // a classic theme's block canvas: the variation styles and the blocks' custom CSS are queued at
        // wp_enqueue_scripts 1 once the canvas rendered, and wait for the global styles they depend on: they print at
        // the end of the head, after its own lines, the variation styles first
        PageSites.Site site = sites().site("qwvarhybrid");
        PostId first = site.post("styled", "Styled", HYBRID_FIRST);
        String text = hybridPage(site);
        assertThat(hybridHead(text))
                .isEqualTo(hybridHead(
                        site, "qwvarhybrid", first, "group", HYBRID_FIRST_VARIATIONS + customCss("2875f9e8")));
        assertThat(text)
                .contains("<div class=\"wp-block-group is-style-qw-card is-layout-flow wp-block-group-is-layout-flow"
                        + " is-style-qw-card--1 has-custom-css wp-custom-css-2875f9e8\">");
        // the custom CSS alone, at the same place
        PageSites.Site css = sites().site("qwvarhybrid");
        PostId boxed = css.post("styled", "Styled", HYBRID_CSS);
        assertThat(hybridHead(hybridPage(css)))
                .isEqualTo(hybridHead(css, "qwvarhybrid", boxed, "group", customCss("f143b79b")));
    }

    @Test
    void classicCanvasWithoutFooterKeepsItsStyles() throws Exception {
        // a classic theme's block canvas whose shell prints no footer: its block styles, global styles, variation
        // styles and custom CSS print as on the canvas whose shell prints it, as WordPress's canvas template always
        // runs its footer
        for (String theme : List.of("qwvarhybrid", "qwvarhybridnofoot")) {
            PageSites.Site site = sites().site(theme);
            PostId first = site.post("styled", "Styled", HYBRID_FIRST);
            assertThat(hybridHead(hybridPage(site)))
                    .as(theme)
                    .isEqualTo(
                            hybridHead(site, theme, first, "group", HYBRID_FIRST_VARIATIONS + customCss("2875f9e8")));
            PageSites.Site plain = sites().site(theme);
            PostId post = plain.post("styled", "Styled", HYBRID_PLAIN);
            assertThat(hybridHead(hybridPage(plain))).as(theme).isEqualTo(hybridHead(plain, theme, post, null, ""));
        }
    }

    @Test
    void tc44BlockThemeWithoutThemeJsonAppendsToGlobalStyles() throws Exception {
        // a block theme without a theme.json: the duotone presets the canvas used are appended to its global styles,
        // and no core-block-supports-duotone element prints
        PageSites.Site site = site("qwgsnojson");
        RawHttp.Answer page = site.get("/", "");
        assertThat(page.status()).isEqualTo(200);
        String text = page.text();
        assertThat(GlobalStylesDigests.digested(text)).contains(NOJSON_DIGEST);
        assertThat(element(text))
                .endsWith("body{--qwgs-user:1}\n" + PARAGRAPH_ITEM + "\n:root{--wp--preset--duotone--qwgs-ink:"
                        + "url(#wp-duotone-qwgs-ink);--wp--preset--duotone--dark-grayscale:"
                        + "url(#wp-duotone-dark-grayscale);}" + QuteGlobalStylesDbTest.SOURCE_URL);
        assertThat(text).doesNotContain("core-block-supports-duotone");
    }

    // ---- helpers

    /**
     * WordPress's head of {@code qwvarhybrid}'s single post {@code post} from the auto-sizes style to the end, on the
     * theme folder {@code folder}: the paragraph's style with its declared CSS, {@code block}'s style when not
     * {@code null}, the post content's, the block library and its extra element, the global styles, the skip link,
     * the theme's style, the links, then {@code late} and a line feed when it is not empty.
     */
    static String hybridHead(PageSites.Site site, String folder, PostId post, String block, String late) {
        String h = site.home;
        long id = post.value();
        return HeadLines.AUTO + HeadLines.block(h, "paragraph") + PARAGRAPH_CSS
                + (block == null ? "" : HeadLines.block(h, block)) + HeadLines.block(h, "post-content")
                + HeadLines.library(h) + "\n" + HYBRID_EXTRA + "\n\n" + HYBRID_GLOBAL + "\n" + HeadLines.skipLink(h)
                + "<link rel='stylesheet' id='qwvarhybrid-style-css' href='" + h + "/wp-content/themes/" + folder
                + "/style.css?ver=1.0' media='all' />\n"
                + "<link rel=\"https://api.w.org/\" href=\"" + h
                + "/wp-json/\" /><link rel=\"alternate\" title=\"JSON\""
                + " type=\"application/json\" href=\"" + h + "/wp-json/wp/v2/posts/" + id + "\" />"
                + "<link rel=\"canonical\" href=\"" + h + "/2026/01/05/styled/\" />\n"
                + "<link rel='shortlink' href='" + h + "/?p=" + id + "' />\n"
                + (late.isEmpty() ? "" : late + "\n");
    }

    /** The single post of {@code site}'s hybrid theme, its global styles and variation elements as digest lines. */
    static String hybridPage(PageSites.Site site) throws Exception {
        RawHttp.Answer answer = site.get("/2026/01/05/styled/", "");
        assertThat(answer.status()).isEqualTo(200);
        return StyleElementDigest.digest(
                GlobalStylesDigests.digested(answer.text()), "block-style-variation-styles-inline-css");
    }

    /** The head of a digested page from the auto-sizes style to {@code </head>}, without the font faces' element. */
    static String hybridHead(String page) {
        String head = page.substring(page.indexOf(HeadLines.AUTO), page.indexOf("</head>"));
        int start = head.indexOf("<style class=\"wp-fonts-local\">");
        if (start < 0) {
            return head;
        }
        int end = head.indexOf("</style>\n", start);
        return head.substring(0, start) + head.substring(end + "</style>\n".length());
    }

    static String customCss(String hash) {
        return "<style id=\"wp-block-custom-css-inline-css\">\n:root :where(.wp-custom-css-" + hash + "){color:red}\n"
                + "/*# sourceURL=wp-block-custom-css-inline-css */\n</style>\n";
    }

    /**
     * A new site on {@code theme} with the fixture and the user global styles: written past the services, as the PHP
     * twin writes them (the save filter of a user who may not write unfiltered HTML would take the custom CSS and the
     * duotone presets out), then the site's resolved styles dropped, as a save drops them.
     */
    private PageSites.Site site(String theme) throws Exception {
        PageSites.Site site = sites().site(theme);
        int updated = Jdbc.update(
                dataSource,
                "update qw_post set content = ? where site_id = ? and type = 'wp_global_styles' and id in (select"
                        + " a.post_id from qw_term_assignment a join qw_term t on t.id = a.term_id where t.taxonomy"
                        + " = 'wp_theme' and t.name = ?)",
                USER_STYLES,
                site.id.value(),
                theme);
        assertThat(updated).isEqualTo(1);
        resolver.drop(site.id);
        return site;
    }

    /** Adds the test theme {@code source} as the theme {@code target}, its files of {@code replaced} replaced. */
    static void themeAs(JavaArchive jar, String source, String target, Map<String, String> replaced) {
        Path root = Path.of(PageSites.JAR_THEMES + source);
        try (Stream<Path> files = Files.walk(root)) {
            files.filter(Files::isRegularFile)
                    .filter(file -> !replaced.containsKey(root.relativize(file).toString()))
                    .forEach(file ->
                            jar.addAsResource(file.toFile(), PageSites.THEMES + target + "/" + root.relativize(file)));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        replaced.forEach(
                (path, text) -> jar.addAsResource(new StringAsset(text), PageSites.THEMES + target + "/" + path));
    }

    /** The head after the shell's charset line, its {@code global-styles} element as its digest line. */
    static String head(RawHttp.Answer answer) {
        return GlobalStylesDigests.digested(PageSites.head(answer, HeadLines.CHARSET));
    }

    /** The page's {@code global-styles} element, from its start tag through its end tag. */
    static String element(String page) {
        int start = page.indexOf("<style id=\"global-styles-inline-css\">");
        assertThat(start).isPositive();
        return page.substring(start, page.indexOf("</style>", start) + "</style>".length());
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

    private PageSites sites() {
        return new PageSites(server, dataSource, sites, scope, options, system, media);
    }
}
