package org.quarkword.blocksrender;

import java.util.Optional;
import org.quarkword.blocks.BlockInstance;
import org.quarkword.lib.wpblocks.Block;

/**
 * WordPress's {@code render_block_data}: a CDI bean implementing it may replace the parsed block (its attributes,
 * inner content or inner blocks) before the block is rendered. Beans run in {@code @Priority} order (higher first;
 * use {@code WordPressPriority.of}), each receiving the previous one's result; {@code source} is the block as it was
 * before the first filter. A block nested in another that already prepared its attributes for the context it
 * provides keeps those attributes, as WordPress does: only its content and inner blocks follow the change.
 */
public interface BlockDataFilter {

    /**
     * @param parsed the block as the filters before this one left it
     * @param source the block as parsed
     * @param parent the block it is nested in; empty at the top level
     * @return the block to render; never null
     */
    Block filter(Block parsed, Block source, Optional<BlockInstance> parent, RenderScope scope);
}
