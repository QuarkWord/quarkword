package org.quarkword.blocksrender.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import io.quarkus.arc.Arc;
import io.quarkus.arc.ManagedContext;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.blocks.BlockRenderContext;
import org.quarkword.blocks.BlockRenderer;
import org.quarkword.blocksrender.BindingCall;
import org.quarkword.blocksrender.BindingValue;
import org.quarkword.blocksrender.BlockBindingSource;
import org.quarkword.blocksrender.runtime.Pipeline;
import org.quarkword.core.PostId;
import org.quarkword.core.RenderContext;
import org.quarkword.core.RenderPost;
import org.quarkword.core.SiteId;
import org.quarkword.testing.wpcoreblocks.CoreBlockFixtures;

/**
 * A block bindings source of an application's own, as a CDI bean: the pipeline finds it by name, copies the context it
 * uses onto the bound block, and the block's renderer receives its value.
 */
class BlockBindingsCdiDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = BlocksRenderApp.with(
            BlockBindingsCdiDbTest.class, CoreTypes.class, NavigationLinkProbe.class, GreetingSource.class);

    /** WordPress's core block types of {@code testing/wp-core-blocks}, as a bean of this application. */
    @ApplicationScoped
    public static class CoreTypes extends CoreBlockFixtures {}

    /** A source of the application's own. */
    @ApplicationScoped
    public static class GreetingSource implements BlockBindingSource {

        @Override
        public String name() {
            return "acme/greeting";
        }

        @Override
        public String label() {
            return "Greeting";
        }

        @Override
        public List<String> usesContext() {
            return List.of("postId");
        }

        @Override
        public BindingValue value(BindingCall call) {
            return BindingValue.text("Hello");
        }
    }

    /**
     * A test renderer of {@code core/navigation-link}, whose bound {@code url} has no HTML source: it writes the url
     * and the context it receives (its type uses no {@code postId}).
     */
    @ApplicationScoped
    public static class NavigationLinkProbe implements BlockRenderer {

        @Override
        public String blockName() {
            return "core/navigation-link";
        }

        @Override
        public String render(BlockRenderContext context) {
            return "<a href=\"" + context.attributes().path("url").asText() + "\" data-ctx='" + context.blockContext()
                    + "'>" + context.attributes().path("label").asText() + "</a>";
        }
    }

    /** A render context for a post of site 1. */
    record ForPost(Optional<RenderPost> post) implements RenderContext {
        @Override
        public SiteId site() {
            return SiteId.of(1);
        }
    }

    @Inject
    Pipeline pipeline;

    @Test
    void aCustomSourceBeanIsPickedUp() throws Exception {
        RenderPost post = new RenderPost(PostId.of(7), "post", "publish", Optional.empty(), "", "", "", Map.of());
        String markup = "<!-- wp:navigation-link {\"label\":\"Home\",\"url\":\"https://saved.example/\",\"metadata\":"
                + "{\"bindings\":{\"url\":{\"source\":\"acme/greeting\"}}}} /-->"
                + "<!-- wp:navigation-link {\"label\":\"Other\",\"url\":\"https://saved.example/\",\"metadata\":"
                + "{\"bindings\":{\"url\":{\"source\":\"acme/missing\"}}}} /-->";
        assertThat(inRequest(() -> pipeline.doBlocks(markup, new ForPost(Optional.of(post)))))
                .isEqualTo("<a href=\"Hello\" data-ctx='{\"postId\":7}'>Home</a>"
                        + "<a href=\"https://saved.example/\" data-ctx='{}'>Other</a>");
    }

    @Test
    void aCustomSourceFillsAParagraph() throws Exception {
        String markup =
                "<!-- wp:paragraph {\"metadata\":{\"bindings\":{\"content\":{\"source\":\"acme/greeting\"}}}} -->"
                        + "<p>Saved</p><!-- /wp:paragraph -->";
        assertThat(inRequest(() -> pipeline.doBlocks(markup, new ForPost(Optional.empty()))))
                .isEqualTo("<p class=\"wp-block-paragraph\">Hello</p>");
    }

    /** Runs {@code work} on a new thread inside a new request context, as one HTTP request would. */
    static <T> T inRequest(Supplier<T> work) throws Exception {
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
