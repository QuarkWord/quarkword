package org.quarkword.theme.runtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.smallrye.config.WithDefault;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/**
 * The theme file route's rules that need no running application: the {@code Cache-Control} setting, and paths too
 * large or too odd to look at, refused within bounds.
 */
class ThemeAssetRouteRulesTest {

    @Test
    void cacheControlIsOneYearByDefaultAndNoneWhenEmpty() throws NoSuchMethodException {
        assertThat(ThemeConfig.class
                        .getMethod("assetCacheControl")
                        .getAnnotation(WithDefault.class)
                        .value())
                .isEqualTo("public, max-age=31536000, immutable");
        assertThat(ThemeAssetRoute.cacheControl(Optional.of("public, max-age=31536000, immutable")))
                .contains("public, max-age=31536000, immutable");
        assertThat(ThemeAssetRoute.cacheControl(Optional.empty())).isEmpty();
        assertThat(ThemeAssetRoute.cacheControl(Optional.of(""))).isEmpty();
        assertThat(ThemeAssetRoute.cacheControl(Optional.of("   "))).isEmpty();
        assertThat(ThemeAssetRoute.cacheControl(Optional.of(" no-cache "))).contains("no-cache");
        assertThatThrownBy(() -> ThemeAssetRoute.cacheControl(Optional.of("no-cache\r\nX-Evil: 1")))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("quarkword.theme.asset-cache-control");
        assertThatThrownBy(() -> ThemeAssetRoute.cacheControl(Optional.of("no-cache\u007F")))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void hostilePathsAreRefusedWithinBounds() {
        String megabyte = "a".repeat(1 << 20);
        assertThat(Bounded.bounded("a 1 MB segment", megabyte.length(), () -> ThemeAssetRoute.segments(megabyte)))
                .isEmpty();
        String manySegments = "a/".repeat(100_000) + "x";
        assertThat(Bounded.bounded(
                        "100,000 segments after the prefix",
                        manySegments.length(),
                        () -> ThemeAssetRoute.rawFile("/wp-content/themes/" + manySegments)))
                .hasValueSatisfying(raw -> assertThat(raw).hasSize(manySegments.length()));
        assertThat(Bounded.bounded(
                        "100,000 leading segments",
                        manySegments.length(),
                        () -> ThemeAssetRoute.rawFile("/" + manySegments + "/wp-content/themes/a/b")))
                .isEmpty();
        assertThat(Bounded.bounded(
                        "too long to look at", manySegments.length(), () -> ThemeAssetRoute.segments(manySegments)))
                .isEmpty();

        for (String raw : new String[] {
            "qwa/%c0%ae%c0%ae",
            "qwa/%e0%80%ae",
            "qwa/%ed%a0%80",
            "qwa/%ff",
            "qwa/%",
            "qwa/%2",
            "qwa/%g0",
            "qwa/\u0100",
            "qwa/a%2fb",
            "qwa/a%5Cb",
            "qwa/a\\b",
            "qwa/a%00",
            "qwa/%2e",
            "qwa/%2e%2e",
            "qwa/.x",
            "qwa//x",
            "qwa/x/"
        }) {
            assertThat(ThemeAssetRoute.segments(raw)).as(raw).isEmpty();
        }
        assertThat(ThemeAssetRoute.segments("qwa-%C3%A9/a%20b.css")).contains(List.of("qwa-\u00E9", "a b.css"));
        assertThat(ThemeAssetRoute.segments("qwa-\u00C3\u00A9/x.css")).contains(List.of("qwa-\u00E9", "x.css"));
        assertThat(ThemeAssetRoute.segments("qwa/%252e%252e")).contains(List.of("qwa", "%2e%2e"));
    }

    @Test
    void phpFilesAndQuteSourcesAreNeverServable() {
        for (String path : new String[] {"index.php", "a/b.PHP", "x.Php", "qute/index.html", "qute/x/y.css"}) {
            assertThat(ThemeAssetRoute.servable(path)).as(path).isFalse();
        }
        for (String path : new String[] {"php", "x.phps", "a.php.css", "Qute/index.html", "x/qute/y.css", "qute"}) {
            assertThat(ThemeAssetRoute.servable(path)).as(path).isTrue();
        }
        assertThat(ThemeAssetRoute.servable("a".repeat(4096))).isTrue();
        assertThat(ThemeAssetRoute.servable("a".repeat(4097))).isFalse();
    }
}
