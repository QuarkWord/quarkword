package org.quarkword.coreblocks.runtime.blocks;

import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import org.quarkword.blocks.BlockInstance;
import org.quarkword.blocksrender.BlockOutputFilter;
import org.quarkword.blocksrender.ForBlock;
import org.quarkword.blocksrender.RenderScope;
import org.quarkword.core.WordPressPriority;
import org.quarkword.lib.wpblocks.Block;

/**
 * The second half of {@link QueryRenderer}: after the pipeline queued the Query type's handles, it takes
 * {@code wp-block-query} out of the queue again for a Query whose render asked for it (one that is not interactive,
 * rendered while no earlier block had queued the handle). It runs last among the Query block's output filters and
 * leaves the HTML as it is.
 */
@ApplicationScoped
@ForBlock(QueryRenderer.NAME)
@Priority(WordPressPriority.BASE + WordPressPriority.MIN_PRIORITY * WordPressPriority.SUB_ORDERS)
public class QueryStyleFilter implements BlockOutputFilter {

    @Override
    public String filter(String content, Block parsed, BlockInstance block, RenderScope scope) {
        if (scope.slot(QueryRenderer.Unstyled.class, QueryRenderer.Unstyled::new)
                .blocks
                .remove(block)) {
            scope.assets().dequeueStyle(QueryRenderer.STYLE);
        }
        return content;
    }
}
