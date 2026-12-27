package org.quarkword.globalstyles.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.core.SiteId;

/** The user-origin guard is a switch: turned off, the user's values are served as stored, as WordPress serves them. */
class UnguardedUserPostDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = GlobalStylesApp.withThemes(UnguardedUserPostDbTest.class)
            .overrideConfigKey("quarkword.global-styles.user-data.guard", "false");

    static final String A = "qwgs-db-a";

    /** A user palette holding a colour that would close its rule and add one of its own. */
    static final String INJECTING = "{\"version\":3,\"isGlobalStylesUserThemeJSON\":true,\"settings\":{\"color\":"
            + "{\"palette\":[{\"slug\":\"qwdb-safe\",\"color\":\"#121212\",\"name\":\"Safe\"},"
            + "{\"slug\":\"qwdb-bad\",\"color\":\"red;}body{display:none\",\"name\":\"Bad\"}]}}}";

    @Inject
    @DataSource("quarkword")
    AgroalDataSource dataSource;

    @Test
    void theStoredValuesAreServed() throws Exception {
        SiteId site = TestData.site(dataSource, A);
        TestData.stylesPost(dataSource, site, A, "publish", "2026-01-01T09:00:00Z", INJECTING);

        assertThat(Styles.settings(site).at("/color/palette/custom").toString())
                .isEqualTo("[{\"slug\":\"qwdb-safe\",\"color\":\"#121212\",\"name\":\"Safe\"},"
                        + "{\"slug\":\"qwdb-bad\",\"color\":\"red;}body{display:none\",\"name\":\"Bad\"}]");
        assertThat(Styles.settings(site)).isEqualTo(Styles.fresh(site, false).settings());
    }
}
