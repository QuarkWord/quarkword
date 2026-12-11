package org.quarkword.blocksrender.runtime;

import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.List;
import java.util.Objects;
import java.util.function.Supplier;
import org.quarkword.blocks.BlockInstance;
import org.quarkword.blocksrender.BlockRenders;
import org.quarkword.blocksrender.LoopItem;
import org.quarkword.blocksrender.RenderScope;
import org.quarkword.core.RenderPost;
import org.quarkword.lib.wpblocks.Block;

/** The render API on the pipeline: the instances are the pipeline's own, rendered as it renders every block. */
@ApplicationScoped
public class PipelineBlockRenders implements BlockRenders {

    private final Pipeline pipeline;

    @Inject
    public PipelineBlockRenders(Pipeline pipeline) {
        this.pipeline = Objects.requireNonNull(pipeline, "pipeline");
    }

    @Override
    public BlockInstance instance(Block parsed, ObjectNode availableContext) {
        return pipeline.instance(parsed, availableContext);
    }

    @Override
    public String render(Block parsed, ObjectNode availableContext, boolean dynamic) {
        return pipeline.instance(parsed, availableContext).render(dynamic);
    }

    @Override
    public String renderInner(BlockInstance block, ObjectNode contextOverrides) {
        Objects.requireNonNull(block, "block");
        Objects.requireNonNull(contextOverrides, "contextOverrides");
        if (!(block instanceof RenderedBlock rendered)) {
            throw new IllegalArgumentException("the block instance was not made by the render pipeline: "
                    + block.getClass().getName());
        }
        return ScopeAccess.run(() -> rendered.renderInnerWith(contextOverrides, ScopeAccess.currentImpl()));
    }

    @Override
    public List<Block> parseBlocks(String content) {
        Objects.requireNonNull(content, "content");
        return ScopeAccess.run(() -> pipeline.parseBlocks(content, ScopeAccess.currentImpl()));
    }

    @Override
    public <T> T withLoopPost(RenderPost post, Supplier<T> work) {
        return withLoopPost(post, LoopItem.mainLoop(), work);
    }

    @Override
    public <T> T withLoopPost(RenderPost post, LoopItem item, Supplier<T> work) {
        Objects.requireNonNull(post, "post");
        Objects.requireNonNull(item, "item");
        Objects.requireNonNull(work, "work");
        return ScopeAccess.run(() -> ScopeAccess.currentImpl().withLoopPost(post, item, work));
    }

    @Override
    public void resetPostData() {
        ScopeAccess.run(() -> {
            ScopeAccess.currentImpl().resetPostData();
            return null;
        });
    }

    @Override
    public void setupPostData(RenderPost previous) {
        Objects.requireNonNull(previous, "previous");
        ScopeAccess.run(() -> {
            ScopeAccess.currentImpl().setupPostData(previous);
            return null;
        });
    }

    @Override
    public RenderScope scope() {
        return ScopeAccess.current();
    }
}
