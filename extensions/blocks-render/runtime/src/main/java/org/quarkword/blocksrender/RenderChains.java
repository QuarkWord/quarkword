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
     * {@code get_the_password_form(post)} in its classic markup: posting to the request's {@code wp_login_url()}, with
     * the post's permalink to come back to and the invalid-password notice when the request came back from a wrong
     * password for it, both as the {@link MainQueryView} answers them.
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
