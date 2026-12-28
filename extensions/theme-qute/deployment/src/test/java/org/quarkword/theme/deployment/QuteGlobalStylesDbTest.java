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
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import org.jboss.shrinkwrap.api.asset.StringAsset;
import org.jboss.shrinkwrap.api.spec.JavaArchive;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.media.Media;
import org.quarkword.multisite.Sites;
import org.quarkword.persistence.SiteScope;
import org.quarkword.persistence.runtime.OptionWrites;
import org.quarkword.security.SystemIdentity;
import org.quarkword.theme.PageContext;
import org.quarkword.theme.ThemeRegistry;
import org.quarkword.theme.runtime.styles.BlockCanvasStyles;

/**
 * The global styles of a block theme's page printed by a Qute template, on both databases, as WordPress prints them for
 * a PHP template: its head runs before the content renders, so the {@code global-styles} element after the block
 * library holds the stylesheet with the theme's root custom CSS and no item of the blocks the content renders later
 * (no core block item, no custom properties of the duotone presets they use); the custom CSS of those blocks prints
 * among the late styles of the footer, after the element it depends on. Blocks the shell renders above {@code {head}}
 * count as WordPress's blocks rendered before its head: their styles, their block items, the duotone presets they used
 * and their stored support styles print in the head. A shell that never prints its head queues none of the head's
 * styles, as a PHP template that never calls {@code wp_head()}. With empty global styles the custom CSS prints nothing
 * and the other late styles keep their places.
 *
 * <p>The themes are QuarkWord's own: {@code qwgshybrid} (the {@code theme.json} of {@code qwgscanvas}: a palette, a
 * duotone preset, root custom CSS, a paragraph colour and heading custom CSS; a Qute single template rendering a group
 * with custom CSS around a paragraph, a heading and an image with the duotone preset) and {@code qwgshybridtop} (the
 * same {@code theme.json}; a shell rendering a heading and the duotone image above {@code {head}}, and a single
 * template rendering the group with custom CSS); {@code qwgshybridnohead} is {@code qwgshybrid} with a shell that
 * never prints its head, and {@code qwgshybridall} is {@code qwgshybridtop} with a shell rendering the group too above
 * {@code {head}}. Each expected head and footer is WordPress's for the same theme files
 * (their PHP twins: a PHP template shaped as the shell, rendering the same block markup at the same places), rows and
 * request with every stylesheet linked (an inline budget of 0, as the application is configured here) and no site
 * icon, its {@code global-styles} element written as its digest line (the page printed here is digested the same
 * way); every other byte is compared. The host and the post's id are this test's own.
 */
class QuteGlobalStylesDbTest {

    static final String SINGLE = "/2026/01/05/first-post/";

    /** After {@code <head>}: the shell's charset line and the tab before the head. */
    static final String MARKER = "<head>\n\t<meta charset=\"UTF-8\" />\n\t";

    /** WordPress's element on the {@code qwgshybrid} single post: the stylesheet only. */
    static final String HYBRID_DIGEST = "<!-- global-styles-inline-css 10943 "
            + "55c5d16f00f81e3f57da2702050a489ad9c38ad89caf3941eb62b1a9a78594cc -->\n";

    /** WordPress's element on the {@code qwgshybridtop} single post: the heading's item and the duotone preset too. */
    static final String TOP_DIGEST = "<!-- global-styles-inline-css 11054 "
            + "a19d062afd8e7c98ea1e02b040e3d0ec3e70fe1b21bc2d16fcf5c4ea0455b732 -->\n";

    static final String CUSTOM_CSS = "<style id=\"wp-block-custom-css-inline-css\">\n"
            + ":root :where(.wp-custom-css-f143b79b){color:red}\n"
            + "/*# sourceURL=wp-block-custom-css-inline-css */\n</style>\n";

    static final String DUOTONE_RULE = ".wp-duotone-qwgs-ink.wp-block-image img, .wp-duotone-qwgs-ink.wp-block-image"
            + " .components-placeholder{filter:var(--wp--preset--duotone--qwgs-ink);}";

    static final String SVG = "<svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 0 0\" width=\"0\" height=\"0\""
            + " focusable=\"false\" role=\"none\" style=\"visibility: hidden; position: absolute; left: -9999px;"
            + " overflow: hidden;\" ><defs><filter id=\"wp-duotone-qwgs-ink\"><feColorMatrix"
            + " color-interpolation-filters=\"sRGB\" type=\"matrix\" values=\" .299 .587 .114 0 0 .299 .587 .114 0 0"
            + " .299 .587 .114 0 0 .299 .587 .114 0 0 \" /><feComponentTransfer color-interpolation-filters=\"sRGB\""
            + " ><feFuncR type=\"table\" tableValues=\"0.062745098039216 0.94117647058824\" /><feFuncG type=\"table\""
            + " tableValues=\"0.062745098039216 0.94117647058824\" /><feFuncB type=\"table\""
            + " tableValues=\"0.062745098039216 0.94117647058824\" /><feFuncA type=\"table\" tableValues=\"1 1\" />"
            + "</feComponentTransfer><feComposite in2=\"SourceGraphic\" operator=\"in\" /></filter></defs></svg>";

    /** The header of {@code qwgshybridnohead}: {@code qwgshybrid} with a shell that never prints its head. */
    static final String NOHEAD_STYLE =
            "/*\nTheme Name: QWGS Hybrid No Head\nText Domain: qwgshybridnohead\nVersion: 1.0\n*/\n"
                    + "body { margin: 0; }\n";

    /** The built-in shell without {@code {head}}. */
    static final String NOHEAD_SHELL =
            "<!DOCTYPE html>\n<html {lang}>\n<head>\n\t<meta charset=\"{charset}\" />\n\t</head>\n"
                    + "\n<body class=\"{bodyClass}\">\n{bodyOpen}\n{body}\n{footer}</body>\n</html>\n";

    /** The header of {@code qwgshybridfoot}: {@code qwgshybrid} with a shell rendering blocks after its footer. */
    static final String FOOT_STYLE = "/*\nTheme Name: QWGS Hybrid Foot\nText Domain: qwgshybridfoot\nVersion: 1.0\n*/\n"
            + "body { margin: 0; }\n";

    /**
     * The built-in shell rendering, after {@code {footer}}, a separator, a quote, an image with the core duotone preset
     * {@code dark-grayscale} and a group with a constrained layout (a stored block-support style).
     */
    static final String FOOT_SHELL = "<!DOCTYPE html>\n<html {lang}>\n<head>\n\t<meta charset=\"{charset}\" />\n"
            + "\t{head}</head>\n\n<body class=\"{bodyClass}\">\n{bodyOpen}\n{body}\n{footer}{blocks:render('"
            + "<!-- wp:separator -->\n<hr class=\"wp-block-separator has-alpha-channel-opacity\"/>\n"
            + "<!-- /wp:separator -->\n<!-- wp:quote -->\n"
            + "<blockquote class=\"wp-block-quote\"><!-- wp:paragraph -->\n<p>Late</p>\n<!-- /wp:paragraph -->"
            + "</blockquote>\n<!-- /wp:quote -->\n"
            + "<!-- wp:image {\"style\":{\"color\":{\"duotone\":\"var:preset|duotone|dark-grayscale\"}}} -->\n"
            + "<figure class=\"wp-block-image\"><img src=\"/qwgs-late.png\" alt=\"\"/></figure>\n"
            + "<!-- /wp:image -->\n"
            + "<!-- wp:group {\"layout\":{\"type\":\"constrained\",\"contentSize\":\"500px\"}} -->\n"
            + "<div class=\"wp-block-group\"><!-- wp:paragraph -->\n<p>Boxed late</p>\n"
            + "<!-- /wp:paragraph --></div>\n<!-- /wp:group -->')}</body>\n</html>\n";

    /** What WordPress prints of the blocks {@link #FOOT_SHELL} renders after its footer: their markup only. */
    static final String FOOT_AFTER = "\n<hr class=\"wp-block-separator has-alpha-channel-opacity\"/>\n\n\n<blockquote"
            + " class=\"wp-block-quote is-layout-flow wp-block-quote-is-layout-flow\">\n<p"
            + " class=\"wp-block-paragraph\">Late</p>\n</blockquote>\n\n\n<figure class=\"wp-block-image"
            + " wp-duotone-dark-grayscale\"><img src=\"/qwgs-late.png\" alt=\"\"/></figure>\n\n\n<div"
            + " class=\"wp-block-group is-layout-constrained wp-container-core-group-is-layout-c1359bfd"
            + " wp-block-group-is-layout-constrained\">\n<p class=\"wp-block-paragraph\">Boxed late</p>\n</div>\n";

    /** The header of {@code qwgshybridnofoot}: {@code qwgshybrid} with a shell that never prints its footer. */
    static final String NOFOOT_STYLE =
            "/*\nTheme Name: QWGS Hybrid No Foot\nText Domain: qwgshybridnofoot\nVersion: 1.0\n*/\n"
                    + "body { margin: 0; }\n";

    /** The built-in shell without {@code {footer}}. */
    static final String NOFOOT_SHELL = "<!DOCTYPE html>\n<html {lang}>\n<head>\n\t<meta charset=\"{charset}\" />\n"
            + "\t{head}</head>\n\n<body class=\"{bodyClass}\">\n{bodyOpen}\n{body}\n</body>\n</html>\n";

    /** The header of {@code qwgshybridall}: {@code qwgshybridtop} with every block rendered above the head. */
    static final String ALL_STYLE =
            "/*\nTheme Name: QWGS Hybrid All\nText Domain: qwgshybridall\nVersion: 1.0\n*/\nbody { margin: 0; }\n";

    /** The declaration of {@code qwgshybridall}: its own style. */
    static final String ALL_DECLARATION =
            "{\"version\":1,\"styles\":[{\"handle\":\"qwgshybridall-style\",\"src\":\"style.css\",\"path\":true}]}\n";

    /** The shell rendering a heading, the duotone image and a group with custom CSS above its head. */
    static final String ALL_SHELL = "<!DOCTYPE html>\n<html {lang}>\n{blocks:render('<!-- wp:heading -->\n"
            + "<h2 class=\"wp-block-heading\">Above</h2>\n<!-- /wp:heading -->\n"
            + "<!-- wp:image {\"style\":{\"color\":{\"duotone\":\"var:preset|duotone|qwgs-ink\"}}} -->\n"
            + "<figure class=\"wp-block-image\"><img src=\"/qwgs.png\" alt=\"\"/></figure>\n<!-- /wp:image -->\n"
            + "<!-- wp:group {\"style\":{\"css\":\"color:red\"}} -->\n"
            + "<div class=\"wp-block-group\"><!-- wp:paragraph -->\n<p>Boxed</p>\n<!-- /wp:paragraph --></div>\n"
            + "<!-- /wp:group -->')}\n<head>\n\t<meta charset=\"{charset}\" />\n"
            + "\t{head}</head>\n\n<body class=\"{bodyClass}\">\n{bodyOpen}\n{body}\n{footer}</body>\n</html>\n";

    /** WordPress's element when the paragraph and the heading render above the head: both block items, the duotone. */
    static final String ALL_DIGEST = "<!-- global-styles-inline-css 11087 "
            + "f8db788616f6c9f4476eddfaa2553653b103036e49d2d912a31f2d2c516d13ec -->\n";

    static final String SOURCE_URL = "\n/*# sourceURL=global-styles-inline-css */\n</style>";

    @RegisterExtension
    static final QuarkusExtensionTest app = ThemeApp.with(
                    jar -> {
                        PageSites.theme(jar, "qwgshybrid", Map.of());
                        PageSites.theme(jar, "qwgshybridtop", Map.of());
                        PageSites.theme(jar, "qwcanvas", Map.of());
                        themeAs(
                                jar,
                                "qwgshybridtop",
                                "qwgshybridall",
                                Map.of(
                                        "style.css",
                                        ALL_STYLE,
                                        "quarkword-theme.json",
                                        ALL_DECLARATION,
                                        "qute/document.html",
                                        ALL_SHELL,
                                        "qute/single.html",
                                        "<p>Below</p>\n"));
                        themeAs(
                                jar,
                                "qwgshybrid",
                                "qwgshybridnohead",
                                Map.of("style.css", NOHEAD_STYLE, "qute/document.html", NOHEAD_SHELL));
                        themeAs(
                                jar,
                                "qwgshybrid",
                                "qwgshybridfoot",
                                Map.of("style.css", FOOT_STYLE, "qute/document.html", FOOT_SHELL));
                        themeAs(
                                jar,
                                "qwgshybrid",
                                "qwgshybridnofoot",
                                Map.of("style.css", NOFOOT_STYLE, "qute/document.html", NOFOOT_SHELL));
                    },
                    QuteGlobalStylesDbTest.class,
                    CanvasGlobalStylesDbTest.SwitchablePageGlobalStyles.class,
                    GlobalStylesDigests.class,
                    HeadLines.class,
                    PageSites.class,
                    Jdbc.class,
                    RawHttp.class)
            .overrideConfigKey("quarkword.theme.default", "qwgshybrid")
            .overrideConfigKey("quarkword.theme.inline-styles-limit", "0");

    // ---- the printed lines, as WordPress printed them

    static String theme(String h, String theme) {
        return "<link rel='stylesheet' id='" + theme + "-style-css' href='" + h + "/wp-content/themes/" + theme
                + "/style.css?ver=1.0' media='all' />\n";
    }

    static String supports(String css) {
        return "<style id=\"core-block-supports-inline-css\">\n" + css
                + "\n/*# sourceURL=core-block-supports-inline-css */\n</style>\n";
    }

    /** The footer from the speculation rules to the end of the page, {@code late} before {@code </body>}. */
    static String footer(String theme, String late) {
        return "<script type=\"speculationrules\">\n{\"prefetch\":[{\"source\":\"document\",\"where\":{\"and\":["
                + "{\"href_matches\":\"/*\"},{\"not\":{\"href_matches\":[\"/wp-*.php\",\"/wp-admin/*\","
                + "\"/wp-content/uploads/*\",\"/wp-content/*\",\"/wp-content/plugins/*\",\"/wp-content/themes/" + theme
                + "/*\",\"/*\\\\?(.+)\"]}},{\"not\":{\"selector_matches\":\"a[rel~=\\\"nofollow\\\"]\"}},{\"not\":"
                + "{\"selector_matches\":\".no-prefetch, .no-prefetch a\"}}]},\"eagerness\":\"conservative\"}]}\n"
                + "</script>\n" + late + "</body>\n</html>\n";
    }

    /** The head of the {@code qwgshybrid} single post. */
    static String hybridHead(PageSites.Site site) {
        String h = site.home;
        return HeadLines.ROBOTS
                + HeadLines.AUTO
                + HeadLines.library(h)
                + HYBRID_DIGEST
                + theme(h, "qwgshybrid")
                + HeadLines.singleLinks(site);
    }

    // ---- the tests

    @Test
    void hb30GlobalStylesPrintsInTheHead() throws Exception {
        PageSites.Site site = sites().site("qwgshybrid");
        RawHttp.Answer page = site.get(SINGLE, "");
        assertThat(page.status()).isEqualTo(200);
        assertThat(head(page)).isEqualTo(hybridHead(site));
        // one element, in the head
        String text = page.text();
        assertThat(text.indexOf("<style id=\"global-styles-inline-css\">"))
                .isPositive()
                .isLessThan(text.indexOf("</head>"))
                .isEqualTo(text.lastIndexOf("<style id=\"global-styles-inline-css\">"));
    }

    @Test
    void hb30QutePageHasNoCoreBlockItems() throws Exception {
        // the paragraph and the heading render in the content, after the head: their block items (the paragraph's
        // colour, the heading's custom CSS) print nowhere; the stylesheet ends with the theme's root custom CSS
        PageSites.Site site = sites().site("qwgshybrid");
        String text = site.get(SINGLE, "").text();
        assertThat(text)
                .contains("<p class=\"wp-block-paragraph\">Boxed</p>", "<h2 class=\"wp-block-heading\">Hybrid</h2>")
                .doesNotContain("#010203", "color:olive");
        assertThat(element(text)).endsWith("!important;}body{--qwgs-root:1}" + SOURCE_URL);
    }

    @Test
    void hb30NoDuotoneAppendOnQutePages() throws Exception {
        // the image uses the duotone preset (its class and its filter in the footer), yet no custom property of the
        // preset is appended to the global styles, and its stored block rule prints nowhere
        PageSites.Site site = sites().site("qwgshybrid");
        RawHttp.Answer page = site.get(SINGLE, "");
        String text = page.text();
        assertThat(text).contains("<figure class=\"wp-block-image wp-duotone-qwgs-ink\">", SVG);
        assertThat(text).doesNotContain(":root{--wp--preset--duotone", "core-block-supports");
        assertThat(element(text)).doesNotContain("duotone--qwgs-ink:url(");
    }

    @Test
    void tc40CustomCssPrintsInTheFooter() throws Exception {
        // the group's custom CSS was queued while the content rendered, after the head: it prints first among the
        // late styles, after the global styles the head printed, then the block styles in the order they were queued
        PageSites.Site site = sites().site("qwgshybrid");
        String h = site.home;
        RawHttp.Answer page = site.get(SINGLE, "");
        assertThat(page.status()).isEqualTo(200);
        assertThat(tail(page))
                .isEqualTo(footer(
                        "qwgshybrid",
                        SVG
                                + CUSTOM_CSS
                                + HeadLines.block(h, "paragraph")
                                + HeadLines.block(h, "group")
                                + HeadLines.block(h, "heading")
                                + HeadLines.block(h, "image")));
        String text = GlobalStylesDigests.digested(page.text());
        assertThat(text.indexOf(HYBRID_DIGEST)).isPositive().isLessThan(text.indexOf(CUSTOM_CSS));
        assertThat(text.indexOf("</head>")).isLessThan(text.indexOf(CUSTOM_CSS));
    }

    @Test
    void blocksRenderedAboveTheHead() throws Exception {
        // the shell renders a heading and the duotone image above its head: as WordPress's blocks rendered before its
        // head, their styles, the heading's block item, the duotone preset's custom properties and the image's stored
        // duotone rule print in the head; the template's group, rendered after the head, keeps the late shape
        PageSites.Site site = sites().site("qwgshybridtop");
        String h = site.home;
        RawHttp.Answer page = site.get(SINGLE, "");
        assertThat(page.status()).isEqualTo(200);
        String text = page.text();
        assertThat(text.indexOf("<h2 class=\"wp-block-heading\">Above</h2>")).isBetween(0, text.indexOf("<head>"));
        assertThat(head(page))
                .isEqualTo(HeadLines.ROBOTS
                        + HeadLines.AUTO
                        + HeadLines.block(h, "heading")
                        + HeadLines.block(h, "image")
                        + HeadLines.library(h)
                        + TOP_DIGEST
                        + supports(DUOTONE_RULE)
                        + theme(h, "qwgshybridtop")
                        + HeadLines.singleLinks(site));
        assertThat(element(text))
                .endsWith("!important;}body{--qwgs-root:1}\n:root :where(.wp-block-heading){color:olive}\n"
                        + ":root{--wp--preset--duotone--qwgs-ink:url(#wp-duotone-qwgs-ink);}" + SOURCE_URL);
        assertThat(tail(page))
                .isEqualTo(footer(
                        "qwgshybridtop",
                        SVG + CUSTOM_CSS + HeadLines.block(h, "paragraph") + HeadLines.block(h, "group")));
    }

    @Test
    void customCssRenderedAboveTheHeadPrintsAfterGlobalStyles() throws Exception {
        // the group with custom CSS renders above the head too: its custom CSS prints in the head, right after the
        // global styles it depends on and before the stored support styles; nothing is left for the late styles
        PageSites.Site site = sites().site("qwgshybridall");
        String h = site.home;
        RawHttp.Answer page = site.get(SINGLE, "");
        assertThat(page.status()).isEqualTo(200);
        assertThat(head(page))
                .isEqualTo(HeadLines.ROBOTS
                        + HeadLines.AUTO
                        + HeadLines.block(h, "heading")
                        + HeadLines.block(h, "image")
                        + HeadLines.block(h, "paragraph")
                        + HeadLines.block(h, "group")
                        + HeadLines.library(h)
                        + ALL_DIGEST
                        + CUSTOM_CSS
                        + supports(DUOTONE_RULE)
                        + theme(h, "qwgshybridall")
                        + HeadLines.singleLinks(site));
        assertThat(tail(page)).isEqualTo(footer("qwgshybridall", SVG));
    }

    @Test
    void outsideARequestTheQuteHeadIsEmpty() throws Exception {
        // a thread with no request and no render: noting the head does nothing and its styles are empty, nothing is
        // thrown
        PageContext page = new PageContext(null, null, null, null, registry.active(), "http://example.org");
        assertThat(page.blockTheme()).isTrue();
        assertThat(page.canvas()).isFalse();
        ExecutorService thread = Executors.newSingleThreadExecutor();
        try {
            thread.submit(() -> canvasStyles.headReached(page)).get(10, TimeUnit.SECONDS);
            assertThat(thread.submit(() -> canvasStyles.slotHead(page)).get(10, TimeUnit.SECONDS))
                    .isEmpty();
        } finally {
            thread.shutdownNow();
        }
    }

    @Test
    void ha57EmptyGlobalStylesKeepTheOtherLateStyles() throws Exception {
        // global styles whose items are empty register no global-styles handle: the custom CSS, which depends on it,
        // prints nothing, and every other late style still prints in its place
        PageSites.Site site = sites().site("qwgshybrid");
        String h = site.home;
        RawHttp.Answer page = site.get(SINGLE, "x-global-styles: empty\r\n");
        assertThat(page.status()).isEqualTo(200);
        assertThat(head(page))
                .isEqualTo(HeadLines.ROBOTS
                        + HeadLines.AUTO
                        + HeadLines.library(h)
                        + theme(h, "qwgshybrid")
                        + HeadLines.singleLinks(site));
        assertThat(tail(page))
                .isEqualTo(footer(
                        "qwgshybrid",
                        SVG
                                + HeadLines.block(h, "paragraph")
                                + HeadLines.block(h, "group")
                                + HeadLines.block(h, "heading")
                                + HeadLines.block(h, "image")));
        assertThat(page.text()).doesNotContain("global-styles-inline-css", "wp-block-custom-css");
    }

    @Test
    void shellWithoutHeadLeavesEveryStyleLate() throws Exception {
        // a shell that never prints its head, as a PHP template that never calls wp_head(): the head's hooks queue
        // nothing (no block library, no global styles, no theme style), so the custom CSS, whose dependency is not
        // registered, prints nothing, and the block styles print as late styles
        PageSites.Site site = sites().site("qwgshybridnohead");
        String h = site.home;
        RawHttp.Answer page = site.get(SINGLE, "");
        assertThat(page.status()).isEqualTo(200);
        assertThat(page.text())
                .startsWith("<!DOCTYPE html>\n<html lang=\"en-US\">\n<head>\n\t<meta charset=\"UTF-8\" />\n"
                        + "\t</head>\n");
        assertThat(tail(page))
                .isEqualTo(footer(
                        "qwgshybridnohead",
                        SVG
                                + HeadLines.block(h, "paragraph")
                                + HeadLines.block(h, "group")
                                + HeadLines.block(h, "heading")
                                + HeadLines.block(h, "image")));
        assertThat(page.text()).doesNotContain("global-styles", "wp-block-custom-css", "wp-block-library");
    }

    @Test
    void blocksRenderedAfterTheFooterPrintNothing() throws Exception {
        // the shell renders blocks after its footer, after WordPress's footer ran: their styles, stored block-support
        // rules, duotone presets and SVG filters print nowhere; only their markup is in the page
        PageSites.Site site = sites().site("qwgshybridfoot");
        String h = site.home;
        RawHttp.Answer page = site.get(SINGLE, "");
        assertThat(page.status()).isEqualTo(200);
        assertThat(head(page)).isEqualTo(headOf(site, "qwgshybridfoot"));
        assertThat(tail(page))
                .isEqualTo(footer(
                        "qwgshybridfoot",
                        SVG
                                + CUSTOM_CSS
                                + HeadLines.block(h, "paragraph")
                                + HeadLines.block(h, "group")
                                + HeadLines.block(h, "heading")
                                + HeadLines.block(h, "image")
                                + FOOT_AFTER));
        assertThat(page.text())
                .doesNotContain(
                        "wp-block-separator-css", "wp-block-quote-css", "duotone--dark-grayscale", "c1359bfd >");
    }

    @Test
    void shellWithoutFooterPrintsNoLateStyles() throws Exception {
        // a shell that never prints its footer, as a PHP template that never calls wp_footer(): the head is the
        // head's, and none of the body's late styles, custom CSS or duotone filters prints
        PageSites.Site site = sites().site("qwgshybridnofoot");
        RawHttp.Answer page = site.get(SINGLE, "");
        assertThat(page.status()).isEqualTo(200);
        assertThat(head(page)).isEqualTo(headOf(site, "qwgshybridnofoot"));
        assertThat(page.text())
                .endsWith("<figure class=\"wp-block-image wp-duotone-qwgs-ink\"><img src=\"/qwgs.png\" alt=\"\"/>"
                        + "</figure>\n\n\n</body>\n</html>\n")
                .doesNotContain("wp-block-custom-css", "wp-block-paragraph-css", "<svg", "speculationrules");
    }

    /** The head of a {@code qwgshybrid} variant's single post, its theme style from the variant's folder. */
    static String headOf(PageSites.Site site, String folder) {
        String h = site.home;
        return HeadLines.ROBOTS
                + HeadLines.AUTO
                + HeadLines.library(h)
                + HYBRID_DIGEST
                + "<link rel='stylesheet' id='qwgshybrid-style-css' href='" + h + "/wp-content/themes/" + folder
                + "/style.css?ver=1.0' media='all' />\n"
                + HeadLines.singleLinks(site);
    }

    // ---- helpers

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
        return GlobalStylesDigests.digested(PageSites.head(answer, MARKER));
    }

    /** The page from its speculation rules to its end. */
    static String tail(RawHttp.Answer answer) {
        String text = answer.text();
        int start = text.indexOf("<script type=\"speculationrules\">");
        assertThat(start).isPositive();
        return text.substring(start);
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
    ThemeRegistry registry;

    @Inject
    BlockCanvasStyles canvasStyles;

    private PageSites sites() {
        return new PageSites(server, dataSource, sites, scope, options, system, media);
    }
}
