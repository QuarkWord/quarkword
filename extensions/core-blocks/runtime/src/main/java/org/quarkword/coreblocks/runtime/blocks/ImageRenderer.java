package org.quarkword.coreblocks.runtime.blocks;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.Objects;
import org.quarkword.blocks.BlockRenderContext;
import org.quarkword.blocks.BlockRenderer;
import org.quarkword.blocksrender.BlockRenders;
import org.quarkword.blocksrender.GlobalSettings;
import org.quarkword.blocksrender.RenderScope;
import org.quarkword.lib.wphtml.HtmlSpan;
import org.quarkword.lib.wphtml.HtmlTagProcessor;
import org.quarkword.lib.wphtml.TokenType;

/**
 * {@code core/image}, as WordPress's render callback writes it, in this order:
 *
 * <ol>
 *   <li>Content without the text {@code <img} (in any case) renders {@code ""}, and so does content whose first
 *       {@code img} tag has no {@code src}, or a {@code src} that is empty or {@code "0"} once decoded (a {@code src}
 *       without a value counts as set).
 *   <li>When {@code metadata.bindings.id} and the prepared {@code id} are both set (a JSON null is not) and the
 *       {@code img}'s class does not hold the text {@code wp-image-<id>}, every {@code wp-image-} followed by ASCII
 *       digits in the class becomes {@code wp-image-<id>}, the id in PHP's string form ({@code 8.5}, {@code 1000} for
 *       {@code 1e3}, a numeric text as saved). The class is written back decoded, as WordPress writes it. A missing
 *       class, or one without a value, is left alone.
 *   <li>A set {@code data-id} attribute (a gallery image's) is written on the {@code img}: the bound id when step 2's
 *       binding is set, else the value in PHP's string form ({@code true} writes the attribute without a value,
 *       {@code false} writes none). A list or an object counts as no {@code data-id} (WordPress stops with a type
 *       error).
 *   <li>When the {@code caption} attribute is empty as PHP reads it and the next {@code figcaption} after the
 *       {@code img} holds nothing but comments up to its closing tag, that {@code figcaption} is cut, from its opening
 *       tag through its closing tag. The cut is made on the real {@code figcaption} of the markup the earlier steps
 *       wrote; WordPress measures it before those steps and cuts elsewhere when one of them changed the markup's
 *       length.
 *   <li>The lightbox decision for this image is recorded ({@link ImageRenders}): a saved {@code lightbox} attribute
 *       that is set wins, otherwise the theme's {@code core/image} lightbox setting; the lightbox applies when that
 *       setting's {@code enabled} is the boolean {@code true} and the prepared {@code linkDestination} is missing or
 *       {@code none}. When it applies, the lightbox's script module {@code @wordpress/block-library/image/view} is
 *       queued, and {@link ImageLightboxFilter} rebuilds the image after the output filters of priority 10.
 * </ol>
 *
 * The block's style is queued by the pipeline. The classic theme's outer container and duotone come from
 * blocks-render's {@code render_block_core/image} filters.
 */
@ApplicationScoped
public class ImageRenderer implements BlockRenderer {

    static final String NAME = "core/image";

    /** The script module of the lightbox, queued for each image that gets it. */
    static final String VIEW_MODULE = "@wordpress/block-library/image/view";

    private static final String WP_IMAGE = "wp-image-";

    private final BlockRenders renders;

    private final GlobalSettings settings;

    @Inject
    public ImageRenderer(BlockRenders renders, GlobalSettings settings) {
        this.renders = Objects.requireNonNull(renders, "renders");
        this.settings = Objects.requireNonNull(settings, "settings");
    }

    @Override
    public String blockName() {
        return NAME;
    }

    @Override
    public String render(BlockRenderContext context) {
        String content = context.content();
        if (!containsImgText(content)) {
            return "";
        }
        HtmlTagProcessor processor = new HtmlTagProcessor(content);
        if (!processor.nextTag("img") || !processor.hasAttribute("src")) {
            return "";
        }
        String src = processor.getAttribute("src");
        if (src != null && (src.isEmpty() || src.equals("0"))) {
            return "";
        }
        ObjectNode attributes = context.attributes();
        JsonNode id = attributes.get("id");
        // the prepared id is a number or a numeric text, so it has a string form when set
        String boundId = isSet(id) && isSet(at(attributes.get("metadata"), "bindings", "id"))
                ? PhpValues.scalarString(id)
                : null;
        if (boundId != null) {
            String imageClass = processor.getAttribute("class");
            if (imageClass != null && !imageClass.contains(WP_IMAGE + boundId)) {
                processor.setAttribute("class", rebindImageClass(imageClass, boundId));
            }
        }
        JsonNode dataId = attributes.get("data-id");
        if (isSet(dataId)) {
            if (boundId != null) {
                processor.setAttribute("data-id", boundId);
            } else if (dataId.isBoolean()) {
                processor.setAttribute("data-id", dataId.booleanValue());
            } else if (!dataId.isContainerNode()) {
                processor.setAttribute("data-id", PhpValues.scalarString(dataId));
            }
        }
        String html = cutEmptyCaption(processor, attributes.get("caption"));
        context.block().ifPresent(image -> {
            boolean on =
                    lightboxOn(image.parsedBlock().attribute("lightbox"), attributes.get("linkDestination"), settings);
            RenderScope scope = renders.scope();
            ImageRenders.of(scope).lightbox(image, on);
            if (on) {
                scope.assets().enqueueScriptModule(VIEW_MODULE);
            }
        });
        return html;
    }

    /** The markup with the empty {@code figcaption} after the current {@code img} cut, if there is one. */
    private static String cutEmptyCaption(HtmlTagProcessor processor, JsonNode caption) {
        if (PhpValues.truthy(caption) || !processor.nextTag("figcaption")) {
            return processor.getUpdatedHtml();
        }
        processor.setBookmark("caption-open");
        boolean empty = false;
        while (processor.nextToken()) {
            if (processor.tokenType() == TokenType.COMMENT) {
                continue;
            }
            empty = processor.tokenType() == TokenType.TAG
                    && processor.isTagCloser()
                    && "FIGCAPTION".equals(processor.getTag());
            break;
        }
        if (!empty) {
            return processor.getUpdatedHtml();
        }
        processor.setBookmark("caption-close");
        String html = processor.getUpdatedHtml();
        HtmlSpan open = processor.bookmarkSpan("caption-open").orElseThrow();
        HtmlSpan close = processor.bookmarkSpan("caption-close").orElseThrow();
        return html.substring(0, open.start()) + html.substring(close.end());
    }

    /**
     * Whether the lightbox applies to an image, as WordPress decides it before the image's output filters run:
     * {@code savedLightbox} is the {@code lightbox} attribute as saved (a set one wins, whatever it holds),
     * {@code linkDestination} the prepared attribute.
     */
    static boolean lightboxOn(JsonNode savedLightbox, JsonNode linkDestination, GlobalSettings settings) {
        if (linkDestination != null
                && linkDestination.isTextual()
                && !linkDestination.textValue().equals("none")) {
            return false;
        }
        JsonNode lightbox = isSet(savedLightbox) ? savedLightbox : globalLightbox(settings);
        JsonNode enabled = lightbox != null && lightbox.isObject() ? lightbox.get("enabled") : null;
        return enabled != null && enabled.isBoolean() && enabled.booleanValue();
    }

    /**
     * WordPress's {@code wp_get_global_settings(['lightbox'], ['block_name' => 'core/image'])}, then the top-level
     * {@code lightbox} setting when that answer holds a {@code lightbox} key that is set (not null, as PHP's
     * {@code isset} reads it). A missing path answers the whole settings
     * tree, as in WordPress, which holds such a key only when the top-level setting exists; core's defaults give
     * {@code core/image} a block-level setting, so a top-level {@code lightbox} alone never turns the lightbox on.
     */
    private static JsonNode globalLightbox(GlobalSettings settings) {
        JsonNode blockLevel = settings.setting("blocks", NAME, "lightbox").orElseGet(settings::settings);
        if (blockLevel != null && blockLevel.isObject() && isSet(blockLevel.get("lightbox"))) {
            return settings.setting("lightbox").orElseGet(settings::settings);
        }
        return blockLevel;
    }

    /** Every {@code wp-image-} followed by one or more ASCII digits replaced by {@code wp-image-<id>}. */
    static String rebindImageClass(String imageClass, String id) {
        StringBuilder out = new StringBuilder(imageClass.length() + id.length());
        int from = 0;
        int at;
        while ((at = imageClass.indexOf(WP_IMAGE, from)) >= 0) {
            int digits = at + WP_IMAGE.length();
            int end = digits;
            while (end < imageClass.length() && imageClass.charAt(end) >= '0' && imageClass.charAt(end) <= '9') {
                end++;
            }
            if (end == digits) {
                out.append(imageClass, from, digits);
            } else {
                out.append(imageClass, from, at).append(WP_IMAGE).append(id);
            }
            from = end;
        }
        return out.append(imageClass, from, imageClass.length()).toString();
    }

    /** Whether {@code content} holds {@code <img} in any ASCII case. */
    static boolean containsImgText(String content) {
        int at = content.indexOf('<');
        while (at >= 0 && at + 4 <= content.length()) {
            if (asciiLower(content.charAt(at + 1)) == 'i'
                    && asciiLower(content.charAt(at + 2)) == 'm'
                    && asciiLower(content.charAt(at + 3)) == 'g') {
                return true;
            }
            at = content.indexOf('<', at + 1);
        }
        return false;
    }

    private static char asciiLower(char c) {
        return c >= 'A' && c <= 'Z' ? (char) (c + ('a' - 'A')) : c;
    }

    /** PHP's {@code isset} of a decoded value: present and not null. */
    private static boolean isSet(JsonNode value) {
        return value != null && !value.isNull();
    }

    /** The value at {@code path} inside objects, as PHP's {@code $value['a']['b']} reads it; null when absent. */
    private static JsonNode at(JsonNode value, String... path) {
        JsonNode node = value;
        for (String step : path) {
            if (node == null || !node.isObject()) {
                return null;
            }
            node = node.get(step);
        }
        return node;
    }
}
