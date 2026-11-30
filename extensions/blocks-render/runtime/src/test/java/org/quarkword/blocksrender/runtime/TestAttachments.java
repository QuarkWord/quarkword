package org.quarkword.blocksrender.runtime;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import org.quarkword.media.markup.AttachmentData;

/**
 * An ad-hoc attachment row of a parity case (shaped as the rows of {@code render-fixtures.json}: its
 * {@code meta} holds {@code _wp_attached_file}, {@code _wp_attachment_metadata}, {@code _wp_attachment_image_alt})
 * as the media module's markup reads it, the uploads under {@link FixtureRenderMedia#UPLOADS}, the file URL its
 * guid when it has no attached file.
 */
final class TestAttachments {

    private TestAttachments() {}

    static AttachmentData data(JsonNode row) {
        JsonNode meta = row.path("meta");
        String attached = meta.path("_wp_attached_file").path(0).asText("");
        JsonNode stored = meta.path("_wp_attachment_metadata").path(0);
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
                    FixtureRenderMedia.UPLOADS + "/" + folder + file));
        });
        String fileUrl = attached.isEmpty() ? row.path("guid").asText("") : FixtureRenderMedia.UPLOADS + "/" + attached;
        return new AttachmentData(
                row.path("ID").asLong(),
                row.path("post_mime_type").asText(""),
                fileUrl,
                row.path("post_title").asText(""),
                attached.substring(attached.lastIndexOf('/') + 1),
                meta.path("_wp_attachment_image_alt").path(0).asText(""),
                dimension(stored.get("width")),
                dimension(stored.get("height")),
                sizes,
                stored.path("file").isTextual() ? stored.get("file").textValue() : "",
                FixtureRenderMedia.UPLOADS,
                Optional.ofNullable(stored.path("original_image").textValue()),
                "");
    }

    private static OptionalInt dimension(JsonNode value) {
        return value != null && value.isIntegralNumber() && value.canConvertToInt()
                ? OptionalInt.of(value.intValue())
                : OptionalInt.empty();
    }
}
