package org.quarkword.blocksrender.runtime.supports.wrapper;

import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import java.util.List;
import java.util.Map;
import org.quarkword.blocks.BlockType;
import org.quarkword.blocksrender.supports.WrapperSupport;

/**
 * WordPress's {@code dimensions} support: {@code style.dimensions.minHeight}, {@code minWidth}, {@code height} and
 * {@code width}, each when {@code supports.dimensions} holds it and its serialization is not skipped, as the style
 * engine's inline CSS (in the engine's order). The aspect ratio is the render filter's, not this support's. Nothing
 * is stored.
 */
@ApplicationScoped
@Priority(400)
public class DimensionsSupport implements WrapperSupport {

    @Override
    public String name() {
        return "dimensions";
    }

    @Override
    public Map<String, String> apply(BlockType type, ObjectNode preparedAttributes) {
        return StyleValues.inlineGroup(
                type, preparedAttributes, "dimensions", List.of("minHeight", "minWidth", "height", "width"));
    }
}
