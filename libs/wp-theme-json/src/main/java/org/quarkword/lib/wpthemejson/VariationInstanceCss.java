package org.quarkword.lib.wpthemejson;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * The stylesheet WordPress renders for one block style variation instance ({@code is-style-<name>--<n>} on a block
 * whose class names a variation the merged styles hold), which the block support adds to
 * {@code block-style-variation-styles}.
 */
public final class VariationInstanceCss {

    /**
     * The instance's rules and the notices WordPress raised while writing them.
     *
     * @param css the rules, {@code ""} when nothing prints
     * @param warnings the notices of reading the instance's document and of writing its rules
     */
    public record Result(String css, List<String> warnings) {

        public Result {
            Objects.requireNonNull(css, "css");
            warnings = List.copyOf(warnings);
        }
    }

    private VariationInstanceCss() {}

    /**
     * {@code wp_render_block_style_variation_support_styles}'s stylesheet: the variation rebuilt as a document of the
     * blocks origin (its own styles on the block's variation node named {@code instance}, its elements and inner blocks
     * at the top level, blockGap support on, {@code viewport} when not a JSON null), {@code instance} registered for
     * {@code blockName} for this call only, written for the styles type with the custom origin as the stylesheet's
     * origins, block style variations included, root layout rules skipped, every rule scoped to
     * {@code ".is-style-" + instance}; {@code ""} when nothing prints.
     *
     * <p>{@code variation}, {@code elements} and {@code blocks} are the merged (sanitised) data, as WordPress's
     * resolver holds them: the output is WordPress's for that data. Data not yet sanitised can print the same rules in
     * another order (an inner block of the instance's own type whose keys sanitise away keeps its place here). A
     * value that is not an object is read as an empty object. Block style variations inside {@code blocks} never
     * print: the constructor of the origin a variation comes from removes them before WordPress reads the merged
     * data, and they are removed here too, so the registry of {@code environment} only matters through the
     * instance's own name.
     *
     * @param environment the site's block types and block style registry
     * @param blockName the block's name, such as {@code core/group}
     * @param instance the instance name, the variation name followed by {@code --} and the request's unique id
     * @param variation the variation's styles from the merged (sanitised) styles, its {@code ref} values resolved,
     *     without its {@code elements} and {@code blocks}
     * @param elements the variation's {@code elements} from the merged styles
     * @param blocks the variation's {@code blocks} from the merged styles
     * @param viewport the site's {@code settings.viewport}, a JSON null when it sets none
     * @param siteSettings the site's merged settings ({@code wp_get_global_settings()}), which fluid font sizes read
     */
    public static Result css(
            ThemeJsonEnvironment environment,
            String blockName,
            String instance,
            JsonNode variation,
            JsonNode elements,
            JsonNode blocks,
            JsonNode viewport,
            JsonNode siteSettings) {
        Objects.requireNonNull(environment, "environment");
        Objects.requireNonNull(blockName, "blockName");
        Objects.requireNonNull(instance, "instance");
        Objects.requireNonNull(variation, "variation");
        Objects.requireNonNull(elements, "elements");
        Objects.requireNonNull(blocks, "blocks");
        Objects.requireNonNull(viewport, "viewport");
        Objects.requireNonNull(siteSettings, "siteSettings");

        ObjectNode document = PhpArrays.NODES.objectNode();
        document.put("version", ThemeJsonSchema.LATEST);
        ObjectNode styles = document.putObject("styles");
        styles.set("elements", objectOrEmpty(elements));
        ObjectNode innerBlocks = objectOrEmpty(blocks);
        // the origin's constructor removes a variation's inner block variations and then a node they emptied (a node
        // given empty stays), so an inner block of the instance's own type that only had variations is not in the
        // merged data and the instance's node comes after the inner blocks; at the top level of the instance's
        // document the inner variations would be variations of their own
        JsonNode own = innerBlocks.get(blockName);
        if (own instanceof ObjectNode object && object.size() == 1 && object.has("variations")) {
            innerBlocks.remove(blockName);
        }
        innerBlocks.forEach(inner -> {
            if (inner instanceof ObjectNode object) {
                object.remove("variations");
            }
        });
        styles.set("blocks", innerBlocks);
        ObjectNode block =
                innerBlocks.get(blockName) instanceof ObjectNode object ? object : innerBlocks.putObject(blockName);
        JsonNode variations = block.get("variations");
        ObjectNode byName = variations instanceof ObjectNode object ? object : block.putObject("variations");
        byName.set(instance, objectOrEmpty(variation));
        ObjectNode settings = document.putObject("settings");
        settings.putObject("spacing").put("blockGap", true);
        if (!viewport.isNull()) {
            settings.set("viewport", viewport.deepCopy());
        }

        ThemeJson theme = environment.withStyleAdded(blockName, instance).create(document, Origin.BLOCKS);
        StylesheetOptions options = StylesheetOptions.defaults()
                .withScope(".is-style-" + instance)
                .withIncludeBlockStyleVariations(true)
                .withSkipRootLayoutStyles(true)
                .withSiteSettings(siteSettings);
        List<String> warnings = new ArrayList<>(theme.warnings());
        String css = theme.stylesheet(Set.of(StylesheetType.STYLES), Set.of(Origin.CUSTOM), options, warnings);
        return new Result(css, warnings);
    }

    /** A copy of the value when it is an object, else an empty object. */
    private static ObjectNode objectOrEmpty(JsonNode value) {
        return value instanceof ObjectNode object ? object.deepCopy() : PhpArrays.NODES.objectNode();
    }
}
