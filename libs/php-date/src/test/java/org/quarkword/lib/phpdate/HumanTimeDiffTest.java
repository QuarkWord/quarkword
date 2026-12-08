package org.quarkword.lib.phpdate;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** Expected values come from WordPress 7.1.3's human_time_diff run by PHP 8.4. */
class HumanTimeDiffTest {

    @Test
    void unitsAndRounding() {
        assertThat(HumanTimeDiff.between(100, 100)).isEqualTo("1 second");
        assertThat(HumanTimeDiff.between(100, 101)).isEqualTo("1 second");
        assertThat(HumanTimeDiff.between(0, 59)).isEqualTo("59 seconds");
        assertThat(HumanTimeDiff.between(0, 90)).isEqualTo("2 minutes");
        assertThat(HumanTimeDiff.between(0, 3_599)).isEqualTo("60 minutes");
        assertThat(HumanTimeDiff.between(0, 3_600)).isEqualTo("1 hour");
        assertThat(HumanTimeDiff.between(0, 5_400)).isEqualTo("2 hours");
        assertThat(HumanTimeDiff.between(0, 15 * 86_400)).isEqualTo("2 weeks");
        assertThat(HumanTimeDiff.between(0, 45 * 86_400)).isEqualTo("2 months");
        assertThat(HumanTimeDiff.between(0, 400 * 86_400)).isEqualTo("1 year");
        assertThat(HumanTimeDiff.between(5, 4)).isEqualTo("1 second");
    }

    @Test
    void extremeTimesWrapAsPhpIntegersWrap() {
        assertThat(HumanTimeDiff.between(0, Long.MAX_VALUE)).isEqualTo("292471208678 years");
        assertThat(HumanTimeDiff.between(Long.MIN_VALUE, Long.MAX_VALUE)).isEqualTo("1 second");
        assertThat(HumanTimeDiff.between(Long.MAX_VALUE, -1)).isEqualTo("1 second");
        assertThat(HumanTimeDiff.between(0, Long.MIN_VALUE)).isEqualTo("1 second");
    }
}
