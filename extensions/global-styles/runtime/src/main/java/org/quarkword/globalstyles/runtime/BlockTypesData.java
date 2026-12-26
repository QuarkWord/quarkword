package org.quarkword.globalstyles.runtime;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import org.quarkword.blocks.BlockType;
import org.quarkword.lib.wpthemejson.BlockTypeData;

/** The registered block types as the theme.json library takes them, in registration order. */
public final class BlockTypesData {

    private BlockTypesData() {}

    /**
     * Each type's name, {@code selectors}, {@code supports} (empty objects when the type has none) and the names of
     * its {@code block.json} styles: the entries whose {@code name} is a text, in their order.
     */
    public static List<BlockTypeData> of(List<BlockType> registered) {
        Objects.requireNonNull(registered, "registered");
        List<BlockTypeData> types = new ArrayList<>(registered.size());
        for (BlockType type : registered) {
            types.add(new BlockTypeData(type.name(), type.selectors(), type.supports(), styleNames(type)));
        }
        return List.copyOf(types);
    }

    private static List<String> styleNames(BlockType type) {
        List<String> names = new ArrayList<>();
        for (JsonNode style : type.styles()) {
            JsonNode name = style.get("name");
            if (name != null && name.isTextual()) {
                names.add(name.textValue());
            }
        }
        return names;
    }
}
