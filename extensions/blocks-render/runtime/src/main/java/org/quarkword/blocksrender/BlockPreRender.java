package org.quarkword.blocksrender;

import java.util.Optional;
import org.quarkword.blocks.BlockInstance;
import org.quarkword.lib.wpblocks.Block;

/**
 * WordPress's {@code pre_render_block}: a CDI bean implementing it runs before each block (top-level and inner, free
 * text included) is rendered. The beans form a chain in {@code @Priority} order (higher first; use
 * {@code WordPressPriority.of}): each one receives the answer the beans before it left, empty at the start, and
 * returns the answer it passes on, so it can keep the previous answer, replace it or clear it. When the last bean's
 * answer is present, the empty string included, it is the block's whole output: nothing else runs for that block,
 * not its data and context filters, not its renderer, not its inner blocks and not its output filters. A bean that
 * does not concern itself with a block returns {@code previous}.
 */
public interface BlockPreRender {

    /**
     * @param previous the answer of the beans before this one; empty when none answered
     * @param parsed the block about to be rendered
     * @param parent the block it is nested in; empty at the top level
     * @return the answer to pass on; never null
     */
    Optional<String> preRender(
            Optional<String> previous, Block parsed, Optional<BlockInstance> parent, RenderScope scope);
}
