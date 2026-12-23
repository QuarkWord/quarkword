package org.quarkword.theme.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.test.QuarkusExtensionTest;
import io.quarkus.test.common.http.TestHTTPResource;
import jakarta.inject.Inject;
import java.net.URL;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.media.Media;
import org.quarkword.multisite.Sites;
import org.quarkword.persistence.SiteScope;
import org.quarkword.persistence.runtime.OptionWrites;
import org.quarkword.security.SystemIdentity;

/**
 * As {@link FooterInlineBudgetDbTest}, with a budget of 40 bytes, on both databases: the head inlines both of the
 * theme's 18-byte stylesheets, which then no longer count in the footer's inline pass, so the content's 20-byte
 * stylesheet is inlined. The expected values are the ones WordPress printed for the same request; the host is this
 * test's own.
 */
class FooterInlinedHeadBudgetDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = ThemeApp.with(
                    jar -> PageSites.theme(
                            jar,
                            "qwhybrid",
                            Map.of(
                                    "qute/single.html",
                                    FooterDbTest.PROBE + FooterDbTest.MARK,
                                    "quarkword-theme.json",
                                    FooterInlineBudgetDbTest.DECLARATION,
                                    "qw-h1.css",
                                    ".qw-h1{color:red}\n",
                                    "qw-h2.css",
                                    ".qw-h2{color:red}\n")),
                    FooterInlinedHeadBudgetDbTest.class,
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
            .overrideConfigKey("quarkword.theme.inline-styles-limit", "40");

    @Test
    void theHeadsInlinedStylesheetsDoNotCountAgain() throws Exception {
        PageSites.Site hybrid = sites().site("qwhybrid");
        RawHttp.Answer page = hybrid.get(FooterInlineBudgetDbTest.SINGLE, QuteProbe.EXTRAS_HEADER);
        String head = PageSites.head(page, "<head>\n");
        assertThat(head)
                .contains("<style id=\"qw-h1-inline-css\">\n.qw-h1{color:red}\n\n/*# sourceURL=")
                .contains("<style id=\"qw-h2-inline-css\">\n.qw-h2{color:red}\n\n/*# sourceURL=");
        List<String> items = FooterDbTest.items(FooterDbTest.footer(page, FooterDbTest.MARK + "\n"));
        assertThat(items.subList(0, 2))
                .containsExactly(
                        FooterDbTest.SPEC_HYBRID,
                        "<style id=\"qw-box-style-inline-css\">\n.qw-box{color:blue}\n\n.qw-box{color:blue}\n"
                                + "/*# sourceURL=qw-box-style-inline-css */\n</style>\n");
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
