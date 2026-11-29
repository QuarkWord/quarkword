package org.quarkword.blocksrender.runtime.supports;

import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.List;
import java.util.Optional;
import org.quarkword.blocks.BlockType;
import org.quarkword.lib.wpblocks.Block;

/** The package-private support helpers for the parity harness in the parent package. */
public final class SupportsAccess {

    private SupportsAccess() {}

    public static boolean hasSupport(Optional<BlockType> type, List<String> path, boolean dflt) {
        return Supports.hasSupport(type, path, dflt);
    }

    public static boolean skipSerialization(Optional<BlockType> type, String featureSet, String feature) {
        return Supports.skipSerialization(type, featureSet, feature);
    }

    public static String presetsClass(Block block) {
        return ParsedBlocks.presetsClass(block);
    }

    public static ObjectNode toJson(Block block) {
        return ParsedBlocks.toJson(block);
    }
}
