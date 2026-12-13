package org.quarkword.lib.phpurl;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * WordPress 7.1.3's {@code paginate_links} and {@code get_pagenum_link}, each value recorded with
 * {@code /usr/bin/php} through the parity driver (home {@code http://e.org} or {@code http://example.org}).
 */
class PaginateLinksTest {

    private static final String PLAIN = "http://e.org/%_%";
    private static final String PAGED = "?paged=%#%";

    @Test
    void fourPagesOnPageTwoAsAnArray() {
        PaginateArgs args = PaginateArgs.defaults(PLAIN, PAGED, 4, 2).withType("array");
        assertThat(PaginateLinks.pages(args))
                .containsExactly(
                        "<a class=\"prev page-numbers\" href=\"http://e.org/\">&laquo; Previous</a>",
                        "<a class=\"page-numbers\" href=\"http://e.org/\">1</a>",
                        "<span aria-current=\"page\" class=\"page-numbers current\">2</span>",
                        "<a class=\"page-numbers\" href=\"http://e.org/?paged=3\">3</a>",
                        "<a class=\"page-numbers\" href=\"http://e.org/?paged=4\">4</a>",
                        "<a class=\"next page-numbers\" href=\"http://e.org/?paged=3\">Next &raquo;</a>");
    }

    @Test
    void fourPagesWithoutPreviousAndNext() {
        assertThat(PaginateLinks.render(
                        PaginateArgs.defaults(PLAIN, PAGED, 4, 1).withPrevNext(false)))
                .isEqualTo("<span aria-current=\"page\" class=\"page-numbers current\">1</span>\n"
                        + "<a class=\"page-numbers\" href=\"http://e.org/?paged=2\">2</a>\n"
                        + "<a class=\"page-numbers\" href=\"http://e.org/?paged=3\">3</a>\n"
                        + "<a class=\"page-numbers\" href=\"http://e.org/?paged=4\">4</a>");
        assertThat(PaginateLinks.render(
                        PaginateArgs.defaults(PLAIN, PAGED, 4, 4).withPrevNext(false)))
                .isEqualTo("<a class=\"page-numbers\" href=\"http://e.org/\">1</a>\n"
                        + "<a class=\"page-numbers\" href=\"http://e.org/?paged=2\">2</a>\n"
                        + "<a class=\"page-numbers\" href=\"http://e.org/?paged=3\">3</a>\n"
                        + "<span aria-current=\"page\" class=\"page-numbers current\">4</span>");
    }

    @Test
    void dotsAListAndAnEscapedAriaCurrent() {
        PaginateArgs args = PaginateArgs.defaults(PLAIN, PAGED, 11, 6)
                .withMidSize(0)
                .withType("list")
                .withAriaCurrent("step\"x");
        assertThat(PaginateLinks.render(args))
                .isEqualTo("<ul class='page-numbers'>\n"
                        + "\t<li><a class=\"prev page-numbers\" href=\"http://e.org/?paged=5\">&laquo; Previous</a></li>\n"
                        + "\t<li><a class=\"page-numbers\" href=\"http://e.org/\">1</a></li>\n"
                        + "\t<li><span class=\"page-numbers dots\">&hellip;</span></li>\n"
                        + "\t<li><span aria-current=\"step&quot;x\" class=\"page-numbers current\">6</span></li>\n"
                        + "\t<li><span class=\"page-numbers dots\">&hellip;</span></li>\n"
                        + "\t<li><a class=\"page-numbers\" href=\"http://e.org/?paged=11\">11</a></li>\n"
                        + "\t<li><a class=\"next page-numbers\" href=\"http://e.org/?paged=7\">Next &raquo;</a></li>\n"
                        + "</ul>\n");
    }

    @Test
    void customQueryNumbersKeepTheRequestsArguments() {
        // the query-pagination-numbers form: base %_%, a page key, and the fake argument cst
        PaginateArgs numbers = PaginateArgs.defaults("%_%", "?query-1-page=%#%", 4, 2)
                .withPrevNext(false)
                .withAddArgs(Map.of("cst", ""));
        assertThat(PaginateLinks.render(numbers))
                .isEqualTo("<a class=\"page-numbers\" href=\"?cst\">1</a>\n"
                        + "<span aria-current=\"page\" class=\"page-numbers current\">2</span>\n"
                        + "<a class=\"page-numbers\" href=\"?query-1-page=3&#038;cst\">3</a>\n"
                        + "<a class=\"page-numbers\" href=\"?query-1-page=4&#038;cst\">4</a>");
        String withX = PagenumLinks.link("http://e.org", "/?x=1", "", 1, true);
        assertThat(PaginateLinks.render(numbers.withPagenumLink(withX)))
                .isEqualTo("<a class=\"page-numbers\" href=\"?cst&#038;x=1\">1</a>\n"
                        + "<span aria-current=\"page\" class=\"page-numbers current\">2</span>\n"
                        + "<a class=\"page-numbers\" href=\"?query-1-page=3&#038;cst&#038;x=1\">3</a>\n"
                        + "<a class=\"page-numbers\" href=\"?query-1-page=4&#038;cst&#038;x=1\">4</a>");
    }

    @Test
    void aRequestWithPagedReplacesTheFakeArgument() {
        String request = "/?foo=b%20ar&paged=3&query-1-page=2";
        PaginateArgs args = PaginateArgs.defaults("%_%", "?query-1-page=%#%", 4, 2)
                .withPrevNext(false)
                .withAddArgs(Map.of("paged", "3"))
                .withPagenumLink(PagenumLinks.link("http://e.org", request, "", 1, true));
        assertThat(PaginateLinks.render(args))
                .isEqualTo("<a class=\"page-numbers\" href=\"?paged=3&#038;foo=b+ar\">1</a>\n"
                        + "<span aria-current=\"page\" class=\"page-numbers current\">2</span>\n"
                        + "<a class=\"page-numbers\" href=\"?query-1-page=3&#038;paged=3&#038;foo=b+ar\">3</a>\n"
                        + "<a class=\"page-numbers\" href=\"?query-1-page=4&#038;paged=3&#038;foo=b+ar\">4</a>");
    }

    @Test
    void theDefaultsForAPrettyRequest() {
        String link = PagenumLinks.link("http://e.org", "/x/page/3/?a=1&b[]=2", "/%postname%/", 1, true);
        assertThat(PaginateLinks.render(PaginateArgs.forRequest(link, "/%postname%/", 20, 3)))
                .isEqualTo("<a class=\"prev page-numbers\" href=\"http://e.org/x/page/2/?a=1&#038;b%5B0%5D=2\">"
                        + "&laquo; Previous</a>\n"
                        + "<a class=\"page-numbers\" href=\"http://e.org/x/?a=1&#038;b%5B0%5D=2\">1</a>\n"
                        + "<a class=\"page-numbers\" href=\"http://e.org/x/page/2/?a=1&#038;b%5B0%5D=2\">2</a>\n"
                        + "<span aria-current=\"page\" class=\"page-numbers current\">3</span>\n"
                        + "<a class=\"page-numbers\" href=\"http://e.org/x/page/4/?a=1&#038;b%5B0%5D=2\">4</a>\n"
                        + "<a class=\"page-numbers\" href=\"http://e.org/x/page/5/?a=1&#038;b%5B0%5D=2\">5</a>\n"
                        + "<span class=\"page-numbers dots\">&hellip;</span>\n"
                        + "<a class=\"page-numbers\" href=\"http://e.org/x/page/20/?a=1&#038;b%5B0%5D=2\">20</a>\n"
                        + "<a class=\"next page-numbers\" href=\"http://e.org/x/page/4/?a=1&#038;b%5B0%5D=2\">"
                        + "Next &raquo;</a>");
    }

    @Test
    void groupedNumbersAFragmentAndNumberDecorations() {
        PaginateArgs args = PaginateArgs.defaults("%_%", "?query-1-page=%#%", 1001, 1000)
                .withAddFragment("#f")
                .withBeforePageNumber("<b>")
                .withAfterPageNumber("</b>");
        assertThat(PaginateLinks.render(args))
                .isEqualTo("<a class=\"prev page-numbers\" href=\"?query-1-page=999#f\">&laquo; Previous</a>\n"
                        + "<a class=\"page-numbers\" href=\"#f\"><b>1</b></a>\n"
                        + "<span class=\"page-numbers dots\">&hellip;</span>\n"
                        + "<a class=\"page-numbers\" href=\"?query-1-page=998#f\"><b>998</b></a>\n"
                        + "<a class=\"page-numbers\" href=\"?query-1-page=999#f\"><b>999</b></a>\n"
                        + "<span aria-current=\"page\" class=\"page-numbers current\"><b>1,000</b></span>\n"
                        + "<a class=\"page-numbers\" href=\"?query-1-page=1001#f\"><b>1,001</b></a>\n"
                        + "<a class=\"next page-numbers\" href=\"?query-1-page=1001#f\">Next &raquo;</a>");
    }

    @Test
    void lessThanTwoPagesPrintNothing() {
        assertThat(PaginateLinks.pages(PaginateArgs.defaults(PLAIN, PAGED, 1, 1)))
                .isEmpty();
        assertThat(PaginateLinks.render(PaginateArgs.defaults(PLAIN, PAGED, 0, 1)))
                .isEmpty();
    }

    @Test
    void pagenumLinksInARestRender() {
        String plain = "/?rest_route=/wp/v2/block-renderer/qwt/p4&context=edit";
        assertThat(PagenumLinks.link("http://example.org", plain, "", 2, true))
                .isEqualTo("http://example.org/?rest_route=%2Fwp%2Fv2%2Fblock-renderer%2Fqwt%2Fp4&#038;context=edit"
                        + "&#038;paged=2");
        assertThat(PagenumLinks.link("http://example.org", plain, "", 1, true))
                .isEqualTo("http://example.org/?rest_route=%2Fwp%2Fv2%2Fblock-renderer%2Fqwt%2Fp4&#038;context=edit");
        String pretty = "/wp-json/wp/v2/block-renderer/qwt/p4?context=edit";
        assertThat(PagenumLinks.link("http://example.org", pretty, "/%postname%/", 2, true))
                .isEqualTo("http://example.org/wp-json/wp/v2/block-renderer/qwt/p4/page/2/?context=edit");
        assertThat(PagenumLinks.link("http://example.org", pretty, "/%postname%/", 1, true))
                .isEqualTo("http://example.org/wp-json/wp/v2/block-renderer/qwt/p4/?context=edit");
        String withAttributes = pretty + "&attributes%5Ba%5D=1&post_id=5";
        assertThat(PagenumLinks.link("http://example.org", withAttributes, "/%postname%/", 2, true))
                .isEqualTo("http://example.org/wp-json/wp/v2/block-renderer/qwt/p4/page/2/?context=edit"
                        + "&#038;attributes%5Ba%5D=1&#038;post_id=5");
        assertThat(PagenumLinks.link("http://example.org", withAttributes, "/%postname%/", 1, true))
                .isEqualTo("http://example.org/wp-json/wp/v2/block-renderer/qwt/p4/?context=edit"
                        + "&#038;attributes%5Ba%5D=1&#038;post_id=5");
    }

    @Test
    void hugeSizesPrintAsTotal() {
        // end and mid sizes past the total print what sizes equal to the total print: every page
        String all = "<a class=\"page-numbers\" href=\"\">1</a>\n"
                + "<a class=\"page-numbers\" href=\"?paged=2\">2</a>\n"
                + "<a class=\"page-numbers\" href=\"?paged=3\">3</a>\n"
                + "<span aria-current=\"page\" class=\"page-numbers current\">4</span>\n"
                + "<a class=\"page-numbers\" href=\"?paged=5\">5</a>\n"
                + "<a class=\"page-numbers\" href=\"?paged=6\">6</a>\n"
                + "<a class=\"page-numbers\" href=\"?paged=7\">7</a>";
        int max = Integer.MAX_VALUE;
        assertThat(sized(7, 4, max, max)).isEqualTo(all);
        assertThat(sized(7, 4, 7, 7)).isEqualTo(all);
        assertThat(sized(7, 4, max, 0)).isEqualTo(all);
        assertThat(sized(7, 4, 7, 0)).isEqualTo(all);
        String fromOne = "<span aria-current=\"page\" class=\"page-numbers current\">1</span>\n"
                + "<a class=\"page-numbers\" href=\"?paged=2\">2</a>\n"
                + "<a class=\"page-numbers\" href=\"?paged=3\">3</a>\n"
                + "<a class=\"page-numbers\" href=\"?paged=4\">4</a>\n"
                + "<a class=\"page-numbers\" href=\"?paged=5\">5</a>\n"
                + "<a class=\"page-numbers\" href=\"?paged=6\">6</a>\n"
                + "<a class=\"page-numbers\" href=\"?paged=7\">7</a>";
        assertThat(sized(7, 1, 1, max)).isEqualTo(fromOne);
        assertThat(sized(7, 1, 1, 7)).isEqualTo(fromOne);
        // past the last page nothing is current
        assertThat(sized(7, 9, max, max))
                .isEqualTo(all.replace(
                        "<span aria-current=\"page\" class=\"page-numbers current\">4</span>",
                        "<a class=\"page-numbers\" href=\"?paged=4\">4</a>"));
    }

    @Test
    void aMillionPagesPrintOnlyTheirWindow() {
        String window = "<a class=\"page-numbers\" href=\"\">1</a>\n"
                + "<a class=\"page-numbers\" href=\"?paged=2\">2</a>\n"
                + "<a class=\"page-numbers\" href=\"?paged=3\">3</a>\n"
                + "<span class=\"page-numbers dots\">&hellip;</span>\n"
                + "<a class=\"page-numbers\" href=\"?paged=499997\">499,997</a>\n"
                + "<a class=\"page-numbers\" href=\"?paged=499998\">499,998</a>\n"
                + "<a class=\"page-numbers\" href=\"?paged=499999\">499,999</a>\n"
                + "<span aria-current=\"page\" class=\"page-numbers current\">500,000</span>\n"
                + "<a class=\"page-numbers\" href=\"?paged=500001\">500,001</a>\n"
                + "<a class=\"page-numbers\" href=\"?paged=500002\">500,002</a>\n"
                + "<a class=\"page-numbers\" href=\"?paged=500003\">500,003</a>\n"
                + "<span class=\"page-numbers dots\">&hellip;</span>\n"
                + "<a class=\"page-numbers\" href=\"?paged=999998\">999,998</a>\n"
                + "<a class=\"page-numbers\" href=\"?paged=999999\">999,999</a>\n"
                + "<a class=\"page-numbers\" href=\"?paged=1000000\">1,000,000</a>";
        // a thousand renders of a million pages within a second: nothing walks the total
        long start = System.nanoTime();
        for (int i = 0; i < 1_000; i++) {
            assertThat(sized(1_000_000, 500_000, 3, 3)).isEqualTo(window);
        }
        assertThat(System.nanoTime() - start).isLessThan(1_000_000_000L);
        // the largest page count PaginateArgs holds: a hundred renders within a second
        String largest = "<a class=\"page-numbers\" href=\"\">1</a>\n"
                + "<a class=\"page-numbers\" href=\"?paged=2\">2</a>\n"
                + "<a class=\"page-numbers\" href=\"?paged=3\">3</a>\n"
                + "<span class=\"page-numbers dots\">&hellip;</span>\n"
                + "<a class=\"page-numbers\" href=\"?paged=999999997\">999,999,997</a>\n"
                + "<a class=\"page-numbers\" href=\"?paged=999999998\">999,999,998</a>\n"
                + "<a class=\"page-numbers\" href=\"?paged=999999999\">999,999,999</a>\n"
                + "<span aria-current=\"page\" class=\"page-numbers current\">1,000,000,000</span>\n"
                + "<a class=\"page-numbers\" href=\"?paged=1000000001\">1,000,000,001</a>\n"
                + "<a class=\"page-numbers\" href=\"?paged=1000000002\">1,000,000,002</a>\n"
                + "<a class=\"page-numbers\" href=\"?paged=1000000003\">1,000,000,003</a>\n"
                + "<span class=\"page-numbers dots\">&hellip;</span>\n"
                + "<a class=\"page-numbers\" href=\"?paged=2147483645\">2,147,483,645</a>\n"
                + "<a class=\"page-numbers\" href=\"?paged=2147483646\">2,147,483,646</a>\n"
                + "<a class=\"page-numbers\" href=\"?paged=2147483647\">2,147,483,647</a>";
        start = System.nanoTime();
        for (int i = 0; i < 100; i++) {
            assertThat(sized(Integer.MAX_VALUE, 1_000_000_000, 3, 3)).isEqualTo(largest);
        }
        assertThat(System.nanoTime() - start).isLessThan(1_000_000_000L);
    }

    /** paginate_links over {@code total} pages at {@code current} with the sizes given, no previous or next link. */
    private static String sized(int total, int current, int endSize, int midSize) {
        return PaginateLinks.render(PaginateArgs.defaults("%_%", PAGED, total, current)
                .withEndSize(endSize)
                .withMidSize(midSize)
                .withPrevNext(false));
    }
}
