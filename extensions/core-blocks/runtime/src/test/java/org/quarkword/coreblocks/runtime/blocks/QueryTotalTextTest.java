package org.quarkword.coreblocks.runtime.blocks;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/**
 * query-total's text for a count, a page and a page size, with the values WordPress 7.1.3 writes for them (the en dash
 * is U+2013, as WordPress's text holds it).
 */
class QueryTotalTextTest {

    private static String range(long found, long page, long size) {
        return QueryTotalRenderer.text(true, found, page, size);
    }

    @Test
    void theCountReadsOneOrMany() {
        assertThat(QueryTotalRenderer.text(false, 0, 1, 3)).isEqualTo("0 results found");
        assertThat(QueryTotalRenderer.text(false, 1, 1, 3)).isEqualTo("1 result found");
        assertThat(QueryTotalRenderer.text(false, 11, 9, 3)).isEqualTo("11 results found");
        // no thousands separator
        assertThat(QueryTotalRenderer.text(false, 1245, 1, 3)).isEqualTo("1245 results found");
    }

    @Test
    void theRange() {
        assertThat(range(11, 1, 3)).isEqualTo("Displaying 1 \u2013 3 of 11");
        assertThat(range(11, 4, 3)).isEqualTo("Displaying 10 \u2013 11 of 11");
        assertThat(range(11, 2, 1)).isEqualTo("Displaying 2 of 11");
        assertThat(range(11, 2, 10)).isEqualTo("Displaying 11 of 11");
        assertThat(range(1, 1, 3)).isEqualTo("Displaying 1 of 1");
        assertThat(range(1245, 400, 3)).isEqualTo("Displaying 1198 \u2013 1200 of 1245");
        // nothing found: from 0
        assertThat(range(0, 9, 3)).isEqualTo("Displaying 0 of 0");
        // pages below 1 and past the last as the page key casts them
        assertThat(range(11, 0, 3)).isEqualTo("Displaying -2 \u2013 0 of 11");
        assertThat(range(11, 0, 10)).isEqualTo("Displaying -9 \u2013 0 of 11");
        assertThat(range(11, -2, 3)).isEqualTo("Displaying -8 \u2013 -6 of 11");
        assertThat(range(11, -2, 10)).isEqualTo("Displaying -29 \u2013 -20 of 11");
        assertThat(range(11, 3, 10)).isEqualTo("Displaying 21 \u2013 11 of 11");
        // the option's -1 (every post), and a query that never ran (size 0)
        assertThat(range(11, 2, -1)).isEqualTo("Displaying 0 \u2013 -2 of 11");
        assertThat(range(11, 1, -1)).isEqualTo("Displaying 1 \u2013 -1 of 11");
        assertThat(range(0, 1, 0)).isEqualTo("Displaying 0 \u2013 -1 of 0");
    }

    @Test
    void stepsPastPhpsIntegersPrintAsFloats() {
        assertThat(range(11, Long.MAX_VALUE, 10)).isEqualTo("Displaying 9.2233720368548E+19 \u2013 11 of 11");
        assertThat(range(11, Long.MIN_VALUE, 10)).isEqualTo("Displaying -9.2233720368548E+19 of 11");
        // a product that still fits stays an integer; the first step past the range makes a float
        assertThat(range(11, 922337203685477580L, 10)).isEqualTo("Displaying 9223372036854775791 \u2013 11 of 11");
        assertThat(range(11, 922337203685477581L, 10)).isEqualTo("Displaying 9223372036854775801 \u2013 11 of 11");
        assertThat(range(11, 922337203685477582L, 10)).isEqualTo("Displaying 9.2233720368548E+18 \u2013 11 of 11");
        assertThat(range(11, -922337203685477579L, 10))
                .isEqualTo("Displaying -9223372036854775799 \u2013 -9223372036854775790 of 11");
        assertThat(range(11, -922337203685477580L, 10)).isEqualTo("Displaying -9.2233720368548E+18 of 11");
        assertThat(range(11, -922337203685477581L, 10)).isEqualTo("Displaying -9.2233720368548E+18 of 11");
    }
}
