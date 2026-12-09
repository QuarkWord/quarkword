package org.quarkword.coreblocks.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.blocksrender.GlobalSettings;
import org.quarkword.blocksrender.ThemeSupports;

/** The markup comparison's settings beans answer what WordPress answers for the theme (php, so with -Pwp-parity). */
@EnabledIfSystemProperty(named = "wp.version", matches = ".+")
class RecordedThemeSettingsTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = RecordedThemeSettings.install("lb", RecordedThemeSettingsTest.class);

    @Inject
    GlobalSettings settings;

    @Inject
    ThemeSupports supports;

    @Test
    void lbSettingsComeFromWordPress() {
        assertThat(settings.setting("blocks", "core/image", "lightbox", "enabled"))
                .hasValueSatisfying(node -> assertThat(node.booleanValue()).isTrue());
        assertThat(settings.style("blocks", "core/gallery", "spacing", "blockGap"))
                .hasValueSatisfying(node -> assertThat(node.asText()).isEqualTo("2rem"));
        assertThat(settings.themeHasThemeJson()).isTrue();
        assertThat(supports.blockTheme()).isTrue();
        assertThat(supports.stylesheet()).isEqualTo("lb");
        assertThat(supports.has("html5", "caption")).isTrue();
        assertThat(supports.contentWidth()).isEmpty();
    }
}
