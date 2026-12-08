package org.quarkword.lib.phpurl;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import org.junit.jupiter.api.Test;

/** PHP 8.4's and WordPress 7.1.3's answers, each recorded with {@code /usr/bin/php} through the parity driver. */
class PhpUrlsTest {

    @Test
    void parseUrlKeepsTheSchemeAsWritten() {
        ParsedUrl url = PhpUrls.parseUrl("HTTP://Ex.com/a").orElseThrow();
        assertThat(url.scheme()).contains("HTTP");
        assertThat(url.host()).contains("Ex.com");
        assertThat(url.path()).contains("/a");
        assertThat(url.port()).isEmpty();
        assertThat(url.query()).isEmpty();
    }

    @Test
    void parseUrlReplacesControlCharacters() {
        ParsedUrl url = PhpUrls.parseUrl("http://ex\u0001ample.com/a\u007Fb?q\u0002#f\u0003")
                .orElseThrow();
        assertThat(url)
                .isEqualTo(new ParsedUrl(
                        Optional.of("http"),
                        Optional.of("ex_ample.com"),
                        OptionalInt.empty(),
                        Optional.empty(),
                        Optional.empty(),
                        Optional.of("/a_b"),
                        Optional.of("q_"),
                        Optional.of("f_")));
    }

    @Test
    void parseUrlForms() {
        ParsedUrl ported = PhpUrls.parseUrl("http://localhost:8080/x").orElseThrow();
        assertThat(ported.host()).contains("localhost");
        assertThat(ported.port()).hasValue(8080);
        assertThat(ported.path()).contains("/x");
        assertThat(PhpUrls.parseUrl("http://wp.test").orElseThrow().path()).isEmpty();
        assertThat(PhpUrls.parseUrl("http://wp.test//2025//").orElseThrow().path())
                .contains("//2025//");
        ParsedUrl hostPort = PhpUrls.parseUrl("localhost:80/x").orElseThrow();
        assertThat(hostPort.scheme()).isEmpty();
        assertThat(hostPort.host()).contains("localhost");
        assertThat(hostPort.port()).hasValue(80);
        assertThat(PhpUrls.parseUrl("http:///x")).isEmpty();
        assertThat(PhpUrls.parseUrl("http://:80/x")).isEmpty();
        ParsedUrl schemePath = PhpUrls.parseUrl("a:b").orElseThrow();
        assertThat(schemePath.scheme()).contains("a");
        assertThat(schemePath.path()).contains("b");
        ParsedUrl relative = PhpUrls.parseUrl("//h/p?q#f").orElseThrow();
        assertThat(relative.host()).contains("h");
        assertThat(relative.query()).contains("q");
        assertThat(relative.fragment()).contains("f");
    }

    @Test
    void parseStrMangledNames() {
        // an unmatched bracket and the spaces, dots and brackets after it become underscores (PHP 8.4)
        assertThat(PhpUrls.parseStr("a[b=1").toString()).isEqualTo("{a_b=1}");
        assertThat(PhpUrls.parseStr("a[b.c[d e=1").toString()).isEqualTo("{a_b_c_d_e=1}");
        // in a later bracket, the value goes to the index before it; text after a closing bracket is ignored
        assertThat(PhpUrls.parseStr("a[x][y=1").toString()).isEqualTo("{a={x=1}}");
        assertThat(PhpUrls.parseStr("a[x]z=1").toString()).isEqualTo("{a={x=1}}");
        // an index of exactly one white-space byte appends; two spaces or a space and text keep their text
        assertThat(PhpUrls.parseStr("a[ ]=x").toString()).isEqualTo("{a={0=x}}");
        assertThat(PhpUrls.parseStr("a[]=1&a[ ]=2&a[%09]=3&a[x][%0D]=4").toString())
                .isEqualTo("{a={0=1, 1=2, 2=3, x={0=4}}}");
        assertThat(PhpUrls.parseStr("a[  ]=1&a[ x]=2").toString()).isEqualTo("{a={  =1,  x=2}}");
    }

    @Test
    void parseStrNulBytes() {
        // a decoded NUL is kept in a value and ends a name; a raw NUL ends the query
        assertThat(PhpUrls.parseStr("a=%00b")).containsExactly(Map.entry("a", "\u0000b"));
        assertThat(PhpUrls.parseStr("a%00b=1&c=2").toString()).isEqualTo("{a=1, c=2}");
        assertThat(PhpUrls.parseStr("a\u0000b=1&c=2").toString()).isEqualTo("{a=}");
    }

    @Test
    void parseStr() {
        assertThat(PhpUrls.parseStr("p=1&utm_source=x"))
                .containsExactly(Map.entry("p", "1"), Map.entry("utm_source", "x"));
        assertThat(PhpUrls.parseStr("x=a+b&y=&z"))
                .containsExactly(Map.entry("x", "a b"), Map.entry("y", ""), Map.entry("z", ""));
        assertThat(PhpUrls.parseStr("a%5B%5D=1&a%5B%5D=2&b.c=3").toString()).isEqualTo("{a={0=1, 1=2}, b_c=3}");
        assertThat(PhpUrls.parseStr("a[x]=1&a[y][z]=2").toString()).isEqualTo("{a={x=1, y={z=2}}}");
        assertThat(PhpUrls.parseStr(" lead=1&a b=2").toString()).isEqualTo("{lead=1, a_b=2}");
        assertThat(PhpUrls.parseStr("a]=1").toString()).isEqualTo("{a]=1}");
        assertThat(PhpUrls.parseStr("=x&k").toString()).isEqualTo("{k=}");
        assertThat(PhpUrls.parseStr("p=1&p=2").toString()).isEqualTo("{p=2}");
        assertThat(PhpUrls.parseStr("a=1&a[]=2").toString()).isEqualTo("{a={0=2}}");
        assertThat(PhpUrls.parseStr("q=%zz").toString()).isEqualTo("{q=%zz}");
        assertThat(PhpUrls.text((String) PhpUrls.parseStr("n=%C3%A9").get("n"))).isEqualTo("é");
    }

    @Test
    void parseStrNestingLimit() {
        // PHP's max_input_nesting_level (64): a deeper name drops the whole variable, values set before it included,
        // and later pairs go on
        assertThat(depth(PhpUrls.parseStr("a" + "[x]".repeat(64) + "=1&b=2").get("a")))
                .isEqualTo(64);
        assertThat(PhpUrls.parseStr("a" + "[x]".repeat(65) + "=1&b=2").toString())
                .isEqualTo("{b=2}");
        assertThat(PhpUrls.parseStr("a" + "[x]".repeat(70) + "=1&b=2").toString())
                .isEqualTo("{b=2}");
        assertThat(PhpUrls.parseStr("a[x]=1&a" + "[x]".repeat(65) + "=1").toString())
                .isEqualTo("{}");
        assertThat(PhpUrls.parseStr("a" + "[]".repeat(65) + "=1&b=2").toString())
                .isEqualTo("{b=2}");
        assertThat(PhpUrls.parseStr("a=1&a" + "[x]".repeat(65) + "=1&b=2").toString())
                .isEqualTo("{b=2}");
        assertThat(PhpUrls.parseStr("a" + "[x]".repeat(65) + "=1&a[y]=2").toString())
                .isEqualTo("{a={y=2}}");
        assertThat(PhpUrls.parseStr("a b" + "[x]".repeat(65) + "=1&a_b=3&c=1").toString())
                .isEqualTo("{a_b=3, c=1}");
        // an unclosed bracket is a level too; what follows a closing bracket is ignored
        assertThat(PhpUrls.parseStr("a" + "[x]".repeat(64) + "[=1").toString()).isEqualTo("{}");
        assertThat(depth(PhpUrls.parseStr("a" + "[x]".repeat(64) + "]=1").get("a")))
                .isEqualTo(64);
        assertThat(PhpUrls.parseStr("a" + "[x]".repeat(64) + "[x]z=1").toString())
                .isEqualTo("{}");
        assertThat(depth(PhpUrls.parseStr("a" + "[x]".repeat(64) + "z[x]=1").get("a")))
                .isEqualTo(64);
        // an append that finds its index taken drops the pair before the nesting limit is reached
        assertThat(PhpUrls.parseStr("a[9223372036854775807]=1&a" + "[]".repeat(70) + "=2")
                        .toString())
                .isEqualTo("{a={9223372036854775807=1}}");
    }

    private static int depth(Object value) {
        int depth = 0;
        while (value instanceof Map<?, ?> map) {
            depth++;
            value = map.get("x");
        }
        return depth;
    }

    @Test
    void encodingTakesUtf8Bytes() {
        assertThat(PhpUrls.rawurlencode(PhpUrls.bytes("é"))).isEqualTo("%C3%A9");
        // a char above 255 is no byte: it is read as its UTF-8 bytes
        assertThat(PhpUrls.rawurlencode("☃")).isEqualTo("%E2%98%83");
        assertThat(PhpUrls.urlencode("a b~")).isEqualTo("a+b%7E");
        assertThat(PhpUrls.rawurlencode("a b~")).isEqualTo("a%20b~");
        assertThat(PhpUrls.text(PhpUrls.urldecode("%E2%98%83+%zz"))).isEqualTo("☃ %zz");
        assertThat(PhpUrls.rawurldecode("a+b%20")).isEqualTo("a+b ");
    }

    @Test
    void addQueryArgCornerCases() {
        assertThat(PhpUrls.addQueryArg("a", "b", "")).isEqualTo("?a=b");
        assertThat(PhpUrls.addQueryArg("a", "b", "?")).isEqualTo("?a=b");
        assertThat(PhpUrls.addQueryArg("a", "b", "/x#f")).isEqualTo("/x?a=b#f");
        // the scheme WordPress sets aside is written back in lower case
        assertThat(PhpUrls.addQueryArg("a", "b", "HTTP://EX.com/x")).isEqualTo("http://EX.com/x?a=b");
        Map<String, Object> args = new LinkedHashMap<>();
        args.put("x", "1");
        args.put("y", null);
        args.put("z", false);
        assertThat(PhpUrls.addQueryArg(args, "https://h/p?y=2&q=a b#top")).isEqualTo("https://h/p?q=a+b&x=1#top");
    }

    @Test
    void addQueryArgOnRequestUris() {
        // hostile raw characters in the request URI are encoded again (the magic-quote backslash is not ours to add)
        assertThat(PhpUrls.addQueryArg("query-1-page", "1", "/?x=\"><script>a</script>&y='z&query-1-page=2"))
                .isEqualTo("/?x=%22%3E%3Cscript%3Ea%3C%2Fscript%3E&y=%27z&query-1-page=1");
        assertThat(PhpUrls.addQueryArg("query-1-page", "3", "/javascript:alert(1)/?query-1-page=2"))
                .isEqualTo("/javascript:alert(1)/?query-1-page=3");
    }

    @Test
    void queryArguments() {
        assertThat(PhpUrls.removeQueryArg("p", "p=1&utm_source=x&x=a b")).isEqualTo("utm_source=x&x=a+b");
        assertThat(PhpUrls.removeQueryArg("p", "p=1&x=a+b&y=&z")).isEqualTo("x=a+b&y&z");
        assertThat(PhpUrls.removeQueryArg("p", "foo")).isEqualTo("foo");
        assertThat(PhpUrls.removeQueryArg("p", "a=b?c&p=1")).isEqualTo("a=b?c");
        assertThat(PhpUrls.removeQueryArg(List.of("p", "post_type"), "p=1&post_type=book&a%5B%5D=1"))
                .isEqualTo("a%5B0%5D=1");
        assertThat(PhpUrls.removeQueryArg("x", "")).isEqualTo("");
        Map<String, Object> args = new LinkedHashMap<>();
        args.put("utm_source", "nl");
        args.put("x", "a%20b");
        assertThat(PhpUrls.addQueryArg(args, "http://wp.test/2025/11/20/hello-world/"))
                .isEqualTo("http://wp.test/2025/11/20/hello-world/?utm_source=nl&x=a%20b");
        assertThat(PhpUrls.addQueryArg(Map.of("x", "1"), "http://wp.test/?p=16"))
                .isEqualTo("http://wp.test/?p=16&x=1");
        assertThat(PhpUrls.addQueryArg(Map.of("y", ""), "http://wp.test/a/")).isEqualTo("http://wp.test/a/?y");
    }

    @Test
    void buildQuery() {
        Map<String, Object> nested = new LinkedHashMap<>();
        nested.put("k", "v");
        nested.put("n", null);
        nested.put("f", false);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("a", nested);
        data.put("e", Map.of());
        data.put("t", true);
        assertThat(PhpUrls.buildQuery(data)).isEqualTo("a%5Bk%5D=v&a%5Bf%5D=0&&t=1");
        // an array named 0 writes its members without the name
        assertThat(PhpUrls.buildQuery(Map.of("0", Map.of("a", "1")))).isEqualTo("a=1");
    }
}
