package org.quarkword.blocksrender.runtime.supports;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.Optional;
import org.quarkword.blocks.BlockType;

/**
 * The read-only {@code supports} object of each registered block type a render filter meets: {@code
 * BlockType.supports()} is the type's own read-only tree, read without a copy.
 */
final class TypeSupports {

    /** The type's {@code supports}, read only; empty for an unregistered block. */
    Optional<JsonNode> of(Optional<BlockType> type) {
        return type.map(BlockType::supports);
    }
}
