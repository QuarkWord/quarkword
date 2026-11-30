package org.quarkword.blocksrender.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * autoembed's scanner alone (CC25): which URLs it hands to the embed step and what it keeps around them. Each URL
 * found is replaced by {@code [E:url]}; the expectations are the placements of php runs of {@code WP_Embed::autoembed}
 * WordPress 7.1.3 (an unknown URL comes back as written there, so the marker shows where WordPress embedded).
 */
class AutoEmbedTest {

    private final List<String> asked = new ArrayList<>();

    private String apply(String content) {
        return AutoEmbed.apply(content, url -> {
            asked.add(url);
            return "[E:" + url + "]";
        });
    }

    @Test
    void urlsAloneOnTheirLine() {
        // CC-G123, CC-G126, CC-G157
        assertThat(apply("Intro\n\nhttps://a.example/1\n\nOutro"))
                .isEqualTo("Intro\n\n[E:https://a.example/1]\n\nOutro");
        assertThat(apply("   https://a.example/2   ")).isEqualTo("   [E:https://a.example/2]   ");
        assertThat(apply("\thttps://a.example/3")).isEqualTo("\t[E:https://a.example/3]");
        // white space before the line end, CR LF, a vertical tab or form feed
        assertThat(apply("x\n  https://a.example/4  \ny")).isEqualTo("x\n  [E:https://a.example/4]  \ny");
        assertThat(apply("a\r\nhttps://a.example/5\r\nb")).isEqualTo("a\r\n[E:https://a.example/5]\r\nb");
        assertThat(apply("https://a.example/6\u000B\nz")).isEqualTo("[E:https://a.example/6]\u000B\nz");
        assertThat(apply("\f https://a.example/7\r\n\r\nB")).isEqualTo("\f [E:https://a.example/7]\r\n\r\nB");
        assertThat(apply("a\n\n  \n\thttps://a.example/8\n \n x"))
                .isEqualTo("a\n\n  \n\t[E:https://a.example/8]\n \n x");
        // CC-G159: consecutive lines; the second line starts right after the first match's line feed
        assertThat(apply("https://a.example/9\nhttps://a.example/10\n\nhttps://a.example/11"))
                .isEqualTo("[E:https://a.example/9]\n[E:https://a.example/10]\n\n[E:https://a.example/11]");
        // CC-G158: trailing punctuation belongs to the URL; any case of the scheme
        assertThat(apply("HTTPS://a.example/x.")).isEqualTo("[E:HTTPS://a.example/x.]");
        assertThat(asked).hasSize(12);
    }

    @Test
    void urlsWithCompanyStay() {
        // CC-G127, CC-G154, CC-G156
        assertThat(apply("See https://a.example/1 for more.")).isEqualTo("See https://a.example/1 for more.");
        assertThat(apply("https://a.example/2 https://a.example/3"))
                .isEqualTo("https://a.example/2 https://a.example/3");
        assertThat(apply("<b>https://a.example/4</b>")).isEqualTo("<b>https://a.example/4</b>");
        assertThat(apply("x>https://a.example/5\n")).isEqualTo("x>https://a.example/5\n");
        assertThat(apply("xhttps://a.example/6\n")).isEqualTo("xhttps://a.example/6\n");
        assertThat(apply("x\nhttps://a.example/7\"q\n")).isEqualTo("x\nhttps://a.example/7\"q\n");
        assertThat(apply("a<br />\nhttps://a.example/8<br />\nb")).isEqualTo("a<br />\nhttps://a.example/8<br />\nb");
        assertThat(apply("<ul>\n<li>https://a.example/9</li>\n</ul>"))
                .isEqualTo("<ul>\n<li>https://a.example/9</li>\n</ul>");
        assertThat(apply("<a href=\"x\">https://a.example/10</a>")).isEqualTo("<a href=\"x\">https://a.example/10</a>");
        assertThat(apply("https:/a.example/11\nhttp://\n")).isEqualTo("https:/a.example/11\nhttp://\n");
        assertThat(asked).isEmpty();
    }

    @Test
    void urlsAloneInAParagraph() {
        // CC-G128, CC-G154
        assertThat(apply("<p>https://a.example/1</p>")).isEqualTo("<p>[E:https://a.example/1]</p>");
        assertThat(apply("<p class=\"x\">  https://a.example/2  </p> x"))
                .isEqualTo("<p class=\"x\">  [E:https://a.example/2]  </p> x");
        assertThat(apply("<P>https://a.example/3</P>")).isEqualTo("<P>[E:https://a.example/3]</P>");
        assertThat(apply("x <p>https://a.example/4</p> <P >https://a.example/5</p  >"))
                .isEqualTo("x <p>[E:https://a.example/4]</p> <P >https://a.example/5</p  >");
        // a tab after "<p" or another element does not count
        assertThat(apply("<p\tclass=\"x\">https://a.example/6</p>"))
                .isEqualTo("<p\tclass=\"x\">https://a.example/6</p>");
        assertThat(apply("<pre>https://a.example/7</pre>")).isEqualTo("<pre>https://a.example/7</pre>");
        // the paragraph pass reads the line pass's output: an embedded line is not seen again (an unknown URL, kept
        // as written, is; with a post that second lookup is a cache hit)
        assertThat(apply("<p>\nhttps://a.example/8\n</p>")).isEqualTo("<p>\n[E:https://a.example/8]\n</p>");
        List<String> plain = new ArrayList<>();
        assertThat(AutoEmbed.apply("<p>\nhttps://a.example/8\n</p>", url -> {
                    plain.add(url);
                    return url;
                }))
                .isEqualTo("<p>\nhttps://a.example/8\n</p>");
        assertThat(plain).containsExactly("https://a.example/8", "https://a.example/8");
        assertThat(apply("<p>https://a.example/9</p>\n<p>https://a.example/10</p>"))
                .isEqualTo("<p>[E:https://a.example/9]</p>\n<p>[E:https://a.example/10]</p>");
    }

    @Test
    void lineFeedsInsideMarkupAreHidden() {
        // CC-G129: the line feed inside the tag cannot end a line
        assertThat(apply("<div\nclass=\"a\">\nhttps://a.example/1\n</div>"))
                .isEqualTo("<div\nclass=\"a\">\n[E:https://a.example/1]\n</div>");
        assertThat(apply("<a\nhref=\"x\">https://a.example/2</a>\nhttps://a.example/3"))
                .isEqualTo("<a\nhref=\"x\">https://a.example/2</a>\n[E:https://a.example/3]");
        // the placeholder becomes a line feed wherever it is, with or without a URL
        assertThat(apply("no url <!-- wp-line-break --> here")).isEqualTo("no url \n here");
        assertThat(apply("x https://a.example/ <!-- wp-line-break --> here")).isEqualTo("x https://a.example/ \n here");
    }

    @Test
    void theCandidateTest() {
        assertThat(AutoEmbed.hasCandidate("https://x")).isTrue();
        assertThat(AutoEmbed.hasCandidate("a\thttp://x")).isTrue();
        assertThat(AutoEmbed.hasCandidate("<b>HTTP://x")).isTrue();
        assertThat(AutoEmbed.hasCandidate("ahttp://x")).isFalse();
        assertThat(AutoEmbed.hasCandidate("http:/x")).isFalse();
    }
}
