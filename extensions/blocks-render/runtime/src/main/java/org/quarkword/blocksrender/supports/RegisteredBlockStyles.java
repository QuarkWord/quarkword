package org.quarkword.blocksrender.supports;

import java.util.List;

/**
 * The block styles registered for a block type, WordPress's {@code WP_Block_Styles_Registry}. WordPress's registry
 * holds what theme code, plugins and style partials register, never a type's {@code block.json} styles; a block style
 * variation instance does not consult it (its stylesheet comes from the merged styles). The layout support asks it
 * whether a block's {@code is-style-*} class names a registered style before taking that style's {@code blockGap} as
 * the block's gap fallback. The default bean registers nothing; a theme module replaces it with the active theme's
 * declared block styles and the styles its style partials register.
 *
 * <p>The render pipeline asks {@link #inlineStyles} once per request for each block type that renders: WordPress adds
 * the inline CSS of a type's registered styles to the type's own style handle ({@code wp-block-list} for
 * {@code core/list}), so the CSS prints exactly when a block of the type renders, whatever its style class, once.
 */
public interface RegisteredBlockStyles {

    /**
     * Whether {@code styleName} is registered for the block type {@code blockName}: by theme code, a plugin or a style
     * partial, never as one of the type's own {@code block.json} styles.
     */
    boolean has(String blockName, String styleName);

    /** The inline CSS of the styles registered for {@code blockName}, in registration order; empty by default. */
    default List<String> inlineStyles(String blockName) {
        return List.of();
    }
}
