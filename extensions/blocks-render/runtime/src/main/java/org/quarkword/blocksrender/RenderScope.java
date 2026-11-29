package org.quarkword.blocksrender;

import java.util.Optional;
import java.util.function.Supplier;
import org.quarkword.core.RenderPost;
import org.quarkword.lib.wpblocks.Block;
import org.quarkword.lib.wpstyleengine.StyleStores;

/**
 * The state WordPress keeps for one PHP request while it renders: the id counters, the style stores, the collected
 * assets and the current post. One scope lives for one HTTP request (it is a request-scoped bean), shared by every
 * post rendered in that request, as WordPress's statics are. Outside a request, {@code ScopeAccess.run} gives the
 * outermost call a fresh scope. Not thread-safe beyond what the request context gives.
 */
public interface RenderScope {

    /**
     * WordPress's {@code wp_unique_id}: {@code prefix} followed by the next value of the one counter every prefix
     * shares, starting at 1.
     */
    String uniqueId(String prefix);

    /**
     * WordPress's {@code wp_unique_prefixed_id}: {@code prefix} followed by the next value of that prefix's own
     * counter, starting at 1.
     */
    String uniquePrefixedId(String prefix);

    /** The next gallery instance number, starting at 1: the counter the gallery shortcode keeps per request. */
    int nextGalleryInstance();

    /** The request's content-media bookkeeping (image counts and the one high-priority slot). */
    ContentMedia contentMedia();

    /** The request's style stores, one set per scope. */
    StyleStores styleStores();

    /** The request's collected assets: generated CSS and enqueued handles, in order. */
    AssetCollector assets();

    /** WordPress's global {@code $post} as the rendering sees it; empty when no post is set. */
    Optional<RenderPost> currentPost();

    /** Runs {@code work} with {@code post} as the current post and restores the previous one afterwards, whatever happens. */
    <T> T withPost(Optional<RenderPost> post, Supplier<T> work);

    /** The block whose render callback is running, WordPress's {@code $block_to_render}; empty between blocks. */
    Optional<Block> blockToRender();

    /** Whether unminified assets are wanted ({@code SCRIPT_DEBUG}): {@code quarkword.blocks-render.script-debug}. */
    boolean scriptDebug();

    /**
     * The one instance of {@code type} this scope holds, created by {@code create} on the first call and returned as
     * is afterwards: the place for the state WordPress keeps in a static for one request (a settings snapshot, a
     * dedupe set, collected SVG filters). A fresh scope starts with no instances. Same-thread, as the scope is.
     */
    <T> T slot(Class<T> type, Supplier<T> create);
}
