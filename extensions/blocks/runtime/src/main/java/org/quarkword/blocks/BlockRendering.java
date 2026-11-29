package org.quarkword.blocks;

import java.util.OptionalLong;
import org.quarkword.lib.wpblocks.Block;

/**
 * Renders one parsed block to HTML as WordPress's {@code render_block} does, for the post given (the block context's
 * {@code postId} and {@code postType}, and the post the renderer sees). The default bean renders directly: a dynamic
 * block through its {@link BlockRenderer} with its declared defaults, any other block as its saved HTML with the
 * inner blocks rendered in place. A render pipeline replaces the bean with WordPress's filters, context and attribute
 * rules.
 */
public interface BlockRendering {

    /** The block's HTML; never null. */
    String render(Block parsed, OptionalLong postId);
}
