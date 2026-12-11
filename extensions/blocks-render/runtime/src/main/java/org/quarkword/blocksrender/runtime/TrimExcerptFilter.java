package org.quarkword.blocksrender.runtime;

import io.quarkus.arc.All;
import io.quarkus.arc.InstanceHandle;
import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import org.jboss.logging.Logger;
import org.quarkword.blocksrender.MainQuery;
import org.quarkword.blocksrender.Queried;
import org.quarkword.blocksrender.RenderScope;
import org.quarkword.blocksrender.runtime.chain.ContentTagsFilter;
import org.quarkword.blocksrender.runtime.chain.DoBlocksFilter;
import org.quarkword.core.ContentFilter;
import org.quarkword.core.Filters;
import org.quarkword.core.GetExcerptFilter;
import org.quarkword.core.RenderContext;
import org.quarkword.core.RenderPost;
import org.quarkword.core.SiteId;
import org.quarkword.core.WordPressPriority;
import org.quarkword.lib.wpformatting.ExcerptOptions;
import org.quarkword.lib.wpformatting.Excerpts;
import org.quarkword.lib.wpformatting.FormattingLimitException;
import org.quarkword.posts.ContentPages;

/**
 * WordPress's {@code wp_trim_excerpt} on {@code get_the_excerpt}, priority 10. An excerpt that is not blank after a
 * PHP trim is a manual excerpt and passes unchanged. A blank one is generated from the context's post: its content as
 * {@code get_the_content('')} gives it with the request's main query setting the post up, whatever loop the post comes
 * from (the main query's content page, and the whole page with the more tag written as its {@code <span>} when the
 * post is the main query's queried single post or page, or has several pages and the page is above 1; else, and
 * without a main query, the teaser of the first page, {@link PostTeaser}; no more link either way), the registered shortcodes stripped, the blocks reduced
 * ({@link ExcerptBlocks}), the footnote markers removed, then the {@code the_content} chain without {@code do_blocks}
 * and {@code wp_filter_content_tags}, so block content keeps {@code wpautop}; every {@code ]]>} becomes
 * {@code ]]&gt;}, and the text is trimmed to the context's excerpt length (WordPress's 55 words when none is given)
 * with {@code " [&hellip;]"}. The post is the context's, else the scope's current post, and it is the current post
 * while the excerpt is generated. Without any post a blank excerpt is generated from no content, as WordPress does: it
 * comes out empty, or as the "more" text alone for a negative length. A password-protected post is the caller's
 * business: WordPress's {@code get_the_excerpt()} answers its fixed text before this filter runs, and its REST API
 * hides the rendered excerpt. When the formatting library stops at one of its limits (WordPress has none and runs out
 * of memory), the excerpt is returned as it arrived, with a warning.
 */
@ApplicationScoped
@Priority(WordPressPriority.BASE - WordPressPriority.SUB_ORDERS * 10 - 0)
public class TrimExcerptFilter implements GetExcerptFilter {

    private static final Logger LOG = Logger.getLogger(TrimExcerptFilter.class);

    /** The {@code the_content} beans WordPress removes for the excerpt: {@code do_blocks} and the content tags. */
    private static final Set<String> SKIPPED =
            Set.of(DoBlocksFilter.class.getName(), ContentTagsFilter.class.getName());

    private final List<ContentFilter> content;
    private final ExcerptBlocks blocks;
    private final CoreShortcodes shortcodes;

    @Inject
    public TrimExcerptFilter(
            @All List<InstanceHandle<ContentFilter>> content, ExcerptBlocks blocks, CoreShortcodes shortcodes) {
        this(blocks, shortcodes, Filters.ordered(withoutSkipped(content)));
    }

    /** Over the given {@code the_content} beans, already ordered and without the skipped steps. */
    TrimExcerptFilter(ExcerptBlocks blocks, CoreShortcodes shortcodes, List<ContentFilter> content) {
        this.content = List.copyOf(Objects.requireNonNull(content, "content"));
        this.blocks = Objects.requireNonNull(blocks, "blocks");
        this.shortcodes = Objects.requireNonNull(shortcodes, "shortcodes");
    }

    private static List<InstanceHandle<ContentFilter>> withoutSkipped(List<InstanceHandle<ContentFilter>> handles) {
        List<InstanceHandle<ContentFilter>> kept = new ArrayList<>();
        for (InstanceHandle<ContentFilter> handle : handles) {
            if (!SKIPPED.contains(handle.getBean().getBeanClass().getName())) {
                kept.add(handle);
            }
        }
        return kept;
    }

    @Override
    public String apply(String excerpt, RenderContext ctx) {
        Objects.requireNonNull(excerpt, "excerpt");
        Objects.requireNonNull(ctx, "ctx");
        return ScopeAccess.run(() -> {
            RenderScope scope = ScopeAccess.current();
            SecureRendering.note(ctx);
            Optional<RenderPost> post = ctx.post().isPresent() ? ctx.post() : scope.currentPost();
            String content = post.map(p -> source(p, ctx.site(), scope)).orElse("");
            return scope.withPost(post, () -> {
                try {
                    return Excerpts.trimExcerpt(excerpt, content, options(ctx));
                } catch (FormattingLimitException e) {
                    LOG.warnf("wp_trim_excerpt skipped: %s; the excerpt is passed on as stored", e.getMessage());
                    return excerpt;
                }
            });
        });
    }

    /**
     * {@code get_the_content('', false, post)}: WordPress sets any post up with its main query
     * ({@code generate_postdata}), so the page is the main query's {@code page} (at least 1) and the post is shown in
     * full when it is the queried object of a single post or page view, or when it has several pages and the page is
     * above 1. A post shown in full or past its first page gives that page; otherwise the teaser of the first page.
     */
    private static String source(RenderPost post, SiteId site, RenderScope scope) {
        Optional<MainQuery> found = scope.mainQuery();
        if (found.isPresent()) {
            MainQuery query = found.get();
            int page = Math.max(query.page(), 1);
            boolean more = query.queried().orElse(null) instanceof Queried.Post queried
                    && queried.post().id().equals(post.id())
                    && queried.post().site().equals(site)
                    && (query.is("is_single") || query.is("is_page"));
            if (page > 1 && ContentPages.count(post.content()) > 1) {
                more = true;
            }
            if (more || page > 1) {
                return ContentPages.shown(post.content(), post.id().value(), page, more, "", "");
            }
        }
        return PostTeaser.of(post.content());
    }

    /** {@code excerpt_more}: WordPress's default, or the override of the running {@code get_the_excerpt} call. */
    private static String moreText() {
        RequestRenderScope scope = ScopeAccess.currentImplOrNull();
        return scope == null
                ? Excerpts.DEFAULT_EXCERPT_MORE
                : scope.excerptMore().orElse(Excerpts.DEFAULT_EXCERPT_MORE);
    }

    private ExcerptOptions options(RenderContext ctx) {
        return ExcerptOptions.builder()
                .shortcodeStripper(shortcodes.shortcodes()::strip)
                .blockRemover(blocks::remove)
                .contentFilter(text -> Filters.apply(content, text, (filter, value) -> filter.apply(value, ctx)))
                .length(ctx.excerptLength().orElse(Excerpts.DEFAULT_WORDS))
                .more(moreText())
                .build();
    }
}
