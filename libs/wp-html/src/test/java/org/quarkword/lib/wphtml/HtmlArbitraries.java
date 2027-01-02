package org.quarkword.lib.wphtml;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.random.RandomGenerator;
import org.quarkword.testing.gen.Gen;

/**
 * Generators for the generated parity cases (Task 6): markup in every token and attribute form the tag processor
 * reads, next_tag queries with typed and mistyped values, op scripts over reads, edits, flushes, bookmarks and seeks,
 * URI round trips and is_void names.
 *
 * <p>Every string is whole UTF-16 (an emoji is one piece, and a cut never splits a pair), so no value holds a lone
 * surrogate, which JSON could not carry to PHP. Shapes that WordPress answers differently by design, or where it
 * stops with a fatal error, are kept out:
 * <ul>
 *   <li>D5: an attribute name PHP stores as an integer key ({@code "1"}, {@code "-5"}) is never written with set or
 *       remove, never copied from a source tag, never read with get once edits may be queued (WordPress reads an
 *       earlier tag's queued edit), and a document holding one gets no {@code names} op (WordPress lists it as an
 *       int).
 *       Such names still appear in markup, are read in read-only scripts, and are class names, whose rule is copied;
 *   <li>D6: while the processor stays on one tag, an attribute is removed at most once (remove, or set to false,
 *       under one lowercased name), and removing {@code class} is never mixed with add_class or remove_class there;
 *   <li>D3: a script queues far fewer than 1,000 edits, so WordPress never applies them before getUpdatedHtml();
 *   <li>the first op of every script moves the processor, so set_bookmark never runs before the first token
 *       (a PHP TypeError, an IllegalStateException here).
 * </ul>
 */
final class HtmlArbitraries {

    private static final JsonNodeFactory NODES = JsonNodeFactory.instance;

    private HtmlArbitraries() {}

    // ---- pieces

    private static final List<String> WORDS =
            List.of("abc", "xyz", "Hi ", "there", "a b", " ", "0", "wp", "x", "Text\u00e9", "\ud83d\ude00 ok");

    /** Character references: named with and without ';', legacy names before '=' and letters, numeric edges. */
    private static final List<String> ENTITIES = List.of(
            "&amp;",
            "&lt;",
            "&gt;",
            "&quot;",
            "&#39;",
            "&#x27;",
            "&nbsp;",
            "&nbsp",
            "&amp",
            "&notit;",
            "&not",
            "&notin;",
            "&copy",
            "&copy=",
            "&copyx",
            "&#0;",
            "&#x0;",
            "&#13;",
            "&#10;",
            "&#x80;",
            "&#x9F;",
            "&#xD800;",
            "&#xDFFF;",
            "&#x110000;",
            "&#99999999999;",
            "&#;",
            "&#x;",
            "&",
            "&&",
            "&#65",
            "&#x41g",
            "&AMP;",
            "&AMP",
            "&lt",
            "&LT;",
            "&bogus;",
            "&#32;",
            "&#9;",
            "&#x20;",
            "&ensp;",
            "&NewLine;",
            "&Tab;",
            "&gt",
            "&#0000000065;",
            "&#x00000041;",
            "&#128512;",
            "&#xFFFD;",
            "&#xFFFE;");

    /** Controls, odd whitespace, a BOM, NBSP, emoji and the syntax characters text may hold. */
    private static final List<String> TEXT_ODDITIES = List.of(
            "\u0000",
            "\u000b",
            "\f",
            "\r",
            "\r\n",
            "\n",
            "\t",
            "\u00a0",
            "\ufeff",
            "\ud83d\ude00",
            "\u00e9",
            "\u0130",
            "\ufffd",
            "<",
            ">",
            "\"",
            "'",
            "=",
            "</",
            "<!",
            "<?",
            "< b",
            "<3",
            "<>",
            "<=c",
            "a<",
            "]]>",
            "-->",
            "--!>");

    private static final List<String> TAG_NAMES = List.of(
            "a",
            "P",
            "DiV",
            "my-el:x.y",
            "a<b",
            "a\"b",
            "\u0130",
            "br",
            "BR",
            "img",
            "Img",
            "figure",
            "figcaption",
            "span",
            "ul",
            "li",
            "pre",
            "LISTING",
            "svg",
            "math",
            "mi",
            "foreignObject",
            "path",
            "input",
            "video",
            "source",
            "x-y",
            "a\u0000b",
            "image",
            "h2",
            "b",
            "i",
            "annotation-xml",
            "desc",
            "div",
            "p");

    private static final List<String> SPECIAL_NAMES = List.of(
            "script",
            "style",
            "textarea",
            "title",
            "iframe",
            "noembed",
            "noframes",
            "xmp",
            "SCRIPT",
            "Style",
            "TITLE",
            "TextArea",
            "Xmp");

    private static final List<String> PLAIN_NAMES = List.of(
            "class",
            "id",
            "src",
            "href",
            "alt",
            "width",
            "height",
            "loading",
            "decoding",
            "srcset",
            "sizes",
            "data-id",
            "style",
            "title",
            "rel",
            "target",
            "CLASS",
            "Class",
            "data-x",
            "DATA-X",
            "poster",
            "data",
            "action",
            "cite",
            "aria-label",
            "data-wp-on--click",
            "xlink:href",
            "ID",
            "a",
            "b",
            "n1");

    /** Names with syntax characters, controls, non-ASCII letters and PHP integer keys. */
    private static final List<String> ODD_NAMES = List.of(
            ":",
            "@click",
            "v-bind:x",
            "=",
            "==",
            "=a",
            "a=",
            "a/b",
            "/",
            "@",
            "#x",
            "[x]",
            "(x)",
            ".x",
            "\"q\"",
            "'q'",
            "<a",
            "a<b",
            "x\u0000",
            "X\u0000",
            "\u0000",
            "\u00c9\u00c9",
            "\u00e9",
            "&amp;",
            "x&lt;",
            "\ufeff",
            "1",
            "01",
            "-1",
            "0",
            "12",
            "-0",
            "+1",
            "1e3",
            "\ud83d\ude00",
            "a\ufffd",
            "a\uffff",
            "\u212a",
            "a\u0001",
            "a\u007f",
            "a b",
            "");

    private static final List<String> CLASS_NAMES = List.of(
            "",
            "a",
            "A",
            "b",
            "wp-block-image",
            "size-large",
            "is-style-rounded",
            "has-text-color",
            "x&y",
            "x&amp;y",
            "x&#32;y",
            "\u00e9",
            "\u00c9",
            "\u0000",
            "a b",
            " a",
            "c\u000bd",
            " c",
            "\ud83d\ude00",
            "q\"<&",
            "'",
            "\t",
            "1",
            "0",
            "-5",
            "007",
            "9223372036854775807",
            "c1",
            "c2",
            "wp-elements-123",
            "a\u00a0b");

    /** Plain attribute values: quotes, entities, controls, CSS and markup. */
    private static final List<String> PLAIN_VALUES = List.of(
            "a",
            "",
            " ",
            "\"",
            "'",
            "<>&\"'",
            "&amp;",
            "&amp;amp;",
            "&#39;",
            "&#x27;",
            "&lt;",
            "&notit;",
            "&copy",
            "x&y",
            "a\nb",
            "a\r\nb",
            "a\rb",
            "a\u0000b",
            "\u00e9\ud83d\ude00",
            "color:red;background:url(\"x\")",
            "width:10px",
            "x &amp; y",
            "q\"<&",
            "\t",
            "&#0;",
            "&#xD800;",
            "&#128512;",
            "&nbsp;",
            "]]>",
            "-->",
            "</a>",
            "javascript:x",
            "\ufffd",
            "a b  c",
            "wp-block-image size-large",
            "a.png 1x, b.png 2x",
            "_blank",
            "noreferrer noopener",
            "lazy",
            "100");

    /** Hostile and odd URLs, as a caller could pass them to set_attribute on a URI attribute. */
    private static final List<String> HOSTILE_URLS = List.of(
            "javascript:alert(1)",
            "JaVaScRiPt:x",
            " javascript:x",
            "\u0000javascript:x",
            "jav\tascript:x",
            "jav&#x09;ascript:x",
            "&#106;avascript:x",
            "&#x6A;avascript:x",
            "&#0000106avascript:x",
            "java\nscript:x",
            "javascript&colon;x",
            "javascript&#58;x",
            "vbscript:x",
            "data:text/html,<script>",
            "DATA:x",
            "livescript:x",
            "//evil.com",
            "\\\\evil.com",
            "http:/\\x",
            "http://a\"onerror=\"x",
            "http://a'b",
            "http://a<b>c",
            "http://a b",
            "http://a&b=1&amp;c=2",
            "&amp;#038;",
            "&#39;",
            "&#038;",
            "&quot;",
            "mailto:a@b",
            "mailto:a%0d%0ab",
            "tel:+1",
            "urn:x",
            "ftp://h/p",
            "/rel/path?x=1&y=2",
            "?q=1",
            "#frag",
            "x",
            "",
            " ",
            "https://\u4f8b\u3048.jp/\u30d1\u30b9",
            "http://\ud83d\ude00.com/\ud83d\ude00",
            "%6Aavascript:x",
            "javascript%3Ax",
            "jav%09ascript:x",
            "http://a/\u007f",
            "http://a/\u0001b",
            "feed:javascript:x",
            "http:javascript:x",
            "javascript:/*http://*/",
            "\u3000javascript:x",
            "javascript :x",
            "java\rscript:x",
            "https://a/?a[]=1",
            "https://a/%zz",
            "&lt;script&gt;",
            "http://a/&#x26;",
            "https://a.com/b c",
            "irc6://x",
            "webcal://x",
            "xmpp:x",
            "gopher://",
            "news:x",
            "svn+ssh://x",
            "HTTP://X",
            "Https://x",
            ":x",
            "a:b:c",
            "http://[::1]:80/",
            "http://u:p@e.com:99999/",
            "e.com",
            "x.php",
            "../a",
            ";//e.com",
            "http://e.com/?a=1&amp;b=2");

    private static final List<String> URI_NAMES = List.of(
            "href",
            "SRC",
            "data",
            "srcset",
            "poster",
            "src",
            "HREF",
            "Href",
            "action",
            "cite",
            "formaction",
            "longdesc",
            "usemap",
            "xlink:href",
            "background",
            "codebase",
            "ping",
            "profile",
            "itemtype",
            "manifest");

    private static final List<String> BOOKMARK_NAMES = List.of("a", "b", "first", "img", "0", "\u00e9", "", "p");

    private static final List<String> VOID_NAMES = List.of(
            "img",
            "IMG",
            "Img",
            "br",
            "hr",
            "input",
            "source",
            "track",
            "wbr",
            "area",
            "base",
            "basefont",
            "bgsound",
            "col",
            "embed",
            "frame",
            "keygen",
            "link",
            "meta",
            "param",
            "div",
            "p",
            "svg",
            "image",
            "menuitem",
            "template",
            "",
            "\u0130MG",
            "\u0131mg",
            "\u212aeygen",
            "\u017fource",
            "img\u0000",
            "img ",
            " br",
            "brr",
            "b",
            "hr/",
            "\ud83d\ude00",
            "BR",
            "Input",
            "a");

    // ---- small helpers

    private static <T> T pick(RandomGenerator r, List<T> xs) {
        return xs.get(r.nextInt(xs.size()));
    }

    private static boolean chance(RandomGenerator r, double p) {
        return r.nextDouble() < p;
    }

    private static String repeat(RandomGenerator r, List<String> pieces, int min, int max) {
        int n = min + r.nextInt(max - min + 1);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < n; i++) {
            sb.append(pick(r, pieces));
        }
        return sb.toString();
    }

    private static String withoutQuote(String v, char quote) {
        return v.replace(String.valueOf(quote), "");
    }

    /** {@code v} without HTML whitespace, so that it stays one unquoted value. */
    private static String unquotable(String v) {
        StringBuilder sb = new StringBuilder(v.length());
        for (int i = 0; i < v.length(); i++) {
            char c = v.charAt(i);
            if (!Ascii.isWhitespace(c)) {
                sb.append(c);
            }
        }
        return sb.isEmpty() ? "x" : sb.toString();
    }

    /** {@code s} cut before index {@code at}, never between the halves of a surrogate pair. */
    private static String cut(String s, int at) {
        if (at > 0 && at < s.length() && Character.isHighSurrogate(s.charAt(at - 1))) {
            at--;
        }
        return s.substring(0, at);
    }

    // ---- text and attributes

    /** Text with references, controls, odd whitespace, a BOM, emoji and '<' before a non-letter. */
    private static String text(RandomGenerator r, boolean dense) {
        int n = r.nextInt(7);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < n; i++) {
            double f = r.nextDouble();
            if (f < (dense ? 0.5 : 0.25)) {
                sb.append(pick(r, ENTITIES));
            } else if (f < (dense ? 0.65 : 0.45)) {
                sb.append(pick(r, TEXT_ODDITIES));
            } else {
                sb.append(pick(r, WORDS));
            }
        }
        return sb.toString();
    }

    /** Attribute names: the common ones and the odd ones, PHP integer keys included. */
    static Gen<String> attributeName() {
        return r -> chance(r, 0.55) ? pick(r, PLAIN_NAMES) : pick(r, ODD_NAMES);
    }

    /** Class names, including "", names with spaces, '&amp;', '<', quotes and PHP integer keys. */
    static Gen<String> className() {
        return r -> pick(r, CLASS_NAMES);
    }

    /** URI attribute names in several cases: href, SRC, data, srcset, poster and the other kses ones. */
    static Gen<String> uriName() {
        return r -> pick(r, URI_NAMES);
    }

    /** A port of lib-wp-kses's esc_url generator: schemes, authority parts, brackets, breaks, references and junk. */
    static Gen<String> uriValue() {
        List<String> schemes = List.of(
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
                "",
                "",
                "");
        List<String> pieces = List.of(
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
                "\u0000",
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
        List<String> leads = List.of("", "", "", "", " ", "\t", "\n ", "\u0000", "\u000b", "  ");
        return r -> pick(r, leads) + pick(r, schemes) + repeat(r, pieces, 0, 10);
    }

    /** Attribute values: plain, entity-laden, CR/LF/NUL, and the URI values of the kses esc_url generator. */
    static Gen<String> attributeValue() {
        Gen<String> uri = uriValue();
        return r -> {
            double f = r.nextDouble();
            if (f < 0.3) {
                return pick(r, PLAIN_VALUES);
            }
            if (f < 0.5) {
                return text(r, true);
            }
            if (f < 0.6) {
                return pick(r, List.of("a\rb", "a\r\nb", "a\nb", "\r", "\u0000", "a\u0000", "\u0000\r\n", "x\r\r\ny"));
            }
            if (f < 0.7) {
                return repeat(r, CLASS_NAMES, 1, 5).replace("\u0000", "") + pick(r, List.of("", " ", "\t"));
            }
            if (f < 0.88) {
                return uri.next(r);
            }
            return pick(r, HOSTILE_URLS);
        };
    }

    /** One attribute in every HT5 form, with {@code name}. */
    private static String attribute(RandomGenerator r, String name, boolean gt) {
        double f = r.nextDouble();
        if (f < 0.15) {
            return name;
        }
        String eq = pick(r, List.of("=", "=", "=", " = ", "=\t", "\n=", " ="));
        if (f < 0.22) {
            return name + eq + pick(r, List.of("\"\"", "''"));
        }
        String v = attributeValue().next(r);
        if (f < 0.5) {
            return name + eq + '"' + withoutQuote(v, '"') + '"';
        }
        if (f < 0.65) {
            return name + eq + '\'' + withoutQuote(v, '\'') + '\'';
        }
        if (f < 0.92) {
            String u = unquotable(v);
            if (chance(r, 0.3)) {
                u += pick(r, List.of("/", "=", "<", "\"", "'", "`"));
            }
            if (gt && chance(r, 0.5)) {
                u += pick(r, List.of(">", "a>b", ">>", "/>", ">c"));
            }
            return name + eq + u;
        }
        return name + "=";
    }

    /** A tag opener: attributes in every form, separators including '/', duplicates in other cases. */
    private static String opener(RandomGenerator r) {
        String name = pick(r, TAG_NAMES);
        int n = chance(r, 0.08) ? 8 + r.nextInt(13) : r.nextInt(7);
        boolean gt = chance(r, 0.2);
        StringBuilder sb = new StringBuilder("<").append(name);
        List<String> used = new ArrayList<>();
        boolean quoted = false;
        for (int i = 0; i < n; i++) {
            String attributeName;
            if (!used.isEmpty() && chance(r, 0.2)) {
                String prior = pick(r, used);
                attributeName = chance(r, 0.5) ? Ascii.lower(prior) : Ascii.upper(prior);
            } else {
                attributeName = attributeName().next(r);
            }
            used.add(attributeName);
            String a = attribute(r, attributeName, gt);
            String sep = i == 0 || !quoted
                    ? pick(r, List.of(" ", " ", " ", "\t", "\n", "\f", "/", " / ", "\r\n"))
                    : pick(r, List.of(" ", " ", "\t", "\n", "/", " / ", "\r\n", "", ""));
            sb.append(sep).append(a);
            quoted = a.endsWith("\"") || a.endsWith("'");
        }
        sb.append(pick(r, List.of(">", ">", ">", "/>", " />", " >", "/ >", "\t>")));
        return sb.toString();
    }

    private static String closer(RandomGenerator r) {
        String name = chance(r, 0.15) ? pick(r, List.of("br", "BR")) : pick(r, TAG_NAMES);
        return "</" + name + pick(r, List.of(">", ">", " >", " a=b>", "/>", " class=\"x\">", "\n>", " \u0000>"));
    }

    private static final List<String> COMMENTS = List.of(
            "<!-->",
            "<!--->",
            "<!---->",
            "<!-- x --!>",
            "<!-- x -- >",
            "<!--x-->",
            "<!-- wp:image {\"id\":12,\"sizeSlug\":\"large\"} -->",
            "<!-- /wp:image -->",
            "<!--<script>-->",
            "<!---x--->",
            "<!-- a -- b -->",
            "<!--\u0000-->",
            "<!--\r\n-->",
            "<!-- --->",
            "<!--->x-->");

    private static final List<String> DECLARATIONS = List.of(
            "<!DOCTYPE html>",
            "<!doctype html PUBLIC \"-//W3C//DTD HTML 4.01//EN\">",
            "<!DOCTYPE>",
            "<!DOCTYPE html SYSTEM \"about:legacy-compat\">",
            "<!DOCTYPE html \u0000>",
            "<!x>",
            "<!>",
            "<![CDATA[x]]>",
            "<![CDATA[a>b]]>",
            "<![CDATA[>",
            "<![cdata[x]]>",
            "<![CDATA[]]>",
            "<!-x>",
            "<?php echo 1 ?>",
            "<?xml version=\"1.0\"?>",
            "<?x-y ?>",
            "<?:a b?>",
            "<?>",
            "<??>",
            "<?x>",
            "<?\u0000>",
            "</>",
            "</ >",
            "</%x>",
            "</3>",
            "</\u0000>",
            "</ a>",
            "</#x>",
            "</>x</>");

    private static final List<String> JUNK =
            List.of("< p>", "<3", "a<b", "<\u0000>", "<p\u0000>", "\ufeff<p>", "<", "< ", "<!", "<?", "</", "x<", "<=");

    private static final List<String> BLOCK_MARKUP = List.of(
            "<!-- wp:image {\"id\":12,\"sizeSlug\":\"large\"} -->",
            "<figure class=\"wp-block-image size-large is-resized\">",
            "<img src=\"https://e.com/a.png\" alt=\"\" class=\"wp-image-12\" width=\"100\" height=\"50\""
                    + " srcset=\"a.png 1x, b.png 2x\" loading=\"lazy\" decoding=\"async\"/>",
            "<figcaption class=\"wp-element-caption\">",
            "</figcaption>",
            "</figure>",
            "<!-- /wp:image -->",
            "<!-- wp:paragraph {\"align\":\"center\"} -->",
            "<p class=\"has-text-align-center has-x-color has-text-color\" style=\"font-size:1.2em\">",
            "</p>",
            "<!-- /wp:paragraph -->",
            "<!-- wp:group {\"layout\":{\"type\":\"constrained\"}} -->",
            "<div class=\"wp-block-group\">",
            "</div>",
            "<!-- /wp:group -->",
            "<!-- wp:media-text -->",
            "<div class=\"wp-block-media-text alignwide is-stacked-on-mobile\">"
                    + "<figure class=\"wp-block-media-text__media\"><img src=\"x.jpg\" alt=\"\"/></figure>"
                    + "<div class=\"wp-block-media-text__content\">",
            "<a href=\"https://e.com/?a=1&amp;b=2\" target=\"_blank\" rel=\"noreferrer noopener\">",
            "</a>",
            "<video controls poster=\"p.jpg\" src=\"v.mp4\"></video>",
            "<ul class=\"wp-block-list\"><li>a</li></ul>",
            "<h2 class=\"wp-block-heading\" id=\"h\">",
            "</h2>",
            "<pre class=\"wp-block-code\"><code>\nx</code></pre>",
            "<pre>\n",
            "<listing>\r\n",
            "<textarea>\nx</textarea>",
            "<br>",
            "</br>",
            "<hr class=\"wp-block-separator has-alpha-channel-opacity\"/>",
            "<span class=\"wp-block-footnotes\">");

    /** Script, style and the RCDATA/RAWTEXT elements, with escape sequences and odd or missing closers. */
    private static String special(RandomGenerator r) {
        String name = pick(r, SPECIAL_NAMES);
        List<String> body = List.of(
                "<b>",
                "</b>",
                "<!--",
                "-->",
                "--!>",
                "<script>",
                "</script>",
                "<script",
                "</scrip",
                "</script",
                "</scriptx>",
                "</style >",
                "</style\f>",
                "</style/x>",
                "</style x='>'>",
                "</STYLE >",
                "</" + name,
                "</" + name + "x>",
                "<" + name + ">",
                "&amp;",
                "&notit;",
                "&#10;",
                "\u0000",
                "\r\n",
                "\r",
                "\n",
                "x",
                "<svg>",
                "<style>",
                "</TEXTAREA/x>",
                "</title\f>",
                "<![CDATA[",
                "]]>",
                "\"",
                "'",
                "=",
                "<!--<script>",
                "-->",
                "<!-- <script> --> </script",
                text(r, true));
        List<String> closers = List.of(
                "</" + name + ">",
                "</" + name + ">",
                "</" + Ascii.upper(name) + " >",
                "</" + name + "/>",
                "</" + name + "\tx=y>",
                "</" + name + " a=\"b>c\">",
                "",
                "</" + name,
                "</" + name + " =\">",
                "</" + name + " x=\"b</" + name + ">\" c",
                "</" + name + " ==",
                "</" + name + "\n>");
        return "<" + name + pick(r, List.of("", "", " a=1", " type=\"text/x\"", "\n", "/")) + ">"
                + repeat(r, body, 0, 6) + pick(r, closers);
    }

    /** svg and math with nested special elements, CDATA lookalikes, PIs and foreign names. */
    private static String foreign(RandomGenerator r) {
        String root = pick(r, List.of("svg", "math", "SVG"));
        List<String> inner = List.of(
                special(r),
                "<g>",
                "</g>",
                "<mi>",
                "</mi>",
                "<foreignObject>",
                "</foreignObject>",
                "<![CDATA[x<y]]>",
                "<![CDATA[a>b]]>",
                "<title><b>x</b></title>",
                "<desc>",
                "<annotation-xml encoding=\"text/html\">",
                "<path d=\"M0 0\"/>",
                "<?xml-stylesheet x?>",
                "<?pi x?>",
                "<!--c-->",
                "<style>a{}</style>",
                "<script>x</script>",
                "<image href=\"a.png\"/>");
        return "<" + root + ">" + repeat(r, inner, 1, 5) + pick(r, List.of("</" + root + ">", "", "</" + root));
    }

    private static final List<String> INCOMPLETE_TAILS = List.of(
            "<",
            "<a",
            "<a b",
            "<a b=",
            "<a b=\"x",
            "<a b=\"x\"",
            "<!--",
            "<!-- x -",
            "<?x",
            "</a",
            "<style>",
            "<script>a</script",
            "<!DOCTYPE",
            "<![CDATA[",
            "</",
            "<a b=c",
            "<script><!--<script>",
            "<textarea>x</textarea",
            "<title>",
            "</%");

    /** One fragment of markup. */
    private static String fragment(RandomGenerator r) {
        int roll = r.nextInt(100);
        if (roll < 20) {
            return text(r, chance(r, 0.3));
        }
        if (roll < 42) {
            return opener(r);
        }
        if (roll < 50) {
            return closer(r);
        }
        if (roll < 58) {
            return pick(r, COMMENTS);
        }
        if (roll < 65) {
            return pick(r, DECLARATIONS);
        }
        if (roll < 75) {
            return special(r);
        }
        if (roll < 79) {
            return foreign(r);
        }
        if (roll < 93) {
            return pick(r, BLOCK_MARKUP);
        }
        if (roll < 97) {
            return pick(r, JUNK);
        }
        return "<" + pick(r, List.of("3", " ", "=", "\u0000", "\u00e9", "-", "!", "?"));
    }

    /**
     * Markup: 0 to 12 fragments of text, openers, closers, comments, declarations, special elements, foreign
     * content and block markup, sometimes led by a BOM, NUL or CR, with the last fragment sometimes cut mid-token or
     * followed by an incomplete tail.
     */
    static Gen<String> markup() {
        return r -> {
            StringBuilder sb = new StringBuilder();
            if (chance(r, 0.12)) {
                sb.append(pick(r, List.of("\ufeff", "\ufeff\ufeff", "\u0000", "\r\n", "\r", "\n")));
            }
            int n = r.nextInt(13);
            int lastStart = 0;
            for (int i = 0; i < n; i++) {
                lastStart = sb.length();
                sb.append(fragment(r));
            }
            String html = sb.toString();
            if (n > 0 && chance(r, 0.1) && html.length() > lastStart) {
                html = cut(html, lastStart + r.nextInt(html.length() - lastStart));
            } else if (chance(r, 0.1)) {
                html += pick(r, INCOMPLETE_TAILS);
            }
            return html;
        };
    }

    // ---- queries

    private static JsonNode mistyped(RandomGenerator r) {
        return pick(
                r,
                List.<JsonNode>of(
                        NODES.numberNode(1),
                        NODES.booleanNode(true),
                        NODES.nullNode(),
                        NODES.arrayNode().add("a"),
                        NODES.numberNode(1.5)));
    }

    /** What a document holds, read with the processor: its tag names, attribute names and class names (D5 too). */
    static final class DocInfo {
        final List<String> tags = new ArrayList<>();
        final List<String> attributes = new ArrayList<>();
        final List<String> classes = new ArrayList<>();
        boolean integerNames;

        DocInfo(String html) {
            HtmlTagProcessor p = new HtmlTagProcessor(html);
            while (p.nextTag(TagQuery.any().visitingClosers())) {
                tags.add(p.getTag());
                for (String name : p.getAttributeNamesWithPrefix("")) {
                    attributes.add(name);
                    integerNames |= PhpKeys.isInteger(name);
                }
                classes.addAll(p.classList());
            }
        }

        /** A tag name of the document, or one from the pool when it has none or by chance. */
        String tag(RandomGenerator r, List<String> pool) {
            return tags.isEmpty() || chance(r, 0.4) ? pick(r, pool) : pick(r, tags);
        }

        String attribute(RandomGenerator r) {
            return attributes.isEmpty() || chance(r, 0.5) ? attributeName().next(r) : pick(r, attributes);
        }

        String className(RandomGenerator r) {
            return classes.isEmpty() || chance(r, 0.5)
                    ? HtmlArbitraries.className().next(r)
                    : pick(r, classes);
        }
    }

    private static final List<String> QUERY_TAGS;

    static {
        List<String> tags = new ArrayList<>(TAG_NAMES);
        tags.addAll(List.of("", "a\ufffdb", "script", "style", "TITLE", "textarea", "my:tag", "x-y", "IMG"));
        QUERY_TAGS = List.copyOf(tags);
    }

    /**
     * A next_tag query for {@code doc}: null, a tag name, or an object over tag_name, class_name, match_offset and
     * tag_closers with typed and mistyped values; the names come from the document when it has them.
     */
    static JsonNode query(RandomGenerator r, DocInfo doc) {
        double f = r.nextDouble();
        if (f < 0.2) {
            return NODES.nullNode();
        }
        if (f < 0.4) {
            return NODES.textNode(doc.tag(r, QUERY_TAGS));
        }
        ObjectNode q = NODES.objectNode();
        double t = r.nextDouble();
        if (t < 0.55) {
            q.put("tag_name", doc.tag(r, QUERY_TAGS));
        } else if (t < 0.63) {
            q.set("tag_name", mistyped(r));
        }
        double c = r.nextDouble();
        if (c < 0.35) {
            q.put("class_name", doc.className(r));
        } else if (c < 0.4) {
            q.set("class_name", mistyped(r));
        }
        double o = r.nextDouble();
        if (o < 0.3) {
            q.put("match_offset", pick(r, List.of(0, 1, 1, 2, 2, 3, -1, 5)));
        } else if (o < 0.38) {
            q.set(
                    "match_offset",
                    pick(
                            r,
                            List.<JsonNode>of(
                                    NODES.textNode("2"),
                                    NODES.numberNode(1.5),
                                    NODES.booleanNode(true),
                                    NODES.numberNode(new BigInteger("99999999999999999999")),
                                    NODES.numberNode(Long.MAX_VALUE))));
        }
        double v = r.nextDouble();
        if (v < 0.3) {
            q.put("tag_closers", "visit");
        } else if (v < 0.38) {
            q.set(
                    "tag_closers",
                    pick(
                            r,
                            List.<JsonNode>of(
                                    NODES.textNode("skip"),
                                    NODES.booleanNode(true),
                                    NODES.textNode("VISIT"),
                                    NODES.numberNode(1))));
        }
        return q;
    }

    /** {@link #query(RandomGenerator, DocInfo)} over a fresh document of its own (the brief's shape). */
    static Gen<JsonNode> query() {
        Gen<String> markup = markup();
        return r -> query(r, new DocInfo(markup.next(r)));
    }

    /** {"html", "query"} for the tags fn. */
    static Gen<JsonNode> tagsInputs() {
        Gen<String> markup = markup();
        return r -> {
            String html = markup.next(r);
            ObjectNode in = NODES.objectNode();
            in.put("html", html);
            in.set("query", query(r, new DocInfo(html)));
            return in;
        };
    }

    // ---- op scripts

    /** set_attribute values of every JSON type: text, true, false, integers (beyond long too), floats and null. */
    private static JsonNode setValue(RandomGenerator r, String name) {
        double f = r.nextDouble();
        if (f < 0.5) {
            boolean uri =
                    URI_NAMES.contains(Ascii.lower(name)) || Ascii.lower(name).equals("data-url");
            return NODES.textNode(
                    uri && chance(r, 0.6)
                            ? pick(r, HOSTILE_URLS)
                            : attributeValue().next(r));
        }
        if (f < 0.58) {
            return NODES.booleanNode(true);
        }
        if (f < 0.66) {
            return NODES.booleanNode(false);
        }
        if (f < 0.76) {
            return switch (r.nextInt(8)) {
                case 0 -> NODES.numberNode(0);
                case 1 -> NODES.numberNode(-1);
                case 2 -> NODES.numberNode((1L << 53) + 1);
                case 3 -> NODES.numberNode(Long.MIN_VALUE);
                case 4 -> NODES.numberNode(Long.MAX_VALUE);
                case 5 -> NODES.numberNode(new BigInteger("18446744073709551616"));
                case 6 -> NODES.numberNode(new BigInteger("-9223372036854775809"));
                default -> NODES.numberNode(r.nextLong(-1_000_000_000_000L, 1_000_000_000_000L));
            };
        }
        if (f < 0.9) {
            double d = switch (r.nextInt(6)) {
                case 0 ->
                    pick(
                            r,
                            List.of(
                                    0.1 + 0.2,
                                    1.0,
                                    1.5,
                                    1e14,
                                    1e15,
                                    1e20,
                                    1e21,
                                    1e-5,
                                    1e-4,
                                    -0.0,
                                    123456789012345.0,
                                    1.0 / 3,
                                    0.1,
                                    100.0,
                                    1e-7,
                                    Double.MIN_VALUE,
                                    Double.MAX_VALUE,
                                    99999999999999.9,
                                    0.00001234));
                case 1 -> r.nextDouble(-1e6, 1e6);
                case 2 -> r.nextDouble() * Math.pow(10, r.nextInt(41) - 20);
                default -> {
                    double bits;
                    do {
                        bits = Double.longBitsToDouble(r.nextLong());
                    } while (!Double.isFinite(bits));
                    yield bits;
                }
            };
            return NODES.numberNode(d);
        }
        return NODES.nullNode();
    }

    /** A name for set or remove: the document's names and the pools, never a PHP integer key (D5). */
    private static String writableName(RandomGenerator r, DocInfo doc) {
        String name = doc.attribute(r);
        while (PhpKeys.isInteger(name)) {
            name = doc.attribute(r);
        }
        return name;
    }

    /** What the processor has done on its current token: the D6 guard. */
    private static final class Stay {
        final Set<String> removed = new HashSet<>();
        boolean classRemoved;
        boolean classOps;

        void reset() {
            removed.clear();
            classRemoved = false;
            classOps = false;
        }
    }

    private static ArrayNode op(String name, JsonNode... args) {
        ArrayNode op = NODES.arrayNode().add(name);
        for (JsonNode arg : args) {
            op.add(arg);
        }
        return op;
    }

    private static ArrayNode op(String name, String arg) {
        return op(name, NODES.textNode(arg));
    }

    /** A move: next_tag with a query, or next_token. */
    private static ArrayNode move(RandomGenerator r, DocInfo doc) {
        if (chance(r, 0.35)) {
            return op("next_token");
        }
        JsonNode q = query(r, doc);
        return q.isNull() && chance(r, 0.5) ? op("next_tag") : op("next_tag", q);
    }

    /** A removal of {@code name} if the stay allows it (D6), else a read of it. */
    private static ArrayNode removal(Stay stay, String name, boolean viaSet) {
        String key = Ascii.lower(name);
        boolean isClass = key.equals("class");
        if (stay.removed.contains(key) || (isClass && stay.classOps)) {
            return op("get", name);
        }
        stay.removed.add(key);
        if (isClass) {
            stay.classRemoved = true;
        }
        return viaSet ? op("set", NODES.textNode(name), NODES.booleanNode(false)) : op("remove", name);
    }

    /** A class edit if the stay allows it (D6), else has_class. */
    private static ArrayNode classEdit(Stay stay, RandomGenerator r, DocInfo doc, boolean add) {
        String name = doc.className(r);
        if (stay.classRemoved) {
            return op("has_class", name);
        }
        stay.classOps = true;
        return op(add ? "add_class" : "remove_class", name);
    }

    /** post-featured-image's source: an img whose attributes hold plain and hostile values, no integer names. */
    private static String copySource(RandomGenerator r) {
        List<String> names = List.of(
                "src", "href", "title", "alt", "class", "data-id", "srcset", "SRC", "style", "width", "loading",
                "poster");
        StringBuilder sb = new StringBuilder("<img");
        int n = 1 + r.nextInt(5);
        for (int i = 0; i < n; i++) {
            String value =
                    chance(r, 0.5) ? pick(r, HOSTILE_URLS) : attributeValue().next(r);
            sb.append(' ')
                    .append(pick(r, names))
                    .append("=\"")
                    .append(value.replace("\"", "&quot;"))
                    .append('"');
        }
        sb.append(pick(r, List.of("", " data-bool", " a='q\"'", " ID=1 id=2"))).append('>');
        return sb.toString();
    }

    private static ArrayNode edit(RandomGenerator r, Stay stay, DocInfo doc) {
        int roll = r.nextInt(37);
        if (roll < 16) {
            String name = writableName(r, doc);
            JsonNode value = setValue(r, name);
            if (value.isBoolean() && !value.booleanValue()) {
                return removal(stay, name, true);
            }
            return op("set", NODES.textNode(name), value);
        }
        if (roll < 24) {
            return classEdit(stay, r, doc, true);
        }
        if (roll < 30) {
            return classEdit(stay, r, doc, false);
        }
        if (roll < 35) {
            return removal(stay, writableName(r, doc), false);
        }
        return op("copy", copySource(r));
    }

    /** An op that reads the current token; with {@code edit}, never a get of a PHP integer-key name (D5). */
    private static ArrayNode read(RandomGenerator r, boolean edit, DocInfo doc) {
        int roll = r.nextInt(29);
        if (roll < 10) {
            String name =
                    chance(r, 0.2) ? pick(r, List.of("class", "CLASS", "src", "href", "1", "0")) : doc.attribute(r);
            // D5: with edits queued, WordPress's get_attribute of an integer-key name reads an earlier tag's edit
            return op("get", edit && PhpKeys.isInteger(name) ? "class" : name);
        }
        if (roll < 14) {
            return op("has_class", doc.className(r));
        }
        if (roll < 18) {
            return op("class_list");
        }
        if (roll < 22) {
            return doc.integerNames
                    ? op("get_tag")
                    : op(
                            "names",
                            pick(
                                    r,
                                    List.of(
                                            "", "", "data-", "DATA-", "c", "cl", "class", "h", "x", "\u0000", "\u00e9",
                                            "src")));
        }
        if (roll < 25) {
            return op("get_tag");
        }
        return op(pick(
                r,
                List.of(
                        "token_type",
                        "token_name",
                        "text",
                        "is_tag_closer",
                        "has_self_closing_flag",
                        "paused",
                        "comment_type")));
    }

    /** The inner ops of each_tag or each_token: 0 to 2 reads or edits, under one stay per iteration. */
    private static ArrayNode innerOps(RandomGenerator r, boolean edit, DocInfo doc, List<String> bookmarks) {
        ArrayNode ops = NODES.arrayNode();
        Stay stay = new Stay();
        int n = r.nextInt(3);
        for (int i = 0; i < n; i++) {
            if (edit && chance(r, 0.6)) {
                ops.add(edit(r, stay, doc));
            } else if (chance(r, 0.15)) {
                String name = pick(r, BOOKMARK_NAMES);
                bookmarks.add(name);
                ops.add(op("bookmark", name));
            } else {
                ops.add(read(r, edit, doc));
            }
        }
        return ops;
    }

    /**
     * Whether the script so far has run off the end of the document: its last move returned false and did not pause.
     */
    private static boolean ended(String html, ArrayNode ops) {
        JsonNode results =
                Functions.ours("script", NODES.objectNode().put("html", html).set("ops", ops), null);
        for (int i = ops.size() - 1; i >= 0; i--) {
            String name = ops.get(i).get(0).asText();
            if (name.equals("next_tag") || name.equals("next_token") || name.startsWith("each_")) {
                JsonNode result = results.get(i);
                return result.isBoolean() ? !result.booleanValue() : result.isNumber();
            }
            if (name.equals("seek")) {
                return !results.get(i).booleanValue();
            }
        }
        return false;
    }

    /**
     * An op script of up to {@code n} ops over {@code html}: moves, reads, bookmarks, seeks and spans, getUpdatedHtml
     * mid-way, and with {@code edit} sets of every JSON type, removes, class edits and copies. The first op is a
     * move. Once the processor has run off the end, the script seeks back to a bookmark when it has one, else it
     * ends after a few more ops, so that most ops land on tokens. {@code names} ops are left out when the document
     * holds an integer-key attribute name (D5).
     */
    static ArrayNode ops(RandomGenerator r, String html, int n, boolean edit) {
        DocInfo doc = new DocInfo(html);
        ArrayNode ops = NODES.arrayNode();
        Stay stay = new Stay();
        List<String> bookmarks = new ArrayList<>();
        int afterEnd = 0;
        for (int i = 0; i < n; i++) {
            if (i == 0) {
                ops.add(move(r, doc));
                continue;
            }
            if (ended(html, ops)) {
                if (!bookmarks.isEmpty() && chance(r, 0.7)) {
                    stay.reset();
                    ops.add(op("seek", pick(r, bookmarks)));
                    continue;
                }
                if (++afterEnd > 2) {
                    break;
                }
            }
            int roll = r.nextInt(edit ? 121 : 84);
            if (roll < 30) {
                stay.reset();
                ops.add(move(r, doc));
            } else if (roll < 59) {
                ops.add(read(r, edit, doc));
            } else if (roll < 63) {
                String name = pick(r, BOOKMARK_NAMES);
                bookmarks.add(name);
                ops.add(op("bookmark", name));
            } else if (roll < 67) {
                stay.reset();
                ops.add(op("seek", bookmarkName(r, bookmarks)));
            } else if (roll < 68) {
                ops.add(op("has_bookmark", bookmarkName(r, bookmarks)));
            } else if (roll < 69) {
                ops.add(op("release", bookmarkName(r, bookmarks)));
            } else if (roll < 72) {
                ops.add(op("span", bookmarkName(r, bookmarks)));
            } else if (roll < 74) {
                stay.reset();
                ArrayNode inner = innerOps(r, edit, doc, bookmarks);
                JsonNode q = query(r, doc);
                ops.add(q.isNull() ? op("each_tag", inner) : op("each_tag", q, inner));
            } else if (roll < 75) {
                stay.reset();
                ops.add(op("each_token", innerOps(r, edit, doc, bookmarks)));
            } else if (roll < 77) {
                stay.reset();
                ops.add(op("html"));
            } else if (roll < 78) {
                stay.reset();
                ops.add(op("string"));
            } else if (roll < 84) {
                ops.add(read(r, edit, doc));
            } else {
                ops.add(edit(r, stay, doc));
            }
        }
        return ops;
    }

    private static String bookmarkName(RandomGenerator r, List<String> bookmarks) {
        return bookmarks.isEmpty() || chance(r, 0.1) ? pick(r, BOOKMARK_NAMES) : pick(r, bookmarks);
    }

    /** Markup for a script: at least two fragments, and two in five documents repeated 2 to 8 times. */
    private static String scriptMarkup(RandomGenerator r, Gen<String> markup) {
        String html = markup.next(r);
        while (html.length() < 8) {
            html = markup.next(r);
        }
        return chance(r, 0.4) ? html.repeat(2 + r.nextInt(7)) : html;
    }

    /**
     * {"html", "ops"} for the script fn: markup, sometimes repeated so that edits span many tags, and 1 to 25 ops;
     * read-only without {@code edit}.
     */
    static Gen<JsonNode> scripts(boolean edit) {
        Gen<String> markup = markup();
        return r -> {
            String html = scriptMarkup(r, markup);
            ObjectNode in = NODES.objectNode();
            in.put("html", html);
            in.set("ops", ops(r, html, 1 + r.nextInt(25), edit));
            return in;
        };
    }

    private static final List<String> URI_DOCS = List.of(
            "<a href=\"http://old/\">x</a>",
            "<a>x</a>",
            "<img src=\"o.png\">",
            "<a HREF=o Href=p>",
            "<link rel=x href=y>",
            "<form action=/x>",
            "<a data-url=1>",
            "<video poster=p src=v>",
            "<img srcset=\"a.png 1x, b.png 2x\" src=a.png>",
            "<object data=\"x\">",
            "<figure><img alt=\"z\"/></figure>",
            "<a href=\"o\"><img></a>",
            "<img src=\"javascript:x\">",
            "<a href=\"https://e.com/?a=1&amp;b=2\" target=\"_blank\">",
            "<p>no uri</p><a href=x>",
            "<img src=\"\ud83d\ude00.png\" alt=\"\u00e9\">");

    /**
     * {"html", "ops", "uri_attributes_add"?} for the script fn: a tag with URI attributes, then get and set round
     * trips of hostile and odd URLs on URI names (data-url too when the filter adds it), copies from a hostile img,
     * and the updated HTML.
     */
    static Gen<JsonNode> uriScripts() {
        Gen<String> uriName = uriName();
        Gen<String> uriValue = uriValue();
        return r -> {
            ObjectNode in = NODES.objectNode();
            in.put("html", pick(r, URI_DOCS) + (chance(r, 0.3) ? "<img src=i>" : ""));
            boolean filtered = chance(r, 0.15);
            if (filtered) {
                in.set("uri_attributes_add", NODES.arrayNode().add("data-url"));
            }
            ArrayNode ops = in.putArray("ops");
            ops.add(chance(r, 0.6) ? op("next_tag") : op("next_tag", pick(r, List.of("img", "a", "A", "IMG", "link"))));
            int n = 2 + r.nextInt(7);
            for (int i = 0; i < n; i++) {
                String name = filtered && chance(r, 0.3) ? pick(r, List.of("data-url", "DATA-URL")) : uriName.next(r);
                int roll = r.nextInt(10);
                if (roll < 3) {
                    ops.add(op("get", name));
                } else if (roll < 8) {
                    String value = chance(r, 0.5) ? pick(r, HOSTILE_URLS) : uriValue.next(r);
                    ops.add(op("set", NODES.textNode(name), NODES.textNode(value)));
                    ops.add(op("get", name));
                } else if (roll < 9) {
                    ops.add(op("copy", copySource(r)));
                } else {
                    ops.add(op("next_tag"));
                }
            }
            ops.add(op("html"));
            return in;
        };
    }

    // ---- the balanced-tag methods

    private static final List<String> BALANCED_NAMES =
            List.of("template", "TEMPLATE", "div", "DIV", "p", "span", "svg", "math", "g", "noscript", "my-el");

    private static final List<String> BALANCED_ATTRIBUTES = List.of(
            "",
            "",
            " data-wp-text=\"state.a\"",
            " DATA-WP-X",
            " data-wpx",
            " data-wp-",
            " class=\"a\"",
            " id=1",
            " data-wp-each=\"context.l\"");

    /** Leaves of the balanced markup: void, raw-text and special elements, stray and self-closing tags, text. */
    private static final List<String> BALANCED_LEAVES = List.of(
            "text",
            "a&amp;b",
            " ",
            "\u00e9",
            "<br>",
            "</br>",
            "<br/>",
            "<img src=\"a.png\">",
            "<textarea>t</textarea>",
            "<script>\"</template>\"</script>",
            "<style>a</style>",
            "<title>x</title>",
            "<!-- c -->",
            "<!--</div>-->",
            "<?xml x?>",
            "<?TEMPLATE x?>",
            "<svg/>",
            "<template/>",
            "<div/>",
            "<g data-wp-x/>",
            "</div>",
            "</p>",
            "</template>",
            "</svg>",
            "<p>",
            "<p data-wp-d>",
            "</p data-wp-d>",
            "</g data-wp-x>");

    /** An element with 0 to 3 children up to {@code depth} levels, its closer sometimes missing or of another case. */
    private static void balancedElement(RandomGenerator r, StringBuilder sb, int depth) {
        if (depth == 0 || chance(r, 0.3)) {
            sb.append(pick(r, BALANCED_LEAVES));
            return;
        }
        String name = pick(r, BALANCED_NAMES);
        sb.append('<').append(name).append(pick(r, BALANCED_ATTRIBUTES)).append('>');
        int children = r.nextInt(4);
        for (int i = 0; i < children; i++) {
            balancedElement(r, sb, depth - 1);
        }
        if (chance(r, 0.88)) {
            sb.append("</").append(chance(r, 0.1) ? Ascii.upper(name) : name).append('>');
        }
    }

    /**
     * Markup for the balanced-tag methods: nested templates, SVG and MATH with self-closing inner tags and
     * directives, same-name nesting, optional end tags, void and raw-text elements, {@code </br>} and processing
     * instructions; sometimes a fragment of {@link #markup()}.
     */
    static Gen<String> balancedMarkup() {
        Gen<String> markup = markup();
        return r -> {
            StringBuilder sb = new StringBuilder();
            int n = 1 + r.nextInt(5);
            for (int i = 0; i < n; i++) {
                if (chance(r, 0.15)) {
                    sb.append(markup.next(r));
                } else {
                    balancedElement(r, sb, 1 + r.nextInt(4));
                }
            }
            return sb.toString();
        };
    }

    private static final List<String> SET_CONTENTS = List.of(
            "",
            "N",
            "0",
            "<b>&amp;\"'",
            "&lt; &#039; &nbsp; & &x",
            "\u00e9\ud83d\ude00",
            "<p data-wp-text=\"state.a\">x</p>",
            "a\u0000b\r\n",
            "</template>",
            "<template>t</template>");

    private static final List<String> APPENDED = List.of(
            "", "0", "00", " ", "<i>a</i>", "<template>t</template>", "<b id=1>q</b>", "</div>", "<svg/>", "x<");

    private static final List<String> BALANCED_SET_NAMES = List.of("id", "title", "class", "data-x", "data-wp-y");

    /** A move for the balanced scripts: any tag, tags visiting closers, a name, or the next token. */
    private static ArrayNode balancedMove(RandomGenerator r) {
        int roll = r.nextInt(5);
        return switch (roll) {
            case 0 -> op("next_token");
            case 1 -> op("next_tag");
            case 2 -> op("next_tag", NODES.objectNode().put("tag_closers", "visit"));
            case 3 -> op("next_tag", pick(r, BALANCED_NAMES));
            default -> {
                ObjectNode query = NODES.objectNode().put("tag_name", pick(r, BALANCED_NAMES));
                yield op("next_tag", query.put("tag_closers", "visit"));
            }
        };
    }

    /**
     * An op script of up to {@code n} ops over {@code html}, mixing the balanced-tag methods with moves, edits,
     * bookmarks, seeks, spans and flushes. The first op is a move, so no method runs before the first token (where
     * WordPress stops with a TypeError, D2). At most eight bookmark names are used, so WordPress's methods always find
     * the two bookmarks they take (D8). A bookmark set before a content replacement is not read or sought afterwards:
     * WordPress can move one that ends where the replaced content ends to a negative offset, which QuarkWord releases.
     * A document holding a PHP integer-key attribute name gets no {@code names_or_null} op (D5).
     */
    static ArrayNode balancedOps(RandomGenerator r, String html, int n) {
        // D5: no names op on a document holding an integer-key attribute name
        boolean integerNames = new DocInfo(html).integerNames;
        ArrayNode ops = NODES.arrayNode();
        Stay stay = new Stay();
        List<String> bookmarks = new ArrayList<>();
        int afterEnd = 0;
        for (int i = 0; i < n; i++) {
            if (i == 0) {
                ops.add(balancedMove(r));
                continue;
            }
            if (ended(html, ops)) {
                if (!bookmarks.isEmpty() && chance(r, 0.6)) {
                    stay.reset();
                    ops.add(op("seek", pick(r, bookmarks)));
                    continue;
                }
                if (++afterEnd > 2) {
                    break;
                }
            }
            int roll = r.nextInt(100);
            if (roll < 24) {
                stay.reset();
                ops.add(balancedMove(r));
            } else if (roll < 30) {
                ops.add(op("visits_closer"));
            } else if (roll < 37) {
                stay.reset();
                ops.add(op("next_balanced_closer"));
            } else if (roll < 42) {
                stay.reset();
                if (chance(r, 0.5)) {
                    ops.add(op("next_tag", pick(r, List.of("svg", "math", "template", "div"))));
                }
                ops.add(op("skip_to_closer"));
                if (chance(r, 0.5)) {
                    ops.add(op("notices"));
                }
            } else if (roll < 48) {
                stay.reset();
                if (chance(r, 0.6)) {
                    ops.add(op("next_tag", "template"));
                }
                ops.add(op("template_content"));
            } else if (roll < 56) {
                stay.reset();
                ops.add(op("set_balanced_content", pick(r, SET_CONTENTS)));
                // a bookmark set before may now lie at a negative offset in WordPress
                bookmarks.clear();
            } else if (roll < 62) {
                if (chance(r, 0.6)) {
                    stay.reset();
                    ObjectNode templates =
                            NODES.objectNode().put("tag_name", "template").put("tag_closers", "visit");
                    ops.add(op("next_tag", templates));
                    if (chance(r, 0.5)) {
                        ops.add(op("next_tag", templates));
                    }
                }
                ops.add(op("append_after_template", pick(r, APPENDED)));
            } else if (roll < 65) {
                ops.add(
                        integerNames
                                ? op("get_tag")
                                : op("names_or_null", pick(r, List.of("data-wp-", "", "DATA-WP-", "class"))));
            } else if (roll < 67) {
                ops.add(op("notices"));
            } else if (roll < 73) {
                String name = pick(r, BALANCED_SET_NAMES);
                if (chance(r, 0.2)) {
                    ops.add(removal(stay, name, false));
                } else if (name.equals("class") && chance(r, 0.5)) {
                    if (stay.classRemoved) {
                        ops.add(op("has_class", "c"));
                    } else {
                        ops.add(op("add_class", "c" + r.nextInt(3)));
                        stay.classOps = true;
                    }
                } else if (name.equals("class") && stay.classOps) {
                    ops.add(op("class_list"));
                } else {
                    ops.add(op("set", NODES.textNode(name), NODES.textNode(pick(r, List.of("v", "<&>", "")))));
                }
            } else if (roll < 80) {
                String name = pick(r, BOOKMARK_NAMES);
                if (!bookmarks.contains(name)) {
                    bookmarks.add(name);
                }
                ops.add(op("bookmark", name));
            } else if (roll < 85) {
                if (!bookmarks.isEmpty()) {
                    stay.reset();
                    ops.add(op("seek", pick(r, bookmarks)));
                }
            } else if (roll < 89) {
                if (!bookmarks.isEmpty()) {
                    ops.add(op("span", pick(r, bookmarks)));
                }
            } else if (roll < 92) {
                stay.reset();
                ops.add(op("html"));
            } else {
                ops.add(op(pick(r, List.of("get_tag", "is_tag_closer", "token_type", "has_self_closing_flag"))));
            }
        }
        return ops;
    }

    /** {"html", "ops"} for the balanced-tag family: balanced markup, sometimes repeated, and 1 to 25 ops. */
    static Gen<JsonNode> balancedScripts() {
        Gen<String> markup = balancedMarkup();
        return r -> {
            String html = markup.next(r);
            if (chance(r, 0.25)) {
                html = html.repeat(2 + r.nextInt(4));
            }
            ObjectNode in = NODES.objectNode();
            in.put("html", html);
            in.set("ops", balancedOps(r, html, 1 + r.nextInt(25)));
            return in;
        };
    }

    /** Lists of 1 to 8 names for is_void: the void elements in several cases, look-alikes and non-void names. */
    static Gen<JsonNode> voidNames() {
        return r -> {
            ArrayNode names = NODES.arrayNode();
            int n = 1 + r.nextInt(8);
            for (int i = 0; i < n; i++) {
                names.add(pick(r, VOID_NAMES));
            }
            return names;
        };
    }
}
