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
 * The head of a page a classic theme's Qute template prints, on both databases, in the shape WordPress 7.1's hoist
 * leaves it: the block library, the core block styles the content queued in block registry order with the library's
 * own inline CSS after them, the classic theme styles, the styles of other block libraries, the theme's styles, and
 * the remaining late styles (the stored block-support styles, a style the footer queued, the duotone styles) just before
 * {@code </head>}, with the blank lines WordPress leaves where its block styles placeholder stood and around the
 * {@code global-styles} element, which takes its global styles placeholder's place. The theme's index prints the shown
 * post's content as a classic theme's loop does.
 *
 * <p>Each expected head is the one WordPress printed for the same theme files, rows and request with every stylesheet
 * linked (an inline budget of 0, as the application is configured here) and no site icon, its {@code global-styles}
 * element written as its digest line (the head printed here is digested the same way); every other byte is compared.
 * The host and the post's id are this test's own.
 */
class QuteHeadDbTest {

    static final String SINGLE = "/2026/01/05/first-post/";
    static final String EXTRAS = QuteProbe.EXTRAS_HEADER;

    @RegisterExtension
    static final QuarkusExtensionTest app = ThemeApp.with(
                    jar -> PageSites.theme(
                            jar, "qwshellq", Map.of("qute/index.html", "qwshellq qute index\n" + QuteProbe.SLOT)),
                    QuteHeadDbTest.class,
                    HeadLines.class,
                    GlobalStylesDigests.class,
                    PageSites.class,
                    Jdbc.class,
                    RawHttp.class,
                    QuteProbe.class,
                    QuteProbe.ContentType.class,
                    QuteProbe.BoxType.class,
                    QuteProbe.BoxRenderer.class,
                    QuteProbe.ProbeStyles.class,
                    QuteProbe.FooterQueue.class)
            .overrideConfigKey("quarkword.theme.default", "qwshellq")
            .overrideConfigKey("quarkword.theme.inline-styles-limit", "0");

    // ---- the tests

    @Test
    void hoistedShape() throws Exception {
        PageSites.Site site = sites().site("qwshellq");
        String h = site.home;
        assertThat(head(site.get(SINGLE, ""))).isEqualTo(HeadLines.singleHead(site));
        // the library's own inline CSS, another library's block, a footer-queued style and the quote's style
        assertThat(head(site.get(SINGLE, EXTRAS)))
                .isEqualTo(HeadLines.TITLE + HeadLines.ROBOTS + HeadLines.AUTO + HeadLines.library(h) + "\n"
                        + HeadLines.block(h, "heading") + HeadLines.block(h, "image")
                        + HeadLines.block(h, "paragraph") + HeadLines.block(h, "group") + HeadLines.block(h, "quote")
                        + HeadLines.EXTRA + "\n"
                        + HeadLines.classicThemeStyles(h) + "\n" + HeadLines.box(h) + "\n"
                        + GlobalStylesDigests.CLASSIC + "\n" + HeadLines.theme(h)
                        + HeadLines.singleLinks(site)
                        + HeadLines.GROUP_SUPPORTS + HeadLines.late(h) + "\n");
        // no content: the footer's quote and the library's own CSS are still hoisted, the footer's style at the end
        RawHttp.Answer missing = site.get("/nope/", EXTRAS);
        assertThat(missing.status()).isEqualTo(404);
        assertThat(head(missing))
                .isEqualTo("<title>Page not found &#8211; Test</title>\n" + HeadLines.ROBOTS + HeadLines.AUTO
                        + HeadLines.library(h) + "\n"
                        + HeadLines.block(h, "quote") + HeadLines.EXTRA + "\n" + HeadLines.classicThemeStyles(h) + "\n"
                        + GlobalStylesDigests.CLASSIC + "\n" + HeadLines.theme(h)
                        + "<link rel=\"https://api.w.org/\" href=\"" + h + "/wp-json/\" />" + HeadLines.late(h) + "\n");
        // a post without blocks: nothing is late, nothing is added before the end of the head
        site.content(site.first, "<p>plain</p>");
        assertThat(head(site.get(SINGLE, "")))
                .isEqualTo(HeadLines.TITLE + HeadLines.ROBOTS + HeadLines.AUTO + HeadLines.library(h) + "\n"
                        + HeadLines.classicThemeStyles(h) + "\n" + GlobalStylesDigests.CLASSIC + "\n"
                        + HeadLines.theme(h)
                        + HeadLines.singleLinks(site));
    }

    @Test
    void duotoneOnAQutePage() throws Exception {
        PageSites.Site site = sites().site("qwshellq");
        String h = site.home;
        site.content(site.first, String.format(PageSites.DUOTONE_POST, site.image, site.large));
        assertThat(head(site.get(SINGLE, "")))
                .isEqualTo(HeadLines.TITLE + HeadLines.ROBOTS + HeadLines.AUTO + HeadLines.library(h) + "\n"
                        + HeadLines.block(h, "image") + "\n"
                        + HeadLines.classicThemeStyles(h) + "\n" + GlobalStylesDigests.CLASSIC + "\n"
                        + HeadLines.theme(h)
                        + HeadLines.singleLinks(site)
                        + "<style id=\"core-block-supports-duotone-inline-css\">\n"
                        + ":root{--wp--preset--duotone--dark-grayscale:url(#wp-duotone-dark-grayscale);}\n"
                        + ".wp-duotone-dark-grayscale.wp-block-image img, .wp-duotone-dark-grayscale.wp-block-image"
                        + " .components-placeholder{filter:var(--wp--preset--duotone--dark-grayscale);}"
                        + ".wp-duotone-000000-ff0000-1.wp-block-image img, .wp-duotone-000000-ff0000-1.wp-block-image"
                        + " .components-placeholder{filter:url(#wp-duotone-000000-ff0000-1);}\n"
                        + "/*# sourceURL=core-block-supports-duotone-inline-css */\n</style>\n" + "\n");
    }

    @Test
    void headerImagesBeforeTheLoop() throws Exception {
        PageSites.Site site = sites().site("qwshellq");
        String page = site.get(SINGLE, "x-case: logo\r\n").text();
        // the header has started: in the viewport, the high-priority slot taken, counted; the content's image follows
        assertThat(page).contains("<!-- logo {decoding=async, fetchpriority=high} 1 -->\n");
        assertThat(page).contains("<img decoding=\"async\" width=\"1024\" height=\"683\"");
        assertThat(page).doesNotContain("<img fetchpriority");
        // without the header image the content's image takes the slot, as the loop's first image does
        assertThat(site.get(SINGLE, "").text())
                .contains("<img fetchpriority=\"high\" decoding=\"async\" width=\"1024\" height=\"683\"");
    }

    @Test
    void requestsShareNothing() throws Exception {
        PageSites.Site site = sites().site("qwshellq");
        String first = head(site.get(SINGLE, ""));
        assertThat(head(site.get(SINGLE, EXTRAS))).contains("qw-late", "wp-block-library-inline-css-extra");
        // the next request queues, hoists and keeps nothing of the one before
        assertThat(head(site.get(SINGLE, ""))).isEqualTo(first).isEqualTo(HeadLines.singleHead(site));
    }

    /** The head after the theme's charset line, up to {@code </head>}. */
    private static String head(RawHttp.Answer answer) {
        return GlobalStylesDigests.digested(PageSites.head(answer, HeadLines.CHARSET));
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
