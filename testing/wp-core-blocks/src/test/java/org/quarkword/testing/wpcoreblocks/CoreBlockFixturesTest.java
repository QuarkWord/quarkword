package org.quarkword.testing.wpcoreblocks;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import org.junit.jupiter.api.Test;
import org.quarkword.blocks.BlockRenderContext;
import org.quarkword.blocks.BlockType;

class CoreBlockFixturesTest {

    @Test
    void twelveCoreBlockTypesLoadWithTheirNames() {
        List<BlockType> types = new CoreBlockFixtures().blockTypes();
        assertThat(types)
                .extracting(BlockType::name)
                .containsExactly(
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
        assertThat(types).allSatisfy(type -> {
            assertThat(type.title()).isNotEmpty();
            assertThat(type.apiVersion()).isEqualTo(3);
        });
        assertThat(CoreBlockFixtures.types()).isEqualTo(types);
    }

    @Test
    void theTwelveDefaultTypesReadTheReleaseFilesUnchanged() throws Exception {
        // the SHA-256 of each file as the release ships it, which the fixtures have always read
        Map<String, String> sums = new LinkedHashMap<>();
        sums.put("core/group", "42efbd08becc69b7fe247d49de3efb7215d143d8226ff344024f5962e63f9ba7");
        sums.put("core/columns", "7d93c8f8643ce66aac6a4a4f883e98bbf48a205a06e6d39aa3ccd7704e9ce608");
        sums.put("core/column", "08e45a5eae95aa8469dec57845b49e3b46414d59f11506c9575d6825b18ac614");
        sums.put("core/buttons", "c8d119c01a6e222271686923813ac537e6a57e8f25c4d884e39b70e0d8bf0c2a");
        sums.put("core/button", "862ba8199ce92d6846291db13410f8ff806650c5f808e5b25c00b77c74e482bf");
        sums.put("core/cover", "10e79a843d61bb3eb74bc556a126a33c7c654d131ba9bf439460f7c3ffb3829a");
        sums.put("core/paragraph", "70a5e1bc941b4adb1591dccbe8e1095ecbfd1f7baf6c2a7004d9f9c047d31c80");
        sums.put("core/heading", "de2b28fb6a00552e9c57cc03b0249cdaaf73d4da57bcc570c6a42f87fa59f06a");
        sums.put("core/image", "e2693f173ffeb1047bdb80562e7386b3f9c850b571c8141393c7e5ed69b45bb2");
        sums.put("core/quote", "c049b8c472b2ec696fbf6ece0f4422203f1a81e695764e7ef025f57180ee2634");
        sums.put("core/navigation-link", "d22be0de8356413c1a54da2e3310a0d40c9469d841002e96d7091494d54c1538");
        sums.put("core/site-title", "62ff9a4c438d41e6c1fc52dd18bd05ba9076ce57f2800aaa364ea41e8b6ff060");
        assertThat(sums.keySet()).containsExactlyElementsOf(CoreBlockFixtures.NAMES);
        for (Map.Entry<String, String> sum : sums.entrySet()) {
            String path = "wp-includes/blocks/" + sum.getKey().substring("core/".length()) + "/block.json";
            assertThat(CoreAssetExtractionTest.sha256(CoreAssets.read(path)))
                    .as(sum.getKey())
                    .isEqualTo(sum.getValue());
            assertThat(CoreBlockFixtures.blockJson(sum.getKey()).path("name").asText())
                    .isEqualTo(sum.getKey());
        }
    }

    @Test
    void ofAndAllChooseOtherCoreTypes() {
        List<BlockType> all = CoreBlockFixtures.all().blockTypes();
        assertThat(all)
                .hasSize(115)
                .extracting(BlockType::name)
                .isSorted()
                .containsExactlyElementsOf(CoreAssets.blockNames());
        assertThat(CoreBlockFixtures.of(List.of("core/query", "core/paragraph")).blockTypes())
                .extracting(BlockType::name)
                .containsExactly("core/query", "core/paragraph");
        assertThat(CoreBlockFixtures.of(List.of("core/paragraph"))
                        .blockTypes()
                        .get(0)
                        .supports())
                .isEqualTo(CoreBlockFixtures.type("core/paragraph").supports());
        assertThatThrownBy(() -> CoreBlockFixtures.of(List.of("core/nothing")))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> CoreBlockFixtures.blockJson("acme/x")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void groupDeclaresItsSupports() {
        BlockType group = CoreBlockFixtures.type("core/group");
        assertThat(group.supports().isEmpty()).isFalse();
        assertThat(group.supports().path("layout").path("allowSizingOnChildren").booleanValue())
                .isTrue();
        assertThat(group.supports().path("align").isArray()).isTrue();
        assertThat(group.supports().path("anchor").booleanValue()).isTrue();
    }

    @Test
    void styleHandlesAreThoseWordPressRegisters() {
        // as WordPress 7.1.3 registers them after init (recorded in php on a classic theme and on Twenty Twenty-Five)
        Map<String, Optional<String>> classic = CoreBlockFixtures.styleHandles(false);
        Map<String, Optional<String>> block = CoreBlockFixtures.styleHandles(true);
        assertThat(classic).hasSize(236);
        assertThat(block).hasSize(351);
        assertThat(CoreBlockFixtures.styleHandles()).isEqualTo(block);
        for (Map<String, Optional<String>> handles : List.of(classic, block)) {
            assertThat(handles).containsEntry("wp-block-query", Optional.empty());
            assertThat(handles).containsEntry("wp-block-shortcode", Optional.empty());
            assertThat(handles)
                    .containsEntry("wp-block-paragraph", Optional.of("wp-includes/blocks/paragraph/style.min.css"));
            assertThat(handles)
                    .containsEntry("wp-block-columns-editor", Optional.of("wp-includes/blocks/columns/editor.min.css"));
            assertThat(handles)
                    .containsEntry(
                            "wp-block-library", Optional.of("wp-includes/css/dist/block-library/common.min.css"));
        }
        assertThat(classic).doesNotContainKeys("wp-block-paragraph-theme", "wp-block-quote-theme");
        assertThat(block).containsEntry("wp-block-paragraph-theme", Optional.empty());
        assertThat(block).containsEntry("wp-block-quote-theme", Optional.of("wp-includes/blocks/quote/theme.min.css"));
    }

    @Test
    void fixturesCarryTheirBlockStyleHandles() {
        // as WordPress 7.1.3 registers them (recorded in php): the block's style and editor style, no view assets
        for (BlockType type : CoreBlockFixtures.types()) {
            String block = "wp-block-" + type.name().substring("core/".length());
            assertThat(type.styleHandles()).as(type.name()).containsExactly(block);
            assertThat(type.editorStyleHandles()).as(type.name()).containsExactly(block + "-editor");
            assertThat(type.viewStyleHandles()).as(type.name()).isEmpty();
            assertThat(type.viewScriptModuleIds()).as(type.name()).isEmpty();
        }
    }

    @Test
    void headingRendererAddsTheBlockClassToTheFirstTag() {
        TestHeadingRenderer renderer = new TestHeadingRenderer();
        assertThat(renderer.blockName()).isEqualTo("core/heading");
        assertThat(renderer.render(heading("<h2>Hi</h2>"))).isEqualTo("<h2 class=\"wp-block-heading\">Hi</h2>");
        assertThat(renderer.render(heading("<h2 class=\"a\">Hi <em>x</em></h2>")))
                .isEqualTo("<h2 class=\"a wp-block-heading\">Hi <em>x</em></h2>");
        assertThat(renderer.render(heading("<h2 class=\"wp-block-heading\">Hi</h2>")))
                .isEqualTo("<h2 class=\"wp-block-heading\">Hi</h2>");
        assertThat(renderer.render(heading("text <h2>Hi</h2>")))
                .isEqualTo("text <h2 class=\"wp-block-heading\">Hi</h2>");
        assertThat(renderer.render(heading("no tag"))).isEqualTo("no tag");
        assertThat(renderer.render(heading(""))).isEmpty();
    }

    private static BlockRenderContext heading(String content) {
        return new BlockRenderContext(
                "core/heading",
                JsonNodeFactory.instance.objectNode(),
                OptionalLong.empty(),
                content,
                JsonNodeFactory.instance.objectNode(),
                java.util.Optional.empty());
    }
}
