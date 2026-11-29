package org.quarkword.blocksrender.runtime;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.quarkword.lib.wpblocks.Block;

/**
 * WordPress's parser drops a text chunk that is exactly {@code 0} (PHP's {@code empty}) when it comes before an inner
 * block and when it ends a top-level block; the chunk that ends a nested block and free text between blocks are
 * kept. The library keeps every chunk (its README D5), so the pipeline applies the rule to a parsed tree before any
 * filter sees it.
 */
public final class ZeroChunks {

    private ZeroChunks() {}

    public static List<Block> normalise(List<Block> blocks) {
        List<Block> out = null;
        for (int i = 0; i < blocks.size(); i++) {
            Block block = blocks.get(i);
            Block normalised = normalise(block, false);
            if (normalised != block && out == null) {
                out = new ArrayList<>(blocks.subList(0, i));
            }
            if (out != null) {
                out.add(normalised);
            }
        }
        return out == null ? blocks : List.copyOf(out);
    }

    static Block normalise(Block block, boolean nested) {
        if (block.name() == null) {
            return block;
        }
        List<Block> inner = block.innerBlocks();
        List<Block> newInner = null;
        for (int i = 0; i < inner.size(); i++) {
            Block child = inner.get(i);
            Block normalised = normalise(child, true);
            if (normalised != child && newInner == null) {
                newInner = new ArrayList<>(inner.subList(0, i));
            }
            if (newInner != null) {
                newInner.add(normalised);
            }
        }
        List<String> chunks = block.innerContent();
        List<String> kept = null;
        for (int i = 0; i < chunks.size(); i++) {
            String chunk = chunks.get(i);
            boolean zero = chunk != null && chunk.length() == 1 && chunk.charAt(0) == '0';
            boolean drop = zero && (!nested || innerBlockFollows(chunks, i));
            if (drop && kept == null) {
                kept = new ArrayList<>(chunks.subList(0, i));
            } else if (!drop && kept != null) {
                kept.add(chunk);
            }
        }
        if (newInner == null && kept == null) {
            return block;
        }
        return block.withInnerContent(
                newInner == null ? inner : newInner, kept == null ? chunks : Collections.unmodifiableList(kept));
    }

    private static boolean innerBlockFollows(List<String> chunks, int from) {
        for (int i = from + 1; i < chunks.size(); i++) {
            if (chunks.get(i) == null) {
                return true;
            }
        }
        return false;
    }
}
