package org.quarkword.blocksrender.runtime;

import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.BiFunction;
import java.util.function.Supplier;
import org.jboss.logging.Logger;
import org.quarkword.blocks.BlockInstance;
import org.quarkword.blocks.BlockTypeRegistry;
import org.quarkword.blocksrender.BlockRenders;
import org.quarkword.blocksrender.LoopItem;
import org.quarkword.blocksrender.RenderScope;
import org.quarkword.blocksrender.ThemeSupports;
import org.quarkword.core.RenderPost;
import org.quarkword.lib.wpblocks.Block;
import org.quarkword.lib.wpblocks.BlockParseException;
import org.quarkword.posts.PostSnapshot;

/** The render API on the pipeline: the instances are the pipeline's own, rendered as it renders every block. */
@ApplicationScoped
public class PipelineBlockRenders implements BlockRenders {

    private static final Logger LOG = Logger.getLogger(PipelineBlockRenders.class);

    private final Pipeline pipeline;
    private final BlockHooks hooks;
    private final Supplier<String> stylesheet;

    @Inject
    public PipelineBlockRenders(Pipeline pipeline, BlockTypeRegistry registry, ThemeSupports theme) {
        this(pipeline, BlockHooks.of(registry), theme::stylesheet);
    }

    /**
     * The API over {@code pipeline} with no hooked blocks and an empty stylesheet, for callers outside the container.
     */
    public PipelineBlockRenders(Pipeline pipeline) {
        this(pipeline, new BlockHooks(List.of()), () -> "");
    }

    /** The API over {@code pipeline}, the block-hooks pass {@code hooks} and the active stylesheet. */
    public PipelineBlockRenders(Pipeline pipeline, BlockHooks hooks, Supplier<String> stylesheet) {
        this.pipeline = Objects.requireNonNull(pipeline, "pipeline");
        this.hooks = Objects.requireNonNull(hooks, "hooks");
        this.stylesheet = Objects.requireNonNull(stylesheet, "stylesheet");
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
    public boolean withinRenderBudget() {
        return ScopeAccess.run(() -> !ScopeAccess.currentImpl().pastBudget(pipeline.budget()));
    }

    @Override
    public List<Block> parseBlocks(String content) {
        Objects.requireNonNull(content, "content");
        return ScopeAccess.run(() -> pipeline.parseBlocks(content, ScopeAccess.currentImpl()));
    }

    @Override
    public String doBlocks(String content) {
        return pipeline.doBlocksForRenderer(Objects.requireNonNull(content, "content"));
    }

    @Override
    public String applyBlockHooks(String content, PostSnapshot post) {
        Objects.requireNonNull(content, "content");
        Objects.requireNonNull(post, "post");
        Optional<RenderPost> renderPost = Optional.of(post.renderPost());
        return hooksPass(content, (pass, sheet) -> pass.apply(content, renderPost, sheet));
    }

    @Override
    public String applyBlockHooksToTemplatePart(String content, Optional<PostSnapshot> part) {
        Objects.requireNonNull(content, "content");
        Objects.requireNonNull(part, "part");
        Optional<RenderPost> renderPost = part.map(PostSnapshot::renderPost);
        return hooksPass(content, (pass, sheet) -> pass.applyToTemplatePart(content, renderPost, sheet));
    }

    @Override
    public String applyBlockHooksToTemplate(String content, Optional<PostSnapshot> template) {
        Objects.requireNonNull(content, "content");
        Objects.requireNonNull(template, "template");
        Optional<RenderPost> renderPost = template.map(PostSnapshot::renderPost);
        return hooksPass(content, (pass, sheet) -> pass.applyToTemplate(content, renderPost, sheet));
    }

    @Override
    public String applyBlockHooksToPattern(String content) {
        Objects.requireNonNull(content, "content");
        return hooksPass(content, (pass, sheet) -> pass.applyToPattern(content, sheet));
    }

    /**
     * Runs {@code work} with the pass limited to the render depth left (all of it at the top of the request) and the
     * active stylesheet; content the parser refuses comes back as given.
     */
    private String hooksPass(String content, BiFunction<BlockHooks, String, String> work) {
        return ScopeAccess.run(() -> {
            int left = pipeline.maxDepth() - ScopeAccess.currentImpl().renderDepth();
            try {
                return work.apply(hooks.withMaxDepth(Math.max(1, left)), stylesheet.get());
            } catch (BlockParseException e) {
                LOG.warnf(
                        "the block parser stopped in the block-hooks pass (%s); the content is left as stored",
                        e.getMessage());
                return content;
            }
        });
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
