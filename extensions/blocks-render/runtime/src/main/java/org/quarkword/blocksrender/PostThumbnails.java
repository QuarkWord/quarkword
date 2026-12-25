package org.quarkword.blocksrender;

import java.util.Collection;
import java.util.Map;
import java.util.Optional;
import org.quarkword.core.PostId;
import org.quarkword.posts.PostSnapshot;

/**
 * WordPress's post thumbnail template functions as the core renderers call them. The post is read as the request's
 * viewer reads it ({@code RenderScope.post}), so a post the viewer may not read has no thumbnail here, where WordPress
 * reads any post (a deliberate difference); the thumbnail attachment is read as WordPress reads it, whoever asks.
 * Calls run in the request's render scope.
 */
public interface PostThumbnails {

    /**
     * {@code get_post_thumbnail_id(post)}: the post's {@code _thumbnail_id} as an integer, as WordPress casts the
     * stored value; 0 without one, and for a post that does not exist or the viewer may not read.
     */
    long thumbnailId(PostId post);

    /**
     * {@code get_the_post_thumbnail(post, size, attr)}: the thumbnail's {@code <img>} tag at {@code size}
     * ({@code wp_get_attachment_image}). Its {@code class} is the caller's {@code class} when {@code attr} has one,
     * else {@code attachment-<size> size-<size>}, with {@code wp-post-image} appended after a space. The other
     * attributes of {@code attr} follow {@code src}, {@code class} and {@code alt} in their order, except a PHP-numeric
     * {@code width} or {@code height}, which replaces the written dimension (as its {@code absint}) and is never an
     * attribute; a non-numeric one is dropped. The loading attributes are those of the {@code the_post_thumbnail}
     * context: in the loop of the main query while the render scope is in the loop ({@code BlockRenders.withLoopPost}),
     * none while {@code the_content}'s {@code do_blocks} step renders the caller (its content tags add them then). A
     * size the theme does not register shows the full image. {@code ""} when the post has no thumbnail, or the
     * thumbnail is no attachment with an image.
     */
    String html(PostId post, String size, Map<String, String> attr);

    /**
     * {@code get_the_post_thumbnail_url(post, size)}: the URL of the thumbnail's file at {@code size}; empty without a
     * thumbnail or when it has no image.
     */
    Optional<String> url(PostId post, String size);

    /** The thumbnail attachment's raw alternative text ({@code _wp_attachment_image_alt}); {@code ""} without one. */
    String alt(PostId post);

    /**
     * {@code update_post_thumbnail_cache}: reads the featured-image attachments of {@code posts} (their thumbnail ids
     * as {@link #thumbnailId} reads them) in one batch for this request, so the later calls for them read no
     * attachment again.
     */
    void prime(Collection<PostSnapshot> posts);
}
