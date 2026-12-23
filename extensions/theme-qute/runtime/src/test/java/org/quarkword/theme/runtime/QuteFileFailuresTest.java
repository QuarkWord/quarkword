package org.quarkword.theme.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/**
 * The failures of theme Qute files logged as errors: each once, and no more than the limit while the application
 * runs.
 */
class QuteFileFailuresTest {

    @Test
    void eachFailureOnceUpToTheLimit() {
        QuteFiles.Failures failures = new QuteFiles.Failures();
        assertThat(failures.first("qwa", "qute/index.html", "m1")).isTrue();
        assertThat(failures.first("qwa", "qute/index.html", "m1")).isFalse();
        // another message, file or theme is another failure
        assertThat(failures.first("qwa", "qute/index.html", "m2")).isTrue();
        assertThat(failures.first("qwa", "qute/single.html", "m1")).isTrue();
        assertThat(failures.first("qwb", "qute/index.html", "m1")).isTrue();
        for (int i = 4; i < QuteFiles.Failures.LIMIT; i++) {
            assertThat(failures.first("qwa", "qute/index.html", "n" + i)).isTrue();
        }
        // past the limit nothing new is logged as an error, and what was logged stays so
        assertThat(failures.first("qwa", "qute/index.html", "past")).isFalse();
        assertThat(failures.first("qwc", "qute/index.html", "m1")).isFalse();
        assertThat(failures.first("qwa", "qute/index.html", "m1")).isFalse();
        assertThat(QuteFiles.Failures.LIMIT).isEqualTo(1_000);
    }
}
