package org.quarkword.blocksrender.supports;

/**
 * The block styles registered for a block type, WordPress's {@code WP_Block_Styles_Registry}: a block style
 * variation ({@code is-style-outline}) only renders when its name is registered for the block. The default bean
 * answers from the registered block types' {@code styles} ({@code block.json}'s {@code styles} array); a theme module
 * that registers styles from theme.json partials replaces it.
 */
public interface RegisteredBlockStyles {

    /** Whether {@code styleName} is a registered block style of the block type {@code blockName}. */
    boolean has(String blockName, String styleName);
}
