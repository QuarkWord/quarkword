package org.quarkword.coreblocks.runtime.blocks;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.Objects;
import java.util.Optional;
import org.quarkword.blocks.BlockRenderContext;
import org.quarkword.blocks.BlockRenderer;
import org.quarkword.blocksrender.BlockRenders;
import org.quarkword.blocksrender.MainQuery;
import org.quarkword.blocksrender.MainQueryView;
import org.quarkword.blocksrender.RenderScope;
import org.quarkword.blocksrender.supports.BlockWrapper;

/**
 * {@code core/query-pagination-next}, as WordPress's render callback writes it: a link to the next page of the
 * Query, or nothing.
 *
 * <ul>
 *   <li>The label is the saved {@code label} (attribute-escaped; {@code ""} and {@code "0"} count as none), else
 *       {@code Next Page}; with a context {@code showLabel} PHP reads as false the link's text is empty and the
 *       wrapper attributes end with {@code aria-label="<label>"}. The context's {@code paginationArrow} adds its arrow
 *       after the label ({@link PaginationArrows}).
 *   <li>With a truthy {@code query.inherit} the link follows the main query: none on a single post or without a main
 *       query; otherwise the next page, {@code paged} (1 when 0) plus 1, when it is within the cap: the context's
 *       {@code query.pages} as PHP's {@code (int)} reads it, or the main query's page count when {@code pages} is 0 or
 *       above it. Its address is {@code get_pagenum_link} of that page, and its label is written as
 *       {@code get_next_posts_link} writes it ({@link PaginationLinks#postsLinkLabel}).
 *   <li>Otherwise the custom query's page is read from its page key ({@link QueryContext}). When {@code pages} is 0 or
 *       above the page, the block's query runs ({@link BlockQueries}); with a page count that is neither 0 nor the
 *       page, the link goes to {@code page + 1} (a float as PHP prints it past the largest integer) on the request's
 *       own address ({@link PaginationLinks#customLink}).
 *   <li>The link is {@code <a href="\u2026" wrapper attributes>label</a>}; with a truthy context
 *       {@code enhancedPagination} it gets the client-navigation directives ({@link PaginationLinks#enhanced}). No link
 *       renders {@code ""}.
 * </ul>
 */
@ApplicationScoped
public class QueryPaginationNextRenderer implements BlockRenderer {

    static final String NAME = "core/query-pagination-next";

    private final BlockRenders renders;
    private final BlockQueries queries;
    private final BlockWrapper wrapper;
    private final MainQueryView view;

    @Inject
    public QueryPaginationNextRenderer(
            BlockRenders renders, BlockQueries queries, BlockWrapper wrapper, MainQueryView view) {
        this.renders = Objects.requireNonNull(renders, "renders");
        this.queries = Objects.requireNonNull(queries, "queries");
        this.wrapper = Objects.requireNonNull(wrapper, "wrapper");
        this.view = Objects.requireNonNull(view, "view");
    }

    @Override
    public String blockName() {
        return NAME;
    }

    @Override
    public String render(BlockRenderContext context) {
        RenderScope scope = renders.scope();
        PaginationLinks.Label label = PaginationLinks.label(context, wrapper, "Next Page", true);
        long pages = PaginationLinks.pages(context.blockContext());
        String html;
        if (QueryContext.inherit(context)) {
            html = inherited(scope.mainQuery(), pages, label);
        } else {
            String key = QueryContext.pageKey(context);
            long page = QueryContext.page(scope, key);
            html = "";
            if (pages == 0 || pages > page) {
                long maxPages = queries.custom(context, page).maxPages();
                if (maxPages != 0 && maxPages != page) {
                    html = PaginationLinks.customLink(view, key, PaginationLinks.plusOne(page), label);
                }
            }
        }
        return PaginationLinks.enhanced(context.blockContext(), html, "next");
    }

    private String inherited(Optional<MainQuery> main, long pages, PaginationLinks.Label label) {
        if (main.isEmpty() || main.get().is("is_single")) {
            return "";
        }
        long mainPages = main.get().maxPages();
        long cap = pages > mainPages ? mainPages : pages;
        if (cap == 0) {
            cap = mainPages;
        }
        long paged = main.get().paged();
        if (paged == Long.MAX_VALUE) {
            // PHP's next page is a float past the integer range, above any cap
            return "";
        }
        long next = (paged == 0 ? 1L : paged) + 1L;
        if (next > cap) {
            return "";
        }
        return PaginationLinks.inheritLink(view.pagenumLink(next), label);
    }
}
