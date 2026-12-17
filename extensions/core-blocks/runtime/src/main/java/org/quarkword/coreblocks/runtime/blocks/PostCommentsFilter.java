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
 * The hidden legacy block {@code core/post-comments} writes nothing, as WordPress writes it for a post closed to
 * comments, which every post counts as (README D71). The type is not registered (README D2), so without this filter its
 * saved markup would print as an unregistered block's does; the filter runs first among the filters for
 * {@code core/post-comments} and drops it.
 */
@ApplicationScoped
@ForBlock(PostCommentsFilter.NAME)
@Priority(WordPressPriority.BASE + WordPressPriority.SUB_ORDERS * WordPressPriority.MAX_PRIORITY)
public class PostCommentsFilter implements BlockOutputFilter {

    static final String NAME = "core/post-comments";

    @Override
    public String filter(String content, Block parsed, BlockInstance block, RenderScope scope) {
        return "";
    }
}
