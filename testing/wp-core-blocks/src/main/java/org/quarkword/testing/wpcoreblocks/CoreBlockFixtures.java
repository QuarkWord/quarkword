package org.quarkword.testing.wpcoreblocks;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.quarkword.blocks.BlockType;
import org.quarkword.blocks.BlockTypeProvider;

/**
 * WordPress core block types, built with {@link BlockType#fromBlockJson} from the {@code block.json} files of WordPress
 * 7.1.3 that this module's build extracts from the pinned release archive ({@link CoreAssets}; see the module's
 * {@code NOTICE}). The files are the release's, unchanged, and the types carry the asset handles WordPress gives
 * them. {@link #styleHandles} lists the style handles WordPress registers for the core blocks. By default the provider
 * holds the twelve types of {@link #NAMES}; {@link #of} and {@link #all} choose others. The class is not a CDI bean, so
 * applications that register their own {@code core/paragraph} are not disturbed: a test application that wants the core
 * types declares {@code @ApplicationScoped static class CoreTypes extends CoreBlockFixtures {}} (and
 * {@link TestHeadingRenderer} likewise) in its own test sources.
 */
public class CoreBlockFixtures implements BlockTypeProvider {

    /** The default block names, in the order the types are registered. */
    public static final List<String> NAMES = List.of(
            "core/group",
            "core/columns",
            "core/column",
            "core/buttons",
            "core/button",
            "core/cover",
            "core/paragraph",
            "core/heading",
            "core/image",
            "core/quote",
            "core/navigation-link",
            "core/site-title");

    /** Built on first use, so missing data fails the caller and not the CDI container's class initialisation. */
    private static final class Types {
        static final List<BlockType> DEFAULT = load(NAMES);
    }

    private final List<String> names;
    private List<BlockType> types;

    /** The twelve default types of {@link #NAMES}. */
    public CoreBlockFixtures() {
        this(NAMES);
    }

    private CoreBlockFixtures(List<String> names) {
        this.names = names;
    }

    /** A provider of the core types named {@code names}, in that order. */
    public static CoreBlockFixtures of(Collection<String> names) {
        List<String> copy = List.copyOf(names);
        for (String name : copy) {
            if (!CoreAssets.blockNames().contains(name)) {
                throw new IllegalArgumentException("no core block type named " + name);
            }
        }
        return new CoreBlockFixtures(copy);
    }

    /** A provider of every core type of the release, sorted by name. */
    public static CoreBlockFixtures all() {
        return new CoreBlockFixtures(CoreAssets.blockNames());
    }

    /** The twelve default types, in {@link #NAMES} order. */
    public static List<BlockType> types() {
        return Types.DEFAULT;
    }

    /** The default type named {@code name} ({@code core/group}, ...). */
    public static BlockType type(String name) {
        for (BlockType type : Types.DEFAULT) {
            if (type.name().equals(name)) {
                return type;
            }
        }
        throw new IllegalArgumentException("no core block fixture named " + name);
    }

    /** The parsed {@code block.json} of the core type named {@code name}, as the release ships it. */
    public static JsonNode blockJson(String name) {
        return CoreAssets.blockJson(name);
    }

    /**
     * The style handles WordPress registers for the core blocks when core block assets load separately at
     * {@code init}, as a block theme loads them: each block's style, editor and theme handle, then the six shared
     * handles. {@link #styleHandles(boolean)} gives a classic theme's.
     */
    public static Map<String, Optional<String>> styleHandles() {
        return styleHandles(true);
    }

    /**
     * The style handles WordPress registers for the core blocks, each with its stylesheet's path relative to the site
     * root, empty when WordPress registers the handle without one (its {@code src} {@code false}, such as
     * {@code wp-block-query}). In order: each block's {@code wp-block-<name>} and {@code -editor} handle, its
     * {@code -theme} handle under a block theme only, then the six shared handles ({@code wp-block-library}, ...).
     * A classic theme turns separate core block asset loading on only after {@code init}, so WordPress registers no
     * per-block {@code -theme} handle there. A site that forces separate loading through the
     * {@code should_load_separate_core_block_assets} filter is not modelled: forced on, a classic theme registers the
     * block theme's set; forced off, WordPress registers only the six shared handles, with {@code wp-block-library} as
     * {@code style.min.css}.
     *
     * @param blockTheme whether the active theme is a block theme
     */
    public static Map<String, Optional<String>> styleHandles(boolean blockTheme) {
        JsonNode data = CoreAssets.json("data/style-handles.json");
        Map<String, Optional<String>> handles = new LinkedHashMap<>();
        for (JsonNode handle : data.path("blocks")) {
            if (blockTheme || !handle.path("kind").asText().equals("theme")) {
                handles.put(
                        handle.path("handle").asText(),
                        Optional.ofNullable(handle.path("path").textValue()));
            }
        }
        for (JsonNode handle : data.path("shared")) {
            handles.put(
                    handle.path("handle").asText(),
                    Optional.ofNullable(handle.path("path").textValue()));
        }
        return Collections.unmodifiableMap(handles);
    }

    private static List<BlockType> load(List<String> names) {
        List<BlockType> types = new ArrayList<>(names.size());
        for (String name : names) {
            types.add(BlockType.fromBlockJson(blockJson(name)));
        }
        return List.copyOf(types);
    }

    @Override
    public synchronized List<BlockType> blockTypes() {
        if (types == null) {
            types = names == NAMES ? Types.DEFAULT : load(names);
        }
        return types;
    }
}
