package org.quarkword.blocksrender.supports;

import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.Map;
import org.quarkword.blocks.BlockType;

/**
 * One registered block support with an {@code apply} callback, as WordPress's {@code WP_Block_Supports} registry
 * holds it: {@link BlockWrapper} asks every bean in {@code @Priority} order, higher first, which is the registry
 * order of WordPress 7.1.3 (align 1100, custom-classname 1000, generated-classname 900, colors 800, typography 700,
 * border 600, spacing 500, dimensions 400, shadow 300, aria-label 200, anchor 100). A third-party bean slots between
 * two of them with a priority in between.
 */
public interface WrapperSupport {

    /** The support's registry name, such as {@code align}. */
    String name();

    /**
     * The attributes this support adds to the wrapper of a block of {@code type} whose prepared attributes (after
     * {@code prepare_attributes_for_render}, so validated and with their defaults) are {@code preparedAttributes}:
     * {@code class}, {@code style}, {@code id} or {@code aria-label} values that the wrapper joins with those of the
     * other supports. An empty map adds nothing.
     *
     * <p>{@code preparedAttributes} is read only: it is the node the block's render prepared, shared with the block's
     * own attributes, its children's context and the other supports and later wrapper calls of the block. A support
     * must not change it (take {@code deepCopy()} for a node to change).
     */
    Map<String, String> apply(BlockType type, ObjectNode preparedAttributes);
}
