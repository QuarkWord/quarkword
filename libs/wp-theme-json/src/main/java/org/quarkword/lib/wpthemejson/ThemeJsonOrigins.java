package org.quarkword.lib.wpthemejson;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Iterator;
import java.util.Objects;
import java.util.Optional;

/**
 * The origins WordPress's resolver merges, built from what the caller read: the core data, the registered blocks'
 * default styles, the theme (supports, parent, child, partials) and the merge chain. The user origin is
 * {@link UserContent#read}.
 */
public final class ThemeJsonOrigins {

    private static final String COMMENT = "//";

    private ThemeJsonOrigins() {}

    /**
     * {@code WP_Theme_JSON_Resolver::get_block_data()}: for each registered block type, in registration order, its
     * {@code supports.__experimentalStyle} (keys named {@code //} removed at every level) as
     * {@code styles.blocks.<name>}, and {@code spacing.blockGap: null} for a block type whose
     * {@code supports.spacing.blockGap.__experimentalDefault} is set and whose styles set no {@code blockGap}; origin
     * blocks.
     */
    public static ThemeJson blocks(ThemeJsonEnvironment environment) {
        Objects.requireNonNull(environment, "environment");
        ObjectNode config = PhpArrays.NODES.objectNode().put("version", ThemeJsonSchema.LATEST);
        for (BlockTypeData type : environment.blockTypes()) {
            JsonNode supports = type.supportsTree();
            JsonNode style = PhpArrays.get(supports, "__experimentalStyle");
            // WordPress stops on a style that is not an array; it is read as absent
            if (PhpArrays.isSet(style) && PhpArrays.isArray(style)) {
                PhpArrays.setPath(config, withoutComments(style), "styles", "blocks", type.name());
            }
            JsonNode gapDefault = PhpArrays.getPath(supports, "spacing", "blockGap", "__experimentalDefault");
            JsonNode spacing = PhpArrays.getPath(config, "styles", "blocks", type.name(), "spacing");
            if (PhpArrays.isSet(gapDefault)
                    && !PhpArrays.isSet(PhpArrays.getPath(spacing, "blockGap"))
                    // WordPress stops on a spacing style that is not an array; it is left as it is
                    && (spacing.isMissingNode() || PhpArrays.isArray(spacing))) {
                PhpArrays.setPath(
                        config, PhpArrays.NODES.nullNode(), "styles", "blocks", type.name(), "spacing", "blockGap");
            }
        }
        return environment.create(config, Origin.BLOCKS);
    }

    /**
     * {@code WP_Theme_JSON_Resolver::get_core_data()} from the text of WordPress's {@code wp-includes/theme.json}
     * (English: no translation); a missing or undecodable text gives an empty document. Origin default.
     */
    public static ThemeJson core(ThemeJsonEnvironment environment, Optional<String> coreThemeJson) {
        Objects.requireNonNull(environment, "environment");
        Objects.requireNonNull(coreThemeJson, "coreThemeJson");
        JsonNode data =
                coreThemeJson.map(text -> ThemeJsonFiles.decode(text).data()).orElseGet(PhpArrays.NODES::objectNode);
        return environment.create(data, Origin.DEFAULT);
    }

    /**
     * {@code WP_Theme_JSON_Resolver::get_theme_data()}: the active theme's {@code theme.json} (English: no
     * translation) with the block style partials copied under {@code styles.blocks.<type>.variations.<name>} (each
     * partial's styles, overridden by the theme's {@code styles.variations.<name>} and then by its
     * {@code styles.blocks.<type>.variations.<name>}, carried over from one block type to the next) and the registry's
     * non-empty style data, overridden in the same way by the theme's shared and then block variation of its name;
     * constructed for the theme origin; merged over the parent's document when there is one, and over the supports
     * document when there is one. Without a {@code theme.json} the document is {@code {"version":3}} plus the
     * partials; a text that does not decode to an object reads as an empty object, which loses its data (partials
     * included) as an object without {@code version} does, as in WordPress. The environment holds the registry once
     * the partials are registered ({@link Partials#registrations}).
     */
    public static ThemeJson theme(ThemeJsonEnvironment environment, ThemeSources sources) {
        Objects.requireNonNull(environment, "environment");
        Objects.requireNonNull(sources, "sources");
        ObjectNode data = object(sources.childThemeJson());
        for (StyleVariation partial : sources.partials()) {
            if (partial.blockScope()) {
                injectPartial(data, partial.tree());
            }
        }
        sources.styleData()
                .forEach((block, styles) -> styles.forEach((name, styleData) -> {
                    // WordPress skips empty style data and stops on style data or an override that is not an
                    // array; those are read as absent
                    if (PhpArrays.isEmpty(styleData) || !PhpArrays.isArray(styleData)) {
                        return;
                    }
                    JsonNode merged = PhpArrays.copy(styleData);
                    JsonNode top = PhpArrays.getPath(data, "styles", "variations", name);
                    if (!PhpArrays.isEmpty(top) && PhpArrays.isArray(top)) {
                        merged = PhpArrays.replaceRecursive(merged, top);
                    }
                    String[] path = {"styles", "blocks", block, "variations", name};
                    JsonNode existing = PhpArrays.getPath(data, path);
                    if (!PhpArrays.isEmpty(existing) && PhpArrays.isArray(existing)) {
                        merged = PhpArrays.replaceRecursive(merged, existing);
                    }
                    PhpArrays.setPath(data, merged, path);
                }));
        ThemeJson theme = environment.create(data, Origin.THEME);
        if (sources.parentThemeJson().isPresent()) {
            theme = environment
                    .create(object(sources.parentThemeJson()), Origin.THEME)
                    .merge(theme);
        }
        if (sources.supports().isPresent()) {
            theme = sources.supports().get().merge(theme);
        }
        return theme;
    }

    /**
     * {@code WP_Theme_JSON_Resolver::get_merged_data($origin)}: an empty document merged with the default, blocks,
     * theme and user origins in that order, stopping after {@code upTo}.
     */
    public static ThemeJson merged(ThemeJson core, ThemeJson blocks, ThemeJson theme, ThemeJson user, Origin upTo) {
        Objects.requireNonNull(core, "core");
        Objects.requireNonNull(blocks, "blocks");
        Objects.requireNonNull(theme, "theme");
        Objects.requireNonNull(user, "user");
        Objects.requireNonNull(upTo, "upTo");
        ThemeJson result = core.environment().empty().merge(core);
        if (upTo == Origin.DEFAULT) {
            return result;
        }
        result = result.merge(blocks);
        if (upTo == Origin.BLOCKS) {
            return result;
        }
        result = result.merge(theme);
        if (upTo == Origin.THEME) {
            return result;
        }
        return result.merge(user);
    }

    /** One partial copied under each block type it names (the theme's overrides carried from type to type). */
    private static void injectPartial(ObjectNode data, JsonNode partial) {
        JsonNode types = Partials.blockTypes(partial);
        JsonNode name = Partials.name(partial);
        if (types == null || name == null) {
            return;
        }
        String key = Partials.key(name);
        // a style name that is not a text or an integer is no path WordPress writes to
        boolean writable = name.isTextual() || (name.isIntegralNumber() && name.canConvertToLong());
        JsonNode styles = PhpArrays.copy(PhpArrays.get(partial, "styles"));
        for (JsonNode type : PhpArrays.values(types)) {
            if (type.isContainerNode()) {
                // WordPress stops on a list of block names here
                continue;
            }
            String block = Partials.key(type);
            JsonNode top = PhpArrays.getPath(data, "styles", "variations", key);
            if (!PhpArrays.isEmpty(top) && PhpArrays.isArray(top)) {
                styles = PhpArrays.replaceRecursive(styles, top);
            }
            JsonNode own = PhpArrays.getPath(data, "styles", "blocks", block, "variations", key);
            if (!PhpArrays.isEmpty(own) && PhpArrays.isArray(own)) {
                styles = PhpArrays.replaceRecursive(styles, own);
            }
            boolean blockWritable =
                    type.isTextual() || type.isNull() || (type.isIntegralNumber() && type.canConvertToLong());
            if (writable && blockWritable) {
                PhpArrays.setPath(data, PhpArrays.copy(styles), "styles", "blocks", block, "variations", key);
            }
        }
    }

    /**
     * A theme file's text as the resolver reads it before construction: an object as it is, no file as
     * {@code {"version":3}}, anything else as an empty object (no version).
     */
    private static ObjectNode object(Optional<String> text) {
        if (text.isEmpty()) {
            return PhpArrays.NODES.objectNode().put("version", ThemeJsonSchema.LATEST);
        }
        JsonNode value = PhpArrays.decode(text.get()).value().orElse(null);
        return value != null && value.isObject() ? (ObjectNode) value : PhpArrays.NODES.objectNode();
    }

    /** A copy without the keys named {@code //}, at every level. */
    private static JsonNode withoutComments(JsonNode style) {
        JsonNode out = PhpArrays.copy(style);
        Deque<JsonNode> work = new ArrayDeque<>();
        work.push(out);
        while (!work.isEmpty()) {
            JsonNode node = work.pop();
            if (node.isObject()) {
                ((ObjectNode) node).remove(COMMENT);
            }
            for (Iterator<JsonNode> it = node.elements(); it.hasNext(); ) {
                JsonNode child = it.next();
                if (child.isContainerNode()) {
                    work.push(child);
                }
            }
        }
        return out;
    }
}
