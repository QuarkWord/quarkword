package org.quarkword.blocksrender.runtime;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.Optional;
import java.util.OptionalLong;
import org.quarkword.blocks.BlockRendering;
import org.quarkword.core.PostId;
import org.quarkword.core.RenderPost;
import org.quarkword.lib.wpblocks.Block;
import org.quarkword.posts.PostSnapshot;
import org.quarkword.posts.Posts;

/**
 * The blocks module's rendering SPI served by the pipeline: WordPress's {@code render_block} with the post of the
 * given id as the current post (its {@code postId} and {@code postType} in the block context), as the block renderer
 * endpoint sets it up.
 */
@ApplicationScoped
public class PipelineBlockRendering implements BlockRendering {

    private final Pipeline pipeline;
    private final Posts posts;

    @Inject
    public PipelineBlockRendering(Pipeline pipeline, Posts posts) {
        this.pipeline = pipeline;
        this.posts = posts;
    }

    @Override
    public String render(Block parsed, OptionalLong postId) {
        return ScopeAccess.run(() -> {
            Optional<RenderPost> post = postId.isPresent()
                    ? posts.find(PostId.of(postId.getAsLong())).map(PostSnapshot::renderPost)
                    : Optional.empty();
            if (post.isEmpty()) {
                return pipeline.renderBlock(parsed);
            }
            return ScopeAccess.currentImpl().withPost(post, () -> pipeline.renderBlock(parsed));
        });
    }
}
