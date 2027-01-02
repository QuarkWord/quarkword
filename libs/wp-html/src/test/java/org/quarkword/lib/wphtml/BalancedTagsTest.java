package org.quarkword.lib.wphtml;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/**
 * The balanced-tag methods of WordPress's interactivity directives processor, on the tag processor. Every expected
 * value is WordPress 7.1.3's answer to the same calls.
 */
class BalancedTagsTest {

    private static final TagQuery VISIT = TagQuery.any().visitingClosers();

    /** Where the processor is: "/" before a closer's name, a tag's name, a token's type name, or null. */
    private static String where(HtmlTagProcessor p) {
        if (p.tokenType() == null) {
            return null;
        }
        return (p.isTagCloser() ? "/" : "") + (p.getTag() != null ? p.getTag() : p.tokenName());
    }

    private static HtmlTagProcessor at(String html, int tags) {
        HtmlTagProcessor p = new HtmlTagProcessor(html);
        for (int i = 0; i < tags; i++) {
            assertThat(p.nextTag(VISIT)).isTrue();
        }
        return p;
    }

    /** Where the processor's current token lies: a bookmark's span on it. */
    private static HtmlSpan here(HtmlTagProcessor p) {
        assertThat(p.setBookmark("here")).isTrue();
        HtmlSpan span = p.bookmarkSpan("here").orElseThrow();
        p.releaseBookmark("here");
        return span;
    }

    @Test
    void leavingATokenFlushesReplacementsAfterIt() {
        // the content replaced while on <p> is gone before the walk reaches it
        HtmlTagProcessor p = new HtmlTagProcessor("<p>AB<b>old</b>CD</p><i>z</i>");
        p.nextTag();
        assertThat(p.setContentBetweenBalancedTags("NEW")).isTrue();
        assertThat(p.nextTag("b")).isFalse();
        assertThat(p.getUpdatedHtml()).isEqualTo("<p>NEW</p><i>z</i>");
        // text inserted after a template closer is read as the next tokens, and can be edited like any other
        HtmlTagProcessor q = at("<template>t</template><i>z</i>", 2);
        assertThat(q.appendContentAfterTemplateTagCloser("<b id=1>q</b>")).isTrue();
        assertThat(q.nextTag()).isTrue();
        assertThat(where(q)).isEqualTo("B");
        assertThat(q.setAttribute("title", "T")).isTrue();
        assertThat(q.nextTag(VISIT)).isTrue();
        assertThat(where(q)).isEqualTo("/B");
        assertThat(q.nextTag()).isTrue();
        assertThat(where(q)).isEqualTo("I");
        assertThat(q.getUpdatedHtml()).isEqualTo("<template>t</template><b title=\"T\" id=1>q</b><i>z</i>");
        // a bookmark set in the inserted text is where WordPress puts it
        HtmlTagProcessor r = at("<template>t</template><i>z</i>", 2);
        r.appendContentAfterTemplateTagCloser("<b>q</b>");
        r.nextTag();
        r.setBookmark("b");
        assertThat(r.bookmarkSpan("b")).contains(new HtmlSpan(22, 3));
        r.nextTag();
        assertThat(r.bookmarkSpan("b")).contains(new HtmlSpan(22, 3));
    }

    @Test
    void ia49TemplateContentIsRawText() {
        HtmlTagProcessor p = at("<template>a<i>b</i></template><i>z</i>", 1);
        assertThat(p.contentBetweenBalancedTemplateTags()).contains("a<i>b</i>");
        // not rewound: on the closer
        assertThat(where(p)).isEqualTo("/TEMPLATE");
        assertThat(here(p)).isEqualTo(new HtmlSpan(19, 11));
        assertThat(p.nextTag()).isTrue();
        assertThat(where(p)).isEqualTo("I");
        assertThat(at("<template><template>x</template></template>", 1).contentBetweenBalancedTemplateTags())
                .contains("<template>x</template>");
        assertThat(at("<template><template>x</template></template>", 2).contentBetweenBalancedTemplateTags())
                .contains("x");
        assertThat(at("<TEMPLATE>a</Template>b", 1).contentBetweenBalancedTemplateTags())
                .contains("a");
        assertThat(at("<template></template>", 1).contentBetweenBalancedTemplateTags())
                .contains("");
        assertThat(at("<template/>a</template>", 1).contentBetweenBalancedTemplateTags())
                .contains("a");
        assertThat(at("<template><script>\"</template>\"</script></template>", 1)
                        .contentBetweenBalancedTemplateTags())
                .contains("<script>\"</template>\"</script>");
        // the test is on getTag(): a processing instruction with the target TEMPLATE counts
        HtmlTagProcessor pi = new HtmlTagProcessor("<?TEMPLATE x?>a<template>b</template></template>");
        pi.nextToken();
        assertThat(pi.contentBetweenBalancedTemplateTags()).contains("a<template>b</template>");
        assertThat(where(pi)).isEqualTo("/TEMPLATE");
        // queued edits are applied first, on a TEMPLATE only
        HtmlTagProcessor edited = new HtmlTagProcessor("<div id=1><template>a</template></div>");
        edited.nextTag();
        edited.setAttribute("id", "long-value");
        edited.nextTag();
        assertThat(edited.contentBetweenBalancedTemplateTags()).contains("a");
        assertThat(edited.getUpdatedHtml()).isEqualTo("<div id=\"long-value\"><template>a</template></div>");
        assertThat(contentSpan(true)).isEqualTo(new HtmlSpan(18, 3));
        assertThat(contentSpan(false)).isEqualTo(new HtmlSpan(8, 3));
        // unclosed: empty, at the end
        HtmlTagProcessor unclosed = at("<template>a<i>b</i>", 1);
        assertThat(unclosed.contentBetweenBalancedTemplateTags()).isEmpty();
        assertThat(where(unclosed)).isNull();
        assertThat(unclosed.nextTag()).isFalse();
        // a closer looks for a later closer: none, so empty at the end
        HtmlTagProcessor closer = at("<template>a</template>b", 2);
        assertThat(closer.contentBetweenBalancedTemplateTags()).isEmpty();
        assertThat(where(closer)).isNull();
        // not a template: empty, not moved
        HtmlTagProcessor div = at("<div>a</div>", 1);
        assertThat(div.contentBetweenBalancedTemplateTags()).isEmpty();
        assertThat(where(div)).isEqualTo("DIV");
        assertThat(new HtmlTagProcessor("<template>a</template>").contentBetweenBalancedTemplateTags())
                .isEmpty();
    }

    /** A bookmark's span after reading template content on the TEMPLATE, or on the tag before it. */
    private static HtmlSpan contentSpan(boolean onTemplate) {
        HtmlTagProcessor p = new HtmlTagProcessor("<a id=1><b><template>t</template>");
        p.nextTag();
        p.setAttribute("id", "LONGVALUE");
        p.nextTag("b");
        p.setBookmark("b");
        if (onTemplate) {
            p.nextTag("template");
            assertThat(p.contentBetweenBalancedTemplateTags()).contains("t");
        } else {
            assertThat(p.contentBetweenBalancedTemplateTags()).isEmpty();
        }
        return p.bookmarkSpan("b").orElseThrow();
    }

    @Test
    void ia49SetContentEscapesAndRewinds() {
        HtmlTagProcessor p = at("<div><p>old</p></div><i>z</i>", 1);
        assertThat(p.setContentBetweenBalancedTags("<b>&amp;\"'")).isTrue();
        assertThat(where(p)).isEqualTo("DIV");
        assertThat(p.getUpdatedHtml()).isEqualTo("<div>&lt;b&gt;&amp;&quot;&#039;</div><i>z</i>");
        assertThat(p.nextTag()).isTrue();
        assertThat(where(p)).isEqualTo("I");
        // the opener can still be edited afterwards, and edits queued before are applied first
        HtmlTagProcessor after = at("<div><p>old</p></div>", 1);
        after.setContentBetweenBalancedTags("N");
        assertThat(after.setAttribute("id", "x")).isTrue();
        assertThat(after.getUpdatedHtml()).isEqualTo("<div id=\"x\">N</div>");
        HtmlTagProcessor before = at("<div><p>old</p></div>", 1);
        before.setAttribute("id", "x");
        assertThat(before.setContentBetweenBalancedTags("N")).isTrue();
        assertThat(where(before)).isEqualTo("DIV");
        assertThat(before.getUpdatedHtml()).isEqualTo("<div id=\"x\">N</div>");
        assertThat(set("<div><div>a</div>b</div>c", "N")).isEqualTo("<div>N</div>c");
        assertThat(set("<div>x</div>", "")).isEqualTo("<div></div>");
        assertThat(set("<div>x</div>", "&lt; &#039; &nbsp; & &x"))
                .isEqualTo("<div>&lt; &#039; &nbsp; &amp; &amp;x</div>");
        assertThat(set("<div>x</div>", "\u00e9\uD83D\uDE00")).isEqualTo("<div>\u00e9\uD83D\uDE00</div>");
        assertThat(set("<div>x</div>", "a\u0000b\r\n")).isEqualTo("<div>a\u0000b\r\n</div>");
        assertThat(set("<svg><g></g></svg>x", "N")).isEqualTo("<svg>N</svg>x");
        HtmlTagProcessor twice = at("<div>x</div>", 1);
        assertThat(twice.setContentBetweenBalancedTags("A")).isTrue();
        assertThat(twice.setContentBetweenBalancedTags("BB")).isTrue();
        assertThat(twice.getUpdatedHtml()).isEqualTo("<div>BB</div>");
    }

    private static String set(String html, String content) {
        HtmlTagProcessor p = at(html, 1);
        assertThat(p.setContentBetweenBalancedTags(content)).isTrue();
        return p.getUpdatedHtml();
    }

    @Test
    void ia49SetContentNeedsABalancedCloser() {
        // a void element, a raw-text element, text, </br> and a processing instruction stay where they are
        refused(at("<br><img>x", 1), "BR", "BR", "<br><img>x");
        refused(at("<textarea>t</textarea><i>z</i>", 1), "TEXTAREA", "TEXTAREA", "<textarea>t</textarea><i>z</i>");
        HtmlTagProcessor text = new HtmlTagProcessor("a<p>b</p>");
        text.nextToken();
        refused(text, "#text", "#text", "a<p>b</p>");
        refused(at("<p></br>x</p>", 2), "BR", "BR", "<p></br>x</p>");
        HtmlTagProcessor pi = new HtmlTagProcessor("<?xml x?>y");
        pi.nextToken();
        // its target counts as a tag name, so the search for a closer of that name runs to the end
        refused(pi, "xml", null, "<?xml x?>y");
        // no balanced closer, or started on a closer with none after it: at the end
        HtmlTagProcessor unclosed = at("<div><p>x</p>", 1);
        refused(unclosed, "DIV", null, "<div><p>x</p>");
        assertThat(unclosed.nextTag()).isFalse();
        refused(at("<div>a</div><div>b</div>", 2), "/DIV", null, "<div>a</div><div>b</div>");
        // at the end and paused; before the first token WordPress stops with a TypeError (the typed API's difference)
        HtmlTagProcessor ended = at("<div>x</div>", 1);
        assertThat(ended.nextTag()).isFalse();
        refused(ended, null, null, "<div>x</div>");
        HtmlTagProcessor paused = at("<div>x</div><a", 1);
        assertThat(paused.nextTag()).isFalse();
        refused(paused, null, null, "<div>x</div><a");
        refused(new HtmlTagProcessor("<div>x</div>"), null, null, "<div>x</div>");
        // queued edits are applied whatever the result
        HtmlTagProcessor edited = new HtmlTagProcessor("<a id=1><b><br>");
        edited.nextTag();
        edited.setAttribute("id", "LONGVALUE");
        edited.nextTag("b");
        edited.setBookmark("b");
        edited.nextTag("br");
        assertThat(edited.setContentBetweenBalancedTags("x")).isFalse();
        assertThat(edited.bookmarkSpan("b")).contains(new HtmlSpan(18, 3));
        assertThat(where(edited)).isEqualTo("BR");
    }

    private static void refused(HtmlTagProcessor p, String before, String after, String html) {
        assertThat(where(p)).isEqualTo(before);
        assertThat(p.setContentBetweenBalancedTags("N")).isFalse();
        assertThat(where(p)).isEqualTo(after);
        assertThat(p.getUpdatedHtml()).isEqualTo(html);
    }

    @Test
    void ia49AppendAfterTemplateCloser() {
        HtmlTagProcessor p = at("<template>t</template><i>z</i>", 2);
        assertThat(p.appendContentAfterTemplateTagCloser("<b>&amp;</b>")).isTrue();
        assertThat(where(p)).isEqualTo("/TEMPLATE");
        assertThat(p.nextTag()).isTrue();
        assertThat(where(p)).isEqualTo("B");
        assertThat(p.getUpdatedHtml()).isEqualTo("<template>t</template><b>&amp;</b><i>z</i>");
        // each call applies the earlier text first, so the later text comes first
        HtmlTagProcessor twice = at("<template>t</template><i>z</i>", 2);
        assertThat(twice.appendContentAfterTemplateTagCloser("A")).isTrue();
        assertThat(twice.appendContentAfterTemplateTagCloser("B")).isTrue();
        assertThat(twice.getUpdatedHtml()).isEqualTo("<template>t</template>BA<i>z</i>");
        assertThat(where(twice)).isEqualTo("/TEMPLATE");
        assertThat(append("<TEMPLATE>t</TEMPLATE>x", "a")).isEqualTo("<TEMPLATE>t</TEMPLATE>ax");
        assertThat(append("<template>t</template>", "00")).isEqualTo("<template>t</template>00");
        assertThat(append("<template>t</template>", " ")).isEqualTo("<template>t</template> ");
        // only on a TEMPLATE closer
        HtmlTagProcessor opener = at("<template>t</template><i>z</i>", 1);
        assertThat(opener.appendContentAfterTemplateTagCloser("a")).isFalse();
        assertThat(opener.getUpdatedHtml()).isEqualTo("<template>t</template><i>z</i>");
        HtmlTagProcessor div = at("<div>t</div>", 2);
        assertThat(div.appendContentAfterTemplateTagCloser("a")).isFalse();
        assertThat(div.getUpdatedHtml()).isEqualTo("<div>t</div>");
        assertThat(new HtmlTagProcessor("<div></div>").appendContentAfterTemplateTagCloser("x"))
                .isFalse();
        // bookmarks move as WordPress moves them: the closer's grows by the inserted text
        HtmlTagProcessor marked = at("<template>t</template><i>z</i>", 2);
        marked.setBookmark("c");
        marked.nextTag();
        marked.setBookmark("i");
        marked.seek("c");
        marked.appendContentAfterTemplateTagCloser("AAA");
        assertThat(marked.bookmarkSpan("c")).contains(new HtmlSpan(11, 11));
        assertThat(marked.bookmarkSpan("i")).contains(new HtmlSpan(22, 3));
        assertThat(marked.getUpdatedHtml()).isEqualTo("<template>t</template>AAA<i>z</i>");
        assertThat(marked.bookmarkSpan("c")).contains(new HtmlSpan(11, 14));
        assertThat(marked.bookmarkSpan("i")).contains(new HtmlSpan(25, 3));
    }

    private static String append(String html, String content) {
        HtmlTagProcessor p = at(html, 2);
        assertThat(p.appendContentAfterTemplateTagCloser(content)).isTrue();
        return p.getUpdatedHtml();
    }

    @Test
    void ia49AppendRefusesEmptyAndZero() {
        for (String empty : List.of("", "0")) {
            HtmlTagProcessor p = at("<template>t</template><i>z</i>", 2);
            assertThat(p.appendContentAfterTemplateTagCloser(empty)).as(empty).isFalse();
            assertThat(p.getUpdatedHtml()).isEqualTo("<template>t</template><i>z</i>");
        }
        HtmlTagProcessor p = at("<template>t</template><i>z</i>", 2);
        assertThat(p.appendContentAfterTemplateTagCloser("a")).isTrue();
        assertThat(p.getUpdatedHtml()).isEqualTo("<template>t</template>a<i>z</i>");
        // a refused call applies nothing; an accepted one applies the queued edits first
        assertThat(appendSpan("")).isEqualTo(new HtmlSpan(8, 3));
        assertThat(appendSpan("0")).isEqualTo(new HtmlSpan(8, 3));
        assertThat(appendSpan("x")).isEqualTo(new HtmlSpan(18, 3));
    }

    private static HtmlSpan appendSpan(String content) {
        HtmlTagProcessor p = new HtmlTagProcessor("<a id=1><b><template>t</template>");
        p.nextTag();
        p.setAttribute("id", "LONGVALUE");
        p.nextTag("b");
        p.setBookmark("b");
        p.nextTag(VISIT);
        p.nextTag(VISIT);
        p.appendContentAfterTemplateTagCloser(content);
        return p.bookmarkSpan("b").orElseThrow();
    }

    @Test
    void ia15TagsThatDoNotVisitTheirCloser() {
        List<String> names = List.of(
                "area",
                "base",
                "basefont",
                "bgsound",
                "br",
                "col",
                "embed",
                "frame",
                "hr",
                "img",
                "input",
                "keygen",
                "link",
                "meta",
                "param",
                "source",
                "track",
                "wbr",
                "script",
                "iframe",
                "noembed",
                "noframes",
                "style",
                "textarea",
                "title",
                "xmp",
                "noscript",
                "template",
                "div",
                "svg",
                "math",
                "image",
                "menuitem",
                "plaintext",
                "my-el",
                "p");
        StringBuilder html = new StringBuilder();
        for (String name : names) {
            html.append('<').append(name).append(">x</").append(name).append('>');
        }
        HtmlTagProcessor p = new HtmlTagProcessor(html.toString());
        List<String> answers = new ArrayList<>();
        while (p.nextTag(VISIT)) {
            answers.add(where(p) + "=" + p.hasAndVisitsItsCloserTag());
        }
        assertThat(String.join(" ", answers))
                .isEqualTo("AREA=false /AREA=false BASE=false /BASE=false BASEFONT=false /BASEFONT=false"
                        + " BGSOUND=false /BGSOUND=false BR=false BR=false COL=false /COL=false EMBED=false"
                        + " /EMBED=false FRAME=false /FRAME=false HR=false /HR=false IMG=false /IMG=false"
                        + " INPUT=false /INPUT=false KEYGEN=false /KEYGEN=false LINK=false /LINK=false META=false"
                        + " /META=false PARAM=false /PARAM=false SOURCE=false /SOURCE=false TRACK=false /TRACK=false"
                        + " WBR=false /WBR=false SCRIPT=false IFRAME=false NOEMBED=false NOFRAMES=false STYLE=false"
                        + " TEXTAREA=false TITLE=false XMP=false NOSCRIPT=true /NOSCRIPT=true TEMPLATE=true"
                        + " /TEMPLATE=true DIV=true /DIV=true SVG=true /SVG=true MATH=true /MATH=true IMAGE=true"
                        + " /IMAGE=true MENUITEM=true /MENUITEM=true PLAINTEXT=true /PLAINTEXT=true MY-EL=true"
                        + " /MY-EL=true P=true /P=true");
        // other tokens: only a tag counts, or a processing instruction through its target
        HtmlTagProcessor tokens = new HtmlTagProcessor("a<!--c--><?x y?><!DOCTYPE html></br><br/><div/></%x>");
        List<String> kinds = new ArrayList<>();
        kinds.add(String.valueOf(tokens.hasAndVisitsItsCloserTag()));
        while (tokens.nextToken()) {
            kinds.add(where(tokens) + "=" + tokens.hasAndVisitsItsCloserTag());
        }
        kinds.add(String.valueOf(tokens.hasAndVisitsItsCloserTag()));
        assertThat(kinds)
                .containsExactly(
                        "false",
                        "#text=false",
                        "#comment=false",
                        "x=true",
                        "html=false",
                        "BR=false",
                        "BR=false",
                        "DIV=true",
                        "#funky-comment=false",
                        "false");
        HtmlTagProcessor upper = new HtmlTagProcessor("<IMG><Script></script><TEMPLATE>");
        List<Boolean> visits = new ArrayList<>();
        while (upper.nextTag()) {
            visits.add(upper.hasAndVisitsItsCloserTag());
        }
        assertThat(visits).containsExactly(false, false, true);
    }

    @Test
    void ia51BalancedCloserCountsOnlySameNameTags() {
        assertThat(balanced("<div><p></div></div>", 1)).isEqualTo(new HtmlSpan(8, 6));
        assertThat(balanced("<div><div></div></div><i>", 1)).isEqualTo(new HtmlSpan(16, 6));
        assertThat(balanced("<div><div/></div></div>", 1)).isEqualTo(new HtmlSpan(17, 6));
        assertThat(balanced("<div></div></div><div></div>", 2)).isEqualTo(new HtmlSpan(11, 6));
        assertThat(balanced("<DIV><div></DIV></Div>", 1)).isEqualTo(new HtmlSpan(16, 6));
        assertThat(balanced("<div><!--</div>--></div>", 1)).isEqualTo(new HtmlSpan(18, 6));
        assertThat(balanced("<div/></div>", 1)).isEqualTo(new HtmlSpan(6, 6));
        assertThat(balanced("<svg><svg/></svg></svg>", 1)).isEqualTo(new HtmlSpan(17, 6));
        // no balanced closer: false at the end
        for (String html : List.of("<p>a<p>b</p>", "<div><i>")) {
            HtmlTagProcessor p = at(html, 1);
            assertThat(p.nextBalancedTagCloserTag()).as(html).isFalse();
            assertThat(where(p)).isNull();
        }
        HtmlTagProcessor pi = new HtmlTagProcessor("<?xml a?><xml></xml>");
        pi.nextToken();
        assertThat(pi.nextBalancedTagCloserTag()).isFalse();
        assertThat(where(pi)).isNull();
        // a token that does not visit its closer: false, not moved
        for (String html : List.of("<br><i>", "<textarea></textarea></textarea>")) {
            HtmlTagProcessor p = at(html, 1);
            String before = where(p);
            assertThat(p.nextBalancedTagCloserTag()).as(html).isFalse();
            assertThat(where(p)).isEqualTo(before);
        }
        HtmlTagProcessor br = at("<p></br></p>", 2);
        assertThat(br.nextBalancedTagCloserTag()).isFalse();
        assertThat(where(br)).isEqualTo("BR");
        HtmlTagProcessor text = new HtmlTagProcessor("a<div></div>");
        text.nextToken();
        assertThat(text.nextBalancedTagCloserTag()).isFalse();
        assertThat(where(text)).isEqualTo("#text");
        assertThat(new HtmlTagProcessor("<div></div>").nextBalancedTagCloserTag())
                .isFalse();
        // nothing is applied
        HtmlTagProcessor edited = new HtmlTagProcessor("<a id=1><b><template>t</template><br><div></div>");
        edited.nextTag();
        edited.setAttribute("id", "LONGVALUE");
        edited.nextTag("b");
        edited.setBookmark("b");
        assertThat(edited.nextBalancedTagCloserTag()).isFalse();
        assertThat(edited.bookmarkSpan("b")).contains(new HtmlSpan(8, 3));
        assertThat(where(edited)).isNull();
    }

    private static HtmlSpan balanced(String html, int tags) {
        HtmlTagProcessor p = at(html, tags);
        assertThat(p.nextBalancedTagCloserTag()).as(html).isTrue();
        return here(p);
    }

    @Test
    void ia17SkipToCloserIgnoresSelfClosingSameName() {
        String html = "<svg><svg/><p data-wp-text=\"state.a\">in</p></svg><p data-wp-text=\"state.a\">out</p>";
        HtmlTagProcessor p = at(html, 1);
        List<String> inside = new ArrayList<>();
        assertThat(p.skipToTagCloser(() -> inside.add("SVG"))).isTrue();
        assertThat(here(p)).isEqualTo(new HtmlSpan(43, 6));
        assertThat(inside).hasSize(1);
        assertThat(p.nextTag()).isTrue();
        assertThat(where(p)).isEqualTo("P");
        assertThat(skip("<svg><svg></svg><g data-wp-x=\"1\"></g></svg><i>", 1)).isEqualTo(1);
        assertThat(skip("<math data-wp-text=\"state.a\"><mi data-wp-y>x</mi><math/></math>z<b>", 1))
                .isEqualTo(1);
        // any tag, and from a closer too
        assertThat(skip("<div><div data-wp-a></div></div><i>", 1)).isEqualTo(1);
        assertThat(skip("<svg></svg></svg>x<i>", 2)).isEqualTo(0);
        assertThat(skip("<template><svg><template data-wp-k></template></svg></template>", 1))
                .isEqualTo(1);
        assertThat(skip("<svg/><svg></svg></svg>x", 1)).isEqualTo(0);
        // the directive test: openers only (not closers, not </br>), names ASCII case-insensitive, self-closing too
        assertThat(skip("<svg></g data-wp-x></svg>", 1)).isEqualTo(0);
        assertThat(skip("<svg></br data-wp-x></svg>", 1)).isEqualTo(0);
        assertThat(skip("<svg><g DATA-WP-X></g><g data-wpx></g><g data-wp-></g></svg>", 1))
                .isEqualTo(2);
        assertThat(skip("<svg><svg data-wp-a/><g data-wp-b/></svg>", 1)).isEqualTo(2);
        // queued edits stay queued until the end
        HtmlTagProcessor edited = at("<svg id=a><g></g></svg>", 1);
        edited.setAttribute("id", "bbbbbb");
        assertThat(edited.skipToTagCloser(() -> {})).isTrue();
        assertThat(where(edited)).isEqualTo("/SVG");
        assertThat(edited.getUpdatedHtml()).isEqualTo("<svg id=\"bbbbbb\"><g></g></svg>");
    }

    /** Skips from the {@code tags}-th tag; the closer must be reached; the number of openers with directives. */
    private static int skip(String html, int tags) {
        HtmlTagProcessor p = at(html, tags);
        String tag = p.getTag();
        int[] inside = {0};
        assertThat(p.skipToTagCloser(() -> inside[0]++)).as(html).isTrue();
        assertThat(p.getTag()).as(html).isEqualTo(tag);
        assertThat(p.isTagCloser()).as(html).isTrue();
        return inside[0];
    }

    @Test
    void ia17SelfClosingSvgConsumesTheRest() {
        for (String html : List.of("<div><svg/><p>x</p></div>", "<svg><g>")) {
            HtmlTagProcessor p = new HtmlTagProcessor(html);
            p.nextTag("svg");
            assertThat(p.skipToTagCloser(() -> {})).as(html).isFalse();
            assertThat(where(p)).as(html).isNull();
            assertThat(p.nextTag()).isFalse();
        }
        // a token without a tag name never meets its closer
        HtmlTagProcessor text = new HtmlTagProcessor("a<svg></svg>");
        text.nextToken();
        assertThat(text.skipToTagCloser(() -> {})).isFalse();
        assertThat(where(text)).isNull();
        HtmlTagProcessor pi = new HtmlTagProcessor("<?svg x?><svg></svg>");
        pi.nextToken();
        assertThat(pi.skipToTagCloser(() -> {})).isFalse();
        assertThat(where(pi)).isNull();
        HtmlTagProcessor before = new HtmlTagProcessor("<svg></svg>");
        assertThat(before.skipToTagCloser(() -> {})).isFalse();
        assertThat(where(before)).isNull();
    }

    @Test
    void ia13AttributeNamesAreEmptyOnBrCloser() {
        HtmlTagProcessor p =
                new HtmlTagProcessor("<p data-wp-a data-x>t</p></br data-wp-b><br data-wp-c></p data-wp-d><!-- c -->");
        List<Optional<List<String>>> names = new ArrayList<>();
        names.add(p.attributeNamesIfOpener("data-wp-"));
        while (p.nextToken()) {
            names.add(p.attributeNamesIfOpener("data-wp-"));
        }
        assertThat(names)
                .containsExactly(
                        Optional.empty(),
                        Optional.of(List.of("data-wp-a")),
                        Optional.empty(),
                        Optional.empty(),
                        Optional.empty(),
                        Optional.of(List.of("data-wp-c")),
                        Optional.empty(),
                        Optional.empty());
        assertThat(at("<p>", 1).attributeNamesIfOpener("data-wp-")).contains(List.of());
    }

    @Test
    void ia50ThousandSeeksThenRefused() throws NoSuchAlgorithmException {
        for (int n : List.of(1000, 1001, 1002)) {
            HtmlTagProcessor p = new HtmlTagProcessor("<p>.</p>".repeat(n) + "<i>z</i>");
            List<String> last = new ArrayList<>();
            int k = 0;
            while (p.nextTag("p")) {
                k++;
                boolean result = p.setContentBetweenBalancedTags("X");
                if (k >= 999) {
                    last.add("#" + k + " " + result + " on " + where(p));
                }
            }
            String out = p.getUpdatedHtml();
            assertThat(out).isEqualTo("<p>X</p>".repeat(n) + "<i>z</i>");
            assertThat(p.refusedSeeks()).as("refused of %d", n).isEqualTo(n - 1000);
            String sha = HexFormat.of()
                    .formatHex(MessageDigest.getInstance("SHA-256").digest(out.getBytes(StandardCharsets.UTF_8)))
                    .substring(0, 12);
            switch (n) {
                case 1000 -> {
                    assertThat(last).containsExactly("#999 true on P", "#1000 true on P");
                    assertThat(sha).isEqualTo("66580cb265dd");
                }
                case 1001 -> {
                    assertThat(last).containsExactly("#999 true on P", "#1000 true on P", "#1001 true on /P");
                    assertThat(sha).isEqualTo("9e536d0715cc");
                }
                default -> {
                    assertThat(last)
                            .containsExactly(
                                    "#999 true on P", "#1000 true on P", "#1001 true on /P", "#1002 true on /P");
                    assertThat(sha).isEqualTo("9e31c795646c");
                }
            }
        }
        // past the limit on an empty element, the current token is read again where the closer was: the new text
        HtmlTagProcessor empty = new HtmlTagProcessor("<p></p>".repeat(1001) + "<i>z</i>");
        for (int k = 0; k < 1001; k++) {
            empty.nextTag("p");
            empty.setContentBetweenBalancedTags("X");
        }
        assertThat(where(empty)).isEqualTo("/P");
        empty.setBookmark("c");
        assertThat(empty.bookmarkSpan("c")).contains(new HtmlSpan(8003, 4));
        assertThat(empty.getUpdatedHtml()).endsWith("</p><p>X</p><i>z</i>");
        assertThat(where(empty)).isEqualTo("#text");
        assertThat(empty.bookmarkSpan("c")).contains(new HtmlSpan(8004, 4));
        assertThat(empty.nextToken()).isTrue();
        assertThat(where(empty)).isEqualTo("/P");
        // a caller's refused seek counts too: the 1,001st of the recorded case t5-seeks
        HtmlTagProcessor seeks = new HtmlTagProcessor("<a><b>");
        seeks.nextTag();
        seeks.setBookmark("a");
        seeks.nextTag();
        seeks.setBookmark("b");
        for (int i = 0; i < 1001; i++) {
            assertThat(seeks.seek(i % 2 == 0 ? "a" : "b")).isEqualTo(i < 1000);
        }
        assertThat(seeks.refusedSeeks()).isEqualTo(1);
    }

    @Test
    void ib5RemovalKeepsWhitespace() {
        HtmlTagProcessor p = at("<p a=\"1\" b=\"2\" c>", 1);
        assertThat(p.removeAttribute("b")).isTrue();
        assertThat(p.getUpdatedHtml()).isEqualTo("<p a=\"1\"  c>");
    }

    @Test
    void textReplacementsMoveBookmarksAsWordPressDoes() {
        HtmlTagProcessor p = new HtmlTagProcessor("<a><div><i>x</i><b></b></div><s>");
        List<String> names = List.of("a", "div", "i", "ic", "b", "bc", "dc", "s");
        for (String name : names) {
            assertThat(p.nextTag(VISIT)).isTrue();
            p.setBookmark(name);
        }
        p.seek("div");
        assertThat(p.setContentBetweenBalancedTags("NEWNEW")).isTrue();
        // queued: the spans have not moved yet
        assertThat(spans(p, names)).containsExactly("0+3", "3+5", "8+3", "12+4", "16+3", "19+4", "23+6", "29+3");
        assertThat(p.getUpdatedHtml()).isEqualTo("<a><div>NEWNEW</div><s>");
        // applied: the bookmarks inside are released, except one ending where the content ends, which now points
        // into the new text
        assertThat(spans(p, names)).containsExactly("0+3", "3+5", "-", "-", "-", "10+4", "14+6", "20+3");
        assertThat(p.seek("bc")).isTrue();
        assertThat(where(p)).isEqualTo("#text");
        assertThat(p.seek("dc")).isTrue();
        assertThat(where(p)).isEqualTo("/DIV");
        HtmlTagProcessor shrink = new HtmlTagProcessor("<div><i>xxxxxxxx</i></div><s>");
        shrink.nextTag();
        shrink.setBookmark("div");
        shrink.nextTag();
        shrink.setBookmark("i");
        shrink.nextTag("s");
        shrink.setBookmark("s");
        shrink.seek("div");
        shrink.setContentBetweenBalancedTags("");
        assertThat(shrink.nextTag()).isTrue();
        assertThat(where(shrink)).isEqualTo("S");
        assertThat(spans(shrink, List.of("div", "i", "s"))).containsExactly("0+5", "-", "11+3");
        // grown: a bookmark ending where the content ends moves with the new text's length
        HtmlTagProcessor grown = new HtmlTagProcessor("<p>aa<b>x</b></p><i>");
        grown.nextTag();
        grown.setBookmark("p");
        grown.nextTag("b");
        grown.setBookmark("b");
        grown.nextTag(VISIT);
        grown.setBookmark("bc");
        grown.seek("p");
        grown.setContentBetweenBalancedTags("QQQQQQQQQQQQ<>");
        assertThat(grown.getUpdatedHtml()).isEqualTo("<p>QQQQQQQQQQQQ&lt;&gt;</p><i>");
        assertThat(grown.bookmarkSpan("b")).isEmpty();
        assertThat(grown.bookmarkSpan("bc")).contains(new HtmlSpan(19, 4));
        assertThat(grown.seek("bc")).isTrue();
        assertThat(where(grown)).isEqualTo("#text");
        assertThat(grown.nextToken()).isTrue();
        assertThat(where(grown)).isEqualTo("/P");
    }

    @Test
    void bookmarkMovedBeforeTheStartIsReleased() {
        // WordPress keeps this bookmark at start -4 (a later seek reads from a position counted from the end of the
        // document); QuarkWord releases it
        HtmlTagProcessor p = new HtmlTagProcessor("<p>aaaaaaa</p><i>");
        p.nextTag();
        p.setBookmark("p");
        p.nextToken();
        p.setBookmark("t");
        p.nextTag("i");
        p.setBookmark("i");
        p.seek("p");
        p.setContentBetweenBalancedTags("");
        assertThat(p.getUpdatedHtml()).isEqualTo("<p></p><i>");
        assertThat(p.bookmarkSpan("p")).contains(new HtmlSpan(0, 3));
        assertThat(p.bookmarkSpan("i")).contains(new HtmlSpan(7, 3));
        assertThat(p.hasBookmark("t")).isFalse();
        assertThat(p.seek("t")).isFalse();
    }

    private static List<String> spans(HtmlTagProcessor p, List<String> names) {
        List<String> out = new ArrayList<>();
        for (String name : names) {
            out.add(p.bookmarkSpan(name).map(s -> s.start() + "+" + s.length()).orElse("-"));
        }
        return out;
    }

    @Test
    void bookmarksTakenByThePrimitivesAreReleased() {
        // WordPress's answers with eight caller bookmarks; with nine or ten its primitives cannot take their own and
        // write corrupt output (README, D8), where these work the same
        String html = "<i>x</i>".repeat(10) + "<div><p>old</p></div><template>a</template>";
        for (int held : List.of(8, 9, 10)) {
            HtmlTagProcessor p = new HtmlTagProcessor(html);
            for (int i = 0; i < held; i++) {
                p.nextTag();
                assertThat(p.setBookmark("u" + i)).isTrue();
            }
            p.nextTag("div");
            assertThat(p.setContentBetweenBalancedTags("<b>&amp;"))
                    .as("held %d", held)
                    .isTrue();
            assertThat(where(p)).isEqualTo("DIV");
            assertThat(p.getUpdatedHtml())
                    .isEqualTo("<i>x</i>".repeat(10) + "<div>&lt;b&gt;&amp;</div><template>a</template>");
            p.nextTag("template");
            assertThat(p.contentBetweenBalancedTemplateTags()).contains("a");
            assertThat(where(p)).isEqualTo("/TEMPLATE");
            assertThat(p.appendContentAfterTemplateTagCloser("A")).isTrue();
            assertThat(p.getUpdatedHtml())
                    .isEqualTo("<i>x</i>".repeat(10) + "<div>&lt;b&gt;&amp;</div><template>a</template>A");
            // the caller's bookmarks are where they were, and no more can be set than before
            for (int i = 0; i < held; i++) {
                assertThat(p.bookmarkSpan("u" + i)).contains(new HtmlSpan(8 * i, 3));
            }
            for (int i = held; i < 10; i++) {
                assertThat(p.setBookmark("u" + i)).isTrue();
            }
            assertThat(p.setBookmark("u10")).isFalse();
        }
    }

    @Test
    void nullArgumentsThrow() {
        HtmlTagProcessor p = at("<template>t</template>", 1);
        assertThatThrownBy(() -> p.attributeNamesIfOpener(null))
                .isInstanceOf(NullPointerException.class)
                .hasMessage("prefix");
        assertThatThrownBy(() -> p.skipToTagCloser(null))
                .isInstanceOf(NullPointerException.class)
                .hasMessage("onDirectivesInside");
        assertThatThrownBy(() -> p.setContentBetweenBalancedTags(null))
                .isInstanceOf(NullPointerException.class)
                .hasMessage("newContent");
        assertThatThrownBy(() -> p.appendContentAfterTemplateTagCloser(null))
                .isInstanceOf(NullPointerException.class)
                .hasMessage("newContent");
        assertThat(p.getUpdatedHtml()).isEqualTo("<template>t</template>");
    }
}
