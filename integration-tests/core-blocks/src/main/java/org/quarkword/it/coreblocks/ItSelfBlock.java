package org.quarkword.it.coreblocks;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.List;
import org.quarkword.blocks.BlockRenderContext;
import org.quarkword.blocks.BlockRenderer;
import org.quarkword.blocks.BlockType;
import org.quarkword.blocks.BlockTypeProvider;
import org.quarkword.blocksrender.BlockRenders;

/**
 * Test scaffolding, not part of any API: the block {@code it/self}, which renders its own parsed block again through
 * the render API, inside a {@code div}, as a post that reaches itself through renderers does (a synced pattern or a
 * post-content block holding its own post). The request's render depth stops it.
 */
public final class ItSelfBlock {

    /** The block's name. */
    public static final String NAME = "it/self";

    private ItSelfBlock() {}

    /** Registers the type. */
    @ApplicationScoped
    public static class Type implements BlockTypeProvider {
        @Override
        public List<BlockType> blockTypes() {
            return List.of(BlockType.builder(NAME).build());
        }
    }

    /** Renders the block's parsed block again, with its available context. */
    @ApplicationScoped
    public static class Renderer implements BlockRenderer {

        @Inject
        BlockRenders renders;

        @Override
        public String blockName() {
            return NAME;
        }

        @Override
        public String render(BlockRenderContext context) {
            var block = context.block().orElseThrow();
            return "<div>" + renders.render(block.parsedBlock(), block.availableContext(), true) + "</div>";
        }
    }
}
