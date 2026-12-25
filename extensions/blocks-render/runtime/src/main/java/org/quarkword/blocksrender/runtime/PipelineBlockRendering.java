package org.quarkword.blocksrender.runtime;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.OptionalLong;
import org.quarkword.blocks.BlockRendering;
import org.quarkword.core.PostId;
import org.quarkword.core.RenderContext;
import org.quarkword.core.RenderPost;
import org.quarkword.core.SiteId;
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
        return render(parsed, postId, Optional.empty());
    }

    /**
     * {@link #render} as the answer of a REST request: when nothing has rendered yet in the request, its render
     * context says {@code servingRest()}, as the block renderer endpoint's request does in WordPress.
     */
    @Override
    public String renderServingRest(Block parsed, OptionalLong postId) {
        return render(parsed, postId, Optional.of(Map.of()));
    }

    /**
     * {@link #renderServingRest(Block, OptionalLong)} whose render context also gives the REST request's query string.
     */
    @Override
    public String renderServingRest(Block parsed, OptionalLong postId, Map<String, Object> query) {
        return render(parsed, postId, Optional.of(Map.copyOf(query)));
    }

    /** The render; {@code rest} the REST request's query string when one is answered. */
    private String render(Block parsed, OptionalLong postId, Optional<Map<String, Object>> rest) {
        return ScopeAccess.run(() -> {
            if (rest.isPresent()) {
                RequestRenderScope scope = ScopeAccess.currentImpl();
                scope.noteRenderContext(new ServingRest(scope.renderContext(), rest.get()));
            }
            Optional<RenderPost> post = postId.isPresent()
                    ? posts.find(PostId.of(postId.getAsLong())).map(PostSnapshot::renderPost)
                    : Optional.empty();
            if (post.isEmpty()) {
                return pipeline.renderBlock(parsed);
            }
            return ScopeAccess.currentImpl().withPost(post, () -> pipeline.renderBlock(parsed));
        });
    }

    /** The request's render context, answering a REST request. */
    private record ServingRest(RenderContext request, Map<String, Object> query) implements RenderContext {

        @Override
        public SiteId site() {
            return request.site();
        }

        @Override
        public Optional<RenderPost> post() {
            return request.post();
        }

        @Override
        public boolean mainLoop() {
            return request.mainLoop();
        }

        @Override
        public OptionalInt excerptLength() {
            return request.excerptLength();
        }

        @Override
        public boolean passwordGiven(PostId post) {
            return request.passwordGiven(post);
        }

        @Override
        public boolean secure() {
            return request.secure();
        }

        @Override
        public Optional<String> requestHost() {
            return request.requestHost();
        }

        @Override
        public boolean servingRest() {
            return true;
        }

        @Override
        public Optional<Object> queryParameter(String name) {
            return Optional.ofNullable(query.get(name)).or(() -> request.queryParameter(name));
        }
    }
}
