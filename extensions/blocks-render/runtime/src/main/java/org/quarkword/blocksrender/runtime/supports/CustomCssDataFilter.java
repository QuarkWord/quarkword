package org.quarkword.blocksrender.runtime.supports;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.TextNode;
import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import org.quarkword.blocks.BlockInstance;
import org.quarkword.blocks.BlockType;
import org.quarkword.blocks.BlockTypeRegistry;
import org.quarkword.blocksrender.BlockDataFilter;
import org.quarkword.blocksrender.RenderScope;
import org.quarkword.blocksrender.WpIds;
import org.quarkword.lib.wpblocks.Block;

/**
 * WordPress's {@code wp_render_custom_css_support_styles}: the custom CSS a block keeps in {@code style.css}, for a
 * type that supports {@code customCSS} (the default, so an unregistered block counts too). Text that is empty after
 * PHP's {@code trim}, and text holding anything tag-like ({@code <}, an optional {@code /}, then an ASCII letter, digit
 * or underscore), give nothing.
 *
 * <p>The block's class is {@code wp-custom-css-} and the first 8 hex digits of the MD5 of the parsed block as this
 * filter receives it, JSON-encoded as WordPress encodes it (so the elements, parent layout and variation filters before
 * it change it, and equal blocks share it). It is appended to a text {@code className} after a space, or becomes the
 * {@code className}. The CSS scoped to that class ({@link CustomCssProcessor}), when not empty, becomes inline CSS of
 * the style handle {@code wp-block-custom-css}, once per request for each distinct text. The handle is queued with the
 * request's first text only, as WordPress registers and queues it once: when that text came from a block inside a
 * block whose render ended empty (a hidden one), the render took the handle back and no later text queues it again, so
 * the page prints none of the request's custom CSS. The custom CSS class filter copies the class to the first tag.
 */
@ApplicationScoped
@Priority(SupportOrder.DATA_CUSTOM_CSS)
public class CustomCssDataFilter implements BlockDataFilter {

    static final String PREFIX = "wp-custom-css-";
    /** The style handle the scoped CSS is added to. */
    static final String HANDLE = "wp-block-custom-css";

    private static final List<String> FEATURE = List.of("customCSS");

    private final Function<String, Optional<BlockType>> types;
    private final TypeSupports supports = new TypeSupports();

    @Inject
    public CustomCssDataFilter(BlockTypeRegistry registry) {
        this(registry::find);
    }

    /** A filter over {@code types}, the registered type of a block name. */
    public CustomCssDataFilter(Function<String, Optional<BlockType>> types) {
        this.types = Objects.requireNonNull(types, "types");
    }

    @Override
    public Block filter(Block parsed, Block source, Optional<BlockInstance> parent, RenderScope scope) {
        if (parsed.name() == null) {
            return parsed;
        }
        JsonNode css = parsed.attribute("style", "css");
        if (css == null
                || !css.isTextual()
                || CustomCssProcessor.phpTrim(css.textValue()).isEmpty()) {
            return parsed;
        }
        Optional<JsonNode> typeSupports = supports.of(types.apply(parsed.name()));
        if (typeSupports.isPresent() && !Supports.hasSupport(typeSupports.get(), FEATURE, true)) {
            return parsed;
        }
        String text = css.textValue();
        if (tagLike(text)) {
            return parsed;
        }
        String id = WpIds.fromValues(ParsedBlocks.toJson(parsed), PREFIX);
        JsonNode className = parsed.attribute("className");
        String classes = className != null && className.isTextual() ? className.textValue() + " " + id : id;
        String processed = CustomCssProcessor.process(text, "." + id);
        Added added = scope.slot(Added.class, Added::new);
        if (!processed.isEmpty() && added.texts.add(processed)) {
            scope.assets().addInlineStyle(HANDLE, processed);
            // registered and queued with the request's first text only: a hidden block's render that took the
            // handle back leaves it unqueued for the rest of the request
            if (added.texts.size() == 1) {
                scope.assets().enqueueStyle(HANDLE);
            }
        }
        return parsed.withAttribute("className", TextNode.valueOf(classes));
    }

    /** Whether the text holds {@code <}, an optional {@code /}, then an ASCII word character. */
    static boolean tagLike(String text) {
        int at = text.indexOf('<');
        while (at >= 0) {
            int next = at + 1;
            if (next < text.length() && text.charAt(next) == '/') {
                next++;
            }
            if (next < text.length() && word(text.charAt(next))) {
                return true;
            }
            at = text.indexOf('<', at + 1);
        }
        return false;
    }

    private static boolean word(char c) {
        return (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9') || c == '_';
    }

    /** The scoped CSS texts already added in the request. */
    private static final class Added {
        private final Set<String> texts = new HashSet<>();
    }
}
