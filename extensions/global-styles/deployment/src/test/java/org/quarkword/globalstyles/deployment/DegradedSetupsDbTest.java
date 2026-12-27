package org.quarkword.globalstyles.deployment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.quarkword.globalstyles.deployment.Styles.bean;

import com.fasterxml.jackson.databind.JsonNode;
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
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.core.SiteContext;
import org.quarkword.core.SiteId;
import org.quarkword.core.theme.ThemeSupportSet;
import org.quarkword.core.theme.Themes;
import org.quarkword.globalstyles.ResolvedStyles;
import org.quarkword.globalstyles.ThemeSourceFiles;
import org.quarkword.globalstyles.ThemeSourceSet;
import org.quarkword.globalstyles.runtime.DefaultThemeSourceFiles;
import org.quarkword.lib.wpthemejson.Origin;

/**
 * Degraded set-ups still serve every global settings read: the default theme sources (core's synthetic theme, no
 * files), a theme whose {@code theme.json} does not decode, one without {@code version}, one whose files cannot be read
 * at all, a stylesheet no installed theme has, and a site without user post. Each answers, and a theme that fails is
 * read once, not on every read.
 */
class DegradedSetupsDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app =
            GlobalStylesApp.withThemes(DegradedSetupsDbTest.class, DegradedThemeSourceFiles.class);

    static final String UNDECODABLE = "qwgs-deg-undecodable";
    static final String NO_VERSION = "qwgs-deg-noversion";
    static final String UNREADABLE = "qwgs-deg-unreadable";

    /**
     * The test themes of this class, by the site's {@code stylesheet} option; any other site reads the default theme
     * sources, core's synthetic theme.
     */
    @Alternative
    @Priority(2)
    @ApplicationScoped
    public static class DegradedThemeSourceFiles implements ThemeSourceFiles {

        static final AtomicInteger UNREADABLE_READS = new AtomicInteger();

        static final Map<String, String> THEME_JSON = Map.of(
                UNDECODABLE, "{\"version\": 3, \"settings\": {\"color\": ",
                NO_VERSION,
                        "{\"settings\":{\"color\":{\"palette\":[{\"slug\":\"qwdeg\",\"color\":\"#141414\","
                                + "\"name\":\"Qwdeg\"}]}}}",
                UNREADABLE, "{\"version\":3}");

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
                if (site.isResolved()) {
                    String named = site.options().string("stylesheet", "");
                    if (THEME_JSON.containsKey(named) || named.equals("qwgs-deg-missing")) {
                        return named;
                    }
                }
            } catch (ContextNotActiveException e) {
                // no site
            }
            return fallback().activeStylesheet();
        }

        @Override
        public Map<String, Optional<String>> installed() {
            Map<String, Optional<String>> installed =
                    new LinkedHashMap<>(fallback().installed());
            for (String theme : List.of(UNDECODABLE, NO_VERSION, UNREADABLE)) {
                installed.put(theme, Optional.empty());
            }
            return installed;
        }

        @Override
        public Optional<ThemeSourceSet> read(String stylesheet) {
            if (stylesheet.equals(UNREADABLE)) {
                UNREADABLE_READS.incrementAndGet();
                throw new IllegalStateException("the theme's files cannot be read");
            }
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

    /** The site's settings answer: an object holding core's defaults; the read's styles. */
    private static ResolvedStyles answers(SiteId site) throws Exception {
        JsonNode settings = Styles.settings(site);
        assertThat(settings.isObject()).isTrue();
        assertThat(settings.at("/color/palette/default").isArray()).isTrue();
        ResolvedStyles styles = Styles.current(site);
        assertThat(styles.userPostId()).isEmpty();
        return styles;
    }

    @Test
    void everySetupAnswers() throws Exception {
        String synthetic = bean(Themes.class).active().stylesheet();

        // the default theme sources: core's synthetic theme, no theme.json, no user post
        ResolvedStyles plain = answers(TestData.site(dataSource));
        assertThat(plain.stylesheet()).isEqualTo(synthetic);
        assertThat(plain.themeHasThemeJson()).isFalse();
        assertThat(plain.blockTheme()).isFalse();

        // a theme.json that does not decode counts as one, and holds nothing
        ResolvedStyles undecodable = answers(TestData.site(dataSource, UNDECODABLE));
        assertThat(undecodable.stylesheet()).isEqualTo(UNDECODABLE);
        assertThat(undecodable.themeHasThemeJson()).isTrue();
        assertThat(undecodable.merged(Origin.THEME).rawData().at("/settings/color/palette/theme"))
                .isEmpty();

        // a theme.json without version is read as holding no data
        ResolvedStyles noVersion = answers(TestData.site(dataSource, NO_VERSION));
        assertThat(noVersion.settings().at("/color/palette/theme")).isEmpty();

        // a theme whose files cannot be read is read as holding none, once
        SiteId unreadable = TestData.site(dataSource, UNREADABLE);
        ResolvedStyles none = answers(unreadable);
        assertThat(none.stylesheet()).isEqualTo(UNREADABLE);
        assertThat(none.themeHasThemeJson()).isFalse();
        for (int again = 0; again < 20; again++) {
            answers(TestData.site(dataSource, UNREADABLE));
        }
        assertThat(DegradedThemeSourceFiles.UNREADABLE_READS.get()).isEqualTo(1);

        // a stylesheet no installed theme has reads the default theme
        ResolvedStyles missing = answers(TestData.site(dataSource, "qwgs-deg-missing"));
        assertThat(missing.stylesheet()).isEqualTo(synthetic);
    }
}
