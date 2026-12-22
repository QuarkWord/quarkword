package org.quarkword.theme;

import io.quarkus.arc.Arc;
import io.quarkus.arc.ArcContainer;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.List;
import java.util.Optional;
import org.quarkword.blocksrender.BlockRenders;
import org.quarkword.blocksrender.RenderChains;
import org.quarkword.front.FrontRequest;
import org.quarkword.front.Viewer;
import org.quarkword.posts.PostSnapshot;
import org.quarkword.theme.runtime.EmptyTemplateAlert;
import org.quarkword.theme.runtime.SkipLink;

/**
 * WordPress's {@code get_the_block_template_html}: the markup the block canvas prints for a resolved block template.
 *
 * <p>The template's content (for an empty template shown to a logged-in viewer, WordPress's empty-template alert, with
 * the {@code wp-empty-template-alert} style queued) goes through WordPress's steps, in order:
 * <ol>
 *   <li>{@code $wp_embed->run_shortcode} and {@code $wp_embed->autoembed};
 *   <li>{@code shortcode_unautop} and {@code do_shortcode}, so a shortcode written in the template's own text expands
 *       before the blocks render;
 *   <li>{@code do_blocks}, inside the main loop of the shown post (WordPress's {@code the_post()}) when the request is
 *       singular, its main query holds exactly one post and the template's id is the active theme's
 *       ({@code {stylesheet}//\u2026});
 *   <li>{@code wptexturize}, {@code convert_smilies} and {@code wp_filter_content_tags} in the {@code template} context
 *       ({@link RenderChains#templateText});
 *   <li>{@code ]]>} written {@code ]]&gt;};
 *   <li>the result wrapped in {@code <div class="wp-site-blocks">}, even when it is only white space;
 *   <li>the skip link: the first {@code main} inside the wrapper gets {@code id="wp--skip-link--target"} when it has no
 *       id or an empty one, and a link to it is put right before the wrapper.
 * </ol>
 *
 * A content WordPress takes as empty ({@code ""} or {@code "0"}) prints nothing for a visitor and
 * {@code <h1>No matching template found</h1>} for a logged-in viewer, with no wrapper and no skip link. The
 * {@code wp-block-template-skip-link} style is not queued here: whether the page's template has content is a fact of
 * the page, which the page's style queue reads. Nothing is kept between calls.
 */
@ApplicationScoped
public class BlockTemplateHtml {

    /** What a logged-in viewer sees for a canvas with no template content. */
    static final String NO_TEMPLATE = "<h1>No matching template found</h1>";

    private static final String WRAPPER_OPEN = "<div class=\"wp-site-blocks\">";
    private static final String WRAPPER_CLOSE = "</div>";

    @Inject
    RenderChains chains;

    @Inject
    BlockRenders renders;

    @Inject
    ThemeRegistry registry;

    @Inject
    EmptyTemplateAlert alert;

    /**
     * The canvas markup of {@code block} for {@code request} and {@code viewer} (a visitor when {@code null}): for an
     * empty template shown to a logged-in viewer ({@link ResolvedTemplate.Block#emptyAlert()}), WordPress's alert in
     * place of the content and the {@value EmptyTemplateAlert#STYLE} style queued; a content WordPress takes as empty
     * gives {@link #noTemplate}; anything else goes through the steps of the class description.
     */
    public String html(ResolvedTemplate.Block block, FrontRequest request, Viewer viewer) {
        Viewer shown = viewer == null ? Viewer.anonymous() : viewer;
        String content;
        if (block.emptyAlert()) {
            content = alert.markup(block.template(), globalPost(request), shown);
            queueAlertStyle();
        } else {
            content = block.content() == null ? "" : block.content();
        }
        if (content.isEmpty() || content.equals("0")) {
            return noTemplate(shown);
        }
        String html = chains.runEmbedShortcode(content);
        html = chains.autoembed(html);
        html = chains.expandShortcodes(html);
        html = doBlocks(html, block.template(), request);
        html = chains.templateText(html);
        html = html.replace("]]>", "]]&gt;");
        String wrapped = new StringBuilder(html.length() + WRAPPER_OPEN.length() + WRAPPER_CLOSE.length())
                .append(WRAPPER_OPEN)
                .append(html)
                .append(WRAPPER_CLOSE)
                .toString();
        return SkipLink.insert(wrapped);
    }

    /**
     * Whether {@link #html} renders the blocks of {@code block} inside the main loop of the request's shown post
     * (WordPress's {@code the_post()} before {@code do_blocks}): the request is singular, its main query holds exactly
     * one post and the template's id is the active theme's.
     */
    public boolean inTheLoop(ResolvedTemplate.Block block, FrontRequest request) {
        return block != null && loopPost(block.template(), request).isPresent();
    }

    /**
     * The canvas with no template content: {@code ""} for a visitor, {@code <h1>No matching template found</h1>} for a
     * logged-in viewer.
     */
    public String noTemplate(Viewer viewer) {
        return viewer != null && viewer.user().isPresent() ? NO_TEMPLATE : "";
    }

    /** {@code do_blocks}, inside the main loop of the shown post when WordPress runs it there. */
    private String doBlocks(String html, BlockTemplate template, FrontRequest request) {
        Optional<PostSnapshot> post = loopPost(template, request);
        if (post.isEmpty()) {
            return renders.doBlocks(html);
        }
        return renders.withLoopPost(post.get().renderPost(), () -> renders.doBlocks(html));
    }

    /**
     * The post WordPress's template pass sets up with {@code the_post()}: the shown post of a singular request whose
     * main query holds exactly one post, when the template's id is the active theme's.
     */
    private Optional<PostSnapshot> loopPost(BlockTemplate template, FrontRequest request) {
        if (request == null || !request.flags().singular()) {
            return Optional.empty();
        }
        List<PostSnapshot> posts = request.posts().posts();
        if (posts.size() != 1) {
            return Optional.empty();
        }
        String id = template.id() == null ? "" : template.id();
        if (!id.startsWith(registry.active().theme().stylesheet() + "//")) {
            return Optional.empty();
        }
        return Optional.of(request.shownPost().orElse(posts.get(0)));
    }

    /** WordPress's global post when the template loader runs: the shown post, else the main query's first post. */
    private static Optional<PostSnapshot> globalPost(FrontRequest request) {
        if (request == null) {
            return Optional.empty();
        }
        if (request.shownPost().isPresent()) {
            return request.shownPost();
        }
        List<PostSnapshot> posts = request.posts().posts();
        return posts.isEmpty() ? Optional.empty() : Optional.of(posts.get(0));
    }

    /** Queues the alert's style in the request's render scope; outside a request there is no page to queue it for. */
    private void queueAlertStyle() {
        ArcContainer container = Arc.container();
        if (container == null || !container.requestContext().isActive()) {
            return;
        }
        renders.scope().assets().enqueueStyle(EmptyTemplateAlert.STYLE);
    }
}
