package org.quarkword.blocksrender.runtime;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import org.quarkword.blocksrender.RenderMedia;
import org.quarkword.blocksrender.ThemeSupports;
import org.quarkword.core.PostId;
import org.quarkword.core.SiteContext;
import org.quarkword.media.ImageSizes;
import org.quarkword.media.Media;
import org.quarkword.media.MediaFeature;
import org.quarkword.media.MediaSnapshot;
import org.quarkword.media.markup.AttachmentData;
import org.quarkword.media.markup.AttachmentImage;
import org.quarkword.media.markup.ImageDimensions;
import org.quarkword.media.markup.ImageSrcset;

/**
 * The renderer's media access with the media module: the current site's attachments as stored (no capability is
 * checked, as WordPress's own lookups check none), their markup from the media module's markup API. A site whose
 * media feature is off has no attachment here. Left out of an application without the media module.
 */
@ApplicationScoped
public class MediaRenderMedia implements RenderMedia {

    private final Media media;
    private final ImageSizes sizes;
    private final ThemeSupports theme;
    private final SiteContext site;

    @Inject
    public MediaRenderMedia(Media media, ImageSizes sizes, ThemeSupports theme, SiteContext site) {
        this.media = Objects.requireNonNull(media, "media");
        this.sizes = Objects.requireNonNull(sizes, "sizes");
        this.theme = Objects.requireNonNull(theme, "theme");
        this.site = Objects.requireNonNull(site, "site");
    }

    /** Attachments can be read unless the current site's media feature is off. */
    @Override
    public boolean present() {
        return site.features().isEnabled(MediaFeature.KEY);
    }

    @Override
    public Optional<AttachmentView> attachment(long id) {
        return data(id).map(MediaRenderMedia::view);
    }

    @Override
    public Map<Long, AttachmentView> attachments(Collection<Long> ids) {
        Map<Long, AttachmentView> out = new LinkedHashMap<>();
        if (!present()) {
            return out;
        }
        for (Long id : new LinkedHashSet<>(Objects.requireNonNull(ids, "ids"))) {
            attachment(id).ifPresent(view -> out.put(id, view));
        }
        return out;
    }

    @Override
    public String attachmentImage(long id, ImageSize size, Map<String, String> attr, Map<String, String> loading) {
        Objects.requireNonNull(size, "size");
        Objects.requireNonNull(attr, "attr");
        Objects.requireNonNull(loading, "loading");
        return data(id).map(a -> AttachmentImage.tag(
                        a,
                        size(size),
                        attr,
                        loading,
                        AttachmentImage.SizeOptions.of(sizes.registered(), theme.contentWidth(), "")))
                .orElse("");
    }

    private Optional<AttachmentData> data(long id) {
        if (id <= 0 || !present()) {
            return Optional.empty();
        }
        return media.read(PostId.of(id)).map(MediaRenderMedia::data);
    }

    /** The attachment with its stored file's URL, else its guid, as WordPress's attachment URL falls back. */
    static AttachmentData data(MediaSnapshot snapshot) {
        String fileUrl = snapshot.attachedFile().isEmpty() ? snapshot.post().guid() : snapshot.url();
        return AttachmentData.of(snapshot, fileUrl, false);
    }

    /** The content filters' view of an attachment's markup data. */
    static AttachmentView view(AttachmentData a) {
        return new AttachmentView() {
            @Override
            public long id() {
                return a.id();
            }

            @Override
            public boolean hasSizes() {
                return !a.sizes().isEmpty();
            }

            @Override
            public boolean editMismatch(String src) {
                return ImageSrcset.srcLacksEditMarker(a, src);
            }

            @Override
            public Optional<int[]> dimensionsForSrc(String src) {
                return ImageDimensions.fromSrc(a, src);
            }

            @Override
            public Optional<String> srcset(String src, long width, long height) {
                return ImageSrcset.srcset(a, src, width, height);
            }

            @Override
            public Optional<String> sizesFor(long width) {
                return ImageSrcset.sizes(width);
            }
        };
    }

    /** The media module's size for this module's. */
    static AttachmentImage.ImageSize size(ImageSize size) {
        return switch (size) {
            case Named named -> new AttachmentImage.Named(named.name());
            case Box box -> new AttachmentImage.Box(box.width(), box.height());
        };
    }
}
