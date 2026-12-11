package org.quarkword.coreblocks.deployment;

import com.fasterxml.jackson.databind.node.ObjectNode;
import io.quarkus.arc.Arc;
import io.quarkus.arc.ManagedContext;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;
import org.quarkword.blocks.BlockRendering;
import org.quarkword.blocksrender.RenderScope;
import org.quarkword.blocksrender.runtime.ScopeAccess;
import org.quarkword.core.ContentFilter;
import org.quarkword.core.Filters;
import org.quarkword.core.PostId;
import org.quarkword.core.RenderContext;
import org.quarkword.core.RenderPost;
import org.quarkword.core.SiteId;
import org.quarkword.lib.wpblocks.Block;
import org.quarkword.lib.wpblocks.WpBlocks;
import org.quarkword.lib.wpstyleengine.StyleEngine;
import org.quarkword.lib.wpstyleengine.StylesheetOptions;

/**
 * The core blocks' test kit: one render as one request. Each call runs on a worker thread of its own, inside a request
 * context of its own, so its render scope starts empty (no queued handle, no counter, no interactivity data, no stored
 * CSS), as the markup comparison's WordPress starts each case in a fresh process.
 */
public final class CoreRenders {

    /**
     * What a render gave and left in its scope: the html; the style handles and script modules queued, in queue order;
     * the interactivity state and config by namespace; the {@code block-supports} store's CSS, unprettified; and the
     * markup added for the page's footer, in the order it prints.
     */
    public record Rendered(
            String html,
            List<String> styles,
            List<String> scriptModules,
            Map<String, ObjectNode> interactivityState,
            Map<String, ObjectNode> interactivityConfig,
            String supportCss,
            List<String> footer) {}

    /** The post id of {@link #contentPost}, as the markup comparison's WordPress seeds it. */
    static final long CONTENT_POST_ID = 1;

    private CoreRenders() {}

    /**
     * WordPress's {@code do_blocks(markup)}: each parsed top-level block rendered for {@code post}'s id (none when
     * empty), with {@code post} as the current post while it renders.
     */
    static Rendered doBlocks(BlockRendering rendering, String markup, Optional<RenderPost> post) {
        return inRequest(scope -> scope.withPost(post, () -> {
            OptionalLong postId = post.map(p -> OptionalLong.of(p.id().value())).orElse(OptionalLong.empty());
            StringBuilder out = new StringBuilder();
            for (Block block : WpBlocks.parse(markup)) {
                out.append(rendering.render(block, postId));
            }
            return out.toString();
        }));
    }

    /**
     * {@link #doBlocks} without a post, rendered on the calling thread (which must not be an event-loop thread), so a
     * bound on the caller's allocation and time covers the render.
     */
    static String doBlocksOnThisThread(BlockRendering rendering, String markup) {
        return inRequestHere(scope -> {
                    StringBuilder out = new StringBuilder();
                    for (Block block : WpBlocks.parse(markup)) {
                        out.append(rendering.render(block, OptionalLong.empty()));
                    }
                    return out.toString();
                })
                .html();
    }

    /**
     * {@link #doBlocks} without a post, rendered on the calling thread (which must not be an event-loop thread), with
     * what it left in the request's scope, so a bound on the caller's allocation and time covers the render.
     */
    static Rendered doBlocksRenderedOnThisThread(BlockRendering rendering, String markup) {
        return inRequestHere(scope -> {
            StringBuilder out = new StringBuilder();
            for (Block block : WpBlocks.parse(markup)) {
                out.append(rendering.render(block, OptionalLong.empty()));
            }
            return out.toString();
        });
    }

    /**
     * {@link #doBlocks} for {@code post}, rendered on the calling thread (which must not be an event-loop thread), so a
     * bound on the caller's allocation and time covers the render.
     */
    static String doBlocksOnThisThread(BlockRendering rendering, String markup, RenderPost post) {
        return inRequestHere(scope -> scope.withPost(Optional.of(post), () -> {
                    StringBuilder out = new StringBuilder();
                    for (Block block : WpBlocks.parse(markup)) {
                        out.append(rendering.render(
                                block, OptionalLong.of(post.id().value())));
                    }
                    return out.toString();
                }))
                .html();
    }

    /** WordPress's {@code apply_filters('the_content', markup)} over {@code chain}, with {@code post} as the global post. */
    static Rendered theContent(List<ContentFilter> chain, String markup, RenderPost post) {
        RenderContext context = new RenderContext() {
            @Override
            public SiteId site() {
                return SiteId.of(1);
            }

            @Override
            public Optional<RenderPost> post() {
                return Optional.of(post);
            }
        };
        return inRequest(scope -> scope.withPost(
                Optional.of(post),
                () -> Filters.apply(chain, markup, (filter, value) -> filter.apply(value, context))));
    }

    /** The post the markup comparison's {@code the_content} cases run for: id 1, a published post holding the markup. */
    static RenderPost contentPost(String markup) {
        return new RenderPost(
                PostId.of(CONTENT_POST_ID), "post", "publish", Optional.empty(), markup, "", "", Map.of());
    }

    /** The render work, as a function of the request's scope. */
    @FunctionalInterface
    interface Work {
        String render(RenderScope scope);
    }

    /** {@code work} as one request on a worker thread of its own, with what it left in the request's scope. */
    static Rendered inRequest(Work work) {
        return onWorker(() -> inRequestHere(work));
    }

    /**
     * {@link #inRequest} on the calling thread (which must not be an event-loop thread), so a bound on the caller's
     * stack, allocation and time covers the render.
     */
    static Rendered inRequestOnThisThread(Work work) {
        return inRequestHere(work);
    }

    private static Rendered inRequestHere(Work work) {
        ManagedContext requestContext = Arc.container().requestContext();
        requestContext.activate();
        try {
            return ScopeAccess.run(() -> {
                RenderScope scope = ScopeAccess.current();
                String html = work.render(scope);
                return new Rendered(
                        html,
                        List.copyOf(scope.assets().styles()),
                        List.copyOf(scope.assets().scriptModules()),
                        new LinkedHashMap<>(scope.interactivity().allState()),
                        new LinkedHashMap<>(scope.interactivity().allConfig()),
                        StyleEngine.stylesheetFromContext(
                                scope.styleStores(), "block-supports", StylesheetOptions.defaults()),
                        List.copyOf(scope.assets().footerMarkup()));
            });
        } finally {
            requestContext.terminate();
        }
    }

    private static <T> T onWorker(Supplier<T> work) {
        AtomicReference<T> result = new AtomicReference<>();
        AtomicReference<Throwable> failure = new AtomicReference<>();
        Thread thread = new Thread(() -> {
            try {
                result.set(work.get());
            } catch (Throwable t) {
                failure.set(t);
            }
        });
        thread.start();
        try {
            thread.join();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
        if (failure.get() instanceof RuntimeException e) {
            throw e;
        }
        if (failure.get() instanceof Error e) {
            throw e;
        }
        return result.get();
    }
}
