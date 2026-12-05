package org.quarkword.blocks.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.List;
import java.util.OptionalLong;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.blocks.BlockRenderContext;
import org.quarkword.blocks.BlockRenderer;
import org.quarkword.blocks.BlockRendering;
import org.quarkword.blocks.BlockType;
import org.quarkword.blocks.BlockTypeProvider;
import org.quarkword.lib.wpblocks.Block;
import org.quarkword.lib.wpblocks.WpBlocks;

/**
 * The default {@link BlockRendering} (no render pipeline in the application) keeps WordPress's block visibility
 * answer: a block of a registered type whose {@code metadata.blockVisibility} is exactly {@code false} renders as
 * {@code ""} after its renderer ran, whatever its supports say; other values and unregistered blocks are not hidden.
 */
class DirectBlockRenderingTest {

    @RegisterExtension
    static final QuarkusExtensionTest app =
            new QuarkusExtensionTest().withApplicationRoot(jar -> jar.addClasses(Types.class, Echo.class));

    @ApplicationScoped
    public static class Types implements BlockTypeProvider {

        @Override
        public List<BlockType> blockTypes() {
            return List.of(
                    BlockType.builder("acme/echo").build(),
                    BlockType.builder("acme/static").build(),
                    BlockType.builder("acme/novis")
                            .supports(JsonNodeFactory.instance.objectNode().put("visibility", false))
                            .build());
        }
    }

    /** Renders "[echo]" and counts its calls. */
    @ApplicationScoped
    public static class Echo implements BlockRenderer {

        static final AtomicInteger CALLS = new AtomicInteger();

        @Override
        public String blockName() {
            return "acme/echo";
        }

        @Override
        public String render(BlockRenderContext context) {
            CALLS.incrementAndGet();
            return "[echo]";
        }
    }

    @Inject
    BlockRendering rendering;

    private String render(String markup) {
        StringBuilder out = new StringBuilder();
        for (Block block : WpBlocks.parse(markup)) {
            out.append(rendering.render(block, OptionalLong.empty()));
        }
        return out.toString();
    }

    @Test
    void aRegisteredBlockWithVisibilityFalseRendersNothing() {
        int before = Echo.CALLS.get();
        assertThat(render("<!-- wp:acme/echo {\"metadata\":{\"blockVisibility\":false}} /-->"))
                .isEmpty();
        // the renderer still ran, as WordPress's render_block filter only replaces its output
        assertThat(Echo.CALLS.get()).isEqualTo(before + 1);
        assertThat(render("<!-- wp:acme/static {\"metadata\":{\"blockVisibility\":false}} --><p>s</p>"
                        + "<!-- /wp:acme/static -->"))
                .isEmpty();
        // whatever the type's visibility support says
        assertThat(render("<!-- wp:acme/novis {\"metadata\":{\"blockVisibility\":false}} --><p>n</p>"
                        + "<!-- /wp:acme/novis -->"))
                .isEmpty();
    }

    @Test
    void onlyExactlyFalseHides() {
        for (String value : List.of("true", "\"false\"", "0", "null", "{\"viewport\":{\"mobile\":false}}")) {
            assertThat(render("<!-- wp:acme/echo {\"metadata\":{\"blockVisibility\":" + value + "}} /-->"))
                    .as(value)
                    .isEqualTo("[echo]");
        }
    }

    @Test
    void anUnregisteredBlockIsNeverHidden() {
        assertThat(render("<!-- wp:acme/none {\"metadata\":{\"blockVisibility\":false}} --><p>u</p>"
                        + "<!-- /wp:acme/none -->"))
                .isEqualTo("<p>u</p>");
    }

    @Test
    void aHiddenInnerBlockLeavesItsParentsOtherContent() {
        assertThat(render("<!-- wp:acme/static --><div>a<!-- wp:acme/echo {\"metadata\":{\"blockVisibility\":false}}"
                        + " /-->b<!-- wp:acme/echo /--></div><!-- /wp:acme/static -->"))
                .isEqualTo("<div>ab[echo]</div>");
    }
}
