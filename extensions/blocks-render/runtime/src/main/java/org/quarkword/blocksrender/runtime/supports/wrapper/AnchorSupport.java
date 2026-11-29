package org.quarkword.blocksrender.runtime.supports.wrapper;

import com.fasterxml.jackson.databind.JsonNode;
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
 * WordPress's {@code anchor} support: for a type with {@code supports.anchor}, a prepared {@code anchor} attribute
 * that is a non-empty string becomes the wrapper's {@code id}, used as it is and escaped only when printed; empty
 * attributes give nothing.
 */
@ApplicationScoped
@Priority(100)
public class AnchorSupport implements WrapperSupport {

    @Override
    public String name() {
        return "anchor";
    }

    @Override
    public Map<String, String> apply(BlockType type, ObjectNode preparedAttributes) {
        if (preparedAttributes.isEmpty() || !Supports.hasSupport(Optional.of(type), List.of("anchor"), false)) {
            return Map.of();
        }
        JsonNode anchor = preparedAttributes.get("anchor");
        if (anchor == null || !anchor.isTextual() || anchor.textValue().isEmpty()) {
            return Map.of();
        }
        return Map.of("id", anchor.textValue());
    }
}
