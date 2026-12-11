package org.quarkword.blocksrender.runtime;

import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import org.quarkword.blocks.BlockRenderer;
import org.quarkword.blocks.BlockType;
import org.quarkword.blocks.BlockTypeRegistry;

/** What the pipeline asks the block type registry: the type of a name, its renderer and its attribute schema. */
final class BlockTypes {

    private final Function<String, Optional<BlockType>> types;
    private final Function<String, Optional<BlockRenderer>> renderers;
    private final Function<BlockType, ObjectNode> schemas;

    BlockTypes(
            Function<String, Optional<BlockType>> types,
            Function<String, Optional<BlockRenderer>> renderers,
            Function<BlockType, ObjectNode> schemas) {
        this.types = Objects.requireNonNull(types, "types");
        this.renderers = Objects.requireNonNull(renderers, "renderers");
        this.schemas = Objects.requireNonNull(schemas, "schemas");
    }

    /**
     * The registry's answers. A type's schema is copied from the registry once and that copy is handed out on every
     * call: the pipeline only reads it ({@link org.quarkword.blocksrender.BlockAttributes#prepare}), and the registry
     * computes its schemas once at start-up.
     */
    static BlockTypes of(BlockTypeRegistry registry) {
        Map<BlockType, ObjectNode> schemas = new ConcurrentHashMap<>();
        return new BlockTypes(
                registry::find, registry::renderer, type -> schemas.computeIfAbsent(type, registry::attributes));
    }

    Optional<BlockType> find(String name) {
        return types.apply(name);
    }

    Optional<BlockRenderer> renderer(String name) {
        return renderers.apply(name);
    }

    /** The type's attribute schema, supports included; read it, never change it. */
    ObjectNode attributes(BlockType type) {
        return schemas.apply(type);
    }
}
