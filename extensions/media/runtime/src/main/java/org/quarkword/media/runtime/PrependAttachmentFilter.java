package org.quarkword.media.runtime;

import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.function.LongFunction;
import java.util.function.Supplier;
import org.quarkword.core.ContentFilter;
import org.quarkword.core.PostId;
import org.quarkword.core.RenderContext;
import org.quarkword.core.RenderPost;
import org.quarkword.core.SiteContext;
import org.quarkword.core.WordPressPriority;
import org.quarkword.media.ImageSizes;
import org.quarkword.media.Media;
import org.quarkword.media.MediaFeature;
import org.quarkword.media.MediaSnapshot;
import org.quarkword.media.markup.AttachmentData;
import org.quarkword.media.markup.AttachmentImage;
import org.quarkword.media.markup.ContentPlayers;
import org.quarkword.media.markup.PrependAttachment;
import org.quarkword.posts.FeaturedImages;

/**
 * WordPress's {@code prepend_attachment} on {@code the_content}, priority 10 after {@code shortcode_unautop}: when the
 * post being rendered is an attachment, its markup ({@link PrependAttachment}) and a line feed go in front of the
 * content, so the image or player of an attachment's page is not wrapped in paragraphs (unless {@code wpautop} runs
 * later in the request, as WordPress re-adds it after a block post). Any other post, no post, an attachment without
 * a media row, or a site whose media feature is off: the content unchanged. The attachment is read as stored,
 * whoever asks; its URLs are the storage's.
 */
@ApplicationScoped
@Priority(WordPressPriority.BASE - WordPressPriority.SUB_ORDERS * 10 - 3)
public class PrependAttachmentFilter implements ContentFilter {

    private final LongFunction<Optional<AttachmentData>> attachments;
    private final Supplier<AttachmentImage.SizeOptions> sizes;
    private final ContentPlayers players;

    @Inject
    public PrependAttachmentFilter(Media media, ImageSizes sizes, SiteContext site, ContentPlayers players) {
        this(
                id -> site.features().isEnabled(MediaFeature.KEY)
                        ? media.read(PostId.of(id)).map(snapshot -> data(media, snapshot))
                        : Optional.empty(),
                () -> AttachmentImage.SizeOptions.of(sizes.registered(), OptionalInt.empty(), ""),
                players);
        Objects.requireNonNull(media, "media");
        Objects.requireNonNull(sizes, "sizes");
        Objects.requireNonNull(site, "site");
    }

    /**
     * The filter over other attachment data, for renderers outside the container: {@code attachments} answers an
     * attachment id's markup data (its poster set for a video), {@code sizes} the site's size options.
     */
    public PrependAttachmentFilter(
            LongFunction<Optional<AttachmentData>> attachments,
            Supplier<AttachmentImage.SizeOptions> sizes,
            ContentPlayers players) {
        this.attachments = Objects.requireNonNull(attachments, "attachments");
        this.sizes = Objects.requireNonNull(sizes, "sizes");
        this.players = Objects.requireNonNull(players, "players");
    }

    @Override
    public String apply(String html, RenderContext ctx) {
        Objects.requireNonNull(html, "html");
        Optional<RenderPost> post = Objects.requireNonNull(ctx, "ctx").post();
        if (post.isEmpty() || !"attachment".equals(post.get().type())) {
            return html;
        }
        long id = post.get().id().value();
        Optional<AttachmentData> attachment = attachments.apply(id);
        if (attachment.isEmpty()) {
            return html;
        }
        return PrependAttachment.markup(attachment.get(), sizes.get(), players.env(id)) + "\n" + html;
    }

    /**
     * The attachment with its stored file's URL (else its guid, as WordPress's attachment URL falls back) and, for a
     * video (or an imported file, which may play as one), its featured image's URL as the poster. A featured id that
     * is not an attachment of the site gives no poster, as WordPress's {@code false} attachment URL gives none.
     */
    private static AttachmentData data(Media media, MediaSnapshot snapshot) {
        AttachmentData data = AttachmentData.of(snapshot, fileUrl(snapshot), false);
        if (!snapshot.mimeType().startsWith("video/") && !snapshot.mimeType().equals("import")) {
            return data;
        }
        long cover = FeaturedImages.of(snapshot.post());
        if (cover <= 0) {
            return data;
        }
        return data.withPoster(media.read(PostId.of(cover))
                .map(PrependAttachmentFilter::fileUrl)
                .orElse(""));
    }

    private static String fileUrl(MediaSnapshot snapshot) {
        return snapshot.attachedFile().isEmpty() ? snapshot.post().guid() : snapshot.url();
    }
}
