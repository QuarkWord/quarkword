package org.quarkword.lib.wphtml;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;

import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

/**
 * Every expected string is WordPress 7.1.3's output for the same saved markup, a block's rich-text attribute bound to
 * a source returning the value ("New" unless stated), rendered by {@code do_blocks}. The element the block's renderer
 * adds a class to already carries that class in the input, so the output is the replacement alone. Where the
 * recorded input lacked it, the paragraph renderer's {@code class="wp-block-paragraph"} on the first {@code p} is
 * left out of the expected string, and this is said next to the case.
 */
class RichTextReplacementTest {

    private static final List<String> P = List.of("p");
    private static final List<String> HEADING = List.of("h1", "h2", "h3", "h4", "h5", "h6");
    private static final List<String> LI = List.of("li");
    private static final List<String> BUTTON = List.of("a", "button");
    private static final List<String> CAPTION = List.of("figcaption");
    private static final int[] NONE = {};

    private static final String QP = "<p class=\"wp-block-paragraph\">";
    private static final String HC = "<h2 class=\"wp-block-heading\">";
    private static final String FIGURE = "<figure class=\"wp-block-image size-full\"><img"
            + " src=\"http://example.org/old.png\" alt=\"Old alt\" class=\"wp-image-7\" title=\"Old title\"/>";
    private static final String CAP = "<figcaption class=\"wp-element-caption\">";
    private static final String BTN = "<div class=\"wp-block-button\"><button class=\"wp-block-button__link\">";
    private static final String LINK = "<div class=\"wp-block-button\"><a class=\"wp-block-button__link\">";

    private static void check(String html, List<String> names, String expected) {
        check(html, names, "New", NONE, expected);
    }

    private static void check(String html, List<String> names, String value, int[] starts, String expected) {
        assertThat(RichTextReplacement.replace(html, names, value, starts))
                .as("%s with %s", html, names)
                .isEqualTo(expected);
    }

    private static void unchanged(String html, List<String> names) {
        assertThat(RichTextReplacement.replace(html, names, "New", NONE))
                .as("%s with %s", html, names)
                .isSameAs(html);
    }

    /** Rows: the selector, the saved HTML, WordPress's output (null: unchanged) and, if any, the inner-block starts. */
    private static void each(String[][] cases) {
        for (String[] c : cases) {
            List<String> names = List.of(c[0].split(","));
            int[] starts = c.length > 3
                    ? Arrays.stream(c[3].split(",")).mapToInt(Integer::parseInt).toArray()
                    : NONE;
            if (c[2] == null) {
                assertThat(RichTextReplacement.replace(c[1], names, "New", starts))
                        .as("%s with %s", c[1], names)
                        .isSameAs(c[1]);
            } else {
                check(c[1], names, "New", starts, c[2]);
            }
        }
    }

    @Test
    void matchesAsWordPressFindsTheElement() {
        check(
                "<h3 class=\"wp-block-heading\">Old <strong>s</strong></h3>",
                HEADING,
                "<h3 class=\"wp-block-heading\">New</h3>");
        check("text" + HC + "x</h2>", HEADING, "text" + HC + "New</h2>");
        check("<H2 class=\"wp-block-heading\">Up</H2>", HEADING, "<H2 class=\"wp-block-heading\">New</H2>");
        // the names are tried in order: h1 before the earlier h3
        check(
                "<h3 class=\"wp-block-heading\">a</h3><h1>b</h1>",
                HEADING,
                "<h3 class=\"wp-block-heading\">a</h3><h1>New</h1>");
        check(
                "<div><h3 class=\"wp-block-heading\">x</h3><h1>y</h1></div>",
                HEADING,
                "<div><h3 class=\"wp-block-heading\">x</h3><h1>New</h1></div>");
        check(
                "<div><h2 class=\"wp-block-heading\">early</h2><section><h1>late</h1></section></div>",
                HEADING,
                "<div><h2 class=\"wp-block-heading\">early</h2><section><h1>New</h1></section></div>");
        check(
                "<div class=\"wp-block-button\"><button type=\"button\" class=\"wp-block-button__link"
                        + " wp-element-button\">Old</button></div>",
                BUTTON,
                "<div class=\"wp-block-button\"><button type=\"button\" class=\"wp-block-button__link"
                        + " wp-element-button\">New</button></div>");
        check(
                "<div class=\"wp-block-button\"><button>b</button><a>a</a></div>",
                BUTTON,
                "<div class=\"wp-block-button\"><button>b</button><a>New</a></div>");
        check(
                FIGURE + "<a href=\"#\">" + CAP + "In link</figcaption></a></figure>",
                CAPTION,
                "New cap",
                NONE,
                FIGURE + "<a href=\"#\">" + CAP + "New cap</figcaption></a></figure>");
        check("<div class=\"w\">" + QP + "x</p></div>", P, "<div class=\"w\">" + QP + "New</p></div>");
        check("<span>a</span>" + QP + "b</p><p>c</p>", P, "New2", NONE, "<span>a</span>" + QP + "New2</p><p>c</p>");
        check("<!-- c -->" + QP + "x</p>", P, "<!-- c -->" + QP + "New</p>");
        check("<textarea><p>x</p></textarea>" + QP + "y</p>", P, "<textarea><p>x</p></textarea>" + QP + "New</p>");
        check("</span>" + QP + "x</p>", P, "</span>" + QP + "New</p>");
        check(HC + "a<span>b</span></h2><p>after</p>", HEADING, HC + "New</h2><p>after</p>");
        // the walk ends where the element closes: what follows is never read
        check(QP + "a</p><plaintext>x", P, QP + "New</p><plaintext>x");
        unchanged("<div>a</div>", P);
        // an ignored start tag is no element: the next name is tried
        check("<div>a<html>b<span>s</span></div>", List.of("html", "span"), "<div>a<html>b<span>New</span></div>");
        // a void or raw-text element is found, but has no content to replace
        unchanged("<div>a<br>b<span>s</span></div>", List.of("br", "span"));
        unchanged("<div>a<img src=\"x\">b<span>s</span></div>", List.of("img", "span"));
        unchanged("<div>a<textarea>x</textarea>b<span>s</span></div>", List.of("textarea", "span"));
        unchanged(FIGURE + "</figure>", CAPTION);
    }

    @Test
    void replacesEverythingInside() {
        check(QP + "<!-- c --><span class=\"s\">a</span>b</p>", P, QP + "New</p>");
        for (String inner : List.of(
                "a<b>open</h2>",
                "a<p>p</p>b</h2>",
                "a<!-- c --><br>b</h2>",
                "a<button>b<button>c</button></button></h2>",
                "a<textarea></h2></textarea>b</h2>",
                "a<html lang=\"x\">b</h2>",
                "a<body class=\"x\"></p>b</h2>",
                "a<script>\"</h2>\"</script>b</h2>",
                "a<form><form>x</form></form>b</h2>",
                "a<b><h3>x</h3></b></h2>",
                "a<dd>x<dt>y</h2>",
                "a<form>x</form><form>y</h2>",
                "a<div><h3>x</h3></div>b</h2>",
                "a</p>b</h2>")) {
            check(HC + inner, HEADING, HC + "New</h2>");
        }
        check("<h2 class=\"wp-block-heading\"/>x</h2>", HEADING, "<h2 class=\"wp-block-heading\"/>New</h2>");
        check("<p class=\"wp-block-paragraph\"/>x</p>", P, "<p class=\"wp-block-paragraph\"/>New</p>");
        for (String li : List.of(
                "<li>a<ul><li>b</ul>c</li>",
                "<li>a<section><li>b</section></li>",
                "<li>a<ol><li>b</ol></li>",
                "<li>a<button><li>b</button></li>",
                "<li>a<ol></li>b</ol>c</li>",
                "<li>a<dd>b<dt>c</li>",
                "<li>a</ul>b</li>",
                // a formatting element closed implicitly is reopened only by text or a start tag that needs it
                "<li>a<div><b>x</div></li>",
                "<li>a<div><b>x</div><!-- c --></li>",
                "<li>a<div><b>x</div>\u0000</li>",
                "<li>a<div><b>x</div><textarea>y</textarea></li>",
                "<li>a<div><b>x</div><hr></li>",
                "<li>a<div><b>x</div></p></li>")) {
            check(li, LI, "<li>New</li>");
        }
        check("<li>a</LI>b", LI, "<li>New</LI>b");
        check(
                FIGURE + CAP + "c<figure>x</figure>d</figcaption></figure>",
                CAPTION,
                FIGURE + CAP + "New</figcaption></figure>");
        check(FIGURE + CAP + "c<p>x</figcaption></figure>", CAPTION, FIGURE + CAP + "New</figcaption></figure>");
        check(BTN + "a<p>x</button>y</div>", BUTTON, BTN + "New</button>y</div>");
        check(BTN + "a<div>x</button>y</div></div>", BUTTON, BTN + "New</button>y</div></div>");
        check(LINK + "a<span>x</a>y</span></div>", BUTTON, LINK + "New</a>y</span></div>");
        check(LINK + "a<b>x</b>y</a></div>", BUTTON, LINK + "New</a></div>");
        check(LINK + "a</p>y</a></div>", BUTTON, LINK + "New</a></div>");
        check(LINK + "a<div>x</div>y</a></div>", BUTTON, LINK + "New</a></div>");

        for (String inner : List.of(
                "<a href=\"#\">x<a href=\"#\">y</a></p>",
                "<a href=\"#\">x<a href=\"#\">y</a>z</p>",
                "<a href=\"#\">x<object><a href=\"#\">y</a></object>z</a></p>",
                "a<b>bold</p>",
                "a<button>b</p>c</button>d</p>",
                "a<ruby>x<rt>y</rt><rp>(</rp></ruby>b</p>",
                "a<!-->b<!DOCTYPE html><?php x ?><![CDATA[y]]></ x></>c</p>",
                "a<x\u0000>b</x\u0000>c</p>")) {
            check(QP + inner, P, QP + "New</p>");
        }
        check(QP + "a<b>x</p>y</b>", P, QP + "New</p>y</b>");
        // recorded without the class: the paragraph renderer's class on the first p is left out
        for (String rest : List.of(
                "a<iframe></p></iframe>b</p>",
                "a</br>b</p>",
                "a<image src=\"x\">b</p>",
                "<b>x<b>y</b></b></p>",
                "<a href=\"#\">x</a><a href=\"#\">y</a></p>",
                "a<b><i>x</i></b>c</p>")) {
            check("<p>" + rest, P, "<p>New</p>");
        }
        check("<P class=\"u\">Up</P>", P, "<P class=\"u\">New</P>");
        check(QP + "a</p >b", P, QP + "New</p >b");
        check("<span>" + QP + "a</span>b</p>", P, "<span>" + QP + "New</p>");
        check("<x-y>" + QP + "a</x-y>b</p>", P, "<x-y>" + QP + "New</p>");

        // start tags that leave an open p alone
        for (String tag : List.of(
                "span",
                "label",
                "abbr",
                "my-el",
                "img src=\"x\"",
                "br",
                "input",
                "embed src=\"x\"",
                "wbr",
                "area",
                "keygen",
                "param",
                "source",
                "track",
                "link",
                "meta",
                "base",
                "bgsound",
                "basefont",
                "frame",
                "frameset",
                "head",
                "isindex",
                "menuitem",
                "noscript",
                "applet",
                "marquee",
                "object",
                "image",
                "rb",
                "rt",
                "html",
                "body")) {
            String name = tag.contains(" ") ? tag.substring(0, tag.indexOf(' ')) : tag;
            check(QP + "a<" + tag + ">x</" + name + ">b</p>", P, QP + "New</p>");
        }
        // elements read whole by the tokenizer: the end tag inside is text
        for (String name : List.of("style", "script", "title", "noembed", "noframes", "textarea")) {
            check(QP + "a<" + name + "></p></" + name + ">b</p>", P, QP + "New</p>");
        }
        // end tags that close nothing here
        for (String name : List.of(
                "body",
                "html",
                "div",
                "li",
                "dd",
                "dt",
                "h2",
                "form",
                "span",
                "sarcasm",
                "applet",
                "button",
                "ul",
                "table",
                "td",
                "template",
                "svg",
                "select",
                "option")) {
            check(QP + "a</" + name + ">b</p>", P, QP + "New</p>");
        }
    }

    @Test
    void keepsInnerBlocks() {
        check(
                "<li>Item<ul class=\"wp-block-list\"><li>Child</li></ul></li>",
                LI,
                "Bound <b>parent</b>",
                new int[] {8},
                "<li>Bound <b>parent</b><ul class=\"wp-block-list\"><li>Child</li></ul></li>");
        check(
                "<li><ul class=\"wp-block-list\"><li>C</li></ul></li>",
                LI,
                "P",
                new int[] {4},
                "<li>P<ul class=\"wp-block-list\"><li>C</li></ul></li>");
        // closed implicitly: the inner block's start plays no part
        check(
                "<li>Item<ul class=\"wp-block-list\"><li>Child</li></ul>",
                LI,
                "P",
                new int[] {8},
                "<li>P<li>Item<ul class=\"wp-block-list\"><li>Child</li></ul>");
    }

    @Test
    void brokenMarkupGivesWordPressOutput() {
        // closed implicitly: the value, then the element again from its opening tag
        check(QP + "Unclosed", P, QP + "New" + QP + "Unclosed");
        for (String name : List.of(
                "address",
                "article",
                "aside",
                "blockquote",
                "center",
                "details",
                "dialog",
                "dir",
                "div",
                "dl",
                "fieldset",
                "figcaption",
                "figure",
                "footer",
                "header",
                "hgroup",
                "main",
                "menu",
                "nav",
                "ol",
                "search",
                "section",
                "summary",
                "ul",
                "h1",
                "h6",
                "listing",
                "pre")) {
            String rest = "a<" + name + ">x</" + name + ">b</p>";
            check(QP + rest, P, QP + "New" + QP + rest);
        }
        check(QP + "a<p>b</p>", P, QP + "New" + QP + "a<p>b</p>");
        check("<div>" + QP + "a</div>", P, "<div>" + QP + "New" + QP + "a</div>");
        check(QP + "<a href=\"#\">x<div>y</div></a></p>", P, QP + "New" + QP + "<a href=\"#\">x<div>y</div></a></p>");
        // recorded without the class: the paragraph renderer's class on the first p is left out
        for (String rest : List.of(
                "<p>a<hr>b</p>",
                "<p>a<noscript><p>x</p></noscript>b</p>",
                "<p>a<xmp></p></xmp>b</p>",
                "<p>a<form>x</form>b</p>",
                "<p>a<span><div>x</div></span>b</p>")) {
            check(rest, P, "<p>New" + rest);
        }
        for (String wrapped : List.of(
                "<ruby>|a<rt>y</rt></ruby>",
                "<ruby>|a<rtc>y</rtc></ruby>",
                "<ruby>|a<rt>y</rt>b</p></ruby>",
                "<li>|a</li>b",
                "<dd>|a</dd>b",
                "<button>|a</button>b</p>",
                "<applet>|a</applet>b</p>",
                "<form>|a</form>b</p>",
                "<form><form>|a</form>b</p>",
                "|a<textarea>x",
                "|a<script>x",
                "|a</p",
                "|a<")) {
            String html = wrapped.replace("|", QP);
            check(html, P, html.replace(QP, QP + "New" + QP));
        }
        for (String rest : List.of(
                "Unclosed",
                "a<h3>b</h3>c",
                "a</h3>b</h2>",
                "a<h3>b</h3></h2>",
                "a<p>x<h3>y</h3></h2>",
                "a<span>x</h3>y</h2>",
                "a<!-- never closed b</h2>",
                "a<span title=\"never closed>b</h2>")) {
            check(HC + rest, HEADING, HC + "New" + HC + rest);
        }
        check("<div>" + HC + "a</div>", HEADING, "<div>" + HC + "New" + HC + "a</div>");
        for (String rest : List.of(
                "a<li>b</li>",
                "a<div><li>b</div></li>",
                "a<p>x<li>b</li>",
                "a<address><li>b</address></li>",
                "a<span><li>b</span></li>")) {
            check("<li>" + rest, LI, "<li>New<li>" + rest);
        }
        check(
                LINK + "Old<a>y</a></a></div>",
                BUTTON,
                LINK + "New" + "<a class=\"wp-block-button__link\">Old<a>y</a></a></div>");
        check(
                BTN + "a<button>b</button></button></div>",
                BUTTON,
                BTN + "New<button class=\"wp-block-button__link\">a<button>b</button></button></div>");
        check(FIGURE + CAP + "c</figure>", CAPTION, FIGURE + CAP + "New" + CAP + "c</figure>");

        // nothing to replace, or a walk WordPress stops: the HTML as saved
        unchanged("Saved text", P);
        unchanged(HC + "a<plaintext>b</h2>", HEADING);
        unchanged("<plaintext>" + QP + "a</p>", P);
        // stopped while h1 is searched, although the h2 is complete
        unchanged(HC + "a</h2><plaintext>x", HEADING);
        unchanged(BTN + "b</button><plaintext>x</div>", BUTTON);
        unchanged("<form><h2 class=\"wp-block-heading\">a</form>b</h2>", HEADING);
        // a stray end tag of a formatting element
        unchanged(QP + "a</b>b</p>", P);
        unchanged(QP + "a</a>b</p>", P);
        // a special element open inside the link when it closes
        unchanged(LINK + "a<p>x</a>y</div>", BUTTON);
        // the end tag closes the p on its way, but the step stops before it completes
        unchanged("<form><div>" + QP + "a</form>b</p>", P);
        // a formatting element would have to be reopened
        for (String li : List.of(
                "<li>a<div><b>x</div>y</li>",
                "<li>a<div><b>x</div> </li>",
                "<li>a<div><b>x</div><span></span></li>",
                "<li>a<div><b>x</div><xmp>y</xmp></li>",
                "<li>a<div><b>x</div></br></li>")) {
            unchanged(li, LI);
        }
    }

    /**
     * A {@code </p>} with no open p creates a p with no opening tag. Recorded with probe block types whose rich-text
     * attribute has the selector shown, and no renderer, so the output is the replacement alone. As the HTML's first
     * element it also ends the search when the first name finds nothing.
     */
    @Test
    void strayEndTagOfPIsAnElement() {
        check("</p><p>a</p>", List.of("p"), "New", NONE, "New</p><p>a</p>");
        check("a</p>b<p>c</p>", List.of("p"), "New", NONE, "New</p>b<p>c</p>");
        check("<div></p>x</div><p>y</p>", List.of("p"), "New", NONE, "New</p>x</div><p>y</p>");
        check("<p>a<button></p>b</button>c</p>", List.of("p"), "New", NONE, "<p>New</p>");
        check("</p>", List.of("p"), "New", NONE, "New</p>");
        check("</p><div>a</div>", List.of("p", "div"), "New", NONE, "New</p><div>a</div>");
        check("</p><div>a</div>", List.of("div", "p"), "New", NONE, "</p><div>New</div>");
        check("<div></p><p>a</p></div>", List.of("p"), "New", NONE, "New</p><p>a</p></div>");
        check("<span></p></span><p>a</p>", List.of("p"), "New", NONE, "New</p></span><p>a</p>");
        check("<p\"x\">a</p><p>b</p>", List.of("p"), "New", NONE, "New</p><p>b</p>");
        check("<p=x>a</p><p>b</p>", List.of("p"), "New", NONE, "New</p><p>b</p>");
        check("< p>a</p><p>b</p>", List.of("p"), "New", NONE, "New</p><p>b</p>");
        check("<b>x</p><p>a</p>", List.of("p"), "New", NONE, "New</p><p>a</p>");
        check("ab<div>cd</p>ef</div>", List.of("p"), "New", NONE, "New</p>ef</div>");
        check("xyz</p>", List.of("p"), "New", NONE, "New</p>");
        check("<b>x</b></p>tail", List.of("p"), "New", NONE, "New</p>tail");
        check("<button></p></button><p>a</p>", List.of("p"), "New", NONE, "New</p></button><p>a</p>");
        check("<li></p><p>a</p>", List.of("p"), "New", NONE, "New</p><p>a</p>");
        check("<span>x</span><div>y</p>z</div>", List.of("p"), "New", NONE, "New</p>z</div>");
        check("</P><p>a</p>", List.of("p"), "New", NONE, "New</P><p>a</p>");
        check("</p ><p>a</p>", List.of("p"), "New", NONE, "New</p ><p>a</p>");
        check("<h2>x</h2></p>", List.of("h1", "p"), "New", NONE, "New</p>");
        check("<div><i>L</i></p>x</div>", List.of("p"), "New", new int[] {5}, "New<i>L</i></p>x</div>");
        check("<div></p>x</div>", List.of("p"), "New", new int[] {5}, "New</p>x</div>");
        check("\u00e9</p>x", List.of("p"), "New", NONE, "New</p>x");
        check("<b>x</p>y", List.of("p"), "New", NONE, "New</p>y");
        check("<p>a</p></p>", List.of("p"), "New", NONE, "<p>New</p></p>");
        check("</p><span>a</span>", List.of("span", "p"), "New", NONE, "</p><span>New</span>");
        check("<object></p></object><p>a</p>", List.of("p"), "New", NONE, "New</p></object><p>a</p>");
        check("<a>x<p>y</a>z</p>", List.of("p"), "New", NONE, "<a>x<p>y</a>z</p>");
        check("<form><div></p></form>x", List.of("p"), "New", NONE, "New</p></form>x");
        check("</p><h1>x</h1>", List.of("h2", "p"), "New", NONE, "</p><h1>x</h1>");
        // an ignored start tag before it is no element: the stray p is still the first
        check("<html></p><h2>a</h2>", List.of("h1", "h2"), "New", NONE, "<html></p><h2>a</h2>");
        check("<body></p><h2>a</h2>", List.of("h1", "h2"), "New", NONE, "<body></p><h2>a</h2>");
        check("</p><h1>x</h1>", List.of("h1", "p"), "New", NONE, "</p><h1>New</h1>");
        check("</p><h1>x</h1>", List.of("p"), "New", NONE, "New</p><h1>x</h1>");
        check("</p><h2>x</h2>", List.of("h1", "p"), "New", NONE, "</p><h2>x</h2>");
        check("</br><h2>x</h2>", List.of("h1", "h2", "h3", "h4", "h5", "h6"), "New", NONE, "</br><h2>New</h2>");
        check("</br><h2>x</h2>", List.of("h2"), "New", NONE, "</br><h2>New</h2>");
        check("</br><p>x</p>", List.of("p"), "New", NONE, "</br><p>New</p>");
        check("</br><p>x</p>", List.of("h1", "p"), "New", NONE, "</br><p>New</p>");
        check("x</br><p>a</p>", List.of("h1", "p"), "New", NONE, "x</br><p>New</p>");
        check("<br><p>a</p>", List.of("h1", "p"), "New", NONE, "<br><p>New</p>");
        check("<span></br></span><p>a</p>", List.of("h1", "p"), "New", NONE, "<span></br></span><p>New</p>");
        check("</P ><h2>a</h2>", List.of("h1", "h2"), "New", NONE, "</P ><h2>a</h2>");
        check("</p><span>a</span><p>b</p>", List.of("span", "p"), "New", NONE, "</p><span>New</span><p>b</p>");
        check("<!-- c --></br><span>a</span>", List.of("h1", "span"), "New", NONE, "<!-- c --></br><span>New</span>");
        check("<div></p><i>L</i>x</div>", List.of("p"), "New", new int[] {9}, "New</p><i>L</i>x</div>");
        check("<div></p>x</div>", List.of("p"), "New", new int[] {5}, "New</p>x</div>");
        check("<div><p>a</p></p>x</div>", List.of("p"), "New", NONE, "<div><p>New</p></p>x</div>");
        check("<b>x<button></p></button>", List.of("p"), "New", NONE, "New</p></button>");
    }

    /** Scopes, implied end tags and reopening, recorded with the same probe block types. */
    @Test
    void scopesAndImpliedEndTagsAsWordPressReadsThem() {
        check("<button><p>a</button>b</p>", List.of("p"), "New", NONE, "<button><p>New<p>a</button>b</p>");
        check("<p>a<button>b<p>c</p></button></p>", List.of("p"), "New", NONE, "<p>New</p>");
        check("<p>a<button>b</p>c</button>d</p>", List.of("p"), "New", NONE, "<p>New</p>");
        check(
                "<button>a<p>b<button>c</button></p></button>",
                List.of("button"),
                "New",
                NONE,
                "<button>New<button>a<p>b<button>c</button></p></button>");
        check(
                "<button><p>a<button>b</p></button>",
                List.of("p"),
                "New",
                NONE,
                "<button><p>New<p>a<button>b</p></button>");
        check(
                "<div><button>a<div>b</div></button>c</div>",
                List.of("button"),
                "New",
                NONE,
                "<div><button>New</button>c</div>");
        check("<p>a<button><div></p></div></button>b</p>", List.of("p"), "New", NONE, "<p>New</p>");
        check("<dd><li>a</li>b</dd>", List.of("dd"), "New", NONE, "<dd>New</dd>");
        check("<ruby><rtc>a<rb>b</ruby>", List.of("rtc"), "New", NONE, "<ruby><rtc>New<rtc>a<rb>b</ruby>");
        check("<form>a<form>b</form>c</form>", List.of("form"), "New", NONE, "<form>New</form>c</form>");
        check("<li><p><b>x</p><br></li>", List.of("li"), "New", NONE, "<li><p><b>x</p><br></li>");
        check("<li><div><form></div></form>a</li>", List.of("li"), "New", NONE, "<li>New</li>");
        check("<li><p>a</p>b</li>", List.of("li"), "New", NONE, "<li>New</li>");
        check(
                "<li><p><b>x</p><button></button></li>",
                List.of("li"),
                "New",
                NONE,
                "<li><p><b>x</p><button></button></li>");
        check("<h2>a<object></h2>b</object></h2>", List.of("h2"), "New", NONE, "<h2>New</h2>");
        check("<dl><dd>a<ul></dd>b</ul></dd></dl>", List.of("dd"), "New", NONE, "<dl><dd>New</dd>b</ul></dd></dl>");
    }

    /**
     * Tables and their parts, recorded with probe block types whose rich-text attribute has the selector shown and no
     * renderer, like every table of cases below. In each, a row is the selector, the saved HTML, and WordPress's
     * output, or null where WordPress keeps the HTML. Text other than whitespace, or a tag a table cannot hold, would be
     * moved out of the table: WordPress stops there. A table part implies the {@code tbody}, {@code tr} or
     * {@code colgroup} around it; found as the element, it is replaced from the start of the HTML.
     */
    @Test
    void tablesAsWordPressReadsThem() {
        each(TABLES);
    }

    /** {@code select}, {@code option} and {@code optgroup} as the standard parses them since customizable selects. */
    @Test
    void selectAsWordPressReadsIt() {
        each(SELECTS);
    }

    @Test
    void templateAsWordPressReadsIt() {
        each(TEMPLATES);
    }

    /**
     * SVG and MathML: breakout tags, integration points, and the tokenizer, which reads raw text and CDATA sections
     * by the namespace of the current node.
     */
    @Test
    void foreignContentAsWordPressReadsIt() {
        each(FOREIGN);
    }

    /**
     * {@code nobr}, the adoption agency for a formatting element no longer open or out of scope, and an {@code a} taken
     * out of the middle of the stack. WordPress keeps the HTML when the element sought is that {@code a}. Below the
     * element sought, the removal makes WordPress end the walk at the pop of the element one level above it: replaced
     * when that element has the same name, kept otherwise.
     */
    @Test
    void formattingAsWordPressAdoptsIt() {
        each(FORMATTING);
    }

    /**
     * A token the tree builder ignores is passed over: a target it closed is noticed at the next token WordPress
     * stops on (a comment, a visible tag, text, or the whitespace that starts a text in a table), and a step that
     * stops before then keeps the HTML.
     */
    @Test
    void ignoredTokensArePassedOver() {
        each(PASSED_OVER);
    }

    /**
     * Generated markup (random tags of every kind above, text, comments and inner blocks) whose recorded output
     * decides a rule the cases above leave open.
     */
    @Test
    void generatedMarkupGivesWordPressOutput() {
        each(GENERATED);
    }

    /** WordPress's list item scope is also bounded by {@code button}: {@code </li>} does not close past one. */
    @Test
    void listItemScopeStopsAtButton() {
        each(LIST_ITEM_SCOPE);
    }

    @Test
    void walkStaysLinear() {
        String spans = "<span></span>".repeat(100_000) + HC + "x</h2>";
        String out = HostileInputTest.bounded(
                "100,000 span pairs", spans.length(), () -> RichTextReplacement.replace(spans, HEADING, "New", NONE));
        assertThat(out).hasSize(1_300_037).endsWith(HC + "New</h2>");
        assertThat(md5(out)).isEqualTo("ca4059d8c3bf7cf28a9a8e67417880ba");

        String text = HC + "abcdefgh".repeat(131_072) + "</h2>";
        assertThat(HostileInputTest.bounded(
                        "1 MB of text", text.length(), () -> RichTextReplacement.replace(text, HEADING, "New", NONE)))
                .isEqualTo(HC + "New</h2>");

        // recorded at 3,000 (the output's length and md5 below); the output has the same form at any count
        assertThat(md5(RichTextReplacement.replace("<p>x".repeat(3_000) + HC + "y</h2>", HEADING, "New", NONE)))
                .isEqualTo("98e910d098473692beb368899419fc26");
        assertThat(md5(RichTextReplacement.replace(
                        "<div>".repeat(3_000) + QP + "a</p>" + "</div>".repeat(3_000), P, "New", NONE)))
                .isEqualTo("55970dcad62e9e612583d026172eef36");
        int n = 200_000;
        String siblings = "<p>x".repeat(n) + HC + "y</h2>";
        assertThat(HostileInputTest.bounded(
                        "implied-closing siblings",
                        siblings.length(),
                        () -> RichTextReplacement.replace(siblings, HEADING, "New", NONE)))
                .isEqualTo("<p>x".repeat(n) + HC + "New</h2>");
        String deep = "<div>".repeat(n) + QP + "a</p>" + "</div>".repeat(n);
        assertThat(HostileInputTest.bounded(
                        "nested divs", deep.length(), () -> RichTextReplacement.replace(deep, P, "New", NONE)))
                .isEqualTo("<div>".repeat(n) + QP + "New</p>" + "</div>".repeat(n));

        // each of these makes a walk that scans the stack or the formatting list quadratic; recorded at 3,000 each
        int m = 100_000;
        String opened = "<span>".repeat(m);
        for (String closers : List.of("</q>", "</p>", "</div>")) {
            String html = HC + opened + closers.repeat(m) + "</h2>";
            assertThat(HostileInputTest.bounded(
                            "open spans, then " + closers,
                            html.length(),
                            () -> RichTextReplacement.replace(html, HEADING, "New", NONE)))
                    .isEqualTo(HC + "New</h2>");
        }
        String items = "<li>a<ol>" + opened + "<li>x</li>".repeat(m) + "</ol></li>";
        assertThat(HostileInputTest.bounded(
                        "open spans, then items",
                        items.length(),
                        () -> RichTextReplacement.replace(items, LI, "New", NONE)))
                .isEqualTo("<li>New</li>");
        String bolds = IntStream.rangeClosed(1, m)
                .mapToObj(i -> "<b id=\"" + i + "\">")
                .collect(Collectors.joining());
        String links = HC + bolds + "<a>x</a>".repeat(m) + "</h2>";
        assertThat(HostileInputTest.bounded(
                        "open formatting, then links",
                        links.length(),
                        () -> RichTextReplacement.replace(links, HEADING, "New", NONE)))
                .isEqualTo(HC + "New</h2>");
    }

    /**
     * The planned paragraph and heading shapes with a table, {@code select}, {@code template}, {@code svg},
     * {@code math} or {@code nobr} inside or after the element, recorded with probe block types (no renderer, so the
     * paragraph's class is not added).
     */
    @Test
    void plannedShapesGiveWordPressOutput() {
        each(PLANNED);
    }

    /**
     * Nested bound list-items, 500 levels of 2,000 characters, replaced as the pipeline does: innermost level first,
     * each call on its level's content with its inner list's start. Then the shapes of tables, selects, templates and
     * SVG and MathML content that a stack scan would make quadratic, at 100,000; WordPress's output was recorded at
     * 2,000 (500 for the SVG end tags, which WordPress takes over 90 seconds for at 2,000) and has the same form at any
     * count.
     */
    @Test
    void hugeMarkupStaysLinear() {
        int levels = 500;
        String text = "x".repeat(2000);
        long size = levels * (4L + 2000 + 5) + (levels - 1) * ("<ul class=\"wp-block-list\">".length() + 5L);
        String nested = HostileInputTest.bounded("500 nested list items", size, () -> {
            String inner = "";
            for (int i = levels; i >= 1; i--) {
                String list = inner.isEmpty() ? "" : "<ul class=\"wp-block-list\">" + inner + "</ul>";
                String item = "<li>" + text + list + "</li>";
                inner = RichTextReplacement.replace(
                        item, LI, "L" + i, inner.isEmpty() ? NONE : new int[] {4 + text.length()});
            }
            return "<ul class=\"wp-block-list\">" + inner + "</ul>";
        });
        assertThat(nested).hasSize(21_892).startsWith("<ul class=\"wp-block-list\"><li>L1<ul");
        assertThat(md5(nested)).isEqualTo("c51f7761b3a350ce63395730bed8a2e5");

        int n = 100_000;
        String g = "<g>".repeat(n);
        linear(
                "svg end tags that close nothing",
                HC + "<svg>" + g + "</x>".repeat(n) + "</svg></h2>",
                HEADING,
                HC + "New</h2>");
        linear("a breakout from deep svg", HC + "<svg>" + g + "<p>a</p></h2>", HEADING, HC + "New</h2>");
        String titles = HC + "<svg><title>".repeat(n) + "</x>".repeat(n) + "</h2>";
        linear("end tags at integration points", titles, HEADING, HC + "New" + titles);
        String mi = HC + "<math>" + "<mi>".repeat(n) + "</x>".repeat(n) + "</h2>";
        linear("end tags in MathML text", mi, HEADING, HC + "New" + mi);
        linear(
                "nested tables",
                "<table><tr><td>".repeat(n) + "</table>".repeat(n) + "<p>a</p>",
                P,
                "<table><tr><td>".repeat(n) + "</table>".repeat(n) + "<p>New</p>");
        linear(
                "a paragraph in nested tables",
                "<table><tr><td>".repeat(n) + "<p>a</p>" + "</table>".repeat(n),
                P,
                "<table><tr><td>".repeat(n) + "<p>New</p>" + "</table>".repeat(n));
        linear(
                "nested templates",
                "<template>".repeat(n) + "</template>".repeat(n) + "<p>a</p>",
                P,
                "<template>".repeat(n) + "</template>".repeat(n) + "<p>New</p>");
        String modes = "<template><td><template><tr>".repeat(n / 2) + "<p>a</p>";
        assertThat(HostileInputTest.bounded(
                        "template modes", modes.length(), () -> RichTextReplacement.replace(modes, P, "New", NONE)))
                .isSameAs(modes);
        linear("options", HC + "<select>" + "<option>a".repeat(n) + "</select></h2>", HEADING, HC + "New</h2>");
        linear("selects", HC + "<select><span>".repeat(n) + "</h2>", HEADING, HC + "New</h2>");
        String links = "<p>" + "<a>x<svg><foreignObject>".repeat(n) + "</p>";
        linear("links out of scope", links, P, "<p>New" + links);
        linear(
                "a link out of scope above many elements",
                "<p><a>x<select>" + "<span>".repeat(n) + "<a>y</a></select></p>",
                P,
                "<p>New</p>");
        linear(
                "whitespace in a table",
                "<table>" + " ".repeat(10 * n) + "<tr><td><p>a</p></table>",
                P,
                "<table>" + " ".repeat(10 * n) + "<tr><td><p>New</p></table>");
        linear(
                "cells",
                "<table><tr>" + "<td>a".repeat(n) + "</table><p>b</p>",
                P,
                "<table><tr>" + "<td>a".repeat(n) + "</table><p>New</p>");
        linear(
                "captions",
                "<table>" + "<caption>a".repeat(n) + "</table><p>b</p>",
                P,
                "<table>" + "<caption>a".repeat(n) + "</table><p>New</p>");
        linear(
                "column groups",
                "<table>" + "<colgroup> <col>".repeat(n) + "</table><p>b</p>",
                P,
                "<table>" + "<colgroup> <col>".repeat(n) + "</table><p>New</p>");
        String passed = "<select><p>a<select>" + "</span>".repeat(n) + "x";
        linear("ignored end tags", passed, P, "<select><p>New" + passed.substring(8));
        String svgs = "<select><p>a" + "<svg>".repeat(n) + "<select>" + "</q>".repeat(n);
        linear("ignored end tags in svg", svgs, P, "<select><p>New" + svgs.substring(8));
        linear("nobr", HC + "<nobr>x".repeat(n) + "</h2>", HEADING, HC + "New</h2>");
    }

    private static void linear(String label, String html, List<String> names, String expected) {
        assertThat(HostileInputTest.bounded(
                        label, html.length(), () -> RichTextReplacement.replace(html, names, "New", NONE)))
                .as(label)
                .isEqualTo(expected);
    }

    @Test
    void nullArgumentsAreNamed() {
        assertThatNullPointerException()
                .isThrownBy(() -> RichTextReplacement.replace(null, P, "v", NONE))
                .withMessage("html");
        assertThatNullPointerException()
                .isThrownBy(() -> RichTextReplacement.replace("x", null, "v", NONE))
                .withMessage("tagNames");
        assertThatNullPointerException()
                .isThrownBy(() -> RichTextReplacement.replace("x", P, null, NONE))
                .withMessage("value");
        assertThatNullPointerException()
                .isThrownBy(() -> RichTextReplacement.replace("x", P, "v", null))
                .withMessage("innerBlockStarts");
    }

    private static String md5(String s) {
        try {
            byte[] digest = MessageDigest.getInstance("MD5").digest(s.getBytes(StandardCharsets.UTF_8));
            return String.format("%032x", new BigInteger(1, digest));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static final String[][] TABLES = {
        {"p", "<table><tr><td><p>t</p></td></tr></table>", "<table><tr><td><p>New</p></td></tr></table>"},
        {"p", "<table><tr><td><p>t</td></tr></table>", "<table><tr><td><p>New<p>t</td></tr></table>"},
        {"p", "<table><tr><td><p>t</table>x", "<table><tr><td><p>New<p>t</table>x"},
        {"p", "<table>x</table><p>a</p>", null},
        {"p", "<table> </table><p>a</p>", "<table> </table><p>New</p>"},
        {"p", "<table><div>a</div></table><p>b</p>", null},
        {"p", "<table></span><tr><td>a</td></tr></table><p>b</p>", null},
        {"p", "<table></div></table><p>b</p>", null},
        {"p", "<p>a<table><tr><td>b</td></tr></table>c</p>", "<p>New<p>a<table><tr><td>b</td></tr></table>c</p>"},
        {"p", "<table><caption><p>c</p></caption></table>", "<table><caption><p>New</p></caption></table>"},
        {"p", "<table><caption><p>c</table>", "<table><caption><p>New<p>c</table>"},
        {"p", "<table><caption><p>c<tr><td>x</td></tr></table>", "<table><caption><p>New<p>c<tr><td>x</td></tr></table>"
        },
        {
            "p",
            "<table><colgroup><col></colgroup><tr><td><p>a</p></td></tr></table>",
            "<table><colgroup><col></colgroup><tr><td><p>New</p></td></tr></table>"
        },
        {"p", "<table><col><tr><td><p>a</p></td></tr></table>", "<table><col><tr><td><p>New</p></td></tr></table>"},
        {"p", "<table><colgroup> x</colgroup></table><p>b</p>", null},
        {
            "p",
            "<table><tbody><tr><td><p>a</p></td></tr></tbody></table>",
            "<table><tbody><tr><td><p>New</p></td></tr></tbody></table>"
        },
        {
            "p",
            "<table><thead><tr><th><p>a</th></tr></thead><tbody><tr><td>b</td></tr></tbody></table>",
            "<table><thead><tr><th><p>New<p>a</th></tr></thead><tbody><tr><td>b</td></tr></tbody></table>"
        },
        {"p", "<table><tr><td><p>a<td>b</table>", "<table><tr><td><p>New<p>a<td>b</table>"},
        {"p", "<table><tr><td><p>a</tr><tr><td>b</table>", "<table><tr><td><p>New<p>a</tr><tr><td>b</table>"},
        {"p", "<table><tr><td><p>a</tbody></table>", "<table><tr><td><p>New<p>a</tbody></table>"},
        {
            "p",
            "<table><tr><td><p>a<table><tr><td>b</td></tr></table>c</td></tr></table>",
            "<table><tr><td><p>New<p>a<table><tr><td>b</td></tr></table>c</td></tr></table>"
        },
        {
            "p",
            "<table><tr><td>a</td></tr></table></table><p>z</p>",
            "<table><tr><td>a</td></tr></table></table><p>New</p>"
        },
        {"p", "<table><td><p>a</p></table>", "<table><td><p>New</p></table>"},
        {"p", "<table><th><p>a</table>", "<table><th><p>New<p>a</table>"},
        {
            "p",
            "<table><input type=hidden><tr><td><p>a</p></td></tr></table>",
            "<table><input type=hidden><tr><td><p>New</p></td></tr></table>"
        },
        {"p", "<table><input><tr><td><p>a</p></td></tr></table>", null},
        {"p", "<table><form><tr><td><p>a</p></td></tr></table>", "<table><form><tr><td><p>New</p></td></tr></table>"},
        {"form", "<table><form><tr><td>a</td></tr></table>", "<table><form>New<form><tr><td>a</td></tr></table>"},
        {
            "p",
            "<table><script>x</script><style>y</style><tr><td><p>a</p></table>",
            "<table><script>x</script><style>y</style><tr><td><p>New</p></table>"
        },
        {
            "p",
            "<table><template><p>t</p></template><tr><td><p>a</p></table>",
            "<table><template><p>New</p></template><tr><td><p>a</p></table>"
        },
        {"p", "<td><p>a</p></td>", "<td><p>New</p></td>"},
        {"p", "<caption>x</caption><p>a</p>", "<caption>x</caption><p>New</p>"},
        {"p", "<tr><td>x</td></tr><p>a</p>", "<tr><td>x</td></tr><p>New</p>"},
        {"tbody", "<table><tr><td>x</td></tr></table>", "New<table><tr><td>x</td></tr></table>"},
        {"tr", "<table><td>x</td></table>", "New<table><td>x</td></table>"},
        {"colgroup", "<table><col></table>", "New<table><col></table>"},
        {"tbody", "<table><tbody><tr><td>x</td></tr></tbody></table>", "<table><tbody>New</tbody></table>"},
        {"td", "<table><tr><td>x</td></tr></table>", "<table><tr><td>New</td></tr></table>"},
        {"td", "<table><tr><td>x<td>y</table>", "<table><tr><td>New<td>x<td>y</table>"},
        {"p", "<table><tr><td><b>x</b><p>a</p></td></tr></table>", "<table><tr><td><b>x</b><p>New</p></td></tr></table>"
        },
        {"p", "<b><table><tr><td><p>a</p></td></tr></table></b>", "<b><table><tr><td><p>New</p></td></tr></table></b>"},
        {"p", "<b>x<table><tr><td>y</td></tr></table>z<p>a</p>", "<b>x<table><tr><td>y</td></tr></table>z<p>New</p>"},
        {
            "p",
            "<table><tr><td><b>x</td><td><p>a</p></td></tr></table>",
            "<table><tr><td><b>x</td><td><p>New</p></td></tr></table>"
        },
        {"p", "<table>\n<tr>\n<td><p>a</p></td>\n</tr>\n</table>", "<table>\n<tr>\n<td><p>New</p></td>\n</tr>\n</table>"
        },
        {
            "p",
            "<table><tbody> <tr> <td><p>a</p></td></tr></tbody></table>",
            "<table><tbody> <tr> <td><p>New</p></td></tr></tbody></table>"
        },
        {
            "p",
            "<table><!-- c --><tr><td><p>a</p></td></tr></table>",
            "<table><!-- c --><tr><td><p>New</p></td></tr></table>"
        },
        {"p", "<table><tr>x<td><p>a</p></td></tr></table>", null},
        {"p", "<table><caption>x</caption><p>a</p></table>", null},
        {"p", "<table><tr><td>x</td></tr></caption><p>a</p></table>", null},
        {"p", "<table><tr></td><td><p>a</p></td></tr></table>", "<table><tr></td><td><p>New</p></td></tr></table>"},
        {
            "p",
            "<table><tr><td>a</td></body><td><p>b</p></td></tr></table>",
            "<table><tr><td>a</td></body><td><p>New</p></td></tr></table>"
        },
        {"p", "<table><tr><td><p>a</p></td></tr></table><p>b</p>", "<table><tr><td><p>New</p></td></tr></table><p>b</p>"
        },
        {"h2", "<h2>a<table><tr><td>c</td></tr></table>b</h2>", "<h2>New</h2>"},
        {"li", "<ul><li>a<table><tr><td><li>x</td></tr></table></li></ul>", "<ul><li>New</li></ul>"},
        {"p", "<table><tr><td><p>a</caption></td></tr></table>", "<table><tr><td><p>New<p>a</caption></td></tr></table>"
        },
        {"p", "<table><caption><p>a</caption>b</table>", "<table><caption><p>New<p>a</caption>b</table>"},
        {"p", "<table><tr><td><p>a</td></table>", "<table><tr><td><p>New<p>a</td></table>"},
        {
            "p",
            "<table><colgroup><template><p>x</p></template></colgroup></table>",
            "<table><colgroup><template><p>New</p></template></colgroup></table>"
        },
        {"p", "<table><tr><td></table><p>a</p>", "<table><tr><td></table><p>New</p>"},
        {"p", "<table>u0000<tr><td><p>a</p></table>", null},
        {"p", "<table>\u0000<tr><td><p>a</p></table>", "<table>\u0000<tr><td><p>New</p></table>"},
        {"p", "<table>\u0000 <tr><td><p>a</p></table>", "<table>\u0000 <tr><td><p>New</p></table>"},
        {"p", "<table><tr><td>a\u0000</td></tr></table><p>y</p>", "<table><tr><td>a\u0000</td></tr></table><p>New</p>"},
        {
            "p",
            "<table><colgroup>\u0000</colgroup></table><p>y</p>",
            "<table><colgroup>\u0000</colgroup></table><p>New</p>"
        },
        {"p", "<svg>a\u0000b</svg><p>y</p>", "<svg>a\u0000b</svg><p>New</p>"},
        {
            "p",
            "<table><colgroup><col/></colgroup></table><p>y</p>",
            "<table><colgroup><col/></colgroup></table><p>New</p>"
        },
        {"p", "<table><tbody/><tr/><td/><p>a</p></table>", "<table><tbody/><tr/><td/><p>New</p></table>"},
        {"p", "<table><tr><td><p>a</p></td><p>b</p></tr></table>", "<table><tr><td><p>New</p></td><p>b</p></tr></table>"
        },
        {
            "p",
            "<table><caption><table><tr><td><p>a</p></td></tr></table></caption></table>",
            "<table><caption><table><tr><td><p>New</p></td></tr></table></caption></table>"
        },
        {"p", "<table><caption><td><p>a</p></caption></table>", "<table><caption><td><p>New</p></caption></table>"},
        {"p", "<table><tr><td><caption><p>a</p></table>", "<table><tr><td><caption><p>New</p></table>"},
        {"p", "<table><tr><td><col><p>a</p></table>", null},
        {"p", "<table><tbody><col><p>a</p></table>", null},
        {
            "p",
            "<table><colgroup></colgroup><colgroup><col></table><p>y</p>",
            "<table><colgroup></colgroup><colgroup><col></table><p>New</p>"
        },
        {
            "p",
            "<table><colgroup></col><col></colgroup></table><p>y</p>",
            "<table><colgroup></col><col></colgroup></table><p>New</p>"
        },
        {
            "p",
            "<table><colgroup><html></colgroup></table><p>y</p>",
            "<table><colgroup><html></colgroup></table><p>New</p>"
        },
        {
            "p",
            "<table><colgroup></colgroup></colgroup></table><p>y</p>",
            "<table><colgroup></colgroup></colgroup></table><p>New</p>"
        },
        {"p", "<table><colgroup><tr><td><p>a</p></table>", "<table><colgroup><tr><td><p>New</p></table>"},
        {
            "p",
            "<table><tr><td><table></table><p>a</p></td></tr></table>",
            "<table><tr><td><table></table><p>New</p></td></tr></table>"
        },
        {
            "p",
            "<table><thead><tr><td><p>a</p></thead><tfoot><tr><td>b</tfoot></table>",
            "<table><thead><tr><td><p>New</p></thead><tfoot><tr><td>b</tfoot></table>"
        },
        {"p", "<table><tr><th><p>a</th><td>b</td></table>", "<table><tr><th><p>New<p>a</th><td>b</td></table>"},
        {"p", "<table><tbody><tbody><tr><td><p>a</p></table>", "<table><tbody><tbody><tr><td><p>New</p></table>"},
        {"p", "<table><tr><td><p>a</p></td></tr></thead></table>", "<table><tr><td><p>New</p></td></tr></thead></table>"
        },
        {
            "p",
            "<table><tr><td><p>a</p></td></tr></tbody><tr><td>b</td></tr></table>",
            "<table><tr><td><p>New</p></td></tr></tbody><tr><td>b</td></tr></table>"
        },
        {"p", "<table><td><p>a</td></tr></tr><td>b</table>", "<table><td><p>New<p>a</td></tr></tr><td>b</table>"},
        {
            "p",
            "<table><caption><p>a</p><caption>b</caption></table>",
            "<table><caption><p>New</p><caption>b</caption></table>"
        },
        {"p", "<table><caption><p>a</table><p>b</p>", "<table><caption><p>New<p>a</table><p>b</p>"},
        {"p", "<table><caption></td><p>a</p></caption></table>", "<table><caption></td><p>New</p></caption></table>"},
        {"p", "<table><caption><p>a</td>b</p></caption></table>", "<table><caption><p>New</p></caption></table>"},
        {"p", "<table></template><tr><td><p>a</p></table>", "<table></template><tr><td><p>New</p></table>"},
        {
            "p",
            "<table><tr><td><p>a</p></td></tr></table></td><p>b</p>",
            "<table><tr><td><p>New</p></td></tr></table></td><p>b</p>"
        },
        {
            "p",
            "<table><input type=\"HIDDEN\"><tr><td><p>a</p></table>",
            "<table><input type=\"HIDDEN\"><tr><td><p>New</p></table>"
        },
        {"p", "<table><input type=\" hidden\"><tr><td><p>a</p></table>", null},
        {"p", "<table><form><form><tr><td><p>a</p></table>", "<table><form><form><tr><td><p>New</p></table>"},
        {
            "p",
            "<form><table><form><tr><td><p>a</p></table></form>",
            "<form><table><form><tr><td><p>New</p></table></form>"
        },
        {
            "p",
            "<table><template><form><tr><td><p>a</p></template></table>",
            "<table><template><form><tr><td><p>New</p></template></table>"
        },
        {
            "p",
            "<table><tr><td>a</td>  <td><p>b</p></td></tr></table>",
            "<table><tr><td>a</td>  <td><p>New</p></td></tr></table>"
        },
        {"p", "<table><tr><td>a</td> x<td><p>b</p></td></tr></table>", null},
        {
            "p",
            "<table><tbody>\n\t\r\f<tr><td><p>b</p></td></tr></table>",
            "<table><tbody>\n\t\r\f<tr><td><p>New</p></td></tr></table>"
        },
        {
            "p",
            "<table><tbody>&#32;<tr><td><p>b</p></td></tr></table>",
            "<table><tbody>&#32;<tr><td><p>New</p></td></tr></table>"
        },
        {"td", "<td>x</td><table><tr><td>y</td></tr></table>", "<td>x</td><table><tr><td>New</td></tr></table>"},
        {"tbody", "<table><tr><td>x</td></tr></tbody></table>", "New</tbody></table>"},
        {"tr", "<table><td>x</td></tr></table>", "New</tr></table>"},
        {"colgroup", "<table><col></colgroup><tr><td>a</table>", "New</colgroup><tr><td>a</table>"},
        {"p", "<table></br><tr><td><p>a</p></table>", null},
        {"p", "<table><tbody>&nbsp;<tr><td><p>a</p></table>", null},
        {"p", "<table><tbody>&#0;<tr><td><p>a</p></table>", null},
        {"p", "<table><tbody>&#13;<tr><td><p>a</p></table>", "<table><tbody>&#13;<tr><td><p>New</p></table>"},
        {
            "p",
            "<table><tbody>&#9;&#10;&#12;<tr><td><p>a</p></table>",
            "<table><tbody>&#9;&#10;&#12;<tr><td><p>New</p></table>"
        },
        {
            "p",
            "<table><colgroup> &#32;\u0000<col></colgroup><tr><td><p>a</p></table>",
            "<table><colgroup> &#32;\u0000<col></colgroup><tr><td><p>New</p></table>"
        },
        {
            "p",
            "<table><colgroup><style>x</style><col></table><p>b</p>",
            "<table><colgroup><style>x</style><col></table><p>New</p>"
        },
        {
            "colgroup",
            "<table><colgroup><style>x</style><col></table>",
            "<table><colgroup>New<colgroup><style>x</style><col></table>"
        },
        {
            "p",
            "<table><input type=hidden value=x></table><p>a</p>",
            "<table><input type=hidden value=x></table><p>New</p>"
        },
        {"input", "<table><input type=hidden></table>", null},
        {"col", "<table><colgroup><col></table>", null},
        {
            "p",
            "<table><input type=\"&#104;idden\"><tr><td><p>a</p></table>",
            "<table><input type=\"&#104;idden\"><tr><td><p>New</p></table>"
        },
        {"p", "<table><input type><tr><td><p>a</p></table>", null},
        {"p", "<table><tr><td><p>a</p></td></tr><tr></table>", "<table><tr><td><p>New</p></td></tr><tr></table>"},
        {
            "p",
            "<table><caption><select><p>a</p></select></caption></table>",
            "<table><caption><select><p>New</p></select></caption></table>"
        },
        {
            "p",
            "<table><tr><td><select><option><td><p>a</p></table>",
            "<table><tr><td><select><option><td><p>New</p></table>"
        },
        {
            "p",
            "<select><table><tr><td><p>a</p></td></tr></table></select><p>b</p>",
            "<select><table><tr><td><p>New</p></td></tr></table></select><p>b</p>"
        },
        {
            "p",
            "<table><caption><svg><p>a</p></svg></caption></table>",
            "<table><caption><svg><p>New</p></svg></caption></table>"
        },
        {"p", "<table><caption></caption></table><p>a</p>", "<table><caption></caption></table><p>New</p>"},
        {"td", "<template><colgroup><td>a</template>", "<template><colgroup><td>New<td>a</template>"},
        {"p", "<table><colgroup> x<tr><td><p>a</p></table>", null},
        {
            "td",
            "<table><tr><td>x<template><tbody><table></template>y</td></tr></table>",
            "<table><tr><td>New</td></tr></table>"
        },
        {"p", "<table><caption><b>x</caption></table>z<p>q</p>", "<table><caption><b>x</caption></table>z<p>New</p>"},
        {"p", "<table><form> <tr><td><p>a</p></table>", "<table><form> <tr><td><p>New</p></table>"},
        {"p", "<table><tr><td><table></table></td>x<p>a</p></table>", null},
        {
            "p",
            "<table><tr><td><table></table><td><p>a</p></table>",
            "<table><tr><td><table></table><td><p>New</p></table>"
        },
        {"td", "<table><tr><td>a<select></td>b</td></tr></table>", "<table><tr><td>New</td>b</td></tr></table>"},
        {
            "p",
            "<table><caption><table></table>x</caption></table><p>a</p>",
            "<table><caption><table></table>x</caption></table><p>New</p>"
        },
    };

    private static final String[][] SELECTS = {
        {"p", "<select><p>x</p></select>", "<select><p>New</p></select>"},
        {"p", "<select><option>a<p>x</p></option></select>", "<select><option>a<p>New</p></option></select>"},
        {"p", "<p>a<select><option>o</option></select>b</p>", "<p>New</p>"},
        {"p", "<select><option><p>x</select>y", "<select><option><p>New<p>x</select>y"},
        {"p", "<select><p>x<select>y</select>z", "<select><p>New<p>x<select>y</select>z"},
        {"p", "<select><p>x<option>y</option></select>", "<select><p>New<p>x<option>y</option></select>"},
        {"option", "<select><option>a<option>b</select>", "<select><option>New<option>a<option>b</select>"},
        {"option", "<select><option>a</select>", "<select><option>New<option>a</select>"},
        {"option", "<option>a<option>b", "<option>New<option>a<option>b"},
        {"option", "<select><option>a<optgroup>b</select>", "<select><option>New<option>a<optgroup>b</select>"},
        {"p", "<select><p>x<input></select>", "<select><p>New<p>x<input></select>"},
        {"p", "<select><p>x<textarea>t</textarea></select>", "<select><p>New<p>x<textarea>t</textarea></select>"},
        {"p", "<select><p>x<hr>y</select>", "<select><p>New<p>x<hr>y</select>"},
        {"p", "<select><p>x</select>y</p>", "<select><p>New<p>x</select>y</p>"},
        {"p", "<p>a<select></p>b</select>c</p>", "<p>New</p>"},
        {
            "optgroup",
            "<select><optgroup>a<option>b<optgroup>c</select>",
            "<select><optgroup>New<optgroup>a<option>b<optgroup>c</select>"
        },
        {"p", "<select><b>x</b><p>a</p></select>", "<select><b>x</b><p>New</p></select>"},
        {"p", "<select><optgroup><p>x</p></optgroup></select>", "<select><optgroup><p>New</p></optgroup></select>"},
        {"p", "<table><tr><td><select><p>x</td></tr></table>", "<table><tr><td><select><p>New<p>x</td></tr></table>"},
        {"p", "<table><select><option>x</select></table><p>a</p>", null},
        {
            "p",
            "<select><table><tr><td><p>x</td></tr></table></select>",
            "<select><table><tr><td><p>New<p>x</td></tr></table></select>"
        },
        {"option", "<option>a<p>b</p></option>", "<option>New</option>"},
        {"option", "<select><option>a<div>b</div></option></select>", "<select><option>New</option></select>"},
        {"option", "<select><option>a</div>b</select>", "<select><option>New<option>a</div>b</select>"},
        {"p", "<select><keygen><p>x</p></select>", "<select><keygen><p>New</p></select>"},
        {"p", "</select><p>x</p>", "</select><p>New</p>"},
        {"p", "<select><p>a</option>b</p></select>", "<select><p>New</p></select>"},
        {"option", "<option>x<hr>y", "<option>New<option>x<hr>y"},
        {"option", "<select><option>x<hr>y</select>", "<select><option>New<option>x<hr>y</select>"},
        {"p", "<select><select><p>x</p>", "<select><select><p>New</p>"},
        {"option", "<option>a</select>b", "<option>New<option>a</select>b"},
        {"p", "<div><select><p>a</div>b</p>", "<div><select><p>New</p>"},
        {"div", "<div><select></div>x", "<div>New<div><select></div>x"},
        {"p", "<p>a<select><p>b", "<p>New<p>a<select><p>b"},
        {"p", "<p>a<select><div>b", "<p>New<p>a<select><div>b"},
        {"button", "<button>a<select><button>b", "<button>New<button>a<select><button>b"},
        {"li", "<ul><li>a<select><li>b", "<ul><li>New<li>a<select><li>b"},
        {"p", "<b>x<select></b><p>y</p>", "<b>x<select></b><p>New</p>"},
        {"p", "<select><div><p>x</select>y", "<select><div><p>New<p>x</select>y"},
        {"p", "<p>a<select></p>b", "<p>New<p>a<select></p>b"},
        {"div", "<div><select><div>a</div>b</div>c", "<div>New<div><select><div>a</div>b</div>c"},
        {"p", "<select><option>a</option><p>b</p></select>", "<select><option>a</option><p>New</p></select>"},
        {"p", "<select><p>a<option>b", "<select><p>New<p>a<option>b"},
        {"p", "<select><div><option>a<p>x</p>", "<select><div><option>a<p>New</p>"},
        {"option", "<select><div><option>a<option>b", "<select><div><option>New<option>a<option>b"},
        {"option", "<div><option>a<option>b", "<div><option>New<option>a<option>b"},
        {"option", "<option>a<div><option>b", "<option>New<option>a<div><option>b"},
        {"option", "<select><option>a<div><option>b", "<select><option>New<option>a<div><option>b"},
        {"optgroup", "<select><optgroup>a<div><optgroup>b", "<select><optgroup>New<optgroup>a<div><optgroup>b"},
        {"option", "<select><option>a<b>x<option>y", "<select><option>New<option>a<b>x<option>y"},
        {"option", "<select><option>a<input>y", "<select><option>New<option>a<input>y"},
        {"p", "<select><p>a<input>b</p>", "<select><p>New<p>a<input>b</p>"},
        {"select", "<select>a<input>b", "<select>New<select>a<input>b"},
        {"select", "<select>a<textarea>t</textarea>b", "<select>New<select>a<textarea>t</textarea>b"},
        {"select", "<select>a<keygen>b", "<select>New<select>a<keygen>b"},
        {"p", "<p>a<input>b</p>", "<p>New</p>"},
        {"h2", "<h2>a<select><h3>b</h3>c</h2>", "<h2>New<h2>a<select><h3>b</h3>c</h2>"},
        {"h2", "<h2>a<select>b</h2>c", "<h2>New<h2>a<select>b</h2>c"},
        {"p", "<p>a<select>b</p>c", "<p>New<p>a<select>b</p>c"},
        {"li", "<li>a<select>b</li>c", "<li>New<li>a<select>b</li>c"},
        {"p", "<p>a<select><hr>b", "<p>New<p>a<select><hr>b"},
        {"select", "<select><option>a<hr>b</select>", "<select>New</select>"},
        {"select", "<div><select>a</div>b</select>", "<div><select>New</select>"},
        {"p", "<select><p>a<table><tr><td>b</table>c</p>", "<select><p>New<p>a<table><tr><td>b</table>c</p>"},
        {"select", "<select><select>a", "<select>New<select><select>a"},
        {"select", "<select>a<select>b</select>", "<select>New<select>a<select>b</select>"},
        {"p", "<select><b>a<select><p>x</p>", null},
        {"p", "<p>a<object>b</p>c", "<p>New<p>a<object>b</p>c"},
        {"p", "<p>a<marquee></p>b</marquee>c</p>", "<p>New</p>"},
        {"p", "<option>a<p>b</p>", "<option>a<p>New</p>"},
        {"p", "<optgroup><option>a<p>b</p>", "<optgroup><option>a<p>New</p>"},
        {"p", "<select><option>a<optgroup><p>b</p>", "<select><option>a<optgroup><p>New</p>"},
        {"p", "<a>x<select><a>y</a></select>z<p>q</p>", "<a>x<select><a>y</a></select>z<p>New</p>"},
        {"p", "<b>x<select></b></select>y<p>q</p>", "<b>x<select></b></select>y<p>New</p>"},
        {"select", "<select>a<input>b</select>", "<select>New<select>a<input>b</select>"},
        {"select", "<select>a<textarea>t</textarea>b</select>", "<select>New</select>"},
        {"select", "<select>a<keygen>b</select>", "<select>New</select>"},
        {"option", "<option>a<div><option>b</div></option>", "<option>New</option>"},
        {"option", "<option>x<hr>y</option>", "<option>New</option>"},
        {"option", "<select><option>x<hr>y</option></select>", "<select><option>New<option>x<hr>y</option></select>"},
        {"button", "<button>a<select><button>b</select></button>", "<button>New</button>"},
        {
            "optgroup",
            "<select><optgroup>a<option>b<hr>c</optgroup></select>",
            "<select><optgroup>New<optgroup>a<option>b<hr>c</optgroup></select>"
        },
        {
            "option",
            "<select><option>a<optgroup>b</option></select>",
            "<select><option>New<option>a<optgroup>b</option></select>"
        },
        {"option", "<option>a<optgroup>b</option>", "<option>New<option>a<optgroup>b</option>"},
        {"optgroup", "<optgroup>a<optgroup>b</optgroup>", "<optgroup>New<optgroup>a<optgroup>b</optgroup>"},
        {
            "optgroup",
            "<select><optgroup>a<optgroup>b</optgroup></select>",
            "<select><optgroup>New<optgroup>a<optgroup>b</optgroup></select>"
        },
        {
            "option",
            "<select><option>a<option>b</option></select>",
            "<select><option>New<option>a<option>b</option></select>"
        },
        {
            "option",
            "<select><optgroup><option>a</optgroup>b</option></select>",
            "<select><optgroup><option>New<option>a</optgroup>b</option></select>"
        },
        {"p", "<select><p>a</select></p>", "<select><p>New<p>a</select></p>"},
        {"select", "<select><div>a</select>b", "<select>New</select>b"},
        {"select", "<select><object></select>a</object>b</select>", "<select>New</select>"},
        {"select", "<select>a<select>b", "<select>New<select>a<select>b"},
        {"p", "<select><svg></select><p>a</p>", "<select><svg></select><p>New</p>"},
        {"select", "<select><svg><foreignObject></select>a", "<select>New<select><svg><foreignObject></select>a"},
        {"p", "</select><select><p>a</p>", "</select><select><p>New</p>"},
        {"select", "<select><table></select>a</table>b</select>", null},
        {"option", "<select><div><option>a</div>b</option>", "<select><div><option>New<option>a</div>b</option>"},
        {"option", "<select><option>a<hr>b</select>", "<select><option>New<option>a<hr>b</select>"},
        {"select", "<div><select>a<input>b</div>c</select>", "<div><select>New<select>a<input>b</div>c</select>"},
        {"input", "<select>a<input>b", null},
        {"p", "<select><input><p>a</p>", "<select><input><p>New</p>"},
        {"p", "<p>a<select>b<input>c</p>d", "<p>New</p>d"},
        {"option", "<select><option>a<select>b</option>", "<select><option>New<option>a<select>b</option>"},
        {"option", "<datalist><option>a<option>b</datalist>", "<datalist><option>New<option>a<option>b</datalist>"},
        {
            "option",
            "<select><option>a<datalist><option>b</option></select>",
            "<select><option>New<option>a<datalist><option>b</option></select>"
        },
        {"p", "<select><option><p>a<option>b", "<select><option><p>New<p>a<option>b"},
        {"option", "<select><optgroup><option>a<optgroup>b", "<select><optgroup><option>New<option>a<optgroup>b"},
        {"option", "<option>a<select>b</select>c</option>", "<option>New</option>"},
        {"select", "<select>a<hr>b</select>", "<select>New</select>"},
        {"p", "<select><p>a<hr>b</p>", "<select><p>New<p>a<hr>b</p>"},
        {"p", "<p>a<select><hr>b</p>", "<p>New<p>a<select><hr>b</p>"},
    };

    private static final String[][] TEMPLATES = {
        {"p", "<template><p>t</p></template><p>x</p>", "<template><p>New</p></template><p>x</p>"},
        {"p", "<div><template><p>t</p></template><p>x</p></div>", "<div><template><p>New</p></template><p>x</p></div>"},
        {"p", "<template><p>t</template>x", "<template><p>New<p>t</template>x"},
        {"p", "<template><td><p>a</p></td></template>", "<template><td><p>New</p></td></template>"},
        {"p", "<template><tr><td><p>a</p></td></tr></template>", "<template><tr><td><p>New</p></td></tr></template>"},
        {"p", "<template><col><p>a</p></template><p>b</p>", "<template><col><p>a</p></template><p>New</p>"},
        {"p", "<template><caption><p>a</p></caption></template>", "<template><caption><p>New</p></caption></template>"},
        {
            "p",
            "<template><tbody><tr><td><p>a</p></td></tr></tbody></template>",
            "<template><tbody><tr><td><p>New</p></td></tr></tbody></template>"
        },
        {"p", "<template><div></template><p>a</p>", "<template><div></template><p>New</p>"},
        {"p", "<p>a<template>b</template>c</p>", "<p>New</p>"},
        {"p", "<p>a<template></p>b</template>c</p>", "<p>New</p>"},
        {"p", "<template><b>x</template><p>a</p>", "<template><b>x</template><p>New</p>"},
        {"p", "<b>x<template>y</b>z</template><p>a</p>", "<b>x<template>y</b>z</template><p>New</p>"},
        {
            "p",
            "<template><template><p>a</p></template></template>",
            "<template><template><p>New</p></template></template>"
        },
        {"p", "</template><p>a</p>", "</template><p>New</p>"},
        {"p", "<template><form><p>a</form></template>", "<template><form><p>New<p>a</form></template>"},
        {"p", "<template><form><div></form><p>x</p></template>", "<template><form><div></form><p>New</p></template>"},
        {
            "p",
            "<form><template><form><p>a</form></template></form>",
            "<form><template><form><p>New<p>a</form></template></form>"
        },
        {"p", "<template><td><p>a</td><p>b</p></template>", "<template><td><p>New<p>a</td><p>b</p></template>"},
        {"p", "<template><td>a</td><div><p>b</p></div></template>", null},
        {"template", "<template>a</template>", "<template>New</template>"},
        {"template", "<div><template>a<div>b</template></div>", "<div><template>New</template></div>"},
        {"p", "<template><html><p>a</p></template>", "<template><html><p>New</p></template>"},
        {"p", "<template><li>x<li><p>a</p></template>", "<template><li>x<li><p>New</p></template>"},
        {"p", "<template></div><p>a</p></template>", "<template></div><p>New</p></template>"},
        {"p", "<template><tr><td>a</td><p>x</p></template>", null},
        {"p", "<template><p>a</template></p>", "<template><p>New<p>a</template></p>"},
        {"p", "<template><svg><p>a</p></svg></template>", "<template><svg><p>New</p></svg></template>"},
        {"p", "<template>x<table></template><p>a</p>", "<template>x<table></template><p>New</p>"},
        {"p", "<template><caption>a<p>b</p></caption></template>", "<template><caption>a<p>New</p></caption></template>"
        },
        {"p", "<template><col> x<col><p>a</p></template><p>b</p>", "<template><col> x<col><p>a</p></template><p>New</p>"
        },
        {
            "p",
            "<template><textarea>t</textarea><td><p>a</p></template><p>b</p>",
            "<template><textarea>t</textarea><td><p>New</p></template><p>b</p>"
        },
        {
            "p",
            "<template><br><td><p>a</p></td></template><p>b</p>",
            "<template><br><td><p>New</p></td></template><p>b</p>"
        },
        {
            "p",
            "<template><meta><td><p>a</p></td></template><p>b</p>",
            "<template><meta><td><p>New</p></td></template><p>b</p>"
        },
        {
            "p",
            "<template><tr></tr><tr><td><p>a</p></td></tr></template>",
            "<template><tr></tr><tr><td><p>New</p></td></tr></template>"
        },
        {"p", "<template><td>a</td><td><p>b</p></td></template>", "<template><td>a</td><td><p>New</p></td></template>"},
        {
            "p",
            "<template><caption>a</caption><tbody><tr><td><p>b</p></td></tr></tbody></template>",
            "<template><caption>a</caption><tbody><tr><td><p>New</p></td></tr></tbody></template>"
        },
        {"p", "<template><caption>a</caption><p>b</p></template>", null},
        {"p", "<template></template><p>a</p>", "<template></template><p>New</p>"},
        {"p", "<template><colgroup><col></colgroup><p>a</p></template><p>b</p>", null},
        {
            "p",
            "<template><template><td><p>a</p></td></template><td><p>b</p></td></template>",
            "<template><template><td><p>New</p></td></template><td><p>b</p></td></template>"
        },
        {"p", "<template><div><td><p>a</p></td></div></template>", "<template><div><td><p>New</p></td></div></template>"
        },
        {
            "p",
            "<template><tr><template><p>a</p></template></tr></template>",
            "<template><tr><template><p>New</p></template></tr></template>"
        },
        {
            "p",
            "<table><tr><template><td><p>a</p></td></template></tr></table>",
            "<table><tr><template><td><p>New</p></td></template></tr></table>"
        },
        {
            "p",
            "<table><tr><td><template></td><p>a</p></template></table>",
            "<table><tr><td><template></td><p>New</p></template></table>"
        },
        {"p", "<template></template></template><p>a</p>", "<template></template></template><p>New</p>"},
        {"p", "<b><template><b>x</template>y<p>a</p>", "<b><template><b>x</template>y<p>New</p>"},
        {"p", "<template><p>a<b>x</p></template>y<p>z</p>", "<template><p>New</p></template>y<p>z</p>"},
        {"p", "<div><template><p>a</div>b</p></template>", "<div><template><p>New</p></template>"},
        {"p", "<template><p>a</template>b</p>", "<template><p>New<p>a</template>b</p>"},
        {"p", "<template><svg><p>a</svg></template><p>b</p>", "<template><svg><p>New<p>a</svg></template><p>b</p>"},
        {"p", "<svg><template><p>a</p></template></svg>", "<svg><template><p>New</p></template></svg>"},
        {
            "p",
            "<math><mi><template><p>a</p></template></mi></math>",
            "<math><mi><template><p>New</p></template></mi></math>"
        },
        {"p", "<template><form></template><form><p>a</p></form>", "<template><form></template><form><p>New</p></form>"},
        {"p", "<form><template></form><p>a</p></template></form>", "<form><template></form><p>New</p></template></form>"
        },
        {"p", "<template><template></template><tr>x</template><p>a</p>", null},
        {
            "p",
            "<template><template></template><td><p>a</p></td></template>",
            "<template><template></template><td><p>New</p></td></template>"
        },
        {"p", "<b>x<template><div>y</b>z</div></template><p>q</p>", null},
        {
            "p",
            "<template><div><table></table><tr>x</template><p>a</p>",
            "<template><div><table></table><tr>x</template><p>New</p>"
        },
        {"p", "<template><caption></caption><template></template><tr>x</template><p>a</p>", null},
        {"p", "<template><table></table><td>x</template><p>a</p>", "<template><table></table><td>x</template><p>New</p>"
        },
    };

    private static final String[][] FOREIGN = {
        {"p", "<svg><p>x</p></svg>", "<svg><p>New</p></svg>"},
        {"p", "<p>a<svg><title>t</title></svg>b</p>", "<p>New</p>"},
        {"h2", "<h2>a<svg><h3>x</h3></svg>b</h2>", "<h2>New<h2>a<svg><h3>x</h3></svg>b</h2>"},
        {"p", "<svg><title><p>x</p></title></svg>", "<svg><title><p>New</p></title></svg>"},
        {
            "p",
            "<svg><foreignObject><p>x</p></foreignObject></svg>",
            "<svg><foreignObject><p>New</p></foreignObject></svg>"
        },
        {"p", "<math><mi><p>x</p></mi></math>", "<math><mi><p>New</p></mi></math>"},
        {"p", "<p>a<math><mi>x</mi></math>b</p>", "<p>New</p>"},
        {"p", "<svg><style><p>x</p></style></svg>", "<svg><style><p>New</p></style></svg>"},
        {
            "p",
            "<svg><title><style><p>x</p></style></title></svg><p>y</p>",
            "<svg><title><style><p>x</p></style></title></svg><p>New</p>"
        },
        {"p", "<svg><![CDATA[<p>x</p>]]></svg><p>y</p>", "<svg><![CDATA[<p>x</p>]]></svg><p>New</p>"},
        {"p", "<svg><title><![CDATA[<p>x</p>]]></title></svg><p>y</p>", "New</p>]]></title></svg><p>y</p>"},
        {"p", "<![CDATA[<p>x</p>]]><p>y</p>", "New</p>]]><p>y</p>"},
        {"p", "<svg><script><p>x</p></script></svg>", "<svg><script><p>New</p></script></svg>"},
        {"p", "<svg><script>a</script></svg><p>y</p>", "<svg><script>a</script></svg><p>New</p>"},
        {"p", "<svg><textarea><p>x</p></textarea></svg>", "<svg><textarea><p>New</p></textarea></svg>"},
        {"p", "<svg><desc><p>x</p></desc></svg>", "<svg><desc><p>New</p></desc></svg>"},
        {"a", "<svg><a>x</a></svg>", "<svg><a>New</a></svg>"},
        {"a", "<svg><a/></svg><a>y</a>", null},
        {"a", "<svg><a>x</svg>y</a>", "<svg><a>New<a>x</svg>y</a>"},
        {"p", "<svg><g><p>x</p></g></svg>", "<svg><g><p>New</p></g></svg>"},
        {"p", "<svg/><p>x</p>", "<svg/><p>New</p>"},
        {"svg", "<svg>x</svg>", "<svg>New</svg>"},
        {"svg", "<svg/>x", null},
        {
            "p",
            "<math><annotation-xml encoding=\"text/html\"><p>x</p></annotation-xml></math>",
            "<math><annotation-xml encoding=\"text/html\"><p>New</p></annotation-xml></math>"
        },
        {
            "p",
            "<math><annotation-xml><p>x</p></annotation-xml></math>",
            "<math><annotation-xml><p>New</p></annotation-xml></math>"
        },
        {
            "p",
            "<math><annotation-xml encoding=\"TEXT/HTML\"><div><p>x</p></div></annotation-xml></math>",
            "<math><annotation-xml encoding=\"TEXT/HTML\"><div><p>New</p></div></annotation-xml></math>"
        },
        {
            "p",
            "<math><annotation-xml><svg><p>x</p></svg></annotation-xml></math>",
            "<math><annotation-xml><svg><p>New</p></svg></annotation-xml></math>"
        },
        {"p", "<math><mi><mglyph><p>x</p></mglyph></mi></math>", "<math><mi><mglyph><p>New</p></mglyph></mi></math>"},
        {"p", "<svg><font color=red><p>x</p></font></svg>", "<svg><font color=red><p>New</p></font></svg>"},
        {"p", "<svg><font><p>x</p></font></svg>", "<svg><font><p>New</p></font></svg>"},
        {"p", "<div><svg></div><p>x</p>", "<div><svg></div><p>New</p>"},
        {"p", "<p>a<svg><g></p>b</g></svg>", "<p>New</p>b</g></svg>"},
        {"p", "<p>a<svg></p>b</svg>", "<p>New</p>b</svg>"},
        {"p", "<p>a<svg><foreignObject></p>b</foreignObject></svg>c</p>", "<p>New</p>"},
        {"p", "<svg><foreignObject><div></svg><p>x</p>", "<svg><foreignObject><div></svg><p>New</p>"},
        {"li", "<li>a<svg><g></li><li>b</li>", "<li>New</li><li>b</li>"},
        {"p", "<svg><b>x</b></svg><p>y</p>", "<svg><b>x</b></svg><p>New</p>"},
        {"p", "<b><svg><p>x</p></svg></b>", "<b><svg><p>New</p></svg></b>"},
        {"p", "<svg><title><b>x</title></svg><p>y</p>", "<svg><title><b>x</title></svg><p>New</p>"},
        {
            "p",
            "<svg><foreignObject><b>x</foreignObject><p>y</p></svg>",
            "<svg><foreignObject><b>x</foreignObject><p>New</p></svg>"
        },
        {"p", "<math><mtext><p>x</p></mtext></math>", "<math><mtext><p>New</p></mtext></math>"},
        {"p", "<math><mi><svg><p>x</p></svg></mi></math>", "<math><mi><svg><p>New</p></svg></mi></math>"},
        {"p", "<svg><title>a<svg><p>x</p></svg></title></svg>", "<svg><title>a<svg><p>New</p></svg></title></svg>"},
        {
            "p",
            "<svg><desc><textarea><p>x</p></textarea></desc></svg><p>y</p>",
            "<svg><desc><textarea><p>x</p></textarea></desc></svg><p>New</p>"
        },
        {
            "p",
            "<svg><foreignObject><svg><g/></svg><p>x</p></foreignObject></svg>",
            "<svg><foreignObject><svg><g/></svg><p>New</p></foreignObject></svg>"
        },
        {"p", "<svg>u0000<p>x</p></svg>", "<svg>u0000<p>New</p></svg>"},
        {"p", "<svg><title></title><p>x</p></svg>", "<svg><title></title><p>New</p></svg>"},
        {"h2", "<h2>a<svg><title>t</title></svg>b</h2>", "<h2>New</h2>"},
        {"p", "<svg><![CDATA[a>b]]><p>x</p></svg>", "<svg><![CDATA[a>b]]><p>New</p></svg>"},
        {"p", "<svg><![CDATA[a</svg><p>x</p>", null},
        {"p", "<svg><g></svg><p>x</p>", "<svg><g></svg><p>New</p>"},
        {"p", "<math><mi></math><p>x</p>", "<math><mi></math><p>New</p>"},
        {
            "p",
            "<svg><foreignObject></foreignObject></svg><p>x</p>",
            "<svg><foreignObject></foreignObject></svg><p>New</p>"
        },
        {
            "p",
            "<svg><foreignObject><table><tr><td><p>x</p></td></tr></table></foreignObject></svg>",
            "<svg><foreignObject><table><tr><td><p>New</p></td></tr></table></foreignObject></svg>"
        },
        {
            "p",
            "<table><tr><td><svg><p>x</p></svg></td></tr></table>",
            "<table><tr><td><svg><p>New</p></svg></td></tr></table>"
        },
        {
            "p",
            "<table><tr><td><svg><g></td><td><p>x</p></td></tr></table>",
            "<table><tr><td><svg><g></td><td><p>New</p></td></tr></table>"
        },
        {"p", "<svg><button>x</button><p>y</p></svg>", "<svg><button>x</button><p>New</p></svg>"},
        {
            "button",
            "<svg><button>x</button></svg><button>y</button>",
            "<svg><button>New</button></svg><button>y</button>"
        },
        {"p", "<svg><option>x<p>y</p></svg>", "<svg><option>x<p>New</p></svg>"},
        {
            "p",
            "<math><annotation-xml encoding=\"application/xhtml+xml\"><p>x</p></annotation-xml></math>",
            "<math><annotation-xml encoding=\"application/xhtml+xml\"><p>New</p></annotation-xml></math>"
        },
        {"p", "<math><mi><![CDATA[<p>x</p>]]></mi></math><p>y</p>", "New</p>]]></mi></math><p>y</p>"},
        {
            "p",
            "<math><mi><style><p>x</p></style></mi></math><p>y</p>",
            "<math><mi><style><p>x</p></style></mi></math><p>New</p>"
        },
        {
            "p",
            "<math><annotation-xml encoding=\"text/html\"><![CDATA[<p>x</p>]]></annotation-xml></math><p>y</p>",
            "New</p>]]></annotation-xml></math><p>y</p>"
        },
        {
            "p",
            "<math><annotation-xml><![CDATA[<p>x</p>]]></annotation-xml></math><p>y</p>",
            "<math><annotation-xml><![CDATA[<p>x</p>]]></annotation-xml></math><p>New</p>"
        },
        {
            "p",
            "<math><annotation-xml encoding=\"text/html\"><style><p>x</p></style></annotation-xml></math><p>y</p>",
            "<math><annotation-xml encoding=\"text/html\"><style><p>x</p></style></annotation-xml></math><p>New</p>"
        },
        {
            "p",
            "<math><annotation-xml><style><p>x</p></style></annotation-xml></math><p>y</p>",
            "<math><annotation-xml><style><p>New</p></style></annotation-xml></math><p>y</p>"
        },
        {
            "p",
            "<svg><foreignObject><![CDATA[<p>x</p>]]></foreignObject></svg><p>y</p>",
            "New</p>]]></foreignObject></svg><p>y</p>"
        },
        {
            "p",
            "<svg><desc><style><p>x</p></style></desc></svg><p>y</p>",
            "<svg><desc><style><p>x</p></style></desc></svg><p>New</p>"
        },
        {
            "p",
            "<math><mi><mglyph><style><p>x</p></style></mglyph></mi></math><p>y</p>",
            "<math><mi><mglyph><style><p>New</p></style></mglyph></mi></math><p>y</p>"
        },
        {"p", "<math><![CDATA[<p>x</p>]]></math><p>y</p>", "<math><![CDATA[<p>x</p>]]></math><p>New</p>"},
        {"p", "<math><style><p>x</p></style></math><p>y</p>", "<math><style><p>New</p></style></math><p>y</p>"},
        {"p", "<math><mi>a<b>x</mi></math><p>y</p>", "<math><mi>a<b>x</mi></math><p>New</p>"},
        {"p", "<math><mo><b>x</b></mo></math><p>y</p>", "<math><mo><b>x</b></mo></math><p>New</p>"},
        {
            "p",
            "<math><annotation-xml encoding=\"text/html\"><b>x</annotation-xml></math><p>y</p>",
            "<math><annotation-xml encoding=\"text/html\"><b>x</annotation-xml></math><p>New</p>"
        },
        {
            "p",
            "<math><mi><textarea><p>x</p></textarea></mi></math><p>y</p>",
            "<math><mi><textarea><p>x</p></textarea></mi></math><p>New</p>"
        },
        {"p", "<math><mi>\u0000</mi></math><p>y</p>", "<math><mi>\u0000</mi></math><p>New</p>"},
        {
            "p",
            "<math><annotation-xml encoding=\" text/html\"><p>x</p></annotation-xml></math>",
            "<math><annotation-xml encoding=\" text/html\"><p>New</p></annotation-xml></math>"
        },
        {
            "p",
            "<math><annotation-xml encoding=\"text&#47;html\"><style><p>x</p></style></annotation-xml></math><p>y</p>",
            "<math><annotation-xml encoding=\"text&#47;html\"><style><p>x</p></style></annotation-xml></math><p>New</p>"
        },
        {
            "p",
            "<math><annotation-xml encoding=\"TEXT/HTML\"><style><p>x</p></style></annotation-xml></math><p>y</p>",
            "<math><annotation-xml encoding=\"TEXT/HTML\"><style><p>x</p></style></annotation-xml></math><p>New</p>"
        },
        {
            "p",
            "<math><mi><svg><style><p>x</p></style></svg></mi></math><p>y</p>",
            "<math><mi><svg><style><p>New</p></style></svg></mi></math><p>y</p>"
        },
        {
            "p",
            "<svg><title><svg><style><p>x</p></style></svg></title></svg><p>y</p>",
            "<svg><title><svg><style><p>New</p></style></svg></title></svg><p>y</p>"
        },
        {
            "p",
            "<math><annotation-xml><svg><style><p>x</p></style></svg></annotation-xml></math><p>y</p>",
            "<math><annotation-xml><svg><style><p>New</p></style></svg></annotation-xml></math><p>y</p>"
        },
        {
            "p",
            "<math><annotation-xml><svg><foreignObject><style><p>x</p></style></foreignObject></svg></annotation-xml></math><p>y</p>",
            "<math><annotation-xml><svg><foreignObject><style><p>x</p></style></foreignObject></svg></annotation-xml></math><p>New</p>"
        },
        {"p", "<svg><![CDATA[x]]</svg><p>y</p>", null},
        {"p", "<svg><![CDATA[]]><p>y</p></svg>", "<svg><![CDATA[]]><p>New</p></svg>"},
        {"p", "<svg><![cdata[<p>x</p>]]></svg><p>y</p>", "New</p>]]></svg><p>y</p>"},
        {
            "p",
            "<svg><title>x</title><style><p>a</p></style></svg><p>y</p>",
            "<svg><title>x</title><style><p>New</p></style></svg><p>y</p>"
        },
        {"p", "<svg><desc>a</svg><style><p>x</p></style><p>y</p>", "<svg><desc>a</svg><style><p>x</p></style><p>New</p>"
        },
        {"p", "<svg><g/><style><p>x</p></style></svg><p>y</p>", "<svg><g/><style><p>New</p></style></svg><p>y</p>"},
        {
            "p",
            "<svg><title/><style><p>x</p></style></svg><p>y</p>",
            "<svg><title/><style><p>New</p></style></svg><p>y</p>"
        },
        {
            "p",
            "<svg><title><g><style><p>x</p></style></g></title></svg><p>y</p>",
            "<svg><title><g><style><p>x</p></style></g></title></svg><p>New</p>"
        },
        {
            "p",
            "<svg><title><p>a</p><style><b>x</b></style></title></svg><p>y</p>",
            "<svg><title><p>New</p><style><b>x</b></style></title></svg><p>y</p>"
        },
        {"p", "<svg><plaintext>x</plaintext></svg><p>y</p>", "<svg><plaintext>x</plaintext></svg><p>New</p>"},
        {"title", "<svg><title>x</title></svg>", "<svg><title>New</title></svg>"},
        {"style", "<svg><style>x</style></svg>", "<svg><style>New</style></svg>"},
        {"script", "<svg><script>x</script></svg>", "<svg><script>New</script></svg>"},
        {"g", "<svg><g>x</g></svg>", "<svg><g>New</g></svg>"},
        {"g", "<svg><g/>x<g>y</g></svg>", null},
        {"svg", "<svg><g></g></svg>", "<svg>New</svg>"},
        {"p", "<svg></br><p>x</p>", "<svg></br><p>New</p>"},
        {"p", "<svg><br><p>x</p></svg>", "<svg><br><p>New</p></svg>"},
        {"p", "<svg><title></div><p>x</p>", "<svg><title></div><p>New</p>"},
        {"p", "<svg><font face=x><p>x</p></font></svg>", "<svg><font face=x><p>New</p></font></svg>"},
        {"p", "<svg><font size=1>a</font></svg><p>x</p>", "<svg><font size=1>a</font></svg><p>New</p>"},
        {"foreignobject", "<svg><foreignObject>x</foreignObject></svg>", "<svg><foreignObject>New</foreignObject></svg>"
        },
        {"foreignObject", "<svg><foreignObject>x</foreignObject></svg>", "<svg><foreignObject>New</foreignObject></svg>"
        },
        {"foreignobject", "<svg><foreignobject>x</FOREIGNOBJECT></svg>", "<svg><foreignobject>New</FOREIGNOBJECT></svg>"
        },
        {"mi", "<math><mi>x</mi></math>", "<math><mi>New</mi></math>"},
        {"p", "<math><mi></p>x</mi></math>", "New</p>x</mi></math>"},
        {"p", "<math></p>x</math>", "New</p>x</math>"},
        {"p", "<math><mi><mglyph>x</mglyph></mi><p>y</p></math>", "<math><mi><mglyph>x</mglyph></mi><p>New</p></math>"},
        {
            "p",
            "<math><mi><malignmark/><b>x</b></mi></math><p>y</p>",
            "<math><mi><malignmark/><b>x</b></mi></math><p>New</p>"
        },
        {
            "p",
            "<math><annotation-xml encoding=\"text/html\"></p>x</annotation-xml></math>",
            "New</p>x</annotation-xml></math>"
        },
        {"p", "<svg><desc></desc><p>x</p></svg>", "<svg><desc></desc><p>New</p></svg>"},
        {"p", "<svg><title><p>a</title>b</p></svg>", "<svg><title><p>New</p></svg>"},
        {"p", "<svg><foreignObject><p>a</svg>b</p>", "<svg><foreignObject><p>New</p>"},
        {"p", "<p>a<svg><title>b</p>c</title></svg>d</p>", "<p>New</p>"},
        {"p", "<p>a<svg><title><div>b</p>c</div></title></svg>d</p>", "<p>New</p>"},
        {"li", "<li>a<svg><title><li>b</li></title></svg>c</li>", "<li>New</li>"},
        {"li", "<li>a<math><mi><li>b</mi></math>c</li>", "<li>New<li>a<math><mi><li>b</mi></math>c</li>"},
        {"h2", "<h2>a<svg><title><h3>b</h3></title></svg>c</h2>", "<h2>New</h2>"},
        {"h2", "<h2>a<svg><title></h2>b</title></svg>c</h2>", "<h2>New</h2>"},
        {"p", "<svg><g><g><g></svg><p>x</p>", "<svg><g><g><g></svg><p>New</p>"},
        {"p", "<svg><a><b>x</b></a></svg><p>y</p>", null},
        {"p", "<svg>a</g>b<p>x</p>", "<svg>a</g>b<p>New</p>"},
        {"p", "<svg><title>a</g>b</title></svg><p>x</p>", "<svg><title>a</g>b</title></svg><p>New</p>"},
        {"p", "<math><mi>a</mo>b</mi></math><p>x</p>", "<math><mi>a</mo>b</mi></math><p>New</p>"},
        {
            "button",
            "<button><svg><foreignObject><button>x</button></foreignObject></svg>y</button>",
            "<button>New</button>"
        },
        {"p", "<svg><SVG><p>x</p>", "<svg><SVG><p>New</p>"},
        {"p", "<SVG viewBox=\"0 0 1 1\"><PATH/></SVG><p>x</p>", "<SVG viewBox=\"0 0 1 1\"><PATH/></SVG><p>New</p>"},
        {
            "p",
            "<svg><title><style>a</style></title><style><p>x</p></style></svg>",
            "<svg><title><style>a</style></title><style><p>New</p></style></svg>"
        },
        {
            "p",
            "<math><annotation-xml encoding=\"text/html\"><math><mi>a</mi></math><style><p>x</p></style></annotation-xml></math><p>y</p>",
            "<math><annotation-xml encoding=\"text/html\"><math><mi>a</mi></math><style><p>x</p></style></annotation-xml></math><p>New</p>"
        },
        {
            "p",
            "<math><annotation-xml encoding=text/html><style><p>x</p></style></annotation-xml></math><p>y</p>",
            "<math><annotation-xml encoding=text/html><style><p>x</p></style></annotation-xml></math><p>New</p>"
        },
        {
            "p",
            "<math><ANNOTATION-XML encoding=\"text/html\"><style><p>x</p></style></annotation-xml></math><p>y</p>",
            "<math><ANNOTATION-XML encoding=\"text/html\"><style><p>x</p></style></annotation-xml></math><p>New</p>"
        },
        {
            "p",
            "<svg><annotation-xml encoding=\"text/html\"><style><p>x</p></style></annotation-xml></svg><p>y</p>",
            "<svg><annotation-xml encoding=\"text/html\"><style><p>New</p></style></annotation-xml></svg><p>y</p>"
        },
        {
            "p",
            "<math><foreignObject><style><p>x</p></style></foreignObject></math><p>y</p>",
            "<math><foreignObject><style><p>New</p></style></foreignObject></math><p>y</p>"
        },
        {
            "p",
            "<svg><mi><style><p>x</p></style></mi></svg><p>y</p>",
            "<svg><mi><style><p>New</p></style></mi></svg><p>y</p>"
        },
        {
            "p",
            "<math><mtext><style><p>x</p></style></mtext></math><p>y</p>",
            "<math><mtext><style><p>x</p></style></mtext></math><p>New</p>"
        },
        {
            "p",
            "<math><ms><style>a</style></ms><mn><style><p>x</p></style></mn></math><p>y</p>",
            "<math><ms><style>a</style></ms><mn><style><p>x</p></style></mn></math><p>New</p>"
        },
        {
            "p",
            "<math><annotation-xml encoding=\"application/xhtml+xml\"><style><p>x</p></style></annotation-xml></math><p>y</p>",
            "<math><annotation-xml encoding=\"application/xhtml+xml\"><style><p>x</p></style></annotation-xml></math><p>New</p>"
        },
        {
            "p",
            "<svg><title><svg><title><style><p>x</p></style></title></svg></title></svg><p>y</p>",
            "<svg><title><svg><title><style><p>x</p></style></title></svg></title></svg><p>New</p>"
        },
        {
            "p",
            "<math><mi><svg><title><style><p>x</p></style></title></svg></mi></math><p>y</p>",
            "<math><mi><svg><title><style><p>x</p></style></title></svg></mi></math><p>New</p>"
        },
        {
            "p",
            "<svg><font><style><p>x</p></style></font></svg><p>y</p>",
            "<svg><font><style><p>New</p></style></font></svg><p>y</p>"
        },
        {"p", "<svg><g><foreignObject><p>a<svg></g>b</p>", "<svg><g><foreignObject><p>New</p>"},
        {"h2", "<svg></p><style><h2>x</h2></style><h2>y</h2>", "<svg></p><style><h2>x</h2></style><h2>New</h2>"},
        {
            "p",
            "<svg><font face=x><style><p>x</p></style></font></svg><p>y</p>",
            "<svg><font face=x><style><p>x</p></style></font></svg><p>New</p>"
        },
        {
            "p",
            "<svg><font size=2><style><p>x</p></style></font></svg><p>y</p>",
            "<svg><font size=2><style><p>x</p></style></font></svg><p>New</p>"
        },
        {
            "p",
            "<svg><font id=x><style><p>x</p></style></font></svg><p>y</p>",
            "<svg><font id=x><style><p>New</p></style></font></svg><p>y</p>"
        },
    };

    private static final String[][] FORMATTING = {
        {"p", "<nobr>x<nobr>y<p>a</p>", "<nobr>x<nobr>y<p>New</p>"},
        {"p", "<p>a<nobr>b</p>", "<p>New</p>"},
        {"p", "<nobr>a</nobr><p>b</p>", "<nobr>a</nobr><p>New</p>"},
        {"p", "<nobr>a<nobr>b</nobr></nobr><p>c</p>", null},
        {"p", "<nobr><b>a<nobr>b</nobr></b><p>c</p>", null},
        {"p", "<b><nobr>a</b>c<p>d</p>", null},
        {"nobr", "<nobr>a<nobr>b</nobr>", "<nobr>New<nobr>a<nobr>b</nobr>"},
        {"p", "<p><nobr>a</p><p>b</p>", "<p>New</p><p>b</p>"},
        {"p", "<nobr>a<div>b<nobr>c</div><p>d</p>", null},
        {"p", "<div><nobr>a</div>b<p>c</p>", null},
        {"p", "<li><p><b>x</p></b>y</li>", "<li><p>New</p></b>y</li>"},
        {"li", "<li><p><b>x</p></b>y</li>", "<li>New</li>"},
        {"p", "<p><b>x</p></b><p>y</p>", "<p>New</p></b><p>y</p>"},
        {"p", "<b><div>x</b></div><p>y</p>", null},
        {"p", "<b><object>x</b></object><p>y</p>", null},
        {"p", "<b><object>x</object></b><p>y</p>", "<b><object>x</object></b><p>New</p>"},
        {"p", "<div><b>x</div></b><p>y</p>", "<div><b>x</div></b><p>New</p>"},
        {"p", "<div><b>x</div><p>y</p>", null},
        {"p", "<b>x<td>y</b><p>z</p>", "<b>x<td>y</b><p>New</p>"},
        {"p", "<table><tr><td><b>x</td></tr></table></b><p>y</p>", null},
        {"p", "<b><table><tr><td>x</b></td></tr></table><p>y</p>", null},
        {"p", "<a href=1>x<div><a>y</div></a><p>z</p>", null},
        {"p", "<a>x<object><a>y</object></a><p>z</p>", "<a>x<object><a>y</object></a><p>New</p>"},
        {"p", "<b>x<marquee></b></marquee><p>y</p>", null},
        {"p", "<li><b>x</li></b><p>y</p>", "<li><b>x</li></b><p>New</p>"},
        {"p", "<b>1<b>2<b>3<b>4</b></b></b></b><p>y</p>", "<b>1<b>2<b>3<b>4</b></b></b></b><p>New</p>"},
        {"p", "<b><template>x</b></template><p>y</p>", "<b><template>x</b></template><p>New</p>"},
        {"p", "<template><b>x</template></b><p>y</p>", null},
        {"a", "<a>x<select><a>y</a></select>z", null},
        {
            "p",
            "<a>x<svg><foreignObject><a>y</a></foreignObject></svg>z<p>q</p>",
            "<a>x<svg><foreignObject><a>y</a></foreignObject></svg>z<p>New</p>"
        },
        {"p", "<a>x<math><mi><a>y</a></mi></math>z<p>q</p>", "<a>x<math><mi><a>y</a></mi></math>z<p>New</p>"},
        {"p", "<nobr>x<select><nobr>y</nobr></select>z<p>q</p>", "<nobr>x<select><nobr>y</nobr></select>z<p>New</p>"},
        {"p", "<a>x<select><a>y</select>z<p>q</p>", null},
        {"p", "<a>x<select><a>y</a></select></a><p>q</p>", null},
        {"p", "<b>x<svg><title></b></title></svg>y<p>q</p>", "<b>x<svg><title></b></title></svg>y<p>New</p>"},
        {
            "p",
            "<a>x<table><tr><td><a>y</a></td></tr></table>z<p>q</p>",
            "<a>x<table><tr><td><a>y</a></td></tr></table>z<p>New</p>"
        },
        {"p", "<a>x<template><a>y</a></template>z<p>q</p>", "<a>x<template><a>y</a></template>z<p>New</p>"},
        {"a", "<a>x<select><a>y</a></select>z</a>", null},
        {"a", "<a>x<select><a>y", null},
        {"a", "<a>x<select><a>", null},
        {"a", "<a>x<svg><foreignObject><a>y</a></foreignObject></svg>z", null},
        {"div", "<div><a>x<select><a>y</a></select>z</div>w", "<div>New</div>w"},
        {"span", "<span><a>x<select><a>y</a></select>z</span>w", "<span>New</span>w"},
        {"select", "<a>x<select><a>y</a></select>z", null},
        {"a", "<p><a>x<select><a>y</a></select>z</p>", null},
        {"a", "<a>x<math><mi><a>y</a></mi></math>", null},
        {"p", "<p><a>x<select><a>y</a></select>z</p>", "<p>New</p>"},
        {"p", "<a>x<select><p>q<a>y</a></p></select>", null},
        {"b", "<b><a>x<select><a>y</a></select>z</b>w", "<b>New</b>w"},
        {"p", "<a>x<select><a>y</a></select><p>q</p>", "<a>x<select><a>y</a></select><p>New</p>"},
        {"a", "<a href=1>x</a><a>x<select><a>y</a></select>", "<a href=1>New</a><a>x<select><a>y</a></select>"},
        {"p", "<a>x<select><a>y</a></select>z</a><p>q</p>", null},
        {"p", "<a>1<select><a>2<select><a>3</a></select></a></select><p>q</p>", null},
        {"li", "<ul><li><a>x<select><a>y</a></select>z</li></ul>", "<ul><li>New</li></ul>"},
        {"p", "<div><a>x<select><a>y</a></select></div><p>q</p>", "<div><a>x<select><a>y</a></select></div><p>New</p>"},
        {"p", "<a>x<select><a>y</a></select></div><p>q</p>", "<a>x<select><a>y</a></select></div><p>New</p>"},
        {"a", "<a>x<select><a>y</a></select>z<p>q</p>", null},
        {"a", "<a>x<button><a>y</a></button>z", null},
        {"p", "<select><b>x<input></b><p>q</p>", null},
        {"h1,h2", "<td></p><h2>a</h2>", null},
        {"p", "<b>x<table><caption>y</b>z</caption></table><p>q</p>", null},
        {
            "div",
            "<a><div>x<div><math><mtext><a></mtext></math>y</div>z</div>",
            "<a><div>New<div>x<div><math><mtext><a></mtext></math>y</div>z</div>"
        },
        {"div", "<a><div>x<span><math><mtext><a></mtext></math>y</span>z</div>", null},
        {
            "div",
            "<a><div>x<div><svg><foreignObject><a>y</div>z</div>",
            "<a><div>New<div>x<div><svg><foreignObject><a>y</div>z</div>"
        },
        {"div", "<a><div>x<div><math><mtext><a>y", "<a><div>New<div>x<div><math><mtext><a>y"},
        {"a", "<a>x<math><mtext><a>y", null},
        {"div", "<div><a><math><mtext><a>y</div>", "<div>New<div><a><math><mtext><a>y</div>"},
        {"b", "<a><b>x<i><math><mi><a></mi></math></i>y</b>", null},
        {"b", "<a><b>x<b><math><mi><a></mi></math></b>y</b>", "<a><b>New<b>x<b><math><mi><a></mi></math></b>y</b>"},
        {
            "div",
            "<a><div>x<div><i>L</i><math><mtext><a></mtext></math>y</div>z</div>",
            "<a><div>New<div>x<div><i>L</i><math><mtext><a></mtext></math>y</div>z</div>",
            "14"
        },
        {"p", "<a><p>x<span><math><mi><a></mi></math></span>y</p>", null},
        {
            "div",
            "<a><div><div>x<div><math><mtext><a></mtext></math></div></div>y</div>",
            "<a><div>New<div><div>x<div><math><mtext><a></mtext></math></div></div>y</div>"
        },
        {"li", "<a><li>x<li><math><mi><a>", "<a><li>New<li>x<li><math><mi><a>"},
        {"div", "<a><div>x<select><a>y</select>z</div>", null},
        {"div", "<a><div>x<div><select><a></select>y</div>z</div>", null},
        {
            "span",
            "<a><span>x<span><math><mi><a></mi></math></span>y</span>",
            "<a><span>New<span>x<span><math><mi><a></mi></math></span>y</span>"
        },
        {"div", "<p><a><div>x<div><math><mtext><a></mtext></math>y</div>z</div>", null},
        {
            "div",
            "<a><div><div><math><mtext></option>z<em><a><dl></section>z",
            "<a><div>New<div><div><math><mtext></option>z<em><a><dl></section>z"
        },
        {
            "b",
            "<a><b><b><span><svg><foreignObject>zz<a><em></option>",
            "<a><b>New<b><b><span><svg><foreignObject>zz<a><em></option>"
        },
    };

    private static final String[][] PASSED_OVER = {
        {"select", "<select>a<select>b", "<select>New<select>a<select>b"},
        {"select", "<select>a<select></select>b", "<select>New<select>a<select></select>b"},
        {"select", "<select>a<select><p>x</p>", "<select>New<select>a<select><p>x</p>"},
        {"select", "<select>a<select></select>", "<select>New<select>a<select></select>"},
        {"select", "<select>a<select>", "<select>New<select>a<select>"},
        {"p", "<select><p>a<select>b</p>", "<select><p>New<p>a<select>b</p>"},
        {"select", "<select>a<select><select>b", "<select>New<select>a<select><select>b"},
        {"select", "<select>a<select><!-- c -->b", "<select>New<select>a<select><!-- c -->b"},
        {"td", "<template><td>a<col>b</td>", null},
        {"td", "<template><td>a<col></template>", "<template><td>New<td>a<col></template>"},
        {"td", "<template><td>a<col><td>b", "<template><td>New<td>a<col><td>b"},
        {"select", "<select>a<select></b>", null},
        {"select", "<select>a<select></span>", "<select>New<select>a<select></span>"},
        {"select", "<select>a<select></select></select>", "<select>New<select>a<select></select></select>"},
        {"p", "<h3><p>a<frameset><dl>b", "<h3><p>New<p>a<frameset><dl>b"},
        {"p", "<p>a<frameset><dl>b", "<p>New<p>a<frameset><dl>b"},
        {"p", "<button><p>a<frameset><dl>b", "<button><p>New<p>a<frameset><dl>b"},
        {"p", "<p>a<frameset></p>", "<p>New</p>"},
        {"p", "<img><p>a<frameset><dl>b", "<img><p>New<p>a<frameset><dl>b"},
        {"p", "<ruby><p>a<frameset><dl>b", "<ruby><p>New<p>a<frameset><dl>b"},
        {"p", "<optgroup><p>a<frameset><dl>b", "<optgroup><p>New<p>a<frameset><dl>b"},
        {"p", "<p>a<frameset>b</p>", "<p>New</p>"},
        {"p", "<p>a<frameset><div>b", "<p>New<p>a<frameset><div>b"},
        {"p", "<template><p>a<frameset><dl>b", "<template><p>New<p>a<frameset><dl>b"},
        {"p", "<template><b><p>a<dl>b", "<template><b><p>New<p>a<dl>b"},
        {"p", "<template></b><p>a<dl>b", "<template></b><p>New<p>a<dl>b"},
        {"p", "<template></br><p>a<dl>b", "<template></br><p>New<p>a<dl>b"},
        {"p", "<template><ruby><p>a<dl>b", "<template><ruby><p>New<p>a<dl>b"},
        {"p", "<template><optgroup><p>a<dl>b", "<template><optgroup><p>New<p>a<dl>b"},
        {"p", "<template><button><p>a<dl>b", "<template><button><p>New<p>a<dl>b"},
        {"p", "<template><img><p>a<dl>b", "<template><img><p>New<p>a<dl>b"},
        {"p", "<template><thead><p>a<dl>b", null},
        {"p", "<template><h3><p>a<dl>b", "<template><h3><p>New<p>a<dl>b"},
        {"p", "<template><span><p>a<dl>b", "<template><span><p>New<p>a<dl>b"},
        {"p", "<div><template><span><p>a<dl>b", "<div><template><span><p>New<p>a<dl>b"},
        {"select", "<select>a<select></span></b>", null},
        {"select", "<select>a<select><!-- c --></b>", "<select>New<select>a<select><!-- c --></b>"},
        {"select", "<select>a<select></select></b>", null},
        {"select", "<select>a<select>\u0000</b>", null},
        {"select", "<select>a<select><html></b>", null},
        {"select", "<select>a<select></div></b>", null},
        {"select", "<select>a<select></br>", "<select>New<select>a<select></br>"},
        {"select", "<select>a<select><?pi x?></b>", "<select>New<select>a<select><?pi x?></b>"},
        {"select", "<select>a<select></p></b>", "<select>New<select>a<select></p></b>"},
        {"td", "<template><td>a<col>  b", "<template><td>New<td>a<col>  b"},
        {"td", "<template><td>a<col><!-- c -->b", "<template><td>New<td>a<col><!-- c -->b"},
        {"select", "<select>a<select><td></b>", null},
        {"select", "<select>a<select></li></b>", null},
        {"select", "<select>a<select><!DOCTYPE html></b>", null},
        {"select", "<select>a<select></table></b>", null},
        {"p", "<template></br></b><ruby><optgroup></th><button><img><thead><h3><p><frameset><dl><span></p></li>", null},
        {"p", "</br></b><ruby><optgroup></th><button><img><thead><h3><p><frameset><dl><span></p></li>", null},
        {
            "p",
            "<template></b><ruby><optgroup></th><button><img><thead><h3><p><frameset><dl><span></p></li>",
            "<template></b><ruby><optgroup></th><button><img><thead><h3><p>New<p><frameset><dl><span></p></li>"
        },
        {
            "p",
            "<template></br><ruby><optgroup></th><button><img><thead><h3><p><frameset><dl><span></p></li>",
            "<template></br><ruby><optgroup></th><button><img><thead><h3><p>New<p><frameset><dl><span></p></li>"
        },
        {"p", "<template></br></b><optgroup></th><button><img><thead><h3><p><frameset><dl><span></p></li>", null},
        {"p", "<template></br></b><ruby></th><button><img><thead><h3><p><frameset><dl><span></p></li>", null},
        {"p", "<template></br></b><ruby><optgroup><button><img><thead><h3><p><frameset><dl><span></p></li>", null},
        {"p", "<template></br></b><ruby><optgroup></th><img><thead><h3><p><frameset><dl><span></p></li>", null},
        {"p", "<template></br></b><ruby><optgroup></th><button><thead><h3><p><frameset><dl><span></p></li>", null},
        {"p", "<template></br></b><ruby><optgroup></th><button><img><h3><p><frameset><dl><span></p></li>", null},
        {"p", "<template></br></b><ruby><optgroup></th><button><img><thead><p><frameset><dl><span></p></li>", null},
        {"p", "<template></br></b><ruby><optgroup></th><button><img><thead><h3><p><dl><span></p></li>", null},
        {"p", "<template></br></b><ruby><optgroup></th><button><img><thead><h3><p><frameset><span></p></li>", null},
        {"p", "<template></br></b><ruby><optgroup></th><button><img><thead><h3><p><frameset><dl></p></li>", null},
        {"p", "<template></br></b><ruby><optgroup></th><button><img><thead><h3><p><frameset><dl><span></li>", null},
        {"p", "<template></br></b><ruby><optgroup></th><button><img><thead><h3><p><frameset><dl><span></p>", null},
        {"p", "<template></br><p>a<dl>b", "<template></br><p>New<p>a<dl>b"},
        {"p", "<template></br><div><p>a<dl>b", "<template></br><div><p>New<p>a<dl>b"},
        {"p", "<template></br><span><p>a</span>b", "<template></br><span><p>New<p>a</span>b"},
        {"p", "</br><template><p>a<dl>b", "</br><template><p>New<p>a<dl>b"},
        {"p", "<template><br><p>a<dl>b", "<template><br><p>New<p>a<dl>b"},
        {"p", "<template></br></b><p>a<dl>b", null},
        {"p", "<template></b><p>a<dl>b", "<template></b><p>New<p>a<dl>b"},
        {"p", "<template></br></b><span><p>a<dl>b", null},
        {"p", "<template></br><b><p>a<dl>b", "<template></br><b><p>New<p>a<dl>b"},
        {"p", "<template></br>x<p>a<dl>b", "<template></br>x<p>New<p>a<dl>b"},
        {"td", "<template><td>a<col> b", "<template><td>New<td>a<col> b"},
        {"td", "<template><td>a<col>\u0000b", null},
        {"td", "<template><td>a<col>\u0000 b", "<template><td>New<td>a<col>\u0000 b"},
        {"td", "<template><td>a<col>&#32;b", "<template><td>New<td>a<col>&#32;b"},
        {"td", "<template><td>a<col> ", "<template><td>New<td>a<col> "},
        {"td", "<template><td>a<col></>b", "<template><td>New<td>a<col></>b"},
        {"td", "<template><td>a<col></%x>b", "<template><td>New<td>a<col></%x>b"},
        {"select", "<select>a<select></></b>", "<select>New<select>a<select></></b>"},
        {"select", "<select>a<select></%x></b>", "<select>New<select>a<select></%x></b>"},
        {"p", "<select><p>a<select></p>b", "<select><p>New<p>a<select></p>b"},
    };

    private static final String[][] LIST_ITEM_SCOPE = {
        {"li", "<math></p><li>a<p/></li>", "<math></p><li>New</li>"},
        {"li", "<math><textarea></p></textarea><li>a<p/></li>", "<math><textarea></p></textarea><li>New</li>"},
        {"li", "</p><li>a<p/></li>", "</p><li>New</li>"},
        {"li", "<math></p><li>a</li>", "<math></p><li>New</li>"},
        {"li", "<svg></p><li>a<p>b</li>", "<svg></p><li>New</li>"},
        {"li", "<div></p><li>a<p>b</li>", "<div></p><li>New</li>"},
        {"li", "</p><li>a<p>b</p></li>", "</p><li>New</li>"},
        {"li", "<li>a<p>b</li>", "<li>New</li>"},
        {"li", "</p><li>a</li>", "</p><li>New</li>"},
        {"li", "<b></p></b><li>a<p>b</li>", "<b></p></b><li>New</li>"},
        {"li", "x</p><li>a<p>b</li>", "x</p><li>New</li>"},
        {
            "li",
            "<math><math><math><textarea></p></textarea><tbody></table><li><th><area><tfoot>q<hr></math><button><button><ruby><p/></li>",
            "<math><math><math><textarea></p></textarea><tbody></table><li>New<li><th><area><tfoot>q<hr></math><button><button><ruby><p/></li>"
        },
        {"li", "<math></p><li><button><button><ruby><p/></li>", "<math></p><li>New<li><button><button><ruby><p/></li>"},
        {"li", "</p><li><button><button><p></li>", "</p><li>New<li><button><button><p></li>"},
        {"li", "</p><li><button><p></li>", "</p><li>New<li><button><p></li>"},
        {"li", "<li><button><button><p></li>", "<li>New<li><button><button><p></li>"},
        {"li", "<li><button></li>x</button>y</li>", "<li>New</li>"},
        {"li", "<li><button>a</li>", "<li>New<li><button>a</li>"},
        {"li", "<ul><li><button>a</li><li>b</li></ul>", "<ul><li>New<li><button>a</li><li>b</li></ul>"},
        {"dd", "<dd><button>a</dd>b", "<dd>New</dd>b"},
        {"p", "<p>a<ul></p>b", "<p>New<p>a<ul></p>b"},
        {"p", "<p>a<ol>b</p>c", "<p>New<p>a<ol>b</p>c"},
        {"li", "<li><span><button>a</button></span></li>", "<li>New</li>"},
        {"li", "<li><button>a</button></li>", "<li>New</li>"},
        {"li", "<li>x<button>a</li>y</button></li>", "<li>New</li>"},
        {"li", "<li><b><button>a</li>", "<li>New<li><b><button>a</li>"},
        {"li", "<ol><li>a<button>b<li>c</ol>", "<ol><li>New<li>a<button>b<li>c</ol>"},
        {"li", "<li><button><li>a</li>", "<li>New<li><button><li>a</li>"},
        {"h2", "<h2><button>a</h2>b", "<h2>New</h2>b"},
        {"div", "<div><button>a</div>b", "<div>New</div>b"},
        {"li", "<li><object>a</li>b", "<li>New<li><object>a</li>b"},
        {"li", "<li><button><div>a</div></li>", "<li>New<li><button><div>a</div></li>"},
        {"li", "<li><p><button>a</li>", "<li>New<li><p><button>a</li>"},
        {"p", "<p><button>a</p>b", "<p>New<p><button>a</p>b"},
    };

    private static final String[][] GENERATED = {
        {
            "th",
            "<nobr><nobr><rt><svg><col></template><g/></table><svg/></col><font></p><th><h2>q</svg></th><area></table><g/>",
            null
        },
        {
            "td",
            "<table><td><a><marquee></td></form><table><title><b></title>q<mo></div><mo></form><area>",
            "<table><td>New</td></form><table><title><b></title>q<mo></div><mo></form><area>"
        },
        {
            "th",
            "<svg></table></thead></option><font><th><dd> <nobr><hr>q<foreignObject><html></button><img><dl></b></optgroup>",
            "<svg></table></thead></option><font><th>New<th><dd> <nobr><hr>q<foreignObject><html></button><img><dl></b></optgroup>"
        },
        {
            "svg",
            "<svg></tr><textarea></p></textarea><form></div></svg><rt></g>q<button>",
            "<svg>New<svg></tr><textarea></p></textarea><form></div></svg><rt></g>q<button>"
        },
        {
            "template",
            "<template><dl></foreignObject><desc><template></select></dl><ul></thead><svg/><rt></th><i>L</i></section>q</br></template><thead><svg>",
            "<template>New<template><dl></foreignObject><desc><template></select></dl><ul></thead><svg/><rt></th><i>L</i></section>q</br></template><thead><svg>",
            "87"
        },
        {"h2", "<nobr>&#32;<a><template><option></nobr><h2><td><span></th><malignmark/><button><tfoot>", null},
        {
            "a,button",
            "<p/><th><i>L</i><svg><svg><colgroup><td><font><malignmark/><button><mi></dl></optgroup><em></button><svg>q",
            "<p/><th><i>L</i><svg><svg><colgroup><td><font><malignmark/><button>New<button><mi></dl></optgroup><em></button><svg>q",
            "8"
        },
        {
            "a",
            "<template></dl><malignmark/><mi></option><a><template><a><b>q&#32;<span>",
            "<template></dl><malignmark/><mi></option><a>New<a><template><a><b>q&#32;<span>"
        },
        {
            "table",
            "<span><![CDATA[<p>c</p>]]><li><b><font color=x>&nbsp;<table><td><meta></foreignObject></table>",
            "<span><![CDATA[<p>c</p>]]><li><b><font color=x>&nbsp;<table>New</table>"
        },
        {
            "svg",
            "<svg><thead></optgroup><select><title><frameset><b></optgroup><option><foreignObject></desc><foreignObject><foreignObject><optgroup><b><mglyph><svg></select><h3></nobr>",
            null
        },
        {
            "div",
            "<svg><mo><plaintext><title><b></title><tfoot><div><tbody><select></h3><svg></div><th></title><g><table></caption><foreignObject><![CDATA[<p>c</p>]]><g></option>q</template></mi><svg><annotation-xml encoding=\"text/html\"><caption><![CDATA[<p>c</p>]]>",
            null
        },
        {"nobr", "<nobr></thead><colgroup><table><caption></math></span><section>q</col><meta></nobr></tbody>", null},
        {
            "p",
            "<select><p><colgroup><select></foreignObject></p><colgroup></a><tbody><mo><meta></foreignObject><span><template>",
            "<select><p>New<p><colgroup><select></foreignObject></p><colgroup></a><tbody><mo><meta></foreignObject><span><template>"
        },
    };

    private static final String[][] PLANNED = {
        {"p", "<table><tr><td><p>t</p></td></tr></table>", "<table><tr><td><p>New</p></td></tr></table>"},
        {"p", "<p>a<svg><title>t</title></svg>b</p>", "<p>New</p>"},
        {"p", "<p>a<template>t</template>b</p>", "<p>New</p>"},
        {"p", "<p>a<select><option>o</option></select>b</p>", "<p>New</p>"},
        {"p", "<p>a<math><mi>x</mi></math>b</p>", "<p>New</p>"},
        {
            "h1,h2,h3,h4,h5,h6",
            "<h2 class=\"wp-block-heading\">a<table><tr><td>c</td></tr></table>b</h2>",
            "<h2 class=\"wp-block-heading\">New</h2>"
        },
        {
            "h1,h2,h3,h4,h5,h6",
            "<h2 class=\"wp-block-heading\">a<svg><title>t</title></svg>b</h2>",
            "<h2 class=\"wp-block-heading\">New</h2>"
        },
        {
            "h1,h2,h3,h4,h5,h6",
            "<h2 class=\"wp-block-heading\">a<math><mi>x</mi></math><select><option>o</select><template>t</template>b</h2>",
            "<h2 class=\"wp-block-heading\">New</h2>"
        },
        {"p", "<div><template><p>t</p></template><p>x</p></div>", "<div><template><p>New</p></template><p>x</p></div>"},
        {"p", "<svg><p>x</p></svg>", "<svg><p>New</p></svg>"},
        {"p", "<p>a<math><mi><p>x</p></mi></math>b</p>", "<p>New</p>"},
        {"p", "<p>a<svg><foreignObject><p>x</p></foreignObject></svg>b</p>", "<p>New</p>"},
        {"p", "<p>a<select><p>x</p></select>b</p>", "<p>New</p>"},
        {"p", "<p>a<table><tr><td>c</td></tr></table>b</p>", "<p>New<p>a<table><tr><td>c</td></tr></table>b</p>"},
        {"p", "<p>a<table><td>x</td></table>b</p>", "<p>New<p>a<table><td>x</td></table>b</p>"},
        {
            "h1,h2,h3,h4,h5,h6",
            "<h2 class=\"wp-block-heading\">a</h2><table><tr><td>x</td></tr></table>",
            "<h2 class=\"wp-block-heading\">New</h2><table><tr><td>x</td></tr></table>"
        },
        {
            "h1,h2,h3,h4,h5,h6",
            "<h2 class=\"wp-block-heading\">a<svg><h3>x</h3></svg>b</h2>",
            "<h2 class=\"wp-block-heading\">New<h2 class=\"wp-block-heading\">a<svg><h3>x</h3></svg>b</h2>"
        },
        {
            "h1,h2,h3,h4,h5,h6",
            "<h2 class=\"wp-block-heading\">a<nobr>x<nobr>y</nobr></nobr><marquee>m</marquee>b</h2>",
            null
        },
        {
            "p",
            "<p class=\"wp-block-paragraph\">a<table>x</table>b</p>",
            "<p class=\"wp-block-paragraph\">New<p class=\"wp-block-paragraph\">a<table>x</table>b</p>"
        },
        {"p", "<p class=\"wp-block-paragraph\">a<math>x</math>b</p>", "<p class=\"wp-block-paragraph\">New</p>"},
        {"p", "<p class=\"wp-block-paragraph\">a<svg>x</svg>b</p>", "<p class=\"wp-block-paragraph\">New</p>"},
        {"p", "<p class=\"wp-block-paragraph\">a<select>x</select>b</p>", "<p class=\"wp-block-paragraph\">New</p>"},
        {"p", "<p class=\"wp-block-paragraph\">a<template>x</template>b</p>", "<p class=\"wp-block-paragraph\">New</p>"
        },
        {"p", "<p class=\"wp-block-paragraph\">a<option>x</option>b</p>", "<p class=\"wp-block-paragraph\">New</p>"},
        {"p", "<p class=\"wp-block-paragraph\">a<optgroup>x</optgroup>b</p>", "<p class=\"wp-block-paragraph\">New</p>"
        },
        {"p", "<p class=\"wp-block-paragraph\">a<nobr>x</nobr>b</p>", "<p class=\"wp-block-paragraph\">New</p>"},
        {"p", "<p class=\"wp-block-paragraph\">a<caption>x</caption>b</p>", "<p class=\"wp-block-paragraph\">New</p>"},
        {"p", "<p class=\"wp-block-paragraph\">a<col>x</col>b</p>", "<p class=\"wp-block-paragraph\">New</p>"},
        {"p", "<p class=\"wp-block-paragraph\">a<td>x</td>b</p>", "<p class=\"wp-block-paragraph\">New</p>"},
        {"p", "<p class=\"wp-block-paragraph\">a<tr>x</tr>b</p>", "<p class=\"wp-block-paragraph\">New</p>"},
        {"p", "<p class=\"wp-block-paragraph\">a<tbody>x</tbody>b</p>", "<p class=\"wp-block-paragraph\">New</p>"},
        {"p", "<p class=\"wp-block-paragraph\">a<colgroup>x</colgroup>b</p>", "<p class=\"wp-block-paragraph\">New</p>"
        },
    };
}
