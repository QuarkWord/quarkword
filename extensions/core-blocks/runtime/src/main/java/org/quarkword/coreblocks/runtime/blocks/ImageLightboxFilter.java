package org.quarkword.coreblocks.runtime.blocks;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.BooleanNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.NullNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.node.TextNode;
import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalInt;
import org.quarkword.blocks.BlockInstance;
import org.quarkword.blocksrender.BlockOutputFilter;
import org.quarkword.blocksrender.ForBlock;
import org.quarkword.blocksrender.GlobalSettings;
import org.quarkword.blocksrender.RenderMedia;
import org.quarkword.blocksrender.RenderMedia.AttachmentView;
import org.quarkword.blocksrender.RenderScope;
import org.quarkword.core.WordPressPriority;
import org.quarkword.lib.wpblocks.Block;
import org.quarkword.lib.wphtml.HtmlSpan;
import org.quarkword.lib.wphtml.HtmlTagProcessor;

/**
 * WordPress's image lightbox, its {@code render_block_core/image} filter at priority 15 (after the classic theme's outer
 * container and duotone at 10). It acts only on an image whose render turned the lightbox on ({@link ImageRenders}), in
 * this order:
 *
 * <ol>
 *   <li>Without a {@code figure}, or without an {@code img} after the first one, the output stays as it is.
 *   <li>The {@code core/image} configuration gets the labels {@code Enlarged image}, {@code Close}, {@code Previous}
 *       and {@code Next}.
 *   <li>The facts of the image, read as saved: the {@code img}'s {@code alt}, {@code class} and {@code style} and the
 *       {@code figure}'s {@code class} and {@code style} (decoded; {@code true} for an attribute without a value,
 *       {@code null} for a missing one). With a saved {@code id} (any value but null), the attachment it names gives the
 *       source ({@code wp_get_attachment_url}), the width and height its metadata stores and the srcset at that size
 *       ({@code large} without one); an id naming nothing of this site gives {@code false} and {@code "none"} (an id
 *       that is not a positive integer or a text of digits names nothing). Without an id the source is the
 *       {@code img}'s {@code src}. The saved {@code scale} is written as saved ({@code false} when missing), and the
 *       block context's {@code galleryId} and {@code navigationButtonType} ({@code null} and {@code icon} without).
 *   <li>The image's entry in the {@code core/image} state's {@code metadata}, under an id from
 *       {@link RenderScope#uniqid}.
 *   <li>The figure gets the class {@code wp-lightbox-container}, {@code data-wp-interactive="core/image"}, the
 *       context {@code {"imageId":"<id>"}} and {@code data-wp-key}; the {@code img} gets the lightbox's directives.
 *   <li>WordPress's trigger button goes right after that {@code img} tag, once. Every other {@code img} keeps its markup.
 *       As in WordPress, no trigger is written when the markup holds no lower-case {@code <img} text with a {@code >}
 *       after it (an upper-case {@code IMG} tag alone).
 *   <li>The overlay is added to the page's footer, once per request ({@link LightboxOverlay}).
 * </ol>
 *
 * WordPress puts the trigger with a regular expression: it replaces every {@code <img…>} text of the output by the
 * first one's text followed by the trigger, so an {@code alt} holding {@code >}, a {@code $1} or {@code \0} in the first
 * {@code img}, an {@code <img} text in a comment and a second {@code img} corrupt its markup. QuarkWord's markup stays
 * well-formed instead (a difference from WordPress, in the module's README).
 */
@ApplicationScoped
@ForBlock(ImageRenderer.NAME)
@Priority(WordPressPriority.BASE - WordPressPriority.SUB_ORDERS * 15)
public class ImageLightboxFilter implements BlockOutputFilter {

    static final String NAMESPACE = "core/image";

    static final String LIGHTBOX_CLASS = "wp-lightbox-container";

    /** The trigger button WordPress writes after the image, tabs and line breaks as it writes them. */
    static final String TRIGGER = "<button\n"
            + "\t\t\tclass=\"lightbox-trigger\"\n"
            + "\t\t\ttype=\"button\"\n"
            + "\t\t\taria-haspopup=\"dialog\"\n"
            + "\t\t\tdata-wp-bind--aria-label=\"state.thisImage.triggerButtonAriaLabel\"\n"
            + "\t\t\tdata-wp-init=\"callbacks.initTriggerButton\"\n"
            + "\t\t\tdata-wp-on--click=\"actions.showLightbox\"\n"
            + "\t\t\tdata-wp-style--right=\"state.thisImage.buttonRight\"\n"
            + "\t\t\tdata-wp-style--top=\"state.thisImage.buttonTop\"\n"
            + "\t\t>\n"
            + "\t\t\t<svg xmlns=\"http://www.w3.org/2000/svg\" width=\"12\" height=\"12\" fill=\"none\""
            + " viewBox=\"0 0 12 12\">\n"
            + "\t\t\t\t<path fill=\"#fff\" d=\"M2 0a2 2 0 0 0-2 2v2h1.5V2a.5.5 0 0 1 .5-.5h2V0H2Zm2 10.5H2a.5.5 0 0"
            + " 1-.5-.5V8H0v2a2 2 0 0 0 2 2h2v-1.5ZM8 12v-1.5h2a.5.5 0 0 0 .5-.5V8H12v2a2 2 0 0 1-2 2H8Zm2-12a2 2 0"
            + " 0 1 2 2v2h-1.5V2a.5.5 0 0 0-.5-.5H8V0h2Z\" />\n"
            + "\t\t\t</svg>\n"
            + "\t\t</button>";

    /** The directives the {@code img} gets, by attribute name. */
    private static final String[][] IMG_DIRECTIVES = {
        {"data-wp-init", "callbacks.setButtonStyles"},
        {"data-wp-on--load", "callbacks.setButtonStyles"},
        {"data-wp-on-window--resize", "callbacks.setButtonStyles"},
        {"data-wp-on--pointerenter", "actions.preloadImageWithDelay"},
        {"data-wp-on--pointerdown", "actions.preloadImage"},
        {"data-wp-on--pointerleave", "actions.cancelPreload"},
        {"data-wp-on--click", "actions.showLightbox"},
        {"data-wp-class--hide", "state.isContentHidden"},
        {"data-wp-class--show", "state.isContentVisible"}
    };

    private static final JsonNodeFactory NODES = JsonNodeFactory.instance;

    private final RenderMedia media;

    private final GlobalSettings settings;

    @Inject
    public ImageLightboxFilter(RenderMedia media, GlobalSettings settings) {
        this.media = Objects.requireNonNull(media, "media");
        this.settings = Objects.requireNonNull(settings, "settings");
    }

    @Override
    public String filter(String content, Block parsed, BlockInstance block, RenderScope scope) {
        if (!ImageRenders.of(scope).lightboxOn(block)) {
            return content;
        }
        HtmlTagProcessor processor = new HtmlTagProcessor(content);
        if (!processor.nextTag("figure")) {
            return content;
        }
        processor.setBookmark("figure");
        if (!processor.nextTag("img")) {
            return content;
        }
        processor.setBookmark("img");
        JsonNode alt = attribute(processor, "alt");
        JsonNode src = attribute(processor, "src");
        JsonNode imgClass = attribute(processor, "class");
        JsonNode imgStyle = attribute(processor, "style");

        scope.interactivity().config(NAMESPACE, labels());

        JsonNode uploadedSrc = src;
        JsonNode srcset = BooleanNode.FALSE;
        JsonNode targetWidth = TextNode.valueOf("none");
        JsonNode targetHeight = TextNode.valueOf("none");
        JsonNode id = parsed.attribute("id");
        if (id != null && !id.isNull()) {
            long attachmentId = attachmentId(id);
            Optional<AttachmentView> attachment = attachmentId > 0 ? media.attachment(attachmentId) : Optional.empty();
            uploadedSrc = attachment
                    .flatMap(AttachmentView::fileUrl)
                    .<JsonNode>map(TextNode::valueOf)
                    .orElse(BooleanNode.FALSE);
            OptionalInt width = attachment.map(AttachmentView::width).orElse(OptionalInt.empty());
            OptionalInt height = attachment.map(AttachmentView::height).orElse(OptionalInt.empty());
            if (width.isPresent()) {
                targetWidth = NODES.numberNode(width.getAsInt());
            }
            if (height.isPresent()) {
                targetHeight = NODES.numberNode(height.getAsInt());
            }
            srcset = attachment
                    .flatMap(view -> srcset(view, width, height))
                    .<JsonNode>map(TextNode::valueOf)
                    .orElse(BooleanNode.FALSE);
        }

        processor.seek("figure");
        JsonNode figureClass = attribute(processor, "class");
        JsonNode figureStyle = attribute(processor, "style");
        String imageId = scope.uniqid("");

        ObjectNode entry = NODES.objectNode();
        entry.set("uploadedSrc", uploadedSrc);
        entry.set("lightboxSrcset", srcset);
        entry.set("figureClassNames", figureClass);
        entry.set("figureStyles", figureStyle);
        entry.set("imgClassNames", imgClass);
        entry.set("imgStyles", imgStyle);
        entry.set("targetWidth", targetWidth);
        entry.set("targetHeight", targetHeight);
        JsonNode scale = parsed.attribute("scale");
        entry.set("scaleAttr", scale == null || scale.isNull() ? BooleanNode.FALSE : scale.deepCopy());
        entry.set("alt", alt);
        ObjectNode context = block.context();
        entry.set("galleryId", context.has("galleryId") ? context.get("galleryId") : NullNode.getInstance());
        entry.set(
                "customAriaLabel",
                PhpValues.truthy(alt)
                        ? TextNode.valueOf("Enlarged image: " + PhpValues.scalarString(alt))
                        : NullNode.getInstance());
        JsonNode buttonType = context.get("navigationButtonType");
        entry.set(
                "navigationButtonType",
                buttonType == null || buttonType.isNull() ? TextNode.valueOf("icon") : buttonType);
        entry.put("triggerButtonAriaLabel", "Enlarge");
        ObjectNode state = NODES.objectNode();
        state.putObject("metadata").set(imageId, entry);
        scope.interactivity().state(NAMESPACE, state);

        processor.addClass(LIGHTBOX_CLASS);
        processor.setAttribute("data-wp-interactive", NAMESPACE);
        processor.setAttribute("data-wp-context", "{\"imageId\":\"" + imageId + "\"}");
        processor.setAttribute("data-wp-key", imageId);
        processor.seek("img");
        for (String[] directive : IMG_DIRECTIVES) {
            processor.setAttribute(directive[0], directive[1]);
        }
        String html = processor.getUpdatedHtml();
        if (hasLowerCaseImgText(html)) {
            HtmlSpan img = processor.bookmarkSpan("img").orElseThrow();
            html = html.substring(0, img.end()) + TRIGGER + html.substring(img.end());
        }
        LightboxOverlay.addOnce(scope, settings);
        return html;
    }

    /** The configuration's labels. */
    private static ObjectNode labels() {
        ObjectNode config = NODES.objectNode();
        config.put("defaultAriaLabel", "Enlarged image");
        config.put("closeButtonText", "Close");
        config.put("prevButtonText", "Previous");
        config.put("nextButtonText", "Next");
        return config;
    }

    /**
     * The current tag's attribute as WordPress's tag processor reads it: the decoded value, {@code true} for an
     * attribute without a value, {@code null} for a missing one.
     */
    private static JsonNode attribute(HtmlTagProcessor processor, String name) {
        String value = processor.getAttribute(name);
        if (value != null) {
            return TextNode.valueOf(value);
        }
        return processor.hasAttribute(name) ? BooleanNode.TRUE : NullNode.getInstance();
    }

    /**
     * The attachment a saved id names: a positive integer, or a text of ASCII digits, read as a number; 0 (nothing)
     * for anything else, a number too large for an id included. WordPress reads any value with PHP's {@code (int)},
     * so a fraction, a text with more after its digits and {@code true} name an attachment there, and 0 its page's
     * own (a difference from WordPress, in the module's README).
     */
    static long attachmentId(JsonNode id) {
        if (PhpValues.isInt(id)) {
            return id.longValue();
        }
        if (!id.isTextual() || id.textValue().isEmpty() || id.textValue().length() > 18) {
            return 0;
        }
        String text = id.textValue();
        for (int i = 0; i < text.length(); i++) {
            if (text.charAt(i) < '0' || text.charAt(i) > '9') {
                return 0;
            }
        }
        return Long.parseLong(text);
    }

    /**
     * WordPress's {@code wp_get_attachment_image_srcset(id, size)}: the file shown at the stored width and height
     * (both above 0; a stored 0 is no dimension, as PHP's truthiness reads it) or at {@code large}, and the srcset of
     * that file at its size.
     */
    private Optional<String> srcset(AttachmentView view, OptionalInt width, OptionalInt height) {
        RenderMedia.ImageSize size = width.orElse(0) > 0 && height.orElse(0) > 0
                ? new RenderMedia.Box(width.getAsInt(), height.getAsInt())
                : new RenderMedia.Named("large");
        return media.imageSrc(view.id(), size)
                .flatMap(shown -> view.srcset(shown.url(), shown.width(), shown.height()));
    }

    /**
     * Whether {@code html} holds the text {@code <img} (lower case), at least one character other than {@code >} and
     * then a {@code >}: what WordPress's regular expression needs to find to write the trigger.
     */
    static boolean hasLowerCaseImgText(String html) {
        int at = html.indexOf("<img");
        while (at >= 0) {
            int after = at + 4;
            if (after >= html.length()) {
                return false;
            }
            if (html.charAt(after) != '>') {
                // the first '>' after it ends the match; without one, no later "<img" has one either
                return html.indexOf('>', after) >= 0;
            }
            at = html.indexOf("<img", after);
        }
        return false;
    }
}
