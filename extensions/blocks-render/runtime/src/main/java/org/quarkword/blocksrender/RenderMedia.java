package org.quarkword.blocksrender;

import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalInt;
import org.quarkword.posts.PostOrder;

/**
 * How the renderer reaches attachments. The default bean has no media and answers "no attachment" everywhere; with
 * the media module present, a media-backed bean replaces it. The types here are this module's own, so the module
 * loads without the media module.
 */
public interface RenderMedia {

    /** Whether attachments can be read at all; false for the default bean. */
    boolean present();

    /** The attachment with this id on the current site, as the markup needs it; empty for any other id. */
    Optional<AttachmentView> attachment(long id);

    /**
     * The attachments among {@code ids} that exist, read together as WordPress primes its post cache for a list of
     * ids (one query for the posts and one for their stored data), in the order given; a missing id has no entry.
     */
    Map<Long, AttachmentView> attachments(Collection<Long> ids);

    /**
     * WordPress's {@code wp_get_attachment_image(id, size, false, attr)}: the attachment's {@code <img>} tag at
     * {@code size}, with the caller's attributes and the loading attributes the caller computed for it (empty inside
     * another content filter, as WordPress gives nothing there); {@code ""} when the attachment does not exist or has
     * no image at that size.
     */
    String attachmentImage(long id, ImageSize size, Map<String, String> attr, Map<String, String> loading);

    /**
     * The image attachments a gallery shows, WordPress's gallery query: attachments of status {@code inherit} whose
     * type is an image, as stored, whoever asks (the query checks no capability, as WordPress's checks none), in
     * {@code query}'s order. Empty when {@code query} names a parent that must be visible and the current viewer may
     * not see it. The default bean has none.
     */
    List<GalleryAttachment> galleryAttachments(GalleryQuery query);

    /**
     * WordPress's {@code get_attachment_link}: the page of the attachment with this id, as the site's permalinks
     * write it; empty for any other id.
     */
    Optional<String> attachmentPageLink(long id);

    /**
     * The file URL ({@code wp_get_attachment_url}) of the first attachment of {@code post} whose type starts with
     * {@code mimePrefix} and {@code /} ({@code audio}, {@code video}), as WordPress's {@code get_attached_media}
     * reads them: any status but trash, whoever asks, by menu order (ties by id); empty when there is none. The
     * default bean has none.
     */
    Optional<String> firstChildOfType(long post, String mimePrefix);

    /**
     * WordPress's {@code wp_get_attachment_image_src(id, size)}: the URL, width and height of the file shown for
     * {@code size}, as {@link #attachmentImage} would show it (the main file when the attachment has no file of that
     * size, as WordPress falls back to it); empty when the attachment does not exist or has no image (an audio file, a
     * document without a preview). The default bean has none.
     */
    Optional<ImageSource> imageSrc(long id, ImageSize size);

    /**
     * The audio or video attachments a playlist shows: {@link #galleryAttachments}'s query with {@code type}
     * ({@code audio} or {@code video}) in place of {@code image} as the type prefix, each with the facts a playlist
     * track writes. The default bean has none.
     */
    List<MediaTrack> mediaTracks(GalleryQuery query, String type);

    /** The file shown for an image size: its URL and the width and height to write. */
    record ImageSource(String url, int width, int height) {

        public ImageSource {
            Objects.requireNonNull(url, "url");
        }
    }

    /** One audio or video track of a playlist. */
    interface MediaTrack {

        /** The attachment post's id. */
        long id();

        /** Its raw title. */
        String title();

        /** Its raw caption (the post excerpt). */
        String caption();

        /** Its raw description (the post content). */
        String description();

        /** Its file's URL ({@code wp_get_attachment_url}); {@code ""} when it has none. */
        String fileUrl();

        /** Its type, WordPress's {@code post_mime_type} ({@code audio/mpeg}). */
        String mimeType();

        /**
         * The keys of WordPress's {@code wp_get_attachment_id3_keys} for display ({@code artist}, {@code album},
         * {@code genre}, {@code year}, {@code length_formatted}, in that order) whose stored metadata value is not
         * empty as PHP's {@code empty()} reads it, each with its value as stored. A copy. An empty object here is the
         * empty PHP array, which {@code json_encode} writes as {@code []}: a playlist writing it prints {@code []},
         * not {@code {}}.
         */
        ObjectNode meta();

        /**
         * Whether its metadata ({@code wp_get_attachment_metadata}) holds anything: WordPress writes a video track's
         * dimensions only then.
         */
        boolean hasMetadata();

        /** The width its metadata stores, when that is an integer. */
        OptionalInt width();

        /** The height its metadata stores, when that is an integer. */
        OptionalInt height();

        /**
         * Its own featured image's id ({@code get_post_thumbnail_id} of the track: its {@code _thumbnail_id} as an
         * integer); 0 without one.
         */
        long thumbnailId();

        /**
         * Its own featured image at {@code full}; empty when it has none ({@link #thumbnailId()} 0, where WordPress
         * shows the type's icon) or when the featured image has no image there ({@link #thumbnailId()} not 0: a
         * missing post or a file that is no image, where WordPress writes no {@code image} for the track).
         */
        Optional<ImageSource> image();

        /**
         * {@link #image()} at {@code thumbnail}; WordPress writes the track's {@code thumb} only when it is present.
         */
        Optional<ImageSource> thumb();

        /**
         * WordPress's {@code wp_get_attachment_link(id)}: {@code <a href='URL'>TEXT</a>} with the file's URL
         * ({@code esc_url}) and the raw title, or, when the title is blank, the stored file's base name without its
         * extension (escaped); {@code Missing Attachment} when the attachment has no file URL.
         */
        String link();
    }

    /**
     * A gallery query.
     *
     * @param include the attachments to show, by id (each read once, in this order for a {@link
     *     org.quarkword.posts.OrderKey#POST_IN} order); present with no id, it is every image attachment of the site,
     *     one page of the site's {@code posts_per_page}, as WordPress's query without an id list reads it; empty for
     *     the children of {@code parent}
     * @param parent the post whose attached images are shown when {@code include} is empty; 0 for the unattached ones
     * @param exclude the ids left out of the children
     * @param order the order, applied in turn
     * @param parentMustBeVisible whether the parent must be one the current viewer may read and whose password, if it
     *     has one, the visitor gave, else the gallery shows nothing
     * @param parentPasswordGiven whether the visitor gave the parent's password
     * @param limit the most attachments shown, when present (a positive number), as WordPress's
     *     {@code posts_per_page}; the gallery block's attached media shows at most 100
     */
    record GalleryQuery(
            Optional<List<Long>> include,
            long parent,
            List<Long> exclude,
            List<PostOrder> order,
            boolean parentMustBeVisible,
            boolean parentPasswordGiven,
            OptionalInt limit) {

        public GalleryQuery {
            include = Objects.requireNonNull(include, "include").map(List::copyOf);
            exclude = List.copyOf(exclude);
            order = List.copyOf(order);
            Objects.requireNonNull(limit, "limit");
            if (limit.isPresent() && limit.getAsInt() <= 0) {
                throw new IllegalArgumentException("a gallery limit is a positive number: " + limit.getAsInt());
            }
        }

        /** A gallery query without a limit, as the gallery shortcode reads it. */
        public GalleryQuery(
                Optional<List<Long>> include,
                long parent,
                List<Long> exclude,
                List<PostOrder> order,
                boolean parentMustBeVisible,
                boolean parentPasswordGiven) {
            this(include, parent, exclude, order, parentMustBeVisible, parentPasswordGiven, OptionalInt.empty());
        }
    }

    /** One image of a gallery. */
    interface GalleryAttachment {

        /** The attachment post's id. */
        long id();

        /** Its raw title. */
        String title();

        /** Its raw caption (the post excerpt). */
        String caption();

        /** The width its metadata stores; empty when it stores none. */
        OptionalInt width();

        /** The height its metadata stores; empty when it stores none. */
        OptionalInt height();

        /** Its file's URL ({@code wp_get_attachment_url}). */
        String fileUrl();

        /** The base name of its stored file without the last extension ({@code pathinfo(..., PATHINFO_FILENAME)}). */
        String fileName();

        /** Its page's link ({@code get_attachment_link}). */
        String pageLink();

        /**
         * Its {@code <img>} tag at {@code size} with the caller's attributes and no loading attributes, as
         * {@code wp_get_attachment_image} writes it inside {@code the_content}; {@code ""} when it has no image there.
         */
        String image(ImageSize size, Map<String, String> attr);
    }

    /** An attachment as the content filters read it. */
    interface AttachmentView {

        /** The attachment post's id. */
        long id();

        /** Whether its metadata stores any generated size. */
        boolean hasSizes();

        /**
         * Whether {@code src} shows the image as it was before a later edit: the metadata's file carries an edit
         * marker ({@code -e} and thirteen digits) that {@code src}'s file name lacks.
         */
        boolean editMismatch(String src);

        /** The width and height the file {@code src} names stand for, read from the file name; empty when unknown. */
        Optional<int[]> dimensionsForSrc(String src);

        /** The srcset of the image {@code src} shown at {@code width}x{@code height}; empty when there is none. */
        Optional<String> srcset(String src, long width, long height);

        /** The {@code sizes} value of the image shown {@code width} pixels wide; empty for a width of 0. */
        Optional<String> sizesFor(long width);

        /**
         * WordPress's {@code wp_get_attachment_url}: the stored file's URL, else the attachment's guid; empty when it
         * has neither.
         */
        Optional<String> fileUrl();

        /**
         * The width its metadata ({@code wp_get_attachment_metadata}) stores, when that is a PHP integer; empty when it
         * stores none or another value (the string {@code "1920"} included).
         */
        OptionalInt width();

        /** The height its metadata stores, as {@link #width()}. */
        OptionalInt height();

        /** Its raw alternative text ({@code _wp_attachment_image_alt}); {@code ""} without one. */
        String alt();

        /** Its type, WordPress's {@code post_mime_type} ({@code video/mp4}); {@code ""} when none is stored. */
        String mimeType();
    }

    /** A requested image size: a size name or a box. */
    sealed interface ImageSize permits Named, Box {}

    /** A size by name ({@code thumbnail}, {@code medium}, {@code full}, a registered or a stored size). */
    record Named(String name) implements ImageSize {

        public Named {
            Objects.requireNonNull(name, "name");
        }
    }

    /** A box of {@code width}x{@code height} pixels the image is fitted into (0 = no limit that way). */
    record Box(int width, int height) implements ImageSize {}
}
