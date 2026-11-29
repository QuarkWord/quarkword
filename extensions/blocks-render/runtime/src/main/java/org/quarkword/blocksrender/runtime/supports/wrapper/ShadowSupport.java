package org.quarkword.blocksrender.runtime.supports.wrapper;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.NullNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.quarkword.blocks.BlockType;
import org.quarkword.blocksrender.runtime.supports.Supports;
import org.quarkword.blocksrender.supports.WrapperSupport;
import org.quarkword.lib.wpstyleengine.StyleEngine;
import org.quarkword.lib.wpstyleengine.StyleResult;

/**
 * WordPress's {@code shadow} support: for a type with {@code supports.shadow} that does not skip its serialization,
 * the style engine's CSS for {@code style.shadow} ({@code box-shadow}, a preset as its custom property) becomes the
 * wrapper's style value when the engine gives any; a value the sanitiser rejects gives nothing.
 */
@ApplicationScoped
@Priority(300)
public class ShadowSupport implements WrapperSupport {

    @Override
    public String name() {
        return "shadow";
    }

    @Override
    public Map<String, String> apply(BlockType type, ObjectNode preparedAttributes) {
        Optional<BlockType> registered = Optional.of(type);
        if (!Supports.hasSupport(registered, List.of("shadow"), false)
                || Supports.skipSerialization(registered, "shadow", null)) {
            return Map.of();
        }
        JsonNode style = preparedAttributes.get("style");
        JsonNode shadow = style != null && style.isObject() ? style.get("shadow") : null;
        ObjectNode styles = JsonNodeFactory.instance.objectNode();
        styles.set("shadow", shadow == null ? NullNode.getInstance() : shadow);
        StyleResult result = StyleEngine.getStyles(styles);
        return result.css().isEmpty() ? Map.of() : Map.of("style", result.css());
    }
}
