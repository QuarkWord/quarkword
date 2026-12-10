package org.quarkword.coreblocks.runtime.blocks;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalInt;
import org.quarkword.blocks.BlockRenderContext;
import org.quarkword.blocks.BlockRenderer;
import org.quarkword.blocksrender.RenderMedia;
import org.quarkword.blocksrender.RenderMedia.AttachmentView;
import org.quarkword.lib.wphtml.HtmlTagProcessor;

/**
 * {@code core/video}, as WordPress's render callback writes it: the attachment's dimensions on the first {@code video}
 * tag. The content comes back as saved unless all of these hold, in this order:
 *
 * <ol>
 *   <li>the content holds the text {@code <video}, in lower case (an upper-case {@code <VIDEO} tag alone does not
 *       count, as in WordPress);
 *   <li>the prepared {@code id} is an integer above 0 ({@code 11.0} and a string id do not count);
 *   <li>it names an attachment of the current site ({@link RenderMedia#attachment}), whatever its type;
 *   <li>the attachment's metadata stores a width and a height that are integers above 0. WordPress also refuses a
 *       width or height stored as text or as a float; QuarkWord's metadata cannot hold one, because video and audio
 *       dimensions come only from the media module's container reading, which writes integers, and image dimensions
 *       from typed integer columns. A later metadata source that writes text or numbers beyond an {@code int} must
 *       revisit {@link AttachmentView#width()};
 *   <li>the content has a {@code video} opening tag (text or a comment holding {@code <video} is not one).
 * </ol>
 *
 * The tag then gets {@code width}, {@code height} and {@code style="aspect-ratio: <w> / <h>;<saved style>"}; a style
 * saved without a value adds nothing after the {@code ;}.
 */
@ApplicationScoped
public class VideoRenderer implements BlockRenderer {

    static final String NAME = "core/video";

    private final RenderMedia media;

    @Inject
    public VideoRenderer(RenderMedia media) {
        this.media = Objects.requireNonNull(media, "media");
    }

    @Override
    public String blockName() {
        return NAME;
    }

    @Override
    public String render(BlockRenderContext context) {
        String content = context.content();
        if (!content.contains("<video")) {
            return content;
        }
        JsonNode id = context.attributes().get("id");
        if (!PhpValues.isInt(id) || id.longValue() <= 0) {
            return content;
        }
        Optional<AttachmentView> attachment = media.attachment(id.longValue());
        if (attachment.isEmpty()) {
            return content;
        }
        OptionalInt width = attachment.get().width();
        OptionalInt height = attachment.get().height();
        if (width.isEmpty() || height.isEmpty() || width.getAsInt() <= 0 || height.getAsInt() <= 0) {
            return content;
        }
        HtmlTagProcessor processor = new HtmlTagProcessor(content);
        if (!processor.nextTag("video")) {
            return content;
        }
        String saved = processor.getAttribute("style");
        processor.setAttribute("width", width.getAsInt());
        processor.setAttribute("height", height.getAsInt());
        processor.setAttribute(
                "style",
                "aspect-ratio: " + width.getAsInt() + " / " + height.getAsInt() + ";" + (saved == null ? "" : saved));
        return processor.getUpdatedHtml();
    }
}
