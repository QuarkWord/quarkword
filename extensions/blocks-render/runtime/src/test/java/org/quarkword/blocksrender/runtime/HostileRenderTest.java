package org.quarkword.blocksrender.runtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.JsonNode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;
import org.quarkword.blocksrender.BlockContextFilter;
import org.quarkword.blocksrender.GlobalSettings;
import org.quarkword.blocksrender.RenderScope;
import org.quarkword.core.RenderPost;
import org.quarkword.lib.wpformatting.AutopOptions;
import org.quarkword.lib.wpshortcode.ShortcodeHandler;
import org.quarkword.media.markup.MediaPlayers;
import org.quarkword.media.markup.PlayerCounters;

/**
 * Hostile inputs: each piece of the module stays linear in time and allocation. The
 * bound is 10 seconds and {@code 200 * size + 10 MB} of allocation.
 */
class HostileRenderTest {

    static <T> T bounded(String label, long size, Supplier<T> work) {
        return Bounded.bounded(label, size, work);
    }

    // the scope's counters and post stack, and the settings lookups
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

    // the pipeline on deep, wide and heavy block trees; the size unit is one input character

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
    // the block-hooks pass re-serialises a whole post; the size unit is one input character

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
     * one level more is the parser's {@code BlockParseException}.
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

    // the JSON text behind the content hashes, the style text escape and the printed stored styles; the size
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

    // a provided context value is shared, not copied per consumer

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

    // the the_content chain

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

    /**
     * The application's default render depth ({@code quarkword.blocks-render.max-depth}, 512) fits a 1 MB worker
     * thread: a post nested to it renders through the whole chain and its excerpt's block removal on a thread with an
     * explicit 1 MB stack, and one level more is left as stored, the response of README D11. The module's other tests
     * run with {@code -Xss4m} for the parser's full 1,024 levels.
     */
    @Test
    void theDefaultRenderDepthFitsAOneMegabyteThread() throws Exception {
        int max = 512;
        TestChain chain = TestChain.builder().maxDepth(max).build();
        ExcerptBlocks excerptBlocks = new ExcerptBlocks(chain.pipeline());
        // with a post the block-hooks wrapper takes one level: 511 levels render through both block passes
        String fits = "<!-- wp:test/dyn -->".repeat(max - 1) + "x" + "<!-- /wp:test/dyn -->".repeat(max - 1);
        String deeper = "<!-- wp:test/dyn -->".repeat(max + 1) + "x" + "<!-- /wp:test/dyn -->".repeat(max + 1);
        // without a post the excerpt's block removal takes the whole depth: 511 groups around a paragraph
        String groups = "<!-- wp:core/group -->".repeat(max - 1)
                + "<!-- wp:core/paragraph --><p>x</p><!-- /wp:core/paragraph -->"
                + "<!-- /wp:core/group -->".repeat(max - 1);
        String deeperGroups = "<!-- wp:core/group -->" + groups + "<!-- /wp:core/group -->";
        String[] answers = onOneMegabyteThread(() -> new String[] {
            chain.run(fits), chain.run(deeper), excerptBlocks.remove(groups), excerptBlocks.remove(deeperGroups)
        });
        assertThat(answers[0])
                .startsWith("<div class=\"dyn\"")
                .endsWith("</div>".repeat(max - 1))
                .doesNotContain("<!-- wp:");
        assertThat(answers[1]).isEqualTo(deeper);
        assertThat(answers[2]).contains("<p").contains(">x</p>").doesNotContain("<!-- wp:");
        assertThat(answers[3]).isEqualTo(deeperGroups);
        // the configured depth stays within the parser's own cap
        assertThatThrownBy(() -> Pipeline.parseOptions(1025))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("quarkword.blocks-render.max-depth");
        assertThatThrownBy(() -> Pipeline.parseOptions(0)).isInstanceOf(IllegalArgumentException.class);
    }

    /** Runs {@code work} on a thread with a 1 MB stack, as an application's worker threads have, within 10 seconds. */
    private static <T> T onOneMegabyteThread(Supplier<T> work) throws InterruptedException {
        Object[] result = new Object[1];
        Throwable[] failure = new Throwable[1];
        Thread thread = new Thread(
                null,
                () -> {
                    try {
                        result[0] = work.get();
                    } catch (Throwable t) {
                        failure[0] = t;
                    }
                },
                "render-1mb",
                1L << 20);
        thread.start();
        thread.join(10_000);
        assertThat(thread.isAlive())
                .as("the render on the 1 MB thread finished within 10 s")
                .isFalse();
        assertThat(failure[0]).as("the render on the 1 MB thread").isNull();
        @SuppressWarnings("unchecked")
        T value = (T) result[0];
        return value;
    }

    // the excerpt generated from large block content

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

    // wp_filter_content_tags stays linear in the number of tags, their distinct texts and their length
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

    // --- the caption and gallery shortcodes ---------------------------------------------------------------

    /** About 1 MB of {@code <a } before the image: the image match stays linear (WordPress's answer, pinned). */
    @Test
    void aCaptionWithAMegabyteOfAnchorStartsBeforeTheImage() {
        String content = "[caption width=\"5\"]" + "<a ".repeat(350_000) + "<img src=\"x\"> cap[/caption]";
        assertThat(bounded("1 MB of <a before a caption's image", content.length(), () -> CaptionTest.old(content)))
                .isEqualTo("<div style=\"width: 15px\" class=\"wp-caption alignnone\"><img src=\"x\">"
                        + "<p class=\"wp-caption-text\">cap</p></div>");
        // the unclosed tags hide the closing [/caption] from the shortcode parser, so the opener stands alone
        String unclosed = "[caption width=\"5\"]" + "<a <img ".repeat(130_000) + "x[/caption]";
        assertThat(bounded("1 MB of unclosed <a <img", unclosed.length(), () -> CaptionTest.old(unclosed)))
                .isEqualTo("<a <img ".repeat(130_000) + "x[/caption]");
        String inside = "[caption width=\"5\"]" + "<a <img ".repeat(130_000) + "[/caption]";
        assertThat(bounded(
                        "1 MB of <a <img as caption content",
                        inside.length(),
                        () -> CaptionShortcode.imagePart(inside.substring(19, inside.length() - 10))))
                .isNull();
    }

    /** A gallery naming 10,000 ids: each id read once, the images in the list's order (WordPress's length and MD5). */
    @Test
    void aGalleryOfTenThousandIds() {
        StringBuilder ids = new StringBuilder();
        for (int i = 10_000; i >= 1; i--) {
            ids.append(i).append(i > 1 ? "," : "");
        }
        String content = "[gallery ids=\"" + ids + "\"]";
        // a small gallery first, so the bound measures the 10,000 ids and not the first use of the gallery code
        GalleryTest.render("[gallery ids=\"3,2,1\"]", 20, GalleryTest.OLD);
        String out = bounded(
                "a gallery of 10,000 ids", content.length(), () -> GalleryTest.render(content, 20, GalleryTest.OLD));
        assertThat(out.length()).isEqualTo(5210);
        assertThat(md5(out)).isEqualTo("725f55bcd8d5ec1c03092bd46d53c291");
    }

    // --- the audio and video players ----------------------------------------------------------------------

    /**
     * Megabyte-sized player inputs: long and many-keyed query strings (PHP's 1,000-variable and 64-level limits),
     * Vimeo hosts with half a million labels or 90,000 near misses, million-digit dimensions scaled to a content
     * width, a megabyte of enclosed tracks. Each stays linear and gives WordPress's answer (php: length and MD5 of
     * {@code wp_audio_shortcode}/{@code wp_video_shortcode}, a fresh request each).
     */
    @Test
    void megabytePlayerInputs() {
        StringBuilder distinct = new StringBuilder();
        for (int i = 0; i < 60_000; i++) {
            distinct.append('k').append(i).append('=').append(i).append('&');
        }
        assertPlayer(
                "an ogg with 60,000 distinct query pairs",
                14032,
                "2337bff85e88b57144997be289347088",
                () -> MediaPlayers.audio(
                        Map.of("src", "http://x/a.mp3", "ogg", "http://x/b.ogg?" + distinct),
                        env(OptionalInt.empty())));
        assertPlayer(
                "an ogg with 250,000 equal query pairs",
                261,
                "650ebf9966c0bd520291fafd535533d9",
                () -> MediaPlayers.audio(
                        Map.of("src", "http://x/a.mp3", "ogg", "http://x/b.ogg?" + "a=1&".repeat(250_000)),
                        env(OptionalInt.empty())));
        assertPlayer(
                "a wav query nested 140,000 levels",
                261,
                "fddf003d8e6498f608d343fc2384cd16",
                () -> MediaPlayers.audio(
                        Map.of(
                                "src",
                                "http://x/a.mp3",
                                "wav",
                                "http://x/a.wav?a" + "%5Bb%5D".repeat(140_000) + "=1&c=2"),
                        env(OptionalInt.empty())));
        assertPlayer(
                "an audio link with a 1 MB query",
                1960094,
                "4bb670174172fae5bb5e93154c17f5fc",
                () -> MediaPlayers.audio(
                        Map.of("src", "http://x/a.mp3?a" + "%5Bb%5D".repeat(140_000) + "=1&c=2"),
                        env(OptionalInt.empty())));
        assertPlayer(
                "a Vimeo host of 500,000 labels",
                3000309,
                "fb855b1021bb43434b2ad317d450e5a6",
                () -> MediaPlayers.video(
                        Map.of("src", "http://" + "a.".repeat(500_000) + "vimeo.com/x"), "", env(OptionalInt.empty())));
        assertPlayer(
                "90,000 near-miss Vimeo hosts",
                1980055,
                "f34c9fca2d7225691a6e4848d4856c68",
                () -> MediaPlayers.video(
                        Map.of("src", "http://" + "xvimeo.com/".repeat(90_000)), "", env(OptionalInt.empty())));
        assertPlayer(
                "million-digit dimensions scaled to 500",
                253,
                "e1587f7f387e523cc6bf460331dece62",
                () -> MediaPlayers.video(
                        Map.of(
                                "src",
                                "http://x/a.mp4",
                                "width",
                                "9".repeat(1_000_000),
                                "height",
                                "8".repeat(1_000_000)),
                        "",
                        env(OptionalInt.of(500))));
        assertPlayer(
                "1 MB of enclosed tracks",
                770266,
                "2473fcc62cb5490a6939e8414e5a28c9",
                () -> MediaPlayers.video(
                        Map.of("src", "http://x/a.mp4"), "<track>\n\t".repeat(110_000), env(OptionalInt.empty())));
    }

    private static MediaPlayers.Env env(OptionalInt contentWidth) {
        return new MediaPlayers.Env(
                0, new PlayerCounters(), contentWidth, false, h -> {}, h -> {}, p -> Optional.empty());
    }

    private static void assertPlayer(String label, int length, String md5, Supplier<String> work) {
        String out = bounded(label, 1_000_000, work);
        assertThat(out.length()).as(label).isEqualTo(length);
        assertThat(md5(out)).as(label).isEqualTo(md5);
    }

    private static String md5(String text) {
        try {
            return HexFormat.of()
                    .formatHex(MessageDigest.getInstance("MD5").digest(text.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String tagsInLoop(String content) {
        return ContentTagsTest.run(ContentTagsTest.Case.of(content));
    }

    // --- embeds --------------------------------------------------------------------------------------------------

    @Test
    void tenThousandOwnLineUrlsAskTheCapOnly() {
        StringBuilder content = new StringBuilder();
        for (int i = 0; i < 10_000; i++) {
            content.append("https://www.youtube.com/watch?v=h").append(i).append('\n');
        }
        TestEmbeds.Canned oembed = new TestEmbeds.Canned(EmbedTest.readerB());
        TestChain chain = TestChain.builder()
                .embeds(TestEmbeds.shortcode(
                        oembed,
                        new TestEmbeds.MapMeta(),
                        TestChain.classicSupports(),
                        TestChain.options("http://example.org", "1"),
                        20))
                .build();
        String out = bounded("10,000 own-line URLs", content.length(), () -> chain.run(content.toString()));
        assertThat(oembed.requests).hasSize(20);
        assertThat(out.split("<iframe ", -1)).hasSize(21);
        assertThat(out).contains("https://www.youtube.com/watch?v=h9999</p>");
    }

    @Test
    void tenThousandUnknownUrlsReadOnceAndWriteOnce() {
        StringBuilder content = new StringBuilder();
        StringBuilder expected = new StringBuilder("<p>");
        for (int i = 0; i < 10_000; i++) {
            content.append("https://noembed.example/n").append(i).append('\n');
            expected.append(i == 0 ? "" : "<br />\n")
                    .append("https://noembed.example/n")
                    .append(i);
        }
        expected.append("</p>\n");
        TestEmbeds.MapMeta meta = new TestEmbeds.MapMeta();
        TestEmbeds.Canned oembed = new TestEmbeds.Canned(EmbedTest.readerB());
        TestChain chain = TestChain.builder()
                .embeds(TestEmbeds.shortcode(
                        oembed, meta, TestChain.classicSupports(), TestChain.options("http://example.org", "1"), 20))
                .build();
        String first = bounded(
                "10,000 own-line URLs no provider knows", content.length(), () -> chain.run(content.toString()));
        assertThat(first).isEqualTo(expected.toString());
        // WordPress's {{unknown}} rows are kept: one read and one write for the whole render
        assertThat(meta.of(7)).hasSize(10_000);
        assertThat(meta.prefixReads).isEqualTo(1);
        assertThat(meta.batches).isEqualTo(1);
        assertThat(meta.reads).isZero();
        String second = bounded("the same render again", content.length(), () -> chain.run(content.toString()));
        assertThat(second).isEqualTo(first);
        assertThat(meta.prefixReads).isEqualTo(2);
        assertThat(meta.batches).isEqualTo(1);
        assertThat(oembed.requests).isEmpty();
    }

    @Test
    void megabyteInputsStayLinear() {
        int n = 1_000_000;
        String url = "https://" + "a".repeat(n);
        assertThat(bounded("a 1 MB URL on its line", n, () -> AutoEmbed.apply(url, u -> "E")))
                .isEqualTo("E");
        assertThat(bounded(
                        "a 1 MB line without white space",
                        n,
                        () -> TestChain.standard().run("x" + url)))
                .isEqualTo("<p>x" + url + "</p>\n");
        String openers = "<p ".repeat(n / 3);
        assertThat(bounded("1 MB of <p openers", n, () -> AutoEmbed.apply(openers + "https://x", u -> "E")))
                .isEqualTo(openers + "https://x");
        String unclosed = "<p ".repeat(n / 3) + ">https://x " + "<p>https://y".repeat(n / 12);
        assertThat(bounded("<p openers sharing one '>'", n, () -> AutoEmbed.apply(unclosed, u -> "E")))
                .isEqualTo(unclosed);
        String lines = " \n".repeat(n / 2) + "https://x";
        assertThat(bounded("1 MB of blank lines before a URL", n, () -> AutoEmbed.apply(lines, u -> "E")))
                .isEqualTo(" \n".repeat(n / 2) + "E");
        String spaced = ("\n" + " ".repeat(1000) + "https://u x").repeat(n / 1012);
        assertThat(bounded("lines whose URL has company", n, () -> AutoEmbed.apply(spaced, u -> "E")))
                .isEqualTo(spaced);
        String https = "http".repeat(n / 4);
        assertThat(bounded("1 MB of http without ://", n, () -> AutoEmbed.hasCandidate(https)))
                .isFalse();
        String quotes = "<blockquote ".repeat(n / 12);
        assertThat(bounded(
                        "1 MB of <blockquote without the marker", n, () -> EmbedShortcode.embeddedContentQuote(quotes)))
                .isFalse();
        String youtube = "https://youtube.com/".repeat(n / 20);
        assertThat(bounded(
                        "1 MB of YouTube URLs without a path",
                        n,
                        () -> TestChain.standard().run("[embed]" + youtube + "[/embed]")))
                .startsWith("<p><a href=\"https://youtube.com/");
    }

    // --- prepend_attachment and wp_replace_insecure_home_url -----------------------------------------------

    @Test
    void aMegabyteOfInsecureHomeUrls() {
        int n = 1_000_000;
        String plain = "http://example.org".repeat(n / 18);
        assertThat(bounded(
                        "1 MB of http://example.org",
                        n,
                        () -> InsecureHomeUrl.replace(plain, "https://example.org", "https://example.org", true)))
                .isEqualTo("https://example.org".repeat(n / 18));
        String escaped = "http:\\/\\/example.org\\/".repeat(n / 24);
        assertThat(bounded(
                        "1 MB of escaped http:\\/\\/example.org",
                        n,
                        () -> InsecureHomeUrl.replace(escaped, "https://example.org", "https://example.org", true)))
                .isEqualTo("https:\\/\\/example.org\\/".repeat(n / 24));
        String prefixes = "http://example.or".repeat(n / 17);
        assertThat(bounded(
                        "1 MB of near misses",
                        n,
                        () -> InsecureHomeUrl.replace(prefixes, "https://example.org", "https://example.org", true)))
                .isEqualTo(prefixes);
    }
}
