package org.quarkword.blocksrender.runtime.supports;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.NullNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import java.util.List;
import java.util.Optional;
import org.quarkword.blocks.BlockInstance;
import org.quarkword.blocksrender.BlockOutputFilter;
import org.quarkword.blocksrender.RenderScope;
import org.quarkword.lib.wpblocks.Block;
import org.quarkword.lib.wphtml.HtmlTagProcessor;
import org.quarkword.lib.wpstyleengine.StyleEngine;

/**
 * WordPress's {@code wp_render_background_support}: the background image and gradient of a block whose type supports
 * {@code background.backgroundImage} or {@code background.gradient} and whose saved {@code style.background} is set,
 * for static and dynamic blocks alike.
 *
 * <p>A part whose support is missing or whose serialization is skipped is left out; with both left out nothing
 * happens. The image part copies {@code backgroundImage}, {@code backgroundSize}, {@code backgroundPosition},
 * {@code backgroundRepeat} and {@code backgroundAttachment}; when the image is not PHP-empty, a missing size becomes
 * {@code cover}, and a {@code contain} size without a truthy position gets {@code 50% 50%}. The gradient part copies
 * {@code gradient}. When the style engine's inline CSS is not empty, it is appended to the first tag's {@code style}
 * text (after a {@code ;} unless that text is empty or already ends with one; a bare attribute is not text), and the
 * tag gets {@code has-background}. The engine puts an image URL in {@code url('...')} without escaping it; the tag
 * processor encodes the attribute value.
 */
@ApplicationScoped
@Priority(SupportOrder.BACKGROUND)
public class BackgroundFilter implements BlockOutputFilter {

    private static final List<String> IMAGE = List.of("background", "backgroundImage");
    private static final List<String> GRADIENT = List.of("background", "gradient");
    private static final List<String> IMAGE_KEYS = List.of(
            "backgroundImage", "backgroundSize", "backgroundPosition", "backgroundRepeat", "backgroundAttachment");

    private final TypeSupports supports = new TypeSupports();

    @Override
    public String filter(String content, Block parsed, BlockInstance block, RenderScope scope) {
        Optional<JsonNode> found = supports.of(block.type());
        if (found.isEmpty()) {
            return content;
        }
        JsonNode typeSupports = found.get();
        boolean hasImage = Supports.hasSupport(typeSupports, IMAGE, false);
        boolean hasGradient = Supports.hasSupport(typeSupports, GRADIENT, false);
        JsonNode background = at(parsed.attributes().get("style"), "background");
        if ((!hasImage && !hasGradient) || !Supports.isSet(background)) {
            return content;
        }
        boolean skipImage = !hasImage || Supports.skipSerialization(typeSupports, "background", "backgroundImage");
        boolean skipGradient = !hasGradient || Supports.skipSerialization(typeSupports, "background", "gradient");
        if (skipImage && skipGradient) {
            return content;
        }

        ObjectNode values = JsonNodeFactory.instance.objectNode();
        if (!skipImage) {
            for (String key : IMAGE_KEYS) {
                JsonNode value = at(background, key);
                values.set(key, value == null ? NullNode.getInstance() : value);
            }
            if (Supports.truthy(values.get("backgroundImage"))) {
                if (!Supports.isSet(values.get("backgroundSize"))) {
                    values.put("backgroundSize", "cover");
                }
                JsonNode size = values.get("backgroundSize");
                if (size.isTextual()
                        && "contain".equals(size.textValue())
                        && Supports.phpEmpty(values.get("backgroundPosition"))) {
                    values.put("backgroundPosition", "50% 50%");
                }
            }
        }
        if (!skipGradient) {
            JsonNode gradient = at(background, "gradient");
            values.set("gradient", gradient == null ? NullNode.getInstance() : gradient);
        }
        ObjectNode styles = JsonNodeFactory.instance.objectNode();
        styles.set("background", values);
        String css = StyleEngine.getStyles(styles).css();
        if (css.isEmpty()) {
            return content;
        }
        HtmlTagProcessor processor = new HtmlTagProcessor(content);
        if (!processor.nextTag()) {
            return content;
        }
        // getAttribute is null for a missing and for a bare attribute: neither is text
        String existing = processor.getAttribute("style");
        String style = css;
        if (existing != null && !existing.isEmpty()) {
            style = (existing.endsWith(";") ? existing : existing + ";") + css;
        }
        processor.setAttribute("style", style);
        processor.addClass("has-background");
        return processor.getUpdatedHtml();
    }

    /** {@code node[key]} of an object, else {@code null} (PHP's {@code ??} on a string or list offset). */
    private static JsonNode at(JsonNode node, String key) {
        return node != null && node.isObject() ? node.get(key) : null;
    }
}
