package org.quarkword.coreblocks.runtime.blocks;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.OptionalInt;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.quarkword.core.PostId;
import org.quarkword.core.UserId;
import org.quarkword.posts.OrderKey;
import org.quarkword.posts.PostOrder;
import org.quarkword.posts.PostQuery;
import org.quarkword.posts.TaxClause;
import org.quarkword.posts.TaxQuery;

/**
 * The Query block's query as WordPress 7.1.3 builds it from the block context, with the values its php runs show (the
 * arguments its {@code WP_Query} receives and the SQL it runs), on a site whose sticky posts are 6 and 5, whose
 * {@code posts_per_page} option is 10, and whose cap on a page is 100.
 */
class QueryBlockVarsTest {

    private static final ObjectMapper JSON = new ObjectMapper();

    private static final List<String> FORMATS =
            List.of("standard", "aside", "chat", "gallery", "link", "image", "quote", "status", "video", "audio");

    private static QueryBlockVars.QueryEnvironment site(List<PostId> sticky, long globalPost, long option) {
        return new QueryBlockVars.QueryEnvironment(
                sticky,
                globalPost,
                100,
                type -> type.equals("post") || type.equals("page"),
                type -> type.equals("page"),
                taxonomy -> Set.of("category", "post_tag", "post_format").contains(taxonomy),
                Set.copyOf(FORMATS),
                option);
    }

    private static final QueryBlockVars.QueryEnvironment SITE = site(List.of(PostId.of(6), PostId.of(5)), 0, 10);

    private static QueryBlockVars.BlockQuery build(String query, long page) throws Exception {
        return QueryBlockVars.build(query == null ? null : JSON.readTree(query), page, SITE);
    }

    private static PostQuery query(String query, long page) throws Exception {
        return build(query, page).query();
    }

    private static PostQuery query(String query) throws Exception {
        return query(query, 1);
    }

    private static PostOrder desc(OrderKey key) {
        return new PostOrder(key, false);
    }

    private static PostOrder asc(OrderKey key) {
        return new PostOrder(key, true);
    }

    @Test
    void noContextGivesTheFiveDefaults() throws Exception {
        for (String context : new String[] {null, "\"x\"", "[]", "{}", "5"}) {
            QueryBlockVars.BlockQuery built = build(context, 2);
            PostQuery query = built.query();
            assertThat(built.matchesNothing()).as(context).isFalse();
            assertThat(query.types()).as(context).containsExactly("post");
            assertThat(query.orderBy()).as(context).containsExactly(desc(OrderKey.DATE));
            assertThat(query.postNotIn()).as(context).isEmpty();
            assertThat(query.taxQuery().isEmpty()).as(context).isTrue();
            assertThat(query.stickyFirst()).as(context).isTrue();
            assertThat(query.topLevelTermArchive()).as(context).isTrue();
            // never paged: the option's size on the first page, whatever the page asked for
            assertThat(query.perPage()).as(context).isEqualTo(OptionalInt.of(10));
            assertThat(query.offset()).as(context).isEmpty();
            assertThat(query.page()).as(context).isEqualTo(1);
            assertThat(built.perPage()).as(context).isEqualTo(10);
        }
    }

    @Test
    void postTypeMustBeAViewableText() throws Exception {
        assertThat(query("{\"postType\":\"page\"}").types()).containsExactly("page");
        assertThat(query("{\"postType\":\"wp_block\"}").types()).containsExactly("post");
        assertThat(query("{\"postType\":\"nope\"}").types()).containsExactly("post");
        assertThat(query("{\"postType\":[\"page\"]}").types()).containsExactly("post");
        assertThat(query("{\"postType\":\"\"}").types()).containsExactly("post");
    }

    @Test
    void stickyOnlyExcludeIgnoreAndTheRest() throws Exception {
        QueryBlockVars.BlockQuery only = build("{\"sticky\":\"only\"}", 1);
        assertThat(only.matchesNothing()).isFalse();
        assertThat(only.query().postIn()).containsExactly(PostId.of(6), PostId.of(5));
        assertThat(only.query().stickyFirst()).isFalse();
        QueryBlockVars.BlockQuery none =
                QueryBlockVars.build(JSON.readTree("{\"sticky\":\"only\"}"), 1, site(List.of(), 0, 10));
        assertThat(none.matchesNothing()).isTrue();
        assertThat(none.query().postIn()).isEmpty();
        PostQuery exclude = query("{\"sticky\":\"exclude\",\"exclude\":[16]}");
        assertThat(exclude.postNotIn()).containsExactlyInAnyOrder(PostId.of(6), PostId.of(5), PostId.of(16));
        assertThat(exclude.stickyFirst()).isTrue();
        assertThat(query("{\"sticky\":\"ignore\"}").stickyFirst()).isFalse();
        for (String other : new String[] {"\"\"", "\"x\"", "\"ONLY\"", "[\"only\"]", "true", "null"}) {
            PostQuery query = query("{\"sticky\":" + other + "}");
            assertThat(query.stickyFirst()).as(other).isTrue();
            assertThat(query.postIn()).as(other).isEmpty();
            assertThat(query.postNotIn()).as(other).isEmpty();
        }
    }

    @Test
    void perPageAndOffsetAsWordPressReadsThem() throws Exception {
        record Paging(String perPage, String offset, long page, OptionalInt size, OptionalInt start) {}
        List<Paging> cases = new ArrayList<>();
        // a numeric perPage pages with an offset: size × (page − 1) + absint(offset)
        cases.add(new Paging("3", "2", 2, OptionalInt.of(3), OptionalInt.of(5)));
        cases.add(new Paging("-2", "-2", 1, OptionalInt.of(2), OptionalInt.of(2)));
        cases.add(new Paging("\"3.7\"", "0", 2, OptionalInt.of(3), OptionalInt.of(3)));
        cases.add(new Paging("\"1e1\"", "0", 2, OptionalInt.of(10), OptionalInt.of(10)));
        cases.add(new Paging("\" 7\"", "0", 2, OptionalInt.of(7), OptionalInt.of(7)));
        cases.add(new Paging("\"-3.7\"", "0", 2, OptionalInt.of(3), OptionalInt.of(3)));
        // 0 takes the option as the size and keeps 0 for the start: every page is the first
        cases.add(new Paging("0", "0", 2, OptionalInt.of(10), OptionalInt.of(0)));
        cases.add(new Paging("-0", "0", 2, OptionalInt.of(10), OptionalInt.of(0)));
        cases.add(new Paging("1e400", "0", 2, OptionalInt.of(10), OptionalInt.of(0)));
        // not numeric: the option's size, never paged
        for (String junk : new String[] {"null", "\"abc\"", "\"7abc\"", "true", "[3]", "{\"a\":3}", "\"\""}) {
            cases.add(new Paging(junk, "0", 2, OptionalInt.of(10), OptionalInt.empty()));
        }
        // the offset's own casts, with perPage 3 on page 2
        cases.add(new Paging("3", "\"3.7\"", 2, OptionalInt.of(3), OptionalInt.of(6)));
        cases.add(new Paging("3", "\"1e1\"", 2, OptionalInt.of(3), OptionalInt.of(13)));
        cases.add(new Paging("3", "\" 7\"", 2, OptionalInt.of(3), OptionalInt.of(10)));
        cases.add(new Paging("3", "\"7abc\"", 2, OptionalInt.of(3), OptionalInt.of(3)));
        cases.add(new Paging("3", "-0", 2, OptionalInt.of(3), OptionalInt.of(3)));
        cases.add(new Paging("3", "1e400", 2, OptionalInt.of(3), OptionalInt.of(3)));
        cases.add(new Paging("3", "true", 2, OptionalInt.of(3), OptionalInt.of(3)));
        cases.add(new Paging("3", "[3]", 2, OptionalInt.of(3), OptionalInt.of(3)));
        cases.add(new Paging("3", "\"abc\"", 2, OptionalInt.of(3), OptionalInt.of(3)));
        cases.add(new Paging("3", "-2", 2, OptionalInt.of(3), OptionalInt.of(5)));
        for (Paging c : cases) {
            String label = c.perPage() + " " + c.offset() + " " + c.page();
            QueryBlockVars.BlockQuery built =
                    build("{\"perPage\":" + c.perPage() + ",\"offset\":" + c.offset() + "}", c.page());
            assertThat(built.query().perPage()).as(label).isEqualTo(c.size());
            assertThat(built.query().offset()).as(label).isEqualTo(c.start());
            assertThat(built.query().page()).as(label).isEqualTo(1);
            assertThat(built.perPage()).as(label).isEqualTo(c.size().getAsInt());
        }
    }

    @Test
    void pageArithmetic() throws Exception {
        // page −2 with perPage 3: |3 × −3| = 9
        assertThat(query("{\"perPage\":3}", -2).offset()).isEqualTo(OptionalInt.of(9));
        // page 0 (a page key of "abc"): |3 × −1| = 3
        assertThat(query("{\"perPage\":3}", 0).offset()).isEqualTo(OptionalInt.of(3));
        // a page whose start leaves PHP's integer range, or Java's, is beyond the last page
        int beyond = Integer.MAX_VALUE;
        assertThat(query("{\"perPage\":3}", Long.MAX_VALUE).offset()).isEqualTo(OptionalInt.of(beyond));
        assertThat(query("{\"perPage\":3}", Long.MIN_VALUE).offset()).isEqualTo(OptionalInt.of(beyond));
        assertThat(query("{\"perPage\":3}", 3_000_000_000L).offset()).isEqualTo(OptionalInt.of(beyond));
        assertThat(query("{\"perPage\":3,\"offset\":9223372036854775807}", 2).offset())
                .isEqualTo(OptionalInt.of(beyond));
        assertThat(query("{\"perPage\":3,\"offset\":9223372036854775808}", 2).offset())
                .isEqualTo(OptionalInt.of(beyond));
        // with perPage 0 the start stays the offset, whatever the page
        assertThat(query("{\"perPage\":0}", Long.MAX_VALUE).offset()).isEqualTo(OptionalInt.of(0));
        // a start within the range
        assertThat(query("{\"perPage\":3}", 715_827_883L).offset()).isEqualTo(OptionalInt.of(2_147_483_646));
        assertThat(query("{\"perPage\":3}", 715_827_884L).offset()).isEqualTo(OptionalInt.of(beyond));
    }

    @Test
    void thePageSizeIsCapped() throws Exception {
        assertThat(query("{\"perPage\":100000000000}").perPage()).isEqualTo(OptionalInt.of(100));
        assertThat(query("{\"perPage\":9223372036854775807}").perPage()).isEqualTo(OptionalInt.of(100));
        assertThat(query("{\"perPage\":9223372036854775808}").perPage()).isEqualTo(OptionalInt.of(100));
        assertThat(query("{\"perPage\":-9223372036854775808}").perPage()).isEqualTo(OptionalInt.of(100));
        // the capped size pages: page 2 starts after the first 100
        assertThat(query("{\"perPage\":100000000000}", 2).offset()).isEqualTo(OptionalInt.of(100));
        // the option is capped too, and its -1 (no paging) is the cap; its 0 is 1
        for (long option : new long[] {-1, 250}) {
            QueryBlockVars.BlockQuery built =
                    QueryBlockVars.build(JSON.readTree("{\"perPage\":0}"), 1, site(List.of(), 0, option));
            assertThat(built.query().perPage()).as("option %d", option).isEqualTo(OptionalInt.of(100));
            assertThat(built.perPage()).as("option %d", option).isEqualTo(100);
        }
        QueryBlockVars.BlockQuery one =
                QueryBlockVars.build(JSON.readTree("{\"perPage\":null}"), 1, site(List.of(), 0, 0));
        assertThat(one.query().perPage()).isEqualTo(OptionalInt.of(1));
        QueryBlockVars.BlockQuery abs = QueryBlockVars.build(JSON.readTree("{}"), 1, site(List.of(), 0, -7));
        assertThat(abs.query().perPage()).isEqualTo(OptionalInt.of(7));
    }

    @Test
    void theTotalCountsWithWordPressesPageSize() throws Exception {
        // query-total divides by the size the query runs with, except that an option of -1 stays -1 whenever the
        // query takes the option (perPage absent, null, not numeric or 0), as posts_per_page keeps it
        String[] takesOption = {
            "{}", "{\"perPage\":null}", "{\"perPage\":\"abc\"}", "{\"perPage\":0}", "{\"perPage\":\"0\"}"
        };
        for (String context : takesOption) {
            QueryBlockVars.BlockQuery all = QueryBlockVars.build(JSON.readTree(context), 2, site(List.of(), 0, -1));
            assertThat(all.totalPerPage()).as(context).isEqualTo(-1);
            assertThat(all.perPage()).as(context).isEqualTo(100);
            assertThat(QueryBlockVars.build(JSON.readTree(context), 2, site(List.of(), 0, -5))
                            .totalPerPage())
                    .as(context)
                    .isEqualTo(5);
            assertThat(QueryBlockVars.build(JSON.readTree(context), 2, site(List.of(), 0, 0))
                            .totalPerPage())
                    .as(context)
                    .isEqualTo(1);
        }
        // a saved size of its own is kept, the option's -1 aside; above the cap it is the cap
        assertThat(QueryBlockVars.build(JSON.readTree("{\"perPage\":3}"), 2, site(List.of(), 0, -1))
                        .totalPerPage())
                .isEqualTo(3);
        assertThat(QueryBlockVars.build(JSON.readTree("{\"perPage\":-2}"), 2, site(List.of(), 0, -1))
                        .totalPerPage())
                .isEqualTo(2);
        assertThat(build("{\"perPage\":500}", 1).totalPerPage()).isEqualTo(100);
        // a perPage of 0 taking the option's -1 pages nothing: no start, the offset and the page ignored
        for (String context : List.of("{\"perPage\":0,\"offset\":20}", "{\"perPage\":\"0\",\"offset\":2}")) {
            PostQuery all = QueryBlockVars.build(JSON.readTree(context), 2, site(List.of(), 0, -1))
                    .query();
            assertThat(all.offset()).as(context).isEmpty();
            assertThat(all.perPage()).as(context).isEqualTo(OptionalInt.of(100));
        }
        // the option as WP_Query normalises it, uncapped
        assertThat(QueryBlockVars.optionPerPage(-1)).isEqualTo(-1);
        assertThat(QueryBlockVars.optionPerPage(0)).isEqualTo(1);
        assertThat(QueryBlockVars.optionPerPage(-3)).isEqualTo(3);
        assertThat(QueryBlockVars.optionPerPage(4)).isEqualTo(4);
        assertThat(QueryBlockVars.optionPerPage(250)).isEqualTo(250);
        assertThat(QueryBlockVars.optionPerPage(Long.MIN_VALUE)).isEqualTo(Long.MAX_VALUE);
    }

    @Test
    void categoryIdsAndTheTwoTaxQueryForms() throws Exception {
        // old form: the terms themselves; non-viewable and unknown taxonomies skipped, categoryIds still used
        assertThat(query("{\"taxQuery\":{\"nav_menu\":[1],\"bogus\":[2]},\"categoryIds\":[2]}")
                        .taxQuery())
                .isEqualTo(new TaxQuery(
                        TaxClause.Relation.AND,
                        List.of(new TaxClause.Terms("category", List.of(2L), false, TaxClause.Operator.IN))));
        assertThat(query("{\"categoryIds\":[\"2\"],\"tagIds\":[\"6\"]}").taxQuery())
                .isEqualTo(new TaxQuery(
                        TaxClause.Relation.AND,
                        List.of(
                                new TaxClause.Terms("category", List.of(2L), false, TaxClause.Operator.IN),
                                new TaxClause.Terms("post_tag", List.of(6L), false, TaxClause.Operator.IN))));
        assertThat(query("{\"taxQuery\":{\"category\":[2]}}").taxQuery())
                .isEqualTo(new TaxQuery(
                        TaxClause.Relation.AND,
                        List.of(new TaxClause.Terms("category", List.of(2L), false, TaxClause.Operator.IN))));
        // new form: include, then exclude
        assertThat(query("{\"taxQuery\":{\"include\":{\"post_tag\":[6]},\"exclude\":{\"category\":[3]}}}")
                        .taxQuery())
                .isEqualTo(new TaxQuery(
                        TaxClause.Relation.AND,
                        List.of(
                                new TaxClause.Terms("post_tag", List.of(6L), false, TaxClause.Operator.IN),
                                new TaxClause.Terms("category", List.of(3L), false, TaxClause.Operator.NOT_IN))));
        // another key next to include makes the old form, where "include" names no taxonomy
        assertThat(query("{\"taxQuery\":{\"include\":{\"category\":[2]},\"post_tag\":[7]}}")
                        .taxQuery())
                .isEqualTo(new TaxQuery(
                        TaxClause.Relation.AND,
                        List.of(new TaxClause.Terms("post_tag", List.of(7L), false, TaxClause.Operator.IN))));
        // an include that is a list names taxonomies 0, 1…: none
        assertThat(query("{\"taxQuery\":{\"include\":[2]}}").taxQuery().isEmpty())
                .isTrue();
        // a list given as an object is read by its values
        assertThat(query("{\"taxQuery\":{\"category\":{\"a\":2}}}").taxQuery())
                .isEqualTo(new TaxQuery(
                        TaxClause.Relation.AND,
                        List.of(new TaxClause.Terms("category", List.of(2L), false, TaxClause.Operator.IN))));
        // a list whose ids are all 0 keeps its clause, which matches nothing (or excludes nothing)
        assertThat(query("{\"categoryIds\":[\"x\"]}").taxQuery())
                .isEqualTo(new TaxQuery(
                        TaxClause.Relation.AND,
                        List.of(new TaxClause.Terms("category", List.of(), false, TaxClause.Operator.IN))));
        assertThat(query("{\"taxQuery\":{\"post_format\":[\"x\"]}}").taxQuery())
                .isEqualTo(new TaxQuery(
                        TaxClause.Relation.AND,
                        List.of(new TaxClause.Terms("post_format", List.of(), false, TaxClause.Operator.IN))));
        assertThat(query("{\"taxQuery\":{\"exclude\":{\"category\":[\"x\"]}}}").taxQuery())
                .isEqualTo(new TaxQuery(
                        TaxClause.Relation.AND,
                        List.of(new TaxClause.Terms("category", List.of(), false, TaxClause.Operator.NOT_IN))));
    }

    @Test
    void idListsOfTheWrongTypeCountAsAbsent() throws Exception {
        // WordPress stops the page with a type error for each
        assertThat(query("{\"exclude\":\"5\"}").postNotIn()).isEmpty();
        assertThat(query("{\"postType\":\"page\",\"parents\":\"18\"}").parentIn())
                .isEmpty();
        assertThat(query("{\"categoryIds\":\"2\"}").taxQuery().isEmpty()).isTrue();
        assertThat(query("{\"tagIds\":6}").taxQuery().isEmpty()).isTrue();
        assertThat(query("{\"taxQuery\":{\"category\":\"2\"}}").taxQuery().isEmpty())
                .isTrue();
        assertThat(query("{\"taxQuery\":{\"include\":{\"category\":\"2\"}}}")
                        .taxQuery()
                        .isEmpty())
                .isTrue();
        // an order that is a list or an object: newest first
        assertThat(query("{\"orderBy\":\"title\",\"order\":[\"x\"]}").orderBy()).containsExactly(desc(OrderKey.TITLE));
        assertThat(query("{\"orderBy\":\"title\",\"order\":{\"a\":\"asc\"}}").orderBy())
                .containsExactly(desc(OrderKey.TITLE));
    }

    @Test
    void formats() throws Exception {
        assertThat(query("{\"format\":[\"aside\"]}").taxQuery())
                .isEqualTo(new TaxQuery(
                        TaxClause.Relation.OR,
                        List.of(new TaxClause.Slugs("post_format", List.of("post-format-aside")))));
        assertThat(query("{\"format\":[\"standard\"]}").taxQuery())
                .isEqualTo(new TaxQuery(TaxClause.Relation.OR, List.of(new TaxClause.NotExists("post_format"))));
        assertThat(query("{\"format\":[\"bogus\"]}").taxQuery().isEmpty()).isTrue();
        assertThat(query("{\"format\":\"aside\"}").taxQuery().isEmpty()).isTrue();
        // an object is a PHP array too
        assertThat(query("{\"format\":{\"a\":\"aside\"}}").taxQuery())
                .isEqualTo(new TaxQuery(
                        TaxClause.Relation.OR,
                        List.of(new TaxClause.Slugs("post_format", List.of("post-format-aside")))));
        assertThat(query("{\"format\":[\"aside\",5,[\"x\"]]}").taxQuery())
                .isEqualTo(new TaxQuery(
                        TaxClause.Relation.OR,
                        List.of(new TaxClause.Slugs("post_format", List.of("post-format-aside")))));
        // next to other clauses: the clauses and the formats are two groups under AND
        assertThat(query("{\"format\":[\"standard\",\"aside\"],\"taxQuery\":{\"category\":[5]}}")
                        .taxQuery())
                .isEqualTo(new TaxQuery(
                        TaxClause.Relation.AND,
                        List.of(
                                new TaxClause.Group(
                                        TaxClause.Relation.AND,
                                        List.of(new TaxClause.Terms(
                                                "category", List.of(5L), false, TaxClause.Operator.IN))),
                                new TaxClause.Group(
                                        TaxClause.Relation.OR,
                                        List.of(
                                                new TaxClause.NotExists("post_format"),
                                                new TaxClause.Slugs("post_format", List.of("post-format-aside")))))));
    }

    @Test
    void idsAreReadAsWordPressReadsThem() throws Exception {
        // PHP's (int), then its absolute value; 0 dropped
        assertThat(query("{\"exclude\":[16,\"x\",-3,\"15abc\"]}").postNotIn())
                .containsExactlyInAnyOrder(PostId.of(16), PostId.of(3), PostId.of(15));
        assertThat(query("{\"exclude\":[\"16abc\",15.7,\" 13\",true,[\"x\"],0,\"0\",null,9223372036854775807]}")
                        .postNotIn())
                .containsExactlyInAnyOrder(
                        PostId.of(16), PostId.of(15), PostId.of(13), PostId.of(1), PostId.of(Long.MAX_VALUE));
        assertThat(query("{\"exclude\":{\"a\":16}}").postNotIn()).containsExactly(PostId.of(16));
        assertThat(query("{\"exclude\":[16,16,\"14\"]}").postNotIn())
                .containsExactlyInAnyOrder(PostId.of(16), PostId.of(14));
        // post_parent__in [18, 0]: the children of 18 and every top-level page
        PostQuery parents = query("{\"postType\":\"page\",\"parents\":[18,18,\"x\"]}");
        assertThat(parents.parentIn()).containsExactly(PostId.of(18));
        assertThat(parents.parentInTopLevel()).isTrue();
        assertThat(query("{\"postType\":\"page\",\"parents\":{\"a\":18}}").parentIn())
                .containsExactly(PostId.of(18));
        PostQuery junk = query("{\"postType\":\"page\",\"parents\":[\"x\"]}");
        assertThat(junk.parentIn()).isEmpty();
        assertThat(junk.parentInTopLevel()).isTrue();
        assertThat(query("{\"postType\":\"page\",\"parents\":[-18]}").parentIn())
                .containsExactly(PostId.of(18));
        PostQuery casts = query("{\"postType\":\"page\",\"parents\":[\"18abc\",true,null,2.5]}");
        assertThat(casts.parentIn()).containsExactlyInAnyOrder(PostId.of(18), PostId.of(1), PostId.of(2));
        assertThat(casts.parentInTopLevel()).isTrue();
        // parents only for a hierarchical type
        QueryBlockVars.BlockQuery posts = build("{\"postType\":\"post\",\"parents\":[\"x\"]}", 1);
        assertThat(posts.query().parentIn()).isEmpty();
        assertThat(posts.query().parentInTopLevel()).isFalse();
        // term ids alike
        assertThat(query("{\"categoryIds\":[-2,\"5abc\"]}").taxQuery())
                .isEqualTo(new TaxQuery(
                        TaxClause.Relation.AND,
                        List.of(new TaxClause.Terms("category", List.of(2L, 5L), false, TaxClause.Operator.IN))));
        assertThat(query("{\"tagIds\":[true,\"8.9\"]}").taxQuery())
                .isEqualTo(new TaxQuery(
                        TaxClause.Relation.AND,
                        List.of(new TaxClause.Terms("post_tag", List.of(1L, 8L), false, TaxClause.Operator.IN))));
        // nothing is ever left out of a query by its ids alone
        assertThat(build("{\"postType\":\"page\",\"parents\":[-3],\"author\":\"3abc\"}", 1)
                        .matchesNothing())
                .isFalse();
    }

    @Test
    void authors() throws Exception {
        assertThat(query("{\"author\":\"3,x,0\"}").authorIn()).containsExactly(UserId.of(3));
        PostQuery one = query("{\"author\":2}");
        assertThat(one.author()).contains(UserId.of(2));
        assertThat(one.authorIn()).isEmpty();
        assertThat(query("{\"author\":[2,\"3\"]}").authorIn()).containsExactlyInAnyOrder(UserId.of(2), UserId.of(3));
        assertThat(query("{\"author\":{\"a\":2,\"b\":\"3\"}}").authorIn())
                .containsExactlyInAnyOrder(UserId.of(2), UserId.of(3));
        for (String none : new String[] {"-1", "0", "2.5", "true", "\"\"", "\"0\"", "\"x,0\"", "[\"x\"]", "null"}) {
            QueryBlockVars.BlockQuery built = build("{\"author\":" + none + "}", 1);
            assertThat(built.query().author()).as(none).isEmpty();
            assertThat(built.query().authorIn()).as(none).isEmpty();
        }
        // each id as PHP's (int), then its absolute value
        assertThat(query("{\"author\":\"3abc\"}").authorIn()).containsExactly(UserId.of(3));
        assertThat(query("{\"author\":[-2]}").authorIn()).containsExactly(UserId.of(2));
        assertThat(query("{\"author\":\"-2\"}").authorIn()).containsExactly(UserId.of(2));
        assertThat(query("{\"author\":[\"3abc\",\" 2\",2.9,true,[\"x\"]]}").authorIn())
                .containsExactlyInAnyOrder(UserId.of(3), UserId.of(2), UserId.of(1));
        assertThat(query("{\"author\":\" 3x,1e0,0x2\"}").authorIn())
                .containsExactlyInAnyOrder(UserId.of(3), UserId.of(1));
    }

    @Test
    void orderAndOrderBy() throws Exception {
        assertThat(query("{\"orderBy\":\"post_title DESC, (SELECT SLEEP(1))\"}").orderBy())
                .containsExactly(desc(OrderKey.TITLE));
        assertThat(query("{\"orderBy\":\"title date\",\"order\":\"bogus\"}").orderBy())
                .containsExactly(desc(OrderKey.TITLE), desc(OrderKey.DATE));
        assertThat(query("{\"orderBy\":\"title\",\"order\":\"asc\"}").orderBy()).containsExactly(asc(OrderKey.TITLE));
        for (String descending : new String[] {"5", "true", "\"ASC \"", "null", "\"a\u017fc\""}) {
            assertThat(query("{\"orderBy\":\"title\",\"order\":" + descending + "}")
                            .orderBy())
                    .as(descending)
                    .containsExactly(desc(OrderKey.TITLE));
        }
        assertThat(query("{\"orderBy\":5,\"order\":\"asc\"}").orderBy()).containsExactly(asc(OrderKey.DATE));
        assertThat(query("{\"orderBy\":true,\"order\":\"asc\"}").orderBy()).containsExactly(asc(OrderKey.DATE));
        assertThat(query("{\"orderBy\":null,\"order\":\"asc\"}").orderBy()).containsExactly(asc(OrderKey.DATE));
        assertThat(query("{\"orderBy\":[\"title\"],\"order\":\"asc\"}").orderBy())
                .containsExactly(asc(OrderKey.NONE));
        assertThat(query("{\"orderBy\":{\"title\":\"ASC\"}}").orderBy()).containsExactly(asc(OrderKey.TITLE));
        assertThat(query("{\"orderBy\":{\"title\":5},\"order\":\"asc\"}").orderBy())
                .containsExactly(desc(OrderKey.TITLE));
    }

    @Test
    void searchAndRelevance() throws Exception {
        PostQuery relevance = query("{\"search\":\"o\",\"orderBy\":\"relevance\"}");
        assertThat(relevance.search()).contains("o");
        assertThat(relevance.orderBy()).containsExactly(desc(OrderKey.RELEVANCE), desc(OrderKey.DATE));
        assertThat(query("{\"search\":\"o\",\"orderBy\":\"\"}").orderBy())
                .containsExactly(desc(OrderKey.RELEVANCE), desc(OrderKey.DATE));
        assertThat(query("{\"search\":\"o\",\"orderBy\":\"relevance\",\"order\":\"asc\"}")
                        .orderBy())
                .containsExactly(asc(OrderKey.RELEVANCE), asc(OrderKey.DATE));
        assertThat(query("{\"search\":\"o\",\"orderBy\":\"date\"}").orderBy()).containsExactly(desc(OrderKey.DATE));
        assertThat(query("{\"search\":\"o\",\"orderBy\":\"title relevance\",\"order\":\"asc\"}")
                        .orderBy())
                .containsExactly(asc(OrderKey.TITLE));
        // no search: relevance is dropped
        assertThat(query("{\"orderBy\":\"relevance\"}").orderBy()).containsExactly(desc(OrderKey.DATE));
        // a number or true is searched as PHP prints it; a list or object is a search of nothing
        assertThat(query("{\"search\":5}").search()).contains("5");
        // WP_Query strips slashes from every search
        assertThat(query("{\"search\":\"al\\\\pha\"}").search()).contains("alpha");
        assertThat(query("{\"search\":\"C:\\\\alpha\"}").search()).contains("C:alpha");
        assertThat(query("{\"search\":\"a\\\\\\\\b\\\\0c\\\\\"}").search()).contains("a\\b\u0000c");
        assertThat(query("{\"search\":true}").search()).contains("1");
        assertThat(query("{\"search\":[\"alpha\"]}").search()).contains("");
        assertThat(query("{\"search\":{\"a\":\"o\"}}").search()).contains("");
        for (String none : new String[] {"\"\"", "\"0\"", "0", "false", "null", "[]"}) {
            assertThat(query("{\"search\":" + none + "}").search()).as(none).isEmpty();
        }
    }

    @Test
    void aPostListKeyAmongOthersTakesItsDirection() throws Exception {
        // sticky 6 then 5; WordPress: FIELD(ID, 6, 5) DESC, post_title DESC
        PostQuery among = query("{\"sticky\":\"only\",\"orderBy\":\"post__in title\",\"order\":\"desc\"}");
        assertThat(among.postIn()).containsExactly(PostId.of(5), PostId.of(6));
        assertThat(among.orderBy()).containsExactly(asc(OrderKey.POST_IN), desc(OrderKey.TITLE));
        // alone it has no direction: FIELD(ID, 6, 5)
        PostQuery alone = query("{\"sticky\":\"only\",\"orderBy\":\"post__in\",\"order\":\"desc\"}");
        assertThat(alone.postIn()).containsExactly(PostId.of(6), PostId.of(5));
        assertThat(alone.orderBy()).containsExactly(asc(OrderKey.POST_IN), asc(OrderKey.DATE));
    }

    @Test
    void excludeCurrentTakesTheGlobalPost() throws Exception {
        QueryBlockVars.QueryEnvironment onMike = site(List.of(), 14, 10);
        assertThat(QueryBlockVars.build(JSON.readTree("{\"excludeCurrent\":true}"), 1, onMike)
                        .query()
                        .postNotIn())
                .containsExactly(PostId.of(14));
        assertThat(QueryBlockVars.build(JSON.readTree("{\"excludeCurrent\":\"0\"}"), 1, onMike)
                        .query()
                        .postNotIn())
                .isEmpty();
        assertThat(query("{\"excludeCurrent\":true}").postNotIn()).isEmpty();
    }

    @Test
    void idListsKeepTheirFirstTenThousandDistinctIds() throws Exception {
        StringBuilder many = new StringBuilder("[");
        for (int i = 1; i <= 20_000; i++) {
            many.append(i == 1 ? "" : ",").append(i).append(',').append(i);
        }
        many.append(']');
        assertThat(query("{\"exclude\":" + many + "}").postNotIn())
                .hasSize(10_000)
                .contains(PostId.of(10_000));
        assertThat(query("{\"exclude\":" + many + "}").postNotIn()).doesNotContain(PostId.of(10_001));
        assertThat(query("{\"author\":" + many + "}").authorIn()).hasSize(10_000);
        assertThat(query("{\"postType\":\"page\",\"parents\":" + many + "}").parentIn())
                .hasSize(10_000);
        // the term clauses of one query share the 10,000
        TaxQuery terms = query(
                        "{\"categoryIds\":" + many + ",\"tagIds\":[1,2,3],\"taxQuery\":{\"post_tag\":" + many + "}}")
                .taxQuery();
        assertThat(terms.clauses()).hasSize(3);
        assertThat(((TaxClause.Terms) terms.clauses().get(0)).termIds()).hasSize(10_000);
        assertThat(((TaxClause.Terms) terms.clauses().get(1)).termIds()).isEmpty();
        assertThat(((TaxClause.Terms) terms.clauses().get(2)).termIds()).isEmpty();
        TaxQuery shared =
                query("{\"categoryIds\":[1,2,3],\"tagIds\":" + many + "}").taxQuery();
        assertThat(((TaxClause.Terms) shared.clauses().get(1)).termIds()).hasSize(9_997);
    }

    @Test
    void aHugeContextStaysLinear() throws Exception {
        // about 1 MB of ids, a NUL-laden 1 MB taxonomy name and a 1 MB order
        StringBuilder ids = new StringBuilder("[");
        for (int i = 1; i <= 150_000; i++) {
            ids.append(i == 1 ? "" : ",").append(i);
        }
        ids.append(']');
        // a name longer than a JSON parser's default limit, as a stored context could hold it
        String name = "category\u0000".repeat(100_000);
        ObjectNode context = (ObjectNode) JSON.readTree("{\"exclude\":" + ids + ",\"order\":\"" + "a".repeat(1_000_000)
                + "\",\"orderBy\":\"" + "title ".repeat(150_000) + "\"}");
        context.putObject("taxQuery").set(name, JSON.readTree(ids.toString()));
        PostQuery query = assertTimeoutPreemptively(
                Duration.ofSeconds(10),
                () -> QueryBlockVars.build(context, 1, SITE).query());
        assertThat(query.postNotIn()).hasSize(10_000);
        assertThat(query.taxQuery().isEmpty()).isTrue();
        assertThat(query.orderBy().get(0)).isEqualTo(desc(OrderKey.TITLE));
    }
}
