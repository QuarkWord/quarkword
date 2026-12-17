package org.quarkword.blocksrender.runtime;

/**
 * The render budget of one request: how many block renders it may run ({@code quarkword.blocks-render.max-blocks}),
 * wherever they start, and how many characters the renders started from inside a running render may write
 * ({@code quarkword.blocks-render.max-output}). Once either is used up, a render started from inside a running render
 * gives {@code ""}, with one warning per request; the top-level call's own blocks still render.
 *
 * @param maxBlocks the block renders, at least 1
 * @param maxOutput the characters of re-entered renders, at least 1
 */
record RenderBudget(long maxBlocks, long maxOutput) {

    /** The configuration's defaults. */
    static final RenderBudget DEFAULTS = new RenderBudget(100_000, 64L << 20);

    RenderBudget {
        if (maxBlocks < 1) {
            throw new IllegalArgumentException(
                    "quarkword.blocks-render.max-blocks must be at least 1, not " + maxBlocks);
        }
        if (maxOutput < 1) {
            throw new IllegalArgumentException(
                    "quarkword.blocks-render.max-output must be at least 1, not " + maxOutput);
        }
    }

    /**
     * The budget of the configured values.
     *
     * @throws IllegalArgumentException when either is below 1
     */
    static RenderBudget of(long maxBlocks, long maxOutput) {
        return new RenderBudget(maxBlocks, maxOutput);
    }
}
