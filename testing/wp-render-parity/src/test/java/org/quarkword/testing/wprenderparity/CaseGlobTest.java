package org.quarkword.testing.wprenderparity;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class CaseGlobTest {

    @Test
    void globsMatchTheWholeText() {
        assertThat(CaseGlob.matches("lb/*", "lb/paragraph-void")).isTrue();
        assertThat(CaseGlob.matches("lb/*", "lbtop/paragraph-void")).isFalse();
        assertThat(CaseGlob.matches("g-paragraph-?", "g-paragraph-7")).isTrue();
        assertThat(CaseGlob.matches("g-paragraph-?", "g-paragraph-17")).isFalse();
        assertThat(CaseGlob.matches("*-void", "qwclassic/paragraph-void")).isTrue();
        assertThat(CaseGlob.matches("f1-*", "f1-groundwork")).isTrue();
        assertThat(CaseGlob.matches("f1-*", "xf1-groundwork")).isFalse();
        assertThat(CaseGlob.matches("f?-groundwork.json", "f1-groundwork.json")).isTrue();
        assertThat(CaseGlob.matches("a*b*c", "aXbYbZc")).isTrue();
        assertThat(CaseGlob.matches("a*b*c", "aXbYbZ")).isFalse();
        assertThat(CaseGlob.matches("*", "")).isTrue();
        assertThat(CaseGlob.matches("?", "")).isFalse();
        assertThat(CaseGlob.matches("", "")).isTrue();
        assertThat(CaseGlob.matches("", "a")).isFalse();
        // a star in the glob is a wildcard even where the text holds a star
        assertThat(CaseGlob.matches("a*", "a*b")).isTrue();
    }

    @Test
    void aLongTextStaysFast() {
        String text = "a".repeat(100_000) + "b";
        long start = System.nanoTime();
        assertThat(CaseGlob.matches("*a*a*a*c", text)).isFalse();
        assertThat(System.nanoTime() - start).isLessThan(10_000_000_000L);
    }
}
