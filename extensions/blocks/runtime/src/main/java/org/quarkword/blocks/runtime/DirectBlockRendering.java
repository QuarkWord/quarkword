package org.quarkword.blocks.runtime;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.quarkus.arc.DefaultBean;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import org.quarkword.blocks.BlockRenderContext;
import org.quarkword.blocks.BlockRenderer;
import org.quarkword.blocks.BlockRendering;
import org.quarkword.blocks.BlockType;
import org.quarkword.blocks.BlockTypeRegistry;
import org.quarkword.lib.wpblocks.Block;

/**
 * Rendering without a pipeline: a dynamic block is rendered by its renderer with the parsed attributes plus the
 * declared non-null defaults it lacks (in declaration order), the inner blocks rendered in place as its content; any
 * other block is its saved HTML with the inner blocks rendered in place. No filters, no context, no asset
 * bookkeeping, except WordPress's one answer every application gives: a block of a registered type whose
 * {@code metadata.blockVisibility} is exactly {@code false} renders as {@code ""} (after its renderer ran), whatever
 * its supports say; an unregistered block is never hidden.
 */
@ApplicationScoped
@DefaultBean
public class DirectBlockRendering implements BlockRendering {

    private final BlockTypeRegistry registry;

    @Inject
    public DirectBlockRendering(BlockTypeRegistry registry) {
        this.registry = registry;
    }

    @Override
    public String render(Block parsed, OptionalLong postId) {
        StringBuilder content = new StringBuilder();
        int inner = 0;
        for (String chunk : parsed.innerContent()) {
            if (chunk == null) {
                content.append(render(parsed.innerBlocks().get(inner++), postId));
            } else {
                content.append(chunk);
            }
        }
        String name = parsed.name();
        if (name == null) {
            return content.toString();
        }
        Optional<BlockType> type = registry.find(name);
        if (type.isEmpty()) {
            return content.toString();
        }
        boolean hidden = hidden(parsed.attributes());
        Optional<BlockRenderer> renderer = registry.renderer(type.get().name());
        if (renderer.isEmpty()) {
            return hidden ? "" : content.toString();
        }
        ObjectNode attributes = withDefaults(parsed.attributes(), registry.attributes(type.get()));
        String html = renderer.get()
                .render(new BlockRenderContext(
                        name, attributes, postId, content.toString(), attributes.objectNode(), Optional.empty()));
        return html == null || hidden ? "" : html;
    }

    /** Whether the parsed attributes hide the block: {@code metadata.blockVisibility} is exactly {@code false}. */
    private static boolean hidden(ObjectNode attributes) {
        JsonNode visibility = attributes.path("metadata").path("blockVisibility");
        return visibility.isBoolean() && !visibility.booleanValue();
    }

    private static ObjectNode withDefaults(ObjectNode attributes, ObjectNode declared) {
        for (Map.Entry<String, JsonNode> attribute : declared.properties()) {
            JsonNode fallback = attribute.getValue().get("default");
            if (fallback != null && !fallback.isNull() && !attributes.has(attribute.getKey())) {
                attributes.set(attribute.getKey(), fallback.deepCopy());
            }
        }
        return attributes;
    }
}
