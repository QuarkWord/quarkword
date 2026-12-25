package org.quarkword.lib.wpthemejson;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.List;
import java.util.Objects;

/**
 * A registered block type as {@code WP_Block_Type} holds it for theme.json: its name, its {@code selectors} and
 * {@code supports} (missing ones are empty objects) and the names of the styles its {@code block.json} declares.
 * The trees are copied in and out, so a value never changes.
 */
public record BlockTypeData(String name, JsonNode selectors, JsonNode supports, List<String> styleNames) {

    public BlockTypeData {
        Objects.requireNonNull(name, "name");
        selectors = selectors == null ? PhpArrays.NODES.objectNode() : PhpArrays.copy(selectors);
        supports = supports == null ? PhpArrays.NODES.objectNode() : PhpArrays.copy(supports);
        styleNames = styleNames == null ? List.of() : List.copyOf(styleNames);
    }

    /** The block's {@code selectors}, a copy. */
    @Override
    public JsonNode selectors() {
        return PhpArrays.copy(selectors);
    }

    /** The block's {@code supports}, a copy. */
    @Override
    public JsonNode supports() {
        return PhpArrays.copy(supports);
    }

    /** The trees without copying, for the package. */
    JsonNode selectorsTree() {
        return selectors;
    }

    JsonNode supportsTree() {
        return supports;
    }
}
