package org.quarkword.blocks;

import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalLong;

/**
 * What a {@link BlockRenderer} renders: the block type's name, the block's attributes (with their defaults), the post
 * the block is rendered for (if any), the rendered inner content (the saved HTML with the inner blocks rendered in
 * place, or {@code ""} when the renderer {@linkplain BlockRenderer#skipInnerBlocks() skips} them or the block has
 * none), the block context the block receives from its ancestors and the block instance itself. The attributes and
 * the context are copied in and out, so a renderer cannot change the caller's nodes. The instance is present when a
 * render pipeline renders the block, and empty for a direct call with the short constructor.
 */
public record BlockRenderContext(
        String name,
        ObjectNode attributes,
        OptionalLong postId,
        String content,
        ObjectNode blockContext,
        Optional<BlockInstance> block) {

    public BlockRenderContext {
        Objects.requireNonNull(name, "name");
        attributes = Objects.requireNonNull(attributes, "attributes").deepCopy();
        Objects.requireNonNull(postId, "postId");
        Objects.requireNonNull(content, "content");
        blockContext = Objects.requireNonNull(blockContext, "blockContext").deepCopy();
        Objects.requireNonNull(block, "block");
    }

    /** A context without inner content, block context or instance: a direct rendering of one block. */
    public BlockRenderContext(String name, ObjectNode attributes, OptionalLong postId) {
        this(name, attributes, postId, "", JsonNodeFactory.instance.objectNode(), Optional.empty());
    }

    @Override
    public ObjectNode attributes() {
        return attributes.deepCopy();
    }

    @Override
    public ObjectNode blockContext() {
        return blockContext.deepCopy();
    }
}
