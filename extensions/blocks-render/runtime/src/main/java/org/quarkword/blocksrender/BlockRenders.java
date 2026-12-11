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
     * Runs {@code work} as one loop item of the main query, WordPress's {@code the_post()}:
     * {@code withLoopPost(post, LoopItem.mainLoop(), work)}.
     */
    <T> T withLoopPost(RenderPost post, Supplier<T> work);

    /**
     * Runs {@code work} as one loop item set up by the query {@code item} describes, WordPress's {@code the_post()}:
     * {@code post} is the scope's current post (the global post that post-title and post-time-to-read read) and
     * {@link RenderScope#inTheLoop()} answers {@code item.inTheLoop()} for the duration, both restored afterwards,
     * whatever happens. The post data ({@code get_the_content()} without a post, the page links) is set to
     * {@code post} with the page and {@code more} flag {@code item} gives, and stays so when the item ends, as
     * WordPress's globals do, until the next item, {@link #resetPostData()} or {@link #setupPostData}. Pair it with
     * {@link #renderInner} given the post's {@code postId}, so the global post and the context agree, as WordPress
     * keeps them.
     */
    <T> T withLoopPost(RenderPost post, LoopItem item, Supplier<T> work);

    /**
     * WordPress's {@code wp_reset_postdata()}, as a post loop calls it when it ends: the post data becomes the main
     * query's current post with the main query's flags. That post is the post of the innermost running item that moves
     * the main query ({@link LoopItem#movesMainQuery()}: a main-loop item, or an inherit item outside the main loop;
     * never an item of the clone an inherit loop runs inside the main loop), else the main query's first post
     * ({@link MainQuery#globalPost()}); without one (a REST render, a query that found nothing) the post data is left
     * as the last item set it. The current post is not changed: WordPress restores its global post around every block,
     * so a block after the loop still reads the item's own post, while {@code get_the_content()} without a post shows
     * the post data's content.
     */
    void resetPostData();

    /**
     * WordPress's global {@code setup_postdata(previous)}, as latest-posts restores the post it found after its list:
     * the post data becomes {@code previous} with the main query's flags. The current post is not changed.
     */
    void setupPostData(RenderPost previous);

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
