package org.quarkword.theme.deployment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.test.QuarkusExtensionTest;
import io.quarkus.test.common.http.TestHTTPResource;
import io.quarkus.vertx.http.runtime.CurrentVertxRequest;
import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Alternative;
import jakarta.inject.Inject;
import java.net.URL;
import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.logging.Level;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.globalstyles.FrontStyles;
import org.quarkword.globalstyles.PageGlobalStyles;
import org.quarkword.globalstyles.ThemeSourceFiles;
import org.quarkword.globalstyles.ThemeSourceSet;
import org.quarkword.globalstyles.runtime.ResolvedPageGlobalStyles;
import org.quarkword.globalstyles.runtime.ResolvedSiteStyles;
import org.quarkword.globalstyles.runtime.SiteResolution;
import org.quarkword.globalstyles.runtime.ThemeBundle;
import org.quarkword.lib.wpthemejson.UserDataLimits;
import org.quarkword.media.Media;
import org.quarkword.multisite.Sites;
import org.quarkword.persistence.SiteScope;
import org.quarkword.persistence.runtime.OptionWrites;
import org.quarkword.posts.SanitizeTitle;
import org.quarkword.security.SystemIdentity;
import org.quarkword.theme.runtime.styles.PageGlobalStylesItems;

/**
 * The global styles of a block theme's canvas page, on both databases, as WordPress prints them: the
 * {@code global-styles} element after the block library, its items (the stylesheet with the theme's root custom CSS at
 * its end, the block items of the core blocks whose styles the page queued, then the custom properties of the duotone
 * presets the blocks used), the block custom CSS after it whatever the order the blocks rendered in, values that
 * cannot end the element, and no element at all when the stylesheet is empty.
 *
 * <p>The themes are QuarkWord's own: {@code qwgscanvas} (a palette, a duotone preset, root custom CSS, a paragraph
 * colour and heading custom CSS in its {@code theme.json}; a front template with a paragraph and a duotone image, a
 * single template whose first block is a group with custom CSS) and {@code qwgshostile} (custom CSS holding a closing
 * style tag and a script, a duotone preset whose colours are a text holding a whole style element). Each expected head
 * and footer is WordPress's for the same theme files (their PHP twins), rows and request with every stylesheet linked
 * (an inline budget of 0, as the application is configured here) and no site icon, its {@code global-styles} element
 * written as its digest line (the page printed here is digested the same way); every other byte is compared. The
 * items' own text is checked where it is the themes' own input.
 */
class CanvasGlobalStylesDbTest {

    static final String SINGLE = "/2026/01/05/first-post/";

    /** WordPress's element on the {@code qwgscanvas} front page: no heading, the duotone preset used. */
    static final String FRONT_DIGEST = "<!-- global-styles-inline-css 11042 "
            + "c09b83a9bcfd53b8fc4769820cdd3b23123ae4285d732a5ed299ccd83e3abfc2 -->\n";

    /** WordPress's element on the {@code qwgscanvas} single post: the heading's item too. */
    static final String SINGLE_DIGEST = "<!-- global-styles-inline-css 11087 "
            + "f8db788616f6c9f4476eddfaa2553653b103036e49d2d912a31f2d2c516d13ec -->\n";

    /** WordPress's element on the {@code qwgshostile} front page. */
    static final String HOSTILE_DIGEST = "<!-- global-styles-inline-css 10436 "
            + "cc5feb2b3bdf3b53eae9e56e79be4ce6c34c4b8130fbb48bf268835645ba407d -->\n";

    static final String FRONT_TITLE = "<title>Test &#8211; Just another test site</title>\n";

    static final String DUOTONE_RULE = ".wp-duotone-qwgs-ink.wp-block-image img, .wp-duotone-qwgs-ink.wp-block-image"
            + " .components-placeholder{filter:var(--wp--preset--duotone--qwgs-ink);}";

    static final String CUSTOM_CSS = "<style id=\"wp-block-custom-css-inline-css\">\n"
            + ":root :where(.wp-custom-css-f143b79b){color:red}\n"
            + "/*# sourceURL=wp-block-custom-css-inline-css */\n</style>\n";

    static final String GROUP_LAYOUT = ".wp-container-core-group-is-layout-c1359bfd > :where(:not(.alignleft)"
            + ":not(.alignright):not(.alignfull)){max-width:500px;margin-left:auto !important;margin-right:auto"
            + " !important;}.wp-container-core-group-is-layout-c1359bfd > .alignwide{max-width:500px;}"
            + ".wp-container-core-group-is-layout-c1359bfd .alignfull{max-width:none;}";

    static final String SVG = "<svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 0 0\" width=\"0\" height=\"0\""
            + " focusable=\"false\" role=\"none\" style=\"visibility: hidden; position: absolute; left: -9999px;"
            + " overflow: hidden;\" ><defs><filter id=\"wp-duotone-qwgs-ink\"><feColorMatrix"
            + " color-interpolation-filters=\"sRGB\" type=\"matrix\" values=\" .299 .587 .114 0 0 .299 .587 .114 0 0"
            + " .299 .587 .114 0 0 .299 .587 .114 0 0 \" /><feComponentTransfer color-interpolation-filters=\"sRGB\""
            + " ><feFuncR type=\"table\" tableValues=\"0.062745098039216 0.94117647058824\" /><feFuncG type=\"table\""
            + " tableValues=\"0.062745098039216 0.94117647058824\" /><feFuncB type=\"table\""
            + " tableValues=\"0.062745098039216 0.94117647058824\" /><feFuncA type=\"table\" tableValues=\"1 1\" />"
            + "</feComponentTransfer><feComposite in2=\"SourceGraphic\" operator=\"in\" /></filter></defs></svg>";

    @RegisterExtension
    static final QuarkusExtensionTest app = ThemeApp.with(
                    jar -> {
                        PageSites.theme(jar, "qwgscanvas", Map.of());
                        PageSites.theme(jar, "qwgshostile", Map.of());
                        PageSites.theme(jar, "qwcanvas", Map.of());
                    },
                    CanvasGlobalStylesDbTest.class,
                    GlobalStylesDigests.class,
                    HeadLines.class,
                    PageSites.class,
                    Jdbc.class,
                    RawHttp.class,
                    SwitchablePageGlobalStyles.class)
            .overrideConfigKey("quarkword.theme.default", "qwgscanvas")
            .overrideConfigKey("quarkword.theme.inline-styles-limit", "0")
            .setLogRecordPredicate(record -> record.getLoggerName().equals(PageGlobalStylesItems.class.getName())
                    && record.getLevel().intValue() >= Level.WARNING.intValue())
            .assertLogRecords(records -> assertThat(records).singleElement().satisfies(record -> {
                assertThat(record.getMessage()).startsWith("The global styles of the pages of ");
                assertThat(record.getMessage() + Arrays.toString(record.getParameters()))
                        .contains(".test");
                assertThat(record.getThrown())
                        .isInstanceOf(IllegalStateException.class)
                        .hasMessage("the global styles fail");
            }));

    // ---- the printed lines, as WordPress printed them

    static String theme(String h) {
        return "<link rel='stylesheet' id='qwgscanvas-style-css' href='" + h
                + "/wp-content/themes/qwgscanvas/style.css?ver=1.0' media='all' />\n";
    }

    static String supports(String css) {
        return "<style id=\"core-block-supports-inline-css\">\n" + css
                + "\n/*# sourceURL=core-block-supports-inline-css */\n</style>\n";
    }

    static String api(String h) {
        return "<link rel=\"https://api.w.org/\" href=\"" + h + "/wp-json/\" />";
    }

    /** The head of the {@code qwgscanvas} single post, its global styles as {@code globalStyles}. */
    static String singleHead(PageSites.Site site, String globalStyles, String customCss) {
        String h = site.home;
        return HeadLines.CANVAS_START
                + HeadLines.TITLE
                + HeadLines.AUTO
                + HeadLines.block(h, "paragraph")
                + HeadLines.block(h, "group")
                + HeadLines.block(h, "post-title")
                + HeadLines.block(h, "image")
                + HeadLines.block(h, "heading")
                + HeadLines.block(h, "post-content")
                + HeadLines.library(h)
                + globalStyles
                + customCss
                + supports(GROUP_LAYOUT + DUOTONE_RULE)
                + HeadLines.skipLink(h)
                + theme(h)
                + HeadLines.singleLinks(site);
    }

    static String footer(String theme, String svg) {
        return "<script type=\"speculationrules\">\n{\"prefetch\":[{\"source\":\"document\",\"where\":{\"and\":["
                + "{\"href_matches\":\"/*\"},{\"not\":{\"href_matches\":[\"/wp-*.php\",\"/wp-admin/*\","
                + "\"/wp-content/uploads/*\",\"/wp-content/*\",\"/wp-content/plugins/*\",\"/wp-content/themes/" + theme
                + "/*\",\"/*\\\\?(.+)\"]}},{\"not\":{\"selector_matches\":\"a[rel~=\\\"nofollow\\\"]\"}},{\"not\":"
                + "{\"selector_matches\":\".no-prefetch, .no-prefetch a\"}}]},\"eagerness\":\"conservative\"}]}\n"
                + "</script>\n" + svg + "</body>\n</html>\n";
    }

    // ---- the tests

    @Test
    void tc39GlobalStylesFollowsTheBlockLibrary() throws Exception {
        PageSites.Site site = sites().site("qwgscanvas");
        String h = site.home;
        RawHttp.Answer page = site.get("/", "");
        assertThat(page.status()).isEqualTo(200);
        assertThat(head(page))
                .isEqualTo(HeadLines.CANVAS_START
                        + FRONT_TITLE
                        + HeadLines.AUTO
                        + HeadLines.block(h, "paragraph")
                        + HeadLines.block(h, "image")
                        + HeadLines.block(h, "group")
                        + HeadLines.library(h)
                        + FRONT_DIGEST
                        + supports(DUOTONE_RULE)
                        + HeadLines.skipLink(h)
                        + theme(h)
                        + api(h));
        assertThat(tail(page)).isEqualTo(footer("qwgscanvas", SVG));
    }

    @Test
    void tc39CustomCssPrintsAfterGlobalStyles() throws Exception {
        // the group with custom CSS renders first and its paragraph's style is queued first, yet the custom CSS
        // prints after the block library and the global styles, its dependencies
        PageSites.Site site = sites().site("qwgscanvas");
        RawHttp.Answer page = site.get(SINGLE, "");
        assertThat(page.status()).isEqualTo(200);
        String head = head(page);
        assertThat(head).isEqualTo(singleHead(site, SINGLE_DIGEST, CUSTOM_CSS));
        assertThat(head.indexOf("id='wp-block-paragraph-css'"))
                .isLessThan(head.indexOf("id='wp-block-library-css'"))
                .isLessThan(head.indexOf(SINGLE_DIGEST))
                .isLessThan(head.indexOf(CUSTOM_CSS));
        assertThat(tail(page)).isEqualTo(footer("qwgscanvas", SVG));
    }

    @Test
    void hb40CoreBlockItemsFollowTheQueue() throws Exception {
        // the heading's custom CSS is a block item: printed on the single post, whose content renders a heading,
        // and not on the front page, which renders none; the paragraph's item on both
        PageSites.Site site = sites().site("qwgscanvas");
        String single = element(site.get(SINGLE, "").text());
        String front = element(site.get("/", "").text());
        assertThat(single)
                .contains("\n:root :where(p){color: #010203;}\n:root :where(.wp-block-heading){color:olive}\n");
        assertThat(front).contains("\n:root :where(p){color: #010203;}\n").doesNotContain("wp-block-heading");
    }

    @Test
    void hb39DuotoneAppendIsTheLastItem() throws Exception {
        PageSites.Site site = sites().site("qwgscanvas");
        for (String path : List.of("/", SINGLE)) {
            assertThat(element(site.get(path, "").text()))
                    .as(path)
                    .endsWith("\n:root{--wp--preset--duotone--qwgs-ink:url(#wp-duotone-qwgs-ink);}\n"
                            + "/*# sourceURL=global-styles-inline-css */\n</style>");
        }
    }

    @Test
    void hb33RootCustomCssEndsTheFirstItem() throws Exception {
        PageSites.Site site = sites().site("qwgscanvas");
        String element = element(site.get("/", "").text());
        assertThat(element).startsWith("<style id=\"global-styles-inline-css\">\n:root{");
        // the stylesheet's last rule, then the root custom CSS with no separator, then the first block item
        assertThat(element).containsOnlyOnce("!important;}body{--qwgs-root:1}\n:root :where(p){color: #010203;}\n");
    }

    @Test
    void ha63NoValueClosesTheElement() throws Exception {
        PageSites.Site site = sites().site("qwgshostile");
        String h = site.home;
        RawHttp.Answer page = assertTimeoutPreemptively(Duration.ofSeconds(10), () -> site.get("/", ""));
        assertThat(page.status()).isEqualTo(200);
        assertThat(head(page))
                .isEqualTo(HeadLines.CANVAS_START
                        + FRONT_TITLE
                        + HeadLines.AUTO
                        + HeadLines.block(h, "paragraph")
                        + HeadLines.block(h, "image")
                        + HeadLines.library(h)
                        + HOSTILE_DIGEST
                        + supports(".wp-duotone-qwgs-bad.wp-block-image img, .wp-duotone-qwgs-bad.wp-block-image"
                                + " .components-placeholder{filter:var(--wp--preset--duotone--qwgs-bad);}")
                        + HeadLines.skipLink(h)
                        + api(h));
        assertThat(tail(page))
                .isEqualTo(footer(
                        "qwgshostile",
                        SVG.replace("wp-duotone-qwgs-ink", "wp-duotone-qwgs-bad")
                                .replace("0.062745098039216 0.94117647058824", "")
                                .replace("tableValues=\"1 1\"", "tableValues=\"\"")));
        // the custom CSS values hold no style start tag: each item keeps its text, each closing tag written escaped;
        // the duotone preset's text colours hold a whole style element: its tags are dropped, as an inline item's
        String text = page.text();
        assertThat(element(text))
                .endsWith("\\3c\\2fstyle><script>alert(3)</script>body{}\n:root :where(p){color:red\\3c\\2fstyle>x}\n"
                        + ":root{--wp--preset--duotone--qwgs-bad:red;}\n"
                        + "/*# sourceURL=global-styles-inline-css */\n</style>");
        // one end tag per style element, and no script element outside style text
        assertThat(count(text, "</style>")).isEqualTo(count(text, "<style"));
        String outsideStyles = text;
        for (int start = outsideStyles.indexOf("<style"); start >= 0; start = outsideStyles.indexOf("<style")) {
            int end = outsideStyles.indexOf("</style>", start) + "</style>".length();
            outsideStyles = outsideStyles.substring(0, start) + outsideStyles.substring(end);
        }
        assertThat(outsideStyles).doesNotContain("alert(3)");
    }

    @Test
    void ha57EmptyFirstItemRegistersNothing() throws Exception {
        // global styles whose items are empty register no global-styles handle: no element, no duotone custom
        // properties, and the block custom CSS, which depends on the handle, prints nothing either
        PageSites.Site site = sites().site("qwgscanvas");
        RawHttp.Answer page = site.get(SINGLE, "x-global-styles: empty\r\n");
        assertThat(page.status()).isEqualTo(200);
        String head = head(page);
        assertThat(head).isEqualTo(singleHead(site, "", ""));
        assertThat(page.text()).doesNotContain("global-styles-inline-css", "wp-block-custom-css", ":root{--wp--preset");
        // the next request of the site prints both again
        assertThat(head(site.get(SINGLE, ""))).isEqualTo(singleHead(site, SINGLE_DIGEST, CUSTOM_CSS));
    }

    @Test
    void failingGlobalStylesServeThePageAndWarnOnce() throws Exception {
        // global styles that cannot be written: each page is served without them (and without the custom CSS that
        // depends on them), and the failure is logged once as a warning, naming the site
        PageSites.Site site = sites().site("qwgscanvas");
        for (int i = 0; i < 2; i++) {
            RawHttp.Answer page = site.get(SINGLE, "x-global-styles: fail\r\n");
            assertThat(page.status()).isEqualTo(200);
            assertThat(head(page)).isEqualTo(singleHead(site, "", ""));
            assertThat(page.text()).doesNotContain("global-styles-inline-css", "wp-block-custom-css");
        }
        // the warning is checked once the application stops (assertLogRecords): one for the two requests
    }

    // ---- helpers

    /** The head after {@code <head>} and its line feed, its {@code global-styles} element as its digest line. */
    static String head(RawHttp.Answer answer) {
        return GlobalStylesDigests.digested(PageSites.head(answer, "<head>\n"));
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

    static int count(String text, String part) {
        int n = 0;
        for (int at = text.indexOf(part); at >= 0; at = text.indexOf(part, at + 1)) {
            n++;
        }
        return n;
    }

    /**
     * The page global styles of the application, except for a request with the header {@code x-global-styles}:
     * {@code empty} gives global styles whose stylesheet is empty (the {@code qwcanvas} theme without core data and
     * block types), which give no item; {@code fail} throws.
     */
    @Alternative
    @Priority(1)
    @ApplicationScoped
    public static class SwitchablePageGlobalStyles implements PageGlobalStyles {

        @Inject
        ResolvedPageGlobalStyles resolved;

        @Inject
        ThemeSourceFiles files;

        @Inject
        CurrentVertxRequest current;

        @Override
        public FrontStyles front(String siteUrl) {
            String mode = current.getCurrent() == null
                    ? null
                    : current.getCurrent().request().getHeader("x-global-styles");
            if ("fail".equals(mode)) {
                throw new IllegalStateException("the global styles fail");
            }
            if (!"empty".equals(mode)) {
                return resolved.front(siteUrl);
            }
            ThemeSourceSet sources = files.read("qwcanvas").orElseThrow();
            ThemeBundle bare = ThemeBundle.build(
                    sources, List.of(), Optional.empty(), SanitizeTitle::of, UserDataLimits.defaults());
            FrontStyles front = ResolvedSiteStyles.of(SiteResolution.of(bare, Optional.empty(), false), false, files)
                    .front(siteUrl);
            if (!front.items(handle -> true).isEmpty()) {
                throw new IllegalStateException("the bare styles have items");
            }
            return front;
        }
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

    private PageSites sites() {
        return new PageSites(server, dataSource, sites, scope, options, system, media);
    }
}
