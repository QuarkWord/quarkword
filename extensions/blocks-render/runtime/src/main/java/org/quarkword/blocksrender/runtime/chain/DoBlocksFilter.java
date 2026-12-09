package org.quarkword.blocksrender.runtime.chain;

import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.Objects;
import org.jboss.logging.Logger;
import org.quarkword.blocksrender.runtime.ContentPass;
import org.quarkword.blocksrender.runtime.Pipeline;
import org.quarkword.core.ContentFilter;
import org.quarkword.core.RenderContext;
import org.quarkword.core.WordPressPriority;
import org.quarkword.lib.wpblocks.BlockParseException;
import org.quarkword.lib.wpblocks.WpBlocks;

/**
 * WordPress's {@code do_blocks} on {@code the_content}, priority 9: the content's blocks rendered through the
 * {@link Pipeline} for the context's post, then the wpautop guard. When the input holds a block delimiter
 * ({@code has_blocks}, a substring test on the input as it arrived, after the block-hooks pass), {@code wpautop} is
 * removed for the rest of this pass and, as WordPress's restoring hook does, re-added at the end of priority 10 for
 * the rest of the request ({@link ContentPass}). The decision is taken after the blocks have rendered, so a chain run
 * nested inside a renderer keeps its own. Content the parser refuses (nested beyond its depth, or more blocks than
 * it accepts; WordPress's parser has no such limits) is passed on as stored, with a warning; the guard still applies.
 * While the blocks render, {@link ContentPass#inTheContent()} holds.
 */
@ApplicationScoped
@Priority(WordPressPriority.BASE - WordPressPriority.SUB_ORDERS * 9 - 0)
public class DoBlocksFilter implements ContentFilter {

    private static final Logger LOG = Logger.getLogger(DoBlocksFilter.class);

    private final Pipeline pipeline;

    @Inject
    public DoBlocksFilter(Pipeline pipeline) {
        this.pipeline = Objects.requireNonNull(pipeline, "pipeline");
    }

    @Override
    public String apply(String html, RenderContext ctx) {
        Objects.requireNonNull(html, "html");
        Objects.requireNonNull(ctx, "ctx");
        ContentPass pass = ContentPass.current();
        String rendered;
        try {
            rendered = ContentPass.inTheContent(() -> pipeline.doBlocks(html, ctx));
        } catch (BlockParseException e) {
            LOG.warnf("the block parser stopped in do_blocks (%s); the content is left as stored", e.getMessage());
            rendered = html;
        }
        if (WpBlocks.hasBlocks(html)) {
            pass.skipAutop(true);
            pass.moveAutop();
        }
        return rendered;
    }
}
