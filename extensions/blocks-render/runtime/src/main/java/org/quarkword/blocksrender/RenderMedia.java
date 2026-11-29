package org.quarkword.blocksrender;

import java.util.Collection;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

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

    /** The attachments among {@code ids} that exist, read together; a missing id has no entry. */
    Map<Long, AttachmentView> attachments(Collection<Long> ids);

    /**
     * WordPress's {@code wp_get_attachment_image(id, size, false, attr)}: the attachment's {@code <img>} tag at
     * {@code size}, with the caller's attributes and the loading attributes the caller computed for it (empty inside
     * another content filter, as WordPress gives nothing there); {@code ""} when the attachment does not exist or has
     * no image at that size.
     */
    String attachmentImage(long id, ImageSize size, Map<String, String> attr, Map<String, String> loading);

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
