package org.quarkword.globalstyles.deployment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.quarkword.globalstyles.deployment.Styles.bean;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.blocksrender.GlobalSettings;
import org.quarkword.blocksrender.runtime.ScopeAccess;
import org.quarkword.blocksrender.runtime.supports.SettingsSnapshot;
import org.quarkword.core.PostId;
import org.quarkword.core.SiteId;
import org.quarkword.globalstyles.ResolvedStyles;
import org.quarkword.globalstyles.runtime.GlobalStylesResolver;
import org.quarkword.globalstyles.runtime.ResolvedGlobalSettings;
import org.quarkword.globalstyles.runtime.SiteResolution;
import org.quarkword.lib.wpthemejson.Origin;
import org.quarkword.posts.PostChanges;

/**
 * The block supports' global settings are the current site's resolved global styles: its theme's data and its user
 * global styles post, merged; a render scope reads them once.
 */
class ResolvedGlobalSettingsDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = GlobalStylesApp.withThemes(ResolvedGlobalSettingsDbTest.class);

    static final String A = "qwgs-db-a";
    static final String CLASSIC = "qwgs-db-classic";

    @Inject
    @DataSource("quarkword")
    AgroalDataSource dataSource;

    private PostId userPost(SiteId site, String theme, String content) {
        return TestData.stylesPost(dataSource, site, theme, "publish", "2026-01-01T09:00:00Z", content);
    }

    @Test
    void theBlockSupportsReadTheResolvedSettings() {
        assertThat(bean(GlobalSettings.class)).isInstanceOf(ResolvedGlobalSettings.class);
    }

    @Test
    void settingsAreTheSitesResolution() throws Exception {
        SiteId site = TestData.site(dataSource, A);
        PostId post = userPost(site, A, Styles.palette("qwdb-user", "#0c0c0c"));

        SiteResolution expected = Styles.fresh(site, true);
        assertThat(expected.userPostId()).contains(post);
        assertThat(expected.settings().at("/color/palette/custom/0/slug").asText())
                .isEqualTo("qwdb-user");
        Identities.onSite(site, Identities.anonymous(), () -> {
            GlobalSettings settings = bean(GlobalSettings.class);
            assertThat(settings.settings()).isEqualTo(expected.settings());
            assertThat(settings.styles()).isEqualTo(expected.styles());
            assertThat(settings.themeHasThemeJson()).isTrue();
            assertThat(settings.setting("color", "palette"))
                    .contains(expected.settings().at("/color/palette"));
            assertThat(settings.setting("color", "nothing")).isEmpty();
            assertThat(settings.setting("color", "palette", "custom", "0")).isEmpty();
            // every read is a copy
            ((ObjectNode) settings.settings()).removeAll();
            ((ObjectNode) settings.setting("color", "palette").orElseThrow()).removeAll();
            assertThat(settings.settings()).isEqualTo(expected.settings());
            return null;
        });
    }

    @Test
    void aClassicThemeHasNoThemeJson() throws Exception {
        SiteId site = TestData.site(dataSource, CLASSIC);
        Identities.onSite(site, Identities.anonymous(), () -> {
            assertThat(bean(GlobalSettings.class).themeHasThemeJson()).isFalse();
            return null;
        });
        ResolvedStyles styles = Styles.current(site);
        assertThat(styles.stylesheet()).isEqualTo(CLASSIC);
        assertThat(styles.blockTheme()).isFalse();
        assertThat(styles.themeHasThemeJson()).isFalse();
        assertThat(styles.settings()).isEqualTo(Styles.fresh(site, true).settings());
    }

    @Test
    void theResolvedStylesAnswerForTheSiteAndItsTheme() throws Exception {
        SiteId site = TestData.site(dataSource, A);
        String content = "{\"version\":3,\"isGlobalStylesUserThemeJSON\":true,\"styles\":{\"background\":"
                + "{\"backgroundImage\":{\"url\":\"file:./assets/qwdb-bg.png\"}},\"color\":{\"text\":\"#0d0d0d\"}}}";
        PostId post = userPost(site, A, content);

        ResolvedStyles styles = Styles.current(site);
        SiteResolution expected = Styles.fresh(site, true);
        assertThat(styles.stylesheet()).isEqualTo(A);
        assertThat(styles.blockTheme()).isTrue();
        assertThat(styles.themeHasThemeJson()).isTrue();
        assertThat(styles.userPostId()).contains(post);
        assertThat(styles.environment())
                .isSameAs(bean(GlobalStylesResolver.class).bundle(A).environment());
        assertThat(styles.styleVariations()).isEmpty();
        assertThat(styles.merged().rawData()).isEqualTo(expected.merged().rawData());
        for (Origin origin : Origin.values()) {
            assertThat(styles.merged(origin).rawData())
                    .as(origin.name())
                    .isEqualTo(expected.merged(origin).rawData());
        }
        assertThat(styles.merged(Origin.THEME)
                        .rawData()
                        .at("/styles/color/text")
                        .isMissingNode())
                .isTrue();
        assertThat(styles.settings()).isEqualTo(expected.settings());
        assertThat(styles.styles()).isEqualTo(expected.styles());
        // a theme file reference resolves under the theme's folder of the given site address
        JsonNode resolved = styles.mergedWithThemeFileUris("http://example.org").rawData();
        assertThat(resolved.at("/styles/background/backgroundImage/url").asText())
                .isEqualTo("http://example.org/wp-content/themes/qwgs-db-a/assets/qwdb-bg.png");
        assertThat(styles.merged()
                        .rawData()
                        .at("/styles/background/backgroundImage/url")
                        .asText())
                .isEqualTo("file:./assets/qwdb-bg.png");
        // read twice, the site's styles are the ones kept
        assertThat(Styles.current(site)).isSameAs(styles);
    }

    @Test
    void aRenderScopeReadsTheSettingsOnce() throws Exception {
        SiteId site = TestData.site(dataSource, A);
        PostId post = userPost(site, A, Styles.palette("qwdb-before", "#0e0e0e"));

        Identities.onSite(site, Identities.anonymous(), () -> {
            SettingsSnapshot first = SettingsSnapshot.of(ScopeAccess.current());
            assertThat(first.settings().at("/color/palette/custom/0/slug").asText())
                    .isEqualTo("qwdb-before");
            // the post changes, and the change is committed, while the request renders
            List<Object> saved = Races.run(List.of(() -> {
                Styles.update(
                        site,
                        post,
                        PostChanges.builder()
                                .content(Styles.palette("qwdb-after", "#0f0f0f"))
                                .build());
                return "saved";
            }));
            assertThat(saved).containsExactly("saved");
            SettingsSnapshot second = SettingsSnapshot.of(ScopeAccess.current());
            assertThat(second).isSameAs(first);
            assertThat(second.settings().at("/color/palette/custom/0/slug").asText())
                    .isEqualTo("qwdb-before");
            // a read outside the snapshot sees the change
            assertThat(bean(GlobalSettings.class)
                            .settings()
                            .at("/color/palette/custom/0/slug")
                            .asText())
                    .isEqualTo("qwdb-after");
            return null;
        });
    }
}
