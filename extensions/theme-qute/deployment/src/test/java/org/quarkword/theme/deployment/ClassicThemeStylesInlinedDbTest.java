package org.quarkword.theme.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.test.QuarkusExtensionTest;
import io.quarkus.test.common.http.TestHTTPResource;
import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.blocksrender.StyleSource;
import org.quarkword.media.Media;
import org.quarkword.multisite.Sites;
import org.quarkword.persistence.SiteScope;
import org.quarkword.persistence.runtime.OptionWrites;
import org.quarkword.security.SystemIdentity;

/**
 * The classic theme styles of a block theme without a {@code theme.json} ({@code qwpatterns}) under the default inline
 * budget, on both databases: on the page a Qute template prints and on the block canvas, the block library's element
 * and then the classic theme styles' element, each inlined. The block library and the classic theme styles are
 * registered here with small stylesheets of the test's own (WordPress's are not shipped yet), as the expected bytes
 * were recorded with the same files registered in their place. The Qute page's head is compared whole; on the canvas,
 * whose core block and skip link stylesheets WordPress inlines and QuarkWord links, only the head's start and the two
 * elements. On the Qute page WordPress's {@code global-styles} element, which follows the two, is written as its
 * digest line, in WordPress's head and in the head printed here alike. The host and the post's id are this test's
 * own.
 */
class ClassicThemeStylesInlinedDbTest {

    static final String SINGLE = "/2026/01/05/first-post/";
    static final String LIBRARY_TEXT = ".qw-lib{color:red}\n";
    static final String CLASSIC_TEXT = ".qw-cts{color:blue}\n";

    @RegisterExtension
    static final QuarkusExtensionTest app = ThemeApp.with(
                    jar -> PageSites.theme(
                            jar, "qwpatterns", Map.of("qute/single.html", "{#loop}{post.content}{/loop}\n")),
                    ClassicThemeStylesInlinedDbTest.class,
                    GlobalStylesDigests.class,
                    HeadLines.class,
                    PageSites.class,
                    Jdbc.class,
                    RawHttp.class,
                    OwnStyles.class)
            .overrideConfigKey("quarkword.theme.default", "qwpatterns");

    static String element(String h, String handle, String text, String file) {
        return "<style id=\"" + handle + "-inline-css\">\n" + text + "\n/*# sourceURL=" + h + "/wp-content/" + file
                + " */\n</style>\n";
    }

    /** The block library's element, then the classic theme styles' element. */
    static String libraryAndClassic(String h) {
        return element(h, "wp-block-library", LIBRARY_TEXT, "qw-lib.css")
                + element(h, "classic-theme-styles", CLASSIC_TEXT, "qw-cts.css");
    }

    @Test
    void qutePageInlinesTheClassicThemeStylesAfterTheLibrary() throws Exception {
        PageSites.Site site = sites().site("qwpatterns");
        String h = site.home;
        RawHttp.Answer page = site.get(SINGLE, "");
        assertThat(page.status()).isEqualTo(200);
        assertThat(GlobalStylesDigests.digested(PageSites.head(page, "<head>\n\t<meta charset=\"UTF-8\" />\n\t")))
                .isEqualTo(HeadLines.ROBOTS
                        + HeadLines.AUTO
                        + libraryAndClassic(h)
                        + GlobalStylesDigests.CORE
                        + HeadLines.singleLinks(site));
    }

    @Test
    void canvasInlinesTheClassicThemeStylesAfterTheLibrary() throws Exception {
        PageSites.Site site = sites().site("qwpatterns");
        String h = site.home;
        RawHttp.Answer page = site.get("/", "");
        assertThat(page.status()).isEqualTo(200);
        String head = PageSites.head(page, "<head>\n");
        assertThat(head)
                .startsWith(HeadLines.CANVAS_START + "<title>Test &#8211; Just another test site</title>\n"
                        + HeadLines.AUTO)
                .endsWith("<link rel=\"https://api.w.org/\" href=\"" + h + "/wp-json/\" />");
        // after the paragraph's styles and before the skip link's: the two elements, one right after the other
        int elements = head.indexOf(libraryAndClassic(h));
        assertThat(elements).isPositive();
        assertThat(head.indexOf("wp-block-paragraph")).isBetween(0, elements);
        assertThat(head.indexOf("wp-block-template-skip-link")).isGreaterThan(elements);
    }

    /**
     * The block library and the classic theme styles registered with small stylesheets of the test's own, before
     * WordPress's registrations.
     */
    @ApplicationScoped
    @Priority(10_000)
    public static class OwnStyles implements StyleSource {

        @Override
        public Optional<RegisteredStyle> style(String handle, String siteUrl) {
            return switch (handle) {
                case "wp-block-library" -> own(handle, siteUrl, "qw-lib.css", LIBRARY_TEXT);
                case "classic-theme-styles" -> own(handle, siteUrl, "qw-cts.css", CLASSIC_TEXT);
                case null, default -> Optional.empty();
            };
        }

        private static Optional<RegisteredStyle> own(String handle, String siteUrl, String name, String text) {
            StyleFile file = new StyleFile() {
                @Override
                public long size() {
                    return text.getBytes(StandardCharsets.UTF_8).length;
                }

                @Override
                public Optional<String> text() {
                    return Optional.of(text);
                }
            };
            return Optional.of(new RegisteredStyle(
                    handle,
                    Optional.of(siteUrl + "/wp-content/" + name),
                    List.of(),
                    Optional.of("1"),
                    "all",
                    Optional.of(file)));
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
