package org.quarkword.coreblocks.runtime.blocks;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.TextNode;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import org.quarkword.blocks.BlockRenderContext;
import org.quarkword.blocks.BlockRenderer;
import org.quarkword.blocks.runtime.BlocksConfig;
import org.quarkword.blocksrender.BlockRenders;
import org.quarkword.blocksrender.LoopItem;
import org.quarkword.blocksrender.MainQuery;
import org.quarkword.blocksrender.MainQueryView;
import org.quarkword.blocksrender.RenderScope;
import org.quarkword.blocksrender.supports.BlockWrapper;
import org.quarkword.core.SiteContext;
import org.quarkword.lib.phpurl.PaginateArgs;
import org.quarkword.lib.phpurl.PaginateLinks;
import org.quarkword.lib.wphtml.HtmlTagProcessor;
import org.quarkword.lib.wphtml.TagQuery;
import org.quarkword.posts.PostPage;

/**
 * {@code core/query-pagination-numbers}, as WordPress's render callback writes it: {@code paginate_links} without
 * previous and next links, in {@code <div wrapper attributes>\u2026</div>}, or nothing when it prints nothing (fewer
 * than two pages).
 *
 * <ul>
 *   <li>The window around the current page is the prepared {@code midSize} as PHP's {@code (int)} reads it (2 when it
 *       is absent; below 0 counts as 2). WordPress's window is used as it is while it holds at most
 *       {@code 2 \u00d7 quarkword.blocks.max-query-items + 1} pages; a larger one is cut to {@code max-query-items}
 *       pages on each side of the current page, since WordPress would link every page of it ({@link #window}).
 *   <li>The number of pages is the query's, or the context's {@code query.pages} as PHP's {@code (int)} reads it when
 *       that is neither 0 nor above the query's.
 *   <li>With a truthy {@code query.inherit} the links follow the main query, with {@code paginate_links}' own
 *       addresses for the request ({@code get_pagenum_link} pages under the site's permalink structure, the request's
 *       other arguments kept), its current page {@code paged} (1 when 0); nothing without a main query.
 *   <li>Otherwise the custom query's page is read from its page key ({@link QueryContext}) and the block's query runs
 *       ({@link BlockQueries}). The links are path-less query strings: {@code ?<key>=<n>} (nothing for page 1) with
 *       the request's other arguments; off page 1 the empty argument {@code cst} is added, so that page 1's link is
 *       not empty, unless the request's {@code paged} is set and not 0 as PHP's {@code (int)} reads it, which is then
 *       added in its place. The current page is the page, at least 1. As WordPress's {@code wp_reset_postdata()} does
 *       while the block's query stands in for the main one, the post data then becomes the block query's first post,
 *       as a secondary query sets it up ({@code get_the_content()} without a post shows it).
 *   <li>With a truthy context {@code enhancedPagination}, every tag with the class {@code page-numbers} gets
 *       {@code data-wp-key="index-<n>"}, counting from 0, and each link also
 *       {@code data-wp-on--click="core/query::actions.navigate"}.
 * </ul>
 */
@ApplicationScoped
public class QueryPaginationNumbersRenderer implements BlockRenderer {

    static final String NAME = "core/query-pagination-numbers";

    /** {@code paginate_links}' window when {@code mid_size} is below 0, and the block's default. */
    private static final int DEFAULT_MID_SIZE = 2;

    private final BlockRenders renders;
    private final BlockQueries queries;
    private final BlockWrapper wrapper;
    private final MainQueryView view;
    private final SiteContext site;
    private final int maxItems;

    @Inject
    public QueryPaginationNumbersRenderer(
            BlockRenders renders,
            BlockQueries queries,
            BlockWrapper wrapper,
            MainQueryView view,
            SiteContext site,
            BlocksConfig config) {
        this.renders = Objects.requireNonNull(renders, "renders");
        this.queries = Objects.requireNonNull(queries, "queries");
        this.wrapper = Objects.requireNonNull(wrapper, "wrapper");
        this.view = Objects.requireNonNull(view, "view");
        this.site = Objects.requireNonNull(site, "site");
        this.maxItems = config.maxQueryItems();
    }

    @Override
    public String blockName() {
        return NAME;
    }

    @Override
    public String render(BlockRenderContext context) {
        RenderScope scope = renders.scope();
        long midSize = midSize(context.attributes().get("midSize"));
        long pages = PaginationLinks.pages(context.blockContext());
        Optional<PaginateArgs> args = QueryContext.inherit(context)
                ? inherited(scope.mainQuery(), pages, midSize)
                : custom(context, scope, pages, midSize);
        String content = args.map(PaginateLinks::render).orElse("");
        if (content.isEmpty()) {
            return "";
        }
        if (PhpValues.truthy(context.blockContext().get("enhancedPagination"))) {
            content = enhanced(content);
        }
        return "<div " + wrapper.attributes(Map.of()) + ">" + content + "</div>";
    }

    private Optional<PaginateArgs> inherited(Optional<MainQuery> main, long pages, long midSize) {
        if (main.isEmpty()) {
            return Optional.empty();
        }
        long total = total(pages, main.get().maxPages());
        if (total < 2) {
            return Optional.empty();
        }
        long paged = main.get().paged();
        Window window = window(paged == 0 ? 1 : paged, total, midSize, maxItems);
        String structure = site.options().string("permalink_structure", "");
        return Optional.of(PaginateArgs.forRequest(view.pagenumLink(1), structure, (int) total, window.current())
                .withPrevNext(false)
                .withMidSize(window.midSize()));
    }

    private Optional<PaginateArgs> custom(BlockRenderContext context, RenderScope scope, long pages, long midSize) {
        String key = QueryContext.pageKey(context);
        long page = QueryContext.page(scope, key);
        PostPage found = queries.custom(context, page);
        if (!found.posts().isEmpty()) {
            // wp_reset_postdata() while the block's query stands in for the main query
            renders.withLoopPost(found.posts().get(0).renderPost(), LoopItem.secondary(scope.inTheLoop()), () -> null);
        }
        long total = total(pages, found.maxPages());
        if (total < 2) {
            return Optional.empty();
        }
        Map<String, Object> addArgs = new LinkedHashMap<>();
        long paged = paged(scope);
        if (paged != 0) {
            addArgs.put("paged", Long.toString(paged));
        } else if (page != 1) {
            addArgs.put("cst", "");
        }
        Window window = window(Math.max(1, page), total, midSize, maxItems);
        return Optional.of(PaginateArgs.defaults("%_%", "?" + key + "=%#%", (int) total, window.current())
                .withPrevNext(false)
                .withMidSize(window.midSize())
                .withAddArgs(addArgs)
                .withPagenumLink(view.pagenumLink(1)));
    }

    /**
     * PHP's {@code (int)} of the prepared {@code midSize}, 2 when it is absent or below 0 (as paginate_links reads it).
     */
    private static long midSize(JsonNode value) {
        if (value == null) {
            return DEFAULT_MID_SIZE;
        }
        long size = PhpValues.toLong(value);
        return size < 0 ? DEFAULT_MID_SIZE : size;
    }

    /** The page count: {@code count}, or {@code pages} when that is neither 0 nor above it. */
    private static long total(long pages, long count) {
        long total = pages == 0 || pages > count ? count : pages;
        return Math.min(total, Integer.MAX_VALUE);
    }

    /** The current page and window {@code paginate_links} gets, both within {@code int}. */
    record Window(int current, int midSize) {}

    /**
     * What {@code paginate_links} gets for WordPress's {@code current} page {@code page} and window {@code midSize}
     * (0 or more) over {@code total} pages (at most {@code Integer.MAX_VALUE}), so that it prints what WordPress prints
     * whenever WordPress's window {@code [page \u2212 midSize, page + midSize]} holds at most {@code 2 \u00d7 cap + 1}
     * of the pages:
     *
     * <ul>
     *   <li>a page past the last becomes {@code total + 1}, the window shortened by as much, so the window starts where
     *       it started and still ends past the last page;
     *   <li>a window reaching beyond both ends becomes one that just does;
     *   <li>a window holding more than {@code 2 \u00d7 cap + 1} pages becomes {@code cap} pages on each side, which
     *       prints at most {@code 2 \u00d7 cap + 5} items where WordPress would link each of its pages.
     * </ul>
     */
    static Window window(long page, long total, long midSize, int cap) {
        long current = page;
        long size = midSize;
        if (current > total) {
            // only the window's start matters past the last page
            long shift = current - (total + 1);
            current = total + 1;
            size = Math.max(0, size - shift);
        }
        // a window of total + 1 + |current| already reaches past both ends
        size = Math.min(size, total + 1 + Math.max(0, -current));
        long from = Math.max(1, current - size);
        long to = Math.min(total, current + size);
        long pages = Math.max(0, to - from + 1);
        if (pages > 2L * cap + 1) {
            size = Math.min(size, cap);
        }
        return new Window((int) Math.max(Math.min(current, Integer.MAX_VALUE), Integer.MIN_VALUE), (int)
                Math.min(size, Integer.MAX_VALUE));
    }

    /**
     * PHP's {@code empty($_GET['paged']) ? 0 : (int) $_GET['paged']}: a list reads as 1; {@code $_GET} as
     * {@link QueryContext#parameter} reads it (in a REST render, the REST request's).
     */
    private static long paged(RenderScope scope) {
        Object value = QueryContext.parameter(scope, "paged").orElse(null);
        if (value == null) {
            return 0;
        }
        if (value instanceof Map<?, ?> list) {
            return list.isEmpty() ? 0 : 1;
        }
        String text = value.toString();
        if (text.isEmpty() || text.equals("0")) {
            return 0;
        }
        return org.quarkword.core.runtime.PhpValues.toLong(TextNode.valueOf(text));
    }

    /**
     * Each tag with the class {@code page-numbers} gets {@code data-wp-key="index-<n>"}, and each link the navigate
     * directive (the tag processor writes new attributes in name order, before the others).
     */
    private static String enhanced(String content) {
        HtmlTagProcessor processor = new HtmlTagProcessor(content);
        int index = 0;
        while (processor.nextTag(TagQuery.any().withClassName("page-numbers"))) {
            processor.setAttribute("data-wp-key", "index-" + index++);
            if (processor.getTag().equals("A")) {
                processor.setAttribute("data-wp-on--click", "core/query::actions.navigate");
            }
        }
        return processor.getUpdatedHtml();
    }
}
