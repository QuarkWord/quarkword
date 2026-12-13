package org.quarkword.blocksrender.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.node.ObjectNode;
import io.quarkus.arc.Arc;
import io.quarkus.arc.ManagedContext;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.List;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.blocks.BlockInstance;
import org.quarkword.blocks.BlockRenderContext;
import org.quarkword.blocks.BlockRenderer;
import org.quarkword.blocks.BlockRendering;
import org.quarkword.blocks.BlockType;
import org.quarkword.blocks.BlockTypeProvider;
import org.quarkword.blocksrender.BlockContextFilter;
import org.quarkword.blocksrender.BlockOutputFilter;
import org.quarkword.blocksrender.BlockRenders;
import org.quarkword.blocksrender.ForBlock;
import org.quarkword.blocksrender.RenderScope;
import org.quarkword.blocksrender.runtime.Pipeline;
import org.quarkword.core.RenderContext;
import org.quarkword.core.SiteId;
import org.quarkword.core.WordPressPriority;
import org.quarkword.lib.wpblocks.Block;
import org.quarkword.lib.wpblocks.WpBlocks;

/**
 * The pipeline wired by CDI: the registry's types and renderers, the filter beans by priority, {@code @ForBlock}
 * read from the bean's qualifiers, the paragraph class filter, and the blocks module's {@code BlockRendering} served
 * by the pipeline inside a request scope.
 */
class PipelineDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = BlocksRenderApp.with(
            PipelineDbTest.class,
            Types.class,
            Dyn.class,
            Consumer.class,
            RestFlag.class,
            Bracket.class,
            Suffix.class,
            Extra.class);

    @Inject
    Pipeline pipeline;

    @Inject
    BlockRendering rendering;

    @Inject
    RenderScope scope;

    record Site() implements RenderContext {
        @Override
        public SiteId site() {
            return SiteId.of(1);
        }
    }

    @ApplicationScoped
    public static class Types implements BlockTypeProvider {
        @Override
        public List<BlockType> blockTypes() {
            return List.of(
                    BlockType.builder("core/paragraph")
                            .styleHandles(List.of("wp-block-paragraph"))
                            .build(),
                    BlockType.builder("it/dyn")
                            .attributes(json(
                                    "{\"label\":{\"type\":\"string\",\"default\":\"L\"},\"n\":{\"type\":\"integer\"}}"))
                            .providesContext(json("{\"it/label\":\"label\"}"))
                            .styleHandles(List.of("it-dyn"))
                            .build(),
                    BlockType.builder("it/consumer")
                            .usesContext(List.of("it/label", "postId", "postType", "extra"))
                            .build(),
                    BlockType.builder("it/rest").build());
        }
    }

    @ApplicationScoped
    public static class Dyn implements BlockRenderer {
        @Override
        public String blockName() {
            return "it/dyn";
        }

        @Override
        public String render(BlockRenderContext context) {
            return "<dyn label=\"" + context.attributes().path("label").asText() + "\" n=\""
                    + context.attributes().path("n").asText() + "\">" + context.content() + "</dyn>";
        }
    }

    @ApplicationScoped
    public static class Consumer implements BlockRenderer {
        @Override
        public String blockName() {
            return "it/consumer";
        }

        @Override
        public String render(BlockRenderContext context) {
            return "<c ctx='" + context.blockContext() + "'/>";
        }
    }

    /** Writes whether the request's render context answers a REST request. */
    @ApplicationScoped
    public static class RestFlag implements BlockRenderer {

        @Inject
        BlockRenders renders;

        @Override
        public String blockName() {
            return "it/rest";
        }

        @Override
        public String render(BlockRenderContext context) {
            return "rest=" + renders.scope().renderContext().servingRest();
        }
    }

    /** {@code render_block} at WordPress priority 5: before the paragraph class filter. */
    @ApplicationScoped
    @Priority(WordPressPriority.BASE - WordPressPriority.SUB_ORDERS * 5)
    public static class Bracket implements BlockOutputFilter {
        @Override
        public String filter(String content, Block parsed, BlockInstance block, RenderScope scope) {
            return "[" + content + "]";
        }
    }

    /** {@code render_block_it/dyn} and {@code render_block_} (free text) after the plain filters. */
    @ApplicationScoped
    @ForBlock({"it/dyn", ""})
    public static class Suffix implements BlockOutputFilter {
        @Override
        public String filter(String content, Block parsed, BlockInstance block, RenderScope scope) {
            return content + "{" + block.name().orElse("free") + "}";
        }
    }

    @ApplicationScoped
    public static class Extra implements BlockContextFilter {
        @Override
        public ObjectNode filter(ObjectNode context, Block parsed, Optional<BlockInstance> parent, RenderScope scope) {
            if (parent.isPresent() && "it/consumer".equals(parsed.name())) {
                context.put("extra", "E");
            }
            return context;
        }
    }

    static ObjectNode json(String text) {
        try {
            return (ObjectNode) new com.fasterxml.jackson.databind.ObjectMapper().readTree(text);
        } catch (Exception e) {
            throw new IllegalArgumentException(e);
        }
    }

    @Test
    void filtersAndRenderersAreWiredByPriorityAndName() throws Exception {
        String out = inRequest(() -> pipeline.doBlocks(
                "x<!-- wp:it/dyn {\"label\":\"A\",\"n\":\"7\"} --><!-- wp:paragraph --><p>p</p><!-- /wp:paragraph --><!-- wp:it/consumer /--><!-- /wp:it/dyn -->",
                new Site()));
        assertThat(out)
                .isEqualTo("[x]{free}[<dyn label=\"A\" n=\"7\">[<p class=\"wp-block-paragraph\">p</p>]"
                        + "[<c ctx='{\"it/label\":\"A\",\"extra\":\"E\"}'/>]</dyn>]{it/dyn}");
    }

    @Test
    void blockRenderingIsThePipeline() throws Exception {
        assertThat(rendering.getClass().getName()).contains("PipelineBlockRendering");
        Block parsed = WpBlocks.parse(
                        "<!-- wp:it/dyn --><!-- wp:paragraph --><p>a</p><!-- /wp:paragraph --><!-- /wp:it/dyn -->")
                .get(0);
        List<String> styles = inRequest(() -> {
            String html = rendering.render(parsed, OptionalLong.empty());
            assertThat(html)
                    .isEqualTo("[<dyn label=\"L\" n=\"\">[<p class=\"wp-block-paragraph\">a</p>]</dyn>]{it/dyn}");
            // the empty paragraph gives its style back; the dynamic block keeps its own
            assertThat(rendering.render(WpBlocks.parse("<!-- wp:paragraph /-->").get(0), OptionalLong.empty()))
                    .isEqualTo("[]");
            return scope.assets().styles();
        });
        assertThat(styles).containsExactly("wp-block-paragraph", "it-dyn");
    }

    @Test
    void theRestRenderSaysSoToTheRenderers() throws Exception {
        Block parsed = WpBlocks.parse("<!-- wp:it/rest /-->").get(0);
        assertThat(inRequest(() -> rendering.renderServingRest(parsed, OptionalLong.empty())))
                .isEqualTo("[rest=true]");
        assertThat(inRequest(() -> rendering.render(parsed, OptionalLong.empty())))
                .isEqualTo("[rest=false]");
        assertThat(inRequest(() -> pipeline.doBlocks("<!-- wp:it/rest /-->", new Site())))
                .isEqualTo("[rest=false]");
    }

    /** Runs {@code work} on a new thread inside a new request context, as one HTTP request would. */
    private static <T> T inRequest(Supplier<T> work) throws Exception {
        AtomicReference<T> result = new AtomicReference<>();
        AtomicReference<Throwable> failure = new AtomicReference<>();
        Thread thread = new Thread(() -> {
            ManagedContext requestContext = Arc.container().requestContext();
            requestContext.activate();
            try {
                result.set(work.get());
            } catch (Throwable t) {
                failure.set(t);
            } finally {
                requestContext.terminate();
            }
        });
        thread.start();
        thread.join();
        if (failure.get() instanceof Exception e) {
            throw e;
        }
        if (failure.get() != null) {
            throw new AssertionError(failure.get());
        }
        return result.get();
    }
}
