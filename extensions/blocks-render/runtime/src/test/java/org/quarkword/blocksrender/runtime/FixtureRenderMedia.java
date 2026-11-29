package org.quarkword.blocksrender.runtime;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.MissingNode;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import org.quarkword.blocksrender.RenderMedia;
import org.quarkword.media.Crop;
import org.quarkword.media.ImageSizeDefinition;
import org.quarkword.media.markup.AttachmentData;
import org.quarkword.media.markup.AttachmentImage;
import org.quarkword.testing.wporacle.OracleJson;

/**
 * A {@link RenderMedia} over the attachments of {@code render-fixtures.json} (CC section 0), as the php harness
 * primes them: the uploads under {@code http://example.org/wp-content/uploads}, the stored metadata in stored order,
 * the alternative text from {@code _wp_attachment_image_alt}. A case may replace an attachment's metadata. The size
 * options are WordPress's defaults (thumbnail 150x150, medium 300x300, medium_large 768x0, large 1024x1024, the
 * registered 1536x1536 and 2048x2048), with an optional content width. The markup goes through the media module's
 * API, as {@link MediaRenderMedia} sends it.
 */
final class FixtureRenderMedia implements RenderMedia {

    static final String UPLOADS = "http://example.org/wp-content/uploads";

    static final String ICONS = "http://example.org/wp-includes/images/media/";

    private static final Map<Long, JsonNode> ROWS = rows();

    private final Map<Long, JsonNode> metadata;
    private final OptionalInt contentWidth;
    private final Map<String, ImageSizeDefinition> registered;

    private FixtureRenderMedia(
            Map<Long, JsonNode> metadata, OptionalInt contentWidth, Map<String, ImageSizeDefinition> registered) {
        this.metadata = metadata;
        this.contentWidth = contentWidth;
        this.registered = registered;
    }

    /** The fixtures as stored, WordPress's default sizes, no content width. */
    static FixtureRenderMedia standard() {
        return new FixtureRenderMedia(Map.of(), OptionalInt.empty(), defaultSizes());
    }

    /** These attachments' metadata replaced (a {@code null} or missing node: no metadata). */
    FixtureRenderMedia withMetadata(Map<Long, JsonNode> replaced) {
        Map<Long, JsonNode> all = new HashMap<>(metadata);
        all.putAll(replaced);
        return new FixtureRenderMedia(all, contentWidth, registered);
    }

    FixtureRenderMedia withContentWidth(OptionalInt width) {
        return new FixtureRenderMedia(metadata, width, registered);
    }

    /** The registered sizes replaced (the four built-in names stand for the site's size options). */
    FixtureRenderMedia withSizes(Map<String, ImageSizeDefinition> sizes) {
        return new FixtureRenderMedia(metadata, contentWidth, sizes);
    }

    static Map<String, ImageSizeDefinition> defaultSizes() {
        Map<String, ImageSizeDefinition> sizes = new LinkedHashMap<>();
        sizes.put("thumbnail", new ImageSizeDefinition("thumbnail", 150, 150, Crop.none()));
        sizes.put("medium", new ImageSizeDefinition("medium", 300, 300, Crop.none()));
        sizes.put("medium_large", new ImageSizeDefinition("medium_large", 768, 0, Crop.none()));
        sizes.put("large", new ImageSizeDefinition("large", 1024, 1024, Crop.none()));
        sizes.put("1536x1536", new ImageSizeDefinition("1536x1536", 1536, 1536, Crop.none()));
        sizes.put("2048x2048", new ImageSizeDefinition("2048x2048", 2048, 2048, Crop.none()));
        return sizes;
    }

    AttachmentImage.SizeOptions sizeOptions() {
        return AttachmentImage.SizeOptions.of(registered, contentWidth, ICONS);
    }

    @Override
    public boolean present() {
        return true;
    }

    @Override
    public Optional<AttachmentView> attachment(long id) {
        return data(id).map(MediaRenderMedia::view);
    }

    @Override
    public Map<Long, AttachmentView> attachments(Collection<Long> ids) {
        Map<Long, AttachmentView> out = new LinkedHashMap<>();
        for (Long id : ids) {
            attachment(id).ifPresent(view -> out.put(id, view));
        }
        return out;
    }

    @Override
    public String attachmentImage(long id, ImageSize size, Map<String, String> attr, Map<String, String> loading) {
        return data(id).map(a -> AttachmentImage.tag(a, MediaRenderMedia.size(size), attr, loading, sizeOptions()))
                .orElse("");
    }

    /** The fixture attachment {@code id} as the markup reads it. */
    Optional<AttachmentData> data(long id) {
        JsonNode row = ROWS.get(id);
        if (row == null || !"attachment".equals(row.path("post_type").asText())) {
            return Optional.empty();
        }
        JsonNode meta = row.path("meta");
        String attached = meta.path("_wp_attached_file").path(0).asText("");
        JsonNode stored = metadata.containsKey(id)
                ? metadata.get(id)
                : meta.path("_wp_attachment_metadata").path(0);
        if (stored == null) {
            stored = MissingNode.getInstance();
        }
        String folder = attached.substring(0, attached.lastIndexOf('/') + 1);
        List<AttachmentData.Size> sizes = new ArrayList<>();
        stored.path("sizes").properties().forEach(entry -> {
            JsonNode size = entry.getValue();
            String file = size.path("file").asText("");
            sizes.add(new AttachmentData.Size(
                    entry.getKey(),
                    file,
                    size.path("width").asInt(0),
                    size.path("height").asInt(0),
                    size.path("mime-type").asText(""),
                    UPLOADS + "/" + folder + file));
        });
        String fileUrl = attached.isEmpty() ? row.path("guid").asText("") : UPLOADS + "/" + attached;
        return Optional.of(new AttachmentData(
                id,
                row.path("post_mime_type").asText(""),
                fileUrl,
                row.path("post_title").asText(""),
                attached.substring(attached.lastIndexOf('/') + 1),
                meta.path("_wp_attachment_image_alt").path(0).asText(""),
                dimension(stored.get("width")),
                dimension(stored.get("height")),
                sizes,
                stored.path("file").isTextual() ? stored.get("file").textValue() : "",
                UPLOADS,
                Optional.ofNullable(stored.path("original_image").textValue()),
                ""));
    }

    private static OptionalInt dimension(JsonNode value) {
        return value != null && value.isIntegralNumber() && value.canConvertToInt()
                ? OptionalInt.of(value.intValue())
                : OptionalInt.empty();
    }

    private static Map<Long, JsonNode> rows() {
        try (InputStream stream = FixtureRenderMedia.class.getResourceAsStream("/render-fixtures.json")) {
            if (stream == null) {
                throw new IllegalStateException("missing test resource /render-fixtures.json");
            }
            Map<Long, JsonNode> rows = new HashMap<>();
            for (JsonNode row : OracleJson.MAPPER.readTree(stream).path("posts")) {
                rows.put(row.get("ID").asLong(), row);
            }
            return rows;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
