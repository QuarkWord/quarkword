package org.quarkword.blocksrender.runtime;

import java.util.function.Supplier;

/**
 * What WordPress keeps in its hook table while {@code the_content} runs. Per pass: whether {@code do_blocks}
 * removed {@code wpautop} for the rest of this pass (block content). Per request: whether
 * {@code _restore_wpautop_hook} has re-added {@code wpautop} since, which WordPress does at the end of priority 10,
 * after {@code shortcode_unautop}, so that every later pass of the same request runs {@code wpautop} there. The pass
 * flag is reset when a pass starts, so an aborted pass leaves nothing behind. The state lives in the request's
 * {@link RenderScope}; a chain run without any scope uses a per-thread stand-in that forgets both flags at the start
 * of each pass. It also counts the {@code do_blocks} steps of {@code the_content} running on the calling thread (a
 * render runs on one thread), so a renderer can tell that it renders inside that filter, as WordPress's
 * {@code doing_filter('the_content')} tells; the count is back to its value when each step ends, whatever happens.
 * Only {@code DoBlocksFilter} marks its step: WordPress's filter also covers the shortcodes and embeds of
 * {@code the_content}, so a shortcode or embed handler that makes media with loading attributes must run itself inside
 * {@link #inTheContent(Supplier)} to be judged as WordPress judges it.
 */
public final class ContentPass {

    private static final ThreadLocal<ContentPass> WITHOUT_SCOPE = ThreadLocal.withInitial(() -> new ContentPass(false));

    private static final ThreadLocal<int[]> DO_BLOCKS_DEPTH = ThreadLocal.withInitial(() -> new int[1]);

    private final boolean requestWide;
    private boolean skipAutop;
    private boolean autopMoved;

    ContentPass(boolean requestWide) {
        this.requestWide = requestWide;
    }

    /** The pass state of the current scope (request or {@link ScopeAccess#run}), else this thread's stand-in. */
    public static ContentPass current() {
        RequestRenderScope scope = ScopeAccess.currentImplOrNull();
        return scope != null ? scope.contentPass() : WITHOUT_SCOPE.get();
    }

    /**
     * Runs {@code work} as the {@code do_blocks} step of {@code the_content}: {@link #inTheContent()} holds until it
     * returns, whatever happens.
     */
    public static <T> T inTheContent(Supplier<T> work) {
        int[] depth = DO_BLOCKS_DEPTH.get();
        depth[0]++;
        try {
            return work.get();
        } finally {
            depth[0]--;
        }
    }

    /**
     * Whether the blocks being rendered are rendered by the {@code do_blocks} step of {@code the_content} (at any
     * depth, a nested render included): WordPress's {@code doing_filter('the_content')} as a block renderer sees it.
     */
    public static boolean inTheContent() {
        return DO_BLOCKS_DEPTH.get()[0] > 0;
    }

    /** A new pass of {@code the_content} begins: the per-pass flag is cleared. */
    public void startPass() {
        skipAutop = false;
        if (!requestWide) {
            autopMoved = false;
        }
    }

    /** Whether {@code wpautop} is removed for the rest of this pass. */
    public boolean skipAutop() {
        return skipAutop;
    }

    public void skipAutop(boolean skip) {
        this.skipAutop = skip;
    }

    /** Whether {@code wpautop} now runs at the end of priority 10, after {@code shortcode_unautop}. */
    public boolean autopMoved() {
        return autopMoved;
    }

    /** {@code wpautop} has been removed and will be re-added at the end of priority 10 for the rest of the request. */
    public void moveAutop() {
        this.autopMoved = true;
    }
}
