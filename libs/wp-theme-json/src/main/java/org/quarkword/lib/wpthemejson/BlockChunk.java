package org.quarkword.lib.wpthemejson;

import java.util.Objects;

/**
 * The rules of one block style node, as {@code wp_add_global_styles_for_blocks} adds them to the front end's global
 * styles.
 *
 * @param blockName the block type the node belongs to: the node's own name, or for a block's element the block named
 *     in its path
 * @param css the node's rules, never empty
 */
public record BlockChunk(String blockName, String css) {

    public BlockChunk {
        Objects.requireNonNull(blockName, "blockName");
        Objects.requireNonNull(css, "css");
    }
}
