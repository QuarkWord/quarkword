package org.quarkword.blocks.runtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class BlocksConfigCheckTest {

    @ParameterizedTest
    @ValueSource(ints = {1, 100, 10_000})
    void aCapFromOneToTenThousandIsKept(int value) {
        assertThat(BlocksConfigCheck.maxQueryItems(value)).isEqualTo(value);
    }

    @ParameterizedTest
    @ValueSource(ints = {0, -1, 10_001, Integer.MIN_VALUE, Integer.MAX_VALUE})
    void anyOtherCapIsRefused(int value) {
        assertThatThrownBy(() -> BlocksConfigCheck.maxQueryItems(value))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("quarkword.blocks.max-query-items must be between 1 and 10000, not " + value);
    }

    @Test
    void theLimitIsTenThousand() {
        assertThat(BlocksConfigCheck.MAX_QUERY_ITEMS_LIMIT).isEqualTo(10_000);
    }
}
