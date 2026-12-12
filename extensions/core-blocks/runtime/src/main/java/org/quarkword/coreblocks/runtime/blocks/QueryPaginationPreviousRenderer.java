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
 * {@code core/query-pagination-previous}, as WordPress's render callback writes it: a link to the previous page of the
 * Query, or nothing.
 *
 * <ul>
 *   <li>The label follows the next link's rules ({@link QueryPaginationNextRenderer}) with {@code Previous Page} as
 *       its default, and the arrow goes before it.
 *   <li>With a truthy {@code query.inherit} the link follows the main query: none on a single post or without a main
 *       query, nor on its first page; otherwise {@code get_pagenum_link} of {@code paged - 1}, with no upper check (a
 *       page beyond the last links to the one before it). Its label is written as {@code get_previous_posts_link}
 *       writes it ({@link PaginationLinks#postsLinkLabel}).
 *   <li>Otherwise, for a custom query's page above 1, the block's query runs ({@link BlockQueries}); the last page is
 *       the query's page count when the context's {@code query.pages} is 0 or above it, else {@code pages}; a page up
 *       to the last links to {@code page - 1} on the request's own address ({@link PaginationLinks#customLink}).
 *   <li>The link takes the enhanced-pagination directives as the next link does. No link renders {@code ""}.
 * </ul>
 */
@ApplicationScoped
public class QueryPaginationPreviousRenderer implements BlockRenderer {

    static final String NAME = "core/query-pagination-previous";

    private final BlockRenders renders;
    private final BlockQueries queries;
    private final BlockWrapper wrapper;
    private final MainQueryView view;

    @Inject
    public QueryPaginationPreviousRenderer(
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
        PaginationLinks.Label label = PaginationLinks.label(context, wrapper, "Previous Page", false);
        String html;
        if (QueryContext.inherit(context)) {
            html = inherited(scope.mainQuery(), label);
        } else {
            String key = QueryContext.pageKey(context);
            long page = QueryContext.page(scope, key);
            html = "";
            if (page > 1) {
                long pages = PaginationLinks.pages(context.blockContext());
                long maxPages = queries.custom(context, page).maxPages();
                long last = pages == 0 || pages > maxPages ? maxPages : pages;
                if (page <= last) {
                    html = PaginationLinks.customLink(scope, key, Long.toString(page - 1), label);
                }
            }
        }
        return PaginationLinks.enhanced(context.blockContext(), html, "previous");
    }

    private String inherited(Optional<MainQuery> main, PaginationLinks.Label label) {
        if (main.isEmpty() || main.get().is("is_single") || main.get().paged() <= 1) {
            return "";
        }
        return PaginationLinks.inheritLink(view.pagenumLink(main.get().paged() - 1), label);
    }
}
