package org.quarkword.blocksrender.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import io.quarkus.arc.All;
import io.quarkus.arc.Arc;
import io.quarkus.arc.InstanceHandle;
import io.quarkus.arc.ManagedContext;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.blocksrender.BlocksRenderConfig;
import org.quarkword.core.ContentFilter;
import org.quarkword.core.Filters;
import org.quarkword.core.RenderContext;
import org.quarkword.core.SiteId;

/**
 * The configured render depth ({@code quarkword.blocks-render.max-depth}, 512 by default) as the container wires it
 * into the block passes: content nested to it renders through the {@code the_content} chain inside a request on a
 * thread with a 1 MB stack, as a worker thread has, and one level more is left as stored (README D11); on both
 * databases.
 */
class RenderDepthDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = BlocksRenderApp.with(RenderDepthDbTest.class);

    @Inject
    @All
    List<InstanceHandle<ContentFilter>> handles;

    @Inject
    BlocksRenderConfig config;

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
