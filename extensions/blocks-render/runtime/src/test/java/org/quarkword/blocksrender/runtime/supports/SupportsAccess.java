package org.quarkword.blocksrender.runtime.supports;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.List;
import java.util.Optional;
import org.quarkword.blocks.BlockType;
import org.quarkword.lib.wpblocks.Block;

/** The package-private support helpers for the parity harness in the parent package. */
public final class SupportsAccess {

    private SupportsAccess() {}

    public static boolean hasSupport(Optional<BlockType> type, List<String> path, boolean dflt) {
        return Supports.hasSupport(type, path, dflt);
    }

    public static boolean skipSerialization(Optional<BlockType> type, String featureSet, String feature) {
        return Supports.skipSerialization(type, featureSet, feature);
    }

    public static String presetsClass(Block block) {
        return ParsedBlocks.presetsClass(block);
    }

    public static ObjectNode toJson(Block block) {
        return ParsedBlocks.toJson(block);
    }

    /** {@code wp_strip_inline_note_markers(content)}. */
    public static String stripNotes(String content) {
        return InlineNoteMarkersFilter.strip(content);
    }

    /** Task 8: {@code wp_get_block_style_variation_name_from_class(className)}; null for a value that is not text. */
    public static List<String> variationNames(JsonNode className) {
        return VariationNames.from(className);
    }

    /** Task 8: {@code wp_resolve_block_style_variation_ref_values(variation, root)}, returning the changed variation. */
    public static JsonNode resolveRefs(JsonNode variation, JsonNode root) {
        return VariationDataFilter.resolveRefs(variation.deepCopy(), root);
    }

    /** Task 8: {@code WP_Theme_JSON::scope_selector(scope, selector)}. */
    public static String scopeSelector(String scope, String selector) {
        return CustomCssProcessor.scope(scope, selector);
    }

    /** PHP's {@code (string)} cast of a decoded JSON scalar; the JSON text of a container. */
    public static String phpText(JsonNode node) {
        String scalar = PhpText.scalar(node);
        return scalar != null ? scalar : node.toString();
    }
}
