package org.quarkword.coreblocks.runtime.blocks;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.quarkword.coreblocks.runtime.Bounded;
import org.quarkword.lib.wpkses.Kses;

/**
 * The cover's text steps, each against WordPress 7.1.3's output for the same input (php runs of the cover render
 * callback, with a filter answering the oEmbed HTML): where the featured image goes, which figure the embedded video
 * replaces, the iframe's source, and the focal point's position. Hostile inputs stay within {@link Bounded}'s bound.
 */
class CoverMarkupTest {

    private static final ObjectMapper JSON = new ObjectMapper();

    private static final String INNER = "wp-block-cover__inner-container";

    private static final String YOUTUBE = "autoplay=1&mute=1&loop=1&controls=0&modestbranding=1&playsinline=1";

    private static final String VIMEO = "autoplay=1&muted=1&loop=1&background=1&controls=0&transparent=0";

    private static JsonNode json(String text) {
        try {
            return JSON.readTree(text);
        } catch (Exception e) {
            throw new IllegalArgumentException(text, e);
        }
    }

    /** The content with {@code [IMG]} where the featured image goes, or as it is. */
    private static String inserted(String content) {
        int at = CoverRenderer.innerContainer(content);
        return at < 0 ? content : content.substring(0, at) + "[IMG]" + content.substring(at);
    }

    @Test
    void featuredImageGoesBeforeTheFirstInnerContainerTagText() {
        Map<String, String> cases = new LinkedHashMap<>();
        String div = "<div class=\"" + INNER + "\">i</div>";
        cases.put(div, "[IMG]" + div);
        // the pattern reads the tag text, not the class: another attribute counts, a longer class does not
        cases.put("<div data-x=\"" + INNER + "\">i</div>", "[IMG]<div data-x=\"" + INNER + "\">i</div>");
        cases.put("<div class=\"x" + INNER + "\">i</div>", "[IMG]<div class=\"x" + INNER + "\">i</div>");
        cases.put("<div class=\"a " + INNER + "|b\">i</div>", "[IMG]<div class=\"a " + INNER + "|b\">i</div>");
        cases.put(
                "<div class=\"a\" data-x=\"" + INNER + "\">i</div>",
                "[IMG]<div class=\"a\" data-x=\"" + INNER + "\">i</div>");
        cases.put("<div\nclass=\"" + INNER + "\">i</div>", "[IMG]<div\nclass=\"" + INNER + "\">i</div>");
        cases.put("<div/class=\"" + INNER + "\">i</div>", "[IMG]<div/class=\"" + INNER + "\">i</div>");
        cases.put(div + div, "[IMG]" + div + div);
        cases.put("<div>" + INNER + "</div>" + div, "<div>" + INNER + "</div>[IMG]" + div);
        // a quoted > inside the tag text, an outer tag whose text holds the name: WordPress's own place
        cases.put(
                "<div title=\"<div class=" + INNER + " \">d</div>" + div,
                "[IMG]<div title=\"<div class=" + INNER + " \">d</div>" + div);
        cases.put(
                "<div title=\"a>b\" class=\"" + INNER + "\">i</div>",
                "<div title=\"a>b\" class=\"" + INNER + "\">i</div>");
        // in an HTML comment, as WordPress inserts it
        cases.put("<!-- <div class=\"" + INNER + "\"> -->" + div, "<!-- [IMG]<div class=\"" + INNER + "\"> -->" + div);
        // no place: upper case, other quotes or none, a longer name, another tag
        for (String none : List.of(
                "<DIV class=\"" + INNER + "\">i</DIV>",
                "<div class='" + INNER + "'>i</div>",
                "<div class=" + INNER + ">i</div>",
                "<div class=\"" + INNER + "-x\">i</div>",
                "<div class=\"" + INNER + "_x\">i</div>",
                "<div class=\"" + INNER + "x\">i</div>",
                "<divx class=\"" + INNER + "\">i</divx>",
                "<p class=\"" + INNER + "\">i</p>",
                "<p>x</p>",
                "")) {
            cases.put(none, none);
        }
        cases.forEach(
                (content, expected) -> assertThat(inserted(content)).as(content).isEqualTo(expected));
    }

    @Test
    void featuredImageIsNeverWrittenInsideAnotherTagOrSpecialText() {
        String div = "<div class=\"" + INNER + "\">i</div>";
        // WordPress inserts at the first match: inside the script, the textarea, the bogus comment and the attribute
        for (String before : List.of(
                "<script>var a='<div class=\"" + INNER + "\">';</script>",
                "<textarea><div class=\"" + INNER + "\">x</div></textarea>",
                "<!x <div class=\"" + INNER + "\"> >",
                "<p title=\"<div class=" + INNER + " \">\">d</p>")) {
            assertThat(inserted(before + div)).as(before).isEqualTo(before + "[IMG]" + div);
            assertThat(inserted(before)).as(before).isEqualTo(before);
        }
    }

    /** The content with {@code [D]} in place of the figure the embedded video replaces, or as it is. */
    private static String replaced(String content) {
        int[] figure = CoverEmbed.figure(content);
        return figure == null ? content : content.substring(0, figure[0]) + "[D]" + content.substring(figure[1]);
    }

    @Test
    void embedReplacesWordPresssFigure() {
        String real = "<figure class=\"wp-block-embed\">u</figure>";
        Map<String, String> cases = new LinkedHashMap<>();
        cases.put(real, "[D]");
        cases.put("<figure id=\"i\" class=\"a wp-block-embed\">u</figure>", "[D]");
        cases.put("<FIGURE class=\"wp-block-embed\">u</FIGURE>", "[D]");
        cases.put("<figure CLASS=\"wp-block-embed\">u</figure>", "[D]");
        cases.put("<figure class=\"wp-block-embed\">u</FIGURE>", "[D]");
        cases.put("<figure class=wp-block-embed>u</figure>", "[D]");
        cases.put("<figure\tclass=\"wp-block-embed\">u</figure>", "[D]");
        cases.put("<figure\nclass=\"wp-block-embed\">\nu\n</figure>", "[D]");
        cases.put("<figure class=\"wp-block-embed\" title=\"a>b\">u</figure>", "[D]");
        cases.put("<figure class=\"wp-block-embed\" data-a='>'>u</figure>", "[D]");
        cases.put("<figure class=\"wp-block-embed\">u</figurex></figure>", "[D]");
        cases.put("<figure class=\"wp-block-embed\">u</ figure></figure>", "[D]");
        cases.put("<figure class=\"wp-block-embed\"><figure>in</figure>tail</figure>after", "[D]tail</figure>after");
        cases.put("<figure class=\"wp-block-embed\">a<p>b</p></figure>", "[D]");
        cases.put("<figure class=\"other\">o</figure>" + real + real, "<figure class=\"other\">o</figure>[D]" + real);
        cases.put("<p>wp-block-embed</p>" + real, "<p>wp-block-embed</p>[D]");
        // the pattern reads the tag text: the first figure whose text holds the word, in any case
        cases.put("<figure data-x=\"wp-block-embed\">a</figure>" + real, "[D]" + real);
        cases.put("<figure class=\"WP-BLOCK-EMBED\">a</figure>" + real, "[D]" + real);
        cases.put("<figure class=\"wp-block-embed-x\">a</figure>" + real, "[D]" + real);
        cases.put("<figure class=\"a-wp-block-embed\">a</figure>" + real, "[D]" + real);
        cases.put("<figure title=\"wp-block-embed\" class=\"other\">a</figure>" + real, "[D]" + real);
        cases.put(
                "<figure class=\"wp-block-embedded\">a</figure>" + real,
                "<figure class=\"wp-block-embedded\">a</figure>[D]");
        cases.put(
                "<figure class=\"xwp-block-embed\">a</figure>" + real,
                "<figure class=\"xwp-block-embed\">a</figure>[D]");
        cases.put(
                "<figure class=\"wp-block-embed_x\">a</figure>" + real,
                "<figure class=\"wp-block-embed_x\">a</figure>[D]");
        cases.put(
                "<figurex data=\"wp-block-embed\">a</figure>" + real, "<figurex data=\"wp-block-embed\">a</figure>[D]");
        cases.put(
                "<figure class=\"a\">wp-block-embed</figure>" + real, "<figure class=\"a\">wp-block-embed</figure>[D]");
        cases.put(
                "<figure title=\"a>b\" class=\"wp-block-embed\">u</figure><figure class=\"z wp-block-embed\">v</figure>",
                "<figure title=\"a>b\" class=\"wp-block-embed\">u</figure>[D]");
        // inside one HTML comment, as WordPress replaces it
        cases.put("<!-- <figure class=\"wp-block-embed\">x</figure> -->" + real, "<!-- [D] -->" + real);
        // none: no white space after the name, no word, no closing tag
        for (String none : List.of(
                "<figure/class=\"wp-block-embed\">u</figure>",
                "<figurewp-block-embed>u</figure>",
                "<figure title=\"a>b\" class=\"wp-block-embed\">u</figure>",
                "<figure class=\"wp-block-embed\">u",
                "<figure class=\"wp-block-embed\" >u</figure >",
                "<figure>u</figure>",
                "")) {
            cases.put(none, none);
        }
        cases.forEach(
                (content, expected) -> assertThat(replaced(content)).as(content).isEqualTo(expected));
    }

    @Test
    void embedFigureIsNeverReplacedAcrossOtherMarkup() {
        String real = "<figure class=\"wp-block-embed\">u</figure>";
        // WordPress replaces inside the attribute and the script, and up to a closing tag inside a comment
        assertThat(replaced("<p title=\"<figure class=wp-block-embed>x</figure>\">d</p>" + real))
                .isEqualTo("<p title=\"<figure class=wp-block-embed>x</figure>\">d</p>[D]");
        assertThat(replaced("<script>x=\"<figure class=wp-block-embed>a</figure>\"</script>" + real))
                .isEqualTo("<script>x=\"<figure class=wp-block-embed>a</figure>\"</script>[D]");
        assertThat(replaced("<figure class=\"wp-block-embed\">u<!-- </figure> --></figure>"))
                .isEqualTo("<figure class=\"wp-block-embed\">u<!-- </figure> --></figure>");
        assertThat(replaced("<!-- <figure class=\"wp-block-embed\"> --><p>x</p><!-- </figure> -->"))
                .isEqualTo("<!-- <figure class=\"wp-block-embed\"> --><p>x</p><!-- </figure> -->");
    }

    @Test
    void srcIsTheFirstQuotedSourceText() {
        assertThat(CoverEmbed.src("<iframe data-src=\"https://x.test/d?a=1\" src=\"https://y.test/\"></iframe>"))
                .isEqualTo("https://x.test/d?a=1");
        assertThat(CoverEmbed.src("<iframe src='https://y.test/a'></iframe>")).isEqualTo("https://y.test/a");
        assertThat(CoverEmbed.src("<iframe src=\"https://y.test/a'></iframe>")).isEqualTo("https://y.test/a");
        assertThat(CoverEmbed.src("<iframe src=\"http://x.test/<a>'b'?c=1\"></iframe>"))
                .isEqualTo("http://x.test/<a>");
        assertThat(CoverEmbed.src("<iframe src=\"\" src=\"x\"></iframe>")).isEqualTo("x");
        for (String none : List.of(
                "<iframe SRC=\"https://youtu.be/q\"></iframe>",
                "<iframe></iframe>",
                "<iframe src=\"\"></iframe>",
                "<iframe src  =  \"https://example.com/v\"></iframe>",
                "just text",
                "")) {
            assertThat(CoverEmbed.src(none)).as(none).isNull();
        }
    }

    /** The iframe source WordPress writes for an oEmbed {@code src}: the background URL, escaped. */
    private static String iframe(String src) {
        return Kses.wordPress().escUrl(CoverEmbed.background(src));
    }

    @Test
    void sourceGetsTheProvidersBackgroundParameters() {
        Map<String, String> cases = new LinkedHashMap<>();
        cases.put(
                "https://www.youtube.com/embed/dQw4w9WgXcQ?feature=oembed",
                "https://www.youtube.com/embed/dQw4w9WgXcQ?feature=oembed&" + YOUTUBE + "&playlist=dQw4w9WgXcQ");
        cases.put(
                "https://player.vimeo.com/video/76979871?h=8272103f6e&amp;dnt=1&app_id=1",
                "https://player.vimeo.com/video/76979871?h=8272103f6e&amp%3Bdnt=1&app_id=1&" + VIMEO);
        cases.put("//www.youtube.com/embed/abc", "");
        cases.put("https://www.youtube.com/embed/abc/?x=1", "https://www.youtube.com/embed/abc/?x=1&" + YOUTUBE);
        cases.put("https://www.youtube.com/embed/0", "https://www.youtube.com/embed/0?" + YOUTUBE);
        cases.put("https://www.youtube.com", "https://www.youtube.com?" + YOUTUBE);
        cases.put("https://www.youtube.com/", "https://www.youtube.com/?" + YOUTUBE);
        cases.put(
                "https://videopress.com/embed/abc?hd=1",
                "https://videopress.com/embed/abc?hd=1&autoplay=1&loop=1&muted=1");
        cases.put("https://wordpress.tv/x/?a=b", "https://wordpress.tv/x/?a=b&autoplay=1&loop=1&muted=1");
        cases.put("https://example.com/v?a=1&amp;b=2", "https://example.com/v?a=1&amp%3Bb=2");
        cases.put("https://example.com/v?a=1&#038;b=2", "https://example.com/v?a=1");
        cases.put("https://example.com/v", "https://example.com/v");
        cases.put("https://example.com/v?", "https://example.com/v");
        cases.put(
                "https://user:pw@www.youtube.com:8443/embed/abc?x=1#frag",
                "https://www.youtube.com/embed/abc?x=1&" + YOUTUBE + "&playlist=abc");
        cases.put("javascript://www.youtube.com/%0aalert(1)", "");
        cases.put(
                "https://www.YouTube.com/embed/abc?autoplay=0&mute=0",
                "https://www.YouTube.com/embed/abc?" + YOUTUBE + "&playlist=abc");
        cases.put(
                "https://www.youtube.com/embed/abc?playlist=zzz&autoplay=0",
                "https://www.youtube.com/embed/abc?playlist=abc&" + YOUTUBE);
        cases.put(
                "HTTPS://WWW.YOUTUBE.COM/EMBED/ABC", "https://WWW.YOUTUBE.COM/EMBED/ABC?" + YOUTUBE + "&playlist=ABC");
        cases.put(
                "https://vimeo.com/1?muted=0",
                "https://vimeo.com/1?muted=1&autoplay=1&loop=1&background=1&controls=0&transparent=0");
        cases.put(
                "https://player.vimeo.com/video/1?a[]=1&a[]=2&b[x]=y&c=hello world&d=%20e",
                "https://player.vimeo.com/video/1?a%5B0%5D=1&a%5B1%5D=2&b%5Bx%5D=y&c=hello+world&d=+e&" + VIMEO);
        cases.put("http://x.test/<a>", "http://x.test/a");
        cases.put(
                "https://example.com/youtube.com/v?x",
                "https://example.com/youtube.com/v?x=&" + YOUTUBE + "&playlist=v");
        cases.put("mailto:x@youtube.com", "mailto:x@youtube.com");
        cases.put(
                "https://www.youtube.com/embed/abc?=1&&x",
                "https://www.youtube.com/embed/abc?x=&" + YOUTUBE + "&playlist=abc");
        cases.put("/relative/youtube.com/x", "/relative/youtube.com/x");
        cases.put(
                "https://www.youtube.com/embed/a%20b?x=%2B",
                "https://www.youtube.com/embed/a%20b?x=%2B&" + YOUTUBE + "&playlist=a%2520b");
        cases.put("http:///x", "http:///x");
        cases.put("https://:80/youtube.com", "https://:80/youtube.com");
        cases.put("https://e.test:99999/v?x=1", "https://e.test:99999/v?x=1");
        cases.put("https://e.test/v?a=%ZZ&b=%41", "https://e.test/v?a=%25ZZ&b=A");
        cases.put("https://e.test/v?a.b=1&c d=2", "https://e.test/v?a_b=1&c_d=2");
        cases.put("x", "http://x");
        cases.put(
                "https://videopress.com/v/youtube.com",
                "https://videopress.com/v/youtube.com?" + YOUTUBE + "&playlist=youtube.com");
        cases.put("https://videopress.com/vimeo.com/x", "https://videopress.com/vimeo.com/x?" + VIMEO);
        cases.put("https://vimeo.com/youtu.be/x", "https://vimeo.com/youtu.be/x?" + YOUTUBE + "&playlist=x");
        cases.put("https://wordpress.tv/vimeo.com", "https://wordpress.tv/vimeo.com?" + VIMEO);
        cases.put("https://e.test/v$0x\\1\\\\2{a}", "https://e.test/v$0x12a");
        cases.put("https://e.test/\u00e9/x?q=\u00e9&r=a+b", "https://e.test/\u00e9/x?q=%C3%A9&r=a+b");
        cases.put(
                "https://www.youtube.com/embed/\u00e9",
                "https://www.youtube.com/embed/\u00e9?" + YOUTUBE + "&playlist=%C3%A9");
        cases.put("https://ex\u00e4mple.com/v?x=1", "https://ex\u00e4mple.com/v?x=1");
        cases.put("https://e.test/a b?c=d e", "https://e.test/a%20b?c=d+e");
        cases.put(
                "https://www.youtube.com/embed/x?a=1&",
                "https://www.youtube.com/embed/x?a=1&" + YOUTUBE + "&playlist=x");
        cases.put("https://e.test/v?a=1&a=2&b[]=1&b=3", "https://e.test/v?a=2&b=3");
        cases.put("https://e.test/v?0=a&1[2]=b&x[]=1&x[]=2", "https://e.test/v?0=a&1%5B2%5D=b&x%5B0%5D=1&x%5B1%5D=2");
        cases.put("https://0/embed/x?a=1", "https://0/embed/x?a=1");
        cases.put("HTTPS://e.test/V?A=1", "https://e.test/V?A=1");
        cases.put("//e.test/v?a=1", "");
        cases.forEach((src, expected) -> assertThat(iframe(src)).as(src).isEqualTo(expected.replace("&", "&#038;")));
    }

    @Test
    void focalPointAsPhpComputesIt() {
        Map<String, String> cases = new LinkedHashMap<>();
        cases.put("{\"x\":0.333,\"y\":0.7}", "33% 70%");
        cases.put("{\"x\":0.25,\"y\":1}", "25% 100%");
        cases.put("{\"x\":0.5}", "50% 0%");
        cases.put("{\"y\":0.5}", "0% 50%");
        cases.put("{}", "0% 0%");
        cases.put("[]", "0% 0%");
        cases.put("[0.5,0.5]", "0% 0%");
        cases.put("{\"x\":\"0.5\",\"y\":\" 0.25\"}", "50% 25%");
        cases.put("{\"x\":\"1abc\",\"y\":0.5}", "100% 50%");
        cases.put("{\"x\":true,\"y\":null}", "100% 0%");
        cases.put("{\"x\":false,\"y\":0.5}", "0% 50%");
        cases.put("{\"x\":0.125,\"y\":0.135}", "13% 14%");
        cases.put("{\"x\":-0.005,\"y\":-0.001}", "-1% -0%");
        cases.put("{\"x\":1e20,\"y\":0.5}", "1.0E+22% 50%");
        cases.put("{\"x\":0.0001,\"y\":1.5}", "0% 150%");
        cases.put("{\"x\":\"0.5 \",\"y\":\"1e-1\"}", "50% 10%");
        cases.put("{\"x\":\"0x1A\",\"y\":0.5}", "0% 50%");
        cases.put("{\"x\":\"9999999999999999999999\",\"y\":0.5}", "1.0E+24% 50%");
        cases.put("{\"x\":0.5,\"y\":0.5,\"z\":\"<x>\"}", "50% 50%");
        cases.put("{\"x\":0.3333333,\"y\":0.66666}", "33% 67%");
        cases.put("{\"x\":0.005,\"y\":0.015}", "1% 2%");
        cases.put("{\"x\":0.025,\"y\":0.045}", "3% 5%");
        cases.put("{\"x\":1.005,\"y\":2.675}", "100% 268%");
        cases.put("{\"x\":0.285,\"y\":0.575}", "28% 57%");
        cases.put("{\"x\":1e400,\"y\":-1e400}", "INF% -INF%");
        cases.put("{\"x\":12345678901234567,\"y\":0.5}", "1.2345678901235E+18% 50%");
        cases.put("{\"x\":\"+.5\",\"y\":\"-.5e1\"}", "50% -500%");
        cases.put("{\"x\":\"1e\",\"y\":\"\\n2\"}", "100% 200%");
        cases.forEach((focal, expected) ->
                assertThat(CoverRenderer.focalPosition(json(focal))).as(focal).hasValue(expected));
        // WordPress stops with a TypeError on these: no focal point
        for (String fatal : List.of(
                "{\"x\":\"a\",\"y\":1}",
                "{\"x\":[1],\"y\":0.5}",
                "{\"x\":{\"a\":1},\"y\":0.5}",
                "{\"x\":0.5,\"y\":\"a\"}",
                "{\"x\":\"\",\"y\":0.5}",
                "{\"x\":\" \",\"y\":0.5}",
                "{\"x\":\"  \",\"y\":0}")) {
            assertThat(CoverRenderer.focalPosition(json(fatal))).as(fatal).isEmpty();
        }
        assertThat(CoverRenderer.focalPosition(null)).isEmpty();
        assertThat(CoverRenderer.focalPosition(json("\"abc\""))).isEmpty();
        assertThat(CoverRenderer.round(0.49999999999999994)).isEqualTo(0.0);
        assertThat(CoverRenderer.round(4503599627370495.5)).isEqualTo(4503599627370496.0);
        assertThat(CoverRenderer.round(-2.5)).isEqualTo(-3.0);
    }

    @Test
    void hostileContentStaysBounded() {
        int count = 100_000;
        String div = "<div class=\"" + INNER + "\">";
        Map<String, String> inputs = new LinkedHashMap<>();
        inputs.put("unclosed div starts", "<div ".repeat(count));
        inputs.put("div starts before one close", "<div x".repeat(count) + ">");
        inputs.put("names without a following space", ("<div class=\"" + INNER + "x").repeat(count) + ">");
        inputs.put("names in scripts", ("<script>" + div + "</script>").repeat(count / 10));
        inputs.put("megabyte attribute", "<div title=\"" + "a".repeat(1 << 20) + "\">");
        inputs.put("nested containers", div.repeat(500) + "</div>".repeat(500));
        inputs.put("figure starts", "<figure ".repeat(count));
        inputs.put("figures without a close", "<figure class=\"wp-block-embed\">".repeat(count));
        inputs.put("figure words", ("<figure x wp-block-embedx").repeat(count) + ">");
        inputs.put("figures in comments", "<!-- <figure class=\"wp-block-embed\"> -->".repeat(count) + "</figure>");
        inputs.put("figures in attributes", "<p title=\"<figure class=wp-block-embed>\">".repeat(count) + "</figure>");
        inputs.forEach((label, content) -> {
            Bounded.bounded(
                    label + " (inner container)", content.length(), () -> CoverRenderer.innerContainer(content));
            Bounded.bounded(label + " (figure)", content.length(), () -> CoverEmbed.figure(content));
            Bounded.bounded(label + " (src)", content.length(), () -> CoverEmbed.src(content));
        });
        String query = "a[]=1&".repeat(count);
        Bounded.bounded(
                "long query", query.length(), () -> CoverEmbed.background("https://www.youtube.com/v?" + query));
        String deep = "a" + "[x]".repeat(500) + "=1";
        assertThat(CoverEmbed.background("https://e.test/v?" + deep)).isEqualTo("https://e.test/v");
    }
}
