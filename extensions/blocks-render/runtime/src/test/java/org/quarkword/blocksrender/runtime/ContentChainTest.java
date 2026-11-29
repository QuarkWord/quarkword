package org.quarkword.blocksrender.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.quarkword.blocksrender.runtime.chain.AutoEmbedFilter;
import org.quarkword.blocksrender.runtime.chain.AutopFilter;
import org.quarkword.blocksrender.runtime.chain.BlockHooksFilter;
import org.quarkword.blocksrender.runtime.chain.CapitalPDangitFilter;
import org.quarkword.blocksrender.runtime.chain.ContentPassStart;
import org.quarkword.blocksrender.runtime.chain.DoBlocksFilter;
import org.quarkword.blocksrender.runtime.chain.DoShortcodeFilter;
import org.quarkword.blocksrender.runtime.chain.RestoredAutopFilter;
import org.quarkword.blocksrender.runtime.chain.RunShortcodeFilter;
import org.quarkword.blocksrender.runtime.chain.ShortcodeUnautopFilter;
import org.quarkword.blocksrender.runtime.chain.SmiliesFilter;
import org.quarkword.blocksrender.runtime.chain.TexturizeFilter;
import org.quarkword.core.ContentFilter;
import org.quarkword.core.WordPressPriority;
import org.quarkword.lib.wpshortcode.ShortcodeHandler;

/**
 * The {@code the_content} chain against WordPress 7.1.3's answers (RP-G96–G100, CC-G105–G112, the order of
 * {@code capital_P_dangit} and {@code do_shortcode}) from php runs on the module's boot ({@code the_content} parity
 * cases {@code t7-*} repeat every input here).
 */
class ContentChainTest {

    static final String BLOCK_PARAGRAPH = "<!-- wp:paragraph -->\n<p>a</p>\n<!-- /wp:paragraph -->\n\nloose text";

    @Test
    void beanOrderIsWordPressOrder() {
        TestChain chain = TestChain.standard();
        assertThat(chain.beans().stream().map(b -> b.getClass().getSimpleName()))
                .containsExactly(
                        "ContentPassStart",
                        "BlockHooksFilter",
                        "RunShortcodeFilter",
                        "AutoEmbedFilter",
                        "DoBlocksFilter",
                        "TexturizeFilter",
                        "AutopFilter",
                        "ShortcodeUnautopFilter",
                        "RestoredAutopFilter",
                        "CapitalPDangitFilter",
                        "DoShortcodeFilter",
                        "SmiliesFilter");
        Map<Class<? extends ContentFilter>, int[]> wordPress = Map.ofEntries(
                Map.entry(ContentPassStart.class, new int[] {-999, 0}),
                Map.entry(BlockHooksFilter.class, new int[] {8, 0}),
                Map.entry(RunShortcodeFilter.class, new int[] {8, 1}),
                Map.entry(AutoEmbedFilter.class, new int[] {8, 2}),
                Map.entry(DoBlocksFilter.class, new int[] {9, 0}),
                Map.entry(TexturizeFilter.class, new int[] {10, 0}),
                Map.entry(AutopFilter.class, new int[] {10, 1}),
                Map.entry(ShortcodeUnautopFilter.class, new int[] {10, 2}),
                Map.entry(RestoredAutopFilter.class, new int[] {10, 5}),
                Map.entry(CapitalPDangitFilter.class, new int[] {11, 0}),
                Map.entry(DoShortcodeFilter.class, new int[] {11, 1}),
                Map.entry(SmiliesFilter.class, new int[] {20, 0}));
        for (ContentFilter bean : chain.beans()) {
            int[] p = wordPress.get(bean.getClass());
            assertThat(TestChain.priority(bean))
                    .as("%s at WordPress priority %d.%d", bean.getClass().getSimpleName(), p[0], p[1])
                    .isEqualTo(WordPressPriority.of(p[0], p[1]));
        }
    }

    // --- the wpautop guard (RP1 step 3, RP-G96–G99) --------------------------------------------------------------

    @Test
    void blockContentSkipsAutopOnce() {
        TestChain chain = TestChain.standard();
        ScopeAccess.run(() -> {
            assertThat(chain.run(BLOCK_PARAGRAPH)).isEqualTo("\n<p class=\"wp-block-paragraph\">a</p>\n\n\nloose text");
            assertThat(ContentPass.current().skipAutop())
                    .as("the flag is cleared after the pass")
                    .isFalse();
            // the next classic post of the request gets wpautop again
            assertThat(chain.run("line one\nline two\n\npara"))
                    .isEqualTo("<p>line one<br />\nline two</p>\n<p>para</p>\n");
            return null;
        });
    }

    @Test
    void classicContentGetsAutop() {
        assertThat(TestChain.standard().run("line one\nline two\n\npara"))
                .isEqualTo("<p>line one<br />\nline two</p>\n<p>para</p>\n");
    }

    @Test
    void doBlocksOutsideTheContentKeepsAutop() {
        TestChain chain = TestChain.standard();
        ScopeAccess.run(() -> {
            chain.pipeline()
                    .doBlocks("<!-- wp:paragraph --><p>x</p><!-- /wp:paragraph -->", TestBlocks.Context.of(7, "post"));
            assertThat(ContentPass.current().skipAutop()).isFalse();
            assertThat(ContentPass.current().autopMoved()).isFalse();
            assertThat(chain.run("a\n\nb")).isEqualTo("<p>a</p>\n<p>b</p>\n");
            return null;
        });
    }

    @Test
    void oddDelimiterSpacingStillSkipsAutop() {
        assertThat(TestChain.standard().run("<!--   wp:paragraph   {}   --><p>x</p><!--   /wp:paragraph   -->"))
                .isEqualTo("<p class=\"wp-block-paragraph\">x</p>");
    }

    @Test
    void texturizeAndSmiliesOnBlocks() {
        assertThat(TestChain.standard()
                        .run("<!-- wp:paragraph --><p>\"quoted\" :) [unknown]</p><!-- /wp:paragraph -->"))
                .isEqualTo("<p class=\"wp-block-paragraph\">&#8220;quoted&#8221; 🙂 [unknown]</p>");
    }

    /**
     * A dynamic block renders classic text through the chain while the outer pass runs; the inner
     * text gets its paragraphs, the outer block post still skips wpautop, and the request's post is restored.
     */
    @Test
    void nestedPassKeepsTheOuterAutopDecision() {
        TestChain chain = TestChain.standard();
        ScopeAccess.run(() -> {
            String out = chain.run("<!-- wp:test/nested {\"content\":\"a\\nb\\n\\nc\"} /-->\n\nloose");
            assertThat(out).isEqualTo("<nested><p>a<br />\nb</p>\n<p>c</p>\n</nested>\n\nloose");
            assertThat(ScopeAccess.current().currentPost()).isEmpty();
            // the nested content has blocks of its own: both passes skip wpautop
            String blocks = chain.run(
                    "<!-- wp:test/nested {\"content\":\"<!-- wp:paragraph --><p>in</p><!-- /wp:paragraph -->\\n\\nfree\"} /-->\n\nloose");
            assertThat(blocks).isEqualTo("<nested><p class=\"wp-block-paragraph\">in</p>\n\nfree</nested>\n\nloose");
            return null;
        });
    }

    /**
     * WordPress's {@code _restore_wpautop_hook} re-adds {@code wpautop} at the end of priority 10, after
     * {@code shortcode_unautop}: once a block post has passed, a lone shortcode in a later classic post of the same
     * request keeps its paragraph (parity {@code t7-moved-*}).
     */
    @Test
    void laterPassesOfTheRequestRunAutopAfterUnautop() {
        TestChain chain = TestChain.standard();
        ScopeAccess.run(() -> {
            assertThat(chain.run("[qt]He said \"hi\"[/qt]")).isEqualTo("\"He said &#8220;hi&#8221;\" -- raw\n");
            chain.run(BLOCK_PARAGRAPH);
            assertThat(ContentPass.current().autopMoved()).isTrue();
            assertThat(chain.run("[qt]He said \"hi\"[/qt]")).isEqualTo("<p>\"He said &#8220;hi&#8221;\" -- raw</p>\n");
            assertThat(chain.run("Text\n\n[blk]inner[/blk]\n\nmore [blk]x[/blk] inline"))
                    .isEqualTo(
                            "<p>Text</p>\n<p><div>\n\ninner\n\n</div></p>\n<p>more <div>\n\nx\n\n</div> inline</p>\n");
            // block content still skips wpautop, classic text still gets it
            assertThat(chain.run(BLOCK_PARAGRAPH)).isEqualTo("\n<p class=\"wp-block-paragraph\">a</p>\n\n\nloose text");
            assertThat(chain.run("a\n\nb")).isEqualTo("<p>a</p>\n<p>b</p>\n");
            return null;
        });
        // a fresh request starts with WordPress's registered order
        assertThat(chain.run("[qt]He said \"hi\"[/qt]")).isEqualTo("\"He said &#8220;hi&#8221;\" -- raw\n");
    }

    // --- do_shortcode in the chain (CC9–CC12, CC-G105–G112) --------------------------------------------------------

    @Test
    void shortcodesInAttributesAreExpandedAndRefiltered() {
        // CC-G105, do_shortcode directly
        assertThat(TestChain.standard()
                        .shortcodes()
                        .shortcodes()
                        .apply(
                                "<a href=\"[u p=1]\" title=\"[q]\">[u p=2]</a> <img src=\"[u]\" alt=\"[[u]]\"> <!-- [u] -->"
                                        + " <a href=[u]>x</a> <a data-x=\"[u]\">y</a>"))
                .isEqualTo("<a href=\"http://x.org/1\" title=\"a&quot;b&lt;c&gt;\">http://x.org/2</a>"
                        + " <img src=\"http://x.org/\" alt=\"[u]\"> <!-- [u] --> <a href=http://x.org/>x</a>"
                        + " <a data-x=\"http://x.org/\">y</a>");
        // CC-G106, the chain
        assertThat(TestChain.standard().run("<a href=\"[u p=1]\">link [u p=2]</a>"))
                .isEqualTo("<p><a href=\"http://x.org/1\">link http://x.org/2</a></p>\n");
    }

    @Test
    void embedIsEmptyOutsideRunShortcode() {
        // CC-G107
        assertThat(TestChain.standard().shortcodes().shortcodes().apply("[embed]http://x[/embed]"))
                .isEmpty();
        // CC-G108, and an [embed] in text
        assertThat(TestChain.standard().run("a [embed]http://x[/embed] b <a title=\"[embed]URL[/embed]\">t</a>"))
                .isEqualTo("<p>a  b <a title=\"\">t</a></p>\n");
    }

    @Test
    void bracketEscapesThroughTheChain() {
        // CC-G109, do_shortcode directly
        assertThat(TestChain.standard()
                        .shortcodes()
                        .shortcodes()
                        .apply("[[u]] &#91;u&#93; <p title=\"a [ b\">[u]</p> <span title=\"]\">[</span>"))
                .isEqualTo("[u] &#091;u&#093; <p title=\"a [ b\">http://x.org/</p> <span title=\"]\">[</span>");
        // CC-G109 in the chain: the unregistered name stays, quotes already curled (CC-G112)
        assertThat(TestChain.standard().run("[[u]] code: &#91;u&#93; and [notregistered] and [u]"))
                .isEqualTo("<p>[u] code: &#091;u&#093; and [notregistered] and http://x.org/</p>\n");
        assertThat(TestChain.standard().run("[foo bar=\"1\"] and [gallery-x] text"))
                .isEqualTo("<p>[foo bar=&#8221;1&#8243;] and [gallery-x] text</p>\n");
    }

    @Test
    void shortcodeOutputIsNeitherTexturizedNorAutopd() {
        // CC-G110: the enclosed text was texturized, the output was not, and the lone shortcode lost its <p>
        assertThat(TestChain.standard().run("[qt]He said \"hi\"[/qt]"))
                .isEqualTo("\"He said &#8220;hi&#8221;\" -- raw\n");
        // CC-G111
        assertThat(TestChain.standard().run("Text\n\n[blk]inner[/blk]\n\nmore [blk]x[/blk] inline"))
                .isEqualTo("<p>Text</p>\n<div>\n\ninner\n\n</div>\n<p>more <div>\n\nx\n\n</div> inline</p>\n");
    }

    @Test
    void shortcodesInsideCodeAreExpanded() {
        assertThat(TestChain.standard().run("<code>[u] \"q\"</code> <pre>[u]</pre> [code]x[/code]"))
                .isEqualTo(
                        "<p><code>http://x.org/ \"q\"</code> </p>\n<pre>http://x.org/</pre>\n<p> [code]x[/code]</p>\n");
    }

    @Test
    void capitalPRunsBeforeShortcodes() {
        assertThat(TestChain.standard().run("Wordpress is [wp] and (Wordpress) wordpress"))
                .isEqualTo("<p>WordPress is Wordpress and (WordPress) wordpress</p>\n");
    }

    /** A handler expands its content; the same tag does not nest, so the outer [n] closes at the first [/n]. */
    @Test
    void nestedShortcodesExpandThroughTheContext() {
        assertThat(TestChain.standard().run("[n]a [n]b[/n] c[/n]")).isEqualTo("<p><n>a <n></n>b</n> c[/n]</p>\n");
        assertThat(TestChain.standard().run("[n]a [u][/n]")).isEqualTo("<n>a http://x.org/</n>\n");
    }

    // --- the registry ------------------------------------------------------------------------------------------

    @Test
    void coreNamesWinOverAProviderOnAClash() {
        ShortcodeHandler mine = (sc, ctx) -> "MINE";
        TestChain chain = TestChain.builder()
                .provider(TestChain.provider(Map.of("gallery", mine, "extra", mine)))
                .build();
        assertThat(chain.shortcodes().names())
                .containsExactly(
                        "wp_caption",
                        "caption",
                        "gallery",
                        "playlist",
                        "audio",
                        "video",
                        "embed",
                        "u",
                        "q",
                        "qt",
                        "blk",
                        "wp",
                        "n",
                        "extra");
        assertThat(chain.run("[extra] [gallery]")).isEqualTo("<p>MINE [gallery]</p>\n");
    }

    /**
     * A name WordPress registers is a shortcode for wptexturize (its quotes stay straight) and shortcode_unautop (no
     * paragraph); its rendering lands with the media shortcodes, so the text itself stays for now.
     */
    @Test
    void registeredCoreNamesAreShortcodesForTexturizeAndUnautop() {
        assertThat(TestChain.standard().run("[caption caption=\"x\"]img[/caption]"))
                .isEqualTo("[caption caption=\"x\"]img[/caption]\n");
    }

    // --- smilies --------------------------------------------------------------------------------------------------

    @Test
    void smiliesHonourUseSmiliesAndTheSiteUrl() {
        assertThat(TestChain.standard().run("x :?: :) :mrgreen: 8-O"))
                .isEqualTo("<p>x ❓ 🙂 <img src=\"http://example.org/wp-includes/images/smilies/mrgreen.png\""
                        + " alt=\":mrgreen:\" class=\"wp-smiley\" style=\"height: 1em; max-height: 1em;\" /> 😯</p>\n");
        assertThat(TestChain.builder()
                        .options(TestChain.options("http://example.org/", "1"))
                        .build()
                        .run(":mrgreen:"))
                .contains("src=\"http://example.org//wp-includes/images/smilies/mrgreen.png\"");
        // esc_url drops a stored trailing backslash
        assertThat(TestChain.builder()
                        .options(TestChain.options("http://example.org\\", "1"))
                        .build()
                        .run(":mrgreen:"))
                .contains("src=\"http://example.org/wp-includes/images/smilies/mrgreen.png\"");
        assertThat(TestChain.builder()
                        .options(TestChain.options("http://example.org", "0"))
                        .build()
                        .run("x :)"))
                .isEqualTo("<p>x :)</p>\n");
        assertThat(TestChain.builder()
                        .options(TestChain.options("http://example.org", ""))
                        .build()
                        .run("x :)"))
                .isEqualTo("<p>x :)</p>\n");
        assertThat(TestChain.builder()
                        .options(TestChain.options(null, null))
                        .build()
                        .run(":mrgreen:"))
                .contains("src=\"/wp-includes/images/smilies/mrgreen.png\"");
    }

    // --- limits -----------------------------------------------------------------------------------------------------

    @Test
    void parseLimitLeavesTheContentAsStored() {
        int depth = 1025;
        String content = "<!-- wp:test/dyn -->".repeat(depth) + "x" + "<!-- /wp:test/dyn -->".repeat(depth);
        TestChain chain = TestChain.standard();
        String out = ScopeAccess.run(() -> {
            String rendered = chain.run(content);
            // has_blocks is true for the input, so wpautop is skipped as for any block post
            assertThat(ContentPass.current().autopMoved()).isTrue();
            return rendered;
        });
        assertThat(out).isEqualTo(content);
        // at the parser's depth the hooks pass (whose wrapper takes one level) returns its input and do_blocks renders
        String limit = "<!-- wp:test/dyn -->".repeat(1024) + "x" + "<!-- /wp:test/dyn -->".repeat(1024);
        assertThat(chain.run(limit)).startsWith("<div class=\"dyn\"").doesNotContain("<!-- wp:");
        // one level less renders through both passes
        String ok = "<!-- wp:test/dyn -->".repeat(1023) + "x" + "<!-- /wp:test/dyn -->".repeat(1023);
        assertThat(chain.run(ok)).startsWith("<div class=\"dyn\"").doesNotContain("<!-- wp:");
    }

    @Test
    void theChainNeedsNoScope() {
        // without a request or ScopeAccess.run, each bean finds the same pass state on the thread
        TestChain chain = TestChain.standard();
        assertThat(ScopeAccess.run(() -> Optional.of(chain.run(BLOCK_PARAGRAPH))))
                .contains("\n<p class=\"wp-block-paragraph\">a</p>\n\n\nloose text");
        List<ContentFilter> beans = chain.beans();
        String value = BLOCK_PARAGRAPH;
        for (ContentFilter bean : beans) {
            value = bean.apply(value, TestBlocks.Context.of(7, "post"));
        }
        assertThat(value).isEqualTo("\n<p class=\"wp-block-paragraph\">a</p>\n\n\nloose text");
        // and the next pass without a scope starts clean (the moved flag does not outlive a scope-less pass)
        value = "[qt]x[/qt]";
        for (ContentFilter bean : beans) {
            value = bean.apply(value, TestBlocks.Context.of(7, "post"));
        }
        assertThat(value).isEqualTo("\"x\" -- raw\n");
    }
}
