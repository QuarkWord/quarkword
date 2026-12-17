package org.quarkword.lib.wphtml;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;

import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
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
}
