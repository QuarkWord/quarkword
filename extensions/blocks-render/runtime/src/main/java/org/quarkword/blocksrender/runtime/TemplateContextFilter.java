package org.quarkword.blocksrender.runtime;

import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import java.util.Optional;
import org.quarkword.blocks.BlockInstance;
import org.quarkword.blocksrender.BlockContextFilter;
import org.quarkword.blocksrender.RenderScope;
import org.quarkword.core.WordPressPriority;
import org.quarkword.lib.wpblocks.Block;

/**
 * WordPress's {@code _block_template_render_without_post_block_context}: blocks rendered for a {@code wp_template}
 * post get neither {@code postId} nor {@code postType}, so they do not take the template itself for the post.
 */
@ApplicationScoped
@Priority(WordPressPriority.BASE - WordPressPriority.SUB_ORDERS * 10)
public class TemplateContextFilter implements BlockContextFilter {

    @Override
    public ObjectNode filter(ObjectNode context, Block parsed, Optional<BlockInstance> parent, RenderScope scope) {
        if (context.path("postType").isTextual()
                && "wp_template".equals(context.get("postType").textValue())) {
            context.remove("postId");
            context.remove("postType");
        }
        return context;
    }
}
