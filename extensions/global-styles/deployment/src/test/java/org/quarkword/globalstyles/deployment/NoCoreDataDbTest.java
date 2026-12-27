package org.quarkword.globalstyles.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.maven.dependency.ArtifactKey;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.core.SiteId;
import org.quarkword.globalstyles.FrontStyles;
import org.quarkword.globalstyles.runtime.CoreThemeJson;

/**
 * Without the WordPress core data on the class path the application starts, says once that the global styles have no
 * core defaults, and every site's styles still answer: its theme's and its user post's, without core's; so do the
 * global styles its pages print.
 */
@EnabledIfSystemProperty(named = "without.optional.modules", matches = "wp-core-assets")
class NoCoreDataDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = GlobalStylesApp.withThemes(NoCoreDataDbTest.class)
            .setExcludedDependencies(
                    Set.of(ArtifactKey.of("org.quarkword.testing", "quarkword-test-wp-core-blocks", "", "jar")))
            .setLogRecordPredicate(record -> record.getLoggerName().equals(CoreThemeJson.class.getName()))
            .assertLogRecords(records -> assertThat(records)
                    .extracting(record -> record.getMessage())
                    .containsExactly("QuarkWord: the WordPress core data (org.quarkword:quarkword-wp-core-assets) is"
                            + " not on the class path, so the global styles have no core defaults"));

    static final String A = "qwgs-db-a";

    @Inject
    @DataSource("quarkword")
    AgroalDataSource dataSource;

    @Test
    void everySiteStillAnswers() throws Exception {
        SiteId site = TestData.site(dataSource, A);
        TestData.stylesPost(
                dataSource, site, A, "publish", "2026-01-01T09:00:00Z", Styles.palette("qwdb-nocore", "#151515"));

        JsonNode settings = Styles.settings(site);
        assertThat(settings.at("/color/palette/default")).isEmpty();
        assertThat(settings.at("/color/palette/theme/0/slug").asText()).isEqualTo("qwdb-sand");
        assertThat(settings.at("/color/palette/custom/0/slug").asText()).isEqualTo("qwdb-nocore");
        assertThat(settings).isEqualTo(Styles.fresh(site, true).settings());
        assertThat(Styles.current(site).themeHasThemeJson()).isTrue();

        SiteId bare = TestData.site(dataSource, A);
        assertThat(Styles.settings(bare).at("/color/palette/theme/0/slug").asText())
                .isEqualTo("qwdb-sand");
    }

    @Test
    void frontStylesWithoutCoreData() throws Exception {
        SiteId site = TestData.site(dataSource, A);
        TestData.stylesPost(
                dataSource, site, A, "publish", "2026-01-01T09:00:00Z", Styles.palette("qwdb-nocore-page", "#161616"));

        FrontStyles front = Styles.front(site, "http://example.org");
        List<String> items = front.items(Set.of("wp-block-paragraph")::contains);
        assertThat(items).isNotEmpty();
        assertThat(items.get(0)).contains("qwdb-sand", "qwdb-nocore-page", "#161616");
        assertThat(items)
                .isEqualTo(FrontStyles.of(Styles.current(site), "http://example.org")
                        .items(Set.of("wp-block-paragraph")::contains));
        assertThat(Styles.front(site, "http://example.org")).isSameAs(front);
    }
}
