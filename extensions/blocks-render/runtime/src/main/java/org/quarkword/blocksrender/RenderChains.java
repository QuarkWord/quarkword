package org.quarkword.blocksrender;

import java.util.Objects;
import java.util.Optional;
import java.util.OptionalInt;
import org.quarkword.posts.PostSnapshot;

/**
 * WordPress's post template functions as the core renderers call them for a post of a loop or a context: the title
 * with its front-end prefixes, the password check and form, {@code the_content}, {@code the_excerpt}, and the block
 * content filters some blocks apply to a post's raw content. Each runs the application's chain beans
 * ({@code TitleFilter}, {@code ContentFilter}, {@code GetExcerptFilter}, {@code ExcerptFilter}) as the page's own
 * chains do, in the request's render scope. The password verdicts are the request's: those of its outer render context
 * ({@link RenderScope#renderContext()}), which come from the visitor's post-password cookie, or in a REST request also
 * from its {@code password} parameter; a request with neither gives no password.
 */
public interface RenderChains {

    /**
     * The {@code excerpt_length} and {@code excerpt_more} a renderer sets for one {@code get_the_excerpt} call, as
     * post-excerpt (101 words at {@code PHP_INT_MAX}, and an empty more when it prints its own more link) and
     * latest-posts (its length at priority 20) add them. QuarkWord has no {@code excerpt_length} or
     * {@code excerpt_more} filter beans, so a given value is the one used; an empty one keeps WordPress's default
     * (55 words, {@code " [&hellip;]"}).
     */
    record ExcerptOverrides(OptionalInt length, Optional<String> more) {

        /** No override. */
        public static final ExcerptOverrides NONE = new ExcerptOverrides(OptionalInt.empty(), Optional.empty());

        public ExcerptOverrides {
            Objects.requireNonNull(length, "length");
            Objects.requireNonNull(more, "more");
        }
    }

    /**
     * {@code generate_postdata}'s page state for a post, as the request's main query sets it up.
     *
     * @param page the content page to show: the main query's {@code page} (at least 1) for a post the main loop sets
     *     up (its global post or one of its posts), else 1; not clamped to {@code pages}. For the post data of an item
     *     of a secondary query ({@link #contentState()}), that query's page
     * @param pages the number of content pages ({@code ContentPages.count})
     * @param more whether the post is shown in full: the main query's queried object is the post and the main query's
     *     {@code is_page} or {@code is_single} holds, or the post has more than one page and {@code page} is above 1
     *     (for a secondary query's item, only the second rule)
     * @param multipage whether the post has more than one page
     */
    record ContentState(int page, int pages, boolean more, boolean multipage) {}

    /**
     * {@link ContentState} of {@code post} as the request's main query sets it up ({@code generate_postdata} of the
     * main query, which {@code get_the_content} uses when it is given a post), wherever it is called.
     */
    ContentState contentState(PostSnapshot post);

    /**
     * The {@link ContentState} of the post data, the globals {@code get_the_content()} without a post reads: of the
     * post the last loop item set up ({@code BlockRenders.withLoopPost} with a {@link LoopItem}), with that item's
     * flags, or the post {@link BlockRenders#resetPostData} or {@link BlockRenders#setupPostData} set up, with the main
     * query's; before any of them, of the global post ({@link RenderScope#currentPost()}) with the main query's. An
     * item of a secondary query shows page 1 and is not shown in full unless that page is past the first. Empty when
     * there is no such post or the viewer may not read it.
     */
    Optional<ContentState> contentState();

    /**
     * {@code get_the_content()} for {@code post} with its {@link ContentState}: the password form
     * ({@link #passwordForm}) while {@link #passwordRequired} holds, else the content page as
     * {@code ContentPages.shown} gives it with WordPress's default more-link text,
     * {@code <span aria-label="Continue reading %s">(more&hellip;)</span>} where {@code %s} is
     * {@code the_title_attribute} of the post: {@link #title} (with its {@code Protected: } or {@code Private: }
     * prefix), tags stripped, attribute-escaped, or nothing for an empty title. The more link goes to the post's
     * permalink. No content filter runs.
     */
    String getTheContent(PostSnapshot post);

    /**
     * {@code get_the_content()} without a post, as post-content and post-time-to-read call it: the content page of
     * the post data's post in its state ({@link #contentState()}), with the global post
     * ({@link RenderScope#currentPost()}) giving the rest: the password check and form, the {@code more-<id>} anchor,
     * the more link's address and its label. The two are one post except after a post loop nested in a loop item,
     * where WordPress shows the content of the main query's current post inside the outer item
     * ({@link BlockRenders#resetPostData}). When the post data's post is another post whose password is required and
     * not given, its own password form is the answer, as its own page shows it; WordPress shows its content there,
     * since it checks the global post's password only. {@code ""} without a global post the viewer may read.
     */
    String getTheContent();

    /**
     * {@code wp_link_pages(['echo' => 0])} with WordPress's defaults for {@code post} in its {@link ContentState}:
     * {@code ""} unless the post has several pages; else {@code <p class="post-nav-links">Pages:}, then for each page a
     * space and either {@code <span class="post-page-numbers current" aria-current="page">n</span>} (the shown page,
     * when the post is shown in full or past its first page) or {@code <a href="\u2026" class="post-page-numbers">n</a>},
     * then {@code </p>}. Each address is the page's link ({@code LinkBuilder.postPage}), with WordPress's preview
     * arguments in a preview ({@code preview_id} and {@code preview_nonce} from the request's query for a post that is
     * not a draft, when both are set, then {@code preview=true}, for a viewable post type), escaped as
     * {@code esc_url} escapes it.
     */
    String linkPages(PostSnapshot post);

    /**
     * {@code wp_link_pages(['echo' => 0])} without a post: the pages and the shown page of the post data
     * ({@link #contentState()}), each address one of the global post's pages, as {@link #getTheContent()} pairs them.
     * {@code ""} without a global post the viewer may read.
     */
    String linkPages();

    /**
     * {@code apply_filters('the_content', text)} for the scope's current post, in the scope's loop state: no post is
     * pushed, no password form replaces the text, and nothing is replaced afterwards ({@code ]]>} stays). Its media are
     * in the main query's loop when the request's outer render context says so or a loop item of the main query is
     * running ({@link RenderScope#inTheLoop()}), as an inherit query loop on a list page runs the main query's loop.
     */
    String contentFilters(String text);

    /**
     * WordPress's {@code wptexturize} over {@code text}, as the content chain's own step does it (the registered
     * shortcodes' tags are left alone), for any text a page prints through it (the document title's parts). It reads no
     * render context, so it answers the same inside and outside a request.
     */
    String texturize(String text);

    /**
     * The {@code the_title} filters ({@code TitleFilter} chain) over {@code text} for {@code post}, without the
     * {@code Protected: } or {@code Private: } prefix, as adjacent post links filter a title.
     */
    String filterTitle(String text, PostSnapshot post);

    /**
     * {@code term_description()}'s display filters over a term's stored {@code description}: the
     * {@code TermDescriptionFilter} chain (WordPress's {@code wptexturize}, {@code convert_chars}, {@code wpautop} and
     * {@code shortcode_unautop}, in that order), with the request's render context.
     */
    String termDescription(String description);

    /**
     * The filters {@code single_term_title} runs over a term's stored {@code name} for an archive title: for a category
     * ({@code single_cat_title}) and a tag ({@code single_tag_title}) {@code wptexturize} (the content's, which leaves
     * the registered shortcodes' tags alone) then {@code strip_tags}; for any other taxonomy ({@code single_term_title})
     * none.
     */
    String termTitle(String name, String taxonomy);

    /**
     * {@code get_the_title} on the front end, then the {@code the_title} filters: {@code Protected: } before the title
     * of a post with a password (whatever the visitor's cookie), else {@code Private: } before that of a private post,
     * then the {@code TitleFilter} chain over the prefixed text.
     */
    String title(PostSnapshot post);

    /**
     * {@code post_password_required(post)} for this request: the post has a password and the request's outer render
     * context does not say the visitor gave it (by the post-password cookie, or a REST request's {@code password}
     * parameter). Each post is judged on its own, so posts sharing a password unlock together, as in WordPress.
     */
    boolean passwordRequired(PostSnapshot post);

    /**
     * {@code get_the_password_form(post)}: posting to the request's {@code wp_login_url()}, with the post's permalink to
     * come back to and the invalid-password notice when the request came back from a wrong password for it, both as
     * the {@link MainQueryView} answers them. Under a block theme ({@link ThemeSupports#blockTheme()}) the submit button
     * is wrapped as a button block and the {@code wp-block-button} stylesheet is queued, when it is registered.
     */
    String passwordForm(PostSnapshot post);

    /**
     * {@code the_content()} for {@code post} as one loop item: the post is the current post and the scope is in the
     * loop while the {@code ContentFilter} chain runs over the post's content (the password form while
     * {@link #passwordRequired} holds), for a render context of the post that keeps the outer request's site, scheme,
     * host and verdicts; then {@code ]]>} is written {@code ]]&gt;}. The whole stored content is used: the more tag and
     * page splits are the main query's to decide.
     */
    String content(PostSnapshot post);

    /**
     * {@code the_excerpt()} for {@code post} as one loop item: {@code get_the_excerpt} (WordPress's literal
     * {@code There is no excerpt because this is a protected post.} while {@link #passwordRequired} holds, else the
     * {@code GetExcerptFilter} chain over the stored excerpt), then the {@code ExcerptFilter} chain.
     */
    String excerpt(PostSnapshot post);

    /**
     * {@code get_the_excerpt(post)} with {@code overrides}, as post-excerpt and latest-posts call it: WordPress's
     * literal {@code There is no excerpt because this is a protected post.} while {@link #passwordRequired} holds, else
     * the {@code GetExcerptFilter} chain over the stored excerpt (a stored excerpt as it is, an empty one generated
     * from the content, cut to the length and ended with the more text). Not wrapped in a paragraph.
     */
    String getExcerpt(PostSnapshot post, ExcerptOverrides overrides);

    /**
     * {@code $wp_embed->run_shortcode(content)}, as core/block runs it over a synced pattern's content, for the scope's
     * current post: only the {@code [embed]} shortcode is expanded (shortcodes inside HTML tags are left alone), every
     * other shortcode is kept as written. An embed the oEmbed service does not answer becomes a link to its URL. The
     * oEmbed cache changes are written when it ends. Content the shortcode parser refuses is passed on as given.
     */
    String runEmbedShortcode(String content);

    /**
     * {@code $wp_embed->autoembed(content)}, the content chain's own step, for the scope's current post: a URL alone on
     * a line or in a paragraph becomes its embed, an unknown one stays as written. The oEmbed cache changes are
     * written when it ends.
     */
    String autoembed(String content);

    /**
     * {@code do_shortcode(shortcode_unautop(content))} for the scope's current post, each as the content chain's own
     * step does it and nothing else, as navigation runs them over its overlay template part before it parses the part:
     * a shortcode alone in a paragraph loses the paragraph, shortcodes inside HTML comments (block delimiters) are left
     * alone and those in attribute values run, as {@code do_shortcode} runs them. Content the shortcode parser refuses
     * is passed on as given.
     */
    String expandShortcodes(String content);

    /**
     * The text steps WordPress's {@code get_the_block_template_html} runs over a block template once its blocks are
     * rendered, for the scope's current post, each as the content chain's own step does it: {@code wptexturize},
     * {@code convert_smilies} (nothing when the site's {@code use_smilies} option is off) and
     * {@code wp_filter_content_tags(html, 'template')}, in that order. The {@code template} context gives images their
     * {@code srcset} and {@code sizes} only, never {@code loading}, {@code decoding} or {@code fetchpriority}.
     */
    String templateText(String html);

    /**
     * WordPress's {@code _wp_apply_block_content_filters(content, contentTagsContext)}, for the scope's current post:
     * {@code shortcode_unautop}, {@code do_shortcode}, {@code do_blocks}, {@code wptexturize}, {@code convert_smilies},
     * {@code wp_filter_content_tags} in the given context, then {@code autoembed}, each as the content chain's own step
     * does it, and no {@code wpautop}. Content the block parser refuses is passed on as stored, as the content chain's
     * {@code do_blocks} step passes it.
     */
    String blockContentFilters(String content, String contentTagsContext);

    /**
     * {@link #blockContentFilters(String, String)} with WordPress's seen-ids argument, as template-part passes it:
     * empty, with nothing run, while a render this one is nested in holds {@code guardKey} for {@code guardKind}
     * ({@link RenderScope#guarded}); otherwise the filters run with the key held only around their {@code do_blocks}
     * step, so a shortcode rendering the same part is not stopped. A renderer guarding the whole call, as
     * latest-posts does, uses {@link RenderScope#guarded} around the two-argument form instead.
     */
    Optional<String> blockContentFilters(String content, String contentTagsContext, String guardKind, String guardKey);
}
