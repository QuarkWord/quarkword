package org.quarkword.blocks;

import java.util.Map;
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

    /**
     * {@link #render} for a REST request (the block renderer endpoint): a renderer that reads the render context sees
     * {@code servingRest()}. The default bean renders as {@link #render} does.
     */
    default String renderServingRest(Block parsed, OptionalLong postId) {
        return render(parsed, postId);
    }

    /**
     * {@link #renderServingRest(Block, OptionalLong)} with the REST request's query string, which a renderer reads
     * through {@code RenderContext.queryParameter}: each value a {@code String} (slashed, as {@code $_GET} holds it),
     * or a {@code Map<String, Object>} of the same kind for {@code a[]=1}. The default bean ignores the query string.
     */
    default String renderServingRest(Block parsed, OptionalLong postId, Map<String, Object> query) {
        return renderServingRest(parsed, postId);
    }
}
