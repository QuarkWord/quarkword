package org.quarkword.testing.wpcoreblocks;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystem;
import java.nio.file.FileSystemAlreadyExistsException;
import java.nio.file.FileSystems;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.quarkword.testing.wpcoreblocks.build.CoreAssetExtraction;

/**
 * Reads the WordPress core block data that this module's build extracts from the pinned WordPress release archive
 * ({@link CoreAssetExtraction}) into its class path, under {@value #RESOURCE_ROOT}. The data is WordPress's (GPL, see
 * the module's {@code NOTICE}) and exists only as build output; only the expected sums are in the sources.
 */
public final class CoreAssets {

    /** The class-path directory of the extracted tree, with a final slash. */
    public static final String RESOURCE_ROOT = CoreAssetExtraction.ROOT + "/";

    /** The expected sums of the extracted files, a class-path resource beside this class. */
    public static final String SUMS = "wp-core-assets-" + CoreAssetExtraction.VERSION + ".sha256";

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String BLOCKS = "wp-includes/blocks/";
    private static final String BLOCK_JSON = "/block.json";

    private CoreAssets() {}

    /** {@return the root of the extracted tree} A directory, or a directory inside the module's jar. */
    public static Path root() {
        URL index = CoreAssets.class.getClassLoader().getResource(RESOURCE_ROOT + CoreAssetExtraction.INDEX);
        if (index == null) {
            throw new IllegalStateException("the core block data is missing from the class path: build"
                    + " testing/wp-core-blocks, which extracts it from the pinned WordPress archive");
        }
        try {
            URI uri = index.toURI();
            if (uri.getScheme().equals("jar")) {
                FileSystem jar;
                try {
                    jar = FileSystems.newFileSystem(uri, Map.of());
                } catch (FileSystemAlreadyExistsException e) {
                    jar = FileSystems.getFileSystem(uri);
                }
                return jar.getPath("/" + RESOURCE_ROOT);
            }
            return Path.of(uri).getParent();
        } catch (URISyntaxException e) {
            throw new IllegalStateException(e);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** {@return every extracted path} relative to the root, sorted, as {@code index.txt} lists them. */
    public static List<String> index() {
        return lines(read(CoreAssetExtraction.INDEX));
    }

    /** {@return the names of the core block types} ({@code core/<name>}), sorted by name. */
    public static List<String> blockNames() {
        List<String> names = new ArrayList<>();
        for (String path : index()) {
            if (path.startsWith(BLOCKS) && path.endsWith(BLOCK_JSON)) {
                names.add("core/" + path.substring(BLOCKS.length(), path.length() - BLOCK_JSON.length()));
            }
        }
        names.sort(null);
        return List.copyOf(names);
    }

    /** {@return the parsed {@code block.json} of the core block type {@code name}} such as {@code core/group}. */
    public static JsonNode blockJson(String name) {
        if (!name.startsWith("core/") || !blockNames().contains(name)) {
            throw new IllegalArgumentException("no core block type named " + name);
        }
        return json(BLOCKS + name.substring("core/".length()) + BLOCK_JSON);
    }

    /** {@return the parsed JSON file at {@code path}} relative to the root, such as {@code data/icons.json}. */
    public static JsonNode json(String path) {
        try {
            return JSON.readTree(read(path));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** {@return the bytes of the extracted file at {@code path}} relative to the root. */
    public static byte[] read(String path) {
        if (path.startsWith("/") || path.contains("..")) {
            throw new IllegalArgumentException("not a relative path of the core block data: " + path);
        }
        return resource(RESOURCE_ROOT + path);
    }

    /** {@return the expected SHA-256 of every extracted file but {@code index.txt}} by path, sorted. */
    public static Map<String, String> expectedSums() {
        Map<String, String> sums = new TreeMap<>();
        for (String line : lines(resource("org/quarkword/testing/wpcoreblocks/" + SUMS))) {
            if (!line.isBlank() && !line.startsWith("#")) {
                sums.put(line.substring(66), line.substring(0, 64));
            }
        }
        return sums;
    }

    private static byte[] resource(String name) {
        try (InputStream in = CoreAssets.class.getClassLoader().getResourceAsStream(name)) {
            if (in == null) {
                throw new IllegalStateException("missing class-path resource " + name);
            }
            return in.readAllBytes();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static List<String> lines(byte[] bytes) {
        return new String(bytes, StandardCharsets.UTF_8).lines().toList();
    }
}
