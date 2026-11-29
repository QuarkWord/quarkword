package org.quarkword.blocksrender.runtime.supports;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import org.quarkword.lib.wpstyleengine.StyleStores;

/**
 * The responsive passes of the layout support: a block's {@code style["@mobile"]} and {@code style["@tablet"]}
 * layouts and gaps, as container rules inside the theme's viewport media queries. Not computed yet: no breakpoint
 * changes the container's hash or adds rules. Internal to blocks-render, no compatibility promise.
 */
final class ResponsiveLayout {

    private ResponsiveLayout() {}

    /** Whether a breakpoint of {@code style} carries a child layout; none yet. */
    static boolean hasViewportChild(JsonNode style, SettingsSnapshot settings) {
        return false;
    }

    /** Appends the breakpoints' container parts and gaps to the container hash input; none yet. */
    static void appendHashInput(ArrayNode input, JsonNode style, SettingsSnapshot settings) {
        // nothing yet
    }

    /**
     * Stores the breakpoints' container rules for {@code selector} and answers whether any CSS came out; none yet.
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
            SettingsSnapshot settings,
            StyleStores stores) {
        return false;
    }
}
