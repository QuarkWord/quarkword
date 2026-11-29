package org.quarkword.blocksrender.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;
import org.quarkword.blocksrender.BlockContextFilter;
import org.quarkword.blocksrender.GlobalSettings;
import org.quarkword.blocksrender.RenderScope;
import org.quarkword.core.RenderPost;
import org.quarkword.lib.wpformatting.AutopOptions;
import org.quarkword.lib.wpshortcode.ShortcodeHandler;

/**
 * Hostile inputs (R14): each piece of the module stays linear in time and allocation. Each task adds its own
 * methods; the bound is 10 seconds and {@code 200 * size + 10 MB} of allocation.
 */
class HostileRenderTest {

    static <T> T bounded(String label, long size, Supplier<T> work) {
        return Bounded.bounded(label, size, work);
    }

    // Task 3: the scope's counters and post stack, and the settings lookups
    @Test
    void countersAndPostStackAreLinear() {
        RequestRenderScope scope = new RequestRenderScope();
        int calls = 200_000;
        String last = bounded("unique ids", calls, () -> {
            String id = "";
            for (int i = 0; i < calls; i++) {
                id = scope.uniqueId("wp-container-");
                scope.uniquePrefixedId("wp-elements-");
            }
            return id;
        });
        assertThat(last).isEqualTo("wp-container-" + calls);
        assertThat(scope.uniquePrefixedId("wp-elements-")).isEqualTo("wp-elements-" + (calls + 1));
        // many distinct prefixes: one counter each
        bounded("prefixed ids", calls, () -> {
            for (int i = 0; i < calls; i++) {
                scope.uniquePrefixedId("p" + i + "-");
            }
            return null;
        });
        RenderPost post = RenderScopeTest.post(1);
        int depth = 300;
        int seen = bounded("nested posts", depth, () -> nest(scope, post, depth));
        assertThat(seen).isEqualTo(depth);
        assertThat(scope.currentPost()).isEmpty();
    }

    private static int nest(RequestRenderScope scope, RenderPost post, int left) {
        if (left == 0) {
            return 0;
        }
        return scope.withPost(Optional.of(post), () -> 1 + nest(scope, post, left - 1));
    }

    @Test
    void settingLookupsCopyOnlyWhatTheyFind() {
        GlobalSettings settings = new ClassicGlobalSettings();
        int calls = 100_000;
        long found = bounded("setting lookups", calls, () -> {
            long n = 0;
            for (int i = 0; i < calls; i++) {
                if (settings.style("spacing", "blockGap").isPresent()) {
                    n++;
                }
                if (settings.setting("color", "palette", "default", "nope").isPresent()) {
                    n++;
                }
            }
            return n;
        });
        assertThat(found).isEqualTo(calls);
    }

    // Task 4: the pipeline on deep, wide and heavy block trees; the size unit is one input character

    /** The parser bounds nesting at 1024 levels (the paragraph is the last), and that many render on the default stack. */
    @Test
    void deepNestingRenders() {
        int depth = 1023;
        StringBuilder in = new StringBuilder();
        for (int i = 0; i < depth; i++) {
            in.append("<!-- wp:group --><div>");
        }
        in.append("<!-- wp:paragraph --><p>x</p><!-- /wp:paragraph -->");
        for (int i = 0; i < depth; i++) {
            in.append("</div><!-- /wp:group -->");
        }
        String content = in.toString();
        // each level's output filters see that level's whole HTML, so the work is the sum of the nested outputs
        long copied = (long) content.length() * depth / 2;
        String out = bounded("deep nesting", copied, () -> PipelineTest.doBlocks(content));
        assertThat(out)
                .startsWith("<div>".repeat(depth) + "<p class=\"wp-block-paragraph\">x</p>")
                .endsWith("</div>".repeat(depth));
        assertThat(out).hasSize(depth * 11 + "<p class=\"wp-block-paragraph\">x</p>".length());
    }

    @Test
    void tenThousandSiblingsRender() {
        int count = 10_000;
        String content = "<!-- wp:paragraph --><p>a</p><!-- /wp:paragraph -->\n".repeat(count);
        List<String> queued = new java.util.ArrayList<>();
        String out = bounded(
                "10k paragraphs",
                content.length(),
                () -> ScopeAccess.run(() -> {
                    String html = TestBlocks.pipeline().doBlocks(content, TestBlocks.Context.NONE);
                    queued.addAll(ScopeAccess.current().assets().styles());
                    return html;
                }));
        assertThat(out).isEqualTo("<p class=\"wp-block-paragraph\">a</p>\n".repeat(count));
        assertThat(queued).containsExactly("wp-block-paragraph");
    }

    @Test
    void aMegabyteAttributeRenders() {
        String label = "L".repeat(1_000_000);
        String content = "<!-- wp:test/dyn {\"label\":\"" + label + "\"} /-->";
        String out = bounded("1 MB attribute", content.length(), () -> PipelineTest.doBlocks(content));
        assertThat(out)
                .isEqualTo("<div class=\"dyn\" data-attrs=\"{&quot;label&quot;:&quot;" + label + "&quot;}\"></div>");
    }

    /** Free text and empty paragraphs by turns: each paragraph rolls its style back again. */
    @Test
    void nullChunkAlternationsRender() {
        int count = 100_000;
        String content = "x<!-- wp:paragraph /-->".repeat(count);
        List<String> queued = new java.util.ArrayList<>();
        String out = bounded(
                "100k alternations",
                content.length(),
                () -> ScopeAccess.run(() -> {
                    String html = TestBlocks.pipeline().doBlocks(content, TestBlocks.Context.NONE);
                    RenderScope scope = ScopeAccess.current();
                    queued.addAll(scope.assets().styles());
                    return html;
                }));
        assertThat(out).isEqualTo("x".repeat(count));
        assertThat(queued).isEmpty();
    }
    // Task 5: the block-hooks pass re-serialises a whole post; the size unit is one input character

    /** A 1 MB post of 10,000 paragraphs comes back with a hooked block after each, within the bound. */
    @Test
    void aMegabytePostReserialisesWithHooks() {
        int count = 10_000;
        String text = "a".repeat(60);
        String paragraph = "<!-- wp:paragraph --><p>" + text + "</p><!-- /wp:paragraph -->\n";
        String content = paragraph.repeat(count);
        assertThat(content.length()).isGreaterThan(1_000_000);
        BlockHooks hooks = TestBlocks.blockHooks(List.of("hooked", "single", "first"));
        Optional<RenderPost> post = Optional.of(TestBlocks.post(5, "post"));
        String out = bounded("1 MB post with hooks", content.length(), () -> hooks.apply(content, post, "qwclassic"));
        String hooked = "<!-- wp:paragraph --><p>" + text + "</p><!-- /wp:paragraph --><!-- wp:test/hooked /-->\n";
        assertThat(out).isEqualTo("<!-- wp:test/first /--><!-- wp:test/single /-->" + hooked.repeat(count));
        // and the same post without hooked types comes back unchanged
        BlockHooks plain = TestBlocks.blockHooks(List.of());
        assertThat(bounded("1 MB post plain", content.length(), () -> plain.apply(content, post, "qwclassic")))
                .isEqualTo(content);
    }

    /** The pass recurses once per nesting level, like the serialiser; the parser's 1024-level cap bounds it. */
    @Test
    void deepNestingReserialises() {
        int depth = 1023;
        String content = "<!-- wp:group --><div>".repeat(depth) + "<!-- wp:paragraph --><p>x</p><!-- /wp:paragraph -->"
                + "</div><!-- /wp:group -->".repeat(depth);
        BlockHooks hooks = TestBlocks.blockHooks(List.of("hooked"));
        // the library serialiser builds each level's content in a buffer of its own, as WordPress's
        // traverse_and_serialize_block does, so the work is the sum of the nested outputs
        long copied = (long) content.length() * depth / 2;
        String out = bounded("deep nesting hooks", copied, () -> hooks.apply(content, Optional.empty(), "qwclassic"));
        assertThat(out)
                .startsWith(
                        "<!-- wp:group --><div>".repeat(depth) + "<!-- wp:paragraph --><p>x</p><!-- /wp:paragraph -->"
                                + "<!-- wp:test/hooked /--><!-- wp:test/hooked /--></div><!-- /wp:group -->")
                .endsWith("<!-- wp:test/hooked /--></div><!-- /wp:group -->".repeat(depth - 1));
        assertThat(out).hasSize(content.length() + "<!-- wp:test/hooked /-->".length() * (depth + 1));
    }

    /**
     * With a post the wrapper takes one of the parser's 1024 levels: 1,022 nested groups plus a paragraph re-serialise,
     * one level more is the parser's {@code BlockParseException} (its response is the Tasks 7/14 carry).
     */
    @Test
    void deepNestingReserialisesWithAPost() {
        int depth = 1022;
        String content = "<!-- wp:group --><div>".repeat(depth) + "<!-- wp:paragraph --><p>x</p><!-- /wp:paragraph -->"
                + "</div><!-- /wp:group -->".repeat(depth);
        BlockHooks hooks = TestBlocks.blockHooks(List.of("hooked"));
        Optional<RenderPost> post = Optional.of(TestBlocks.post(5, "post"));
        long copied = (long) content.length() * (depth + 1) / 2;
        String out = bounded("deep nesting hooks with a post", copied, () -> hooks.apply(content, post, "qwclassic"));
        assertThat(out)
                .startsWith(
                        "<!-- wp:group --><div>".repeat(depth) + "<!-- wp:paragraph --><p>x</p><!-- /wp:paragraph -->"
                                + "<!-- wp:test/hooked /--><!-- wp:test/hooked /--></div><!-- /wp:group -->")
                .endsWith("<!-- wp:test/hooked /--></div><!-- /wp:group -->".repeat(depth - 1));
        assertThat(out).hasSize(content.length() + "<!-- wp:test/hooked /-->".length() * (depth + 1));
        String deeper = "<!-- wp:group --><div>" + content + "</div><!-- /wp:group -->";
        assertThat(hooks.apply(deeper, Optional.empty(), "qwclassic"))
                .hasSize(deeper.length() + "<!-- wp:test/hooked /-->".length() * (depth + 2));
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> hooks.apply(deeper, post, "qwclassic"))
                .isInstanceOf(org.quarkword.lib.wpblocks.BlockParseException.class);
    }

    // Task 6: the JSON text behind the content hashes, the style text escape and the printed stored styles; the size
    // unit is one character of input

    @Test
    void aMegabyteOfJsonHashes() {
        int size = 1_000_000;
        String text = "\u00e9/\"\\".repeat(size / 4);
        var array = com.fasterxml.jackson.databind.node.JsonNodeFactory.instance.arrayNode();
        for (int i = 0; i < 10_000; i++) {
            var row = array.addObject();
            row.put("k" + i, i * 0.1);
            row.put("s", "x");
        }
        array.add(text);
        long units = text.length() * 6L + 10_000L * 40;
        String id = bounded("1 MB JSON hash", units, () -> org.quarkword.blocksrender.WpIds.fromValues(array, "p-"));
        assertThat(id).startsWith("p-").hasSize(10);
        // the escaped text is six bytes per non-ASCII character and two per slash, backslash and quote
        String json = bounded("1 MB JSON text", units, () -> org.quarkword.blocksrender.PhpJsonEncode.encode(array));
        assertThat(json).endsWith("\"" + "\\u00e9\\/\\\"\\\\".repeat(size / 4) + "\"]");
    }

    /** The parser's depth cap is far above PHP's 512; the encoder stops at the limit without visiting the rest. */
    @Test
    void deepJsonStopsAtPhpsDepth() {
        var nodes = com.fasterxml.jackson.databind.node.JsonNodeFactory.instance;
        com.fasterxml.jackson.databind.JsonNode node = nodes.textNode("x");
        for (int i = 0; i < 100_000; i++) {
            var outer = nodes.arrayNode();
            outer.add(node);
            node = outer;
        }
        com.fasterxml.jackson.databind.JsonNode deep = node;
        assertThat(bounded("100k-deep JSON", 100_000, () -> org.quarkword.blocksrender.WpIds.fromValues(deep, "p-")))
                .isEqualTo("p-d41d8cd9");
    }

    @Test
    void styleTextEscapeIsLinear() {
        int count = 100_000;
        String near = "</styl<</stylx</STYLE".repeat(count);
        String out = bounded("style text", near.length(), () -> StyleText.escape(near));
        assertThat(out).isEqualTo("</styl<</stylx\\3c\\2fSTYLE".repeat(count));
        String many = "<".repeat(1_000_000);
        assertThat(bounded("lone brackets", many.length(), () -> StyleText.escape(many)))
                .isSameAs(many);
    }

    /** A closer first and openers after it: every opener fails, and the scan must not start again per opener. */
    @Test
    void styleTagStripIsLinearOnFailingOpeners() {
        int count = 200_000;
        String closerFirst = "</style>" + "<style>x".repeat(count);
        assertThat(bounded("closer-first openers", closerFirst.length(), () -> StoredStyles.inlineData(closerFirst)))
                .contains(closerFirst);
        String noCloserAfter = "<style".repeat(count) + "</style>";
        assertThat(bounded("openers without '>'", noCloserAfter.length(), () -> StoredStyles.inlineData(noCloserAfter)))
                .contains(noCloserAfter);
        String wrapped = "<style>" + "<style>x".repeat(count) + "</style>";
        assertThat(bounded("wrapped openers", wrapped.length(), () -> StoredStyles.inlineData(wrapped)))
                .contains("<style>x".repeat(count));
    }

    @Test
    void tenThousandInlineHandlesPrint() {
        int count = 10_000;
        CollectedAssets assets = new CollectedAssets(new org.quarkword.lib.wpstyleengine.StyleStores(), false);
        for (int i = 0; i < count; i++) {
            String handle = "h\u00e9&" + i;
            assets.addInlineStyle(handle, ".a" + i + "{color:red}</style>");
            assets.enqueueStyle(handle + "?ver=" + i);
            assets.addSupportStyle(".s" + i + "{}", count - i);
        }
        String stored = bounded("10k inline handles", count * 120L, assets::printStoredStyles);
        String first = "<style id=\"h\u00e9&amp;0-inline-css\">\n.a0{color:red}\\3c\\2fstyle>\n"
                + "/*# sourceURL=h%C3%A9%260-inline-css */\n</style>\n";
        assertThat(stored).startsWith(first).endsWith("/*# sourceURL=h%C3%A9%269999-inline-css */\n</style>\n");
        assertThat(stored.split("</style>\n", -1)).hasSize(count + 1);
        String support = bounded("10k support styles", count * 30L, assets::printSupportStyles);
        assertThat(support).startsWith("<style>.s9999{}</style>\n<style>.s9998{}</style>\n");
    }

    // Task 4: a provided context value is shared, not copied per consumer

    /**
     * A provider with a 1 MB object attribute above 10,000 consumers: WordPress's copy-on-write arrays share the value,
     * and so does the pipeline (one node for every consumer's context and for every context filter's map), so the work
     * stays linear in the content, not in consumers times attribute size.
     */
    @Test
    void aMegabyteContextValueIsSharedByTenThousandConsumers() {
        StringBuilder big = new StringBuilder("{");
        for (int i = 0; big.length() < 1_000_000; i++) {
            big.append(i == 0 ? "" : ",")
                    .append("\"k")
                    .append(i)
                    .append("\":\"v")
                    .append(i)
                    .append('"');
        }
        big.append('}');
        int consumers = 10_000;
        String content = "<!-- wp:test/bigprovider {\"big\":" + big + "} -->"
                + "<!-- wp:test/bigconsumer /-->".repeat(consumers) + "<!-- /wp:test/bigprovider -->";
        IdentityHashMap<JsonNode, Boolean> seen = new IdentityHashMap<>();
        int[] consumersSeen = {0};
        BlockContextFilter watch = (ctx, parsed, parent, scope) -> {
            if ("test/bigconsumer".equals(parsed.name())) {
                consumersSeen[0]++;
                seen.put(ctx.get("test/big"), Boolean.TRUE);
            }
            return ctx;
        };
        Pipeline pipeline = new Pipeline(
                TestBlocks.typesWith(List.of(TestBlocks.bigProvider(), TestBlocks.bigConsumer())),
                TestBlocks.filters(List.of(), List.of(watch)));
        String out = bounded(
                "1 MB context x 10k consumers", content.length(), () -> PipelineTest.doBlocks(pipeline, content));
        assertThat(out).isEqualTo("");
        assertThat(consumersSeen[0]).isEqualTo(consumers);
        assertThat(seen).as("one shared node for every consumer").hasSize(1);
        assertThat(seen.keySet().iterator().next().size()).isGreaterThan(50_000);
    }

    // Task 7: the the_content chain

    /** 1 MB of classic text holding 10,000 shortcodes renders through the whole chain within the bound. */
    @Test
    void aMegabyteOfClassicTextWithTenThousandShortcodes() {
        StringBuilder text = new StringBuilder(1_100_000);
        for (int i = 1; i <= 10_000; i++) {
            text.append("[u p=")
                    .append(i)
                    .append("] He said \"hi\" -- it's Wordpress :) and more text to fill the line.\n\n");
        }
        String content = text.toString();
        TestChain chain = TestChain.standard();
        String out = bounded("1 MB classic with 10k shortcodes", content.length(), () -> chain.run(content));
        assertThat(out)
                .startsWith("<p>http://x.org/1 He said &#8220;hi&#8221; &#8212; it&#8217;s WordPress \uD83D\uDE42");
        assertThat(out).contains("<p>http://x.org/10000 ");
        assertThat(out.length()).isGreaterThan(content.length());
    }

    /**
     * Nested shortcodes 64 deep expand (WordPress has no limit); at 65 the library's depth cap stops the expansion
     * and the step leaves the content as it is (README D12).
     */
    @Test
    void nestedShortcodesAtDepthSixtyFourAndSixtyFive() {
        Map<String, ShortcodeHandler> deep = new LinkedHashMap<>();
        for (int i = 1; i <= 70; i++) {
            String tag = "d" + i;
            deep.put(tag, (sc, ctx) -> "<" + tag + ">" + ctx.expand(sc.content()) + "</" + tag + ">");
        }
        TestChain chain = TestChain.builder().provider(TestChain.provider(deep)).build();
        // a lone shortcode loses its paragraph (shortcode_unautop) and keeps wpautop's trailing line feed
        String ok = nestedShortcodes(64);
        assertThat(bounded("64 nested shortcodes", ok.length(), () -> chain.run(ok)))
                .isEqualTo(nestedTags(64) + "\n");
        String tooDeep = nestedShortcodes(65);
        assertThat(bounded("65 nested shortcodes", tooDeep.length(), () -> chain.run(tooDeep)))
                .isEqualTo(tooDeep + "\n");
    }

    private static String nestedShortcodes(int depth) {
        StringBuilder s = new StringBuilder();
        for (int i = 1; i <= depth; i++) {
            s.append("[d").append(i).append(']');
        }
        s.append('x');
        for (int i = depth; i >= 1; i--) {
            s.append("[/d").append(i).append(']');
        }
        return s.toString();
    }

    private static String nestedTags(int depth) {
        StringBuilder s = new StringBuilder();
        for (int i = 1; i <= depth; i++) {
            s.append("<d").append(i).append('>');
        }
        s.append('x');
        for (int i = depth; i >= 1; i--) {
            s.append("</d").append(i).append('>');
        }
        return s.toString();
    }

    /** 100,000 opening brackets: WordPress wraps them in one paragraph (php probe on the module's boot). */
    @Test
    void aHundredThousandBracketsRender() {
        String brackets = "[".repeat(100_000);
        TestChain chain = TestChain.standard();
        assertThat(bounded("100k brackets", brackets.length(), () -> chain.run(brackets)))
                .isEqualTo("<p>" + brackets + "</p>\n");
    }

    /** An autop output over the configured limit returns the step's input (README D10); the rest of the chain runs. */
    @Test
    void autopLimitReturnsTheInput() {
        TestChain chain = TestChain.builder()
                .autop(AutopOptions.builder().maxOutputLength(1_000).build())
                .build();
        String content = "\"line\"\n".repeat(300) + "[u]";
        String out = bounded("autop over its limit", content.length(), () -> chain.run(content));
        assertThat(out).isEqualTo("&#8220;line&#8221;\n".repeat(300) + "http://x.org/");
        // under the limit the same chain wraps as usual
        assertThat(chain.run("a\n\nb")).isEqualTo("<p>a</p>\n<p>b</p>\n");
    }

    /** A post nested beyond the parser's depth stays as stored through both block passes (README D11). */
    @Test
    void parseLimitInTheChainIsBounded() {
        int depth = 1025;
        String content = "<!-- wp:test/dyn -->".repeat(depth) + "x" + "<!-- /wp:test/dyn -->".repeat(depth);
        TestChain chain = TestChain.standard();
        assertThat(bounded("1025-deep post through the chain", content.length(), () -> chain.run(content)))
                .isEqualTo(content);
    }

    // Task 8: the excerpt generated from large block content

    /** A generated excerpt of 1 MB of content in 10,000 blocks: every block renders and the words are trimmed. */
    @Test
    void anExcerptOfAMegabyteInTenThousandBlocks() {
        StringBuilder text = new StringBuilder(1_100_000);
        for (int i = 1; i <= 10_000; i++) {
            text.append("<!-- wp:paragraph --><p>Paragraph ")
                    .append(i)
                    .append(" says \"hello\" -- it's text that fills the line up to a hundred chars.</p>")
                    .append("<!-- /wp:paragraph -->\n");
        }
        String content = text.toString();
        TestExcerpts excerpts = TestExcerpts.standard();
        TestExcerpts.Ctx ctx = TestExcerpts.Ctx.of(content, "");
        String out = bounded("1 MB excerpt in 10k blocks", content.length(), () -> excerpts.rendered("", ctx));
        assertThat(out)
                .startsWith(
                        "<p>Paragraph 1 says &#8220;hello&#8221; &#8212; it&#8217;s text that fills the line up to a"
                                + " hundred chars. Paragraph 2 says")
                .endsWith(" [&hellip;]</p>\n");
        assertThat(out.split(" ")).hasSize(56);
    }

    /**
     * Unclosed more-block delimiters followed by a long line: the delimiter scan stays linear and removes nothing.
     * WordPress's expression gives up at PHP's {@code pcre.backtrack_limit} (about 1,000,000 bytes on one line with no
     * line feed and no {@code " -->"}) and its teaser comes out empty (README D18): 66,666 openers agree, 66,667 differ,
     * as does one opener or a void {@code <!-- wp:more /-->} followed by 1,000,100 bytes.
     */
    @Test
    void manyUnclosedMoreDelimitersAreLinear() {
        String near = "a<!-- wp:more x".repeat(66_666) + "<!--more-->b";
        assertThat(bounded("66,666 open more delimiters", near.length(), () -> PostTeaser.of(near)))
                .isEqualTo("a<!-- wp:more x".repeat(66_666));
        String over = "a<!-- wp:more x".repeat(66_667) + "<!--more-->b";
        assertThat(bounded("66,667 open more delimiters", over.length(), () -> PostTeaser.of(over)))
                .isEqualTo("a<!-- wp:more x".repeat(66_667));
        String content = "a<!-- wp:more x".repeat(100_000) + "<!--more-->b";
        assertThat(bounded("100k open more delimiters", content.length(), () -> PostTeaser.of(content)))
                .isEqualTo("a<!-- wp:more x".repeat(100_000));
        for (String opener : List.of("a<!-- wp:more ", "a<!-- wp:more /-->")) {
            String under = opener + "y".repeat(999_900);
            assertThat(bounded(
                            "one opener and 999,900 bytes",
                            under.length(),
                            () -> PostTeaser.of(under + "<!--more-->b")))
                    .isEqualTo(under);
            String long1 = opener + "y".repeat(1_000_100);
            assertThat(bounded(
                            "one opener and 1,000,100 bytes",
                            long1.length(),
                            () -> PostTeaser.of(long1 + "<!--more-->b")))
                    .isEqualTo(long1);
        }
    }

    // Task 9: wp_filter_content_tags stays linear in the number of tags, their distinct texts and their length
    @Test
    void contentTagsAreLinear() {
        String tag = "<img src=\"x\" width=\"1\" height=\"1\">";
        String many = tag.repeat(100_000);
        assertThat(bounded("100,000 copies of one tag", many.length(), () -> tagsInLoop(many)))
                .isEqualTo("<img decoding=\"async\" src=\"x\" width=\"1\" height=\"1\">".repeat(100_000));
        String unclosed = "<img ".repeat(100_000);
        assertThat(bounded("100,000 unclosed tag starts", unclosed.length(), () -> tagsInLoop(unclosed)))
                .isEqualTo(unclosed);
        StringBuilder distinct = new StringBuilder();
        StringBuilder expected = new StringBuilder();
        String repeated = "<img src=\"r\" width=\"1\" height=\"1\">";
        for (int i = 0; i < 10_000; i++) {
            distinct.append(repeated).append("<img src=\"").append(i).append("\" width=\"1\" height=\"1\">");
            expected.append("<img decoding=\"async\" src=\"r\" width=\"1\" height=\"1\">")
                    .append(i < 2 ? "<img decoding=\"async\"" : "<img loading=\"lazy\" decoding=\"async\"")
                    .append(" src=\"")
                    .append(i)
                    .append("\" width=\"1\" height=\"1\">");
        }
        String content = distinct.toString();
        assertThat(bounded(
                        "10,000 distinct tags and one repeated 10,000 times",
                        content.length(),
                        () -> tagsInLoop(content)))
                .isEqualTo(expected.toString());
        String value = "a".repeat(1_000_000);
        String big = "<img alt=\"" + value + "\" src=\"x\" width=\"400\" height=\"300\">";
        assertThat(bounded("a 1 MB attribute value", big.length(), () -> tagsInLoop(big)))
                .isEqualTo("<img fetchpriority=\"high\" decoding=\"async\" alt=\"" + value
                        + "\" src=\"x\" width=\"400\" height=\"300\">");
        String open = "<img " + "b".repeat(1_000_000);
        assertThat(bounded("<img and 1 MB without >", open.length(), () -> tagsInLoop(open)))
                .isEqualTo(open);
        String nested = "<img ".repeat(100_000) + "src=\"x\" width=\"1\" height=\"1\">";
        assertThat(bounded("one tag holding 100,000 tag starts", nested.length(), () -> tagsInLoop(nested)))
                .isEqualTo("<img decoding=\"async\" ".repeat(100_000) + "src=\"x\" width=\"1\" height=\"1\">");
        String suffixes =
                ("<img alt=\"" + tag + "\">").repeat(1) + "<img src=\"y\" a=\"" + "<img alt=\"z".repeat(50_000) + ">";
        bounded("a tag whose text ends 50,000 others' starts", suffixes.length(), () -> tagsInLoop(suffixes));
        // every tag ends every earlier one and none has a src, so nothing changes (WordPress: 43 ms for this 1 MB)
        StringBuilder chain = new StringBuilder();
        for (int k = 577; k >= 1; k--) {
            chain.append("<img a".repeat(k)).append(" x>");
        }
        String chained = chain.toString();
        assertThat(bounded("577 tags, each ending the earlier ones", chained.length(), () -> tagsInLoop(chained)))
                .isEqualTo(chained);
        // the same chain with a src in every tag: each tag changes once
        StringBuilder sourced = new StringBuilder();
        StringBuilder sourcedOut = new StringBuilder();
        for (int k = 300; k >= 1; k--) {
            sourced.append("<img a".repeat(k)).append(" src=\"x\">");
            sourcedOut.append("<img decoding=\"async\" a".repeat(k)).append(" src=\"x\">");
        }
        String withSrc = sourced.toString();
        assertThat(bounded(
                        "300 tags with a src, each ending the earlier ones",
                        withSrc.length(),
                        () -> tagsInLoop(withSrc)))
                .isEqualTo(sourcedOut.toString());
    }

    private static String tagsInLoop(String content) {
        return ContentTagsTest.run(ContentTagsTest.Case.of(content));
    }
}
