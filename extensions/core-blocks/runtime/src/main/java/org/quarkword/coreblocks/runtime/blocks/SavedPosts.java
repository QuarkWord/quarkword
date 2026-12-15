package org.quarkword.coreblocks.runtime.blocks;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.Optional;
import org.quarkword.blocksrender.RenderScope;
import org.quarkword.core.PostId;
import org.quarkword.posts.PostSnapshot;

/** The post a saved or context value names, as WordPress's {@code get_post} reads such a value. */
final class SavedPosts {

    private SavedPosts() {}

    /**
     * WordPress's {@code get_post(value)} for a decoded attribute or context value:
     *
     * <ul>
     *   <li>a value empty as PHP reads it ({@code 0}, {@code -0}, {@code 0.0}, {@code "0"}, {@code ""}, false, null, an
     *       empty list) names the global post, the scope's {@link RenderScope#currentPost() current post}, and nothing
     *       when there is none;
     *   <li>a numeric value (a number, or a text PHP reads as a number, such as {@code " 7"}) names the post PHP's
     *       {@code (int)} of it gives ({@code 7.9} is 7, an infinite or out-of-range float wraps as PHP casts it); 0 or
     *       less names nothing;
     *   <li>anything else names nothing.
     * </ul>
     *
     * The post is read through {@link RenderScope#post}, so a post the viewer may not read is absent here; callers
     * check the status WordPress checks on what they get.
     */
    static Optional<PostSnapshot> getPost(JsonNode value, RenderScope scope) {
        if (!PhpValues.truthy(value)) {
            return scope.currentPost().flatMap(post -> scope.post(post.id()));
        }
        if (!isNumeric(value)) {
            return Optional.empty();
        }
        long id = PhpValues.toLong(value);
        return id > 0 ? scope.post(PostId.of(id)) : Optional.empty();
    }

    /** PHP's {@code is_numeric} of a decoded JSON value: any number, or a numeric text. */
    static boolean isNumeric(JsonNode value) {
        if (value == null) {
            return false;
        }
        if (value.isNumber()) {
            return true;
        }
        return value.isTextual() && org.quarkword.core.runtime.PhpValues.isNumeric(value.textValue());
    }
}
