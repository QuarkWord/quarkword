package org.quarkword.coreblocks.runtime.blocks;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.quarkword.coreblocks.runtime.blocks.QueryPaginationNumbersRenderer.Window;

/**
 * The current page and window the numbers block gives {@code paginate_links}: WordPress's own while its window holds
 * at most {@code 2 × cap + 1} pages, the cap beyond, and both within {@code int} whatever the page.
 */
class QueryPaginationNumbersWindowTest {

    private static Window window(long page, long total, long midSize, int cap) {
        return QueryPaginationNumbersRenderer.window(page, total, midSize, cap);
    }

    @Test
    void smallWindowsAreWordPresss() {
        // a window over five pages from page 300 reaches them all: from the page after the last, just reaching
        // both ends
        assertThat(window(300, 5, 1_000_000_000, 100)).isEqualTo(new Window(6, 6));
        assertThat(window(9, 5, 1_000_000_000, 4)).isEqualTo(new Window(6, 6));
        // 150 pages from page 1: within 2 × 100 + 1, so every page
        assertThat(window(1, 150, 1_000_000_000, 100)).isEqualTo(new Window(1, 151));
        // a window that starts after the last page stays empty
        assertThat(window(300, 5, 3, 100)).isEqualTo(new Window(6, 0));
        // an ordinary window is passed as it is
        assertThat(window(6, 11, 2, 100)).isEqualTo(new Window(6, 2));
        assertThat(window(6, 11, 0, 100)).isEqualTo(new Window(6, 0));
    }

    @Test
    void largeWindowsAreCut() {
        // 5,011 pages from page 2,500: 100 on each side
        assertThat(window(2_500, 5_011, 1_000_000_000, 100)).isEqualTo(new Window(2_500, 100));
        // 202 pages from page 1 are one more than 2 × 100 + 1: cut; 201 are not
        assertThat(window(1, 202, 1_000_000_000, 100)).isEqualTo(new Window(1, 100));
        assertThat(window(1, 201, 1_000_000_000, 100)).isEqualTo(new Window(1, 202));
        assertThat(window(1, 11, Long.MAX_VALUE, 4)).isEqualTo(new Window(1, 4));
    }

    @Test
    void pagesStayWithinInt() {
        // the largest page over the largest page count: never a negative current page
        assertThat(window(Long.MAX_VALUE, Integer.MAX_VALUE, Long.MAX_VALUE, 100)
                        .current())
                .isEqualTo(Integer.MAX_VALUE);
        assertThat(window(Long.MAX_VALUE, Integer.MAX_VALUE - 50L, 2, 100))
                .isEqualTo(new Window(Integer.MAX_VALUE - 49, 0));
        assertThat(window(Long.MAX_VALUE, Integer.MAX_VALUE, Long.MAX_VALUE, 100)
                        .midSize())
                .isBetween(0, 100);
        // a negative page (an inherited paged) keeps its sign, its window within int
        assertThat(window(-2, 11, Long.MAX_VALUE, 100)).isEqualTo(new Window(-2, 14));
    }
}
