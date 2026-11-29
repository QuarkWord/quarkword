package org.quarkword.blocksrender.runtime.supports.wrapper;

import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import java.util.List;
import java.util.Map;
import org.quarkword.blocks.BlockType;
import org.quarkword.blocksrender.supports.WrapperSupport;

/**
 * WordPress's {@code spacing} support: {@code style.spacing.padding} and {@code margin}, each when
 * {@code supports.spacing} holds it ({@code true} or any array; a side list is not enforced) and its serialization is
 * not skipped, as the style engine's inline CSS. The block gap belongs to layout. Spacing never adds classes and
 * stores nothing.
 */
@ApplicationScoped
@Priority(500)
public class SpacingSupport implements WrapperSupport {

    @Override
    public String name() {
        return "spacing";
    }

    @Override
    public Map<String, String> apply(BlockType type, ObjectNode preparedAttributes) {
        return StyleValues.inlineGroup(type, preparedAttributes, "spacing", List.of("padding", "margin"));
    }
}
