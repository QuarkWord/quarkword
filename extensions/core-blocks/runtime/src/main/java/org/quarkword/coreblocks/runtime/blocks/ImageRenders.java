package org.quarkword.coreblocks.runtime.blocks;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import org.quarkword.blocks.BlockInstance;
import org.quarkword.blocksrender.RenderScope;

/**
 * The image renderer's lightbox decisions of one request, held in the request's {@link RenderScope} (WordPress adds
 * or removes its lightbox filter as each image renders, so the decision belongs to that image). An image is marked by
 * its block instance, by identity: the render of that instance marks it on or off, and a render that returned before
 * deciding (no {@code img}, no {@code src}) leaves it as it was. WordPress keeps only the last image's decision, for
 * the whole request, so an image that renders nothing right after a lightbox image still gets the lightbox's pass over
 * its empty output; QuarkWord decides per image so that no image ever acts on another's decision (the empty output
 * stays empty either way). It also counts the lightbox images of each gallery, by the {@code galleryId} their state
 * entry holds, so a gallery reads its count without going through the request's whole state. Same-thread, as the scope
 * is.
 */
final class ImageRenders {

    private final Set<BlockInstance> lightboxOn = Collections.newSetFromMap(new IdentityHashMap<>());

    /** The lightbox images whose state entry names each {@code galleryId}, compared as JSON values. */
    private final Map<JsonNode, Integer> galleryImages = new HashMap<>();

    private ImageRenders() {}

    /** The decisions of {@code scope}'s request, made on first use. */
    static ImageRenders of(RenderScope scope) {
        return scope.slot(ImageRenders.class, ImageRenders::new);
    }

    /** Records whether the lightbox applies to {@code image}, replacing an earlier decision for it. */
    void lightbox(BlockInstance image, boolean on) {
        Objects.requireNonNull(image, "image");
        if (on) {
            lightboxOn.add(image);
        } else {
            lightboxOn.remove(image);
        }
    }

    /** Whether the last render of {@code image} turned the lightbox on. */
    boolean lightboxOn(BlockInstance image) {
        return lightboxOn.contains(Objects.requireNonNull(image, "image"));
    }

    /** Counts a lightbox image whose state entry holds {@code galleryId} ({@code null} or a JSON null for none). */
    void lightboxImage(JsonNode galleryId) {
        if (galleryId != null && !galleryId.isNull()) {
            galleryImages.merge(galleryId.deepCopy(), 1, Integer::sum);
        }
    }

    /**
     * How many lightbox images of the request so far hold {@code galleryId} in their state entry: WordPress's count of
     * the {@code core/image} state's entries with that {@code galleryId}.
     */
    int lightboxImages(JsonNode galleryId) {
        return galleryId == null || galleryId.isNull() ? 0 : galleryImages.getOrDefault(galleryId, 0);
    }
}
