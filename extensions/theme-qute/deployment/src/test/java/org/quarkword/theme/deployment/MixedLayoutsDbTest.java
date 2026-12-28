package org.quarkword.theme.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.test.QuarkusExtensionTest;
import io.quarkus.test.common.http.TestHTTPResource;
import jakarta.inject.Inject;
import java.net.URL;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.media.Media;
import org.quarkword.multisite.Sites;
import org.quarkword.persistence.SiteScope;
import org.quarkword.persistence.runtime.OptionWrites;
import org.quarkword.security.SystemIdentity;

/**
 * Where the styles of the mixed layouts print, on both databases, as WordPress prints them:
 *
 * <ul>
 *   <li>a block theme whose page a Qute template prints: the head holds only what WordPress's head queues before the
 *       content renders (the classic theme styles after the block library when the theme has no {@code theme.json},
 *       then the global styles); the block styles the content queued print as late styles in the footer, and the
 *       block-support styles it stored are not printed at all;
 *   <li>a classic theme with a {@code theme.json} whose page is a block template of the database: the blocks' styles
 *       in the head in the order they rendered, the blank lines of the hoist after the block library, and the stored
 *       block-support styles and the duotone styles just before {@code </head>};
 *   <li>the {@code wp-block-styles} support: a block theme's canvas queues each rendered core block's theme stylesheet
 *       after its style; a classic theme's page queues none.
 * </ul>
 *
 * <p>Each expected value is the one WordPress printed for the same theme files, rows and request with every stylesheet
 * linked (an inline budget of 0, as the application is configured here) and no site icon. On a block theme's page
 * (its block canvas or a Qute template) the {@code global-styles} element is written as its digest line, in
 * WordPress's head and in the head printed here alike. On a classic theme's page the global styles are not printed
 * yet, so its expected head is WordPress's without its {@code global-styles} element: exactly the bytes from
 * {@code <style id="global-styles-inline-css">} through its {@code </style>} and the one line feed after it are
 * removed; every other byte stays. The host and the post's id are this test's own.
 */
class MixedLayoutsDbTest {

    static final String SINGLE = "/2026/01/05/first-post/";
    static final String PROBE = QuteProbe.SLOT;

    /** A paragraph whose links have a colour, and an image with a duotone filter of custom colours. */
    static final String MIXED_POST = "<!-- wp:paragraph {\"style\":{\"elements\":{\"link\":{\"color\":{\"text\":"
            + "\"#ff0000\"}}}}} --><p class=\"has-link-color\">Red <a href=\"#x\">link</a></p><!-- /wp:paragraph -->"
            + "<!-- wp:image {\"id\":%1$d,\"sizeSlug\":\"large\",\"style\":{\"color\":{\"duotone\":[\"#000000\","
            + "\"#ff0000\"]}}} --><figure class=\"wp-block-image size-large\"><img src=\"%2$s\" alt=\"\""
            + " class=\"wp-image-%1$d\"/></figure><!-- /wp:image -->";

    static final String WITH_BLOCK_STYLES = "{\"version\":1,\"supports\":[[\"wp-block-styles\"]],\"styles\":["
            + "{\"handle\":\"qwcanvas-style\",\"src\":\"style.css\",\"path\":true},"
            + "{\"handle\":\"qwcanvas-urls\",\"src\":\"css/urls.css\",\"path\":true}]}";

    static final String SHELLQ_WITH_BLOCK_STYLES = "{\"version\":1,\"supports\":[[\"title-tag\"],"
            + "[\"post-thumbnails\"],[\"custom-logo\",{\"height\":60,\"width\":200,\"unlink-homepage-logo\":true}],"
            + "[\"html5\",[\"search-form\",\"comment-form\",\"comment-list\",\"gallery\",\"caption\",\"style\","
            + "\"script\",\"navigation-widgets\"]],[\"wp-block-styles\"]],"
            + "\"styles\":[{\"handle\":\"qwshellq-style\",\"src\":\"style.css\"}]}";

    @RegisterExtension
    static final QuarkusExtensionTest app = ThemeApp.with(
                    jar -> {
                        PageSites.theme(jar, "qwhybrid", Map.of("qute/single.html", PROBE));
                        PageSites.theme(jar, "qwpatterns", Map.of("qute/single.html", PROBE));
                        PageSites.theme(jar, "qwclassicjson", Map.of());
                        PageSites.theme(jar, "qwcanvas", Map.of("quarkword-theme.json", WITH_BLOCK_STYLES));
                        PageSites.theme(
                                jar,
                                "qwshellq",
                                Map.of(
                                        "qute/index.html",
                                        "qwshellq qute index\n" + PROBE,
                                        "quarkword-theme.json",
                                        SHELLQ_WITH_BLOCK_STYLES));
                    },
                    MixedLayoutsDbTest.class,
                    GlobalStylesDigests.class,
                    HeadLines.class,
                    PageSites.class,
                    Jdbc.class,
                    RawHttp.class,
                    QuteProbe.class,
                    QuteProbe.ContentType.class,
                    QuteProbe.BoxType.class,
                    QuteProbe.BoxRenderer.class,
                    QuteProbe.ProbeStyles.class,
                    QuteProbe.FooterQueue.class)
            .overrideConfigKey("quarkword.theme.default", "qwcanvas")
            .overrideConfigKey("quarkword.theme.inline-styles-limit", "0");

    static String links(PageSites.Site site) {
        return HeadLines.singleLinks(site);
    }

    @Test
    void blockThemeQutePage() throws Exception {
        PageSites.Site site = sites().site("qwhybrid");
        String h = site.home;
        site.content(site.first, String.format(MIXED_POST, site.image, site.large));
        RawHttp.Answer page = site.get(SINGLE, "");
        assertThat(GlobalStylesDigests.digested(PageSites.head(page, "<head>\n\t<meta charset=\"UTF-8\" />\n\t")))
                .isEqualTo(HeadLines.ROBOTS
                        + HeadLines.AUTO
                        + HeadLines.library(h)
                        + GlobalStylesDigests.CORE
                        + links(site));
        // the content's block styles are late styles at the end of the footer; its support styles are lost
        String text = page.text();
        String footer = text.substring(text.indexOf("</figure>"), text.indexOf("</body>"));
        assertThat(footer).endsWith(HeadLines.block(h, "paragraph") + HeadLines.block(h, "image"));
        assertThat(text).doesNotContain("core-block-supports", "wp-elements-1 a:where");
    }

    @Test
    void blockThemeWithoutThemeJsonQutePage() throws Exception {
        // a block theme without a theme.json: WordPress's head queues the classic theme styles after the block library
        PageSites.Site site = sites().site("qwpatterns");
        String h = site.home;
        RawHttp.Answer page = site.get(SINGLE, "");
        assertThat(GlobalStylesDigests.digested(PageSites.head(page, "<head>\n\t<meta charset=\"UTF-8\" />\n\t")))
                .isEqualTo(HeadLines.ROBOTS
                        + HeadLines.AUTO
                        + HeadLines.library(h)
                        + HeadLines.classicThemeStyles(h)
                        + GlobalStylesDigests.CORE
                        + links(site));
    }

    @Test
    void classicThemeBlockTemplate() throws Exception {
        PageSites.Site site = sites().site("qwclassicjson");
        String h = site.home;
        site.template("qwclassicjson", "single", String.format(MIXED_POST, site.image, site.large));
        RawHttp.Answer page = site.get(SINGLE, "");
        String duotoneRule =
                ".wp-duotone-000000-ff0000-1.wp-block-image img, .wp-duotone-000000-ff0000-1.wp-block-image"
                        + " .components-placeholder{filter:url(#wp-duotone-000000-ff0000-1);}";
        assertThat(PageSites.head(page, "<head>\n"))
                .isEqualTo(HeadLines.CANVAS_START + HeadLines.TITLE + HeadLines.AUTO
                        + HeadLines.block(h, "paragraph") + HeadLines.block(h, "image")
                        + HeadLines.library(h) + "\n" + "\n" + "\n" + HeadLines.skipLink(h) + links(site)
                        + "<style id=\"core-block-supports-inline-css\">\n"
                        + ".wp-elements-1 a:where(:not(.wp-element-button)){color:#ff0000;}" + duotoneRule + "\n"
                        + "/*# sourceURL=core-block-supports-inline-css */\n</style>\n"
                        + "<style id=\"core-block-supports-duotone-inline-css\">\n" + duotoneRule + "\n"
                        + "/*# sourceURL=core-block-supports-duotone-inline-css */\n</style>\n" + "\n");
        // the footer holds no style: every late style is in the head
        String text = page.text();
        String footer = text.substring(text.indexOf("</div>\n"), text.indexOf("</body>"));
        assertThat(footer).doesNotContain("<link rel='stylesheet'", "<style");
    }

    @Test
    void blockStylesSupport() throws Exception {
        PageSites.Site canvas = sites().site("qwcanvas");
        String h = canvas.home;
        assertThat(GlobalStylesDigests.digested(PageSites.head(canvas.get(SINGLE, ""), "<head>\n")))
                .isEqualTo(HeadLines.CANVAS_START
                        + HeadLines.TITLE
                        + HeadLines.AUTO
                        + HeadLines.block(h, "site-title")
                        + HeadLines.themeStyle(h, "template-part")
                        + HeadLines.block(h, "post-title")
                        + HeadLines.block(h, "paragraph")
                        + HeadLines.block(h, "image")
                        + HeadLines.themeStyle(h, "image")
                        + HeadLines.block(h, "heading")
                        + HeadLines.block(h, "group")
                        + HeadLines.themeStyle(h, "group")
                        + HeadLines.block(h, "post-content")
                        + HeadLines.block(h, "site-tagline")
                        + HeadLines.library(h)
                        + GlobalStylesDigests.CORE
                        + HeadLines.GROUP_SUPPORTS
                        + HeadLines.skipLink(h)
                        + HeadLines.canvasTheme(h)
                        + links(canvas));
        // a classic theme's Qute page declaring the support prints what it prints without it
        PageSites.Site classic = sites().site("qwshellq");
        assertThat(PageSites.head(classic.get(SINGLE, ""), HeadLines.CHARSET)).isEqualTo(HeadLines.singleHead(classic));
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
