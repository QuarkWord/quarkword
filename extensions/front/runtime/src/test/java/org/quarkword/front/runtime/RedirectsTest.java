package org.quarkword.front.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.quarkword.lib.phpurl.PhpUrls;

/**
 * The pieces WordPress builds its redirects from, each with WordPress 7.1.3's answer: the {@code Location}
 * sanitising, the query-argument handling of the canonical redirect, and its end-of-URL normalisations. PHP's own URL
 * functions are tested in lib-php-url.
 */
class RedirectsTest {

    @Test
    void locationSanitising() {
        assertThat(RedirectUrls.sanitize("http://wp.test/a b")).isEqualTo("http://wp.test/a%20b");
        assertThat(RedirectUrls.sanitize("http://wp.test/a\r\nb")).isEqualTo("http://wp.test/ab");
        assertThat(RedirectUrls.sanitize("http://wp.test/a%0d%0aLocation:x")).isEqualTo("http://wp.test/aLocation:x");
        assertThat(RedirectUrls.sanitize("http://wp.test/\"<x>")).isEqualTo("http://wp.test/x");
        assertThat(RedirectUrls.sanitize("http://wp.test/café/")).isEqualTo("http://wp.test/caf%C3%A9/");
        assertThat(Redirect.permanent("http://wp.test/a b")).isEqualTo(new Redirect(301, "http://wp.test/a%20b"));
    }

    @Test
    void queryArguments() {
        assertThat(PhpUrls.removeQueryArg("p", "p=1&utm_source=x&x=a b")).isEqualTo("utm_source=x&x=a+b");
        assertThat(PhpUrls.removeQueryArg("p", "p=1&x=a+b&y=&z")).isEqualTo("x=a+b&y&z");
        assertThat(PhpUrls.removeQueryArg("p", "foo")).isEqualTo("foo");
        assertThat(PhpUrls.removeQueryArg("p", "a=b?c&p=1")).isEqualTo("a=b?c");
        assertThat(PhpUrls.removeQueryArg(List.of("p", "post_type"), "p=1&post_type=book&a%5B%5D=1"))
                .isEqualTo("a%5B0%5D=1");
        assertThat(PhpUrls.removeQueryArg("preview", "p=1&preview=true")).isEqualTo("p=1");
        assertThat(PhpUrls.removeQueryArg("x", "")).isEqualTo("");
        Map<String, Object> args = new LinkedHashMap<>();
        args.put("utm_source", "nl");
        args.put("x", "a%20b");
        assertThat(PhpUrls.addQueryArg(args, "http://wp.test/2025/11/20/hello-world/"))
                .isEqualTo("http://wp.test/2025/11/20/hello-world/?utm_source=nl&x=a%20b");
        assertThat(PhpUrls.addQueryArg(Map.of("x", "1"), "http://wp.test/?p=16"))
                .isEqualTo("http://wp.test/?p=16&x=1");
        assertThat(PhpUrls.addQueryArg(Map.of("x", "1"), "http://wp.test/a/#top"))
                .isEqualTo("http://wp.test/a/?x=1#top");
        assertThat(PhpUrls.addQueryArg(Map.of("y", ""), "http://wp.test/a/")).isEqualTo("http://wp.test/a/?y");
        assertThat(CanonicalRedirects.removeQueryArgsNotIn("p=16&utm=1", "http://wp.test/?p=16", "p", "name"))
                .isEqualTo("p=16&utm=1");
        assertThat(CanonicalRedirects.removeQueryArgsNotIn("p=16&utm=1", "http://wp.test/x/", "p", "name"))
                .isEqualTo("utm=1");
    }

    @Test
    void reattachedArguments() {
        String permalink = "http://wp.test/2025/11/20/hello-world/";
        assertThat(reattached("utm_source=nl&x=a%20b", permalink)).isEqualTo(permalink + "?utm_source=nl&x=a%20b");
        assertThat(reattached("x=a+b&y=&z", permalink)).isEqualTo(permalink + "?x=a%20b&y&z");
        assertThat(reattached("a%5B%5D=1&a%5B%5D=2&b_c=3", permalink))
                .isEqualTo(permalink + "?a%5B0%5D=1&a%5B1%5D=2&b_c=3");
        assertThat(reattached("name=foo&utm=1", permalink)).isEqualTo(permalink + "?name=foo&utm=1");
        assertThat(reattached("k=%C3%A9&s=a/b", permalink)).isEqualTo(permalink + "?k=%C3%A9&s=a%2Fb");
    }

    private static String reattached(String query, String url) {
        return PhpUrls.addQueryArg(CanonicalRedirects.rawurlencodeKeysAndValues(PhpUrls.parseStr(query)), url);
    }

    @Test
    void endNormalisations() {
        assertThat(CanonicalRedirects.withoutTrailingPunctuation("/2025/11/20/hello-world/."))
                .isEqualTo("/2025/11/20/hello-world/");
        assertThat(CanonicalRedirects.withoutTrailingPunctuation("/a/b.%2E%20")).isEqualTo("/a/b");
        assertThat(CanonicalRedirects.withoutTrailingPunctuation("/a/%2e")).isEqualTo("/a/%2e");
        assertThat(CanonicalRedirects.withoutTrailingPunctuation("/a/x%E2%80%9D"))
                .isEqualTo("/a/x");
        assertThat(CanonicalRedirects.withoutTrailingPunctuation("/a/b!!")).isEqualTo("/a/b");
        assertThat(CanonicalRedirects.withoutTrailingPunctuation("/a.b/")).isEqualTo("/a.b/");
        assertThat(query("p=1.")).isEqualTo("p=1");
        assertThat(query("p=1.&utm=x")).isEqualTo("p=1.&utm=x");
        assertThat(query("utm=x&p=1%2E")).isEqualTo("utm=x&p=1");
        assertThat(query("p=&utm=x")).isEqualTo("utm=x");
        assertThat(query("p=&page_id=&x=1")).isEqualTo("page_id=&x=1");
        assertThat(query("x=1&cat=")).isEqualTo("x=1");
        assertThat(query("tag")).isEqualTo("");
        assertThat(query("p=1&feed=rss")).isEqualTo("p=1&feed=rss2");
        assertThat(query("feed=rss&feed=rss")).isEqualTo("feed=rss2&feed=rss");
        assertThat(query("&&p=&x")).isEqualTo("x");
        assertThat(CanonicalRedirects.withoutTrailingIndex("/index.php", true)).isEqualTo("/");
        assertThat(CanonicalRedirects.withoutTrailingIndex("/index.php//", true))
                .isEqualTo("/");
        assertThat(CanonicalRedirects.withoutTrailingIndex("/a/index.php/", true))
                .isEqualTo("/a/");
        assertThat(CanonicalRedirects.withoutTrailingIndex("/a/index.php/x", true))
                .isEqualTo("/a/index.php/x");
        assertThat(CanonicalRedirects.withoutPagingSuffixes("/page/2/")).isEqualTo("/");
        assertThat(CanonicalRedirects.withoutPagingSuffixes("/category/news/page/3/"))
                .isEqualTo("/category/news/");
        assertThat(CanonicalRedirects.withoutPagingSuffixes("/page/2/page/3/")).isEqualTo("/");
        assertThat(CanonicalRedirects.withoutPagingSuffixes("/page2")).isEqualTo("/");
        assertThat(CanonicalRedirects.withoutPagingSuffixes("/a/feed/")).isEqualTo("/a/");
        assertThat(CanonicalRedirects.withoutPagingSuffixes("/a/comments/feed/"))
                .isEqualTo("/a/");
        assertThat(CanonicalRedirects.withoutPagingSuffixes("/a/feed/x/feed")).isEqualTo("/a/x/");
        assertThat(CanonicalRedirects.withoutPagingSuffixes("/a/comment-page-2/"))
                .isEqualTo("/a/");
        assertThat(CanonicalRedirects.withoutPagingSuffixes("/page/2")).isEqualTo("/");
        assertThat(CanonicalRedirects.rtrimMask("/2025/11/20/hello-world/15/", "15/"))
                .isEqualTo("/2025/11/20/hello-world");
        assertThat(CanonicalRedirects.withoutFragment("http://wp.test/a/#x")).isEqualTo("http://wp.test/a/");
        assertThat(CanonicalRedirects.withoutFragment("http://WP.test:8080/a?b=1#c"))
                .isEqualTo("http://WP.test:8080/a?b=1");
        assertThat(CanonicalRedirects.withoutFragment("/rel#x")).isEqualTo("/rel#x");
        assertThat(CanonicalRedirects.withoutFragment("https://wp.test")).isEqualTo("https://wp.test");
        assertThat(CanonicalRedirects.lowerOctets("http://wp.test/%c3%a9?q=%2F"))
                .isEqualTo("http://wp.test/%c3%a9?q=%2f");
        assertThat(CanonicalRedirects.checkdate(2, 30, 2025)).isFalse();
        assertThat(CanonicalRedirects.checkdate(2, 29, 2024)).isTrue();
    }

    private static String query(String query) {
        String result = CanonicalRedirects.withoutQueryPunctuation(query);
        result = PhpStrings.trim(CanonicalRedirects.withoutEmptyArgs(result), '&');
        result = CanonicalRedirects.withRss2(result);
        return CanonicalRedirects.withoutLeadingQuestionMark(result);
    }
}
