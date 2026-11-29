package org.quarkword.blocksrender.runtime.supports;

import java.util.Map;
import org.quarkword.core.WordPressPriority;

/**
 * The bean priorities of WordPress's block-support callbacks: every one runs at WordPress priority 10 of its hook, in
 * the order WordPress adds them, so each gets a sub-order of {@link WordPressPriority#of WordPressPriority.of(10,
 * sub)}. The constants are constant expressions so that a bean can write {@code @Priority(SupportOrder.LAYOUT)}.
 * Third-party beans slot between two of them by choosing an unused pair.
 *
 * <p>{@code render_block}: typography, the inline note markers, the block-level presets class, the elements class,
 * layout, position, dimensions (the aspect ratio), duotone, background, the block style variation class, visibility,
 * the custom CSS class, states. {@code render_block_data}: the four core-block callbacks (gallery, latest posts,
 * navigation, query) take sub-orders 0 to 3; then elements, the parent layout, the variation styles and the custom
 * CSS styles. {@code pre_render_block}: the block-level preset styles. {@code render_block_core/group} and
 * {@code render_block_core/image}: the inner and outer container restores, then the duotone image fix-up.
 */
public final class SupportOrder {

    private static final int RENDER_BLOCK = WordPressPriority.BASE - WordPressPriority.SUB_ORDERS * 10;

    // render_block
    public static final int TYPOGRAPHY = RENDER_BLOCK - 0;
    public static final int INLINE_NOTES = RENDER_BLOCK - 1;
    public static final int PRESETS_CLASS = RENDER_BLOCK - 2;
    public static final int ELEMENTS_CLASS = RENDER_BLOCK - 3;
    public static final int LAYOUT = RENDER_BLOCK - 4;
    public static final int POSITION = RENDER_BLOCK - 5;
    public static final int DIMENSIONS = RENDER_BLOCK - 6;
    public static final int DUOTONE = RENDER_BLOCK - 7;
    public static final int BACKGROUND = RENDER_BLOCK - 8;
    public static final int VARIATION_CLASS = RENDER_BLOCK - 9;
    public static final int VISIBILITY = RENDER_BLOCK - 10;
    public static final int CUSTOM_CSS_CLASS = RENDER_BLOCK - 11;
    public static final int STATES = RENDER_BLOCK - 12;

    // render_block_data (sub-orders 0 to 3 belong to the core blocks' own data filters)
    public static final int DATA_ELEMENTS = RENDER_BLOCK - 4;
    public static final int DATA_PARENT_LAYOUT = RENDER_BLOCK - 5;
    public static final int DATA_VARIATION = RENDER_BLOCK - 6;
    public static final int DATA_CUSTOM_CSS = RENDER_BLOCK - 7;

    // pre_render_block
    public static final int PRE_PRESETS = RENDER_BLOCK - 0;

    // render_block_core/group and render_block_core/image
    public static final int GROUP_RESTORE = RENDER_BLOCK - 0;
    public static final int IMAGE_RESTORE_LAYOUT = RENDER_BLOCK - 0;
    public static final int IMAGE_RESTORE_DUOTONE = RENDER_BLOCK - 1;

    /**
     * The wrapper supports in WordPress's registry order with the bean priority each gets, highest first:
     * {@code get_block_wrapper_attributes} asks them in this order.
     */
    public static final Map<String, Integer> WRAPPER_POSITIONS = Map.ofEntries(
            Map.entry("align", 1100),
            Map.entry("custom-classname", 1000),
            Map.entry("generated-classname", 900),
            Map.entry("colors", 800),
            Map.entry("typography", 700),
            Map.entry("border", 600),
            Map.entry("spacing", 500),
            Map.entry("dimensions", 400),
            Map.entry("shadow", 300),
            Map.entry("aria-label", 200),
            Map.entry("anchor", 100));

    private SupportOrder() {}
}
