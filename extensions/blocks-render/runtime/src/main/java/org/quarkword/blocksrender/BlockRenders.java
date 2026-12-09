package org.quarkword.blocksrender;

import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.List;
import java.util.function.Supplier;
import org.quarkword.blocks.BlockInstance;
import org.quarkword.core.RenderPost;
import org.quarkword.lib.wpblocks.Block;

/**
 * Rendering blocks from a renderer, as WordPress's core renderers do: {@code new WP_Block(parsed, context)->render()},
 * the inner blocks of a block rendered again with a context of the renderer's choosing, and one loop item with its
 * post as the current post. Everything runs through the one render pipeline, in the request's render scope (outside a
 * request, in a fresh one for the outermost call), and every block render counts against the request's one render
 * depth: a render asked for at the limit ({@code quarkword.blocks-render.max-depth}) gives {@code ""}, so a post
 * that reaches itself through renderers stops instead of overflowing the stack.
 */
public interface BlockRenders {

    /**
     * WordPress's {@code new WP_Block(parsed, availableContext)}: {@code parsed} as given, with exactly this available
     * context (copied) and the context its type uses taken from it. Its render runs no {@code pre_render_block},
     * {@code render_block_data} or {@code render_block_context} filter for the block itself; its inner blocks get them,
     * and the output filters run as for any block. Render it with {@link BlockInstance#render()}.
     */
    BlockInstance instance(Block parsed, ObjectNode availableContext);

    /** {@code instance(parsed, availableContext).render(dynamic)}. */
    String render(Block parsed, ObjectNode availableContext, boolean dynamic);

    /**
     * The inner blocks of {@code block} rendered in place again, as post-template and term-template render one item:
     * a {@code core/null} copy of the block's parsed block (its saved markup and inner blocks, no renderer), not
     * dynamic, with an <em>empty</em> available context, while {@code contextOverrides} ({@code postId} and
     * {@code postType} per item, or {@code termId} and {@code taxonomy}) are put into the context of every block
     * rendered meanwhile, before the context filter beans run, whether its type uses the keys or not. The context the
     * block and its ancestors provide ({@code queryId}, {@code query}) is not passed on, as in WordPress; a loop nested
     * in an item puts its overrides over the outer ones.
     *
     * @throws IllegalArgumentException for an instance this pipeline did not make
     */
    String renderInner(BlockInstance block, ObjectNode contextOverrides);

    /**
     * WordPress's {@code parse_blocks} as the pipeline parses: the parser's limits, with the request's render depth
     * left as the nesting cap inside a render, and the {@code 0} text chunks WordPress's parser drops dropped. Use it
     * for content a renderer parses itself before rendering its blocks with {@link #instance}. Inside a render, content
     * the parser refuses gives no blocks (with the depth warning).
     *
     * @throws org.quarkword.lib.wpblocks.BlockParseException when the parser refuses the content outside a render
     */
    List<Block> parseBlocks(String content);

    /**
     * Runs {@code work} as one loop item, WordPress's {@code the_post()}: {@code post} is the scope's current post (the
     * global post that post-title and post-content read) and the scope is in the loop for the duration; both are
     * restored afterwards, whatever happens. Pair it with {@link #renderInner} given the post's {@code postId}, so the
     * global post and the context agree, as WordPress keeps them.
     */
    <T> T withLoopPost(RenderPost post, Supplier<T> work);

    /**
     * The render scope of the running request, the one every render of this request shares (WordPress's per-request
     * statics and globals): the request's scope inside a request context, else the scope of the outermost render or
     * {@code ScopeAccess.run} this call is nested in. Renderers, block filters and shortcode handlers reach the
     * request's state through it.
     *
     * @throws IllegalStateException outside a request context and outside any render
     */
    RenderScope scope();
}
