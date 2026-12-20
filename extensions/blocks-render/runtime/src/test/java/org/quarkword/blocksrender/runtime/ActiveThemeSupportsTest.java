package org.quarkword.blocksrender.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import org.junit.jupiter.api.Test;
import org.quarkword.core.theme.ActiveTheme;
import org.quarkword.core.theme.ThemeInfo;
import org.quarkword.core.theme.ThemeSupportSet;
import org.quarkword.core.theme.Themes;

/**
 * The default theme supports answer from the active theme of {@link Themes} on every call, never from a copy taken
 * earlier: a request of another site, or a theme that changed, is answered with the theme active then.
 */
class ActiveThemeSupportsTest {

    private static final ObjectMapper JSON = new ObjectMapper();

    @Test
    void answersFromTheActiveThemeOnEveryCall() throws Exception {
        SwitchingThemes themes = new SwitchingThemes();
        ActiveThemeSupports supports = new ActiveThemeSupports(themes);

        // a classic theme declaring captions, the logo's homepage unlink and a content width
        ThemeSupportSet.Builder first = ThemeSupportSet.builder().base();
        first.add("html5", List.of(JSON.readTree("[\"caption\"]")));
        first.add("custom-logo", List.of(JSON.readTree("{\"unlink-homepage-logo\":true}")));
        themes.active = active("qwa-one", false, first.build(), OptionalInt.of(640));

        assertThat(supports.has("html5")).isTrue();
        assertThat(supports.has("html5", "caption")).isTrue();
        assertThat(supports.has("html5", "gallery")).isFalse();
        assertThat(supports.has("custom-logo", "unlink-homepage-logo")).isTrue();
        assertThat(supports.support("custom-logo", "unlink-homepage-logo").map(JsonNode::toString))
                .contains("true");
        // the width WordPress fills in is null, which get_theme_support answers as false
        assertThat(supports.support("custom-logo", "width")).isEmpty();
        assertThat(supports.support("html5", "anything").map(JsonNode::toString))
                .contains("[[\"caption\"]]");
        assertThat(supports.has("post-thumbnails")).isFalse();
        assertThat(supports.contentWidth()).isEqualTo(OptionalInt.of(640));
        assertThat(supports.stylesheet()).isEqualTo("qwa-one");
        assertThat(supports.blockTheme()).isFalse();

        // the next call sees a block theme declaring nothing of its own
        themes.active = active(
                "qwa-two",
                true,
                ThemeSupportSet.builder().base().blockThemeDefaults(true).build(),
                OptionalInt.empty());

        assertThat(supports.has("html5", "gallery")).isTrue();
        assertThat(supports.has("custom-logo", "unlink-homepage-logo")).isFalse();
        assertThat(supports.support("custom-logo", "unlink-homepage-logo")).isEmpty();
        assertThat(supports.has("post-thumbnails")).isTrue();
        assertThat(supports.has("post-thumbnails", "page")).isTrue();
        assertThat(supports.contentWidth()).isEqualTo(OptionalInt.empty());
        assertThat(supports.stylesheet()).isEqualTo("qwa-two");
        assertThat(supports.blockTheme()).isTrue();
        assertThat(themes.calls).isEqualTo(19);
    }

    @Test
    void oddQuestionsAnswerFalse() {
        SwitchingThemes themes = new SwitchingThemes();
        themes.active =
                active("qwa-one", false, ThemeSupportSet.builder().base().build(), OptionalInt.empty());
        ActiveThemeSupports supports = new ActiveThemeSupports(themes);

        assertThat(supports.has(null)).isFalse();
        assertThat(supports.has(null, "caption")).isFalse();
        assertThat(supports.has("html5", null)).isFalse();
        assertThat(supports.support(null, null)).isEmpty();
        assertThat(supports.support("custom-logo", null)).isEmpty();
    }

    private static ActiveTheme active(
            String stylesheet, boolean blockTheme, ThemeSupportSet supports, OptionalInt contentWidth) {
        ThemeInfo theme = new ThemeInfo(
                stylesheet,
                stylesheet,
                Map.of(),
                Map.of(),
                null,
                blockTheme,
                false,
                Optional.empty(),
                Optional.empty());
        return new ActiveTheme(theme, Optional.empty(), supports, contentWidth);
    }

    /** A {@link Themes} whose active theme a test replaces between calls, counting the calls. */
    private static final class SwitchingThemes implements Themes {

        ActiveTheme active;
        int calls;

        @Override
        public List<ThemeInfo> installed() {
            return List.of(active.theme());
        }

        @Override
        public Optional<ThemeInfo> find(String stylesheet) {
            return Optional.empty();
        }

        @Override
        public ActiveTheme active() {
            calls++;
            return active;
        }
    }
}
