package org.quarkword.lib.wpthemejson;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.UnaryOperator;

/**
 * What {@code WP_Theme_JSON} reads from WordPress's globals: the registered block types in registration order, the
 * block style registry's style names per block type, and {@code sanitize_title}. Every document is built through an
 * environment, which also holds the block metadata derived from the block types. Immutable and thread-safe.
 */
public final class ThemeJsonEnvironment {

    private final List<BlockTypeData> blocks;
    private final UnaryOperator<String> sanitizeTitle;
    private final Map<String, List<String>> registeredStyles;
    private final Map<String, BlockMetadata> metadata;

    private ThemeJsonEnvironment(
            List<BlockTypeData> blocks,
            UnaryOperator<String> sanitizeTitle,
            Map<String, List<String>> registeredStyles) {
        this.blocks = blocks;
        this.sanitizeTitle = sanitizeTitle;
        this.registeredStyles = registeredStyles;
        Map<String, BlockTypeData> byName = new LinkedHashMap<>();
        for (BlockTypeData block : blocks) {
            byName.put(block.name(), block);
        }
        Map<String, BlockMetadata> computed = new LinkedHashMap<>();
        for (BlockTypeData block : byName.values()) {
            computed.put(block.name(), BlockMetadata.of(block, registeredStyles.getOrDefault(block.name(), List.of())));
        }
        this.metadata = Collections.unmodifiableMap(computed);
    }

    /**
     * An environment of the given block types, in registration order, and WordPress's {@code sanitize_title} (the
     * posts module's, for example). A name given twice keeps its first position and its last data.
     */
    public static ThemeJsonEnvironment of(List<BlockTypeData> blocks, UnaryOperator<String> sanitizeTitle) {
        Objects.requireNonNull(blocks, "blocks");
        Objects.requireNonNull(sanitizeTitle, "sanitizeTitle");
        return new ThemeJsonEnvironment(List.copyOf(blocks), sanitizeTitle, Map.of());
    }

    /**
     * The block style registry's style names per block type (registered by theme code and style partials), which join
     * the {@code block.json} style names for the variation selectors. Returns a new environment with these names in
     * place of the current ones.
     */
    public ThemeJsonEnvironment withRegisteredStyles(Map<String, List<String>> stylesByBlock) {
        Objects.requireNonNull(stylesByBlock, "stylesByBlock");
        Map<String, List<String>> copy = new LinkedHashMap<>();
        stylesByBlock.forEach((block, names) -> copy.put(Objects.requireNonNull(block, "block"), List.copyOf(names)));
        return new ThemeJsonEnvironment(blocks, sanitizeTitle, Collections.unmodifiableMap(copy));
    }

    /** The metadata WordPress derives for a registered block type, if it is registered. */
    public Optional<BlockMetadata> metadata(String blockName) {
        Objects.requireNonNull(blockName, "blockName");
        return Optional.ofNullable(metadata.get(blockName));
    }

    /** The metadata of every registered block type, in registration order. */
    public List<BlockMetadata> metadata() {
        return new ArrayList<>(metadata.values());
    }

    /** {@code new WP_Theme_JSON($data, $origin)}: the data migrated to the latest schema. */
    public ThemeJson create(JsonNode data, Origin origin) {
        Objects.requireNonNull(data, "data");
        Objects.requireNonNull(origin, "origin");
        return new ThemeJson(this, origin, ThemeJsonSchema.migrate(data, origin));
    }

    /** {@code new WP_Theme_JSON()}: an empty document of the latest schema, origin theme. */
    public ThemeJson empty() {
        return create(PhpArrays.NODES.objectNode().put("version", ThemeJsonSchema.LATEST), Origin.THEME);
    }

    /** WordPress's {@code sanitize_title} as the caller gave it. */
    UnaryOperator<String> sanitizeTitle() {
        return sanitizeTitle;
    }
}
