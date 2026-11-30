package org.quarkword.blocksrender.supports;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.LinkedHashMap;

/**
 * WordPress's {@code WP_Theme_JSON::get_viewport_media_queries}: the media queries of the theme's viewport breakpoints
 * ({@code settings.viewport}, {@code mobile} and {@code tablet}), keyed {@code "@mobile"}, {@code "@tablet"} and, when
 * asked, {@code "@desktop"}, in that order. The responsive layouts, block visibility and block states read them.
 *
 * <p>A breakpoint is valid when it is text that, trimmed of PHP's white space, is ASCII digits with an optional
 * fraction (or a fraction alone) followed by {@code px}, {@code em} or {@code rem}; it is kept trimmed, in its own unit.
 * Settings that are not an object, or have no valid breakpoint, give the defaults {@code mobile 480px} and
 * {@code tablet 782px}. With both valid, {@code tablet} is kept only when it is wider than {@code mobile} (em and rem
 * count 16px). The queries: {@code @media (width <= M)}, {@code @media (M < width <= T)} (or {@code @media (width <= T)}
 * without a mobile breakpoint) and {@code @media (width > T)} ({@code M} without a tablet breakpoint).
 */
public interface ViewportMediaQueries {

    /**
     * The media queries of {@code viewportSetting}.
     *
     * @param viewportSetting the {@code settings.viewport} value; {@code null} or a JSON null gives the defaults
     * @param includeDesktop whether {@code "@desktop"} is added after the others
     * @return a new map, in the order {@code "@mobile"}, {@code "@tablet"}, {@code "@desktop"}
     */
    LinkedHashMap<String, String> of(JsonNode viewportSetting, boolean includeDesktop);

    /**
     * The media queries of the current request's {@code settings.viewport}, as the request's global settings hold it
     * (the default bean reads the settings snapshot of the current render scope).
     */
    LinkedHashMap<String, String> current(boolean includeDesktop);
}
