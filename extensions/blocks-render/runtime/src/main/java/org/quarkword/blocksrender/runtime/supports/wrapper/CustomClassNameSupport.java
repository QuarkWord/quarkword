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
 * WordPress's {@code custom-classname} support (on by default, off with {@code supports.customClassName: false}): the
 * prepared {@code className} attribute becomes the wrapper's class value as it is; the wrapper's final merge is what
 * splits and de-duplicates it.
 */
@ApplicationScoped
@Priority(1000)
public class CustomClassNameSupport implements WrapperSupport {

    @Override
    public String name() {
        return "custom-classname";
    }

    @Override
    public Map<String, String> apply(BlockType type, ObjectNode preparedAttributes) {
        if (!Supports.hasSupport(Optional.of(type), List.of("customClassName"), true)
                || !preparedAttributes.has("className")) {
            return Map.of();
        }
        String value = PhpStrings.scalar(preparedAttributes.get("className"));
        return value == null ? Map.of() : Map.of("class", value);
    }
}
