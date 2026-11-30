package org.quarkword.blocksrender.runtime.supports;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.NullNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.Map;
import org.quarkword.lib.wpstyleengine.StyleStores;

/**
 * The responsive passes of the layout support: a block's {@code style["@mobile"]} and {@code style["@tablet"]}
 * layouts and gaps, as container rules inside the theme's viewport media queries. A breakpoint's container keys (the
 * layout keys that are not child keys) and its {@code spacing.blockGap} take part in the container's hash; each one
 * that sets either calls {@link LayoutStyle#of} with the breakpoint's keys as overrides and its media query as the
 * rules group, so only what the breakpoint changes is written. Breakpoints the theme does not define, and other keys
 * such as {@code @desktop}, are ignored. Internal to blocks-render, no compatibility promise.
 */
final class ResponsiveLayout {

    private ResponsiveLayout() {}

    /** Whether a breakpoint of {@code style} carries a child layout (child keys in its {@code layout}). */
    static boolean hasViewportChild(JsonNode style, Map<String, String> queries) {
        for (String breakpoint : queries.keySet()) {
            if (!ChildLayout.childValues(LayoutStyle.at(LayoutStyle.at(style, breakpoint), "layout"))
                    .isEmpty()) {
                return true;
            }
        }
        return false;
    }

    /**
     * Appends the breakpoints' container parts ({@code {breakpoint, layout}}) and gaps ({@code {breakpoint,
     * blockGap}}, sanitised) to the container hash input, in the queries' order.
     */
    static void appendHashInput(ArrayNode input, JsonNode style, Map<String, String> queries) {
        for (String breakpoint : queries.keySet()) {
            JsonNode values = breakpoint(style, breakpoint);
            if (values == null) {
                continue;
            }
            JsonNode part = ChildLayout.containerValues(LayoutStyle.at(values, "layout"));
            if (!part.isEmpty()) {
                ObjectNode entry = input.addObject();
                entry.put("breakpoint", breakpoint);
                entry.set("layout", part);
            }
            JsonNode gap = LayoutStyle.at(LayoutStyle.at(values, "spacing"), "blockGap");
            if (gap != null) {
                JsonNode sanitized = GapValues.sanitize(gap);
                ObjectNode entry = input.addObject();
                entry.put("breakpoint", breakpoint);
                entry.set("blockGap", sanitized == null ? NullNode.getInstance() : sanitized);
            }
        }
    }

    /**
     * Stores the breakpoints' container rules for {@code selector} and answers whether any CSS came out.
     *
     * @param gap the block's sanitised gap, used where a breakpoint sets no gap of its own
     * @param blockSpacing the block's {@code style.spacing}; a breakpoint's {@code spacing} object is merged over it
     */
    static boolean apply(
            String selector,
            JsonNode used,
            JsonNode style,
            boolean hasGapSupport,
            JsonNode gap,
            boolean skipGap,
            JsonNode fallback,
            JsonNode blockSpacing,
            Map<String, String> queries,
            StyleStores stores) {
        boolean any = false;
        for (Map.Entry<String, String> query : queries.entrySet()) {
            JsonNode values = breakpoint(style, query.getKey());
            if (values == null) {
                continue;
            }
            JsonNode part = ChildLayout.containerValues(LayoutStyle.at(values, "layout"));
            JsonNode spacing = LayoutStyle.at(values, "spacing");
            JsonNode ownGap = LayoutStyle.at(spacing, "blockGap");
            if (part.isEmpty() && ownGap == null) {
                continue;
            }
            JsonNode breakpointGap = ownGap != null ? GapValues.sanitize(ownGap) : gap;
            JsonNode breakpointSpacing = blockSpacing;
            if (spacing != null && spacing.isObject()) {
                ObjectNode merged = blockSpacing != null && blockSpacing.isObject()
                        ? ((ObjectNode) blockSpacing).deepCopy()
                        : ((ObjectNode) spacing).objectNode();
                merged.setAll((ObjectNode) spacing);
                breakpointSpacing = merged;
            }
            String css = LayoutStyle.of(
                    selector,
                    used,
                    hasGapSupport,
                    breakpointGap,
                    skipGap,
                    fallback,
                    breakpointSpacing,
                    new LayoutStyle.LayoutOptions(part, query.getValue(), ownGap != null),
                    stores);
            any |= !css.isEmpty();
        }
        return any;
    }

    /** {@code style[breakpoint]} when it is an array (a map or a list), else null. */
    private static JsonNode breakpoint(JsonNode style, String breakpoint) {
        JsonNode values = LayoutStyle.at(style, breakpoint);
        return values != null && values.isContainerNode() ? values : null;
    }
}
