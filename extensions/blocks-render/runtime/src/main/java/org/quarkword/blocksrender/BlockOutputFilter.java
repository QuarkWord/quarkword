package org.quarkword.blocksrender;

import org.quarkword.blocks.BlockInstance;
import org.quarkword.lib.wpblocks.Block;

/**
 * WordPress's {@code render_block} and {@code render_block_{name}}: a CDI bean implementing it filters each block's
 * HTML after its renderer (or its saved content) and after its inner blocks. A bean without {@link ForBlock} is
 * {@code render_block} and runs for every block, free text included; a bean with {@code @ForBlock} is
 * {@code render_block_{name}} for the names it lists and runs after every plain bean. Within each group the beans run
 * in {@code @Priority} order (higher first; use {@code WordPressPriority.of}), each receiving the previous one's
 * result.
 */
public interface BlockOutputFilter {

    /**
     * @param content the block's HTML as the filters before this one left it
     * @param parsed the parsed block: its attributes as saved, without the type's defaults
     * @param block the block instance, whose {@link BlockInstance#attributes()} are the prepared ones
     * @return the HTML; never null
     */
    String filter(String content, Block parsed, BlockInstance block, RenderScope scope);
}
