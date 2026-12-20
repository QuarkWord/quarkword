package org.quarkword.core.runtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.JsonNode;
import io.quarkus.runtime.configuration.ConfigurationException;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.quarkword.core.theme.ActiveTheme;
import org.quarkword.core.theme.ThemeInfo;
import org.quarkword.core.theme.ThemeSupportSet;

/**
 * The synthetic theme: by default it has what WordPress 7.1.3 gives a classic theme declaring nothing, and each key
 * declares a feature as the theme's {@code add_theme_support} call would store it. Every expected value is what
 * WordPress stored for the same declaration.
 */
class SyntheticThemesTest {

    @Test
    void declaresNothingByDefault() {
        ThemeSupportSet supports = new SyntheticThemes(new Config()).active().supports();

        assertThat(supports.features()).containsExactly("core-block-patterns", "widgets-block-editor");
        assertThat(supports.has("post-thumbnails")).isFalse();
        assertThat(supports.has("html5")).isFalse();
        assertThat(supports.has("html5", "caption")).isFalse();
        assertThat(supports.has("align-wide")).isFalse();
        assertThat(supports.has("responsive-embeds")).isFalse();
        assertThat(supports.has("editor-styles")).isFalse();
        assertThat(supports.has("post-formats")).isFalse();
        assertThat(supports.has("title-tag")).isFalse();
    }

    @Test
    void configuredFeaturesAsWordPressStoresThem() {
        Config config = new Config();
        config.html5 = Optional.of(List.of("caption", "gallery"));
        config.postFormats = Optional.of(List.of("video", "aside"));
        config.flags = Set.of(
                "align-wide",
                "automatic-feed-links",
                "customize-selective-refresh-widgets",
                "dark-editor-style",
                "disable-custom-colors",
                "disable-custom-font-sizes",
                "disable-custom-gradients",
                "disable-layout-styles",
                "editor-styles",
                "post-thumbnails",
                "responsive-embeds",
                "title-tag",
                "wp-block-styles");
        ThemeSupportSet supports = new SyntheticThemes(config).active().supports();

        assertThat(supports.features())
                .containsExactly(
                        "core-block-patterns",
                        "widgets-block-editor",
                        "html5",
                        "post-formats",
                        "align-wide",
                        "automatic-feed-links",
                        "customize-selective-refresh-widgets",
                        "dark-editor-style",
                        "disable-custom-colors",
                        "disable-custom-font-sizes",
                        "disable-custom-gradients",
                        "disable-layout-styles",
                        "editor-styles",
                        "post-thumbnails",
                        "responsive-embeds",
                        "title-tag",
                        "wp-block-styles");
        assertThat(text(supports.get("html5"))).isEqualTo("[[\"caption\",\"gallery\"]]");
        assertThat(text(supports.get("post-formats"))).isEqualTo("[[\"video\",\"aside\"]]");
        for (String flag : config.flags) {
            assertThat(text(supports.get(flag))).as(flag).isEqualTo("true");
        }
        assertThat(supports.has("html5", "caption")).isTrue();
        assertThat(supports.has("html5", "search-form")).isFalse();
        assertThat(supports.has("post-formats", "aside")).isTrue();
        assertThat(supports.has("post-thumbnails", "page")).isTrue();
    }

    @Test
    void blockThemeGetsBlockDefaults() {
        Config config = new Config();
        config.blockTheme = true;
        config.flags = Set.of("align-wide");
        ActiveTheme active = new SyntheticThemes(config).active();

        assertThat(active.blockTheme()).isTrue();
        assertThat(active.supports().features())
                .containsExactly(
                        "core-block-patterns",
                        "post-thumbnails",
                        "responsive-embeds",
                        "editor-styles",
                        "html5",
                        "automatic-feed-links",
                        "widgets-block-editor",
                        "block-templates",
                        "align-wide");
        assertThat(text(active.supports().get("html5")))
                .isEqualTo("[[\"comment-form\",\"comment-list\",\"search-form\",\"gallery\",\"caption\",\"style\","
                        + "\"script\"]]");
        assertThat(text(active.supports().get("post-thumbnails"))).isEqualTo("true");
        assertThat(text(active.supports().get("block-templates"))).isEqualTo("true");
    }

    @Test
    void urisFollowTheGivenSiteUrl() {
        ActiveTheme active = new SyntheticThemes(new Config()).active();

        assertThat(active.stylesheetDirectoryUri("http://example.org/sub"))
                .isEqualTo("http://example.org/sub/wp-content/themes/quarkword");
        assertThat(active.templateDirectoryUri("http://example.org/sub"))
                .isEqualTo("http://example.org/sub/wp-content/themes/quarkword");
        assertThat(active.stylesheetDirectoryUri("https://example.org"))
                .isEqualTo("https://example.org/wp-content/themes/quarkword");
        assertThat(active.templateDirectoryUri("https://example.org"))
                .isEqualTo("https://example.org/wp-content/themes/quarkword");
    }

    @Test
    void withoutASiteTheDefault() {
        Config config = new Config();
        config.stylesheet = "qwclassic";
        config.contentWidth = OptionalInt.of(600);
        SyntheticThemes themes = new SyntheticThemes(config);
        ActiveTheme active = themes.active();
        ThemeInfo theme = active.theme();

        // no option and no request is read: every call, with or without a site, answers the one theme
        assertThat(themes.active()).isSameAs(active);
        assertThat(themes.installed()).containsExactly(theme);
        assertThat(themes.find("qwclassic")).contains(theme);
        assertThat(themes.find("QWClassic")).isEmpty();
        assertThat(themes.find("quarkword")).isEmpty();
        assertThat(themes.find(null)).isEmpty();
        assertThat(active.stylesheet()).isEqualTo("qwclassic");
        assertThat(active.template()).isEqualTo("qwclassic");
        assertThat(active.parent()).isEmpty();
        assertThat(active.contentWidth()).isEqualTo(OptionalInt.of(600));
        assertThat(active.blockTheme()).isFalse();
        assertThat(active.hasThemeJson()).isFalse();
        assertThat(theme.child()).isFalse();
        assertThat(theme.headers())
                .containsExactly(
                        Map.entry("Name", "QuarkWord"),
                        Map.entry("ThemeURI", ""),
                        Map.entry("Description", "The synthetic theme QuarkWord serves to the block editor."),
                        Map.entry("Author", ""),
                        Map.entry("AuthorURI", ""),
                        Map.entry("Version", ""),
                        Map.entry("Template", ""),
                        Map.entry("Status", "publish"),
                        Map.entry("TextDomain", ""),
                        Map.entry("DomainPath", ""),
                        Map.entry("RequiresWP", ""),
                        Map.entry("RequiresPHP", ""),
                        Map.entry("UpdateURI", ""));
        assertThat(theme.display())
                .containsExactly(
                        Map.entry("Name", "QuarkWord"),
                        Map.entry("ThemeURI", ""),
                        Map.entry("Description", "The synthetic theme QuarkWord serves to the block editor."),
                        Map.entry("Author", "Anonymous"),
                        Map.entry("AuthorURI", ""),
                        Map.entry("Tags", ""));
        assertThat(theme.tags().toString()).isEqualTo("[]");
        assertThat(theme.screenshot()).isEmpty();
        assertThat(theme.compatibleWith()).isEmpty();
    }

    @Test
    void unknownValuesAreRefusedNamingKeyAndValue() {
        Config html5 = new Config();
        html5.html5 = Optional.of(List.of("caption", "none"));
        assertThatThrownBy(() -> new SyntheticThemes(html5))
                .isInstanceOf(ConfigurationException.class)
                .hasMessageContaining("quarkword.theme.synthetic.html5 names none");

        Config formats = new Config();
        formats.postFormats = Optional.of(List.of("aside", "standard"));
        assertThatThrownBy(() -> new SyntheticThemes(formats))
                .isInstanceOf(ConfigurationException.class)
                .hasMessageContaining("quarkword.theme.synthetic.post-formats names standard");

        Config both = new Config();
        both.html5 = Optional.of(List.of("Caption"));
        both.postFormats = Optional.of(List.of("nope"));
        assertThatThrownBy(() -> new SyntheticThemes(both))
                .isInstanceOf(ConfigurationException.class)
                .hasMessageContaining("quarkword.theme.synthetic.html5 names Caption")
                .hasMessageContaining("quarkword.theme.synthetic.post-formats names nope");
    }

    private static String text(Optional<JsonNode> value) {
        return value.map(JsonNode::toString).orElse("false");
    }

    /** A configuration with the defaults, whose fields a test changes. */
    static final class Config implements SyntheticThemeConfig {

        String stylesheet = "quarkword";
        boolean blockTheme;
        OptionalInt contentWidth = OptionalInt.empty();
        Optional<List<String>> html5 = Optional.empty();
        Optional<List<String>> postFormats = Optional.empty();
        Set<String> flags = Set.of();

        @Override
        public String stylesheet() {
            return stylesheet;
        }

        @Override
        public boolean blockTheme() {
            return blockTheme;
        }

        @Override
        public OptionalInt contentWidth() {
            return contentWidth;
        }

        @Override
        public Optional<List<String>> html5() {
            return html5;
        }

        @Override
        public Optional<List<String>> postFormats() {
            return postFormats;
        }

        @Override
        public boolean alignWide() {
            return flags.contains("align-wide");
        }

        @Override
        public boolean automaticFeedLinks() {
            return flags.contains("automatic-feed-links");
        }

        @Override
        public boolean customizeSelectiveRefreshWidgets() {
            return flags.contains("customize-selective-refresh-widgets");
        }

        @Override
        public boolean darkEditorStyle() {
            return flags.contains("dark-editor-style");
        }

        @Override
        public boolean disableCustomColors() {
            return flags.contains("disable-custom-colors");
        }

        @Override
        public boolean disableCustomFontSizes() {
            return flags.contains("disable-custom-font-sizes");
        }

        @Override
        public boolean disableCustomGradients() {
            return flags.contains("disable-custom-gradients");
        }

        @Override
        public boolean disableLayoutStyles() {
            return flags.contains("disable-layout-styles");
        }

        @Override
        public boolean editorStyles() {
            return flags.contains("editor-styles");
        }

        @Override
        public boolean postThumbnails() {
            return flags.contains("post-thumbnails");
        }

        @Override
        public boolean responsiveEmbeds() {
            return flags.contains("responsive-embeds");
        }

        @Override
        public boolean titleTag() {
            return flags.contains("title-tag");
        }

        @Override
        public boolean wpBlockStyles() {
            return flags.contains("wp-block-styles");
        }
    }
}
