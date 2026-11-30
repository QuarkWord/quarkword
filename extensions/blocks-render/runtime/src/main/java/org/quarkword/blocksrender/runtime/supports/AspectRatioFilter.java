package org.quarkword.blocksrender.runtime.supports;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.NullNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.quarkword.blocks.BlockInstance;
import org.quarkword.blocksrender.BlockOutputFilter;
import org.quarkword.blocksrender.RenderScope;
import org.quarkword.lib.wpblocks.Block;
import org.quarkword.lib.wphtml.HtmlTagProcessor;
import org.quarkword.lib.wpstyleengine.StyleEngine;
import org.quarkword.lib.wpstyleengine.StyleResult;

/**
 * WordPress's {@code wp_render_dimensions_support}, the render-time part of the dimensions support: the aspect ratio
 * of a block whose type supports {@code dimensions.aspectRatio} without skipping its serialization, for static and
 * dynamic blocks alike.
 *
 * <p>The ratio is {@code style.dimensions.aspectRatio} of the saved attributes. It is explicit when it is text or a
 * number that, after PHP's {@code trim} and an ASCII lower-casing, is neither {@code ""} nor {@code auto}; an explicit
 * ratio also sets {@code min-height} and {@code height} to {@code unset}. Otherwise a set
 * {@code style.dimensions.minHeight}, or a set top-level {@code minHeight} attribute (the cover block's own), makes the
 * ratio {@code unset}. The style engine's inline CSS is appended to the first tag's {@code style} (after a {@code ;}
 * unless the existing value is PHP-empty or already ends with one; a bare {@code style} attribute counts as the text
 * {@code 1}, as PHP reads {@code true}), and its {@code has-aspect-ratio} class is added only for an explicit ratio.
 */
@ApplicationScoped
@Priority(SupportOrder.DIMENSIONS)
public class AspectRatioFilter implements BlockOutputFilter {

    private static final List<String> ASPECT_RATIO = List.of("dimensions", "aspectRatio");

    private final TypeSupports supports = new TypeSupports();

    @Override
    public String filter(String content, Block parsed, BlockInstance block, RenderScope scope) {
        Optional<JsonNode> typeSupports = supports.of(block.type());
        if (typeSupports.isEmpty()
                || !Supports.hasSupport(typeSupports.get(), ASPECT_RATIO, false)
                || Supports.skipSerialization(typeSupports.get(), "dimensions", "aspectRatio")) {
            return content;
        }
        ObjectNode attributes = parsed.attributes();
        JsonNode dimensions = at(attributes.get("style"), "dimensions");
        JsonNode ratio = at(dimensions, "aspectRatio");
        boolean explicit = isExplicit(ratio);

        ObjectNode values = JsonNodeFactory.instance.objectNode();
        values.set("aspectRatio", ratio == null ? NullNode.getInstance() : ratio);
        if (explicit) {
            values.put("minHeight", "unset");
            values.put("height", "unset");
        } else if (Supports.isSet(at(dimensions, "minHeight")) || Supports.isSet(attributes.get("minHeight"))) {
            values.put("aspectRatio", "unset");
        }
        ObjectNode styles = JsonNodeFactory.instance.objectNode();
        styles.set("dimensions", values);
        StyleResult result = StyleEngine.getStyles(styles);
        if (result.css().isEmpty()) {
            return content;
        }
        HtmlTagProcessor processor = new HtmlTagProcessor(content);
        if (!processor.nextTag()) {
            return content;
        }
        String existing = processor.getAttribute("style");
        if (existing == null && processor.hasAttribute("style")) {
            // a bare attribute is PHP's true, which reads as the text "1"
            existing = "1";
        }
        String style = "";
        if (existing != null && !existing.isEmpty() && !"0".equals(existing)) {
            style = existing.endsWith(";") ? existing : existing + ";";
        }
        processor.setAttribute("style", style + result.css());
        for (String className : classNames(result.classnames())) {
            if (explicit || !className.contains("aspect-ratio")) {
                processor.addClass(className);
            }
        }
        return processor.getUpdatedHtml();
    }

    /** A text or number ratio whose trimmed, lower-cased text is neither empty nor {@code auto}. */
    private static boolean isExplicit(JsonNode ratio) {
        if (ratio == null || !(ratio.isTextual() || ratio.isNumber())) {
            return false;
        }
        String text = trim(PhpText.scalar(ratio));
        return !text.isEmpty() && !"auto".equals(asciiLower(text));
    }

    /** PHP's {@code trim}: space, tab, line feed, carriage return, NUL and vertical tab at both ends. */
    private static String trim(String text) {
        int start = 0;
        int end = text.length();
        while (start < end && trimmed(text.charAt(start))) {
            start++;
        }
        while (end > start && trimmed(text.charAt(end - 1))) {
            end--;
        }
        return text.substring(start, end);
    }

    private static boolean trimmed(char c) {
        return c == ' ' || c == '\t' || c == '\n' || c == '\r' || c == '\0' || c == '\u000B';
    }

    private static String asciiLower(String text) {
        StringBuilder out = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            out.append(c >= 'A' && c <= 'Z' ? (char) (c + ('a' - 'A')) : c);
        }
        return out.toString();
    }

    /** The engine's class names, split on single spaces; empty for none. */
    private static List<String> classNames(String classnames) {
        if (classnames.isEmpty()) {
            return List.of();
        }
        List<String> out = new ArrayList<>();
        int start = 0;
        while (true) {
            int space = classnames.indexOf(' ', start);
            String token = classnames.substring(start, space < 0 ? classnames.length() : space);
            if (!token.isEmpty()) {
                out.add(token);
            }
            if (space < 0) {
                return out;
            }
            start = space + 1;
        }
    }

    /** {@code node[key]} of an object, else {@code null} (PHP's {@code ??} on a string or list offset). */
    private static JsonNode at(JsonNode node, String key) {
        return node != null && node.isObject() ? node.get(key) : null;
    }
}
