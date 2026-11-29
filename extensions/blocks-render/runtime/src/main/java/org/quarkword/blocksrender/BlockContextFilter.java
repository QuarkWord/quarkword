package org.quarkword.blocksrender;

import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.Optional;
import org.quarkword.blocks.BlockInstance;
import org.quarkword.lib.wpblocks.Block;

/**
 * WordPress's {@code render_block_context}: a CDI bean implementing it may change the context a block receives. At
 * the top level the filtered node is the available context (the current post's {@code postId} and {@code postType}),
 * of which the block keeps only the keys its type uses; for an inner block it is the block's own context, already
 * reduced to those keys, and a key added here stays whether the type uses it or not. Beans run in {@code @Priority}
 * order (higher first; use {@code WordPressPriority.of}), each receiving the previous one's result.
 */
public interface BlockContextFilter {

    /**
     * @param context the context as the filters before this one left it: a map of the filter's own, whose keys it may
     *     add, replace or remove and which it may return; the value nodes in it are shared with the block tree (the
     *     provider's attributes, the sibling consumers), so a filter that wants a changed value replaces the key with
     *     a new node and never changes a value in place
     * @param parsed the block about to be rendered
     * @param parent the block it is nested in; empty at the top level
     * @return the context; never null
     */
    ObjectNode filter(ObjectNode context, Block parsed, Optional<BlockInstance> parent, RenderScope scope);
}
