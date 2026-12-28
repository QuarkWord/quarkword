package org.quarkword.lib.wpthemejson;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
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
    private final UserDataLimits limits;
    private final Map<String, BlockMetadata> metadata;
    private final List<BlockMetadata> metadataList;
    private final List<BlockTypeData> blockTypes;
    private final Map<String, BlockTypeData> blockTypesByName;
    /**
     * The schemas of documents without block style variations, per set of viewport style keys, built when first
     * needed; at most three sets exist. A document with variations gets schemas of its own.
     */
    private final Map<List<String>, Sanitizer.Schemas> schemas = new java.util.concurrent.ConcurrentHashMap<>();

    private ThemeJsonEnvironment(
            List<BlockTypeData> blocks,
            UnaryOperator<String> sanitizeTitle,
            Map<String, List<String>> registeredStyles,
            UserDataLimits limits) {
        this.blocks = blocks;
        this.sanitizeTitle = sanitizeTitle;
        this.registeredStyles = registeredStyles;
        this.limits = limits;
        Map<String, BlockTypeData> byName = new LinkedHashMap<>();
        for (BlockTypeData block : blocks) {
            byName.put(block.name(), block);
        }
        Map<String, BlockMetadata> computed = new LinkedHashMap<>();
        for (BlockTypeData block : byName.values()) {
            computed.put(block.name(), BlockMetadata.of(block, registeredStyles.getOrDefault(block.name(), List.of())));
        }
        this.blockTypes = List.copyOf(byName.values());
        this.blockTypesByName = Collections.unmodifiableMap(byName);
        this.metadata = Collections.unmodifiableMap(computed);
        this.metadataList = List.copyOf(computed.values());
    }

    /**
     * A copy of {@code base} whose registry has {@code styleName} appended to {@code blockName}'s names: the block type
     * maps and every other block's metadata are shared with {@code base}, that block's metadata is derived again, and
     * the schema cache is the copy's own.
     */
    private ThemeJsonEnvironment(ThemeJsonEnvironment base, String blockName, String styleName) {
        this.blocks = base.blocks;
        this.sanitizeTitle = base.sanitizeTitle;
        this.limits = base.limits;
        this.blockTypes = base.blockTypes;
        this.blockTypesByName = base.blockTypesByName;
        Map<String, List<String>> styles = new LinkedHashMap<>(base.registeredStyles);
        List<String> names = new ArrayList<>(styles.getOrDefault(blockName, List.of()));
        if (!names.contains(styleName)) {
            names.add(styleName);
        }
        styles.put(blockName, List.copyOf(names));
        this.registeredStyles = Collections.unmodifiableMap(styles);
        Map<String, BlockMetadata> computed = new LinkedHashMap<>(base.metadata);
        BlockTypeData type = base.blockTypesByName.get(blockName);
        if (type != null) {
            computed.put(blockName, BlockMetadata.of(type, this.registeredStyles.get(blockName)));
        }
        this.metadata = Collections.unmodifiableMap(computed);
        this.metadataList = List.copyOf(computed.values());
    }

    /**
     * An environment of the given block types, in registration order, and WordPress's {@code sanitize_title} (the
     * posts module's, for example), with the default {@link UserDataLimits}. A name given twice keeps its first
     * position and its last data.
     */
    public static ThemeJsonEnvironment of(List<BlockTypeData> blocks, UnaryOperator<String> sanitizeTitle) {
        Objects.requireNonNull(blocks, "blocks");
        Objects.requireNonNull(sanitizeTitle, "sanitizeTitle");
        return new ThemeJsonEnvironment(List.copyOf(blocks), sanitizeTitle, Map.of(), UserDataLimits.defaults());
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
        return new ThemeJsonEnvironment(blocks, sanitizeTitle, Collections.unmodifiableMap(copy), limits);
    }

    /**
     * This environment with {@code styleName} registered for {@code blockName} as well, as WordPress registers a block
     * style variation instance for the call that writes its stylesheet. Only that block's metadata is derived again.
     */
    ThemeJsonEnvironment withStyleAdded(String blockName, String styleName) {
        Objects.requireNonNull(blockName, "blockName");
        Objects.requireNonNull(styleName, "styleName");
        return new ThemeJsonEnvironment(this, blockName, styleName);
    }

    /** The same environment with other caps ({@link UserDataLimits#none()} reads every document as WordPress does). */
    public ThemeJsonEnvironment withLimits(UserDataLimits limits) {
        Objects.requireNonNull(limits, "limits");
        return new ThemeJsonEnvironment(blocks, sanitizeTitle, registeredStyles, limits);
    }

    /** The caps documents of this environment are read with. */
    public UserDataLimits limits() {
        return limits;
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

    /**
     * {@code new WP_Theme_JSON($data, $origin)}: the data migrated to the latest schema; block style variations shared
     * at the top level copied to the blocks registering them; everything the schema does not know removed and
     * {@code var:} values rewritten; {@code appearanceTools} applied; preset lists keyed by the origin; spacing sizes
     * generated from the origin's spacing scale. The data is copied, never changed.
     */
    public ThemeJson create(JsonNode data, Origin origin) {
        Objects.requireNonNull(data, "data");
        Objects.requireNonNull(origin, "origin");
        // migration returns a new object: the steps below change only that copy
        ObjectNode document = (ObjectNode) ThemeJsonSchema.migrate(data, origin);
        Sanitizer.unwrapSharedVariations(document, metadataList);
        ObjectNode sanitized = sanitize(document);
        Sanitizer.optInAppearanceTools(sanitized);
        Sanitizer.keyPresetsByOrigin(sanitized, origin);
        List<String> warnings = new ArrayList<>();
        SpacingSizes.construct(sanitized, origin, sanitizeTitle, limits, warnings);
        return new ThemeJson(this, origin, sanitized, warnings);
    }

    /** {@code new WP_Theme_JSON()}: an empty document of the latest schema, origin theme. */
    public ThemeJson empty() {
        return create(PhpArrays.NODES.objectNode().put("version", ThemeJsonSchema.LATEST), Origin.THEME);
    }

    /**
     * The constructor's schema filter alone ({@code sanitize}): the document filtered against the schema of this
     * environment's blocks, with {@code var:} values rewritten and the viewport breakpoints checked. Returns a new
     * document.
     */
    ObjectNode sanitize(ObjectNode document) {
        return Sanitizer.sanitize(
                document,
                (keys, names) -> names.isEmpty()
                        ? schemas.computeIfAbsent(keys, k -> Sanitizer.schemas(metadataList, k, Map.of()))
                        : Sanitizer.schemas(metadataList, keys, names));
    }

    /** The registered block types in registration order, one per name (its first position, its last data). */
    List<BlockTypeData> blockTypes() {
        return blockTypes;
    }

    /** The registered block type of the name, if it is registered. */
    Optional<BlockTypeData> blockType(String name) {
        return Optional.ofNullable(blockTypesByName.get(name));
    }

    /** WordPress's {@code sanitize_title} as the caller gave it. */
    UnaryOperator<String> sanitizeTitle() {
        return sanitizeTitle;
    }
}
