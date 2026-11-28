package org.quarkword.lib.wphtml;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** The three README examples, exactly as printed there, with their outputs. */
class ReadmeExampleTest {

    // README "Block supports: class and style on the first tag"
    static String blockSupport(String html) {
        var p = new HtmlTagProcessor(html);
        if (p.nextTag()) {
            p.addClass("wp-container-1");
            p.setAttribute("style", "gap:24px");
        }
        return p.getUpdatedHtml();
    }

    // README "Media-text: bookmark the last match and seek back"
    static String mediaText(String html) {
        var p = new HtmlTagProcessor(html);
        while (p.nextTag(TagQuery.tag("figure").withClassName("m"))) {
            p.setBookmark("last");
        }
        if (p.hasBookmark("last") && p.seek("last")) {
            p.setAttribute("style", "grid-column:2");
            p.removeAttribute("id");
        }
        return p.getUpdatedHtml();
    }

    // README "Copying every attribute of one tag onto another"
    static String copy(String source, String target) {
        var from = new HtmlTagProcessor(source);
        from.nextTag("img");
        var to = new HtmlTagProcessor(target);
        to.nextTag("img");
        for (String name : from.getAttributeNamesWithPrefix("")) {
            String value = from.getAttribute(name);
            if (value != null) {
                to.setAttribute(name, value);
            } else if (from.hasAttribute(name)) {
                to.setAttribute(name, true);
            }
        }
        return to.getUpdatedHtml();
    }

    @Test
    void blockSupportExample() {
        assertThat(blockSupport("<div class=\"wp-block-group\"><p>x</p></div>"))
                .isEqualTo("<div style=\"gap:24px\" class=\"wp-block-group wp-container-1\"><p>x</p></div>");
        assertThat(blockSupport("no tags")).isEqualTo("no tags");
    }

    @Test
    void mediaTextExample() {
        assertThat(mediaText("<figure class=\"m\" id=\"a\"><img src=\"a.png\"></figure>"
                        + "<figure class=\"m\" id=\"b\"><img src=\"b.png\"></figure><figure class=\"n\"></figure>"))
                .isEqualTo("<figure class=\"m\" id=\"a\"><img src=\"a.png\"></figure>"
                        + "<figure style=\"grid-column:2\" class=\"m\" ><img src=\"b.png\"></figure>"
                        + "<figure class=\"n\"></figure>");
    }

    @Test
    void copyExample() {
        assertThat(copy(
                        "<img src=\"javascript:alert(1)\" alt=\"A &amp; B\" loading=lazy hidden SRC=\"x\" title='a\"b'>",
                        "<figure><img></figure>"))
                .isEqualTo("<figure><img alt=\"A &amp; B\" hidden loading=\"lazy\" title=\"a&quot;b\"></figure>");
    }

    // README "Behavior worth knowing": the values quoted there
    @Test
    void quotedBehavior() {
        var a = new HtmlTagProcessor("<a href=\"x\">");
        a.nextTag();
        assertThat(a.setAttribute("href", "javascript:alert(1)")).isFalse();
        assertThat(a.getUpdatedHtml()).isEqualTo("<a href=\"x\">");
        assertThat(a.setAttribute("title", "&amp;")).isTrue();
        assertThat(a.getUpdatedHtml()).isEqualTo("<a title=\"&amp;amp;\" href=\"x\">");
        assertThat(a.getAttribute("title")).isEqualTo("&amp;");
        assertThat(a.setAttribute("href", "e.com/a?b=1&c='x'")).isTrue();
        assertThat(a.getUpdatedHtml())
                .isEqualTo("<a title=\"&amp;amp;\" href=\"http://e.com/a?b=1&#038;c=&#039;x&#039;\">");

        var order = new HtmlTagProcessor("<div id=1>");
        order.nextTag();
        order.setAttribute("Zed", "1");
        order.setAttribute("alt", "2");
        order.setAttribute("data-x", "3");
        order.setAttribute("data-x-y", "4");
        order.setAttribute("hidden", true);
        assertThat(order.getUpdatedHtml())
                .isEqualTo("<div Zed=\"1\" alt=\"2\" data-x-y=\"4\" data-x=\"3\" hidden id=1>");

        var classes = new HtmlTagProcessor("<p class=\" a  b \">");
        classes.nextTag();
        classes.addClass("a");
        assertThat(classes.getUpdatedHtml()).isEqualTo("<p class=\" a  b \">");
        classes.addClass("c");
        assertThat(classes.getUpdatedHtml()).isEqualTo("<p class=\"a  b c\">");

        var duplicates = new HtmlTagProcessor("<a id=1 ID=2 x>");
        duplicates.nextTag();
        duplicates.removeAttribute("id");
        assertThat(duplicates.getUpdatedHtml()).isEqualTo("<a   x>");

        var nul = new HtmlTagProcessor("<a\u0000>");
        nul.nextTag();
        assertThat(nul.getTag()).isEqualTo("A\uFFFD");

        var span = new HtmlTagProcessor("\uD83D\uDE00<a href=x>");
        span.nextTag();
        span.setBookmark("a");
        assertThat(span.bookmarkSpan("a")).contains(new HtmlSpan(2, 10));
    }
}
