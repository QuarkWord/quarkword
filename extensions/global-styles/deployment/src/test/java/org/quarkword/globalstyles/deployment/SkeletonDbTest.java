package org.quarkword.globalstyles.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import io.quarkus.arc.Arc;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.blocksrender.GlobalSettings;
import org.quarkword.core.runtime.EmptyGlobalStylesData;
import org.quarkword.core.theme.BlockTemplatesView;
import org.quarkword.core.theme.BlockTemplatesView.TemplateQuery;
import org.quarkword.core.theme.GlobalStylesData;
import org.quarkword.core.theme.ThemeSupportSet;
import org.quarkword.core.theme.Themes;
import org.quarkword.globalstyles.GlobalStyles;
import org.quarkword.globalstyles.ThemeSourceFiles;
import org.quarkword.globalstyles.ThemeSourceSet;
import org.quarkword.globalstyles.runtime.CoreThemeJson;
import org.quarkword.globalstyles.runtime.DefaultThemeSourceFiles;
import org.quarkword.globalstyles.runtime.GlobalStylesConfig;
import org.quarkword.globalstyles.runtime.ResolvedGlobalSettings;
import org.quarkword.globalstyles.runtime.ResolvedGlobalStylesData;

/**
 * The module's application starts without a theme module: the themes come from core's synthetic theme, the core
 * theme.json from the core data, the global styles read interface and the block supports' global settings are the
 * module's, and the block templates read interface answers core's empty default. Every bean is looked
 * up through the container, as the modules that use them do, so none is kept only because this test injects it (the
 * configuration, which is no bean of its own, is injected).
 */
class SkeletonDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = GlobalStylesApp.with(SkeletonDbTest.class)
            .overrideConfigKey("quarkword.theme.synthetic.stylesheet", "qwgs-synthetic")
            .overrideConfigKey("quarkword.theme.synthetic.post-thumbnails", "true");

    /** Where the core data keeps WordPress's core theme.json. */
    private static final String CORE_THEME_JSON = "org/quarkword/wpcoreassets/7.1.3/wp-includes/theme.json";

    @Inject
    GlobalStylesConfig config;

    private static <T> T bean(Class<T> type) {
        return Arc.container().instance(type).get();
    }

    @Test
    void theCoreThemeJsonIsTheCoreDataFile() throws IOException {
        Optional<String> text = bean(CoreThemeJson.class).text();

        assertThat(text).isPresent();
        try (InputStream in = Thread.currentThread().getContextClassLoader().getResourceAsStream(CORE_THEME_JSON)) {
            assertThat(in).isNotNull();
            assertThat(text.get()).isEqualTo(new String(in.readAllBytes(), StandardCharsets.UTF_8));
        }
    }

    @Test
    void theThemesComeFromCoresSyntheticTheme() {
        ThemeSourceFiles sources = bean(ThemeSourceFiles.class);

        assertThat(sources).isInstanceOf(DefaultThemeSourceFiles.class);
        assertThat(sources.activeStylesheet()).isEqualTo("qwgs-synthetic");
        assertThat(sources.installed()).containsExactly(Map.entry("qwgs-synthetic", Optional.empty()));
    }

    @Test
    void theActiveThemeIsReadWithItsSupportsAndNoFile() {
        Optional<ThemeSourceSet> read = bean(ThemeSourceFiles.class).read("qwgs-synthetic");

        assertThat(read).isPresent();
        ThemeSourceSet set = read.get();
        assertThat(set.stylesheet()).isEqualTo("qwgs-synthetic");
        assertThat(set.template()).isEqualTo("qwgs-synthetic");
        assertThat(set.blockTheme()).isFalse();
        assertThat(set.hasThemeJson()).isFalse();
        assertThat(set.compatibleWith()).isEmpty();
        ThemeSupportSet supports = set.supports();
        assertThat(supports.has("post-thumbnails")).isTrue();
        assertThat(supports.features())
                .containsExactly("core-block-patterns", "widgets-block-editor", "post-thumbnails");
        assertThat(supports).isEqualTo(bean(Themes.class).active().supports());
        assertThat(set.themeJson()).isEmpty();
        assertThat(set.parentThemeJson()).isEmpty();
        assertThat(set.styles()).isEmpty();
        assertThat(set.parentStyles()).isEmpty();
        assertThat(set.declaredBlockStyles()).isEmpty();
    }

    @Test
    void aNameNoThemeHasReadsNothing() {
        assertThat(bean(ThemeSourceFiles.class).read("qwgs-missing")).isEmpty();
        assertThat(bean(ThemeSourceFiles.class).read("QWGS-SYNTHETIC")).isEmpty();
    }

    @Test
    void aThemeFileUriIsUnderTheThemesDirectory() {
        ThemeSourceFiles sources = bean(ThemeSourceFiles.class);

        assertThat(sources.themeFileUri("qwgs-synthetic", "http://example.org", "/assets/bg.png"))
                .isEqualTo("http://example.org/wp-content/themes/qwgs-synthetic/assets/bg.png");
        assertThat(sources.themeFileUri("qwgs group/kid", "https://example.org/sub", "a b.png"))
                .isEqualTo("https://example.org/sub/wp-content/themes/qwgs%20group/kid/a b.png");
        assertThat(sources.themeFileUri("qwgs-synthetic", "http://example.org", ""))
                .isEqualTo("http://example.org/wp-content/themes/qwgs-synthetic");
    }

    @Test
    void coresEmptyGlobalStylesDataAnswersAsASiteWithoutThemeData() {
        // the module replaces it; core's default still answers as it did before the module had a bean of its own
        GlobalStylesData data = new EmptyGlobalStylesData();

        assertThat(data.themeStyles().settings().toString()).isEqualTo("{}");
        assertThat(data.themeStyles().styles().toString()).isEqualTo("{}");
        assertThat(data.styleVariations()).isEmpty();
        assertThat(data.userPostId()).isEmpty();
        GlobalStylesData.ThemeStyles user =
                data.userStyles("{\"version\":3,\"isGlobalStylesUserThemeJSON\":true,\"settings\":{\"custom\":{}}}");
        assertThat(user.settings().toString()).isEqualTo("{}");
        assertThat(user.styles().toString()).isEqualTo("{}");
        JsonNode settings = data.globalSettings();
        assertThat(settings.isObject()).isTrue();
        assertThat(settings.isEmpty()).isTrue();
    }

    @Test
    void theModuleAnswersTheGlobalStylesInterfaces() {
        assertThat(bean(GlobalStylesData.class)).isInstanceOf(ResolvedGlobalStylesData.class);
        GlobalSettings settings = bean(GlobalSettings.class);
        assertThat(settings).isInstanceOf(ResolvedGlobalSettings.class);
        // the synthetic theme, outside a site: core's defaults, no theme.json
        assertThat(settings.themeHasThemeJson()).isFalse();
        assertThat(settings.settings().isObject()).isTrue();
        assertThat(settings.settings().isEmpty()).isFalse();
        assertThat(bean(GlobalStyles.class).current().stylesheet()).isEqualTo("qwgs-synthetic");
        assertThat(bean(GlobalStyles.class).current().userPostId()).isEmpty();
    }

    @Test
    void blockTemplatesViewAnswersNone() {
        BlockTemplatesView view = bean(BlockTemplatesView.class);

        assertThat(view.getClass().getName()).startsWith("org.quarkword.core.runtime.EmptyBlockTemplatesView");
        assertThat(view.templates(BlockTemplatesView.TEMPLATE, TemplateQuery.none()))
                .isEqualTo(List.of());
        assertThat(view.templates(BlockTemplatesView.PART, TemplateQuery.none()))
                .isEqualTo(List.of());
        assertThat(view.template("qwgs-synthetic//index", BlockTemplatesView.TEMPLATE, false))
                .isEmpty();
        assertThat(view.lookup("index", false, Optional.empty())).isEmpty();
    }

    @Test
    void theConfigurationHasItsDefaults() {
        assertThat(config.userData().guard()).isTrue();
        assertThat(config.userData().maxSpacingScaleSteps()).isEmpty();
        assertThat(config.userData().maxPresetsPerList()).isEmpty();
        assertThat(config.userData().maxDepth()).isEmpty();
        assertThat(config.cache().maxSites()).isEqualTo(1000);
        assertThat(config.cache().maxBytes().asLongValue()).isEqualTo(64L * 1024 * 1024);
    }
}
