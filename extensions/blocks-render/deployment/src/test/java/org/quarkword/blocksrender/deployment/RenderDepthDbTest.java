package org.quarkword.blocksrender.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import io.quarkus.arc.All;
import io.quarkus.arc.Arc;
import io.quarkus.arc.InstanceHandle;
import io.quarkus.arc.ManagedContext;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.blocks.BlockRenderContext;
import org.quarkword.blocks.BlockRenderer;
import org.quarkword.blocks.BlockType;
import org.quarkword.blocks.BlockTypeProvider;
import org.quarkword.blocksrender.BlockRenders;
import org.quarkword.blocksrender.BlocksRenderConfig;
import org.quarkword.blocksrender.runtime.Pipeline;
import org.quarkword.core.ContentFilter;
import org.quarkword.core.Filters;
import org.quarkword.core.RenderContext;
import org.quarkword.core.SiteId;

/**
 * The configured render depth ({@code quarkword.blocks-render.max-depth}, 512 by default) as the container wires it
 * into the block passes: content nested to it renders through the {@code the_content} chain inside a request on a
 * thread with a 1 MB stack, as a worker thread has, and one level more is left as stored (README D11); a block that
 * renders itself through the render API stops at the request's depth on the same thread; on both databases.
 */
class RenderDepthDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app =
            BlocksRenderApp.with(RenderDepthDbTest.class, Types.class, SelfRenderer.class);

    @Inject
    @All
    List<InstanceHandle<ContentFilter>> handles;

    @Inject
    BlocksRenderConfig config;

    @Inject
    Pipeline pipeline;

    @Inject
    BlockRenders renders;

    @ApplicationScoped
    public static class Types implements BlockTypeProvider {
        @Override
        public List<BlockType> blockTypes() {
            return List.of(BlockType.builder("it/self").build());
        }
    }

    /** Renders its own parsed block again through the render API, inside a div. */
    @ApplicationScoped
    public static class SelfRenderer implements BlockRenderer {

        @Inject
        BlockRenders renders;

        @Override
        public String blockName() {
            return "it/self";
        }

        @Override
        public String render(BlockRenderContext context) {
            var block = context.block().orElseThrow();
            return "<div>" + renders.render(block.parsedBlock(), block.availableContext(), true) + "</div>";
        }
    }

    record Site() implements RenderContext {
        @Override
        public SiteId site() {
            return SiteId.of(1);
        }
    }

    @Test
    void theDefaultDepthRendersOnAOneMegabyteThread() throws Exception {
        assertThat(config.maxDepth()).isEqualTo(512);
        List<ContentFilter> chain = Filters.ordered(handles);
        Site site = new Site();
        // without a post the block-hooks pass adds no wrapper level: 512 levels render, 513 are left as stored
        String fits = "<!-- wp:acme/box -->".repeat(512) + "x" + "<!-- /wp:acme/box -->".repeat(512);
        String deeper = "<!-- wp:acme/box -->".repeat(513) + "x" + "<!-- /wp:acme/box -->".repeat(513);
        String[] out = inRequestOnOneMegabyte(() -> new String[] {
            Filters.apply(chain, fits, (f, v) -> f.apply(v, site)),
            Filters.apply(chain, deeper, (f, v) -> f.apply(v, site))
        });
        assertThat(out[0]).isEqualTo("x");
        assertThat(out[1]).isEqualTo(deeper);
    }

    @Test
    void aBlockRenderingItselfStopsAtTheRequestDepth() throws Exception {
        assertThat(renders.getClass().getName()).contains("PipelineBlockRenders");
        String[] out = inRequestOnOneMegabyte(() -> new String[] {
            pipeline.doBlocks("<!-- wp:it/self /-->", new Site()), pipeline.doBlocks("<!-- wp:it/self /-->", new Site())
        });
        // the first render takes one level, each re-entry 32: renders at 1, 33, ..., 481 levels, 16 in all
        String expected = "<div>".repeat(16) + "</div>".repeat(16);
        assertThat(out[0]).isEqualTo(expected);
        // the levels are given back: the request's next render starts at the top again
        assertThat(out[1]).isEqualTo(expected);
    }

    /** Runs {@code work} inside a new request context on a new thread with a 1 MB stack. */
    private static <T> T inRequestOnOneMegabyte(Supplier<T> work) throws Exception {
        AtomicReference<T> result = new AtomicReference<>();
        AtomicReference<Throwable> failure = new AtomicReference<>();
        Thread thread = new Thread(
                null,
                () -> {
                    ManagedContext requestContext = Arc.container().requestContext();
                    requestContext.activate();
                    try {
                        result.set(work.get());
                    } catch (Throwable t) {
                        failure.set(t);
                    } finally {
                        requestContext.terminate();
                    }
                },
                "render-1mb",
                1L << 20);
        thread.start();
        thread.join(30_000);
        assertThat(thread.isAlive()).as("the render finished").isFalse();
        if (failure.get() != null) {
            throw new AssertionError(failure.get());
        }
        return result.get();
    }
}
