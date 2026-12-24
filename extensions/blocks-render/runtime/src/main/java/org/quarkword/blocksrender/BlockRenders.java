package org.quarkword.blocksrender;

import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;
import org.quarkword.blocks.BlockInstance;
import org.quarkword.core.RenderPost;
import org.quarkword.lib.wpblocks.Block;
import org.quarkword.posts.PostSnapshot;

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
     * WordPress's {@code do_blocks(content)} as a renderer calls it on content it read (a synced pattern, a pattern, a
     * template part): the content parsed as {@link #parseBlocks} parses it, each top-level block (free text between
     * blocks included) rendered for the scope's current post, and the outputs joined, nothing trimmed and nothing
     * added. It runs no content filter and does not change the current post or the post data. Called inside a render,
     * it takes its levels of the request's render depth as any re-entry does, and gives {@code ""} past the limit.
     * Content the parser refuses renders as {@code ""}, inside a render or not, with a warning.
     */
    String doBlocks(String content);

    /**
     * The block-hooks pass WordPress runs over a post's content before rendering it
     * ({@code apply_block_hooks_to_content_from_post_object(content, post)}), as core/block and navigation run it,
     * with the active stylesheet as the theme of every template part without one: the content wrapped in a block
     * standing for the post ({@code core/block} for a {@code wp_block}, {@code core/navigation} for a
     * {@code wp_navigation}, {@code core/post-content} for anything else, a {@code wp_template_part} included) that
     * carries the post's {@code _wp_ignored_hooked_blocks} meta, the hooked blocks inserted, nothing inserted before
     * or after a block of the wrapper's type, the wrapper taken off. Only {@code post}'s type and meta are read.
     * Content the parser refuses (beyond the render depth left, inside a render) comes back as given.
     */
    String applyBlockHooks(String content, PostSnapshot post);

    /**
     * The block-hooks pass WordPress runs over a template part's content when it reads the part: a database part
     * ({@code get_block_template}, with {@code part} its post) or a theme's file part
     * ({@code get_block_file_template}, with no post, over {@link TemplatePartFiles.FilePart#content()}). The content
     * is wrapped in a {@code core/template-part} carrying the part's {@code _wp_ignored_hooked_blocks} meta (none
     * without a post), the hooked blocks are inserted, every anchor block gets the hooked types it has written into
     * its {@code metadata.ignoredHookedBlocks}, and the wrapper is taken off as WordPress takes it off. Content without
     * a block delimiter is left as it is. Nothing is held back before or after a {@code core/template-part}: a type
     * hooked there also lands around the wrapper, whose delimiters then stay in the content, as in WordPress. Only the
     * part's meta is read. Content the parser refuses comes back as given.
     */
    String applyBlockHooksToTemplatePart(String content, Optional<PostSnapshot> part);

    /**
     * The block-hooks pass WordPress runs over a block template's content when {@code get_block_templates} reads it: a
     * database template ({@code template} its post) or a theme's template file (no post). No wrapper stands for the
     * template, the hooked blocks are inserted, every anchor block gets the hooked types it has written into its
     * {@code metadata.ignoredHookedBlocks}, and every template part without a {@code theme} gets the active stylesheet.
     * The post's {@code _wp_ignored_hooked_blocks} meta changes nothing, as in WordPress, where no wrapper carries it.
     * Content the parser refuses (beyond the render depth left, inside a render) comes back as given.
     */
    String applyBlockHooksToTemplate(String content, Optional<PostSnapshot> template);

    /**
     * The block-hooks pass WordPress's pattern registry runs over a registered pattern's content when the pattern is
     * read: no post and no wrapper, the hooked blocks inserted, the active stylesheet as the theme of every template
     * part without one, and every anchor block's hooked types written into its {@code metadata.ignoredHookedBlocks};
     * the attributes are written as WordPress writes those it decoded itself (an empty object as {@code []}).
     * Content the parser refuses (beyond the render depth left, inside a render) comes back as given.
     */
    String applyBlockHooksToPattern(String content);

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
     * Whether the request may still start a render from inside a running render: false once it has used its render
     * budget ({@code quarkword.blocks-render.max-blocks} block renders, or {@code quarkword.blocks-render.max-output}
     * characters written by renders started from inside a render), with the request's one warning. Past it every such
     * render gives {@code ""}, so a synced pattern or a post content block, whose stored content renders that way,
     * writes {@code ""}; a renderer that writes a wrapper around stored content it renders (a template part, a
     * navigation's menu) asks first and writes {@code ""} itself, wrapper and all.
     */
    boolean withinRenderBudget();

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
