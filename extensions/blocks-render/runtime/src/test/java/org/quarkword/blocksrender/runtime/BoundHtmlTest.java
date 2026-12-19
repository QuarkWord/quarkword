package org.quarkword.blocksrender.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.node.ObjectNode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Optional;
import org.assertj.core.api.SoftAssertions;
import org.assertj.core.api.junit.jupiter.InjectSoftAssertions;
import org.assertj.core.api.junit.jupiter.SoftAssertionsExtension;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.quarkword.blocksrender.BindingCall;
import org.quarkword.blocksrender.BindingValue;
import org.quarkword.blocksrender.BlockBindingSource;

/**
 * Bound values written into a block's saved markup before its renderer runs, as WordPress 7.1.3 writes them: rich text
 * filtered as {@code wp_kses_post} filters it and written into the element the attribute's selector names (the inner
 * blocks' markup kept), HTML attributes set as the tag processor sets them, and saved markup WordPress cannot use left
 * as WordPress leaves it. Each expected string is WordPress's output for the same markup, with a source that returns
 * its {@code args.v}.
 */
@ExtendWith(SoftAssertionsExtension.class)
class BoundHtmlTest {

    @InjectSoftAssertions
    private SoftAssertions softly;

    /** {@code qw/echo}: {@code args.v} as PHP's json_decode types it, or no value without the key. */
    private static final BlockBindingSource ECHO = new BlockBindingSource() {
        @Override
        public String name() {
            return "qw/echo";
        }

        @Override
        public String label() {
            return "Echo";
        }

        @Override
        public BindingValue value(BindingCall call) {
            return call.args().has("v") ? BindingValue.of(call.args().get("v")) : BindingValue.NONE;
        }
    };

    private final Pipeline pipeline = TestBlocks.pipelineWithCoreTypes(List.of(ECHO));

    private String render(String markup) {
        return ScopeAccess.run(() -> pipeline.doBlocks(markup, TestBlocks.Context.NONE));
    }

    private void check(String label, String markup, String wordPress) {
        softly.assertThat(render(markup)).as(label).isEqualTo(wordPress);
    }

    @Test
    void richText() {
        check(
                "markup, a script, a javascript: link and onclick, filtered",
                "<!-- wp:paragraph {\"metadata\":{\"bindings\":{\"content\":{\"source\":\"qw/echo\",\"args\":{\"v\":\""
                        + "New <b>bold</b> <script>alert(1)</script><a href=\\\"javascript:x\\\" onclick=\\\"y\\\">l</a> <img s"
                        + "rc=x onerror=z>\"}}}}} --><p class=\"has-x\" id=\"keep\">Saved <em>old</em></p><!-- /wp:paragraph --"
                        + ">",
                "<p class=\"has-x wp-block-paragraph\" id=\"keep\">New <b>bold</b> alert(1)<a href=\"x\">l</a> <img s"
                        + "rc=\"x\"></p>");
        check(
                "an empty text empties the element",
                "<!-- wp:paragraph {\"metadata\":{\"bindings\":{\"content\":{\"source\":\"qw/echo\",\"args\":{\"v\":\""
                        + "\"}}}}} --><p>Saved</p><!-- /wp:paragraph -->",
                "<p class=\"wp-block-paragraph\"></p>");
        check(
                "an integer, a float and true, as text",
                "<!-- wp:paragraph {\"metadata\":{\"bindings\":{\"content\":{\"source\":\"qw/echo\",\"args\":{\"v\":5"
                        + "}}}}} --><p>Saved</p><!-- /wp:paragraph --><!-- wp:paragraph {\"metadata\":{\"bindings\":{\"content\""
                        + ":{\"source\":\"qw/echo\",\"args\":{\"v\":1.5}}}}} --><p>Saved</p><!-- /wp:paragraph --><!-- wp:parag"
                        + "raph {\"metadata\":{\"bindings\":{\"content\":{\"source\":\"qw/echo\",\"args\":{\"v\":true}}}}} --><"
                        + "p>Saved</p><!-- /wp:paragraph -->",
                "<p class=\"wp-block-paragraph\">5</p><p class=\"wp-block-paragraph\">1.5</p><p class=\"wp-block-para"
                        + "graph\">1</p>");
        check(
                "headings saved at levels 3 and 1",
                "<!-- wp:heading {\"metadata\":{\"bindings\":{\"content\":{\"source\":\"qw/echo\",\"args\":{\"v\":\"N"
                        + "ew\"}}}},\"level\":3} --><h3 class=\"wp-block-heading\">Old <strong>s</strong></h3><!-- /wp:heading "
                        + "--><!-- wp:heading {\"metadata\":{\"bindings\":{\"content\":{\"source\":\"qw/echo\",\"args\":{\"v\":"
                        + "\"One\"}}}},\"level\":1} --><h1 class=\"wp-block-heading\">Old</h1><!-- /wp:heading -->",
                "<h3 class=\"wp-block-heading\">New</h3><h1 class=\"wp-block-heading\">One</h1>");
        check(
                "the first p anywhere: inside a wrapper, or after a span",
                "<!-- wp:paragraph {\"metadata\":{\"bindings\":{\"content\":{\"source\":\"qw/echo\",\"args\":{\"v\":\""
                        + "New\"}}}}} --><div class=\"w\"><p>x</p></div><!-- /wp:paragraph --><!-- wp:paragraph {\"metadata\":{"
                        + "\"bindings\":{\"content\":{\"source\":\"qw/echo\",\"args\":{\"v\":\"New2\"}}}}} --><span>a</span><p>"
                        + "b</p><p>c</p><!-- /wp:paragraph -->",
                "<div class=\"w\"><p class=\"wp-block-paragraph\">New</p></div><span>a</span><p class=\"wp-block-para"
                        + "graph\">New2</p><p>c</p>");
        check(
                "a list item keeps its nested list",
                "<!-- wp:list --><ul class=\"wp-block-list\"><!-- wp:list-item {\"metadata\":{\"bindings\":{\"content"
                        + "\":{\"source\":\"qw/echo\",\"args\":{\"v\":\"Bound <b>parent</b>\"}}}}} --><li>Item<!-- wp:list --><"
                        + "ul class=\"wp-block-list\"><!-- wp:list-item --><li>Child</li><!-- /wp:list-item --></ul><!-- /wp:li"
                        + "st --></li><!-- /wp:list-item --></ul><!-- /wp:list -->",
                "<ul class=\"wp-block-list\"><li>Bound <b>parent</b><ul class=\"wp-block-list\"><li>Child</li></ul></"
                        + "li></ul>");
        check(
                "a list item without leading text; its nested item is bound too",
                "<!-- wp:list --><ul class=\"wp-block-list\"><!-- wp:list-item {\"metadata\":{\"bindings\":{\"content"
                        + "\":{\"source\":\"qw/echo\",\"args\":{\"v\":\"P\"}}}}} --><li><!-- wp:list --><ul class=\"wp-block-li"
                        + "st\"><!-- wp:list-item {\"metadata\":{\"bindings\":{\"content\":{\"source\":\"qw/echo\",\"args\":{\""
                        + "v\":\"C\"}}}}} --><li>Child</li><!-- /wp:list-item --></ul><!-- /wp:list --></li><!-- /wp:list-item "
                        + "--></ul><!-- /wp:list -->",
                "<ul class=\"wp-block-list\"><li>P<ul class=\"wp-block-list\"><li>C</li></ul></li></ul>");
        check(
                "a value that closes its own paragraph",
                "<!-- wp:paragraph {\"metadata\":{\"bindings\":{\"content\":{\"source\":\"qw/echo\",\"args\":{\"v\":\""
                        + "a</p><p>b\"}}}}} --><p>Saved</p><!-- /wp:paragraph -->",
                "<p class=\"wp-block-paragraph\">a</p><p>b</p>");
        check(
                "entities and bare characters",
                "<!-- wp:paragraph {\"metadata\":{\"bindings\":{\"content\":{\"source\":\"qw/echo\",\"args\":{\"v\":\""
                        + "A & B < C > D \\\"q\\\" &amp; &copy; &#169; &bogus;\"}}}}} --><p>Saved</p><!-- /wp:paragraph -->",
                "<p class=\"wp-block-paragraph\">A &amp; B  D \"q\" &amp; &copy; &#169; &amp;bogus;</p>");
        check(
                "a comment and a nested element are replaced",
                "<!-- wp:paragraph {\"metadata\":{\"bindings\":{\"content\":{\"source\":\"qw/echo\",\"args\":{\"v\":\""
                        + "New\"}}}}} --><p><!-- c --><span class=\"s\">a</span>b</p><!-- /wp:paragraph -->",
                "<p class=\"wp-block-paragraph\">New</p>");
        check(
                "a style kept, an iframe dropped, a data: link stripped",
                "<!-- wp:paragraph {\"metadata\":{\"bindings\":{\"content\":{\"source\":\"qw/echo\",\"args\":{\"v\":\""
                        + "<span style=\\\"color:red;background:url(x)\\\">s</span><iframe src=\\\"https://e.com\\\"></iframe><"
                        + "a href=\\\"data:text/html,x\\\" target=\\\"_blank\\\" rel=\\\"nofollow\\\" class=\\\"c\\\">d</a><a h"
                        + "ref=\\\"https://e.com\\\" title=\\\"t\\\">ok</a>\"}}}}} --><p>Saved</p><!-- /wp:paragraph -->",
                "<p class=\"wp-block-paragraph\"><span style=\"color:red;background:url(x)\">s</span><a href=\"text/h"
                        + "tml,x\" target=\"_blank\" rel=\"nofollow\" class=\"c\">d</a><a href=\"https://e.com\" title=\"t\">ok"
                        + "</a></p>");
        check(
                "an upper-case tag",
                "<!-- wp:paragraph {\"metadata\":{\"bindings\":{\"content\":{\"source\":\"qw/echo\",\"args\":{\"v\":\""
                        + "New\"}}}}} --><P class=\"u\">Up</P><!-- /wp:paragraph -->",
                "<P class=\"u wp-block-paragraph\">New</P>");
        check(
                "multibyte text before a nested list",
                "<!-- wp:list --><ul class=\"wp-block-list\"><!-- wp:list-item {\"metadata\":{\"bindings\":{\"content"
                        + "\":{\"source\":\"qw/echo\",\"args\":{\"v\":\"P\"}}}}} --><li>\u00dcn\u00ef \u2713 \ud83d\ude00<!-- w"
                        + "p:list --><ul class=\"wp-block-list\"><!-- wp:list-item --><li>Child</li><!-- /wp:list-item --></ul>"
                        + "<!-- /wp:list --></li><!-- /wp:list-item --></ul><!-- /wp:list -->",
                "<ul class=\"wp-block-list\"><li>P<ul class=\"wp-block-list\"><li>Child</li></ul></li></ul>");
        check(
                "a multibyte value and text, and a bound nested item",
                "<!-- wp:list --><ul class=\"wp-block-list\"><!-- wp:list-item {\"metadata\":{\"bindings\":{\"content"
                        + "\":{\"source\":\"qw/echo\",\"args\":{\"v\":\"\ud83d\ude00P\u00e9\"}}}}} --><li>\u00dcn\u00ef \u2713 "
                        + "\ud83d\ude00<!-- wp:list --><ul class=\"wp-block-list\"><!-- wp:list-item {\"metadata\":{\"bindings\""
                        + ":{\"content\":{\"source\":\"qw/echo\",\"args\":{\"v\":\"C\u2713\"}}}}} --><li>\u00dcn\u00ef \u2713 "
                        + "\ud83d\ude00</li><!-- /wp:list-item --></ul><!-- /wp:list -->\u00dcn\u00ef \u2713 \ud83d\ude00</li><"
                        + "!-- /wp:list-item --></ul><!-- /wp:list -->",
                "<ul class=\"wp-block-list\"><li>\ud83d\ude00P\u00e9<ul class=\"wp-block-list\"><li>C\u2713</li></ul>"
                        + "\u00dcn\u00ef \u2713 \ud83d\ude00</li></ul>");
        check(
                "false empties the element",
                "<!-- wp:paragraph {\"metadata\":{\"bindings\":{\"content\":{\"source\":\"qw/echo\",\"args\":{\"v\":false}}}}}"
                        + " --><p>Saved</p><!-- /wp:paragraph -->",
                "<p class=\"wp-block-paragraph\"></p>");
    }

    @Test
    void attributes() {
        check(
                "button: a javascript: url refused, target set, rel escaped, text filtered, title not supported",
                "<!-- wp:button {\"metadata\":{\"bindings\":{\"text\":{\"source\":\"qw/echo\",\"args\":{\"v\":\"Go <b"
                        + ">now</b><script>x</script>\"}},\"url\":{\"source\":\"qw/echo\",\"args\":{\"v\":\"javascript:alert(1)"
                        + "\"}},\"linkTarget\":{\"source\":\"qw/echo\",\"args\":{\"v\":\"_blank\"}},\"rel\":{\"source\":\"qw/ec"
                        + "ho\",\"args\":{\"v\":\"noopener \\\"x\\\"<y>\"}},\"title\":{\"source\":\"qw/echo\",\"args\":{\"v\":\""
                        + "T\"}}}}} --><div class=\"wp-block-button\"><a class=\"wp-block-button__link wp-element-button\" href"
                        + "=\"http://example.org/old\" target=\"_self\" rel=\"old\">Old</a></div><!-- /wp:button -->",
                "<div class=\"wp-block-button\"><a class=\"wp-block-button__link wp-element-button\" href=\"http://ex"
                        + "ample.org/old\" target=\"_blank\" rel=\"noopener &quot;x&quot;&lt;y&gt;\">Go <b>now</b>x</a></div>");
        check(
                "url escaping, and a relative url",
                "<!-- wp:button {\"metadata\":{\"bindings\":{\"url\":{\"source\":\"qw/echo\",\"args\":{\"v\":\"https:"
                        + "//e.com/a b?x=1&y=\\\"2\\\"\"}}}}} --><div class=\"wp-block-button\"><a class=\"wp-block-button__lin"
                        + "k wp-element-button\" href=\"http://example.org/old\" target=\"_self\" rel=\"old\">Old</a></div><!--"
                        + " /wp:button --><!-- wp:button {\"metadata\":{\"bindings\":{\"url\":{\"source\":\"qw/echo\",\"args\":"
                        + "{\"v\":\"/rel/path\"}}}}} --><div class=\"wp-block-button\"><a class=\"wp-block-button__link wp-elem"
                        + "ent-button\" href=\"http://example.org/old\" target=\"_self\" rel=\"old\">Old</a></div><!-- /wp:butt"
                        + "on -->",
                "<div class=\"wp-block-button\"><a class=\"wp-block-button__link wp-element-button\" href=\"https://e"
                        + ".com/a%20b?x=1&#038;y=2\" target=\"_self\" rel=\"old\">Old</a></div><div class=\"wp-block-button\"><"
                        + "a class=\"wp-block-button__link wp-element-button\" href=\"/rel/path\" target=\"_self\" rel=\"old\">"
                        + "Old</a></div>");
        check(
                "a button element: its text replaced, no a for the url",
                "<!-- wp:button {\"metadata\":{\"bindings\":{\"text\":{\"source\":\"qw/echo\",\"args\":{\"v\":\"New\""
                        + "}},\"url\":{\"source\":\"qw/echo\",\"args\":{\"v\":\"https://e.com/\"}}}},\"tagName\":\"button\"} --"
                        + "><div class=\"wp-block-button\"><button type=\"button\" class=\"wp-block-button__link wp-element-but"
                        + "ton\">Old</button></div><!-- /wp:button -->",
                "<div class=\"wp-block-button\"><button type=\"button\" class=\"wp-block-button__link wp-element-butt"
                        + "on\">New</button></div>");
        check(
                "rel false removes the attribute; target true is a bare attribute",
                "<!-- wp:button {\"metadata\":{\"bindings\":{\"rel\":{\"source\":\"qw/echo\",\"args\":{\"v\":false}},"
                        + "\"linkTarget\":{\"source\":\"qw/echo\",\"args\":{\"v\":true}}}}} --><div class=\"wp-block-button\">"
                        + "<a class=\"wp-block-button__link wp-element-button\" href=\"http://example.org/old\" target=\"_self\""
                        + " rel=\"old\">Old</a></div><!-- /wp:button -->",
                "<div class=\"wp-block-button\"><a class=\"wp-block-button__link wp-element-button\""
                        + " href=\"http://example.org/old\" target >Old</a></div>");
    }

    @Test
    void valuesFromScalars() {
        check(
                "floats and a big integer as PHP prints them",
                "<!-- wp:paragraph {\"metadata\":{\"bindings\":{\"content\":{\"source\":\"qw/echo\",\"args\":{\"v\":1"
                        + "e20}}}}} --><p>S</p><!-- /wp:paragraph --><!-- wp:paragraph {\"metadata\":{\"bindings\":{\"content\""
                        + ":{\"source\":\"qw/echo\",\"args\":{\"v\":-0.0}}}}} --><p>S</p><!-- /wp:paragraph --><!-- wp:paragrap"
                        + "h {\"metadata\":{\"bindings\":{\"content\":{\"source\":\"qw/echo\",\"args\":{\"v\":1.0}}}}} --><p>S<"
                        + "/p><!-- /wp:paragraph --><!-- wp:paragraph {\"metadata\":{\"bindings\":{\"content\":{\"source\":\"qw"
                        + "/echo\",\"args\":{\"v\":9223372036854775808}}}}} --><p>S</p><!-- /wp:paragraph --><!-- wp:paragraph "
                        + "{\"metadata\":{\"bindings\":{\"content\":{\"source\":\"qw/echo\",\"args\":{\"v\":0.30000000000000004"
                        + "}}}}} --><p>S</p><!-- /wp:paragraph --><!-- wp:paragraph {\"metadata\":{\"bindings\":{\"content\":{\""
                        + "source\":\"qw/echo\",\"args\":{\"v\":-5}}}}} --><p>S</p><!-- /wp:paragraph -->",
                "<p class=\"wp-block-paragraph\">1.0E+20</p><p class=\"wp-block-paragraph\">-0</p><p class=\"wp-block"
                        + "-paragraph\">1</p><p class=\"wp-block-paragraph\">9.2233720368548E+18</p><p class=\"wp-block-paragra"
                        + "ph\">0.3</p><p class=\"wp-block-paragraph\">-5</p>");
        check(
                "integers and floats into href and rel, and 0 into target",
                "<!-- wp:button {\"metadata\":{\"bindings\":{\"rel\":{\"source\":\"qw/echo\",\"args\":{\"v\":5}},\"ur"
                        + "l\":{\"source\":\"qw/echo\",\"args\":{\"v\":5}}}}} --><div class=\"wp-block-button\"><a class=\"wp-b"
                        + "lock-button__link wp-element-button\" href=\"http://example.org/old\" rel=\"old\">Old</a></div><!-- "
                        + "/wp:button --><!-- wp:button {\"metadata\":{\"bindings\":{\"rel\":{\"source\":\"qw/echo\",\"args\":{"
                        + "\"v\":1.5}},\"url\":{\"source\":\"qw/echo\",\"args\":{\"v\":1.5}}}}} --><div class=\"wp-block-button"
                        + "\"><a class=\"wp-block-button__link wp-element-button\" href=\"http://example.org/old\" rel=\"old\">"
                        + "Old</a></div><!-- /wp:button --><!-- wp:button {\"metadata\":{\"bindings\":{\"rel\":{\"source\":\"qw"
                        + "/echo\",\"args\":{\"v\":1e20}},\"url\":{\"source\":\"qw/echo\",\"args\":{\"v\":1e20}},\"linkTarget\""
                        + ":{\"source\":\"qw/echo\",\"args\":{\"v\":0}}}}} --><div class=\"wp-block-button\"><a class=\"wp-bloc"
                        + "k-button__link wp-element-button\" href=\"http://example.org/old\" rel=\"old\" target=\"_self\">Old<"
                        + "/a></div><!-- /wp:button -->",
                "<div class=\"wp-block-button\"><a class=\"wp-block-button__link wp-element-button\" href=\"http://5\""
                        + " rel=\"5\">Old</a></div><div class=\"wp-block-button\"><a class=\"wp-block-button__link wp-element-b"
                        + "utton\" href=\"http://1.5\" rel=\"1.5\">Old</a></div><div class=\"wp-block-button\"><a class=\"wp-bl"
                        + "ock-button__link wp-element-button\" href=\"http://1.0E+20\" rel=\"1.0E+20\" target=\"0\">Old</a></d"
                        + "iv>");
    }

    @Test
    void brokenSavedMarkup() {
        check(
                "text without an element",
                "<!-- wp:paragraph {\"metadata\":{\"bindings\":{\"content\":{\"source\":\"qw/echo\",\"args\":{\"v\":\""
                        + "New\"}}}}} -->Saved text<!-- /wp:paragraph -->",
                "Saved text");
        check(
                "an unclosed p",
                "<!-- wp:paragraph {\"metadata\":{\"bindings\":{\"content\":{\"source\":\"qw/echo\",\"args\":{\"v\":\""
                        + "New\"}}}}} --><p>Unclosed<!-- /wp:paragraph -->",
                "<p class=\"wp-block-paragraph\">New<p>Unclosed");
        check(
                "misnested formatting",
                "<!-- wp:paragraph {\"metadata\":{\"bindings\":{\"content\":{\"source\":\"qw/echo\",\"args\":{\"v\":\""
                        + "New\"}}}}} --><p><b>x<i>y</b>z</i></p><!-- /wp:paragraph -->",
                "<p class=\"wp-block-paragraph\"><b>x<i>y</b>z</i></p>");
        check(
                "a p closed by a div",
                "<!-- wp:paragraph {\"metadata\":{\"bindings\":{\"content\":{\"source\":\"qw/echo\",\"args\":{\"v\":\""
                        + "New\"}}}}} --><p>a<div>b</div><!-- /wp:paragraph -->",
                "<p class=\"wp-block-paragraph\">New<p>a<div>b</div>");
        check(
                "a p inside a table cell",
                "<!-- wp:paragraph {\"metadata\":{\"bindings\":{\"content\":{\"source\":\"qw/echo\",\"args\":{\"v\":\""
                        + "New\"}}}}} --><table><tr><td><p>t</p></td></tr></table><!-- /wp:paragraph -->",
                "<table><tr><td><p class=\"wp-block-paragraph\">New</p></td></tr></table>");
        check(
                "svg inside the p",
                "<!-- wp:paragraph {\"metadata\":{\"bindings\":{\"content\":{\"source\":\"qw/echo\",\"args\":{\"v\":\""
                        + "New\"}}}}} --><p>a<svg><title>t</title></svg>b</p><!-- /wp:paragraph -->",
                "<p class=\"wp-block-paragraph\">New</p>");
        check(
                "a heading holding another heading",
                "<!-- wp:heading {\"metadata\":{\"bindings\":{\"content\":{\"source\":\"qw/echo\",\"args\":{\"v\":\"N"
                        + "ew\"}}}}} --><h2 class=\"wp-block-heading\">a<h3>b</h3></h2><!-- /wp:heading -->",
                "<h2 class=\"wp-block-heading\">New<h2 class=\"wp-block-heading\">a<h3>b</h3></h2>");
        check(
                "a list item closed by the next li",
                "<!-- wp:list --><ul class=\"wp-block-list\"><!-- wp:list-item {\"metadata\":{\"bindings\":{\"content"
                        + "\":{\"source\":\"qw/echo\",\"args\":{\"v\":\"New\"}}}}} --><li>a<li>b</li><!-- /wp:list-item --></ul"
                        + "><!-- /wp:list -->",
                "<ul class=\"wp-block-list\"><li>New<li>a<li>b</li></ul>");
        check(
                "an unclosed b inside the p",
                "<!-- wp:paragraph {\"metadata\":{\"bindings\":{\"content\":{\"source\":\"qw/echo\",\"args\":{\"v\":\""
                        + "New\"}}}}} --><p>a<b>bold</p><!-- /wp:paragraph -->",
                "<p class=\"wp-block-paragraph\">New</p>");
        check(
                "a template inside the p",
                "<!-- wp:paragraph {\"metadata\":{\"bindings\":{\"content\":{\"source\":\"qw/echo\",\"args\":{\"v\":\""
                        + "New\"}}}}} --><p>a<template>t</template>b</p><!-- /wp:paragraph -->",
                "<p class=\"wp-block-paragraph\">New</p>");
        check(
                "a p closed by another p",
                "<!-- wp:paragraph {\"metadata\":{\"bindings\":{\"content\":{\"source\":\"qw/echo\",\"args\":{\"v\":\""
                        + "New\"}}}}} --><p>a<p>b</p><!-- /wp:paragraph -->",
                "<p class=\"wp-block-paragraph\">New<p>a<p>b</p>");
        check(
                "a p closed by the end tag of its div",
                "<!-- wp:paragraph {\"metadata\":{\"bindings\":{\"content\":{\"source\":\"qw/echo\",\"args\":{\"v\":\""
                        + "New\"}}}}} --><div><p>a</div><!-- /wp:paragraph -->",
                "<div><p class=\"wp-block-paragraph\">New<p>a</div>");
        check(
                "a select inside the p",
                "<!-- wp:paragraph {\"metadata\":{\"bindings\":{\"content\":{\"source\":\"qw/echo\",\"args\":{\"v\":\""
                        + "New\"}}}}} --><p>a<select><option>o</option></select>b</p><!-- /wp:paragraph -->",
                "<p class=\"wp-block-paragraph\">New</p>");
        check(
                "a link inside a link: the walk stops",
                "<!-- wp:paragraph {\"metadata\":{\"bindings\":{\"content\":{\"source\":\"qw/echo\",\"args\":{\"v\":\""
                        + "New\"}}}}} --><p><a href=\"#\">x<a href=\"#\">y</a></a></p><!-- /wp:paragraph -->",
                "<p class=\"wp-block-paragraph\"><a href=\"#\">x<a href=\"#\">y</a></a></p>");
        check(
                "math inside the p",
                "<!-- wp:paragraph {\"metadata\":{\"bindings\":{\"content\":{\"source\":\"qw/echo\",\"args\":{\"v\":\""
                        + "New\"}}}}} --><p>a<math><mi>x</mi></math>b</p><!-- /wp:paragraph -->",
                "<p class=\"wp-block-paragraph\">New</p>");
        check(
                "an unclosed heading",
                "<!-- wp:heading {\"metadata\":{\"bindings\":{\"content\":{\"source\":\"qw/echo\",\"args\":{\"v\":\"N"
                        + "ew\"}}}}} --><h2 class=\"wp-block-heading\">Unclosed<!-- /wp:heading -->",
                "<h2 class=\"wp-block-heading\">New<h2 class=\"wp-block-heading\">Unclosed");
        check(
                "misnested formatting in a heading",
                "<!-- wp:heading {\"metadata\":{\"bindings\":{\"content\":{\"source\":\"qw/echo\",\"args\":{\"v\":\"N"
                        + "ew\"}}}}} --><h2 class=\"wp-block-heading\">a<b>x<i>y</b>z</i></h2><!-- /wp:heading -->",
                "<h2 class=\"wp-block-heading\">a<b>x<i>y</b>z</i></h2>");
        check(
                "a button link holding another link",
                "<!-- wp:button {\"metadata\":{\"bindings\":{\"text\":{\"source\":\"qw/echo\",\"args\":{\"v\":\"New\""
                        + "}}}}} --><div class=\"wp-block-button\"><a class=\"wp-block-button__link\">Old<a>y</a></a></div><!--"
                        + " /wp:button -->",
                "<div class=\"wp-block-button\"><a class=\"wp-block-button__link\">New<a class=\"wp-block-button__lin"
                        + "k\">Old<a>y</a></a></div>");
        check(
                "plaintext in a heading",
                "<!-- wp:heading {\"metadata\":{\"bindings\":{\"content\":{\"source\":\"qw/echo\",\"args\":{\"v\":\"N"
                        + "ew\"}}}}} --><h2 class=\"wp-block-heading\">a<plaintext>b</h2><!-- /wp:heading -->",
                "<h2 class=\"wp-block-heading\">a<plaintext>b</h2>");
        check(
                "nobr and marquee in a heading",
                "<!-- wp:heading {\"metadata\":{\"bindings\":{\"content\":{\"source\":\"qw/echo\",\"args\":{\"v\":\"N"
                        + "ew\"}}}}} --><h2 class=\"wp-block-heading\">a<nobr>x<nobr>y</nobr></nobr><marquee>m</marquee>b</h2><"
                        + "!-- /wp:heading -->",
                "<h2 class=\"wp-block-heading\">a<nobr>x<nobr>y</nobr></nobr><marquee>m</marquee>b</h2>");
        check(
                "an unclosed list item before its nested list",
                "<!-- wp:list --><ul class=\"wp-block-list\"><!-- wp:list-item {\"metadata\":{\"bindings\":{\"content"
                        + "\":{\"source\":\"qw/echo\",\"args\":{\"v\":\"P\"}}}}} --><li>Item<!-- wp:list --><ul class=\"wp-bloc"
                        + "k-list\"><!-- wp:list-item --><li>Child</li><!-- /wp:list-item --></ul><!-- /wp:list --><!-- /wp:lis"
                        + "t-item --></ul><!-- /wp:list -->",
                "<ul class=\"wp-block-list\"><li>P<li>Item<ul class=\"wp-block-list\"><li>Child</li></ul></ul>");
        check(
                "eleven malformed binding shapes: only a text __default binds",
                "<!-- wp:paragraph {\"metadata\":{\"bindings\":\"core/post-meta\"}} --><p>S1 bindings string</p><!-- "
                        + "/wp:paragraph --><!-- wp:paragraph {\"metadata\":{\"bindings\":[{\"source\":\"qw/echo\",\"args\":{\""
                        + "v\":\"x\"}}]}} --><p>S2 bindings list</p><!-- /wp:paragraph --><!-- wp:paragraph {\"metadata\":{\"bi"
                        + "ndings\":{\"content\":\"qw/echo\"}}} --><p>S3 entry string</p><!-- /wp:paragraph --><!-- wp:paragrap"
                        + "h {\"metadata\":{\"bindings\":{\"content\":{\"source\":[\"qw/echo\"],\"args\":{\"v\":\"x\"}}}}} --><"
                        + "p>S4 source array</p><!-- /wp:paragraph --><!-- wp:paragraph {\"metadata\":{\"bindings\":{\"content\""
                        + ":{\"source\":\"qw/nope\",\"args\":{\"v\":\"x\"}}}}} --><p>S5 unknown source</p><!-- /wp:paragraph --"
                        + "><!-- wp:paragraph {\"metadata\":{\"bindings\":{\"content\":{\"source\":\"qw/echo\",\"args\":\"v\"}}"
                        + "}} --><p>S6 args string</p><!-- /wp:paragraph --><!-- wp:paragraph {\"metadata\":\"bindings\"} --><p"
                        + ">S7 metadata string</p><!-- /wp:paragraph --><!-- wp:paragraph {\"metadata\":{\"bindings\":{}}} --><"
                        + "p>S8 bindings empty</p><!-- /wp:paragraph --><!-- wp:paragraph {\"metadata\":{\"bindings\":{\"conten"
                        + "t\":{\"source\":\"qw/echo\",\"args\":{\"v\":\"x\"}},\"__default\":\"core/pattern-overrides\"}}} --><"
                        + "p>S9 __default string</p><!-- /wp:paragraph --><!-- wp:paragraph {\"metadata\":{\"bindings\":{\"cont"
                        + "ent\":{\"source\":\"QW/ECHO\",\"args\":{\"v\":\"x\"}}}}} --><p>S10 upper-case source</p><!-- /wp:par"
                        + "agraph --><!-- wp:paragraph {\"metadata\":{\"bindings\":{\"content\":{\"args\":{\"v\":\"x\"}}}}} -->"
                        + "<p>S11 no source</p><!-- /wp:paragraph -->",
                "<p class=\"wp-block-paragraph\">S1 bindings string</p><p class=\"wp-block-paragraph\">S2 bindings li"
                        + "st</p><p class=\"wp-block-paragraph\">S3 entry string</p><p class=\"wp-block-paragraph\">S4 source a"
                        + "rray</p><p class=\"wp-block-paragraph\">S5 unknown source</p><p class=\"wp-block-paragraph\">S6 args"
                        + " string</p><p class=\"wp-block-paragraph\">S7 metadata string</p><p class=\"wp-block-paragraph\">S8 "
                        + "bindings empty</p><p class=\"wp-block-paragraph\">x</p><p class=\"wp-block-paragraph\">S10 upper-cas"
                        + "e source</p><p class=\"wp-block-paragraph\">S11 no source</p>");
    }

    @Test
    void emptySavedContent() {
        check(
                "a self-closing paragraph",
                "<!-- wp:paragraph {\"metadata\":{\"bindings\":{\"content\":{\"source\":\"qw/echo\",\"args\":{\"v\":\""
                        + "New\"}}}}} /-->",
                "");
    }

    @Test
    void unsupportedAttributesChangeNoHtml() {
        check(
                "attributes outside the table",
                "<!-- wp:paragraph {\"metadata\":{\"bindings\":{\"dropCap\":{\"source\":\"qw/echo\",\"args\":{\"v\":t"
                        + "rue}},\"className\":{\"source\":\"qw/echo\",\"args\":{\"v\":\"bound-class\"}},\"content\":{\"source\""
                        + ":\"qw/echo\",\"args\":{\"v\":\"Text\"}}}}} --><p>Saved</p><!-- /wp:paragraph -->",
                "<p class=\"wp-block-paragraph\">Text</p>");
    }

    @Test
    void filtersAreReaderOnly() {
        // WordPress's outputs without the filters that add the quote's citation, empty the paragraph's table and
        // rewrite the value: none of them exists here. WordPress's quote also carries "is-layout-flow
        // wp-block-quote-is-layout-flow" from the layout support, which this pipeline leaves out.
        check(
                "a quote citation is not bound",
                "<!-- wp:quote {\"metadata\":{\"bindings\":{\"citation\":{\"source\":\"qw/echo\",\"args\":{\"v\":\"Bound "
                        + "<em>cite</em>\"}}}}} --><blockquote class=\"wp-block-quote\"><!-- wp:paragraph --><p>Inner</p>"
                        + "<!-- /wp:paragraph --><cite>Old cite</cite></blockquote><!-- /wp:quote -->",
                "<blockquote class=\"wp-block-quote\"><p class=\"wp-block-paragraph\">Inner</p><cite>Old cite</cite>"
                        + "</blockquote>");
        check(
                "a paragraph is bound",
                "<!-- wp:paragraph {\"metadata\":{\"bindings\":{\"content\":{\"source\":\"qw/echo\",\"args\":{\"v\":\"Bound\""
                        + "}}}}} --><p>Saved</p><!-- /wp:paragraph -->",
                "<p class=\"wp-block-paragraph\">Bound</p>");
        check(
                "the value is not rewritten",
                "<!-- wp:paragraph {\"metadata\":{\"bindings\":{\"content\":{\"source\":\"qw/echo\",\"args\":{\"v\":\"orig\""
                        + "}}}}} --><p>Saved</p><!-- /wp:paragraph -->",
                "<p class=\"wp-block-paragraph\">orig</p>");
    }

    @Test
    void hostileValues() {
        check(
                "NUL bytes in rich text, in a url and in rel",
                "<!-- wp:paragraph {\"metadata\":{\"bindings\":{\"content\":{\"source\":\"qw/echo\",\"args\":{\"v\":\""
                        + "a\\u0000b<b\\u0000>c</b>\"}}}}} --><p>S</p><!-- /wp:paragraph --><!-- wp:button {\"metadata\":{\"bin"
                        + "dings\":{\"url\":{\"source\":\"qw/echo\",\"args\":{\"v\":\"java\\u0000script:alert(1)\"}},\"rel\":{\""
                        + "source\":\"qw/echo\",\"args\":{\"v\":\"x\\u0000y\"}}}}} --><div class=\"wp-block-button\"><a class=\""
                        + "wp-block-button__link wp-element-button\" href=\"http://example.org/old\" rel=\"old\">Old</a></div><"
                        + "!-- /wp:button --><!-- wp:button {\"metadata\":{\"bindings\":{\"url\":{\"source\":\"qw/echo\",\"args"
                        + "\":{\"v\":\"https://e.com/a\\u0000b\"}}}}} --><div class=\"wp-block-button\"><a class=\"wp-block-but"
                        + "ton__link wp-element-button\" href=\"http://example.org/old\">Old</a></div><!-- /wp:button -->",
                "<p class=\"wp-block-paragraph\">ab<b>c</b></p><div class=\"wp-block-button\"><a class=\"wp-block-but"
                        + "ton__link wp-element-button\" href=\"http://example.org/old\" rel=\"x\u0000y\">Old</a></div><div cla"
                        + "ss=\"wp-block-button\"><a class=\"wp-block-button__link wp-element-button\" href=\"https://e.com/ab\""
                        + ">Old</a></div>");
    }

    @Test
    void aMegabyteValueStaysBounded() throws Exception {
        String value = "abcd<b>e</b>".repeat(87_382);
        String markup =
                "<!-- wp:paragraph {\"metadata\":{\"bindings\":{\"content\":{\"source\":\"qw/echo\",\"args\":{\"v\":\""
                        + value + "\"}}}}} --><p>Saved</p><!-- /wp:paragraph -->";
        String out = Bounded.bounded("a 1 MB bound value", markup.length(), () -> render(markup));
        // WordPress: 1,048,618 bytes, md5 44887bcfbc2bd1cc85bec583a161ab3e
        assertThat(out).hasSize(1_048_618);
        assertThat(HexFormat.of()
                        .formatHex(MessageDigest.getInstance("MD5").digest(out.getBytes(StandardCharsets.UTF_8))))
                .isEqualTo("44887bcfbc2bd1cc85bec583a161ab3e");
    }

    // --- replacements of one block, in order: the inner blocks' offsets are dropped once one changes the HTML
    // ---------

    /** A type with two rich-text attributes: {@code a} in the {@code h2}, {@code b} in the {@code p}. */
    private static final ObjectNode TWO =
            TestBlocks.object("{\"a\":{\"type\":\"rich-text\",\"source\":\"rich-text\",\"selector\":\"h2\"},"
                    + "\"b\":{\"type\":\"rich-text\",\"source\":\"rich-text\",\"selector\":\"p\"}}");

    /** Applies {@code values} in order to {@code html}, whose inner block is the {@code <span>I</span>}. */
    private static String two(String html, String... values) {
        LinkedHashMap<String, BindingValue> computed = new LinkedHashMap<>();
        for (int i = 0; i < values.length; i += 2) {
            computed.put(values[i], BindingValue.text(values[i + 1]));
        }
        int[] starts = {html.indexOf("<span>I</span>")};
        return BoundHtml.apply(html, new BlockBindings.Computed(computed, Optional.empty()), TWO, starts);
    }

    @Test
    void selectorNamesAreSplitOnCommasAsWritten() {
        ObjectNode spaced =
                TestBlocks.object("{\"c\":{\"type\":\"rich-text\",\"source\":\"rich-text\",\"selector\":\"h2, p\"}}");
        LinkedHashMap<String, BindingValue> computed = new LinkedHashMap<>();
        computed.put("c", BindingValue.text("NewC"));
        BlockBindings.Computed values = new BlockBindings.Computed(computed, Optional.empty());
        assertThat(BoundHtml.apply("<div><p>x</p></div>", values, spaced, new int[0]))
                .as("the second name keeps its leading space and names no element")
                .isEqualTo("<div><p>x</p></div>");
        assertThat(BoundHtml.apply("<div><p>x</p><h2>y</h2></div>", values, spaced, new int[0]))
                .as("the first name still finds its element")
                .isEqualTo("<div><p>x</p><h2>NewC</h2></div>");
    }

    @Test
    void anHtmlSourceIsWrittenAsRichText() {
        ObjectNode html = TestBlocks.object("{\"h\":{\"type\":\"string\",\"source\":\"html\",\"selector\":\"p\"}}");
        LinkedHashMap<String, BindingValue> computed = new LinkedHashMap<>();
        computed.put("h", BindingValue.text("H"));
        // WordPress: a bindable attribute with the html source and selector p, saved as <p>Saved</p>
        assertThat(BoundHtml.apply(
                        "<p>Saved</p>", new BlockBindings.Computed(computed, Optional.empty()), html, new int[0]))
                .isEqualTo("<p>H</p>");
    }

    @Test
    void offsetsAreDroppedOnceTheHtmlChanges() {
        String saved = "<div><h2>H</h2><p>Lead<span>I</span></p></div>";
        assertThat(two(saved, "a", "NewA", "b", "NewB"))
                .as("the first replacement changes the HTML")
                .isEqualTo("<div><h2>NewA</h2><p>NewB</p></div>");
        assertThat(two(saved, "a", "H", "b", "NewB"))
                .as("the first replacement gives the same HTML")
                .isEqualTo("<div><h2>H</h2><p>NewB<span>I</span></p></div>");
        assertThat(two(saved, "b", "NewB", "a", "NewA"))
                .as("the attribute before the inner block first")
                .isEqualTo("<div><h2>NewA</h2><p>NewB<span>I</span></p></div>");
        assertThat(two("<div><p>Lead<span>I</span></p></div>", "a", "NewA", "b", "NewB"))
                .as("the first attribute finds no element")
                .isEqualTo("<div><p>NewB<span>I</span></p></div>");
        assertThat(two("<div><h2>a<b>x<i>y</b>z</i></h2><p>Lead<span>I</span></p></div>", "a", "NewA", "b", "NewB"))
                .as("both walks stop at misnested formatting")
                .isEqualTo("<div><h2>a<b>x<i>y</b>z</i></h2><p>Lead<span>I</span></p></div>");
        assertThat(two("<div><h2>H<p>Lead<span>I</span></p></div>", "a", "NewA", "b", "NewB"))
                .as("the first element closed implicitly")
                .isEqualTo("<div><h2>NewA<h2>H<p>NewB</p></div>");
    }
}
