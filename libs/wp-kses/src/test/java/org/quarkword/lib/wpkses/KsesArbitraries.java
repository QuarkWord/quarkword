package org.quarkword.lib.wpkses;

import org.quarkword.testing.gen.Gen;
import org.quarkword.testing.gen.Gens;

/** Generators of hostile markup, glued from fragments so that near-misses of every rule occur often. */
final class KsesArbitraries {

    private KsesArbitraries() {}

    /** HTML soup: tags, broken tags, comments, entities, quotes, URL schemes, style and block fragments. */
    static Gen<String> soup() {
        Gen<String> fragment = Gens.elements(
                "<",
                ">",
                "<b>",
                "</b>",
                "<a href=\"",
                "javascript:",
                "\"",
                "'",
                " ",
                "x",
                "&",
                "&amp;",
                "&#58;",
                "&colon;",
                "<!--",
                "-->",
                "<!",
                "<p style=\"",
                "color:red;",
                "font-family:'A'",
                "title=",
                "<img src=",
                "/>",
                "\\\"",
                "\n",
                "<script>",
                "=",
                "<!doctype",
                "</",
                "3",
                "onclick=x",
                "&lt;",
                "data-x=\"1\"",
                "<math>",
                "<mi ",
                "href=",
                "cite=",
                "feed:",
                "/?",
                "#",
                ":",
                "&#x3a;",
                "\t",
                "<a ",
                " src=\"",
                "vbscript:",
                "<object data=\"",
                "<!-- wp:p {\"a\":\"",
                "\"} /-->",
                "\\u003c",
                "url(",
                ")",
                "\r\n",
                "&nbsp;",
                "&#0;",
                "<iframe ",
                "<svg onload=",
                "<!-- wp:template-part {\"tagName\":\"",
                "---->",
                "\u00e9",
                "\u00a0");
        return Gens.lists(fragment, 0, 30).map(parts -> String.join("", parts));
    }

    /** Start tags of allowed and forbidden elements with many attribute shapes. */
    static Gen<String> tags() {
        Gen<String> element = Gens.elements("a", "A", "img", "p", "span", "object", "mi", "div", "script", "x-y", "td");
        Gen<String> name = Gens.elements(
                "href",
                "HREF",
                "src",
                "title",
                "style",
                "class",
                "data-a",
                "data-A_b",
                "data-",
                "onclick",
                "cite",
                "download",
                "type",
                "data",
                "xml:lang",
                "aria-label",
                "\"q\"",
                "=",
                "longdesc",
                "usemap");
        Gen<String> value = Gens.elements(
                "",
                "x",
                "javascript:alert(1)",
                " java&#115;cript:x",
                "http://ok",
                "https://x/a.pdf",
                "a&b",
                "&lt;b",
                "color:red;behavior:url(x)",
                "font-family:'A'",
                "#a:b",
                "/?a:b",
                "feed:feed:x",
                "&#x6A;avascript:x",
                "application/pdf",
                "y");
        Gen<String> quote = Gens.elements("\"", "'", "");
        Gen<String> attribute = random -> {
            String q = quote.next(random);
            return " " + name.next(random) + (random.nextInt(4) == 0 ? "" : "=" + q + value.next(random) + q);
        };
        return random -> {
            StringBuilder tag = new StringBuilder("<").append(element.next(random));
            int count = random.nextInt(5);
            for (int i = 0; i < count; i++) {
                tag.append(attribute.next(random));
            }
            return tag.append(random.nextBoolean() ? ">" : " />").append("t").toString();
        };
    }

    /** CSS declarations around the url(), gradient and function rules. */
    static Gen<String> css() {
        Gen<String> fragment = Gens.elements(
                "color:",
                "red",
                ";",
                " ",
                "background:",
                "url(",
                ")",
                "\"",
                "'",
                "javascript:",
                "a.png",
                "linear-gradient(",
                "calc(",
                "(",
                "var(--x)",
                "--x:",
                "/*",
                "*/",
                "&",
                "=",
                "}",
                "\\",
                "rgb(1,2,3)",
                "width:",
                "10px",
                "!important",
                "repeating-",
                "radial-gradient(",
                "0",
                "data:",
                "#x",
                "/?",
                ":");
        return Gens.lists(fragment, 0, 20).map(parts -> String.join("", parts));
    }

    /** URL-ish values for the protocol filter. */
    static Gen<String> urls() {
        Gen<String> fragment = Gens.elements(
                "javascript",
                "http",
                "https",
                ":",
                "&#58;",
                "&#058",
                "&#x3a;",
                "&#X3A",
                "&colon;",
                "&COLON;",
                "//",
                "x",
                "/?",
                "?",
                "#",
                " ",
                "\t",
                "\n",
                "\\0",
                "feed",
                "mailto",
                "&#106;",
                "0",
                "a@b",
                "%3a");
        return Gens.lists(fragment, 0, 14).map(parts -> String.join("", parts));
    }

    /**
     * URL-shaped text for esc_url: allowed and refused schemes in mixed case, protocol-relative and relative forms,
     * ";//", brackets, encoded line breaks, character references, quotes, spaces, controls, non-ASCII text, script
     * names, "../", "//", '#' and '?', user and port parts, joined in any order.
     */
    static Gen<String> escUrls() {
        Gen<String> scheme = Gens.elements(
                "http:",
                "HTTP:",
                "https://",
                "hTtPs://",
                "mailto:",
                "MAILTO:",
                "tel:",
                "javascript:",
                "JavaScript:",
                "data:",
                "foo:",
                "ftp://",
                "file:///",
                "feed:",
                "urn:",
                "irc6://",
                "web+x:",
                "a.b-c+d:",
                "1x:",
                "");
        Gen<String> piece = Gens.elements(
                "//",
                "/",
                ";//",
                ":",
                "::",
                "e.com",
                "E.COM",
                "a@b",
                "u:p@",
                "@",
                ":80",
                ":0",
                ":65536",
                ":99999",
                ":8a",
                "[",
                "]",
                "[::1]",
                "a[1]",
                "?b[]=2",
                "#",
                "#f",
                "?",
                "?q=1&r=2",
                "&",
                "&amp;",
                "&#39;",
                "&#038;",
                "&quot;",
                "&bogus;",
                "&#x3a;",
                "&colon;",
                "&#106;",
                "&lt;",
                "&nbsp;",
                "'",
                "\"",
                "<",
                ">",
                " ",
                "  ",
                "\t",
                "\n",
                "\r",
                "\0",
                "\u000b",
                "\u0001",
                "\u007f",
                "%",
                "%0",
                "%0d",
                "%0A",
                "%0D%0a",
                "%%0d0a",
                "%20",
                "%5B",
                "\u00e9",
                "\u2028",
                "\ud83d\ude00",
                "\u00a0",
                "x.php",
                "index.php?p=1",
                "a-b.PHP",
                "../",
                "./",
                "..",
                "0",
                "x",
                "\\",
                "`",
                "{",
                "}",
                "^",
                "|",
                "*",
                "$",
                "!",
                ",",
                "~",
                "+",
                "(",
                ")",
                "=",
                ".");
        Gen<String> rest = Gens.lists(piece, 0, 12).map(parts -> String.join("", parts));
        Gen<String> lead = Gens.elements("", "", "", " ", "\t", "\n ", "\0", "\u000b", "  ");
        return random -> lead.next(random) + scheme.next(random) + rest.next(random);
    }

    /**
     * Entity-dense text for the text-context decoder: named references with and without ';', legacy names followed
     * by letters, digits, '=' and other characters, numeric references in every form, and stray '&' and '#'.
     */
    static Gen<String> entityText() {
        Gen<String> piece = Gens.elements(
                "&",
                "&amp",
                "&amp;",
                "&AMP;",
                "&Amp;",
                "&not",
                "&notin",
                "&notin;",
                "&notit;",
                "&copy",
                "&copy;",
                "&COPY",
                "&lt",
                "&LT",
                "&lT;",
                "&gt",
                "&nbsp",
                "&nbsp;",
                "&hellip",
                "&hellip;",
                "&ThickSpace;",
                "&NotNestedGreaterGreater;",
                "&CounterClockwiseContourIntegral;",
                "&#",
                "&#;",
                "&#x;",
                "&#X41;",
                "&#65",
                "&#65;",
                "&#0;",
                "&#00000000065;",
                "&#x0000000041",
                "&#128;",
                "&#x92;",
                "&#x81;",
                "&#xD800;",
                "&#x110000;",
                "&#99999999;",
                "&#1;",
                "&#x7f;",
                "&#13;",
                "&#xg;",
                "a",
                "Z",
                "9",
                "=",
                ";",
                " ",
                "#",
                "x",
                "\u00e9",
                "<",
                "\u0000",
                "\r\n");
        return Gens.lists(piece, 0, 16).map(parts -> String.join("", parts));
    }
}
