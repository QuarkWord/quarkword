package org.quarkword.blocksrender.runtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.quarkword.blocks.BlockInstance;
import org.quarkword.blocks.BlockRenderContext;
import org.quarkword.blocks.BlockRenderer;
import org.quarkword.blocks.BlockType;
import org.quarkword.blocksrender.BlockContextFilter;
import org.quarkword.blocksrender.BlockDataFilter;
import org.quarkword.blocksrender.BlockOutputFilter;
import org.quarkword.blocksrender.BlockPreRender;
import org.quarkword.blocksrender.RenderScope;
import org.quarkword.lib.wpblocks.Block;
import org.quarkword.lib.wpblocks.WpBlocks;

/**
 * The pipeline against the render-pipeline reader's recorded outputs (RP-G1–RP-G23, RP-G89–RP-G91; {@code
 * g-pipeline.out}, {@code g-misc.out}). Where WordPress's output carries the layout classes of {@code core/group}
 * ({@code is-layout-flow wp-block-group-is-layout-flow}), those come from the block supports (E3, README D1) and are
 * left out here; everything else is byte for byte WordPress's.
 */
class PipelineTest {

    static String doBlocks(Pipeline pipeline, String content) {
        return ScopeAccess.run(() -> pipeline.doBlocks(content, TestBlocks.Context.NONE));
    }

    static String doBlocks(String content) {
        return doBlocks(TestBlocks.pipeline(), content);
    }

    static String doBlocks(List<String> filters, String content) {
        return doBlocks(TestBlocks.pipeline(filters), content);
    }

    /** Records the filter calls as the reader's trace hooks print them. */
    static final class Trace implements BlockPreRender, BlockDataFilter, BlockContextFilter, BlockOutputFilter {
        final List<String> lines = new ArrayList<>();

        @Override
        public Optional<String> preRender(
                Optional<String> previous, Block parsed, Optional<BlockInstance> parent, RenderScope scope) {
            lines.add("pre_render_block(" + TestBlocks.nm(parsed) + ", parent=" + TestBlocks.nm(parent) + ")");
            return previous;
        }

        @Override
        public Block filter(Block parsed, Block source, Optional<BlockInstance> parent, RenderScope scope) {
            lines.add("render_block_data(" + TestBlocks.nm(parsed) + ", parent=" + TestBlocks.nm(parent) + ")");
            return parsed;
        }

        @Override
        public ObjectNode filter(ObjectNode context, Block parsed, Optional<BlockInstance> parent, RenderScope scope) {
            lines.add("render_block_context(" + TestBlocks.nm(parsed) + ", parent=" + TestBlocks.nm(parent) + ", ctx="
                    + TestBlocks.j(context) + ")");
            return context;
        }

        @Override
        public String filter(String content, Block parsed, BlockInstance block, RenderScope scope) {
            lines.add("render_block(" + TestBlocks.nm(parsed) + ")");
            return content;
        }
    }

    static String traced(Trace trace, List<String> filters, String content) {
        Pipeline pipeline = new Pipeline(TestBlocks.types(), TestBlocks.filters(filters, List.of(trace)));
        return doBlocks(pipeline, content);
    }

    @Test
    void paragraphGetsItsClass() {
        Trace trace = new Trace();
        String out = traced(trace, List.of(), "<!-- wp:paragraph -->\n<p>Hello</p>\n<!-- /wp:paragraph -->");
        assertThat(out).isEqualTo("\n<p class=\"wp-block-paragraph\">Hello</p>\n");
        assertThat(trace.lines)
                .containsExactly(
                        "pre_render_block(core/paragraph, parent=none)",
                        "render_block_data(core/paragraph, parent=none)",
                        "render_block_context(core/paragraph, parent=none, ctx=[])",
                        "render_block(core/paragraph)");
    }

    @Test
    void groupThenParagraphOrder() {
        Trace trace = new Trace();
        String out = traced(
                trace,
                List.of(),
                "<!-- wp:group -->\n<div class=\"wp-block-group\"><!-- wp:paragraph -->\n<p>a</p>\n<!-- /wp:paragraph --></div>\n<!-- /wp:group -->");
        assertThat(out).isEqualTo("\n<div class=\"wp-block-group\">\n<p class=\"wp-block-paragraph\">a</p>\n</div>\n");
        assertThat(trace.lines)
                .containsExactly(
                        "pre_render_block(core/group, parent=none)",
                        "render_block_data(core/group, parent=none)",
                        "render_block_context(core/group, parent=none, ctx=[])",
                        "pre_render_block(core/paragraph, parent=core/group)",
                        "render_block_data(core/paragraph, parent=core/group)",
                        "render_block_context(core/paragraph, parent=core/group, ctx=[])",
                        "render_block(core/paragraph)",
                        "render_block(core/group)");
    }

    @Test
    void dynamicWrapsRenderedChildren() {
        Trace trace = new Trace();
        String out = traced(
                trace,
                List.of(),
                "<!-- wp:test/dyn --><b>x</b><!-- wp:paragraph --><p>1</p><!-- /wp:paragraph -->|<!-- wp:paragraph --><p>2</p><!-- /wp:paragraph --><b>y</b><!-- /wp:test/dyn -->");
        assertThat(out)
                .isEqualTo("<div class=\"dyn\" data-attrs=\"{&quot;label&quot;:&quot;L&quot;}\"><b>x</b>"
                        + "<p class=\"wp-block-paragraph\">1</p>|<p class=\"wp-block-paragraph\">2</p><b>y</b></div>");
        assertThat(trace.lines)
                .containsExactly(
                        "pre_render_block(test/dyn, parent=none)",
                        "render_block_data(test/dyn, parent=none)",
                        "render_block_context(test/dyn, parent=none, ctx=[])",
                        "pre_render_block(core/paragraph, parent=test/dyn)",
                        "render_block_data(core/paragraph, parent=test/dyn)",
                        "render_block_context(core/paragraph, parent=test/dyn, ctx=[])",
                        "render_block(core/paragraph)",
                        "pre_render_block(core/paragraph, parent=test/dyn)",
                        "render_block_data(core/paragraph, parent=test/dyn)",
                        "render_block_context(core/paragraph, parent=test/dyn, ctx=[])",
                        "render_block(core/paragraph)",
                        "render_block(test/dyn)");
    }

    /** RP-G4 and RP-G19: free text is a block with a null name and gets every filter. */
    @Test
    void freeTextIsABlock() {
        Trace trace = new Trace();
        String out = traced(trace, List.of(), "before\n<!-- wp:paragraph --><p>p</p><!-- /wp:paragraph -->\nafter");
        assertThat(out).isEqualTo("before\n<p class=\"wp-block-paragraph\">p</p>\nafter");
        assertThat(trace.lines)
                .containsExactly(
                        "pre_render_block(null, parent=none)",
                        "render_block_data(null, parent=none)",
                        "render_block_context(null, parent=none, ctx=[])",
                        "render_block(null)",
                        "pre_render_block(core/paragraph, parent=none)",
                        "render_block_data(core/paragraph, parent=none)",
                        "render_block_context(core/paragraph, parent=none, ctx=[])",
                        "render_block(core/paragraph)",
                        "pre_render_block(null, parent=none)",
                        "render_block_data(null, parent=none)",
                        "render_block_context(null, parent=none, ctx=[])",
                        "render_block(null)");
        // RP-G19: render_block sees the free text chunks as they are, "x" and "\n"
        List<String> seen = new ArrayList<>();
        BlockOutputFilter recorder = (content, parsed, block, scope) -> {
            seen.add(TestBlocks.j(
                            parsed.name() == null
                                    ? TestBlocks.JSON.nullNode()
                                    : TestBlocks.JSON.getNodeFactory().textNode(parsed.name()))
                    + "=" + TestBlocks.j(TestBlocks.JSON.getNodeFactory().textNode(content)));
            return content;
        };
        Pipeline pipeline = new Pipeline(TestBlocks.types(), TestBlocks.filters(List.of(), List.of(recorder)));
        doBlocks(pipeline, "x<!-- wp:paragraph --><p>p</p><!-- /wp:paragraph -->\n");
        assertThat(seen).containsExactly("null=\"x\"", "\"core/paragraph\"=\"<p>p</p>\"", "null=\"\\n\"");
    }

    @Test
    void voidDynamicBlockRendersItsAttributes() {
        assertThat(doBlocks("<!-- wp:test/dyn {\"label\":\"Z\"} /-->"))
                .isEqualTo("<div class=\"dyn\" data-attrs=\"{&quot;label&quot;:&quot;Z&quot;}\"></div>");
    }

    @Test
    void dynamicBlockReceivesDefaults() {
        assertThat(doBlocks("<!-- wp:test/dyn /-->"))
                .isEqualTo("<div class=\"dyn\" data-attrs=\"{&quot;label&quot;:&quot;L&quot;}\"></div>");
    }

    @Test
    void unregisteredBlockIsItsSavedHtml() {
        Trace trace = new Trace();
        String out =
                traced(trace, List.of(), "<!-- wp:nope/thing {\"a\":1} --><div>saved</div><!-- /wp:nope/thing -->");
        assertThat(out).isEqualTo("<div>saved</div>");
        assertThat(trace.lines).contains("render_block(nope/thing)");
    }

    @Test
    void unregisteredWrapperStillRendersItsChildren() {
        assertThat(
                        doBlocks(
                                "<!-- wp:nope/thing --><div><!-- wp:paragraph --><p>in</p><!-- /wp:paragraph --></div><!-- /wp:nope/thing -->"))
                .isEqualTo("<div><p class=\"wp-block-paragraph\">in</p></div>");
    }

    @Test
    void skipInnerBlocksRendersNoChild() {
        Trace trace = new Trace();
        String out = traced(
                trace,
                List.of(),
                "<!-- wp:test/skip --><div><!-- wp:paragraph --><p>in</p><!-- /wp:paragraph --></div><!-- /wp:test/skip -->");
        assertThat(out).isEqualTo("<s>content=\"\" inner=1</s>");
        assertThat(trace.lines)
                .containsExactly(
                        "pre_render_block(test/skip, parent=none)",
                        "render_block_data(test/skip, parent=none)",
                        "render_block_context(test/skip, parent=none, ctx=[])",
                        "render_block(test/skip)");
    }

    @Test
    void registeredStaticBlockIsItsSavedHtml() {
        assertThat(doBlocks("<!-- wp:test/static --><div>static</div><!-- /wp:test/static -->"))
                .isEqualTo("<div>static</div>");
    }

    @Test
    void emptyContentIsEmpty() {
        assertThat(doBlocks("")).isEqualTo("");
    }

    @Test
    void plainHtmlIsUnchanged() {
        assertThat(doBlocks("<p>x</p>\n\n<p>y</p>")).isEqualTo("<p>x</p>\n\n<p>y</p>");
    }

    /** RP-G13: a renderer's answer is a string; null counts as the empty string. */
    @Test
    void rendererResultsAreCast() {
        assertThat(doBlocks("<!-- wp:test/int /-->")).isEqualTo("42");
        assertThat(doBlocks("<!-- wp:test/null /-->")).isEqualTo("");
        assertThat(doBlocks("<!-- wp:test/false /-->")).isEqualTo("");
    }

    @Test
    void preRenderShortCircuitsAnInnerBlock() {
        Trace trace = new Trace();
        String out = traced(
                trace,
                List.of("pre"),
                "<!-- wp:group --><div class=\"wp-block-group\"><!-- wp:paragraph --><p>skip</p><!-- /wp:paragraph --><!-- wp:paragraph --><p>keep</p><!-- /wp:paragraph --></div><!-- /wp:group -->");
        assertThat(out).isEqualTo("<div class=\"wp-block-group\">[PRE]<p class=\"wp-block-paragraph\">keep</p></div>");
        assertThat(trace.lines)
                .containsExactly(
                        "pre_render_block(core/group, parent=none)",
                        "render_block_data(core/group, parent=none)",
                        "render_block_context(core/group, parent=none, ctx=[])",
                        "pre_render_block(core/paragraph, parent=core/group)",
                        "pre_render_block(core/paragraph, parent=core/group)",
                        "render_block_data(core/paragraph, parent=core/group)",
                        "render_block_context(core/paragraph, parent=core/group, ctx=[])",
                        "render_block(core/paragraph)",
                        "render_block(core/group)");
    }

    @Test
    void preRenderEmptyStringStillShortCircuits() {
        assertThat(doBlocks(
                        List.of("pre-empty"),
                        "<!-- wp:paragraph --><p>x</p><!-- /wp:paragraph -->|<!-- wp:test/dyn /-->"))
                .isEqualTo("|<div class=\"dyn\" data-attrs=\"{&quot;label&quot;:&quot;L&quot;}\"></div>");
    }

    @Test
    void dataFilterChangesALeafsAttributes() {
        assertThat(doBlocks(
                        List.of("data"),
                        "<!-- wp:group --><div><!-- wp:test/dyn {\"label\":\"orig\"} /--></div><!-- /wp:group -->"))
                .isEqualTo(
                        "<div><div class=\"dyn\" data-attrs=\"{&quot;label&quot;:&quot;FROM-FILTER&quot;}\"></div></div>");
        assertThat(doBlocks(List.of("data"), "<!-- wp:test/dyn {\"label\":\"orig\"} /-->"))
                .isEqualTo("<div class=\"dyn\" data-attrs=\"{&quot;label&quot;:&quot;FROM-FILTER&quot;}\"></div>");
    }

    @Test
    void dataFilterReplacesInnerContent() {
        assertThat(doBlocks(List.of("data-inner"), "<!-- wp:paragraph --><p>x</p><!-- /wp:paragraph -->"))
                .isEqualTo("<p class=\"wp-block-paragraph\">REPLACED</p>");
        assertThat(
                        doBlocks(
                                List.of("data-inner"),
                                "<!-- wp:group --><div><!-- wp:paragraph --><p>x</p><!-- /wp:paragraph --></div><!-- /wp:group -->"))
                .isEqualTo("<div><p class=\"wp-block-paragraph\">REPLACED</p></div>");
    }

    @Test
    void outputFiltersRunPlainThenNamed() {
        assertThat(doBlocks(
                        List.of("output", "output-dyn"),
                        "<!-- wp:test/dyn --><!-- wp:paragraph --><p>x</p><!-- /wp:paragraph --><!-- /wp:test/dyn -->"))
                .isEqualTo("[rb:test/dyn:inst]<div class=\"dyn\" data-attrs=\"{&quot;label&quot;:&quot;L&quot;}\">"
                        + "[rb:core/paragraph:inst]<p class=\"wp-block-paragraph\">x</p></div>[rbn]");
    }

    @Test
    void whitespaceBetweenInnerBlocksIsKept() {
        assertThat(
                        doBlocks(
                                "<!-- wp:group --><div>\n\t<!-- wp:paragraph --><p>a</p><!-- /wp:paragraph -->\n\n  <!-- wp:paragraph --><p>b</p><!-- /wp:paragraph -->\n</div><!-- /wp:group -->"))
                .isEqualTo(
                        "<div>\n\t<p class=\"wp-block-paragraph\">a</p>\n\n  <p class=\"wp-block-paragraph\">b</p>\n</div>");
    }

    /** RP-G21: the instance's shapes for a nested block. */
    @Test
    void instanceShapes() {
        Block parsed = WpBlocks.parse(
                        "<!-- wp:group {\"tagName\":\"main\"} --><main class=\"wp-block-group\">A<!-- wp:paragraph --><p>x</p><!-- /wp:paragraph -->B</main><!-- /wp:group -->")
                .get(0);
        ScopeAccess.run(() -> {
            RenderedBlock block = new RenderedBlock(
                    parsed, TestBlocks.JSON.createObjectNode(), TestBlocks.types(), TestBlocks.pipeline());
            assertThat(block.name()).contains("core/group");
            assertThat(block.innerHtml()).isEqualTo("<main class=\"wp-block-group\">AB</main>");
            assertThat(block.innerContent()).containsExactly("<main class=\"wp-block-group\">A", null, "B</main>");
            assertThat(block.innerBlocks()).hasSize(1);
            assertThat(TestBlocks.j(block.parsedBlock().attributes())).isEqualTo("{\"tagName\":\"main\"}");
            assertThat(TestBlocks.j(block.attributes())).isEqualTo("{\"tagName\":\"main\"}");
            assertThat(block.innerBlocks().get(0).innerBlocks()).isEmpty();
            assertThat(block.type()).isPresent();
            assertThat(block.context().isEmpty()).isTrue();
            return null;
        });
    }

    /** RP-G22: a non-dynamic render uses the saved HTML even for a dynamic type. */
    @Test
    void nonDynamicRenderUsesSavedHtml() {
        Block parsed = WpBlocks.parse("<!-- wp:test/dyn --><em>saved</em><!-- /wp:test/dyn -->")
                .get(0);
        ScopeAccess.run(() -> {
            RenderedBlock saved = new RenderedBlock(
                    parsed, TestBlocks.JSON.createObjectNode(), TestBlocks.types(), TestBlocks.pipeline());
            assertThat(saved.render(false)).isEqualTo("<em>saved</em>");
            RenderedBlock dynamic = new RenderedBlock(
                    parsed, TestBlocks.JSON.createObjectNode(), TestBlocks.types(), TestBlocks.pipeline());
            assertThat(dynamic.render(true))
                    .isEqualTo(
                            "<div class=\"dyn\" data-attrs=\"{&quot;label&quot;:&quot;L&quot;}\"><em>saved</em></div>");
            return null;
        });
    }

    /** RP-G23: the post and the block to render are restored after the callback. */
    @Test
    void postAndBlockToRenderAreRestored() {
        ScopeAccess.run(() -> {
            RenderScope scope = ScopeAccess.current();
            String out = TestBlocks.pipeline().doBlocks("<!-- wp:test/postswap /-->", TestBlocks.Context.of(7, "page"));
            assertThat(out).isEqualTo("<u>btr=test/postswap</u>");
            assertThat(scope.blockToRender()).isEmpty();
            assertThat(scope.currentPost()).isEmpty();
            return null;
        });
        // with the post on the scope rather than the context, it is still there afterwards
        ScopeAccess.run(() -> {
            RenderScope scope = ScopeAccess.current();
            return scope.withPost(Optional.of(TestBlocks.post(7, "page")), () -> {
                TestBlocks.pipeline().doBlocks("<!-- wp:test/postswap /-->", TestBlocks.Context.NONE);
                assertThat(scope.currentPost().map(p -> p.id().value())).contains(7L);
                return null;
            });
        });
    }

    /** RP-G89–RP-G91: a block whose output is white space gives its assets back. */
    @Test
    void emptyOutputRollsBackAssets() {
        ScopeAccess.run(() -> {
            Pipeline pipeline = TestBlocks.pipeline();
            RenderScope scope = ScopeAccess.current();
            pipeline.doBlocks("<!-- wp:test/enq {\"out\":\"  \\n\"} /-->", TestBlocks.Context.NONE);
            assertThat(scope.assets().styles()).isEmpty();
            pipeline.doBlocks("<!-- wp:test/enq {\"out\":\"<b>x</b>\"} /-->", TestBlocks.Context.NONE);
            assertThat(scope.assets().styles()).containsExactly("qw-a");
            // RP-G90: a paragraph queues wp-block-paragraph
            pipeline.doBlocks("<!-- wp:paragraph --><p>x</p><!-- /wp:paragraph -->", TestBlocks.Context.NONE);
            assertThat(scope.assets().styles()).containsExactly("qw-a", "wp-block-paragraph");
            // queued once only
            pipeline.doBlocks("<!-- wp:paragraph --><p>y</p><!-- /wp:paragraph -->", TestBlocks.Context.NONE);
            assertThat(scope.assets().styles()).containsExactly("qw-a", "wp-block-paragraph");
            return null;
        });
        ScopeAccess.run(() -> {
            RenderScope scope = ScopeAccess.current();
            // RP-G91: an empty paragraph renders "" and leaves wp-block-paragraph unqueued
            assertThat(TestBlocks.pipeline().doBlocks("<!-- wp:paragraph /-->", TestBlocks.Context.NONE))
                    .isEqualTo("");
            assertThat(scope.assets().styles()).isEmpty();
            // a whitespace-only group with a paragraph inside gives back the children's assets too
            assertThat(TestBlocks.pipeline()
                            .doBlocks(
                                    "<!-- wp:group --> <!-- wp:paragraph /--> <!-- /wp:group -->",
                                    TestBlocks.Context.NONE))
                    .isEqualTo("  ");
            assertThat(scope.assets().styles()).isEmpty();
            return null;
        });
    }

    /** Review Focus 2: a renderer that throws leaves the scope as it was. */
    @Test
    void aThrowingRendererRestoresTheScope() {
        BlockType boom =
                BlockType.builder("test/boom").styleHandles(List.of("qw-boom")).build();
        BlockRenderer thrower = new TestBlocks.Renderer("test/boom", false, c -> {
            throw new IllegalStateException("boom");
        });
        BlockTypes base = TestBlocks.types();
        BlockTypes types = new BlockTypes(
                name -> "test/boom".equals(name) ? Optional.of(boom) : base.find(name),
                name -> "test/boom".equals(name) ? Optional.of(thrower) : base.renderer(name),
                type -> type == boom ? TestBlocks.JSON.createObjectNode() : base.attributes(type));
        Pipeline pipeline = new Pipeline(types, TestBlocks.filters(List.of(), List.of()));
        ScopeAccess.run(() -> {
            RenderScope scope = ScopeAccess.current();
            scope.withPost(Optional.of(TestBlocks.post(7, "post")), () -> {
                assertThatThrownBy(() -> pipeline.doBlocks(
                                "<!-- wp:paragraph --><p>a</p><!-- /wp:paragraph --><!-- wp:test/boom /-->",
                                TestBlocks.Context.of(8, "page")))
                        .isInstanceOf(IllegalStateException.class)
                        .hasMessage("boom");
                assertThat(scope.blockToRender()).isEmpty();
                assertThat(scope.currentPost().map(p -> p.id().value())).contains(7L);
                // the failed block never finished, so its style was never enqueued
                assertThat(scope.assets().styles()).containsExactly("wp-block-paragraph");
                // the next render in the request works
                assertThat(pipeline.doBlocks("<!-- wp:test/dyn /-->", TestBlocks.Context.NONE))
                        .isEqualTo("<div class=\"dyn\" data-attrs=\"{&quot;label&quot;:&quot;L&quot;}\"></div>");
                return null;
            });
            return null;
        });
    }

    /** The renderer sees the inner content, the context and the instance through the render context. */
    @Test
    void renderContextCarriesContentContextAndInstance() {
        List<BlockRenderContext> seen = new ArrayList<>();
        BlockType spy =
                BlockType.builder("test/spy").usesContext(List.of("test/x")).build();
        BlockRenderer renderer = new TestBlocks.Renderer("test/spy", false, c -> {
            seen.add(c);
            return "[" + c.content() + "]";
        });
        BlockTypes base = TestBlocks.types();
        BlockTypes types = new BlockTypes(
                name -> "test/spy".equals(name) ? Optional.of(spy) : base.find(name),
                name -> "test/spy".equals(name) ? Optional.of(renderer) : base.renderer(name),
                type -> type == spy ? TestBlocks.JSON.createObjectNode() : base.attributes(type));
        Pipeline pipeline = new Pipeline(types, TestBlocks.filters(List.of(), List.of()));
        String out = ScopeAccess.run(() -> pipeline.doBlocks(
                "<!-- wp:test/provider {\"x\":\"v\"} --><!-- wp:test/spy -->a<!-- wp:paragraph --><p>p</p><!-- /wp:paragraph -->b<!-- /wp:test/spy --><!-- /wp:test/provider -->",
                TestBlocks.Context.of(3, "post")));
        assertThat(out).isEqualTo("<section ctx=\"[]\">[a<p class=\"wp-block-paragraph\">p</p>b]</section>");
        assertThat(seen).hasSize(1);
        BlockRenderContext call = seen.get(0);
        assertThat(call.name()).isEqualTo("test/spy");
        assertThat(call.postId()).hasValue(3L);
        assertThat(call.content()).isEqualTo("a<p class=\"wp-block-paragraph\">p</p>b");
        assertThat(TestBlocks.j(call.blockContext())).isEqualTo("{\"test/x\":\"v\"}");
        assertThat(call.block()).isPresent();
        assertThat(call.block().get().name()).contains("test/spy");
        assertThat(call.block().get().innerBlocks()).hasSize(1);
        assertThat(TestBlocks.j(call.block().get().availableContext()))
                .isEqualTo("{\"postId\":3,\"postType\":\"post\",\"test/x\":\"v\"}");
    }

    /** The parser drops a block whose whole inner HTML is "0"; other zeros stay. */
    @Test
    void zeroInnerHtmlIsDroppedByTheParser() {
        assertThat(doBlocks("<!-- wp:paragraph -->0<!-- /wp:paragraph -->")).isEqualTo("");
        assertThat(doBlocks("<!-- wp:paragraph --> 0<!-- /wp:paragraph -->")).isEqualTo(" 0");
        assertThat(doBlocks("0")).isEqualTo("0");
        assertThat(doBlocks("x<!-- wp:paragraph /-->0")).isEqualTo("x0");
    }

    // --- fix round: the pre-render chain and the named output filters' names ------------------------------------

    /**
     * {@code pre_render_block} is a filter chain: the later callback sees the earlier answer and may replace it, so
     * {@code ["pre","pre-empty"]} on a "skip" paragraph gives {@code ""} and the reverse order {@code "[PRE]"}
     * (php on the module's harness, parity cases {@code t4-pre-order-1/2}).
     */
    @Test
    void laterPreRenderBeanOverridesAnEarlierOne() {
        String content = "<!-- wp:paragraph --><p>skip</p><!-- /wp:paragraph -->";
        assertThat(doBlocks(List.of("pre", "pre-empty"), content)).isEqualTo("");
        assertThat(doBlocks(List.of("pre-empty", "pre"), content)).isEqualTo("[PRE]");
        // nested, the same: the inner paragraph's answer is the chain's last
        String nested =
                "<!-- wp:test/dyn --><!-- wp:paragraph --><p>skip</p><!-- /wp:paragraph --><!-- /wp:test/dyn -->";
        assertThat(doBlocks(List.of("pre", "pre-empty"), nested))
                .isEqualTo("<div class=\"dyn\" data-attrs=\"{&quot;label&quot;:&quot;L&quot;}\"></div>");
        assertThat(doBlocks(List.of("pre-empty", "pre"), nested))
                .isEqualTo("<div class=\"dyn\" data-attrs=\"{&quot;label&quot;:&quot;L&quot;}\">[PRE]</div>");
    }

    /** A pass-through bean keeps the previous answer; a bean that clears it lets the block render. */
    @Test
    void preRenderChainPassesThePreviousAnswerOn() {
        BlockPreRender answer = (previous, parsed, parent, scope) -> Optional.of("[A]");
        BlockPreRender clear = (previous, parsed, parent, scope) -> Optional.empty();
        String content = "<!-- wp:paragraph --><p>x</p><!-- /wp:paragraph -->";
        Pipeline kept = new Pipeline(TestBlocks.types(), TestBlocks.filters(List.of(), List.of(answer, new Trace())));
        assertThat(doBlocks(kept, content)).isEqualTo("[A]");
        Pipeline cleared = new Pipeline(TestBlocks.types(), TestBlocks.filters(List.of(), List.of(answer, clear)));
        assertThat(doBlocks(cleared, content)).isEqualTo("<p class=\"wp-block-paragraph\">x</p>");
    }

    /** {@code @ForBlock({})} fails at start-up with a clear message; a name listed twice runs the bean once. */
    @Test
    void forBlockNamesAreDistinctAndNeverEmpty() {
        assertThat(Pipeline.forBlockNames(new String[] {"core/paragraph", "", "core/paragraph"}, "x.Y"))
                .containsExactly("core/paragraph", "");
        assertThatThrownBy(() -> Pipeline.forBlockNames(new String[0], "org.example.MyFilter"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("org.example.MyFilter")
                .hasMessageContaining("@ForBlock({})")
                .hasMessageContaining("never run");
    }
}
