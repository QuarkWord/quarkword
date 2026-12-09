package org.quarkword.coreblocks.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URL;
import java.net.URLClassLoader;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Test;
import org.quarkword.testing.wpcoreblocks.CoreBlockFixtures;

/**
 * The style handles WordPress registers for the theme's kind: the core blocks' handles (the per-block {@code -theme}
 * ones under a block theme only), the shared ones, and the audio and video players' style.
 */
class CoreStyleRegistryTest {

    private static final ClasspathCoreAssetData DATA =
            new ClasspathCoreAssetData(CoreStyleRegistryTest.class.getClassLoader());

    @Test
    void aClassicThemeRegistersNoPerBlockThemeHandle() {
        CoreStyleRegistry registry = new CoreStyleRegistry(DATA, () -> false);
        assertThat(registry.handles()).isEqualTo(withPlayers(CoreBlockFixtures.styleHandles(false)));
        assertThat(registry.registered("wp-block-paragraph")).isTrue();
        assertThat(registry.registered("wp-block-paragraph-editor")).isTrue();
        assertThat(registry.registered("wp-block-paragraph-theme")).isFalse();
        assertThat(registry.registered("wp-block-library-theme")).isTrue();
    }

    @Test
    void aBlockThemeRegistersThePerBlockThemeHandles() {
        CoreStyleRegistry registry = new CoreStyleRegistry(DATA, () -> true);
        assertThat(registry.handles()).isEqualTo(withPlayers(CoreBlockFixtures.styleHandles(true)));
        assertThat(registry.registered("wp-block-paragraph-theme")).isTrue();
    }

    @Test
    void theThemeKindIsAskedOnEveryCall() {
        AtomicBoolean blockTheme = new AtomicBoolean(false);
        CoreStyleRegistry registry = new CoreStyleRegistry(DATA, blockTheme::get);
        assertThat(registry.registered("wp-block-paragraph-theme")).isFalse();
        blockTheme.set(true);
        assertThat(registry.registered("wp-block-paragraph-theme")).isTrue();
        assertThat(registry.handles()).isEqualTo(withPlayers(CoreBlockFixtures.styleHandles(true)));
        blockTheme.set(false);
        assertThat(registry.registered("wp-block-paragraph-theme")).isFalse();
    }

    @Test
    void handlesWithoutAStylesheetAreRegistered() {
        for (boolean blockTheme : new boolean[] {false, true}) {
            CoreStyleRegistry registry = new CoreStyleRegistry(DATA, () -> blockTheme);
            // php: wp-block-query and wp-block-shortcode are registered with src false
            assertThat(registry.handles().get("wp-block-query")).isEqualTo(Optional.empty());
            assertThat(registry.handles().get("wp-block-shortcode")).isEqualTo(Optional.empty());
            // php: wp-mediaelement is registered with this stylesheet on every theme
            assertThat(registry.handles().get("wp-mediaelement"))
                    .isEqualTo(Optional.of("wp-includes/js/mediaelement/wp-mediaelement.min.css"));
            assertThat(registry.registered("qw-unknown")).isFalse();
        }
    }

    @Test
    void withoutTheDataEveryHandleCountsAsRegistered() throws Exception {
        try (URLClassLoader empty = new URLClassLoader(new URL[0], null)) {
            CoreStyleRegistry registry = new CoreStyleRegistry(new ClasspathCoreAssetData(empty), () -> false);
            assertThat(registry.handles()).isEmpty();
            assertThat(registry.registered("wp-block-paragraph")).isTrue();
            assertThat(registry.registered("qw-unknown")).isTrue();
        }
    }

    private static Map<String, Optional<String>> withPlayers(Map<String, Optional<String>> core) {
        Map<String, Optional<String>> all = new LinkedHashMap<>(core);
        all.put("wp-mediaelement", Optional.of("wp-includes/js/mediaelement/wp-mediaelement.min.css"));
        return all;
    }
}
