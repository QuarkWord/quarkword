package org.quarkword.coreblocks.runtime.blocks;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.TextNode;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import org.quarkword.blocks.BlockRenderContext;
import org.quarkword.blocksrender.MainQuery;
import org.quarkword.blocksrender.RenderScope;

/**
 * What the Query block's children read from their block context and from the request: the page key, the page number
 * and the {@code inherit} flag, as WordPress's query blocks read them.
 */
final class QueryContext {

    private QueryContext() {}

    /**
     * The request parameter a custom query pages with: {@code query-<queryId>-page} when the block context sets
     * {@code queryId} (PHP's {@code isset}: present and not null), with the value as PHP prints it ({@code 7},
     * {@code -2}, {@code 1.5}, {@code 1.0E+20}, a text as it is, {@code true} as {@code 1}, {@code false} as nothing);
     * {@code query-page} otherwise.
     */
    static String pageKey(BlockRenderContext context) {
        Objects.requireNonNull(context, "context");
        JsonNode id = context.blockContext().get("queryId");
        if (id == null || id.isNull()) {
            return "query-page";
        }
        return "query-" + PhpValues.phpString(id) + "-page";
    }

    /**
     * The page the custom query shows, as post-template, the pagination links and no-results read it: 1 when the
     * request's {@code $_GET[key]} is empty in PHP's sense (absent, {@code ""}, {@code "0"}), else its PHP
     * {@code (int)}: a text by its leading number, saturating at the ends of the 64-bit range ({@code "abc"} is 0,
     * {@code "-2"} is -2), and a list 1. {@code $_GET} is the page's query string, or in a REST render, which has no main
     * query, the REST request's ({@link #parameter}).
     */
    static long page(RenderScope scope, String key) {
        Optional<Object> value = parameter(scope, key);
        if (value.isEmpty()) {
            return 1;
        }
        if (value.get() instanceof Map<?, ?>) {
            // an empty list is empty, and PHP's (int) of any other list is 1
            return 1;
        }
        String text = value.get().toString();
        if (text.isEmpty() || text.equals("0")) {
            return 1;
        }
        return org.quarkword.core.runtime.PhpValues.toLong(TextNode.valueOf(text));
    }

    /**
     * The page as query-total reads it, PHP's {@code (int) ($_GET[key] ?? 1)}: 1 when absent, else its PHP
     * {@code (int)} ({@code ""} and {@code "abc"} are 0); a list 1, or 0 when empty. {@code $_GET} as {@link #page}
     * reads it.
     */
    static long totalPage(RenderScope scope, String key) {
        Optional<Object> value = parameter(scope, key);
        if (value.isEmpty()) {
            return 1;
        }
        if (value.get() instanceof Map<?, ?> list) {
            return list.isEmpty() ? 0 : 1;
        }
        return org.quarkword.core.runtime.PhpValues.toLong(
                TextNode.valueOf(value.get().toString()));
    }

    /** PHP's truthiness of {@code context.query.inherit}; false when {@code query} is not an object. */
    static boolean inherit(BlockRenderContext context) {
        Objects.requireNonNull(context, "context");
        JsonNode query = context.blockContext().get("query");
        return query != null && query.isObject() && PhpValues.truthy(query.get("inherit"));
    }

    /**
     * {@code $_GET[key]}: the main query's request parameter, or, in a REST render (which has no main query), the REST
     * request's own query parameter, as WordPress reads {@code $_GET} in either; empty when absent.
     */
    static Optional<Object> parameter(RenderScope scope, String key) {
        Objects.requireNonNull(scope, "scope");
        Objects.requireNonNull(key, "key");
        Optional<MainQuery> main = scope.mainQuery();
        if (main.isPresent()) {
            return Optional.ofNullable(main.get().get().get(key));
        }
        return scope.renderContext().queryParameter(key);
    }
}
