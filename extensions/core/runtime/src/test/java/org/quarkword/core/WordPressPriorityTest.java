package org.quarkword.core;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

/**
 * WordPress runs the lower priority number first and {@link Filters#ordered} the higher bean priority first, so the
 * mapping must invert the order, keep the sub-order within one priority, and leave room between two steps.
 */
class WordPressPriorityTest {

    @Test
    void lowerWordPressPriorityRunsFirst() {
        assertThat(WordPressPriority.of(8, 0)).isGreaterThan(WordPressPriority.of(8, 1));
        assertThat(WordPressPriority.of(8, 1)).isGreaterThan(WordPressPriority.of(9, 0));
        assertThat(WordPressPriority.of(9, 0)).isGreaterThan(WordPressPriority.of(10, 0));
        assertThat(WordPressPriority.of(10, 0)).isGreaterThan(WordPressPriority.of(20, 0));
        assertThat(WordPressPriority.of(20, 0)).isGreaterThan(0);
        assertThat(WordPressPriority.of(999, 99)).isGreaterThan(0);
        assertThatThrownBy(() -> WordPressPriority.of(10, 100)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> WordPressPriority.of(10, -1)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> WordPressPriority.of(1000, 0)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> WordPressPriority.of(-1000, 0)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void theMappingIsTheDocumentedFormula() {
        assertThat(WordPressPriority.of(10, 0)).isEqualTo(99_000);
        assertThat(WordPressPriority.of(10, 3)).isEqualTo(98_997);
        assertThat(WordPressPriority.of(-999, 0)).isEqualTo(199_900);
        assertThat(WordPressPriority.of(999, 99)).isEqualTo(1);
        // the constant form an annotation needs
        assertThat(WordPressPriority.BASE - WordPressPriority.SUB_ORDERS * 10 - 3)
                .isEqualTo(WordPressPriority.of(10, 3));
    }

    @Test
    void aThirdPartyCanSlotBetweenTwoSteps() {
        // an unused priority between 8 and 10
        assertThat(WordPressPriority.of(9, 0))
                .isLessThan(WordPressPriority.of(8, 99))
                .isGreaterThan(WordPressPriority.of(10, 0));
        // an unused sub-order: after WordPress's callbacks of priority 10, before priority 11
        assertThat(WordPressPriority.of(10, 50))
                .isLessThan(WordPressPriority.of(10, 5))
                .isGreaterThan(WordPressPriority.of(11, 0));
        // consecutive pairs are consecutive integers: nothing fits between two callbacks of one priority
        assertThat(WordPressPriority.of(10, 0) - WordPressPriority.of(10, 1)).isEqualTo(1);
        assertThat(WordPressPriority.of(10, 99) - WordPressPriority.of(11, 0)).isEqualTo(1);
    }
}
