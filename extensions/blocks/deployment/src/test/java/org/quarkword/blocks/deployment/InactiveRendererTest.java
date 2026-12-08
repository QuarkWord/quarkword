package org.quarkword.blocks.deployment;

import static org.assertj.core.api.Assertions.assertThat;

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
import org.quarkword.blocks.BlockTypeRegistry;
import org.quarkword.lib.wpblocks.Block;
import org.quarkword.lib.wpblocks.WpBlocks;

/**
 * A renderer whose block type nobody registered does not stop the application: it is left inactive, one start-up
 * line names it, and its block renders as WordPress renders an unregistered block.
 */
class InactiveRendererTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = new QuarkusExtensionTest()
            .withApplicationRoot(jar -> jar.addClasses(Types.class, Real.class, Missing.class, Ghost.class))
            .setLogRecordPredicate(record -> record.getLoggerName().equals(BlockTypeRegistry.class.getName()))
            .assertLogRecords(records -> assertThat(records)
                    .extracting(record -> record.getMessage())
                    .containsExactly("QuarkWord: 2 block renderers are inactive because their block types are not"
                            + " registered: acme/ghost, acme/missing"));

    @ApplicationScoped
    public static class Types implements BlockTypeProvider {

        @Override
        public List<BlockType> blockTypes() {
            return List.of(BlockType.builder("acme/real").build());
        }
    }

    @ApplicationScoped
    public static class Real implements BlockRenderer {

        @Override
        public String blockName() {
            return "acme/real";
        }

        @Override
        public String render(BlockRenderContext context) {
            return "[real]";
        }
    }

    /** Counts its calls, which must stay at zero. */
    @ApplicationScoped
    public static class Missing implements BlockRenderer {

        static final AtomicInteger CALLS = new AtomicInteger();

        @Override
        public String blockName() {
            return "acme/missing";
        }

        @Override
        public String render(BlockRenderContext context) {
            CALLS.incrementAndGet();
            return "[missing]";
        }
    }

    @ApplicationScoped
    public static class Ghost extends Missing {

        @Override
        public String blockName() {
            return "acme/ghost";
        }
    }

    @Inject
    BlockTypeRegistry registry;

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
    void theInactiveRendererIsNotUsed() {
        assertThat(registry.isDynamic("acme/missing")).isFalse();
        assertThat(registry.renderer("acme/missing")).isEmpty();
        assertThat(registry.find("acme/missing")).isEmpty();
        assertThat(registry.isDynamic("acme/real")).isTrue();
        assertThat(render("<!-- wp:acme/missing --><p>x</p><!-- /wp:acme/missing -->"))
                .isEqualTo("<p>x</p>");
        assertThat(render("<!-- wp:acme/ghost /-->")).isEmpty();
        assertThat(render("<!-- wp:acme/real /-->")).isEqualTo("[real]");
        assertThat(Missing.CALLS).hasValue(0);
    }
}
