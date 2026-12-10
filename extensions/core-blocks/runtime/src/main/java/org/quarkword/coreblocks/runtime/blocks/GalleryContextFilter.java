package org.quarkword.coreblocks.runtime.blocks;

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
 * WordPress's {@code render_block_context} filter of the gallery, at priority 10 after the template filter: a gallery
 * gets a {@code galleryId} of its own, a {@link RenderScope#uniqid} of the request, which its images receive through
 * their context and the lightbox writes into each image's state. Like WordPress's filter, it runs whether the gallery
 * type is registered or not.
 */
@ApplicationScoped
@Priority(WordPressPriority.BASE - WordPressPriority.SUB_ORDERS * 10 - 1)
public class GalleryContextFilter implements BlockContextFilter {

    @Override
    public ObjectNode filter(ObjectNode context, Block parsed, Optional<BlockInstance> parent, RenderScope scope) {
        if (GalleryDataFilter.GALLERY.equals(parsed.name())) {
            context.put("galleryId", scope.uniqid(""));
        }
        return context;
    }
}
