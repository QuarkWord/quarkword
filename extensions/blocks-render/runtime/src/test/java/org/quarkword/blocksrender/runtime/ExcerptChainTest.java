package org.quarkword.blocksrender.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.quarkword.blocksrender.runtime.chain.ExcerptAutopFilter;
import org.quarkword.blocksrender.runtime.chain.ExcerptConvertCharsFilter;
import org.quarkword.blocksrender.runtime.chain.ExcerptInsecureHomeUrlFilter;
import org.quarkword.blocksrender.runtime.chain.ExcerptSmiliesFilter;
import org.quarkword.blocksrender.runtime.chain.ExcerptTexturizeFilter;
import org.quarkword.blocksrender.runtime.chain.ExcerptUnautopFilter;
import org.quarkword.blocksrender.runtime.chain.TitleCapitalPFilter;
import org.quarkword.blocksrender.runtime.chain.TitleConvertCharsFilter;
import org.quarkword.blocksrender.runtime.chain.TitleTexturizeFilter;
import org.quarkword.blocksrender.runtime.chain.TitleTrimFilter;
import org.quarkword.core.WordPressPriority;

/**
 * The {@code the_title}, {@code get_the_excerpt} and {@code the_excerpt} chains against WordPress 7.1.3's answers
 * (FT[187]–FT[191], FT-G169–G178, CC1) and php runs on the module's boot (the parity cases {@code t8-*} repeat every
 * input here).
 */
class ExcerptChainTest {

    private final TestExcerpts excerpts = TestExcerpts.standard();

    @Test
    void beanOrderIsWordPressOrder() {
        assertThat(excerpts.theTitleBeans().stream().map(b -> b.getClass().getSimpleName()))
                .containsExactly(
                        "TitleTexturizeFilter", "TitleConvertCharsFilter", "TitleTrimFilter", "TitleCapitalPFilter");
        assertThat(excerpts.theExcerptBeans().stream().map(b -> b.getClass().getSimpleName()))
                .containsExactly(
                        "ExcerptTexturizeFilter",
                        "ExcerptSmiliesFilter",
                        "ExcerptConvertCharsFilter",
                        "ExcerptAutopFilter",
                        "ExcerptUnautopFilter",
                        // Task 13
                        "ExcerptInsecureHomeUrlFilter");
        assertThat(excerpts.getExcerptBeans().stream().map(b -> b.getClass().getSimpleName()))
                .containsExactly("TrimExcerptFilter");
        Map<Class<?>, int[]> wordPress = Map.ofEntries(
                Map.entry(TitleTexturizeFilter.class, new int[] {10, 0}),
                Map.entry(TitleConvertCharsFilter.class, new int[] {10, 1}),
                Map.entry(TitleTrimFilter.class, new int[] {10, 2}),
                Map.entry(TitleCapitalPFilter.class, new int[] {11, 0}),
                Map.entry(ExcerptTexturizeFilter.class, new int[] {10, 0}),
                Map.entry(ExcerptSmiliesFilter.class, new int[] {10, 1}),
                Map.entry(ExcerptConvertCharsFilter.class, new int[] {10, 2}),
                Map.entry(ExcerptAutopFilter.class, new int[] {10, 3}),
                Map.entry(ExcerptUnautopFilter.class, new int[] {10, 4}),
                Map.entry(ExcerptInsecureHomeUrlFilter.class, new int[] {10, 5}),
                Map.entry(TrimExcerptFilter.class, new int[] {10, 0}));
        wordPress.forEach((type, p) -> {
            Object bean =
                    List.of(excerpts.theTitleBeans(), excerpts.theExcerptBeans(), excerpts.getExcerptBeans()).stream()
                            .flatMap(List::stream)
                            .filter(type::isInstance)
                            .findFirst()
                            .orElseThrow();
            assertThat(TestExcerpts.priority(bean))
                    .as("%s at WordPress priority %d.%d", type.getSimpleName(), p[0], p[1])
                    .isEqualTo(WordPressPriority.of(p[0], p[1]));
        });
    }

    // --- the title chain (FT50, FT-G169–G174) -------------------------------------------------------------------

    @Test
    void titleChain() {
        assertThat(excerpts.title("p02 it's a")).isEqualTo("p02 it&#8217;s a");
        assertThat(excerpts.title(" Wordpress ")).isEqualTo("WordPress");
        assertThat(excerpts.title("  \"Wordpress\" & Wordpress's -- tips  "))
                .isEqualTo("&#8220;WordPress&#8221; &#038; WordPress&#8217;s &#8212; tips");
        assertThat(excerpts.title("MyWordpressSite")).isEqualTo("MyWordPressSite");
        assertThat(excerpts.title("R&D &amp; Q&#038;A")).isEqualTo("R&#038;D &amp; Q&#038;A");
        assertThat(excerpts.title("\tx\u000B\u0000")).isEqualTo("x");
        // the prefixes a caller adds for protected and private posts go through the same chain
        assertThat(excerpts.title("Protected: \"Wordpress\"")).isEqualTo("Protected: &#8220;WordPress&#8221;");
        assertThat(excerpts.title("Private: it's")).isEqualTo("Private: it&#8217;s");
        // registered shortcode tags are left alone by wptexturize and never expanded
        assertThat(excerpts.title("[u] \"x\"")).isEqualTo("[u] &#8220;x&#8221;");
        assertThat(excerpts.title("a [gallery] b")).isEqualTo("a [gallery] b");
        assertThat(excerpts.title("<b>bold</b> -- x")).isEqualTo("<b>bold</b> &#8212; x");
    }

    // --- the excerpt chains (FT42–FT46, FT49) --------------------------------------------------------------------

    @Test
    void manualExcerptThroughTheExcerptChain() {
        // FT[187]
        String manual = "It's \"great\" :) & more -- yes";
        assertThat(excerpts.getTheExcerpt(manual, TestExcerpts.Ctx.of("content ignored", manual)))
                .isEqualTo(manual);
        assertThat(excerpts.rendered(manual, TestExcerpts.Ctx.of("content ignored", manual)))
                .isEqualTo("<p>It&#8217;s &#8220;great&#8221; 🙂 &#038; more &#8212; yes</p>\n");
    }

    @Test
    void manualExcerptIsUntouchedByTrim() {
        TestExcerpts.Ctx ctx = TestExcerpts.Ctx.of("<p>long content</p>", "x");
        assertThat(excerpts.getTheExcerpt("a\n\nb \"c\" [u] <b>d</b> " + "w ".repeat(70), ctx))
                .isEqualTo("a\n\nb \"c\" [u] <b>d</b> " + "w ".repeat(70));
        // whitespace-only is blank after PHP's trim and is generated; a form feed is not trimmed and is manual
        assertThat(excerpts.getTheExcerpt(" \n\t ", TestExcerpts.Ctx.of("content", " \n\t ")))
                .isEqualTo("content");
        assertThat(excerpts.getTheExcerpt("\f", TestExcerpts.Ctx.of("content", "\f")))
                .isEqualTo("\f");
        assertThat(excerpts.rendered("\f", TestExcerpts.Ctx.of("content", "\f")))
                .isEqualTo("<br />\n");
        assertThat(excerpts.getTheExcerpt("0", TestExcerpts.Ctx.of("content", "0")))
                .isEqualTo("0");
    }

    @Test
    void generatedExcerptFromClassicContent() {
        String content = "<p>Hello <b>world</b> it's a test of the excerpt length setting today</p>";
        // FT[188]
        assertThat(excerpts.getTheExcerpt("", TestExcerpts.Ctx.of(content, "")))
                .isEqualTo("Hello world it&#8217;s a test of the excerpt length setting today");
        assertThat(excerpts.rendered("", TestExcerpts.Ctx.of(content, "")))
                .isEqualTo("<p>Hello world it&#8217;s a test of the excerpt length setting today</p>\n");
        // FT[189]
        assertThat(excerpts.rendered("", TestExcerpts.Ctx.of(content, "", 10)))
                .isEqualTo("<p>Hello world it&#8217;s a test of the excerpt length setting [&hellip;]</p>\n");
        // FT[191]
        assertThat(excerpts.rendered(
                        "",
                        TestExcerpts.Ctx.of(
                                "a<sup data-fn=\"abc\" class=\"fn\"><a href=\"#abc\" id=\"abc-link\">1</a></sup> b",
                                "")))
                .isEqualTo("<p>a b</p>\n");
        // 55 words exactly, then one more
        String fiftyFive = String.join(
                " ", IntStream.rangeClosed(1, 55).mapToObj(Integer::toString).toList());
        assertThat(excerpts.getTheExcerpt("", TestExcerpts.Ctx.of(fiftyFive, "")))
                .isEqualTo(fiftyFive);
        assertThat(excerpts.getTheExcerpt("", TestExcerpts.Ctx.of(fiftyFive + " 56", "")))
                .isEqualTo(fiftyFive + " [&hellip;]");
        // entities and texturize inside the generated text, ]]> escaped
        assertThat(excerpts.getTheExcerpt("", TestExcerpts.Ctx.of("a & b &amp; c \"d\" -- e...", "")))
                .isEqualTo("a &#038; b &amp; c &#8220;d&#8221; &#8212; e&#8230;");
        assertThat(excerpts.getTheExcerpt("", TestExcerpts.Ctx.of("a ]]> b <![CDATA[x]]> c", "")))
                .isEqualTo("a ]]&gt; b");
        assertThat(excerpts.rendered("", TestExcerpts.Ctx.of("", ""))).isEmpty();
    }

    @Test
    void shortcodesAreStrippedFromGeneratedExcerpts() {
        // FT[190]: strip_shortcodes itself
        assertThat(excerpts.chain().shortcodes().shortcodes().strip("[[gallery]] [foo] [caption]text[/caption] after"))
                .isEqualTo("[gallery] [foo]  after");
        // through the chain: the registered u and qt are stripped, the unregistered foo stays, the escaped form
        // loses its brackets and is then expanded by do_shortcode
        assertThat(excerpts.getTheExcerpt("", TestExcerpts.Ctx.of("[[u]] [foo] [qt]text[/qt] after [u p=2]", "")))
                .isEqualTo("http://x.org/ [foo] after");
        // a manual excerpt keeps its shortcodes as text: the_excerpt has no do_shortcode
        assertThat(excerpts.rendered("a [u] b [qt]x[/qt] c", TestExcerpts.Ctx.of("", "a [u] b [qt]x[/qt] c")))
                .isEqualTo("<p>a [u] b [qt]x[/qt] c</p>\n");
        // a lone registered shortcode loses its paragraph through shortcode_unautop
        assertThat(excerpts.rendered("[gallery]", TestExcerpts.Ctx.of("", "[gallery]")))
                .isEqualTo("[gallery]\n");
    }

    @Test
    void generatedExcerptKeepsAutopForBlocks() {
        TestExcerpts.Ctx ctx =
                TestExcerpts.Ctx.of("<!-- wp:paragraph --><p>a</p><!-- /wp:paragraph -->loose <b>text</b>", "");
        // without wpautop the rendered paragraph and the free text would glue into "aloose"
        assertThat(excerpts.getTheExcerpt("", ctx)).isEqualTo("a loose text");
        ScopeAccess.run(() -> {
            assertThat(excerpts.getTheExcerpt(
                            "",
                            TestExcerpts.Ctx.of(
                                    "<!-- wp:paragraph --><p>\"a\" :) [u p=1]</p><!-- /wp:paragraph -->\n\nloose", "")))
                    .isEqualTo("&#8220;a&#8221; 🙂 loose");
            // do_blocks did not run, so the request's hook state is untouched: the next classic pass gets wpautop
            assertThat(ContentPass.current().autopMoved()).isFalse();
            assertThat(excerpts.chain().run("a\n\nb")).isEqualTo("<p>a</p>\n<p>b</p>\n");
            return null;
        });
    }

    @Test
    void excerptLengthFromContext() {
        assertThat(excerpts.getTheExcerpt("", TestExcerpts.Ctx.of("a b c", "", 0)))
                .isEqualTo(" [&hellip;]");
        assertThat(excerpts.getTheExcerpt("", TestExcerpts.Ctx.of("a b c", "", -1)))
                .isEqualTo("a b [&hellip;]");
        assertThat(excerpts.getTheExcerpt("", TestExcerpts.Ctx.of("a b c", "", 2)))
                .isEqualTo("a b [&hellip;]");
        assertThat(excerpts.getTheExcerpt("", TestExcerpts.Ctx.of("a b c", "", 3)))
                .isEqualTo("a b c");
        assertThat(excerpts.rendered("", TestExcerpts.Ctx.of("a b c", "", 0))).isEqualTo("<p> [&hellip;]</p>\n");
    }

    @Test
    void generatedExcerptOfMixedContentWithMoreTag() {
        // blocks, classic text, <!--more--> and <!--nextpage--> in one post: the teaser of page one is the excerpt
        String content = "<!-- wp:paragraph --><p>Block one</p><!-- /wp:paragraph -->\n\nClassic \"text\" here\n\n"
                + "<!-- wp:paragraph --><p>Block two</p><!-- /wp:paragraph --><!--more-->\n\nafter more"
                + "<!--nextpage-->page two";
        assertThat(excerpts.getTheExcerpt("", TestExcerpts.Ctx.of(content, "")))
                .isEqualTo("Block one Classic &#8220;text&#8221; here Block two");
        assertThat(excerpts.rendered("", TestExcerpts.Ctx.of(content, "")))
                .isEqualTo("<p>Block one Classic &#8220;text&#8221; here Block two</p>\n");
        String blocks = "<!-- wp:paragraph --><p>a</p><!-- /wp:paragraph -->\n\n<!-- wp:more -->\n<!--more-->\n"
                + "<!-- /wp:more -->\n\n<!-- wp:paragraph --><p>b</p><!-- /wp:paragraph -->\n\n<!-- wp:nextpage -->\n"
                + "<!--nextpage-->\n<!-- /wp:nextpage -->\n\n<!-- wp:paragraph --><p>c</p><!-- /wp:paragraph -->";
        assertThat(excerpts.getTheExcerpt("", TestExcerpts.Ctx.of(blocks, ""))).isEqualTo("a");
    }

    @Test
    void moreTagRemovedWithItsDelimiterKeepsTheWholePage() {
        String[][] rows = {
            {"<!-- wp:more <!--more--> --><script>x y z", "x y z"},
            {"<!-- wp:more <!--more--> --><p>a <style>b c", "a b c"},
            {"<!-- wp:more {\"customText\":\"<!--more-->\"} -->a <script>q", "a q"}
        };
        for (String[] row : rows) {
            assertThat(excerpts.getTheExcerpt("", TestExcerpts.Ctx.of(row[0], "")))
                    .isEqualTo(row[1]);
            assertThat(excerpts.rendered("", TestExcerpts.Ctx.of(row[0], ""))).isEqualTo("<p>" + row[1] + "</p>\n");
        }
    }

    @Test
    void blocksAreRemovedBeforeTrimming() {
        assertThat(excerpts.getTheExcerpt(
                        "",
                        TestExcerpts.Ctx.of(
                                "<!-- wp:test/dyn {\"label\":\"x\"} --><p>in</p><!-- /wp:test/dyn --><!-- wp:paragraph -->"
                                        + "<p>after</p><!-- /wp:paragraph -->",
                                "")))
                .isEqualTo("after");
        assertThat(excerpts.getTheExcerpt(
                        "",
                        TestExcerpts.Ctx.of(
                                "<!-- wp:group --><div class=\"wp-block-group\"><!-- wp:paragraph --><p>in group</p>"
                                        + "<!-- /wp:paragraph --></div><!-- /wp:group -->",
                                "")))
                .isEqualTo("in group");
        assertThat(excerpts.getTheExcerpt(
                        "",
                        TestExcerpts.Ctx.of(
                                "<!-- wp:image --><figure class=\"wp-block-image\"><img src=\"x.jpg\"/></figure>"
                                        + "<!-- /wp:image -->text after",
                                "")))
                .isEqualTo("text after");
    }

    @Test
    void smiliesAndCharsInTheExcerptChain() {
        assertThat(excerpts.rendered("x :) :mrgreen: y", TestExcerpts.Ctx.of("", "x :) :mrgreen: y")))
                .isEqualTo("<p>x 🙂 <img src=\"http://example.org/wp-includes/images/smilies/mrgreen.png\""
                        + " alt=\":mrgreen:\" class=\"wp-smiley\" style=\"height: 1em; max-height: 1em;\" /> y</p>\n");
        assertThat(excerpts.rendered("<p>a</p><div>b</div>", TestExcerpts.Ctx.of("", "<p>a</p><div>b</div>")))
                .isEqualTo("<p>a</p>\n<div>b</div>\n");
    }

    @Test
    void noPostGeneratesFromNoContent() {
        assertThat(excerpts.getTheExcerpt("", TestExcerpts.Ctx.NONE)).isEmpty();
        assertThat(excerpts.getTheExcerpt(" ", TestExcerpts.Ctx.NONE)).isEmpty();
        assertThat(excerpts.getTheExcerpt("", new TestExcerpts.Ctx(Optional.empty(), OptionalInt.of(-1))))
                .isEqualTo(" [&hellip;]");
        assertThat(excerpts.getTheExcerpt("manual", TestExcerpts.Ctx.NONE)).isEqualTo("manual");
        assertThat(excerpts.rendered("", TestExcerpts.Ctx.NONE)).isEmpty();
    }

    @Test
    void postIsTheCurrentPostWhileTheExcerptIsGenerated() {
        // a dynamic block sees the post through the scope, as its context does in WordPress
        TestExcerpts.Ctx ctx = new TestExcerpts.Ctx(
                Optional.of(TestExcerpts.post(
                        42, "<!-- wp:test/consumer /--><!-- wp:paragraph --><p>p</p><!-- /wp:paragraph -->", "")),
                OptionalInt.empty());
        ScopeAccess.run(() -> {
            assertThat(excerpts.getTheExcerpt("", ctx)).isEqualTo("p");
            assertThat(ScopeAccess.current().currentPost()).isEmpty();
            return null;
        });
    }

    // --- the teaser (FT42 step 3.1) --------------------------------------------------------------------------------

    @Test
    void teaserIsPageOneUpToTheMoreTag() {
        // no more tag: the page as it is, nothing balanced
        assertThat(PostTeaser.of("plain <b>x")).isEqualTo("plain <b>x");
        assertThat(PostTeaser.of("")).isEmpty();
        // the more tag ends the teaser and the teaser's tags are balanced
        assertThat(PostTeaser.of("a<!--more-->b")).isEqualTo("a");
        assertThat(PostTeaser.of("a<!--more Read on-->b")).isEqualTo("a");
        assertThat(PostTeaser.of("a<!--more\tx-->b")).isEqualTo("a");
        assertThat(PostTeaser.of("a <!--more --> b")).isEqualTo("a ");
        assertThat(PostTeaser.of("<!--morex-->a<!--more-->b")).isEmpty();
        assertThat(PostTeaser.of("a<!--more-->b<!--more-->c")).isEqualTo("a");
        assertThat(PostTeaser.of("<!--noteaser-->a<!--more-->b")).isEqualTo("<!--noteaser-->a");
        assertThat(PostTeaser.of("<b>a<!--more-->b</b>")).isEqualTo("<b>a</b>");
        assertThat(PostTeaser.of("<p>a<!--more-->")).isEqualTo("<p>a</p>");
        assertThat(PostTeaser.of("<img src=x><!--more-->y")).isEqualTo("<img src=x/>");
        assertThat(PostTeaser.of("<br>a<!--more-->b")).isEqualTo("<br />a");
        assertThat(PostTeaser.of("<div><!--more--></div>")).isEqualTo("<div></div>");
        assertThat(PostTeaser.of("<!-- wp:paragraph --><p>a<!-- /wp:paragraph --><!--more--><p>b</p>"))
                .isEqualTo("<!-- wp:paragraph --><p>a<!-- /wp:paragraph --></p>");
        // not a more tag: a line feed inside, a space after the comment opener, upper case, no closer
        assertThat(PostTeaser.of("a<!--more\n-->b")).isEqualTo("a<!--more\n-->b");
        assertThat(PostTeaser.of("<!-- more -->a")).isEqualTo("<!-- more -->a");
        assertThat(PostTeaser.of("<!--MORE-->a")).isEqualTo("<!--MORE-->a");
        assertThat(PostTeaser.of("a<!--more--")).isEqualTo("a<!--more--");
    }

    @Test
    void teaserLosesTheMoreBlockDelimiters() {
        // a page naming core/more loses each "<!-- wp:more" or "<!-- /wp:more" up to the first " -->" on its line
        assertThat(PostTeaser.of("<!-- wp:paragraph --><p>a</p><!-- /wp:paragraph --><!-- wp:more --><!--more-->"
                        + "<!-- /wp:more --><!-- wp:paragraph --><p>b</p><!-- /wp:paragraph -->"))
                .isEqualTo("<!-- wp:paragraph --><p>a</p><!-- /wp:paragraph -->");
        assertThat(PostTeaser.of("<!-- wp:more -->\n<!--more-->\n<!-- /wp:more -->"))
                .isEqualTo("\n");
        assertThat(PostTeaser.of("a<!-- wp:more {\"noTeaser\":true} -->X<!--more-->b"))
                .isEqualTo("aX");
        assertThat(PostTeaser.of("a<!-- wp:more {\"a\":\"-->\"} -->X<!--more-->b"))
                .isEqualTo("aX");
        assertThat(PostTeaser.of("a<!-- wp:more -- -->X<!--more-->b")).isEqualTo("aX");
        assertThat(PostTeaser.of("a<!-- wp:more x -->X<!--more-->b")).isEqualTo("aX");
        assertThat(PostTeaser.of("a <!-- wp:more  {} --> b<!--more-->c")).isEqualTo("a  b");
        // any wp:more-prefixed delimiter goes once the page names the block
        assertThat(PostTeaser.of("a<!-- wp:more -->X<!-- wp:morex -->Y<!-- /wp:morex -->Z<!--more-->b"))
                .isEqualTo("aXYZ");
        assertThat(PostTeaser.of("a<!-- /wp:more -->b<!--more-->c<!-- wp:more -->e"))
                .isEqualTo("ab");
        assertThat(PostTeaser.of("a<!-- wp:core/more -->X<!-- /wp:more -->Y<!--more-->b"))
                .isEqualTo("a<!-- wp:core/more -->XY");
        // the match is lazy up to the first " -->" and stays on one line
        assertThat(PostTeaser.of("a<!-- wp:more /--> <!-- wp:more -->X<!--more-->b"))
                .isEqualTo("aX");
        assertThat(PostTeaser.of("a<!-- wp:more -->X <!-- /wp:more --> -->Y<!--more-->b"))
                .isEqualTo("aX  -->Y");
        assertThat(PostTeaser.of("a<!-- wp:more -->X<!-- /wp:more\n -->Y<!--more-->b"))
                .isEqualTo("aX<!-- /wp:more\n -->Y");
        // the cut is at the more tag's text after the removal; a removed tag leaves the whole page
        assertThat(PostTeaser.of("a<!-- wp:more <!--more--> -->b")).isEqualTo("ab");
        assertThat(PostTeaser.of("a<!-- wp:more <!--more--> -->b<!--more-->c")).isEqualTo("ab");
        // a more tag that went with a delimiter leaves the page uncut and unbalanced
        assertThat(PostTeaser.of("<!-- wp:more <!--more--> --><script>x y z")).isEqualTo("<script>x y z");
        assertThat(PostTeaser.of("<!-- wp:more <!--more--> --><p>a <style>b c")).isEqualTo("<p>a <style>b c");
        assertThat(PostTeaser.of("<!-- wp:more {\"customText\":\"<!--more-->\"} -->a <script>q"))
                .isEqualTo("a <script>q");
        // not removed: no "<!-- wp:more " on the page, or no " -->" after the name
        assertThat(PostTeaser.of("a<!-- wp:more /-->X<!--more-->b")).isEqualTo("a<!-- wp:more /-->X");
        assertThat(PostTeaser.of("a<!-- wp:more-->X<!--more-->b")).isEqualTo("a<!-- wp:more-->X");
        assertThat(PostTeaser.of("a<!--wp:more-->X<!--more-->b")).isEqualTo("a<!--wp:more-->X");
        assertThat(PostTeaser.of("a<!-- wp:morex -->X<!--more-->b")).isEqualTo("a<!-- wp:morex -->X");
        assertThat(PostTeaser.of("a<!-- wp:more\t-->X<!--more-->b")).isEqualTo("a<!-- wp:more\t-->X");
        assertThat(PostTeaser.of("a<!-- /wp:more -->b<!--more-->c<!--nextpage-->d<!-- wp:more -->e"))
                .isEqualTo("a<!-- /wp:more -->b");
        assertThat(PostTeaser.of("a<!-- wp:more -->X<!-- /wp:more -->b"))
                .isEqualTo("a<!-- wp:more -->X<!-- /wp:more -->b");
    }

    @Test
    void teaserIsTheFirstPage() {
        assertThat(PostTeaser.of("x<!--nextpage-->y")).isEqualTo("x");
        assertThat(PostTeaser.of("x\n<!--nextpage-->\ny")).isEqualTo("x");
        assertThat(PostTeaser.of("x\n\n<!--nextpage-->y")).isEqualTo("x\n");
        assertThat(PostTeaser.of("x\r\n<!--nextpage-->y")).isEqualTo("x\r");
        assertThat(PostTeaser.of("a\n \n<!--nextpage-->b")).isEqualTo("a\n ");
        // a leading page break is dropped, once
        assertThat(PostTeaser.of("<!--nextpage-->x<!--nextpage-->y")).isEqualTo("x");
        assertThat(PostTeaser.of("\n<!--nextpage-->\nb")).isEqualTo("b");
        assertThat(PostTeaser.of("<!--nextpage-->")).isEmpty();
        assertThat(PostTeaser.of("x<!--nextpage--><!--nextpage-->y")).isEqualTo("x");
        assertThat(PostTeaser.of("a\n<!--nextpage-->\n<!--nextpage-->b")).isEqualTo("a");
        // the more tag of a later page does not count, and page one is not balanced without one
        assertThat(PostTeaser.of("p1<!--nextpage-->a<!--more-->b")).isEqualTo("p1");
        assertThat(PostTeaser.of("<b>a<!--nextpage-->b</b>")).isEqualTo("<b>a");
        assertThat(PostTeaser.of("x<!--more-->x2<!--nextpage-->y<!--more-->y2")).isEqualTo("x");
        assertThat(PostTeaser.of("<!--more--><!--nextpage-->z")).isEmpty();
        // the nextpage block's delimiters go only when the content has a page break, after the line feeds
        assertThat(PostTeaser.of("x<!-- wp:nextpage -->y")).isEqualTo("x<!-- wp:nextpage -->y");
        assertThat(PostTeaser.of("x\n<!-- wp:nextpage --><!--nextpage-->")).isEqualTo("x\n");
        assertThat(PostTeaser.of("x<!-- wp:nextpage -->\n<!--nextpage-->")).isEqualTo("x");
        assertThat(PostTeaser.of("x<!-- wp:nextpage {\"a\":1} --><!--nextpage-->"))
                .isEqualTo("x<!-- wp:nextpage {\"a\":1} -->");
        assertThat(PostTeaser.of("a<!-- /wp:nextpage -->b<!--nextpage-->c")).isEqualTo("ab");
        assertThat(PostTeaser.of("<!-- /wp:nextpage -->\n<!--nextpage-->b")).isEqualTo("b");
        assertThat(
                        PostTeaser.of(
                                "<!-- wp:paragraph --><p>x</p><!-- /wp:paragraph -->\n\n<!-- wp:nextpage -->\n"
                                        + "<!--nextpage-->\n<!-- /wp:nextpage -->\n\n<!-- wp:paragraph --><p>y</p><!-- /wp:paragraph -->"))
                .isEqualTo("<!-- wp:paragraph --><p>x</p><!-- /wp:paragraph -->\n\n");
    }
}
