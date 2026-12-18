package org.quarkword.blocksrender;

import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.Objects;
import org.quarkword.blocks.BlockInstance;

/**
 * One call of a {@link BlockBindingSource}, WordPress's {@code get_value_callback($source_args, $block_instance,
 * $attribute_name)}.
 *
 * @param args the binding's {@code args} when they are a non-empty map or list (a list as a map keyed {@code "0"},
 *     {@code "1"}, ..., as PHP holds it), otherwise empty; a copy per call
 * @param block the block being rendered: its attributes are the saved ones prepared for its type, and its context
 *     already holds the keys of the source's {@link BlockBindingSource#usesContext()} the available context has
 * @param attribute the name of the bound attribute
 */
public record BindingCall(ObjectNode args, BlockInstance block, String attribute) {

    public BindingCall {
        args = args == null ? JsonNodeFactory.instance.objectNode() : args.deepCopy();
        Objects.requireNonNull(block, "block");
        Objects.requireNonNull(attribute, "attribute");
    }

    @Override
    public ObjectNode args() {
        return args.deepCopy();
    }
}
