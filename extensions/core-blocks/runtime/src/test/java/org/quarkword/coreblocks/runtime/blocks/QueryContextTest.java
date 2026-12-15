package org.quarkword.coreblocks.runtime.blocks;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.lang.reflect.Proxy;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.quarkword.blocks.BlockRenderContext;
import org.quarkword.blocksrender.MainQuery;
import org.quarkword.blocksrender.RenderScope;
import org.quarkword.core.RenderContext;

/** The page key, the page and {@code inherit} as WordPress 7.1.3's query blocks read them, from its php runs. */
class QueryContextTest {

    private static final ObjectMapper JSON = new ObjectMapper();

    private static BlockRenderContext context(String blockContext) throws Exception {
        return new BlockRenderContext(
                "core/post-template",
                JSON.createObjectNode(),
                OptionalLong.empty(),
                "",
                (ObjectNode) JSON.readTree(blockContext),
                Optional.empty());
    }

    /** A scope whose main query's {@code $_GET} is {@code get}; none at all for null. */
    private static RenderScope scope(Map<String, Object> get) {
        Optional<MainQuery> query = get == null
                ? Optional.empty()
                : Optional.of(new MainQuery(
                        List.of(), 0, 0, 0, 0, Set.of(), Optional.empty(), Map.of(), Optional.empty(), "/", get));
        return (RenderScope) Proxy.newProxyInstance(
                RenderScope.class.getClassLoader(), new Class<?>[] {RenderScope.class}, (proxy, method, args) -> {
                    if (method.getName().equals("mainQuery")) {
                        return query;
                    }
                    if (method.getName().equals("renderContext")) {
                        // Without a main query the page comes from the REST request, which has no parameters here.
                        return (RenderContext) () -> {
                            throw new UnsupportedOperationException("site");
                        };
                    }
                    throw new UnsupportedOperationException(method.getName());
                });
    }

    private static RenderScope get(String key, Object value) {
        Map<String, Object> get = new LinkedHashMap<>();
        get.put(key, value);
        return scope(get);
    }

    @Test
    void pageKeyPrintsTheQueryIdAsPhpDoes() throws Exception {
        assertThat(QueryContext.pageKey(context("{}"))).isEqualTo("query-page");
        assertThat(QueryContext.pageKey(context("{\"queryId\":null}"))).isEqualTo("query-page");
        assertThat(QueryContext.pageKey(context("{\"queryId\":7}"))).isEqualTo("query-7-page");
        assertThat(QueryContext.pageKey(context("{\"queryId\":-2}"))).isEqualTo("query--2-page");
        assertThat(QueryContext.pageKey(context("{\"queryId\":1.5}"))).isEqualTo("query-1.5-page");
        assertThat(QueryContext.pageKey(context("{\"queryId\":1e20}"))).isEqualTo("query-1.0E+20-page");
        assertThat(QueryContext.pageKey(context("{\"queryId\":2.0}"))).isEqualTo("query-2-page");
        assertThat(QueryContext.pageKey(context("{\"queryId\":\"x\"}"))).isEqualTo("query-x-page");
        assertThat(QueryContext.pageKey(context("{\"queryId\":true}"))).isEqualTo("query-1-page");
        assertThat(QueryContext.pageKey(context("{\"queryId\":false}"))).isEqualTo("query--page");
    }

    @Test
    void pageIsPhpsIntOfANonEmptyValue() {
        Map<String, Long> cases = new LinkedHashMap<>();
        cases.put("2", 2L);
        cases.put("", 1L);
        cases.put("0", 1L);
        cases.put("abc", 0L);
        cases.put("-2", -2L);
        cases.put("-0", 0L);
        cases.put("00", 0L);
        cases.put("1e3", 1000L);
        cases.put(" 2", 2L);
        cases.put("2 ", 2L);
        cases.put("2.9", 2L);
        cases.put("2abc", 2L);
        cases.put("3000000000", 3_000_000_000L);
        cases.put("99999999999999999999", Long.MAX_VALUE);
        cases.put("-9223372036854775809", Long.MIN_VALUE);
        cases.put("1e400", 0L);
        for (Map.Entry<String, Long> c : cases.entrySet()) {
            assertThat(QueryContext.page(get("query-1-page", c.getKey()), "query-1-page"))
                    .as(c.getKey())
                    .isEqualTo(c.getValue());
        }
        // a list is 1, whatever it holds
        assertThat(QueryContext.page(get("query-1-page", Map.of("0", "3")), "query-1-page"))
                .isEqualTo(1);
        // absent, another key, or no main query (a REST render)
        assertThat(QueryContext.page(get("query-2-page", "5"), "query-1-page")).isEqualTo(1);
        assertThat(QueryContext.page(scope(null), "query-1-page")).isEqualTo(1);
        // PHP's request keys turn "." into "_": the unmangled key of a float id is never found
        assertThat(QueryContext.page(get("query-1_5-page", "2"), "query-1.5-page"))
                .isEqualTo(1);
    }

    @Test
    void totalPageIsPhpsIntOfTheValueOrOne() {
        assertThat(QueryContext.totalPage(get("k", "abc"), "k")).isEqualTo(0);
        assertThat(QueryContext.totalPage(get("k", ""), "k")).isEqualTo(0);
        assertThat(QueryContext.totalPage(get("k", "0"), "k")).isEqualTo(0);
        assertThat(QueryContext.totalPage(get("k", "-3"), "k")).isEqualTo(-3);
        assertThat(QueryContext.totalPage(get("k", "99999999999999999999"), "k"))
                .isEqualTo(Long.MAX_VALUE);
        assertThat(QueryContext.totalPage(get("k", Map.of("0", "3")), "k")).isEqualTo(1);
        assertThat(QueryContext.totalPage(get("k", Map.of()), "k")).isEqualTo(0);
        assertThat(QueryContext.totalPage(get("x", "5"), "k")).isEqualTo(1);
        assertThat(QueryContext.totalPage(scope(null), "k")).isEqualTo(1);
    }

    @Test
    void inheritIsTruthy() throws Exception {
        assertThat(QueryContext.inherit(context("{\"query\":{\"inherit\":true}}")))
                .isTrue();
        assertThat(QueryContext.inherit(context("{\"query\":{\"inherit\":\"false\"}}")))
                .isTrue();
        assertThat(QueryContext.inherit(context("{\"query\":{\"inherit\":\"0\"}}")))
                .isFalse();
        assertThat(QueryContext.inherit(context("{\"query\":{\"inherit\":0}}"))).isFalse();
        assertThat(QueryContext.inherit(context("{\"query\":{}}"))).isFalse();
        assertThat(QueryContext.inherit(context("{\"query\":\"inherit\"}"))).isFalse();
        assertThat(QueryContext.inherit(context("{}"))).isFalse();
    }
}
