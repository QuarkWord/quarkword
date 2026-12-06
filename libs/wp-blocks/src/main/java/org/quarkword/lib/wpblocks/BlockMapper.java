package org.quarkword.lib.wpblocks;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.function.UnaryOperator;

/**
 * Rewrites a parsed block tree while keeping the bytes of every block that does not change, so {@code
 * WpBlocks.serialize(BlockMapper.map(WpBlocks.parse(x), b -> b))} equals {@code x} for every {@code x}.
 *
 * <pre>{@code
 * List<Block> remapped = BlockMapper.map(WpBlocks.parse(content), b -> "core/image".equals(b.name())
 *         ? b.withAttribute("id", IntNode.valueOf(newId))
 *         : b);
 * String saved = WpBlocks.serialize(remapped);
 * }</pre>
 */
public final class BlockMapper {

    private BlockMapper() {}

    /**
     * Passes each block through {@code fn}, depth first, children before their parent, freeform blocks included.
     *
     * <ul>
     *   <li>A block {@code fn} returns unchanged (the same instance) keeps its bytes.
     *   <li>A parent whose children changed is rebuilt before {@code fn} sees it: it keeps its own delimiters as
     *       parsed, its attribute text and the text between its children, so only the changed children are
     *       written anew.
     *   <li>A block {@code fn} changes is written as {@link WpBlocks#serialize(Block)} writes it: a block made with
     *       {@link Block#withAttribute} or {@link Block#withAttributes} gets canonical delimiters.
     *   <li>{@linkplain Block#isRecoveredCopy() Recovered copies} are never passed to {@code fn}, nor are their
     *       inner blocks; they are returned as they are, and {@link WpBlocks#serialize(List)} skips them.
     * </ul>
     *
     * <p>Recursion follows the tree's depth, which {@link ParseOptions#maxDepth()} bounds for parsed trees.
     *
     * @param fn returns the block to put in place of its argument, never {@code null}
     * @return the mapped top-level blocks, unmodifiable
     * @throws NullPointerException when {@code fn} returns {@code null}
     */
    public static List<Block> map(List<Block> blocks, UnaryOperator<Block> fn) {
        Objects.requireNonNull(blocks, "blocks");
        Objects.requireNonNull(fn, "fn");
        List<Block> out = new ArrayList<>(blocks.size());
        for (Block block : blocks) {
            out.add(mapOne(Objects.requireNonNull(block, "block"), fn));
        }
        return Collections.unmodifiableList(out);
    }

    private static Block mapOne(Block block, UnaryOperator<Block> fn) {
        if (block.isRecoveredCopy()) {
            return block;
        }
        Block current = block;
        List<Block> children = block.innerBlocks();
        if (!children.isEmpty()) {
            List<Block> mapped = null;
            for (int i = 0; i < children.size(); i++) {
                Block child = children.get(i);
                Block result = mapOne(child, fn);
                if (result != child && mapped == null) {
                    mapped = new ArrayList<>(children.subList(0, i));
                }
                if (mapped != null) {
                    mapped.add(result);
                }
            }
            if (mapped != null) {
                current = block.withInnerBlocksInPlace(mapped);
            }
        }
        return Objects.requireNonNull(fn.apply(current), "fn returned null");
    }
}
