package org.quarkword.blocksrender.runtime.supports;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import org.quarkword.blocks.BlockType;

/**
 * The read-only {@code supports} object of each registered block type a render filter meets: {@code
 * BlockType.supports()} copies the tree on every call, and the filters ask for it once per block. At most
 * {@value #MAX_REMEMBERED} types are kept (the registry is a bounded set); past that the copy is made each time.
 */
final class TypeSupports {

    private static final int MAX_REMEMBERED = 4096;

    private final Map<BlockType, JsonNode> known = new ConcurrentHashMap<>();

    /** The type's {@code supports}, read only; empty for an unregistered block. */
    Optional<JsonNode> of(Optional<BlockType> type) {
        return type.map(this::of);
    }

    private JsonNode of(BlockType type) {
        JsonNode value = known.get(type);
        if (value != null) {
            return value;
        }
        value = type.supports();
        if (known.size() < MAX_REMEMBERED) {
            known.putIfAbsent(type, value);
        }
        return value;
    }
}
