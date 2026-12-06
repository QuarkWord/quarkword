package org.quarkword.importwxr.runtime;

import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.List;
import java.util.function.UnaryOperator;
import org.quarkword.lib.wpblocks.Block;
import org.quarkword.lib.wpblocks.BlockMapper;
import org.quarkword.lib.wpblocks.BlockParseException;
import org.quarkword.lib.wpblocks.WpBlocks;

/**
 * Passes every block lib-wp-blocks parses in a post through a function that may change its attributes or the text
 * between its inner blocks, and writes the post back keeping the bytes of every block the function returns as it is. A
 * changed block is written as lib-wp-blocks writes it.
 *
 * <ul>
 *   <li>A block still open at the end of the post gets no closer: when its own attributes change, only its opener is
 *       written anew.
 *   <li>Blocks inside a block left open inside that one are raw text to the parser, so their attributes are not seen.
 *   <li>A post past the parser's limits (nesting deeper than 1024, more than a million blocks) is returned unchanged.
 * </ul>
 */
final class BlockPass {

    private BlockPass() {}

    /**
     * {@code fn} may change a block's attributes and inner content, never its name or the number of its inner blocks,
     * and returns its argument when nothing changes.
     */
    static String map(String content, UnaryOperator<Block> fn) {
        if (content.indexOf("<!--") < 0) {
            return content;
        }
        List<Block> blocks;
        try {
            blocks = WpBlocks.parse(content);
        } catch (BlockParseException e) {
            return content;
        }
        Block open = openAtEnd(blocks);
        StringBuilder out = new StringBuilder(content.length() + 64);
        for (Block block : blocks) {
            if (block.isRecoveredCopy()) {
                continue;
            }
            if (block.isFreeform()) {
                out.append(block.innerHtml());
            } else if (block == open) {
                appendOpen(out, block, fn);
            } else {
                out.append(
                        WpBlocks.serialize(BlockMapper.map(List.of(block), fn).get(0)));
            }
        }
        return out.toString();
    }

    /** The last top-level block when the post ends inside it, else null. */
    private static Block openAtEnd(List<Block> blocks) {
        for (int i = blocks.size() - 1; i >= 0; i--) {
            Block block = blocks.get(i);
            if (block.isRecoveredCopy() || block.isFreeform()) {
                continue;
            }
            String whole = WpBlocks.serialize(block);
            String opener = opener(block, whole);
            return opener != null ? block : null;
        }
        return null;
    }

    /**
     * The opener of a block written as {@code whole}, when {@code whole} is that opener followed by the content with no
     * closer (the block is open at the end of the post); null otherwise.
     */
    private static String opener(Block block, String whole) {
        String inner = inner(block, block.innerBlocks());
        if (!whole.endsWith(inner)) {
            return null;
        }
        String opener = whole.substring(0, whole.length() - inner.length());
        boolean lone = opener.endsWith("-->") && !opener.endsWith("/-->") && opener.indexOf("<!--", 1) < 0;
        return lone ? opener : null;
    }

    private static String inner(Block block, List<Block> children) {
        StringBuilder out = new StringBuilder();
        int next = 0;
        for (String chunk : block.innerContent()) {
            if (chunk != null) {
                out.append(chunk);
            } else {
                out.append(WpBlocks.serialize(children.get(next++)));
            }
        }
        return out.toString();
    }

    private static void appendOpen(StringBuilder out, Block block, UnaryOperator<Block> fn) {
        String opener = opener(block, WpBlocks.serialize(block));
        List<Block> children = BlockMapper.map(block.innerBlocks(), fn);
        // fn sees the block with its mapped children, as it does for a closed block
        Block changed = fn.apply(block.withInnerContent(children, block.innerContent()));
        ObjectNode attributes = changed.attributes();
        if (!attributes.equals(block.attributes())) {
            String delimiter = WpBlocks.serialize(Block.of(block.name(), attributes));
            opener = delimiter.substring(0, delimiter.length() - "/-->".length()) + "-->";
        }
        out.append(opener).append(inner(changed, changed.innerBlocks()));
    }
}
