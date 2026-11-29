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
 * WordPress's {@code aria-label} support: for a type with {@code supports.ariaLabel} that does not skip its
 * serialization, the prepared {@code ariaLabel} attribute becomes {@code aria-label}; an empty value is dropped by
 * the wrapper's merge, and empty attributes give nothing.
 */
@ApplicationScoped
@Priority(200)
public class AriaLabelSupport implements WrapperSupport {

    @Override
    public String name() {
        return "aria-label";
    }

    @Override
    public Map<String, String> apply(BlockType type, ObjectNode preparedAttributes) {
        Optional<BlockType> registered = Optional.of(type);
        if (preparedAttributes.isEmpty()
                || !Supports.hasSupport(registered, List.of("ariaLabel"), false)
                || Supports.skipSerialization(registered, "ariaLabel", null)
                || !preparedAttributes.has("ariaLabel")) {
            return Map.of();
        }
        String value = PhpStrings.scalar(preparedAttributes.get("ariaLabel"));
        return value == null ? Map.of() : Map.of("aria-label", value);
    }
}
