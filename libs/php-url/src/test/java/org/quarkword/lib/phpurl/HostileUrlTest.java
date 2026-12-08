package org.quarkword.lib.phpurl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import java.lang.management.ManagementFactory;
import java.time.Duration;
import java.util.Map;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;

/** Huge and hostile inputs finish within bounds of time and memory and never throw. */
class HostileUrlTest {

    private static final Duration LIMIT = Duration.ofSeconds(10);

    /** Runs {@code work} under the time limit and bounds what it allocates on its own thread. */
    private static <T> T bounded(String label, long size, Supplier<T> work) {
        return assertTimeoutPreemptively(LIMIT, () -> {
            var threads = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
            long before = threads.getCurrentThreadAllocatedBytes();
            T result = work.get();
            long allocated = threads.getCurrentThreadAllocatedBytes() - before;
            assertThat(allocated)
                    .as("bytes allocated for %s (%d chars)", label, size)
                    .isLessThan(200L * size + 10_000_000L);
            return result;
        });
    }

    @Test
    void aOneMegabyteQueryString() {
        String value = "a%20b+c%zz%E2%98%83".repeat(55_000);
        String query = "q=" + value + "&r=1";
        Map<String, Object> parsed = bounded("parse_str", query.length(), () -> PhpUrls.parseStr(query));
        assertThat(parsed).containsKeys("q", "r");
        String uri = "http://h/p?" + query + "#f";
        String added = bounded("add_query_arg", uri.length(), () -> PhpUrls.addQueryArg("x", "1", uri));
        assertThat(added).startsWith("http://h/p?q=a+b+c%25zz%E2%98%83").endsWith("&r=1&x=1#f");
        assertThat(bounded("parse_url", uri.length(), () -> PhpUrls.parseUrl(uri)))
                .hasValueSatisfying(url -> assertThat(url.fragment()).contains("f"));
        String percents = "%".repeat(1_000_000);
        assertThat(bounded("urldecode", percents.length(), () -> PhpUrls.urldecode(percents)))
                .isEqualTo(percents);
        assertThat(bounded("rawurlencode", percents.length(), () -> PhpUrls.rawurlencode(percents)))
                .hasSize(3_000_000);
        String wide = "☃".repeat(300_000);
        assertThat(bounded("wide", wide.length(), () -> PhpUrls.urlencode(wide)))
                .hasSize(2_700_000);
    }

    @Test
    void deepNames() {
        String brackets = "a" + "[".repeat(10_000) + "=1&b=2";
        assertThat(bounded("unclosed", brackets.length(), () -> PhpUrls.parseStr(brackets)))
                .containsEntry("a" + "_".repeat(10_000), "1")
                .containsEntry("b", "2");
        String nested = "a" + "[x]".repeat(10_000) + "=1&b=2";
        assertThat(bounded("nested", nested.length(), () -> PhpUrls.parseStr(nested))
                        .toString())
                .isEqualTo("{b=2}");
        String appends = "a" + "[]".repeat(10_000) + "=1&b=2";
        assertThat(bounded("appends", appends.length(), () -> PhpUrls.parseStr(appends))
                        .toString())
                .isEqualTo("{b=2}");
        String mixed = "a" + "[][x]".repeat(32) + "=1";
        assertThat(bounded("at the limit", mixed.length(), () -> PhpUrls.parseStr(mixed)))
                .containsKey("a");
    }

    @Test
    void manySeparatorsAndKeys() {
        String separators = "&".repeat(100_000) + "a=1";
        assertThat(bounded("separators", separators.length(), () -> PhpUrls.parseStr(separators)))
                .containsExactly(Map.entry("a", "1"));
        StringBuilder keys = new StringBuilder();
        for (int i = 0; i < 100_000; i++) {
            keys.append("k").append(i).append("=v&");
        }
        String many = keys.toString();
        assertThat(bounded("keys", many.length(), () -> PhpUrls.parseStr(many))).hasSize(PhpUrls.MAX_INPUT_VARS);
        assertThat(bounded("post keys", many.length(), () -> PhpUrls.parsePost(many)))
                .hasSize(PhpUrls.MAX_INPUT_VARS + 1);
        String uri = "/?" + many;
        assertThat(bounded("remove", uri.length(), () -> PhpUrls.removeQueryArg("k5", uri)))
                .startsWith("/?k0=v&k1=v&k2=v&k3=v&k4=v&k6=v");
    }

    @Test
    void aTenThousandPageListWithShowAll() {
        PaginateArgs args = PaginateArgs.defaults("%_%", "?query-1-page=%#%", 10_000, 5_000)
                .withShowAll(true)
                .withAddArgs(Map.of("cst", ""));
        String html = bounded("show all", 10_000 * 80, () -> PaginateLinks.render(args));
        assertThat(html).contains(">10,000</a>").contains("class=\"page-numbers current\">5,000</span>");
        assertThat(html).doesNotContain("dots");
    }

    @Test
    void hugeTotalsAndSizesPrintOnlyTheirWindow() {
        PaginateArgs args = PaginateArgs.defaults("%_%", "?p=%#%", Integer.MAX_VALUE, Integer.MAX_VALUE - 1)
                .withEndSize(Integer.MIN_VALUE)
                .withMidSize(Integer.MAX_VALUE / 2);
        assertThat(bounded("window", 1_000, () -> PaginateLinks.pages(args.withMidSize(1))))
                .hasSize(7);
        assertThat(bounded(
                        "negative current",
                        1_000,
                        () -> PaginateLinks.pages(
                                PaginateArgs.defaults("%_%", "?p=%#%", Integer.MAX_VALUE, Integer.MIN_VALUE))))
                .hasSize(4);
    }

    @Test
    void aOneMegabyteRequestUri() {
        String uri = "/a/b/" + "c%20d/".repeat(100_000) + "page/3/?x=" + "&amp;".repeat(60_000);
        String link =
                bounded("pagenum", uri.length(), () -> PagenumLinks.link("http://e.org", uri, "/%postname%/", 2, true));
        assertThat(link).startsWith("http://e.org/a/b/c%20d/").contains("/page/2/?x");
        String entities = "&#x1F600;&amp;&nbsp;&bogus;&#99999999999;".repeat(25_000);
        assertThat(bounded("entities", entities.length(), () -> HtmlEntities.decode(entities)))
                .startsWith("ð\u009F\u0098\u0080&Â &bogus;&#99999999999;");
    }
}
