package org.quarkword.coreblocks.runtime;

import com.fasterxml.jackson.databind.node.TextNode;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import org.quarkword.blocksrender.BlockRenders;
import org.quarkword.blocksrender.RenderMedia;
import org.quarkword.blocksrender.RenderMedia.AttachmentView;
import org.quarkword.blocksrender.RenderMedia.ImageSource;
import org.quarkword.blocksrender.RenderScope;
import org.quarkword.blocksrender.runtime.LoadingOptimization;
import org.quarkword.core.PostId;
import org.quarkword.core.runtime.PhpValues;
import org.quarkword.coreblocks.PostThumbnails;
import org.quarkword.posts.FeaturedImages;
import org.quarkword.posts.PostSnapshot;

/**
 * The post thumbnails of the request's render scope: the post as the scope reads it for the viewer, the thumbnail
 * through the renderer's media access (which reads an attachment once per request), the {@code <img>} tag through
 * {@code RenderMedia.attachmentImage} with the loading attributes of the {@code the_post_thumbnail} context.
 */
@ApplicationScoped
public class ScopePostThumbnails implements PostThumbnails {

    /** WordPress's loading context while it fetches a post thumbnail's markup. */
    static final String CONTEXT = "the_post_thumbnail";

    private final BlockRenders renders;
    private final RenderMedia media;
    private final LoadingOptimization loading;

    @Inject
    public ScopePostThumbnails(BlockRenders renders, RenderMedia media, LoadingOptimization loading) {
        this.renders = Objects.requireNonNull(renders, "renders");
        this.media = Objects.requireNonNull(media, "media");
        this.loading = Objects.requireNonNull(loading, "loading");
    }

    @Override
    public long thumbnailId(PostId post) {
        Objects.requireNonNull(post, "post");
        return renders.scope().post(post).map(FeaturedImages::of).orElse(0L);
    }

    @Override
    public String html(PostId post, String size, Map<String, String> attr) {
        Objects.requireNonNull(size, "size");
        Objects.requireNonNull(attr, "attr");
        RenderScope scope = renders.scope();
        long id = thumbnailId(post);
        if (id <= 0) {
            return "";
        }
        RenderMedia.Named named = new RenderMedia.Named(size);
        Optional<ImageSource> source = media.imageSrc(id, named);
        if (source.isEmpty()) {
            return "";
        }
        Map<String, String> given = new LinkedHashMap<>(attr);
        String classes = given.containsKey("class") ? given.get("class") : "attachment-" + size + " size-" + size;
        given.put("class", classes + " wp-post-image");
        Map<String, String> input = new LinkedHashMap<>(given);
        input.put("width", dimension(attr.get("width"), source.get().width()));
        input.put("height", dimension(attr.get("height"), source.get().height()));
        Map<String, String> loadingAttributes = loading.attributes("img", input, CONTEXT, scope.inTheLoop());
        return media.attachmentImage(id, named, given, loadingAttributes);
    }

    /**
     * The dimension {@code wp_get_attachment_image} writes: the caller's value when it is PHP-numeric, as its
     * {@code absint}, else the shown file's.
     */
    static String dimension(String given, int shown) {
        if (given == null || !PhpValues.isNumeric(given)) {
            return Integer.toString(shown);
        }
        long value = PhpValues.toLong(TextNode.valueOf(given));
        return Long.toString(value == Long.MIN_VALUE ? Long.MAX_VALUE : Math.abs(value));
    }

    @Override
    public Optional<String> url(PostId post, String size) {
        Objects.requireNonNull(size, "size");
        long id = thumbnailId(post);
        return id <= 0
                ? Optional.empty()
                : media.imageSrc(id, new RenderMedia.Named(size)).map(ImageSource::url);
    }

    @Override
    public void prime(Collection<PostSnapshot> posts) {
        Objects.requireNonNull(posts, "posts");
        List<Long> ids = new ArrayList<>();
        for (PostSnapshot post : posts) {
            long id = thumbnailId(post.id());
            if (id > 0) {
                ids.add(id);
            }
        }
        if (!ids.isEmpty()) {
            // the request's media access keeps what it reads, so each later read of these finds them
            media.attachments(ids);
        }
    }

    @Override
    public String alt(PostId post) {
        long id = thumbnailId(post);
        return id <= 0 ? "" : media.attachment(id).map(AttachmentView::alt).orElse("");
    }
}
