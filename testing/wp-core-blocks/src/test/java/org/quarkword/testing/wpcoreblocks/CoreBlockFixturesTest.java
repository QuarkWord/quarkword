package org.quarkword.testing.wpcoreblocks;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import java.util.List;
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
    void groupDeclaresItsSupports() {
        BlockType group = CoreBlockFixtures.type("core/group");
        assertThat(group.supports().isEmpty()).isFalse();
        assertThat(group.supports().path("layout").path("allowSizingOnChildren").booleanValue())
                .isTrue();
        assertThat(group.supports().path("align").isArray()).isTrue();
        assertThat(group.supports().path("anchor").booleanValue()).isTrue();
    }

    @Test
    void fixturesShipTheRawFilesWithoutAssetHandles() {
        // BlockType.fromBlockJson ignores the asset keys, so no fixture queues a style handle (pre-flight F10)
        for (BlockType type : CoreBlockFixtures.types()) {
            assertThat(type.styleHandles()).as(type.name()).isEmpty();
            assertThat(type.editorStyleHandles()).as(type.name()).isEmpty();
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
