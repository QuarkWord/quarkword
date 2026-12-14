package org.quarkword.blocksrender.runtime;

import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.Objects;
import java.util.function.Supplier;
import org.quarkword.blocks.BlockType;
import org.quarkword.blocksrender.RenderScope;
import org.quarkword.lib.wpblocks.Block;

/**
 * The attributes of the block a render callback is running for, prepared for its type, kept in the render scope for
 * the wrapper supports ({@code get_block_wrapper_attributes}): WordPress prepares them again on each call, which gives
 * what the render already prepared for the same parsed block and type, so the wrapper reads the node the render
 * prepared (or the one it prepared itself last) instead of copying and checking a large attribute once more. Only the
 * last block is kept. The node is read only: the wrapper supports never change it. Internal to the module.
 */
public final class PreparedAttributes {

    private Block block;
    private BlockType type;
    private ObjectNode prepared;

    private PreparedAttributes() {}

    private static PreparedAttributes of(RenderScope scope) {
        return Objects.requireNonNull(scope, "scope").slot(PreparedAttributes.class, PreparedAttributes::new);
    }

    /** Keeps {@code prepared} as the attributes of the parsed {@code block} prepared for {@code type}. */
    static void keep(RenderScope scope, Block block, BlockType type, ObjectNode prepared) {
        PreparedAttributes held = of(scope);
        held.block = Objects.requireNonNull(block, "block");
        held.type = Objects.requireNonNull(type, "type");
        held.prepared = Objects.requireNonNull(prepared, "prepared");
    }

    /**
     * The attributes of the parsed {@code block} prepared for {@code type}: the ones kept for that very block and type,
     * else what {@code prepare} gives, kept.
     */
    public static ObjectNode of(RenderScope scope, Block block, BlockType type, Supplier<ObjectNode> prepare) {
        PreparedAttributes held = of(scope);
        if (held.block != block || held.type != type) {
            keep(scope, block, type, prepare.get());
        }
        return held.prepared;
    }
}
