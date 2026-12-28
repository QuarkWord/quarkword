package org.quarkword.blocksrender.runtime;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import org.quarkword.blocks.BlockType;
import org.quarkword.blocksrender.runtime.supports.SupportTestBlocks;
import org.quarkword.blocksrender.runtime.supports.ThemeFixture;
import org.quarkword.blocksrender.supports.BlockStyleVariationCss;
import org.quarkword.lib.wpthemejson.BlockTypeData;
import org.quarkword.lib.wpthemejson.Origin;
import org.quarkword.lib.wpthemejson.ThemeJsonEnvironment;
import org.quarkword.lib.wpthemejson.VariationInstanceCss;
import org.quarkword.posts.SanitizeTitle;

/**
 * The instance stylesheets of block style variations for one harness theme, written by the theme.json library as the
 * global styles module writes them: the environment holds the harness's registered block types (WordPress's core
 * types with the harness's own types over them, as the supports pipelines register them) and the block styles the
 * theme fixture recorded, and the site settings are the fixture's merged settings. The block styles registry never
 * changes an instance's stylesheet beyond the instance's own name (the variations of inner blocks are removed before
 * it is written), so the recorded registry is enough.
 */
public final class LibraryVariationCss implements BlockStyleVariationCss {

    private static final Map<String, LibraryVariationCss> BY_THEME = new ConcurrentHashMap<>();

    private final ThemeJsonEnvironment environment;
    private final Map<String, List<String>> registered;
    private final JsonNode siteSettings;

    private final String theme;

    private LibraryVariationCss(
            String theme,
            ThemeJsonEnvironment environment,
            Map<String, List<String>> registered,
            JsonNode siteSettings) {
        this.theme = theme;
        this.environment = environment;
        this.registered = registered;
        this.siteSettings = siteSettings;
    }

    /** The bean for {@code theme} (a {@link ThemeFixture} name), built once per theme. */
    public static LibraryVariationCss of(String theme) {
        Objects.requireNonNull(theme, "theme");
        return BY_THEME.computeIfAbsent(theme, LibraryVariationCss::build);
    }

    private static LibraryVariationCss build(String theme) {
        JsonNode fixture = ThemeFixture.load(theme).json();
        Map<String, List<String>> registered = registeredStyles(fixture.path("blockStyles"));
        ThemeJsonEnvironment environment =
                ThemeJsonEnvironment.of(registeredTypes(), SanitizeTitle::of).withRegisteredStyles(registered);
        return new LibraryVariationCss(theme, environment, registered, fixture.path("settings"));
    }

    /**
     * The theme's merged styles with the block style variations a case's theme.json data adds
     * ({@code wp_theme_json_data_theme}), read as a theme origin document whose registry also holds the case's own
     * registered block styles ({@code blockStyles}, entries with a {@code name}), so a variation of a name nobody
     * registered is dropped as WordPress drops it; empty when the data adds none.
     */
    public Optional<ObjectNode> stylesWithVariationsOf(JsonNode themeJson, JsonNode caseBlockStyles) {
        if (!themeJson.has("version")
                || !themeJson.path("styles").path("blocks").isObject()) {
            return Optional.empty();
        }
        Map<String, List<String>> names = new LinkedHashMap<>();
        registered.forEach((block, list) -> names.put(block, new ArrayList<>(list)));
        caseBlockStyles.properties().forEach(entry -> {
            for (JsonNode style : entry.getValue()) {
                JsonNode name = style.get("name");
                if (name != null && name.isTextual()) {
                    names.computeIfAbsent(entry.getKey(), k -> new ArrayList<>())
                            .add(name.textValue());
                }
            }
        });
        JsonNode data = environment
                .withRegisteredStyles(names)
                .create(themeJson, Origin.THEME)
                .rawData();
        ObjectNode styles =
                (ObjectNode) ThemeFixture.load(theme).globalSettings().styles();
        boolean added = false;
        for (Map.Entry<String, JsonNode> block :
                data.path("styles").path("blocks").properties()) {
            JsonNode variations = block.getValue().get("variations");
            if (variations instanceof ObjectNode given && !given.isEmpty()) {
                merge(child(child(child(styles, "blocks"), block.getKey()), "variations"), given);
                added = true;
            }
        }
        return added ? Optional.of(styles) : Optional.empty();
    }

    /** The object at {@code key} of {@code node}, put in place of anything else there. */
    private static ObjectNode child(ObjectNode node, String key) {
        return node.get(key) instanceof ObjectNode object ? object : node.putObject(key);
    }

    /** Merges {@code from} into {@code into} key by key, objects into objects, every other value replacing. */
    private static void merge(ObjectNode into, ObjectNode from) {
        from.properties().forEach(entry -> {
            if (entry.getValue() instanceof ObjectNode value
                    && into.get(entry.getKey()) instanceof ObjectNode existing) {
                merge(existing, value);
            } else {
                into.set(entry.getKey(), entry.getValue().deepCopy());
            }
        });
    }

    /**
     * The block types the supports pipelines register, in WordPress's order (the core types, then the harness's),
     * a harness type of a core name in the core type's place.
     */
    static List<BlockTypeData> registeredTypes() {
        Map<String, BlockType> types = new LinkedHashMap<>();
        for (BlockType type : RenderFunctions.CoreTypes.ALL) {
            types.put(type.name(), type);
        }
        for (BlockType type : TestBlocks.all()) {
            types.put(type.name(), type);
        }
        for (BlockType type : SupportTestBlocks.types()) {
            types.put(type.name(), type);
        }
        List<BlockTypeData> out = new ArrayList<>(types.size());
        for (BlockType type : types.values()) {
            out.add(new BlockTypeData(type.name(), type.selectors(), type.supports(), styleNames(type)));
        }
        return out;
    }

    /** The names of a type's {@code block.json} styles, the entries whose {@code name} is a text. */
    private static List<String> styleNames(BlockType type) {
        List<String> names = new ArrayList<>();
        for (JsonNode style : type.styles()) {
            JsonNode name = style.get("name");
            if (name != null && name.isTextual()) {
                names.add(name.textValue());
            }
        }
        return names;
    }

    /** The fixture's {@code blockStyles} (block name to style names) as a map. */
    static Map<String, List<String>> registeredStyles(JsonNode blockStyles) {
        Map<String, List<String>> out = new LinkedHashMap<>();
        blockStyles.properties().forEach(entry -> {
            List<String> names = new ArrayList<>();
            for (JsonNode name : entry.getValue()) {
                if (name.isTextual()) {
                    names.add(name.textValue());
                }
            }
            out.put(entry.getKey(), names);
        });
        return out;
    }

    @Override
    public String css(
            String blockName,
            String instance,
            JsonNode variation,
            JsonNode elements,
            JsonNode blocks,
            JsonNode viewport) {
        return VariationInstanceCss.css(
                        environment, blockName, instance, variation, elements, blocks, viewport, siteSettings)
                .css();
    }
}
