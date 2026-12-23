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
 * The footer's inline pass of a block theme's Qute page shares its budget with the stylesheets the head linked, on both
 * databases: WordPress runs {@code wp_maybe_inline_styles} again at {@code wp_footer} priority 1 over every queued
 * stylesheet that still has its file, smallest first, and stops at the first that would pass the budget. With a budget
 * of 30 bytes, the head inlines one of the theme's two 18-byte stylesheets and links the other; in the footer the
 * linked one counts again, so the content's 20-byte stylesheet stays a link (with a budget left only for it, the same
 * stylesheet is inlined: {@code FooterDbTest.lateStylesInTheFooter}).
 *
 * <p>The expected footer is the one WordPress printed for the same request with the same stylesheets (the core
 * stylesheets have no files yet and print as links, as WordPress links them with this budget). The host is this
 * test's own.
 */
class FooterInlineBudgetDbTest {

    static final String SINGLE = "/2026/01/05/first-post/";

    static final String DECLARATION =
            "{\"version\":1,\"styles\":[{\"handle\":\"qw-h1\",\"src\":\"qw-h1.css\",\"ver\":\"1\","
                    + "\"path\":true},{\"handle\":\"qw-h2\",\"src\":\"qw-h2.css\",\"ver\":\"1\",\"path\":true}]}";

    @RegisterExtension
    static final QuarkusExtensionTest app = ThemeApp.with(
                    jar -> PageSites.theme(
                            jar,
                            "qwhybrid",
                            Map.of(
                                    "qute/single.html",
                                    FooterDbTest.PROBE + FooterDbTest.MARK,
                                    "quarkword-theme.json",
                                    DECLARATION,
                                    "qw-h1.css",
                                    ".qw-h1{color:red}\n",
                                    "qw-h2.css",
                                    ".qw-h2{color:red}\n")),
                    FooterInlineBudgetDbTest.class,
                    FooterDbTest.class,
                    PageSites.class,
                    Jdbc.class,
                    RawHttp.class,
                    QuteProbe.class,
                    QuteProbe.ContentType.class,
                    QuteProbe.BoxType.class,
                    QuteProbe.BoxRenderer.class,
                    QuteProbe.FooterQueue.class,
                    FooterDbTest.FooterStyles.class,
                    FooterDbTest.SupportTags.class,
                    FooterDbTest.Fired.class)
            .overrideConfigKey("quarkword.theme.default", "qwhybrid")
            .overrideConfigKey("quarkword.theme.inline-styles-limit", "30");

    @Test
    void theHeadsLinkedStylesheetsUseUpTheFootersBudget() throws Exception {
        PageSites.Site hybrid = sites().site("qwhybrid");
        String y = hybrid.home;
        RawHttp.Answer page = hybrid.get(SINGLE, QuteProbe.EXTRAS_HEADER);
        // the head inlined the first 18-byte stylesheet and linked the second
        String head = PageSites.head(page, "<head>\n");
        assertThat(head).contains("<style id=\"qw-h1-inline-css\">\n.qw-h1{color:red}\n\n/*# sourceURL=");
        assertThat(head).contains("<link rel='stylesheet' id='qw-h2-css' href='");
        // the bytes after the marker start with the built-in shell's line feed after the body
        assertThat(FooterDbTest.items(FooterDbTest.footer(page, FooterDbTest.MARK + "\n")))
                .containsExactly(
                        FooterDbTest.SPEC_HYBRID,
                        "<link rel='stylesheet' id='qw-box-style-css' href='" + y + "/wp-content/qw-box.css?ver=3'"
                                + " media='all' />\n",
                        "<style id=\"qw-box-style-inline-css\">\n.qw-box{color:blue}\n"
                                + "/*# sourceURL=qw-box-style-inline-css */\n</style>\n",
                        "<link rel='stylesheet' id='wp-block-paragraph-css' href='" + y
                                + "/wp-includes/blocks/paragraph/style.min.css?ver=7.1.3' media='all' />\n",
                        "<link rel='stylesheet' id='wp-block-image-css' href='" + y
                                + "/wp-includes/blocks/image/style.min.css?ver=7.1.3' media='all' />\n",
                        "<link rel='stylesheet' id='wp-block-heading-css' href='" + y
                                + "/wp-includes/blocks/heading/style.min.css?ver=7.1.3' media='all' />\n",
                        "<link rel='stylesheet' id='wp-block-group-css' href='" + y
                                + "/wp-includes/blocks/group/style.min.css?ver=7.1.3' media='all' />\n",
                        "<link rel='stylesheet' id='qw-late-css' href='" + y + "/wp-content/qw-late.css?ver=4'"
                                + " media='all' />\n",
                        "<style id=\"qw-late-inline-css\">\n.qw-late{color:green}\n"
                                + "/*# sourceURL=qw-late-inline-css */\n</style>\n",
                        "<link rel='stylesheet' id='wp-block-quote-css' href='" + y
                                + "/wp-includes/blocks/quote/style.min.css?ver=7.1.3' media='all' />\n");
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
