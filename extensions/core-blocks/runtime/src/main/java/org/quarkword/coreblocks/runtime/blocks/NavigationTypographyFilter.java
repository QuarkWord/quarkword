package org.quarkword.coreblocks.runtime.blocks;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.node.TextNode;
import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import java.util.Map;
import java.util.Optional;
import org.quarkword.blocks.BlockInstance;
import org.quarkword.blocksrender.BlockDataFilter;
import org.quarkword.blocksrender.RenderScope;
import org.quarkword.core.WordPressPriority;
import org.quarkword.lib.wpblocks.Block;

/**
 * WordPress's {@code render_block_data} filter of the navigation, third at priority 10: the navigation once saved its
 * font style, font weight, text decoration and text transform as presets, so in a {@code core/navigation} whose
 * {@code style.typography} is an object each of those four values that is text starting with its own preset prefix
 * ({@code var:preset|font-style|}, {@code var:preset|font-weight|}, {@code var:preset|text-decoration|},
 * {@code var:preset|text-transform|}, compared exactly) loses the prefix, and a text decoration that is then exactly
 * {@code strikethrough} becomes {@code line-through}. Any other value is left as saved: a number or a boolean, a value
 * with another prefix and the other typography keys. Like WordPress's filter, it runs whether the block type is
 * registered or not.
 *
 * <p>A non-empty list or object in one of the four keys (nested values included) stops WordPress's page in this filter
 * (a type error), even for a navigation that writes nothing; an empty list passes. It is left as saved here, and the
 * navigation renders without it, its other supports kept (D81).
 */
@ApplicationScoped
@Priority(WordPressPriority.BASE - WordPressPriority.SUB_ORDERS * 10 - 2)
public class NavigationTypographyFilter implements BlockDataFilter {

    /** The keys the filter reads, with their preset prefixes. */
    private static final Map<String, String> PREFIXES = Map.of(
            "fontStyle", "var:preset|font-style|",
            "fontWeight", "var:preset|font-weight|",
            "textDecoration", "var:preset|text-decoration|",
            "textTransform", "var:preset|text-transform|");

    @Override
    public Block filter(Block parsed, Block source, Optional<BlockInstance> parent, RenderScope scope) {
        if (!NavigationRenderer.NAME.equals(parsed.name())) {
            return parsed;
        }
        JsonNode style = parsed.attribute("style");
        if (style == null || !style.isObject()) {
            return parsed;
        }
        JsonNode typography = style.get("typography");
        if (typography == null || !typography.isObject()) {
            return parsed;
        }
        ObjectNode updated = null;
        for (Map.Entry<String, String> key : PREFIXES.entrySet()) {
            JsonNode value = typography.get(key.getKey());
            if (value == null || !value.isTextual()) {
                continue;
            }
            String text = value.textValue();
            String kept = text.startsWith(key.getValue())
                    ? text.substring(key.getValue().length())
                    : text;
            if (key.getKey().equals("textDecoration") && kept.equals("strikethrough")) {
                kept = "line-through";
            }
            if (!kept.equals(text)) {
                if (updated == null) {
                    updated = ((ObjectNode) typography).deepCopy();
                }
                updated.set(key.getKey(), TextNode.valueOf(kept));
            }
        }
        if (updated == null) {
            return parsed;
        }
        ObjectNode newStyle = ((ObjectNode) style).deepCopy();
        newStyle.set("typography", updated);
        return parsed.withAttribute("style", newStyle);
    }
}
