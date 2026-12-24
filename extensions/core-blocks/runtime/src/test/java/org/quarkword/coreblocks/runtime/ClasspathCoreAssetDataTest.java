package org.quarkword.coreblocks.runtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.quarkword.coreblocks.runtime.Bounded.bounded;

import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.IOException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.quarkword.blocks.BlockType;

/**
 * How the data is read from a class path, on made-up data in the data jar's layout: the index decides what exists,
 * icons are named {@code core/<manifest name>}, and incomplete data stops the application instead of registering
 * part of it.
 */
class ClasspathCoreAssetDataTest {

    @TempDir
    Path root;

    /** A complete made-up tree: two blocks and their order, one icon, one service, the templates and two style handles. */
    private Map<String, String> tree() {
        Map<String, String> files = new LinkedHashMap<>();
        files.put("data/icons.json", "{\"made-up\":{\"label\":\"Made Up\",\"filePath\":\"made-up.svg\"}}");
        files.put("data/playlist-templates.html", "<template>x</template>\n");
        files.put("data/social-services.json", "{\"demo\":{\"name\":\"Demo\",\"icon\":\"<svg>d</svg>\"}}");
        files.put(
                "data/style-handles.json",
                "{\"blocks\":[{\"handle\":\"wp-block-alpha\",\"block\":\"core/alpha\",\"kind\":\"style\","
                        + "\"path\":\"wp-includes/blocks/alpha/style.min.css\"},{\"handle\":\"wp-block-alpha-theme\","
                        + "\"block\":\"core/alpha\",\"kind\":\"theme\",\"path\":null}],\"shared\":[{\"handle\":"
                        + "\"wp-block-library\",\"block\":null,\"kind\":\"shared\",\"path\":\"common.css\"}]}");
        files.put("data/block-order.json", "[\"core/beta\",\"core/alpha\"]");
        files.put(
                "data/core-patterns.json",
                "[{\"name\":\"core/two\",\"title\":\"Two\",\"blockTypes\":[\"core/query\"],\"categories\":"
                        + "[\"query\"],\"content\":\"<p>2</p>\"},{\"name\":\"core/one\",\"title\":\"One\","
                        + "\"content\":\"<p>1</p>\"}]");
        files.put(
                "data/core-pattern-categories.json",
                "[{\"name\":\"query\",\"label\":\"Posts\",\"description\":\"Made-up words.\"}]");
        files.put("wp-includes/blocks/alpha/block.json", "{\"name\":\"core/alpha\",\"title\":\"Alpha\"}");
        files.put("wp-includes/blocks/beta/block.json", "{\"name\":\"core/beta\",\"title\":\"Beta\"}");
        files.put("wp-includes/images/icon-library/made-up.svg", "<svg>m</svg>\n");
        return files;
    }

    private ClassLoader loader(Map<String, String> files, List<String> index) throws IOException {
        Path base = root.resolve(ClasspathCoreAssetData.ROOT);
        for (Map.Entry<String, String> file : files.entrySet()) {
            Path path = base.resolve(file.getKey());
            Files.createDirectories(path.getParent());
            Files.writeString(path, file.getValue(), StandardCharsets.UTF_8);
        }
        Files.createDirectories(base);
        Files.writeString(base.resolve(ClasspathCoreAssetData.INDEX), String.join("\n", index) + "\n");
        return new URLClassLoader(new URL[] {root.toUri().toURL()}, null);
    }

    private ClassLoader complete() throws IOException {
        Map<String, String> files = tree();
        return loader(files, List.copyOf(files.keySet()));
    }

    @Test
    void readsWhatTheIndexLists() throws IOException {
        ClasspathCoreAssetData data = new ClasspathCoreAssetData(complete());
        assertThat(data.present()).isTrue();
        assertThat(data.wordPressVersion()).isEqualTo("7.1.3");
        assertThat(data.blockNames()).containsExactly("core/beta", "core/alpha");
        assertThat(data.blockJson("core/beta").orElseThrow().path("title").asText())
                .isEqualTo("Beta");
        assertThat(data.html()).contains("<template>x</template>\n");
        assertThat(data.services()).containsExactly("demo");
        assertThat(data.name("demo")).contains("Demo");
        assertThat(data.icon("demo")).contains("<svg>d</svg>");
        assertThat(data.styleHandles(false))
                .containsExactly(
                        Map.entry("wp-block-alpha", Optional.of("wp-includes/blocks/alpha/style.min.css")),
                        Map.entry("wp-block-library", Optional.of("common.css")));
        assertThat(data.styleHandles(true)).containsKey("wp-block-alpha-theme");
    }

    @Test
    void corePatternsAndCategoriesInTheirOrder() throws IOException {
        ClasspathCoreAssetData data = new ClasspathCoreAssetData(complete());
        assertThat(data.corePatterns())
                .containsExactly(
                        new ClasspathCoreAssetData.CorePattern(
                                "core/two",
                                "Two",
                                "<p>2</p>",
                                Optional.empty(),
                                Optional.of(List.of("query")),
                                Optional.empty(),
                                Optional.of(List.of("core/query"))),
                        new ClasspathCoreAssetData.CorePattern(
                                "core/one",
                                "One",
                                "<p>1</p>",
                                Optional.empty(),
                                Optional.empty(),
                                Optional.empty(),
                                Optional.empty()));
        assertThat(data.corePatternCategories())
                .containsExactly(new ClasspathCoreAssetData.CorePatternCategory("query", "Posts", "Made-up words."));
    }

    @Test
    void badCorePatternsStopTheApplication() throws IOException {
        for (String patterns : List.of(
                "{}",
                "[{\"name\":\"core/a\",\"title\":\"A\"}]",
                "[{\"name\":\"other/a\",\"title\":\"A\",\"content\":\"\"}]",
                "[{\"name\":\"core/a\",\"title\":\"A\",\"content\":\"\",\"viewportWidth\":500}]",
                "[{\"name\":\"core/a\",\"title\":\"A\",\"content\":\"\",\"categories\":\"query\"}]",
                "[{\"name\":\"core/a\",\"title\":\"A\",\"content\":\"\"},"
                        + "{\"name\":\"core/a\",\"title\":\"B\",\"content\":\"\"}]")) {
            Map<String, String> files = tree();
            files.put("data/core-patterns.json", patterns);
            ClassLoader loader = loader(files, List.copyOf(files.keySet()));
            assertThatThrownBy(() -> new ClasspathCoreAssetData(loader))
                    .as(patterns)
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("data/core-patterns.json");
        }
        Map<String, String> files = tree();
        List<String> index = new ArrayList<>(files.keySet());
        index.remove("data/core-pattern-categories.json");
        ClassLoader loader = loader(files, index);
        assertThatThrownBy(() -> new ClasspathCoreAssetData(loader))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("data/core-pattern-categories.json");
    }

    @Test
    void iconsAreNamedWithTheCorePrefixOnly() throws IOException {
        ClasspathCoreAssetData data = new ClasspathCoreAssetData(complete());
        assertThat(data.names()).containsExactly("core/made-up");
        assertThat(data.svg("core/made-up")).contains("<svg>m</svg>\n");
        assertThat(data.label("core/made-up")).contains("Made Up");
        assertThat(data.svg("made-up")).isEmpty();
        assertThat(data.label("made-up")).isEmpty();
    }

    @Test
    void anIconIsSanitisedAsWordPresssRegistrySanitisesIt() throws IOException {
        Map<String, String> files = tree();
        files.put(
                "data/icons.json",
                "{\"made-up\":{\"label\":\"Made Up\",\"filePath\":\"made-up.svg\"},"
                        + "\"hostile\":{\"label\":\"H\",\"filePath\":\"hostile.svg\"},"
                        + "\"nothing\":{\"label\":\"N\",\"filePath\":\"nothing.svg\"},"
                        + "\"zero\":{\"label\":\"Z\",\"filePath\":\"zero.svg\"}}");
        files.put(
                "wp-includes/images/icon-library/hostile.svg",
                "<svg onload=\"x()\" viewBox=\"0 0 1 1\"><script>alert(1)</script><path d=\"M0 0\" style=\"x\"/></svg>");
        files.put("wp-includes/images/icon-library/nothing.svg", "<script></script>");
        files.put("wp-includes/images/icon-library/zero.svg", "<p>0</p>");
        ClasspathCoreAssetData data = new ClasspathCoreAssetData(loader(files, List.copyOf(files.keySet())));
        // php: wp_kses with the icon registry's allow-list
        assertThat(data.svg("core/hostile")).contains("<svg viewbox=\"0 0 1 1\">alert(1)<path d=\"M0 0\" /></svg>");
        assertThat(data.svg("core/made-up")).contains("<svg>m</svg>\n");
        // php: '' and '0' are no content; the registry refuses such an icon
        assertThat(data.svg("core/nothing")).isEmpty();
        assertThat(data.svg("core/zero")).isEmpty();
        assertThat(data.label("core/nothing")).contains("N");
        assertThat(data.names()).containsExactly("core/made-up", "core/hostile", "core/nothing", "core/zero");
        // the sanitised SVG is kept
        assertThat(data.svg("core/hostile").orElseThrow())
                .isSameAs(data.svg("core/hostile").orElseThrow());
    }

    @Test
    void aBadBlockOrderStopsTheApplication() throws IOException {
        for (String order : List.of(
                "[\"core/beta\"]",
                "[\"core/beta\",\"core/alpha\",\"core/alpha\"]",
                "[\"core/beta\",\"core/alpha\",\"core/gamma\"]",
                "[\"core/beta\",1]",
                "{\"core/beta\":1}")) {
            Map<String, String> files = tree();
            files.put("data/block-order.json", order);
            ClassLoader loader = loader(files, List.copyOf(files.keySet()));
            assertThatThrownBy(() -> new ClasspathCoreAssetData(loader))
                    .as(order)
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("incomplete")
                    .hasMessageContaining("data/block-order.json");
        }
        Map<String, String> files = tree();
        List<String> index = new ArrayList<>(files.keySet());
        index.remove("data/block-order.json");
        ClassLoader loader = loader(files, index);
        assertThatThrownBy(() -> new ClasspathCoreAssetData(loader))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("data/block-order.json");
    }

    @Test
    void aBlockJsonIsACopy() throws IOException {
        ClasspathCoreAssetData data = new ClasspathCoreAssetData(complete());
        ((ObjectNode) data.blockJson("core/alpha").orElseThrow()).put("title", "Changed");
        assertThat(data.blockJson("core/alpha").orElseThrow().path("title").asText())
                .isEqualTo("Alpha");
    }

    @Test
    void theProviderBuildsEveryListedType() throws IOException {
        CoreBlockTypes types = new CoreBlockTypes(new ClasspathCoreAssetData(complete()));
        assertThat(types.blockTypes()).extracting(BlockType::name).containsExactly("core/beta", "core/alpha");
        assertThat(types.order()).isLessThan(1000);
    }

    @Test
    void aBlockJsonNamingAnotherTypeStopsTheProvider() throws IOException {
        Map<String, String> files = tree();
        files.put("wp-includes/blocks/beta/block.json", "{\"name\":\"core/gamma\",\"title\":\"Beta\"}");
        ClasspathCoreAssetData data = new ClasspathCoreAssetData(loader(files, List.copyOf(files.keySet())));
        assertThatThrownBy(() -> new CoreBlockTypes(data))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("core/beta")
                .hasMessageContaining("core/gamma");
    }

    @Test
    void aListedFileThatIsMissingStopsTheApplication() throws IOException {
        Map<String, String> files = tree();
        List<String> index = new ArrayList<>(files.keySet());
        index.add("wp-includes/blocks/gone/block.json");
        ClassLoader loader = loader(files, index);
        assertThatThrownBy(() -> new ClasspathCoreAssetData(loader))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("incomplete")
                .hasMessageContaining("wp-includes/blocks/gone/block.json");
    }

    @Test
    void anIconFileOutsideTheIndexStopsTheApplication() throws IOException {
        Map<String, String> files = tree();
        files.put("data/icons.json", "{\"x\":{\"label\":\"X\",\"filePath\":\"../../data/icons.json\"}}");
        ClassLoader loader = loader(files, List.copyOf(files.keySet()));
        assertThatThrownBy(() -> new ClasspathCoreAssetData(loader))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("incomplete");
    }

    @Test
    void aMissingDataFileStopsTheApplication() throws IOException {
        Map<String, String> files = tree();
        List<String> index = new ArrayList<>(files.keySet());
        index.remove("data/social-services.json");
        ClassLoader loader = loader(files, index);
        assertThatThrownBy(() -> new ClasspathCoreAssetData(loader))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("data/social-services.json");
    }

    @Test
    void withoutTheIndexTheDataIsAbsent() throws IOException {
        try (URLClassLoader empty = new URLClassLoader(new URL[0], null)) {
            ClasspathCoreAssetData data = new ClasspathCoreAssetData(empty);
            assertThat(data.present()).isFalse();
            assertThat(data.blockNames()).isEmpty();
            assertThat(data.names()).isEmpty();
            assertThat(data.services()).isEmpty();
            assertThat(data.html()).isEmpty();
            assertThat(data.styleHandles(true)).isEmpty();
            assertThat(data.corePatterns()).isEmpty();
            assertThat(data.corePatternCategories()).isEmpty();
            assertThat(new CoreBlockTypes(data).blockTypes()).isEmpty();
            assertThat(ClasspathCoreAssetData.indexedPaths(empty)).isEmpty();
        }
    }

    @Test
    void hostileNamesAreLookedUpOnly() throws IOException {
        ClasspathCoreAssetData data = new ClasspathCoreAssetData(complete());
        String huge = "core/" + "a".repeat(5_000_000);
        assertThat(bounded("huge icon name", huge.length(), () -> data.svg(huge)))
                .isEmpty();
        assertThat(bounded("huge block name", huge.length(), () -> data.blockJson(huge)))
                .isEmpty();
        assertThat(bounded("huge service key", huge.length(), () -> data.icon(huge)))
                .isEmpty();
        for (String name : List.of(
                "core/../data/icons",
                "core/../../index",
                "core/made-up/../made-up",
                "core/made-up\u0000",
                "CORE/made-up",
                "core/MADE-UP",
                "")) {
            assertThat(data.svg(name)).as(name).isEmpty();
            assertThat(data.blockJson(name)).as(name).isEmpty();
        }
    }
}
