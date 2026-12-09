package org.quarkword.coreblocks.runtime;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import java.util.ArrayList;
import java.util.List;
import org.quarkword.blocks.BlockType;
import org.quarkword.blocks.BlockTypeProvider;
import org.quarkword.coreblocks.CoreAssetData;

/**
 * Registers every core block type of the WordPress core data, each built with {@link BlockType#fromBlockJson} from its
 * {@code block.json}, in the data's order, and nothing without the data. The types are built when the provider is made,
 * so they are ready when the block type registry reads its providers at start-up. They register before the
 * application's own providers; an application that registers a type of the same name stops at start-up.
 */
@Singleton
public class CoreBlockTypes implements BlockTypeProvider {

    /** Before the default order of other providers. */
    static final int ORDER = 100;

    private final List<BlockType> types;

    @Inject
    public CoreBlockTypes(CoreAssetData data) {
        List<BlockType> built = new ArrayList<>();
        if (data.present()) {
            for (String name : data.blockNames()) {
                JsonNode blockJson = data.blockJson(name).orElseThrow();
                BlockType type = BlockType.fromBlockJson(blockJson);
                if (!type.name().equals(name)) {
                    throw new IllegalStateException("QuarkWord: the WordPress core data's block.json of " + name
                            + " names the block type " + type.name());
                }
                built.add(type);
            }
        }
        this.types = List.copyOf(built);
    }

    @Override
    public List<BlockType> blockTypes() {
        return types;
    }

    @Override
    public int order() {
        return ORDER;
    }
}
