package org.quarkword.posts.runtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.quarkword.posts.SanitizeTitle;

/** {@link SanitizeTitle#of} is {@link Slugs#sanitizeTitle(String)} published on the posts API. */
class SanitizeTitleTest {

    private static String cp(int... codePoints) {
        return new String(codePoints, 0, codePoints.length);
    }

    @Test
    void ofIsSanitizeTitleInItsSaveContext() {
        String unicode = cp(0xDC) + "n" + cp(0xEF) + "c" + cp(0xF6) + "d" + cp(0xE9) + " " + cp(0x2014) + " test";
        String cyrillic = cp(0x41F, 0x440, 0x438, 0x432, 0x435, 0x442) + " " + cp(0x43C, 0x438, 0x440);
        assertThat(SanitizeTitle.of("Hello World!")).isEqualTo("hello-world");
        assertThat(SanitizeTitle.of(unicode)).isEqualTo("unicode-test");
        assertThat(SanitizeTitle.of(cyrillic)).isEqualTo("%d0%bf%d1%80%d0%b8%d0%b2%d0%b5%d1%82-%d0%bc%d0%b8%d1%80");
        assertThat(SanitizeTitle.of("Rock &amp; Roll")).isEqualTo("rock-roll");
        for (String title : new String[] {"Hello World!", unicode, cyrillic, "  --Hello--  ", ""}) {
            assertThat(SanitizeTitle.of(title)).isEqualTo(Slugs.sanitizeTitle(title));
        }
        assertThatThrownBy(() -> SanitizeTitle.of(null)).isInstanceOf(NullPointerException.class);
    }
}
