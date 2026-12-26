package org.quarkword.globalstyles.runtime;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import org.quarkword.blocks.BlockType;
import org.quarkword.lib.wpthemejson.BlockTypeData;
import org.quarkword.testing.wpcoreblocks.CoreAssets;

/** WordPress's core data as the class path's data jar holds it: the core block types and the core theme.json. */
final class CoreData {

    private CoreData() {}

    /** The core block types with a block.json, in WordPress's registration order, each read as QuarkWord reads it. */
    static List<BlockType> blockTypes() {
        List<BlockType> types = new ArrayList<>();
        CoreAssets.json("data/block-order.json")
                .forEach(name -> types.add(BlockType.fromBlockJson(CoreAssets.blockJson(name.asText()))));
        return types;
    }

    /** {@link #blockTypes()} as the theme.json library takes them. */
    static List<BlockTypeData> blockTypeData() {
        return BlockTypesData.of(blockTypes());
    }

    /** The text of WordPress's {@code wp-includes/theme.json}. */
    static String themeJson() {
        return new String(CoreAssets.read("wp-includes/theme.json"), StandardCharsets.UTF_8);
    }
}
