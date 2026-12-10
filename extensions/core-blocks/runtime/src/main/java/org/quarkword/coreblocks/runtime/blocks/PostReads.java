package org.quarkword.coreblocks.runtime.blocks;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.Objects;
import java.util.Optional;
import org.quarkword.blocks.BlockRenderContext;
import org.quarkword.blocksrender.MainQuery;
import org.quarkword.blocksrender.RenderScope;
import org.quarkword.core.PostId;
import org.quarkword.core.RenderPost;
import org.quarkword.posts.PostSnapshot;

/**
 * The two posts WordPress's post blocks read, and the only way the core renderers read either. Some blocks read the
 * global post ({@code get_post()} with no argument: post-title's text, post-content, post-time-to-read,
 * post-navigation-link); the others read the post their block context's {@code postId} names ({@code get_post($id)}).
 * WordPress keeps the two in step inside a loop, and each block keeps WordPress's choice. Public for the module's
 * tests only; it is not an API.
 */
public final class PostReads {

    private PostReads() {}

    /**
     * The global post: the main query's global post when the scope's current post is that post (as the request shows
     * it, with a preview's changes), else the current post as the viewer may read it ({@code scope.post}); empty
     * without a current post or when the viewer may not read it.
     */
    public static Optional<PostSnapshot> globalPost(RenderScope scope) {
        Objects.requireNonNull(scope, "scope");
        Optional<RenderPost> current = scope.currentPost();
        if (current.isEmpty()) {
            return Optional.empty();
        }
        PostId id = current.get().id();
        Optional<PostSnapshot> global = scope.mainQuery()
                .flatMap(MainQuery::globalPost)
                .filter(post -> post.id().equals(id));
        return global.isPresent() ? global : scope.post(id);
    }

    /**
     * The context post: {@code scope.post} of the id the block context's {@code postId} names
     * ({@link PhpValues#positiveId}); empty for no id, a junk one, or a post the viewer may not read. It never carries
     * a preview's changes, as WordPress's {@code get_post($id)} never does.
     */
    public static Optional<PostSnapshot> contextPost(BlockRenderContext context, RenderScope scope) {
        Objects.requireNonNull(context, "context");
        Objects.requireNonNull(scope, "scope");
        long id = PhpValues.positiveId(context.blockContext().get("postId"));
        return id > 0 ? scope.post(PostId.of(id)) : Optional.empty();
    }

    /** Whether the block context sets {@code postId} at all, whatever its value (PHP's {@code isset}: not null). */
    public static boolean hasContextPostId(BlockRenderContext context) {
        Objects.requireNonNull(context, "context");
        JsonNode id = context.blockContext().get("postId");
        return id != null && !id.isNull();
    }
}
