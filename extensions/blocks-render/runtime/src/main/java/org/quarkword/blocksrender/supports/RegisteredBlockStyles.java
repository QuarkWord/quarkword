package org.quarkword.blocksrender.supports;

import java.util.List;

/**
 * The block styles registered for a block type, WordPress's {@code WP_Block_Styles_Registry}: a block style
 * variation ({@code is-style-outline}) only renders when its name is registered for the block. The default bean
 * answers from the registered block types' {@code styles} ({@code block.json}'s {@code styles} array); a theme module
 * that registers styles of its own (a theme's declared block styles, theme.json partials) replaces it.
 *
 * <p>The render pipeline asks {@link #inlineStyles} once per request for each block type that renders: WordPress adds
 * the inline CSS of a type's registered styles to the type's own style handle ({@code wp-block-list} for
 * {@code core/list}), so the CSS prints exactly when a block of the type renders, whatever its style class, once.
 */
public interface RegisteredBlockStyles {

    /** Whether {@code styleName} is a registered block style of the block type {@code blockName}. */
    boolean has(String blockName, String styleName);

    /** The inline CSS of the styles registered for {@code blockName}, in registration order; empty by default. */
    default List<String> inlineStyles(String blockName) {
        return List.of();
    }
}
