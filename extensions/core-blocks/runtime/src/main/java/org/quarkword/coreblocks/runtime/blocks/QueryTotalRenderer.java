package org.quarkword.coreblocks.runtime.blocks;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import org.quarkword.blocks.BlockRenderContext;
import org.quarkword.blocks.BlockRenderer;
import org.quarkword.blocksrender.BlockRenders;
import org.quarkword.blocksrender.MainQuery;
import org.quarkword.blocksrender.RenderScope;
import org.quarkword.blocksrender.supports.BlockWrapper;

/**
 * {@code core/query-total}, as WordPress's render callback writes it: how many posts the Query found, or which of them
 * the page shows, in {@code <div wrapper attributes>…</div>}.
 *
 * <ul>
 *   <li>With a truthy {@code query.inherit} the count is the main query's {@code found_posts}, the page {@code paged}
 *       (1 when it is below 1) and the page size the site's {@code posts_per_page} option as {@code WP_Query} reads it
 *       (-1 when it lists every post). Without a main query (a REST render) nothing is found, the page is 1 and the
 *       size 0, as WordPress's query that never ran reads.
 *   <li>Otherwise the page is read from the page key as query-total reads it ({@link QueryContext#totalPage}: 0 for
 *       {@code abc} or an empty value), the block's query runs at that page ({@link BlockQueries}), and the count is
 *       its {@code found_posts}: 0 when the page is beyond the last, whatever sticky posts WordPress adds there. The
 *       size is the one the query runs with ({@link BlockQueries#counted}).
 *   <li>The first post shown is 0 when nothing is found, else {@code (page − 1) × size + 1}; the last is the smaller of
 *       {@code first + size − 1} and the count. Both are worked out as PHP works them out, so a step past PHP's
 *       integer range makes a float, printed as PHP prints it ({@code 9.2233720368548E+19}); the offset of the query
 *       and the sticky posts it adds are not counted.
 *   <li>A {@code displayType} of exactly {@code range-display} writes {@code Displaying <first> of <count>} when both
 *       ends are the same and {@code Displaying <first> \u2013 <last> of <count>} (an en dash) otherwise; anything else
 *       writes {@code <count> result found} or, for any count but 1, {@code <count> results found}. The post data is
 *       left as it was.
 * </ul>
 */
@ApplicationScoped
public class QueryTotalRenderer implements BlockRenderer {

    static final String NAME = "core/query-total";

    private final BlockRenders renders;
    private final BlockQueries queries;
    private final BlockWrapper wrapper;

    @Inject
    public QueryTotalRenderer(BlockRenders renders, BlockQueries queries, BlockWrapper wrapper) {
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
        RenderScope scope = renders.scope();
        long found;
        long page;
        long size;
        if (QueryContext.inherit(context)) {
            Optional<MainQuery> main = scope.mainQuery();
            found = main.map(MainQuery::found).orElse(0L);
            page = Math.max(1, main.map(MainQuery::paged).orElse(0L));
            size = main.isPresent() ? queries.optionPerPage() : 0;
        } else {
            page = QueryContext.totalPage(scope, QueryContext.pageKey(context));
            BlockQueries.Counted counted = queries.counted(context, page);
            found = counted.page().found();
            size = counted.perPage();
        }
        String text = text(rangeDisplay(context.attributes().get("displayType")), found, page, size);
        return "<div " + wrapper.attributes(Map.of()) + ">" + text + "</div>";
    }

    /**
     * The block's text for {@code found} posts on {@code page} of {@code size}: the range when {@code range}, else the
     * count, with PHP's integer-then-float arithmetic.
     */
    static String text(boolean range, long found, long page, long size) {
        if (!range) {
            return found + (found == 1 ? " result found" : " results found");
        }
        Number first = found == 0 ? (Number) 0L : add(multiply(subtract(page, 1), size), 1);
        Number last = min(subtract(add(first, size), 1), found);
        return equal(first, last)
                ? "Displaying " + print(first) + " of " + found
                : "Displaying " + print(first) + " \u2013 " + print(last) + " of " + found;
    }

    private static boolean rangeDisplay(JsonNode displayType) {
        return displayType != null
                && displayType.isTextual()
                && displayType.textValue().equals("range-display");
    }

    // PHP's integer arithmetic: a Long while the result fits, a Double from the first step that leaves the range

    private static Number add(Number a, long b) {
        if (a instanceof Long x) {
            long sum = x + b;
            if (((x ^ sum) & (b ^ sum)) >= 0) {
                return sum;
            }
            return (double) x + (double) b;
        }
        return a.doubleValue() + (double) b;
    }

    private static Number subtract(Number a, long b) {
        if (a instanceof Long x) {
            long difference = x - b;
            if (((x ^ b) & (x ^ difference)) >= 0) {
                return difference;
            }
            return (double) x - (double) b;
        }
        return a.doubleValue() - (double) b;
    }

    private static Number multiply(Number a, long b) {
        if (a instanceof Long x) {
            long high = Math.multiplyHigh(x, b);
            long product = x * b;
            if ((high == 0 && product >= 0) || (high == -1 && product < 0)) {
                return product;
            }
            return (double) x * (double) b;
        }
        return a.doubleValue() * (double) b;
    }

    /** PHP's {@code min($a, $b)} of a number and an integer. */
    private static Number min(Number a, long b) {
        if (a instanceof Long x) {
            return Math.min(x, b);
        }
        return a.doubleValue() <= (double) b ? a : (Number) b;
    }

    private static boolean equal(Number a, Number b) {
        if (a instanceof Long x && b instanceof Long y) {
            return x.longValue() == y.longValue();
        }
        return a.doubleValue() == b.doubleValue();
    }

    private static String print(Number n) {
        return n instanceof Long x ? Long.toString(x) : PhpValues.floatString(n.doubleValue());
    }
}
