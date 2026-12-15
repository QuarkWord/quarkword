package org.quarkword.coreblocks.runtime.blocks;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import java.time.Duration;
import org.junit.jupiter.api.Test;

/**
 * A navigation link's {@code maybe_urldecode} against WordPress 7.1.3. The expected URLs are the {@code href}s its php
 * runs print, before {@code esc_url} (its {@code &#038;} read back as {@code &}).
 */
class NavigationUrlsTest {

    private static final String E = "https://example.com/";

    @Test
    void decodesTheWholeUrlOnlyWhenAQueryValueIsStillEncoded() {
        String[][] cases = {
            // a double-encoded value decodes the path too; a single-encoded one keeps the URL
            {E + "a%2Fb?q=a%2520b", E + "a/b?q=a%20b"},
            {E + "a%2Fb?q=a%20b", E + "a%2Fb?q=a%20b"},
            // no query, an empty query, a query only in the fragment
            {E + "p%2520x", E + "p%2520x"},
            {E + "#f%2520", E + "#f%2520"},
            {E + "?#q=%2520", E + "?#q=%2520"},
            // "0" and empty values are skipped, the next value decides
            {E + "?q=0&r=%2520", E + "?q=0&r=%20"},
            {E + "?q=", E + "?q="},
            {E + "?q", E + "?q"},
            {E + "?=%2520", E + "?=%2520"},
            // decoding yields a quote and a tag; esc_url deals with them afterwards
            {E + "?q=%2522%253E%253Cscript%253E", E + "?q=%22%3E%3Cscript%3E"},
            {E + "?q=%2522&x=%22%3E%3Cb%3E", E + "?q=%22&x=\"><b>"},
            // arrays and names are not looked at
            {E + "?a[]=%2520", E + "?a[]=%2520"},
            {E + "?a[k]=%2520", E + "?a[k]=%2520"},
            {E + "?%2520=x", E + "?%2520=x"},
            // a percent sign alone, a hex pair, a broken escape, plus signs
            {E + "?q=%25", E + "?q=%25"},
            {E + "?q=%2541", E + "?q=%41"},
            {E + "?q=%25zz", E + "?q=%25zz"},
            {E + "?q=a%2Bb", E + "?q=a%2Bb"},
            {E + "?q=a+b%2520", E + "?q=a+b%20"},
            {E + "?q=%252B", E + "?q=%2B"},
            {E + "?q=%252520", E + "?q=%2520"},
            {E + "?q=%2500", E + "?q=%00"},
            {E + "?q=%2526amp%253B", E + "?q=%26amp%3B"},
            {E + "?q=%u0041%2520", E + "?q=%u0041%20"},
            {E + "?q=%2520&r=%E2%80%99", E + "?q=%20&r=’"},
            {E + "?q=%2520#x%2Fy", E + "?q=%20#x/y"},
            // the last value of a repeated name counts
            {E + "?q=%2520&q=a", E + "?q=%2520&q=a"},
            {E + "?q=a&q=%2520", E + "?q=a&q=%20"},
            // names PHP rewrites still have their values read
            {E + "?q.x=%2520", E + "?q.x=%20"},
            {E + "?q%20x=%2520", E + "?q x=%20"},
            // relative, scheme-relative and other URL forms; one parse_url refuses
            {"/rel?q=%2520&b=a b", "/rel?q=%20&b=a b"},
            {"?q=%2520", "?q=%20"},
            {"http:///x?q=%2520", "http:///x?q=%2520"},
            {"//h?q=%2520", "//h?q=%20"},
            {"mailto:a@b.c?subject=%2520x", "mailto:a@b.c?subject=%20x"},
            {"https://example.com:8080/?q=%2520", "https://example.com:8080/?q=%20"},
            {"https://u:p@example.com/?q=%2520", "https://u:p@example.com/?q=%20"},
        };
        for (String[] c : cases) {
            assertThat(NavigationUrls.maybeUrldecode(c[0])).as(c[0]).isEqualTo(c[1]);
        }
    }

    @Test
    void aMegabyteQueryIsReadOnce() {
        // about 1 MB of "%25" (kept: the value is "%%%…", which rawurldecode leaves alone) and of "%2520" (decoded)
        String percents = E + "?q=" + "%25".repeat(349_525);
        String doubled = E + "?q=" + "%2520".repeat(209_715);
        assertTimeoutPreemptively(Duration.ofSeconds(10), () -> {
            assertThat(NavigationUrls.maybeUrldecode(percents)).isEqualTo(percents);
            assertThat(NavigationUrls.maybeUrldecode(doubled)).isEqualTo(E + "?q=" + "%20".repeat(209_715));
        });
    }
}
