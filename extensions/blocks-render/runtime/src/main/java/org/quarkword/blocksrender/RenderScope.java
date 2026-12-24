package org.quarkword.blocksrender;

import java.util.Collection;
import java.util.Optional;
import java.util.function.Supplier;
import org.quarkword.core.PostId;
import org.quarkword.core.RenderContext;
import org.quarkword.core.RenderPost;
import org.quarkword.lib.wpblocks.Block;
import org.quarkword.lib.wpstyleengine.StyleStores;
import org.quarkword.posts.PostSnapshot;

/**
 * The state WordPress keeps for one PHP request while it renders: the id counters, the style stores, the collected
 * assets and the current post. One scope lives for one HTTP request (it is a request-scoped bean), shared by every
 * post rendered in that request, as WordPress's statics are. Outside a request, {@code ScopeAccess.run} gives the
 * outermost call a fresh scope. Not thread-safe beyond what the request context gives.
 *
 * <p>Everything WordPress keeps in a static or a global for the length of one PHP request lives here, never in a
 * static field or an application-scoped bean: two requests rendering at the same moment, on one site or two, never see
 * each other's ids, guards, caches or interactivity state.
 */
public interface RenderScope {

    /**
     * WordPress's {@code wp_unique_id}: {@code prefix} followed by the next value of the one counter every prefix
     * shares, starting at 1.
     */
    String uniqueId(String prefix);

    /**
     * WordPress's {@code wp_unique_prefixed_id}: {@code prefix} followed by the next value of that prefix's own
     * counter, starting at 1.
     */
    String uniquePrefixedId(String prefix);

    /** The next gallery instance number, starting at 1: the counter the gallery shortcode keeps per request. */
    int nextGalleryInstance();

    /** The request's content-media bookkeeping (image counts and the one high-priority slot). */
    ContentMedia contentMedia();

    /** The request's style stores, one set per scope. */
    StyleStores styleStores();

    /** The request's collected assets: generated CSS and enqueued handles, in order. */
    AssetCollector assets();

    /**
     * WordPress's global {@code $post} as the rendering sees it: the post a render or a loop set, else the main query's
     * global post ({@link MainQuery#globalPost()}, the post {@code wp()} leaves for a front-end page); empty when
     * neither is set (a REST render outside a post).
     */
    Optional<RenderPost> currentPost();

    /**
     * Runs {@code work} with {@code post} as the current post and restores the previous one afterwards, whatever
     * happens.
     */
    <T> T withPost(Optional<RenderPost> post, Supplier<T> work);

    /** The block whose render callback is running, WordPress's {@code $block_to_render}; empty between blocks. */
    Optional<Block> blockToRender();

    /** Whether unminified assets are wanted ({@code SCRIPT_DEBUG}): {@code quarkword.blocks-render.script-debug}. */
    boolean scriptDebug();

    /**
     * The one instance of {@code type} this scope holds, created by {@code create} on the first call and returned as
     * is afterwards: the place for the state WordPress keeps in a static for one request (a settings snapshot, a
     * dedupe set, collected SVG filters). A fresh scope starts with no instances. Same-thread, as the scope is.
     */
    <T> T slot(Class<T> type, Supplier<T> create);

    /**
     * The render context of the request's outer render: the first context a render or a chain step of this request was
     * given (the page's {@code the_content}, a REST field, a template's {@code do_blocks}); the contexts the shared
     * chains derive for loop items never replace it. Only its site, scheme, host and post-password verdicts (the
     * visitor's cookie, or a REST request's {@code password} parameter) are the request's: its post and main-loop flag
     * are those of that first render, so a renderer takes the post it renders from its own block context and
     * {@link #currentPost()}. Before any render, a context for the request's current site with nothing else known: no
     * post, not secure, no password given.
     */
    RenderContext renderContext();

    /**
     * Notes {@code ctx} as a render context of this request, as a render or a chain step of the request notes its own:
     * the first context noted is the request's outer render context ({@link #renderContext()}), and once one says the
     * request is secure, the rest of the request renders secure. A page notes its context this way before its blocks
     * render.
     */
    void noteRenderContext(RenderContext ctx);

    /**
     * WordPress's {@code do_action('get_header')} for the request: the page's header has started, so the images and
     * iframes given their loading attributes before the main query's loop starts are taken as in the viewport, as
     * WordPress takes them on a classic theme's page between {@code get_header} and the loop. Calling it again changes
     * nothing.
     */
    void startHeader();

    /** Whether the page's header has started ({@link #startHeader()}) in this request. */
    boolean headerStarted();

    /**
     * WordPress's {@code do_action('get_footer')} for the request: the page's footer has started, so the images and
     * iframes given their loading attributes from now on outside the main query's loop are no longer taken as in the
     * viewport because the header has started, as WordPress stops taking them so once {@code get_footer} has run (a
     * page whose template runs no loop included). Calling it again changes nothing.
     */
    void startFooter();

    /** Whether the page's footer has started ({@link #startFooter()}) in this request. */
    boolean footerStarted();

    /**
     * Whether the loop of the request's main query has started: a loop item that moves the main query
     * ({@link LoopItem#movesMainQuery()}) has run in this request (WordPress's {@code $wp_query->before_loop} is then
     * false for the rest of the request).
     */
    boolean mainLoopStarted();

    /**
     * WordPress's {@code in_the_loop()}: the {@link LoopItem#inTheLoop()} of the innermost running loop item, false
     * outside any.
     */
    boolean inTheLoop();

    /** The innermost running loop item ({@code BlockRenders.withLoopPost}); empty outside any loop. */
    Optional<LoopItem> loopItem();

    /**
     * The post WordPress's post data globals hold, the one {@code setup_postdata} last set up (and with it
     * {@code $authordata}): the post of the last loop item ({@code BlockRenders.withLoopPost}), which stays set up when
     * the item ends, or the post {@code BlockRenders.resetPostData} or {@code BlockRenders.setupPostData} set up; empty
     * until one of them runs in the request. Unlike {@link #currentPost()} it is not restored when a block or an item
     * ends. Read-only.
     */
    Optional<RenderPost> postDataPost();

    /**
     * PHP's {@code uniqid(prefix)} in shape: {@code prefix} followed by 13 lower-case hexadecimal digits, eight of the
     * seconds and five of the microseconds of a time. The first call reads the clock; each later call of the request
     * takes the next microsecond, so the ids of a request never repeat and rise in order. A value another request has
     * taken is passed over (the next free microsecond is taken), so two requests never share one, as PHP's
     * {@code uniqid} never repeats within its process; across requests this is stricter than WordPress, whose separate
     * PHP processes can share a value. A value is therefore the later of the clock and the next above every value
     * already taken in the application, so a clock set earlier than a value already taken (a test's pinned clock)
     * gives values from that later point. The value depends on the clock, as WordPress's does, so parity compares its
     * shape.
     */
    String uniqid(String prefix);

    /**
     * WordPress's static seen-id guards (the post-content ids, the synced-pattern refs, the pattern slugs, the template
     * part ids, the navigation names, a latest-posts list's posts): runs {@code work} with {@code key} marked for
     * {@code kind} and returns its result, or returns empty without running it while {@code key} is already marked for
     * {@code kind} by a render this one is nested in. The mark is removed when {@code work} ends, whatever happens, so
     * siblings render again; a renderer prints {@code ""} for the empty answer.
     */
    <T> Optional<T> guarded(String kind, String key, Supplier<T> work);

    /**
     * The post {@code id} of the current site as {@code Posts.find} gives it to the current viewer (a visitor, a user,
     * or the system identity, each kept apart), read once per request and shared by every block of the request
     * (WordPress's per-request object cache); empty when there is none or the viewer may not read it (the refusal
     * is not an error here). As WordPress's
     * {@code clean_post_cache} does, a save, trash, restore, deletion or new parent of the post in this request, and a
     * render's own write to its meta (the embed cache), forget the read, so the next call reads the database again.
     */
    Optional<PostSnapshot> post(PostId id);

    /**
     * WordPress's post cache priming for a list of posts ({@code _prime_post_caches}, as a query's posts are primed):
     * the posts {@code ids} names that {@link #post} has not read yet for the current viewer are read together, each as
     * {@link #post} would read it (the same read rule: a post the viewer may not read, or a missing one, is absent), so
     * that later {@link #post} calls for them read nothing. Ids already read are not read again.
     */
    void primePosts(Collection<PostId> ids);

    /**
     * WordPress's global main query for this request, as the application's {@link MainQueryView} answers it: the front
     * end's for its pages, empty in a REST render or outside a request (WordPress's REST main query is empty). Read
     * once the view has one, then kept for the request.
     */
    Optional<MainQuery> mainQuery();

    /**
     * The request's {@code wp_interactivity_state} and {@code wp_interactivity_config}. Renderers add to them; nothing
     * prints them until the interactivity module does.
     */
    InteractivityData interactivity();
}
