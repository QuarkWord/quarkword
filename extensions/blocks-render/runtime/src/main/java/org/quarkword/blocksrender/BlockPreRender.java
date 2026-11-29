package org.quarkword.blocksrender;

import java.util.Optional;
import org.quarkword.blocks.BlockInstance;
import org.quarkword.lib.wpblocks.Block;

/**
 * WordPress's {@code pre_render_block}: a CDI bean implementing it runs before each block (top-level and inner, free
 * text included) is rendered. A present result, the empty string included, is the block's whole output: nothing else
 * runs for that block, not its data and context filters, not its renderer, not its inner blocks and not its output
 * filters. Beans run in {@code @Priority} order (higher first; use {@code WordPressPriority.of}); the first present
 * result wins.
 */
public interface BlockPreRender {

    /**
     * @param parsed the block about to be rendered
     * @param parent the block it is nested in; empty at the top level
     */
    Optional<String> preRender(Block parsed, Optional<BlockInstance> parent, RenderScope scope);
}
