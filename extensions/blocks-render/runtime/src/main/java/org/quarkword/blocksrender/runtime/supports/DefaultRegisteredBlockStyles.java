package org.quarkword.blocksrender.runtime.supports;

import com.fasterxml.jackson.databind.JsonNode;
import io.quarkus.arc.DefaultBean;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.Objects;
import java.util.Optional;
import org.quarkword.blocks.BlockType;
import org.quarkword.blocks.BlockTypeRegistry;
import org.quarkword.blocksrender.supports.RegisteredBlockStyles;

/**
 * The block styles a registered block type declares in its {@code styles} list: WordPress registers those entries
 * in {@code WP_Block_Styles_Registry} when the type is registered. Nothing else is registered here.
 */
@ApplicationScoped
@DefaultBean
public class DefaultRegisteredBlockStyles implements RegisteredBlockStyles {

    private final BlockTypeRegistry registry;

    @Inject
    public DefaultRegisteredBlockStyles(BlockTypeRegistry registry) {
        this.registry = Objects.requireNonNull(registry, "registry");
    }

    @Override
    public boolean has(String blockName, String styleName) {
        Objects.requireNonNull(blockName, "blockName");
        Objects.requireNonNull(styleName, "styleName");
        return declares(registry.find(blockName), styleName);
    }

    /** Whether the type's {@code styles} list has an entry named {@code styleName}. */
    static boolean declares(Optional<BlockType> type, String styleName) {
        if (type.isEmpty()) {
            return false;
        }
        for (JsonNode style : type.get().styles()) {
            JsonNode name = style.path("name");
            if (name.isTextual() && styleName.equals(name.textValue())) {
                return true;
            }
        }
        return false;
    }
}
