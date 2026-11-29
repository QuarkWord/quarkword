package org.quarkword.blocksrender.runtime.supports.wrapper;

import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.quarkword.blocks.BlockType;
import org.quarkword.blocksrender.runtime.supports.Supports;
import org.quarkword.blocksrender.supports.WrapperSupport;

/**
 * WordPress's {@code align} support: for a type with {@code supports.align} (exactly {@code true} or a list), a block
 * whose prepared attributes hold the key {@code align} gets the class {@code align} followed by the value, so
 * {@code ""} gives the bare class {@code align}. The value is validated earlier against the registered enum (the
 * registry's attribute schema), unless the type declares its own {@code align} attribute.
 */
@ApplicationScoped
@Priority(1100)
public class AlignSupport implements WrapperSupport {

    @Override
    public String name() {
        return "align";
    }

    @Override
    public Map<String, String> apply(BlockType type, ObjectNode preparedAttributes) {
        if (!Supports.hasSupport(Optional.of(type), List.of("align"), false) || !preparedAttributes.has("align")) {
            return Map.of();
        }
        return Map.of("class", "align" + PhpStrings.concat(preparedAttributes.get("align")));
    }
}
