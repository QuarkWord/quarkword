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
 * The block library's element on a classic theme's Qute page when its stylesheet is inlined (the configured budget of
 * 40,000 bytes), on both databases: the stylesheet's text, a blank line and its {@code sourceURL}, then right after the
 * element the late core block styles and the library's own inline CSS in its extra element, then a line feed. The
 * block library's stylesheet is replaced here by a small one of the test's own (WordPress's is not shipped yet), as the
 * expected bytes were recorded with the same file registered in its place. The core block stylesheets themselves stay
 * linked (they are not shipped yet either), so only the bytes WordPress prints the same way are compared: the head up
 * to the library's element, and the joints around it, the {@code global-styles} element after the block styles of other
 * libraries written as its digest line. The host and the post's id are this test's own.
 */
class QuteLibraryJointDbTest {

    static final String SINGLE = "/2026/01/05/first-post/";
    static final String LIBRARY_TEXT = ".qw-lib{color:red}\n";

    @RegisterExtension
    static final QuarkusExtensionTest app = ThemeApp.with(
                    jar -> PageSites.theme(
                            jar, "qwshellq", Map.of("qute/index.html", "qwshellq qute index\n" + QuteProbe.SLOT)),
                    QuteLibraryJointDbTest.class,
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
                    QuteProbe.FooterQueue.class,
                    OwnLibrary.class)
            .overrideConfigKey("quarkword.theme.default", "qwshellq");

    static String libraryElement(String h) {
        return "<style id=\"wp-block-library-inline-css\">\n" + LIBRARY_TEXT + "\n\n/*# sourceURL=" + h
                + "/wp-content/qw-lib.css */\n</style>";
    }

    @Test
    void libraryTextJoint() throws Exception {
        PageSites.Site site = sites().site("qwshellq");
        String h = site.home;
        String head = PageSites.head(site.get(SINGLE, ""), HeadLines.CHARSET);
        String start = HeadLines.TITLE + HeadLines.ROBOTS + HeadLines.AUTO + libraryElement(h) + "\n";
        assertThat(head).startsWith(start);
        // the late core block styles right after the element, then the element's own line feed
        assertThat(head.substring(start.length())).startsWith(HeadLines.block(h, "heading"));
        assertThat(head).contains(HeadLines.block(h, "group") + "\n<link rel='stylesheet' id='classic-theme");

        String extras = GlobalStylesDigests.digested(
                PageSites.head(site.get(SINGLE, QuteProbe.EXTRAS_HEADER), HeadLines.CHARSET));
        assertThat(extras).startsWith(start);
        assertThat(extras)
                .contains(HeadLines.block(h, "quote") + HeadLines.EXTRA + "\n"
                        + "<link rel='stylesheet' id='classic-theme-styles-css'")
                .contains(HeadLines.box(h) + "\n" + GlobalStylesDigests.CLASSIC + "\n" + HeadLines.theme(h));
    }

    /** The block library registered with a small stylesheet of the test's own, before WordPress's registration. */
    @ApplicationScoped
    @Priority(10_000)
    public static class OwnLibrary implements StyleSource {

        @Override
        public Optional<RegisteredStyle> style(String handle, String siteUrl) {
            if (!handle.equals("wp-block-library")) {
                return Optional.empty();
            }
            StyleFile file = new StyleFile() {
                @Override
                public long size() {
                    return LIBRARY_TEXT.getBytes(StandardCharsets.UTF_8).length;
                }

                @Override
                public Optional<String> text() {
                    return Optional.of(LIBRARY_TEXT);
                }
            };
            return Optional.of(new RegisteredStyle(
                    handle,
                    Optional.of(siteUrl + "/wp-content/qw-lib.css"),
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
