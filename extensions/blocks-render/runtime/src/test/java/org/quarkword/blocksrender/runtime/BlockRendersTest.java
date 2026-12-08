package org.quarkword.blocksrender.runtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import org.junit.jupiter.api.Test;
import org.quarkword.blocks.BlockInstance;
import org.quarkword.blocks.BlockRenderer;
import org.quarkword.blocks.BlockSupports;
import org.quarkword.blocks.BlockType;
import org.quarkword.blocksrender.BlockContextFilter;
import org.quarkword.blocksrender.BlockDataFilter;
import org.quarkword.blocksrender.BlockPreRender;
import org.quarkword.blocksrender.BlockRenders;
import org.quarkword.blocksrender.RenderScope;
import org.quarkword.core.RenderPost;
import org.quarkword.lib.wpblocks.Block;
import org.quarkword.lib.wpblocks.BlockParseException;
import org.quarkword.lib.wpblocks.WpBlocks;

/** The public render API: {@code new WP_Block(...)->render()}, the inner render with context overrides, loop items. */
class BlockRendersTest {

    /** Marks every pre-render, data and context filter call with the block's name. */
    static final class Marks implements BlockPreRender, BlockDataFilter, BlockContextFilter {
        final List<String> calls = new ArrayList<>();

        @Override
        public Optional<String> preRender(
                Optional<String> previous, Block parsed, Optional<BlockInstance> parent, RenderScope scope) {
            calls.add("pre " + TestBlocks.nm(parsed));
            return previous;
        }

        @Override
        public Block filter(Block parsed, Block source, Optional<BlockInstance> parent, RenderScope scope) {
            calls.add("data " + TestBlocks.nm(parsed));
            return parsed;
        }

        @Override
        public ObjectNode filter(ObjectNode context, Block parsed, Optional<BlockInstance> parent, RenderScope scope) {
            calls.add("context " + TestBlocks.nm(parsed));
            return context;
        }
    }

    /** The module's test types plus {@code extra} types with their renderers. */
    static BlockTypes typesWith(List<BlockType> extra, Map<String, BlockRenderer> renderers) {
        BlockTypes base = TestBlocks.types();
        Map<String, BlockType> added = new LinkedHashMap<>();
        for (BlockType type : extra) {
            added.put(type.name(), type);
        }
        return new BlockTypes(
                name -> added.containsKey(name) ? Optional.of(added.get(name)) : base.find(name),
                name -> renderers.containsKey(name) ? Optional.of(renderers.get(name)) : base.renderer(name),
                type -> added.containsKey(type.name()) ? BlockSupports.attributes(type) : base.attributes(type));
    }

    static Block parse(String content) {
        return WpBlocks.parse(content).get(0);
    }

    @Test
    void instanceSkipsTheBlockOwnFilters() {
        Marks marks = new Marks();
        Pipeline pipeline = new Pipeline(TestBlocks.types(), TestBlocks.filters(List.of(), List.of(marks)));
        BlockRenders renders = new PipelineBlockRenders(pipeline);
        Block parsed =
                parse("<!-- wp:test/dyn {\"label\":\"x\"} --><div><!-- wp:paragraph --><p>a</p><!-- /wp:paragraph -->"
                        + "<!-- wp:test/static --><p>b</p><!-- /wp:test/static --></div><!-- /wp:test/dyn -->");
        String out = ScopeAccess.run(() -> renders.render(parsed, TestBlocks.object("{}"), true));
        assertThat(out)
                .isEqualTo("<div class=\"dyn\" data-attrs=\"{&quot;label&quot;:&quot;x&quot;}\"><div>"
                        + "<p class=\"wp-block-paragraph\">a</p><p>b</p></div></div>");
        // nothing for test/dyn itself; each filter once per inner block
        assertThat(marks.calls)
                .containsExactly(
                        "pre core/paragraph",
                        "data core/paragraph",
                        "context core/paragraph",
                        "pre test/static",
                        "data test/static",
                        "context test/static");
    }

    @Test
    void instanceTakesExactlyTheGivenContext() {
        BlockRenders renders = new PipelineBlockRenders(TestBlocks.pipeline());
        ObjectNode available = TestBlocks.object("{\"postId\":5,\"test/x\":\"q\",\"other\":true}");
        BlockInstance instance = renders.instance(Block.of("test/consumer"), available);
        // the used keys in the type's order; everything given stays available
        assertThat(instance.context()).isEqualTo(TestBlocks.object("{\"test/x\":\"q\",\"postId\":5}"));
        assertThat(instance.availableContext()).isEqualTo(available);
        // the instance keeps its own copy
        available.put("test/x", "changed");
        assertThat(instance.context().path("test/x").asText()).isEqualTo("q");
        // no current post adds postId: the context is exactly what was given
        BlockInstance bare = renders.instance(Block.of("test/consumer"), TestBlocks.object("{}"));
        String rendered = ScopeAccess.run(
                () -> ScopeAccess.currentImpl().withPost(Optional.of(TestBlocks.post(9, "post")), () -> bare.render()));
        assertThat(rendered).isEqualTo("<i ctx=\"[]\"></i>");
    }

    @Test
    void loopItemsSetTheCurrentPostAndTheContextTogether() {
        BlockRenders[] renders = new BlockRenders[1];
        BlockType loop = BlockType.builder("qw-test/loop")
                .attributes(TestBlocks.object("{\"q\":{\"type\":\"string\",\"default\":\"Q\"}}"))
                .providesContext(TestBlocks.object("{\"qw-test/q\":\"q\"}"))
                .build();
        BlockType probe = BlockType.builder("qw-test/probe")
                .usesContext(List.of("postId", "qw-test/q"))
                .build();
        Map<String, BlockRenderer> renderers = new LinkedHashMap<>();
        renderers.put("qw-test/loop", new TestBlocks.Renderer("qw-test/loop", true, c -> {
            StringBuilder out = new StringBuilder();
            for (long id : new long[] {10, 11}) {
                RenderPost post = TestBlocks.post(id, "post");
                out.append(renders[0].withLoopPost(
                        post,
                        () -> renders[0].renderInner(
                                c.block().orElseThrow(),
                                TestBlocks.object("{\"postId\":" + id + ",\"postType\":\"post\"}"))));
            }
            // the loop's post and flag are restored after each item
            RequestRenderScope scope = ScopeAccess.currentImpl();
            return out + "|" + scope.currentPost().map(p -> p.id().value()).orElse(0L) + ":" + scope.inTheLoop();
        }));
        renderers.put("qw-test/probe", new TestBlocks.Renderer("qw-test/probe", false, c -> {
            RequestRenderScope scope = ScopeAccess.currentImpl();
            return c.blockContext().path("postId").asText() + ":"
                    + scope.currentPost().map(p -> p.id().value()).orElse(0L) + ":"
                    + c.blockContext().path("qw-test/q").asText() + ":" + scope.inTheLoop();
        }));
        Pipeline pipeline =
                new Pipeline(typesWith(List.of(loop, probe), renderers), TestBlocks.filters(List.of(), List.of()));
        renders[0] = new PipelineBlockRenders(pipeline);
        String out = ScopeAccess.run(() -> pipeline.doBlocks(
                "<!-- wp:qw-test/loop --><ul><!-- wp:qw-test/probe /--></ul><!-- /wp:qw-test/loop -->",
                TestBlocks.Context.of(5, "page")));
        // each item: its own postId in the context and itself as the current post; the loop's own context is not
        // passed on, as in WordPress
        assertThat(out).isEqualTo("<ul>10:10::true</ul><ul>11:11::true</ul>|5:false");
    }

    /** A loop renderer that renders its inner blocks once per id with postId and postType, as post-template does. */
    private static BlockRenderer loopOver(String name, long[] ids, BlockRenders[] renders) {
        return new TestBlocks.Renderer(name, true, c -> {
            StringBuilder out = new StringBuilder();
            for (long id : ids) {
                out.append('[')
                        .append(renders[0].renderInner(
                                c.block().orElseThrow(),
                                TestBlocks.object("{\"postId\":" + id + ",\"postType\":\"post\"}")))
                        .append(']');
            }
            return out.toString();
        });
    }

    /** Prints the context it receives, then its inner content. */
    private static BlockRenderer probe(String name) {
        return new TestBlocks.Renderer(name, false, c -> "P" + TestBlocks.j(c.blockContext()) + c.content());
    }

    @Test
    void renderInnerGivesTheContextWordPressGives() {
        // the values of a php run of WordPress 7.1.3 doing what post-template does per item: an empty available context
        // for the core/null copy and a render_block_context callback at priority 1 adding postId and postType
        BlockRenders[] renders = new BlockRenders[1];
        BlockType outer = BlockType.builder("qw/outer")
                .attributes(TestBlocks.object("{\"o\":{\"type\":\"string\"}}"))
                .providesContext(TestBlocks.object("{\"qw/outer\":\"o\"}"))
                .build();
        BlockType loop = BlockType.builder("qw/loop")
                .attributes(TestBlocks.object("{\"q\":{\"type\":\"string\"}}"))
                .providesContext(TestBlocks.object("{\"qw/q\":\"q\"}"))
                .usesContext(List.of("qw/outer"))
                .build();
        BlockType probe = BlockType.builder("qw/probe")
                .usesContext(List.of("qw/q", "qw/outer", "postId"))
                .build();
        Map<String, BlockRenderer> renderers = new LinkedHashMap<>();
        renderers.put("qw/loop", loopOver("qw/loop", new long[] {10, 11}, renders));
        renderers.put("qw/probe", probe("qw/probe"));
        Pipeline pipeline = new Pipeline(
                typesWith(List.of(outer, loop, probe), renderers), TestBlocks.filters(List.of(), List.of()));
        renders[0] = new PipelineBlockRenders(pipeline);
        String out = ScopeAccess.run(() -> pipeline.doBlocks(
                "<!-- wp:qw/outer {\"o\":\"O\"} --><!-- wp:qw/loop {\"q\":\"Q\"} --><i><!-- wp:qw/probe --><u>"
                        + "<!-- wp:qw/probe /--></u><!-- /wp:qw/probe --></i><!-- /wp:qw/loop --><!-- /wp:qw/outer -->",
                TestBlocks.Context.NONE));
        // postType reaches the blocks too, used or not; the loop's and the ancestors' context do not
        assertThat(out)
                .isEqualTo(
                        "[<i>P{\"postId\":10,\"postType\":\"post\"}<u>P{\"postId\":10,\"postType\":\"post\"}</u></i>]"
                                + "[<i>P{\"postId\":11,\"postType\":\"post\"}<u>P{\"postId\":11,\"postType\":\"post\"}</u></i>]");
    }

    @Test
    void aNestedLoopPutsItsOverridesOnTop() {
        // php run of WordPress 7.1.3: a loop item holding a second loop, each with its own priority-1 callback; and a
        // do_blocks run by a block inside an item, whose top-level block keeps only the keys it uses
        BlockRenders[] renders = new BlockRenders[1];
        BlockType probe =
                BlockType.builder("qw/probe").usesContext(List.of("postId")).build();
        Map<String, BlockRenderer> renderers = new LinkedHashMap<>();
        renderers.put("qw/loop", loopOver("qw/loop", new long[] {10, 11}, renders));
        renderers.put("qw/inner", loopOver("qw/inner", new long[] {20}, renders));
        renderers.put("qw/probe", probe("qw/probe"));
        Pipeline[] pipeline = new Pipeline[1];
        renderers.put(
                "qw/content",
                new TestBlocks.Renderer(
                        "qw/content",
                        false,
                        c -> pipeline[0].doBlocks("<!-- wp:qw/probe /-->", TestBlocks.Context.NONE)));
        List<BlockType> types = List.of(
                BlockType.builder("qw/loop").build(),
                BlockType.builder("qw/inner").build(),
                BlockType.builder("qw/content").build(),
                probe);
        pipeline[0] = new Pipeline(typesWith(types, renderers), TestBlocks.filters(List.of(), List.of()));
        renders[0] = new PipelineBlockRenders(pipeline[0]);
        String nested = ScopeAccess.run(() -> pipeline[0].doBlocks(
                "<!-- wp:qw/loop --><!-- wp:qw/probe /--><!-- wp:qw/inner --><!-- wp:qw/probe /--><!-- /wp:qw/inner -->"
                        + "<!-- wp:qw/probe /--><!-- /wp:qw/loop -->",
                TestBlocks.Context.NONE));
        assertThat(nested)
                .isEqualTo("[P{\"postId\":10,\"postType\":\"post\"}[P{\"postId\":20,\"postType\":\"post\"}]"
                        + "P{\"postId\":10,\"postType\":\"post\"}][P{\"postId\":11,\"postType\":\"post\"}"
                        + "[P{\"postId\":20,\"postType\":\"post\"}]P{\"postId\":11,\"postType\":\"post\"}]");
        String throughDoBlocks = ScopeAccess.run(() -> pipeline[0].doBlocks(
                "<!-- wp:qw/loop --><!-- wp:qw/content /--><!-- /wp:qw/loop -->", TestBlocks.Context.NONE));
        assertThat(throughDoBlocks).isEqualTo("[P{\"postId\":10}][P{\"postId\":11}]");
        // the layers are gone after the loop
        assertThat(ScopeAccess.run(() -> pipeline[0].doBlocks("<!-- wp:qw/probe /-->", TestBlocks.Context.NONE)))
                .isEqualTo("P[]");
    }

    /** {@code depth} test/static blocks, each holding the next, around an x. */
    private static String nested(int depth) {
        return "<!-- wp:test/static -->".repeat(depth) + "x" + "<!-- /wp:test/static -->".repeat(depth);
    }

    @Test
    void parseBlocksParsesAsThePipeline() {
        BlockRenders renders = new PipelineBlockRenders(
                new Pipeline(TestBlocks.types(), TestBlocks.filters(List.of(), List.of()), Pipeline.parseOptions(40)));
        // the 0 chunk that ends a top-level block is dropped, as WordPress's parser drops it
        String zero = "<!-- wp:test/static --><b>x</b><!-- wp:test/static /-->0<!-- /wp:test/static -->";
        List<Block> parsed = renders.parseBlocks(zero);
        assertThat(WpBlocks.parse(zero).get(0).innerContent()).containsExactly("<b>x</b>", null, "0");
        assertThat(parsed.get(0).innerContent()).containsExactly("<b>x</b>", null);
        String three = "<!-- wp:test/static --><!-- wp:test/static -->0<!-- wp:test/static /--><!-- /wp:test/static -->"
                + "<!-- /wp:test/static -->";
        // a 0 chunk before an inner block is dropped at every level
        assertThat(WpBlocks.parse(three).get(0).innerBlocks().get(0).innerContent())
                .startsWith("0");
        assertThat(renders.parseBlocks(three).get(0).innerBlocks().get(0).innerContent())
                .doesNotContain("0")
                .startsWith((String) null);
        String deep = "<!-- wp:test/static -->".repeat(41) + "<!-- /wp:test/static -->".repeat(41);
        // outside a render the pipeline's own cap throws, as do_blocks does
        assertThatThrownBy(() -> renders.parseBlocks(deep)).isInstanceOf(BlockParseException.class);
        ScopeAccess.run(() -> {
            RequestRenderScope scope = ScopeAccess.currentImpl();
            scope.takeLevels(37);
            // inside a render the levels left are the cap: three parse, four give nothing
            assertThat(renders.parseBlocks(nested(3))).hasSize(1);
            assertThat(renders.parseBlocks(nested(4))).isEmpty();
            assertThat(renders.parseBlocks(deep)).isEmpty();
            scope.releaseLevels(37);
            return null;
        });
    }

    @Test
    void renderInnerRunsTheOutputFiltersForTheNullCopy() {
        List<String> seen = new ArrayList<>();
        Pipeline.FilterSet filters = new Pipeline.FilterSet(
                List.of(),
                List.of(),
                List.of(),
                List.of((content, parsed, block, scope) -> {
                    seen.add(TestBlocks.nm(parsed));
                    return content;
                }),
                Map.of());
        BlockRenders[] renders = new BlockRenders[1];
        Map<String, BlockRenderer> renderers = Map.of(
                "test/skip",
                new TestBlocks.Renderer(
                        "test/skip",
                        true,
                        c -> renders[0].renderInner(c.block().orElseThrow(), TestBlocks.object("{}"))));
        Pipeline pipeline = new Pipeline(typesWith(List.of(), renderers), filters);
        renders[0] = new PipelineBlockRenders(pipeline);
        String out = ScopeAccess.run(() -> pipeline.doBlocks(
                "<!-- wp:test/skip --><ol>0<!-- wp:test/static --><b>s</b><!-- /wp:test/static --></ol><!-- /wp:test/skip -->",
                TestBlocks.Context.NONE));
        assertThat(out).isEqualTo("<ol>0<b>s</b></ol>");
        assertThat(seen).containsExactly("test/static", "core/null", "test/skip");
    }

    @Test
    void nonDynamicRenderSkipsTheRenderer() {
        BlockRenders renders = new PipelineBlockRenders(TestBlocks.pipeline());
        Block parsed = parse("<!-- wp:test/dyn --><div><!-- wp:paragraph --><p>a</p><!-- /wp:paragraph --></div>"
                + "<!-- /wp:test/dyn -->");
        assertThat(ScopeAccess.run(() -> renders.render(parsed, TestBlocks.object("{}"), false)))
                .isEqualTo("<div><p class=\"wp-block-paragraph\">a</p></div>");
        assertThat(ScopeAccess.run(() -> renders.render(parsed, TestBlocks.object("{}"), true)))
                .isEqualTo("<div class=\"dyn\" data-attrs=\"{&quot;label&quot;:&quot;L&quot;}\">"
                        + "<div><p class=\"wp-block-paragraph\">a</p></div></div>");
    }

    @Test
    void instanceRenderTwiceRendersTwice() {
        BlockType counted = BlockType.builder("qw-test/id").build();
        Function<String, String> body = content -> ScopeAccess.current().uniqueId("i-") + content;
        Map<String, BlockRenderer> renderers =
                Map.of("qw-test/id", new TestBlocks.Renderer("qw-test/id", false, c -> body.apply(c.content())));
        Pipeline pipeline =
                new Pipeline(typesWith(List.of(counted), renderers), TestBlocks.filters(List.of(), List.of()));
        BlockRenders renders = new PipelineBlockRenders(pipeline);
        BlockInstance instance = renders.instance(
                parse("<!-- wp:qw-test/id --><b><!-- wp:qw-test/id /--></b><!-- /wp:qw-test/id -->"),
                TestBlocks.object("{}"));
        List<String> outputs = ScopeAccess.run(() -> List.of(instance.render(), instance.render(), instance.render()));
        // WordPress renders again: the same markup, with the ids the inner and outer renderers take advancing
        assertThat(outputs).containsExactly("i-2<b>i-1</b>", "i-4<b>i-3</b>", "i-6<b>i-5</b>");
    }

    @Test
    void withLoopPostRestoresThePostAndTheFlagWhateverHappens() {
        BlockRenders renders = new PipelineBlockRenders(TestBlocks.pipeline());
        ScopeAccess.run(() -> {
            RequestRenderScope scope = ScopeAccess.currentImpl();
            assertThat(scope.inTheLoop()).isFalse();
            assertThatThrownBy(() -> renders.withLoopPost(TestBlocks.post(3, "post"), () -> {
                        assertThat(scope.inTheLoop()).isTrue();
                        assertThat(scope.currentPost().orElseThrow().id().value())
                                .isEqualTo(3);
                        throw new IllegalStateException("boom");
                    }))
                    .hasMessage("boom");
            assertThat(scope.inTheLoop()).isFalse();
            assertThat(scope.currentPost()).isEmpty();
            // nested loops (a query inside a query) restore the outer item
            renders.withLoopPost(TestBlocks.post(1, "post"), () -> {
                renders.withLoopPost(TestBlocks.post(2, "post"), () -> null);
                assertThat(scope.inTheLoop()).isTrue();
                assertThat(scope.currentPost().orElseThrow().id().value()).isEqualTo(1);
                return null;
            });
            return null;
        });
    }

    @Test
    void renderInnerWantsAnInstanceOfThePipeline() {
        BlockRenders renders = new PipelineBlockRenders(TestBlocks.pipeline());
        BlockInstance foreign = new BlockInstance() {
            @Override
            public Optional<String> name() {
                return Optional.empty();
            }

            @Override
            public Optional<BlockType> type() {
                return Optional.empty();
            }

            @Override
            public ObjectNode attributes() {
                return TestBlocks.object("{}");
            }

            @Override
            public ObjectNode context() {
                return TestBlocks.object("{}");
            }

            @Override
            public ObjectNode availableContext() {
                return TestBlocks.object("{}");
            }

            @Override
            public Block parsedBlock() {
                return Block.freeform("x");
            }

            @Override
            public List<BlockInstance> innerBlocks() {
                return List.of();
            }

            @Override
            public String innerHtml() {
                return "x";
            }

            @Override
            public List<String> innerContent() {
                return List.of("x");
            }
        };
        assertThatThrownBy(() -> renders.renderInner(foreign, TestBlocks.object("{}")))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
