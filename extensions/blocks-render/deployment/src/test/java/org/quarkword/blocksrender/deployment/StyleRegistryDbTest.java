package org.quarkword.blocksrender.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import io.quarkus.arc.Arc;
import io.quarkus.arc.ManagedContext;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.List;
import java.util.OptionalLong;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.blocks.BlockRendering;
import org.quarkword.blocks.BlockType;
import org.quarkword.blocks.BlockTypeProvider;
import org.quarkword.blocksrender.RenderScope;
import org.quarkword.blocksrender.StyleRegistry;
import org.quarkword.blocksrender.runtime.ScopeAccess;
import org.quarkword.lib.wpblocks.WpBlocks;

/**
 * An application's {@link StyleRegistry} bean replaces the default, which knows every handle: the request's style
 * queue, and the scope a render outside a request gets, take only the handles it registers.
 */
class StyleRegistryDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app =
            BlocksRenderApp.with(StyleRegistryDbTest.class, Types.class, Registry.class);

    @Inject
    BlockRendering rendering;

    @Inject
    RenderScope scope;

    @ApplicationScoped
    public static class Types implements BlockTypeProvider {
        @Override
        public List<BlockType> blockTypes() {
            return List.of(BlockType.builder("core/paragraph")
                    .styleHandles(List.of("wp-block-paragraph", "it-unregistered"))
                    .build());
        }
    }

    @ApplicationScoped
    public static class Registry implements StyleRegistry {
        @Override
        public boolean registered(String handle) {
            return Set.of("wp-block-paragraph").contains(handle);
        }
    }

    private static final String PARAGRAPH = "<!-- wp:paragraph --><p>a</p><!-- /wp:paragraph -->";

    @Test
    void theRequestQueuesOnlyRegisteredHandles() throws Exception {
        List<String> styles = inRequest(() -> {
            rendering.render(WpBlocks.parse(PARAGRAPH).get(0), OptionalLong.empty());
            // a handle given inline CSS is registered for the request
            scope.assets().addInlineStyle("it-inline", "a{color:red}");
            scope.assets().enqueueStyle("it-inline");
            scope.assets().enqueueStyle("it-unknown");
            return scope.assets().styles();
        });
        assertThat(styles).containsExactly("wp-block-paragraph", "it-inline");
    }

    @Test
    void aRenderOutsideARequestAsksTheSameRegistry() {
        List<String> styles = ScopeAccess.run(() -> {
            rendering.render(WpBlocks.parse(PARAGRAPH).get(0), OptionalLong.empty());
            return ScopeAccess.current().assets().styles();
        });
        assertThat(styles).containsExactly("wp-block-paragraph");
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
