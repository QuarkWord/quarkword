package org.quarkword.theme.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.node.TextNode;
import io.quarkus.arc.Arc;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.blocksrender.GlobalSettings;
import org.quarkword.core.SiteId;
import org.quarkword.globalstyles.runtime.ResolvedGlobalSettings;
import org.quarkword.multisite.NewSite;
import org.quarkword.multisite.Sites;
import org.quarkword.persistence.SiteScope;
import org.quarkword.persistence.runtime.OptionWrites;
import org.quarkword.security.SystemIdentity;

/**
 * With the theme module the block supports read the settings the global styles module resolves for each site's active
 * theme, on both databases: whether the theme has a {@code theme.json} ({@code wp_theme_has_theme_json()}: the theme's
 * own or its parent's) and the theme's own presets.
 */
class GlobalSettingsBeanDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = ThemeApp.with(
                    RegistryThemeSourceFilesDbTest::themes,
                    GlobalSettingsBeanDbTest.class,
                    RegistryThemeSourceFilesDbTest.class,
                    Jdbc.class)
            .overrideConfigKey("quarkword.theme.default", "qwsrc");

    @Inject
    GlobalSettings settings;

    @Inject
    Sites sites;

    @Inject
    SiteScope scope;

    @Inject
    OptionWrites options;

    @Inject
    SystemIdentity system;

    @Test
    void theGlobalStylesModuleAnswers() {
        assertThat(Arc.container().instance(GlobalSettings.class).getBean().getBeanClass())
                .isEqualTo(ResolvedGlobalSettings.class);
    }

    @Test
    void themeJsonFollowsTheActiveTheme() throws Exception {
        // without a site: the default theme, which has a theme.json
        assertThat(settings.themeHasThemeJson()).isTrue();
        SiteId site = system.call(() -> sites.create(NewSite.of(
                        "settings-" + UUID.randomUUID().toString().substring(0, 8) + ".test", "/", "Settings"))
                .id());
        assertThat(on(site, "qwsrc")).isTrue();
        assertThat(paletteOn(site)).isEqualTo("[{\"slug\":\"src-ink\",\"name\":\"Ink\",\"color\":\"#123456\"}]");
        // a child without a theme.json of its own reads its parent's
        assertThat(on(site, "qwsrckid")).isTrue();
        assertThat(paletteOn(site)).isEqualTo("[{\"slug\":\"src-ink\",\"name\":\"Ink\",\"color\":\"#123456\"}]");
        // a child with its own over a classic parent
        assertThat(on(site, "qwsrcown")).isTrue();
        assertThat(paletteOn(site)).isEqualTo("[{\"slug\":\"own\",\"name\":\"Own\",\"color\":\"#654321\"}]");
        // a classic theme: no theme.json and no theme palette
        assertThat(on(site, "qwclassicb")).isFalse();
        assertThat(paletteOn(site)).isEqualTo("null");
    }

    /** Makes {@code stylesheet} the site's theme and answers whether the site's settings say it has a theme.json. */
    private boolean on(SiteId site, String stylesheet) throws Exception {
        scope.run(site, () -> options.set(site, "stylesheet", TextNode.valueOf(stylesheet), true));
        return scope.call(site, () -> settings.themeHasThemeJson());
    }

    /** The theme origin's colour palette in the site's resolved settings, as JSON; {@code null} without one. */
    private String paletteOn(SiteId site) throws Exception {
        return scope.call(
                site,
                () -> settings.setting("color", "palette", "theme")
                        .map(Object::toString)
                        .orElse("null"));
    }
}
