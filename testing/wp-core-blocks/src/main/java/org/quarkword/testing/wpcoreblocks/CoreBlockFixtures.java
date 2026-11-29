package org.quarkword.testing.wpcoreblocks;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Alternative;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;
import org.quarkword.blocks.BlockType;
import org.quarkword.blocks.BlockTypeProvider;

/**
 * Twelve WordPress core block types, built with {@link BlockType#fromBlockJson} from the {@code block.json} files of
 * WordPress 7.1.3 shipped beside this class (see the module's {@code NOTICE}). The files are the release's, unchanged:
 * the asset keys ({@code style}, {@code editorStyle}, ...) are in them but {@code fromBlockJson} does not read them,
 * so these types carry no asset handles. The provider is a CDI alternative: a test application that wants the core
 * types selects it (and {@link TestHeadingRenderer}) with {@code quarkus.arc.selected-alternatives}, so applications
 * that register their own {@code core/paragraph} are not disturbed.
 */
@Alternative
@ApplicationScoped
public class CoreBlockFixtures implements BlockTypeProvider {

    /** The block names, in the order the types are registered. */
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

    /** Built on first use, so a missing resource fails the caller and not the CDI container's class initialisation. */
    private static final class Types {
        static final List<BlockType> ALL = load();
    }

    /** The twelve types, in {@link #NAMES} order. */
    public static List<BlockType> types() {
        return Types.ALL;
    }

    /** The type named {@code name} ({@code core/group}, ...). */
    public static BlockType type(String name) {
        for (BlockType type : Types.ALL) {
            if (type.name().equals(name)) {
                return type;
            }
        }
        throw new IllegalArgumentException("no core block fixture named " + name);
    }

    /** The parsed {@code block.json} of the type named {@code name}, as shipped. */
    public static JsonNode blockJson(String name) {
        if (!NAMES.contains(name)) {
            throw new IllegalArgumentException("no core block fixture named " + name);
        }
        String file = name.substring("core/".length()) + ".json";
        try (InputStream in = CoreBlockFixtures.class.getResourceAsStream(file)) {
            if (in == null) {
                throw new IllegalStateException("missing resource " + file);
            }
            return new ObjectMapper().readTree(in);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static List<BlockType> load() {
        List<BlockType> types = new ArrayList<>(NAMES.size());
        for (String name : NAMES) {
            types.add(BlockType.fromBlockJson(blockJson(name)));
        }
        return List.copyOf(types);
    }

    @Override
    public List<BlockType> blockTypes() {
        return Types.ALL;
    }
}
