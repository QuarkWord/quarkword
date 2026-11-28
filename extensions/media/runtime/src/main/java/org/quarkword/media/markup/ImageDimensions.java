package org.quarkword.media.markup;

import java.util.Optional;
import org.quarkword.media.markup.AttachmentData.Size;

/** The width and height of an attachment's image read from the file name its URL shows. */
public final class ImageDimensions {

    private ImageDimensions() {}

    /**
     * The dimensions of the file {@code src} names: the main file's when {@code src} contains the main file's name
     * (and the metadata stores its dimensions), else those of the first stored size whose file is {@code src}'s last
     * path segment exactly; empty otherwise.
     */
    public static Optional<int[]> fromSrc(AttachmentData a, String src) {
        String mainName = ImageSrcset.baseName(a.file());
        if (!a.file().isEmpty() && src.contains(mainName)) {
            if (a.width().isPresent() && a.height().isPresent()) {
                return Optional.of(new int[] {a.width().getAsInt(), a.height().getAsInt()});
            }
            return Optional.empty();
        }
        String srcName = ImageSrcset.baseName(src);
        for (Size size : a.sizes()) {
            if (size.file().equals(srcName)) {
                return Optional.of(new int[] {size.width(), size.height()});
            }
        }
        return Optional.empty();
    }
}
