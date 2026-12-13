package org.quarkword.coreblocks.runtime.blocks;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import org.junit.jupiter.api.Test;
import org.quarkword.core.UserId;
import org.quarkword.posts.OrderKey;
import org.quarkword.posts.PostOrder;
import org.quarkword.posts.PostQuery;
import org.quarkword.posts.TaxClause;
import org.quarkword.posts.TaxQuery;

/**
 * The latest posts block's query and list classes as WordPress 7.1.3 builds them from the saved attributes (values its
 * {@code WP_Query} SQL and output show in php runs), for attribute values the block type's schema lets through. The
 * site's {@code posts_per_page} option is 10 and the cap on a list 100.
 */
class LatestPostsQueryTest {

    private static final ObjectMapper JSON = new ObjectMapper();

    private static JsonNode json(String text) {
        try {
            return JSON.readTree(text);
        } catch (Exception e) {
            throw new IllegalArgumentException(text, e);
        }
    }

    private static ObjectNode attributes(String text) {
        return (ObjectNode) json(text);
    }

    private static PostQuery query(String attributes) {
        return LatestPostsRenderer.query(attributes(attributes), 10, 100).orElseThrow();
    }

    @Test
    void postsToShowAsWordPressCastsIt() {
        // the LIMIT WordPress's query runs with; -1 runs without one
        Map<String, Long> sizes = new LinkedHashMap<>();
        sizes.put("5", 5L);
        sizes.put("\"3.7\"", 3L);
        sizes.put("\"1e1\"", 10L);
        sizes.put("\" 7\"", 7L);
        sizes.put("\"2 \"", 2L);
        sizes.put("-0", 10L);
        sizes.put("0", 10L);
        sizes.put("\"0\"", 10L);
        sizes.put("0.0", 10L);
        sizes.put("\"-0\"", 1L);
        sizes.put("1e400", 1L);
        sizes.put("-1e400", 1L);
        sizes.put("\"-2\"", 2L);
        sizes.put("-2", 2L);
        sizes.put("2.5", 2L);
        sizes.put("1e1", 10L);
        sizes.put("0.5", 1L);
        sizes.put("-0.5", 1L);
        sizes.put("\"0.5\"", 1L);
        sizes.put("\"-0.5\"", 1L);
        sizes.put("-1", -1L);
        sizes.put("\"-1\"", -1L);
        sizes.put("-1.0", -1L);
        sizes.put("1000000000", 1000000000L);
        sizes.put("9223372036854775807", 9223372036854775807L);
        sizes.put("\"9223372036854775808\"", 9223372036854775807L);
        // LIMIT 0, -1 and LIMIT 0, 9.2233720368548E+18: the database refuses the query
        sizes.put("-1.5", LatestPostsRenderer.FAILS);
        sizes.put("9223372036854775808", LatestPostsRenderer.FAILS);
        sizes.put("\"-9223372036854775809\"", LatestPostsRenderer.FAILS);
        sizes.forEach((value, size) ->
                assertThat(LatestPostsRenderer.size(json(value), 10)).as(value).isEqualTo(size));
        // the option goes through the same reading: -1 lists every post, below it its absolute value, 0 one post
        assertThat(LatestPostsRenderer.size(json("0"), -1)).isEqualTo(-1);
        assertThat(LatestPostsRenderer.size(json("0"), 3)).isEqualTo(3);
    }

    @Test
    void theListIsCappedAndAFailingQueryListsNothing() {
        assertThat(query("{\"postsToShow\":-1}").perPage()).isEqualTo(OptionalInt.of(100));
        assertThat(query("{\"postsToShow\":1000000000}").perPage()).isEqualTo(OptionalInt.of(100));
        assertThat(query("{\"postsToShow\":100}").perPage()).isEqualTo(OptionalInt.of(100));
        assertThat(query("{\"postsToShow\":99}").perPage()).isEqualTo(OptionalInt.of(99));
        assertThat(LatestPostsRenderer.query(attributes("{\"postsToShow\":-1.5}"), 10, 100))
                .isEmpty();
        assertThat(LatestPostsRenderer.query(attributes("{\"postsToShow\":0}"), -1, 100)
                        .orElseThrow()
                        .perPage())
                .isEqualTo(OptionalInt.of(100));
        // published posts only, never sticky first
        PostQuery defaults = query("{\"postsToShow\":5,\"order\":\"desc\",\"orderBy\":\"date\"}");
        assertThat(defaults.statuses()).containsExactly("publish");
        assertThat(defaults.types()).containsExactly("post");
        assertThat(defaults.stickyFirst()).isFalse();
        assertThat(defaults.orderBy()).containsExactly(new PostOrder(OrderKey.DATE, false));
    }

    @Test
    void categoriesAsWordPressReadsThem() {
        // category__in after array_column and absint; null for no condition, [] for one matching nothing
        Map<String, List<Long>> ids = new LinkedHashMap<>();
        ids.put("[{\"id\":\"2abc\"}]", List.of(2L));
        ids.put("[{\"id\":-2}]", List.of(2L));
        ids.put("[{\"id\":\"-2\"}]", List.of(2L));
        ids.put("[{\"id\":\"x\"}]", List.of());
        ids.put("[{}]", null);
        ids.put("[{\"id\":[2]}]", List.of(1L));
        ids.put("[{\"id\":{\"a\":5}}]", List.of(1L));
        ids.put("[{\"id\":2},{\"id\":5}]", List.of(2L, 5L));
        ids.put("[{\"id\":0}]", List.of());
        ids.put("[{\"id\":true}]", List.of(1L));
        ids.put("[{\"id\":false}]", List.of());
        ids.put("[{\"id\":null}]", List.of());
        ids.put("[{\"id\":\"\"}]", List.of());
        ids.put("[{\"id\":\"2\",\"name\":\"x\"}]", List.of(2L));
        ids.put("[{\"id\":1.9}]", List.of(1L));
        ids.put("[{\"id\":\"2.9\"}]", List.of(2L));
        ids.put("[]", null);
        ids.put("[{\"id\":\"5\"},{\"x\":1}]", List.of(5L));
        ids.put("[{\"id\":2},{\"id\":2}]", List.of(2L));
        ids.put("[[2]]", null);
        ids.put("[[]]", null);
        ids.put("[{\"ID\":2}]", null);
        ids.put("[{\"id\":\"0x1A\"}]", List.of());
        ids.put("[{\"id\":\" 2\"}]", List.of(2L));
        ids.put("[{\"id\":\"2 \"}]", List.of(2L));
        ids.put("[{\"id\":2.5},{\"id\":-5}]", List.of(2L, 5L));
        ids.put("[{\"id\":1e400}]", List.of());
        // PHP's absint of the float 2^63 is a float that names no category
        ids.put("[{\"id\":9223372036854775808}]", List.of(9223372036854775807L));
        ids.forEach((value, expected) -> {
            TaxQuery taxQuery = query("{\"categories\":" + value + "}").taxQuery();
            if (expected == null) {
                assertThat(taxQuery.clauses()).as(value).isEmpty();
            } else {
                assertThat(taxQuery.clauses())
                        .as(value)
                        .containsExactly(new TaxClause.Terms("category", expected, false, TaxClause.Operator.IN));
            }
        });
    }

    @Test
    void selectedAuthorAsWordPressReadsIt() {
        // the post_author IN / NOT IN of WordPress's SQL; none for no condition
        Map<String, String> sql = new LinkedHashMap<>();
        sql.put("\"3\"", "IN 3");
        sql.put("-3", "NOT IN 3");
        sql.put("\"-3\"", "NOT IN 3");
        sql.put("\" 3\"", "IN 3");
        sql.put("\"3 \"", "IN 3");
        sql.put("\" -3\"", "NOT IN 3");
        sql.put("\"03\"", "IN 3");
        sql.put("\"-03\"", "NOT IN 3");
        sql.put("\"+3\"", "IN 3");
        sql.put("3.0", "IN 3");
        sql.put("2.0", "IN 2");
        sql.put("2.5", "IN 25");
        sql.put("\"2.9\"", "IN 29");
        sql.put("\"3.0\"", "IN 30");
        sql.put("\"3e0\"", "IN 30");
        sql.put("\"1e0\"", "IN 10");
        sql.put("1e1", "IN 10");
        sql.put("\"1e5\"", "IN 15");
        sql.put("1e5", "IN 100000");
        sql.put("1.5e3", "IN 1500");
        sql.put("1e14", "IN 1014");
        sql.put("1e15", "IN 1015");
        sql.put("1e-7", "IN 10");
        sql.put("\"1e-5\"", "IN 1");
        sql.put("0.3", "IN 3");
        // the zero test runs on the kept text, so a zero mantissa names an author
        sql.put("\"0e503\"", "IN 503");
        sql.put("\"0.0e503\"", "IN 503");
        sql.put("\"-0e503\"", "NOT IN 503");
        sql.put("\"0.3\"", "IN 3");
        sql.put("-2.5", "NOT IN 25");
        sql.put("\"-1.5\"", "NOT IN 15");
        sql.put("-0.5", "NOT IN 5");
        sql.put("-1e-7", "NOT IN 10");
        sql.put("123456789012345678", "IN 123456789012345678");
        sql.put("9223372036854775807", "IN 9223372036854775807");
        sql.put("\"9223372036854775808\"", "IN 9223372036854775807");
        sql.put("9223372036854775808", "IN 9223372036854818");
        // NOT IN (9.2233720368548E+18) and NOT IN (0) exclude no author
        sql.put("-9223372036854775808", "none");
        sql.put("-1e400", "none");
        sql.put("1e400", "none");
        sql.put("0", "none");
        sql.put("\"0\"", "none");
        sql.put("-0", "none");
        sql.put("0.0", "none");
        sql.put("-0.0", "none");
        sql.put("\"0.0\"", "none");
        sql.put("\"-0\"", "none");
        sql.put("\"-0.0\"", "none");
        sql.put("\"00\"", "none");
        sql.forEach((value, expected) -> {
            PostQuery query = query("{\"selectedAuthor\":" + value + "}");
            String actual = !query.authorIn().isEmpty()
                    ? "IN " + query.authorIn().iterator().next().value()
                    : !query.authorNotIn().isEmpty()
                            ? "NOT IN " + query.authorNotIn().iterator().next().value()
                            : "none";
            assertThat(actual).as(value).isEqualTo(expected);
            assertThat(query.author()).isEqualTo(Optional.<UserId>empty());
            assertThat(query.authorIn().size() + query.authorNotIn().size()).isLessThanOrEqualTo(1);
        });
    }

    @Test
    void ordersAsWordPressReadsThem() {
        assertThat(query("{\"order\":\"aSc\",\"orderBy\":\"date\"}").orderBy())
                .containsExactly(new PostOrder(OrderKey.DATE, true));
        assertThat(query("{\"order\":\"x\",\"orderBy\":\"post_title DESC, SLEEP(1)\"}")
                        .orderBy())
                .containsExactly(new PostOrder(OrderKey.TITLE, false));
        assertThat(query("{\"order\":\"asc\",\"orderBy\":\"title%20date\"}").orderBy())
                .containsExactly(new PostOrder(OrderKey.TITLE, true), new PostOrder(OrderKey.DATE, true));
        assertThat(query("{\"order\":\"desc\",\"orderBy\":\"\"}").orderBy())
                .containsExactly(new PostOrder(OrderKey.DATE, false));
        assertThat(query("{\"order\":\"desc\",\"orderBy\":\"Title\"}").orderBy())
                .containsExactly(new PostOrder(OrderKey.DATE, false));
    }

    @Test
    void readMoreWhenTheCastLengthIsNotAboveTheLength() {
        // php: the read-more link replaces " [&hellip;]" unless PHP's (int) of the length is above the length
        for (String value : List.of(
                "0",
                "-1",
                "-3",
                "1",
                "\"3.7\"",
                "\"1e1\"",
                "\" 7\"",
                "\"7 \"",
                "2.5",
                "-0",
                "1e300",
                "1e400",
                "100",
                "\"-0\"",
                "9223372036854775808",
                "-9223372036854775808",
                "-9223372036854775809",
                "1e19",
                "9223372036854775807",
                "\"1e300\"",
                "\"9223372036854775806\"")) {
            assertThat(LatestPostsRenderer.readMore(json(value))).as(value).isTrue();
        }
        for (String value : List.of("-2.5", "\"-1e300\"", "\"-2.5\"")) {
            assertThat(LatestPostsRenderer.readMore(json(value))).as(value).isFalse();
        }
    }

    @Test
    void listClassesAsWordPressWritesThem() {
        Map<String, String> classes = new LinkedHashMap<>();
        classes.put("{\"postLayout\":\"grid\"}", " is-grid");
        classes.put("{\"columns\":3}", "");
        classes.put("{\"postLayout\":\"list\",\"columns\":3}", "");
        classes.put("{\"postLayout\":\"grid\",\"columns\":3}", " is-grid columns-3");
        classes.put("{\"postLayout\":\"grid\",\"columns\":\"3abc\"}", " is-grid columns-3abc");
        classes.put("{\"postLayout\":\"grid\",\"columns\":0}", " is-grid");
        classes.put("{\"postLayout\":\"grid\",\"columns\":\"0\"}", " is-grid");
        classes.put("{\"postLayout\":\"grid\",\"columns\":\"-0\"}", " is-grid columns-0");
        classes.put("{\"postLayout\":\"grid\",\"columns\":[1]}", " is-grid columns-array");
        classes.put("{\"postLayout\":\"grid\",\"columns\":{\"a\":1}}", " is-grid columns-array");
        classes.put("{\"postLayout\":\"grid\",\"columns\":\"3\\\" x=\\\"y\"}", " is-grid columns-3-xy");
        classes.put("{\"postLayout\":\"grid\",\"columns\":\"Ab C\"}", " is-grid columns-ab-c");
        classes.put("{\"postLayout\":\"GRID\",\"columns\":2}", "");
        classes.put("{\"postLayout\":[\"grid\"],\"columns\":2}", "");
        classes.put("{\"postLayout\":\"grid\",\"columns\":null}", " is-grid");
        classes.put("{\"postLayout\":\"grid\",\"columns\":true}", " is-grid columns-1");
        classes.put("{\"postLayout\":\"grid\",\"columns\":2.5}", " is-grid columns-2-5");
        classes.put("{\"layout\":{\"type\":\"grid\"}}", " is-grid");
        classes.put(
                "{\"layout\":{\"type\":\"grid\",\"columnCount\":2,\"minimumColumnWidth\":\"10rem\"}}",
                " is-grid columns-2 has-native-responsive-grid");
        classes.put(
                "{\"layout\":{\"type\":\"grid\",\"columnCount\":\"x\",\"minimumColumnWidth\":\"\"}}",
                " is-grid columns-x");
        classes.put("{\"layout\":{\"type\":\"flex\",\"columnCount\":2}}", "");
        classes.put(
                "{\"layout\":{\"type\":\"grid\",\"columnCount\":2},\"postLayout\":\"grid\",\"columns\":3}",
                " is-grid columns-2");
        classes.put(
                "{\"layout\":{\"type\":\"grid\",\"columnCount\":null,\"minimumColumnWidth\":\"5rem\"}}", " is-grid");
        classes.put("{\"layout\":{\"type\":\"grid\",\"columnCount\":0}}", " is-grid");
        classes.put("{\"layout\":{\"type\":\"grid\",\"columnCount\":\"3\\\" x=\\\"y\"}}", " is-grid columns-3-xy");
        classes.put("{\"layout\":{\"type\":\"grid\",\"columnCount\":2.5}}", " is-grid columns-2-5");
        classes.put("{\"layout\":{\"type\":\"grid\",\"columnCount\":true}}", " is-grid columns-1");
        classes.put("{\"layout\":{\"type\":\"grid\",\"columnCount\":\"-1\"}}", " is-grid columns-1");
        classes.put(
                "{\"layout\":{\"type\":\"grid\",\"columnCount\":\"0\",\"minimumColumnWidth\":\"5rem\"}}", " is-grid");
        classes.put(
                "{\"layout\":{\"type\":\"grid\",\"columnCount\":3,\"minimumColumnWidth\":0}}", " is-grid columns-3");
        classes.put(
                "{\"layout\":{\"type\":\"grid\",\"columnCount\":3,\"minimumColumnWidth\":\"0\"}}",
                " is-grid columns-3");
        classes.put("{\"layout\":{\"type\":\"grid\",\"columnCount\":\"Ab C\"}}", " is-grid columns-ab-c");
        classes.put("{\"layout\":{\"type\":\"grid\"},\"postLayout\":\"grid\",\"columns\":3}", " is-grid columns-3");
        classes.put("{\"layout\":{\"type\":\"flex\"},\"postLayout\":\"grid\",\"columns\":3}", "");
        classes.put(
                "{\"layout\":{\"type\":\"grid\",\"minimumColumnWidth\":\"5rem\"},\"postLayout\":\"grid\",\"columns\":3}",
                " is-grid columns-3 has-native-responsive-grid");
        classes.put("{\"layout\":{\"type\":\"grid\"},\"columns\":3}", " is-grid columns-3");
        classes.put("{\"layout\":{},\"postLayout\":\"grid\",\"columns\":3}", " is-grid columns-3");
        classes.put("{\"layout\":{\"columnCount\":2},\"postLayout\":\"grid\"}", " is-grid columns-2");
        classes.put("{\"layout\":{\"type\":\"default\"},\"postLayout\":\"grid\",\"columns\":3}", "");
        classes.put(
                "{\"layout\":{\"type\":\"grid\",\"columnCount\":0},\"postLayout\":\"grid\",\"columns\":3}", " is-grid");
        classes.put(
                "{\"layout\":{\"type\":\"grid\",\"minimumColumnWidth\":\"5rem\"},\"postLayout\":\"list\",\"columns\":3}",
                " is-grid columns-3 has-native-responsive-grid");
        classes.put("{\"layout\":{\"columnCount\":2,\"minimumColumnWidth\":\"5rem\"}}", "");
        classes.put(
                "{\"postLayout\":\"grid\",\"columns\":3,\"displayPostDate\":true,\"displayAuthor\":true}",
                " is-grid columns-3 has-dates has-author");
        classes.put("{\"displayPostDate\":\"true\",\"displayAuthor\":\"false\"}", " has-dates has-author");
        classes.put("{\"displayPostDate\":\"0\",\"displayAuthor\":\"0\"}", "");
        classes.put(
                "{\"layout\":{\"type\":\"constrained\"},\"postLayout\":\"grid\",\"columns\":3,"
                        + "\"style\":{\"elements\":{\"link\":{\"color\":{\"text\":\"#f00\"}}}},\"displayAuthor\":true,"
                        + "\"displayPostDate\":true}",
                " has-dates has-author has-link-color");
        classes.forEach((value, expected) -> assertThat(LatestPostsRenderer.listClasses(attributes(value)))
                .as(value)
                .isEqualTo("wp-block-latest-posts__list" + expected));
    }
}
