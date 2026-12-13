package org.quarkword.coreblocks.runtime.blocks;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.Map;
import java.util.Objects;
import org.quarkword.blocks.BlockRenderContext;
import org.quarkword.blocks.BlockRenderer;
import org.quarkword.blocksrender.BlockRenders;
import org.quarkword.blocksrender.MainQuery;
import org.quarkword.blocksrender.RenderScope;
import org.quarkword.blocksrender.supports.BlockWrapper;

/**
 * {@code core/query-no-results}, as WordPress's render callback writes it: its inner blocks when the Query lists no
 * post, else nothing.
 *
 * <ul>
 *   <li>Rendered inner blocks that are empty in PHP's sense after its {@code trim} (nothing, or {@code 0}) render
 *       {@code ""} without a query.
 *   <li>With a truthy {@code query.inherit} the posts are the main query's; without a main query (a REST render) there
 *       are none, so the content shows, as WordPress's query that never ran counts none.
 *   <li>Otherwise the custom query's page is read from its page key ({@link QueryContext#page}) and the block's query
 *       runs ({@link BlockQueries}). A page beyond the last that still gets the sticky posts WordPress adds there lists
 *       those, so the content stays hidden.
 *   <li>The content is written as rendered, untrimmed, in {@code <div wrapper attributes>…</div>}, with the class
 *       {@code has-link-color} when the block has a link text colour ({@code style.elements.link.color.text}). The
 *       post data is left as it was.
 * </ul>
 */
@ApplicationScoped
public class QueryNoResultsRenderer implements BlockRenderer {

    static final String NAME = "core/query-no-results";

    private final BlockRenders renders;
    private final BlockQueries queries;
    private final BlockWrapper wrapper;

    @Inject
    public QueryNoResultsRenderer(BlockRenders renders, BlockQueries queries, BlockWrapper wrapper) {
        this.renders = Objects.requireNonNull(renders, "renders");
        this.queries = Objects.requireNonNull(queries, "queries");
        this.wrapper = Objects.requireNonNull(wrapper, "wrapper");
    }

    @Override
    public String blockName() {
        return NAME;
    }

    @Override
    public String render(BlockRenderContext context) {
        String content = context.content();
        String trimmed = PhpValues.trim(content);
        if (trimmed.isEmpty() || trimmed.equals("0")) {
            return "";
        }
        RenderScope scope = renders.scope();
        boolean listsPosts;
        if (QueryContext.inherit(context)) {
            listsPosts = scope.mainQuery()
                    .map(MainQuery::posts)
                    .map(posts -> !posts.isEmpty())
                    .orElse(false);
        } else {
            long page = QueryContext.page(scope, QueryContext.pageKey(context));
            listsPosts = !queries.custom(context, page).posts().isEmpty();
        }
        if (listsPosts) {
            return "";
        }
        String linkColour = PostTitleRenderer.linkColour(context.attributes().get("style")) ? "has-link-color" : "";
        return "<div " + wrapper.attributes(Map.of("class", linkColour)) + ">" + content + "</div>";
    }
}
