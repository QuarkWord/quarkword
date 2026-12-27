package org.quarkword.globalstyles.deployment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.quarkword.globalstyles.deployment.Styles.bean;

import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.context.ContextNotActiveException;
import jakarta.enterprise.inject.Alternative;
import jakarta.inject.Inject;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.core.SiteContext;
import org.quarkword.core.SiteId;
import org.quarkword.core.theme.ThemeSupportSet;
import org.quarkword.core.theme.Themes;
import org.quarkword.globalstyles.FrontStyles;
import org.quarkword.globalstyles.PageGlobalStyles;
import org.quarkword.globalstyles.ThemeSourceFiles;
import org.quarkword.globalstyles.ThemeSourceSet;
import org.quarkword.globalstyles.runtime.DefaultThemeSourceFiles;
import org.quarkword.globalstyles.runtime.GlobalStylesResolver;
import org.quarkword.globalstyles.runtime.ResolutionLog;

/**
 * Degraded set-ups still serve every page's global styles: the default theme sources (core's synthetic theme, no
 * files), a theme whose {@code theme.json} does not decode, a theme whose custom CSS holds a closing style tag, a site
 * without user post, and a read outside any site. Each answers, and the notices of front styles are logged once per
 * front styles built: once per version of a site's styles and page address, however many pages read them.
 */
class DegradedPageStylesDbTest {

    static final String UNDECODABLE = "qwgs-pdeg-undecodable";
    static final String NOTICED = "qwgs-pdeg-noticed";

    static final String SITE_URL = "http://example.org";
    static final String OTHER_URL = "https://example.org";

    /** A log line's place: what precedes its notice, the site's number written {@code N}. */
    private static String place(String message) {
        String place = message.substring(0, message.indexOf(": "));
        return place.startsWith("Site ") ? "Site N" + place.substring(place.indexOf(',')) : place;
    }

    @RegisterExtension
    static final QuarkusExtensionTest app = GlobalStylesApp.withThemes(
                    DegradedPageStylesDbTest.class, PageThemeSourceFiles.class)
            .setLogRecordPredicate(record -> record.getLoggerName().equals(ResolutionLog.class.getName())
                    && record.getMessage().contains(" pages of "))
            .assertLogRecords(records -> {
                // one line per front styles built: two addresses of the first site, the second site's address before
                // and after its styles were resolved again, and the theme's own styles outside a site once
                assertThat(records)
                        .extracting(record -> place(record.getMessage()))
                        .containsExactlyInAnyOrder(
                                "Site N, theme " + NOTICED + ", pages of " + SITE_URL,
                                "Site N, theme " + NOTICED + ", pages of " + OTHER_URL,
                                "Site N, theme " + NOTICED + ", pages of " + SITE_URL,
                                "Site N, theme " + NOTICED + ", pages of " + SITE_URL,
                                "Theme " + NOTICED + ", pages of " + SITE_URL);
            });

    /**
     * The test themes of this class, by the site's {@code stylesheet} option; outside a site the theme whose custom
     * CSS holds a closing style tag; any other site reads the default theme sources, core's synthetic theme.
     */
    @Alternative
    @Priority(2)
    @ApplicationScoped
    public static class PageThemeSourceFiles implements ThemeSourceFiles {

        static final Map<String, String> THEME_JSON = Map.of(
                UNDECODABLE, "{\"version\": 3, \"settings\": {\"color\": ",
                NOTICED, "{\"version\":3,\"styles\":{\"css\":\"body{--qwgs-pdeg:1}</style>x\"}}");

        @Inject
        SiteContext site;

        @Inject
        Themes themes;

        private DefaultThemeSourceFiles fallback() {
            return new DefaultThemeSourceFiles(themes);
        }

        @Override
        public String activeStylesheet() {
            try {
                if (!site.isResolved()) {
                    return NOTICED;
                }
                String named = site.options().string("stylesheet", "");
                if (THEME_JSON.containsKey(named)) {
                    return named;
                }
            } catch (ContextNotActiveException e) {
                return NOTICED;
            }
            return fallback().activeStylesheet();
        }

        @Override
        public Map<String, Optional<String>> installed() {
            Map<String, Optional<String>> installed =
                    new LinkedHashMap<>(fallback().installed());
            for (String theme : THEME_JSON.keySet()) {
                installed.put(theme, Optional.empty());
            }
            return installed;
        }

        @Override
        public Optional<ThemeSourceSet> read(String stylesheet) {
            String text = THEME_JSON.get(stylesheet);
            if (text == null) {
                return fallback().read(stylesheet);
            }
            return Optional.of(new ThemeSourceSet(
                    stylesheet,
                    stylesheet,
                    true,
                    true,
                    Optional.empty(),
                    ThemeSupportSet.builder().build(),
                    Optional.of(text),
                    false,
                    Optional.empty(),
                    List.of(),
                    List.of(),
                    Map.of()));
        }

        @Override
        public String themeFileUri(String stylesheet, String siteUrl, String path) {
            return fallback().themeFileUri(stylesheet, siteUrl, path);
        }
    }

    @Inject
    @DataSource("quarkword")
    AgroalDataSource dataSource;

    /** The site's page styles answer, equal to those built now from its own resolved styles, without user post. */
    private static FrontStyles answers(SiteId site, String siteUrl) throws Exception {
        FrontStyles page = Styles.front(site, siteUrl);
        assertThat(Styles.current(site).userPostId()).isEmpty();
        FrontStyles now = FrontStyles.of(Styles.current(site), siteUrl);
        assertThat(page.allItems()).isEqualTo(now.allItems());
        assertThat(page.items(handle -> false)).isEqualTo(now.items(handle -> false));
        assertThat(page.items(handle -> false)).isNotEmpty();
        return page;
    }

    @Test
    void everySetupServesPages() throws Exception {
        // the default theme sources: core's synthetic theme, no theme.json, no user post
        answers(TestData.site(dataSource), SITE_URL);

        // a theme.json that does not decode: core's styles alone
        SiteId undecodable = TestData.site(dataSource, UNDECODABLE);
        FrontStyles broken = answers(undecodable, SITE_URL);
        assertThat(Styles.current(undecodable).stylesheet()).isEqualTo(UNDECODABLE);
        assertThat(broken.warnings()).isEmpty();

        // custom CSS holding a closing style tag: the page still gets its items, and the notice is logged once per
        // site and page address however many pages read them
        SiteId first = TestData.site(dataSource, NOTICED);
        SiteId second = TestData.site(dataSource, NOTICED);
        FrontStyles noticed = answers(first, SITE_URL);
        assertThat(noticed.warnings()).hasSize(1);
        assertThat(noticed.items(handle -> false).get(0)).contains("--qwgs-pdeg:1");
        for (int page = 0; page < 20; page++) {
            assertThat(Styles.front(first, SITE_URL)).isSameAs(noticed);
            answers(first, OTHER_URL);
            answers(second, SITE_URL);
        }

        // the second site's styles resolved again: their front styles are built once more, and log once more
        FrontStyles before = Styles.front(second, SITE_URL);
        bean(GlobalStylesResolver.class).drop(second);
        FrontStyles after = Styles.front(second, SITE_URL);
        assertThat(after).isNotSameAs(before);
        for (int page = 0; page < 20; page++) {
            assertThat(Styles.front(second, SITE_URL)).isSameAs(after);
        }

        // outside a site: the default theme's styles without user data, never kept, so no site reads them later
        PageGlobalStyles page = bean(PageGlobalStyles.class);
        FrontStyles outside = page.front(SITE_URL);
        assertThat(outside.items(handle -> false).get(0)).contains("--qwgs-pdeg:1");
        assertThat(outside.warnings()).hasSize(1);
        FrontStyles again = page.front(SITE_URL);
        assertThat(again).isNotSameAs(outside);
        assertThat(again.allItems()).isEqualTo(outside.allItems());
    }
}
