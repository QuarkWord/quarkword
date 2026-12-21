package org.quarkword.core.theme;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import org.junit.jupiter.api.Test;

/** WordPress 7.1.3's theme directory and file URLs, as {@code get_stylesheet_directory_uri} and friends give them. */
class ThemeUrlsTest {

    @Test
    void directoryAsWordPress() {
        assertThat(ThemeUrls.directory("http://example.org", "qwa-child"))
                .isEqualTo("http://example.org/wp-content/themes/qwa-child");
        assertThat(ThemeUrls.directory("http://example.org", "qwa-group/qwa-nestedchild"))
                .isEqualTo("http://example.org/wp-content/themes/qwa-group/qwa-nestedchild");
        assertThat(ThemeUrls.directory("http://example.org", "qwa-group/qwa-nested"))
                .isEqualTo("http://example.org/wp-content/themes/qwa-group/qwa-nested");
        assertThat(ThemeUrls.directory("http://example.org", "qwa-\u00e9"))
                .isEqualTo("http://example.org/wp-content/themes/qwa-%C3%A9");
        assertThat(ThemeUrls.directory("http://example.org", "a b+c~d"))
                .isEqualTo("http://example.org/wp-content/themes/a%20b%2Bc~d");
        assertThat(ThemeUrls.directory("http://example.org", "!*'();:@&=$,/?#[]%"))
                .isEqualTo("http://example.org/wp-content/themes/%21%2A%27%28%29%3B%3A%40%26%3D%24%2C/%3F%23%5B%5D%25");
        assertThat(ThemeUrls.directory("http://example.org", "qwa-\u00e9/x"))
                .isEqualTo("http://example.org/wp-content/themes/qwa-%C3%A9/x");
    }

    @Test
    void activeThemeUrisTakeTheSiteUrl() {
        ActiveTheme child = new ActiveTheme(
                theme("qwa-child2", "qwa-block"),
                Optional.of(theme("qwa-block", "qwa-block")),
                ThemeSupportSet.builder().base().build(),
                OptionalInt.empty());

        assertThat(child.stylesheetDirectoryUri("https://example.org"))
                .isEqualTo("https://example.org/wp-content/themes/qwa-child2");
        assertThat(child.templateDirectoryUri("https://example.org"))
                .isEqualTo("https://example.org/wp-content/themes/qwa-block");
        assertThat(child.stylesheetDirectoryUri("http://example.org"))
                .isEqualTo("http://example.org/wp-content/themes/qwa-child2");
        assertThat(child.stylesheet()).isEqualTo("qwa-child2");
        assertThat(child.template()).isEqualTo("qwa-block");
        assertThat(child.theme().child()).isTrue();
        assertThat(theme("qwa-block", "qwa-block").child()).isFalse();
    }

    @Test
    void anActiveThemeNeedsItsTheme() {
        assertThatThrownBy(() -> new ActiveTheme(null, Optional.empty(), null, null))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void fileAsWordPress() {
        String directory = "http://example.org/wp-content/themes/qwa-child";

        assertThat(ThemeUrls.file(directory, "")).isEqualTo(directory);
        assertThat(ThemeUrls.file(directory, "/")).isEqualTo(directory);
        assertThat(ThemeUrls.file(directory, "/style.min.css"))
                .isEqualTo("http://example.org/wp-content/themes/qwa-child/style.min.css");
        assertThat(ThemeUrls.file(directory, "assets/only-child.css"))
                .isEqualTo("http://example.org/wp-content/themes/qwa-child/assets/only-child.css");

        String classic = "http://example.org/wp-content/themes/qwa-classic";
        assertThat(ThemeUrls.file(classic, "0")).isEqualTo(classic);
        assertThat(ThemeUrls.file(classic, "/0")).isEqualTo(classic);
        assertThat(ThemeUrls.file(classic, "00")).isEqualTo("http://example.org/wp-content/themes/qwa-classic/00");
        assertThat(ThemeUrls.file(classic, " ")).isEqualTo("http://example.org/wp-content/themes/qwa-classic/ ");

        String spaced = "http://example.org/wp-content/themes/a%20b%2Bc~d";
        assertThat(ThemeUrls.file(spaced, "//a.css"))
                .isEqualTo("http://example.org/wp-content/themes/a%20b%2Bc~d/a.css");
        assertThat(ThemeUrls.file(spaced, "assets/x y.css"))
                .isEqualTo("http://example.org/wp-content/themes/a%20b%2Bc~d/assets/x y.css");
        assertThat(ThemeUrls.file(spaced, " /a.css"))
                .isEqualTo("http://example.org/wp-content/themes/a%20b%2Bc~d/ /a.css");
    }

    @Test
    void hostileValuesNeverThrow() {
        assertThat(ThemeUrls.directory(null, null)).isEqualTo("/wp-content/themes/");
        assertThat(ThemeUrls.file(null, null)).isEmpty();
        assertThat(ThemeUrls.directory("http://example.org", "\ud800x"))
                .isEqualTo("http://example.org/wp-content/themes/%3Fx");
        assertThat(ThemeUrls.directory("http://example.org", "x".repeat(1_000_000)))
                .hasSize(1_000_000 + 37);
    }

    @Test
    void themeInfoReadsHeadersAsWordPressGetDoes() {
        ThemeInfo info = new ThemeInfo(
                "qwa-classic",
                "qwa-classic",
                Map.of("Name", "QWA Classic", "Version", "1.0"),
                Map.of("Name", "QWA Classic"),
                JsonNodeFactory.instance.arrayNode(),
                false,
                false,
                Optional.empty(),
                Optional.empty());

        assertThat(info.header("Name")).isEqualTo("QWA Classic");
        assertThat(info.header("Author")).isEmpty();
        assertThat(info.header(null)).isEmpty();
        assertThat(info.version()).isEqualTo("1.0");
    }

    private static ThemeInfo theme(String stylesheet, String template) {
        return new ThemeInfo(
                stylesheet,
                template,
                Map.of(),
                Map.of(),
                JsonNodeFactory.instance.arrayNode(),
                true,
                true,
                Optional.empty(),
                Optional.empty());
    }
}
