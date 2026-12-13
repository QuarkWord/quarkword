package org.quarkword.coreblocks.runtime.blocks;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.TextNode;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Predicate;
import org.quarkword.core.PostId;
import org.quarkword.core.UserId;
import org.quarkword.posts.OrderKey;
import org.quarkword.posts.PostOrder;
import org.quarkword.posts.PostOrders;
import org.quarkword.posts.PostQuery;
import org.quarkword.posts.TaxClause;
import org.quarkword.posts.TaxQuery;

/**
 * WordPress's {@code build_query_vars_from_query_block}: the Query block's {@code query} context and the page shown,
 * turned into the posts query WordPress's {@code WP_Query} runs for it. Every query block (post-template, the
 * pagination links, no-results and total) builds its query here and nowhere else.
 *
 * <p>The rules, in WordPress's order:
 *
 * <ul>
 *   <li>Defaults: posts of type {@code post}, newest first, sticky posts put first as WordPress's main query puts them
 *       ({@link PostQuery#stickyFirst()}), on every page, since the query pages with an offset and never leaves the
 *       first page. A {@code query} that is not an object counts as absent: the defaults alone.
 *   <li>{@code postType}: a text naming a viewable type, else {@code post}.
 *   <li>{@code sticky}: {@code only} lists the sticky posts alone (nothing when there are none), {@code exclude} leaves
 *       them out, {@code ignore} puts none first; any other value keeps the default.
 *   <li>{@code exclude} and {@code excludeCurrent}: the ids left out, and the global post's id when the flag is truthy.
 *   <li>{@code perPage} and {@code offset}: only for a numeric {@code perPage}, PHP's {@code absint} of it, capped at
 *       {@code maxItems}; 0 takes the site's {@code posts_per_page} option, capped too. The start is {@code perPage ×
 *       (page − 1) + absint(offset)} with the capped {@code perPage} (0 stays 0), taken as its absolute value; a start
 *       beyond PHP's or Java's integer range is beyond the last page, where only the sticky posts can still show. A
 *       {@code perPage} of 0 with an option of -1 (every post) has no start: WordPress then pages nothing. A
 *       {@code perPage} that is absent or not numeric never pages: the option's size, page 1, whatever the page.
 *   <li>{@code categoryIds}, {@code tagIds} and {@code taxQuery} (the old form, taxonomy to ids, or the new one,
 *       {@code include} and {@code exclude} of those): one clause per viewable taxonomy with a non-empty list, the
 *       terms themselves only (no children). A clause whose ids are all 0 still matches nothing, as WordPress's empty
 *       list does, and an exclusion of none excludes nothing.
 *   <li>Every id of a list is read as WordPress reads it: PHP's {@code (int)}, then its absolute value
 *       ({@code "15abc"} is 15, {@code -3} is 3, {@code 2.9} is 2, {@code true} is 1); 0 is dropped, except that a
 *       parent of 0 (from {@code "x"} too) means the top-level posts.
 *   <li>{@code format}: a list whose texts are format slugs; {@code standard} means no format. With other term
 *       clauses the formats are one more condition next to them.
 *   <li>{@code order}: {@code ASC} or {@code DESC} in any ASCII case, else {@code DESC}; {@code orderBy} as WordPress
 *       reads it ({@link PostOrders}); a search ordered by {@code relevance} or by nothing is ranked first.
 *   <li>{@code author}: a list or a comma-separated text of ids, or one id above 0 (an author's archive).
 *   <li>{@code search}: a non-empty text (or a number, as PHP prints it).
 *   <li>{@code parents}: for a hierarchical type, the parents' ids, 0 for the top level.
 * </ul>
 *
 * <p>Where QuarkWord differs from WordPress:
 *
 * <ul>
 *   <li>The page size is capped at {@code maxItems}, and so is the option's when it pages nothing.
 *   <li>An id list keeps its first {@value #MAX_IDS} distinct ids, and the term clauses of one query keep that many
 *       between them, so that one statement never binds more parameters than the databases take.
 *   <li>An {@code order} that is a list or an object counts as absent, and so does an {@code exclude},
 *       {@code parents}, {@code categoryIds}, {@code tagIds} or {@code taxQuery} term list that is neither a list nor
 *       an object: WordPress stops the page with a type error.
 * </ul>
 */
final class QueryBlockVars {

    /** The most distinct ids an id list keeps, and the term clauses of one query between them. */
    static final int MAX_IDS = 10_000;

    private QueryBlockVars() {}

    /**
     * What the query reads from outside its context: the site's sticky posts in their order, the global post's id
     * ({@code get_the_ID()}, 0 for none), the cap on a page's size, whether a post type is viewable or hierarchical,
     * whether a taxonomy is viewable, the format slugs (with {@code standard}) and the site's {@code posts_per_page}
     * option.
     */
    record QueryEnvironment(
            List<PostId> stickyPosts,
            long globalPostId,
            int maxItems,
            Predicate<String> viewableType,
            Predicate<String> hierarchicalType,
            Predicate<String> viewableTaxonomy,
            Set<String> postFormats,
            long postsPerPageOption) {

        QueryEnvironment {
            stickyPosts = List.copyOf(stickyPosts);
            Objects.requireNonNull(viewableType, "viewableType");
            Objects.requireNonNull(hierarchicalType, "hierarchicalType");
            Objects.requireNonNull(viewableTaxonomy, "viewableTaxonomy");
            postFormats = Set.copyOf(postFormats);
            if (maxItems < 1) {
                throw new IllegalArgumentException("maxItems must be at least 1");
            }
        }
    }

    /**
     * The built query.
     *
     * @param query the posts query to run
     * @param matchesNothing the query finds nothing and is not run: {@code sticky} {@code only} with no sticky post
     *     (WordPress's {@code post__in} of 0)
     * @param perPage the page size the query runs with (the option when absent or 0, capped): the divisor of its
     *     number of pages
     * @param totalPerPage the page size query-total counts with: {@code perPage}, or -1 when the query takes the
     *     option and the option is -1 (every post), as WordPress's {@code posts_per_page} keeps it
     */
    record BlockQuery(PostQuery query, boolean matchesNothing, int perPage, int totalPerPage) {
        BlockQuery {
            Objects.requireNonNull(query, "query");
        }
    }

    /**
     * {@code build_query_vars_from_query_block} for {@code query} (the block context's {@code query}; null, missing or
     * not an object gives the defaults alone) at {@code page} (PHP's integer, any value).
     */
    static BlockQuery build(JsonNode query, long page, QueryEnvironment environment) {
        Objects.requireNonNull(environment, "environment");
        JsonNode q = query != null && query.isObject() ? query : null;
        PostQuery.Builder builder = PostQuery.builder().topLevelTermArchive(true);
        boolean nothing = false;

        String type = "post";
        JsonNode postType = field(q, "postType");
        if (postType != null
                && postType.isTextual()
                && !phpEmpty(postType)
                && environment.viewableType().test(postType.textValue())) {
            type = postType.textValue();
        }
        builder.types(type);

        boolean stickyFirst = true;
        List<PostId> postIn = new ArrayList<>();
        Set<PostId> notIn = new LinkedHashSet<>();
        JsonNode sticky = field(q, "sticky");
        if (sticky != null && sticky.isTextual()) {
            switch (sticky.textValue()) {
                case "only" -> {
                    stickyFirst = false;
                    if (environment.stickyPosts().isEmpty()) {
                        nothing = true;
                    } else {
                        postIn.addAll(new LinkedHashSet<>(environment.stickyPosts()));
                    }
                }
                case "exclude" -> notIn.addAll(environment.stickyPosts());
                case "ignore" -> stickyFirst = false;
                default -> {
                    // WordPress's own sticky rule
                }
            }
        }
        builder.stickyFirst(stickyFirst);

        JsonNode exclude = field(q, "exclude");
        if (!phpEmpty(exclude) && exclude.isContainerNode()) {
            for (long id : absints(exclude, false, new int[] {MAX_IDS})) {
                notIn.add(PostId.of(id));
            }
        }
        if (PhpValues.truthy(field(q, "excludeCurrent")) && environment.globalPostId() > 0) {
            notIn.add(PostId.of(environment.globalPostId()));
        }
        builder.postNotIn(notIn.toArray(PostId[]::new));

        int perPage = paging(q, page, environment, builder);
        int totalPerPage = takesOption(q) && optionPerPage(environment.postsPerPageOption()) == -1 ? -1 : perPage;

        List<TaxClause> clauses = new ArrayList<>();
        int[] termBudget = {MAX_IDS};
        JsonNode categoryIds = field(q, "categoryIds");
        if (!phpEmpty(categoryIds) && categoryIds.isContainerNode()) {
            clauses.add(terms("category", categoryIds, TaxClause.Operator.IN, termBudget));
        }
        JsonNode tagIds = field(q, "tagIds");
        if (!phpEmpty(tagIds) && tagIds.isContainerNode()) {
            clauses.add(terms("post_tag", tagIds, TaxClause.Operator.IN, termBudget));
        }
        JsonNode taxQuery = field(q, "taxQuery");
        if (!phpEmpty(taxQuery) && taxQuery.isContainerNode()) {
            taxClauses(taxQuery, environment, termBudget, clauses);
        }
        builder.taxQuery(withFormats(clauses, field(q, "format"), environment));

        JsonNode orderNode = field(q, "order");
        String order = "DESC";
        if (orderNode != null
                && !orderNode.isNull()
                && !orderNode.isContainerNode()
                && upperAscii(PhpValues.phpString(orderNode)).equals("ASC")) {
            order = "ASC";
        }
        String search = search(field(q, "search"));
        List<PostOrder> orders = orders(field(q, "orderBy"), order, search);

        JsonNode author = field(q, "author");
        if (!phpEmpty(author)) {
            if (author.isContainerNode() || author.isTextual()) {
                List<Long> ids = absints(
                        author.isTextual() ? commaPieces(author.textValue()) : author, false, new int[] {MAX_IDS});
                builder.authorIn(ids.stream().map(UserId::of).toArray(UserId[]::new));
            } else if (PhpValues.isInt(author) && author.longValue() > 0) {
                builder.author(UserId.of(author.longValue()));
            }
        }

        if (search != null) {
            builder.search(search);
        }

        JsonNode parents = field(q, "parents");
        if (environment.hierarchicalType().test(type) && !phpEmpty(parents) && parents.isContainerNode()) {
            builder.parentIn(absints(parents, true, new int[] {MAX_IDS}).stream()
                    .mapToLong(Long::longValue)
                    .toArray());
        }

        if (!postIn.isEmpty()) {
            orders = postInOrder(orders, postIn);
            builder.postIn(postIn.toArray(PostId[]::new));
        }
        for (PostOrder entry : orders) {
            builder.orderBy(entry.key(), entry.ascending());
        }
        return new BlockQuery(builder.build(), nothing, perPage, totalPerPage);
    }

    /**
     * Sets the page size and start: a numeric {@code perPage} pages with an offset; anything else takes the option's
     * size on page 1. Returns the size.
     */
    private static int paging(JsonNode q, long page, QueryEnvironment environment, PostQuery.Builder builder) {
        JsonNode perPageNode = field(q, "perPage");
        if (perPageNode == null || perPageNode.isNull() || !numeric(perPageNode)) {
            int size = optionSize(environment);
            builder.perPage(size);
            return size;
        }
        long saved = Math.min(absint(perPageNode), environment.maxItems());
        JsonNode offsetNode = field(q, "offset");
        long offset = offsetNode != null && !offsetNode.isNull() && numeric(offsetNode) ? absint(offsetNode) : 0;
        int size = saved == 0 ? optionSize(environment) : (int) saved;
        builder.perPage(size);
        if (saved == 0 && optionPerPage(environment.postsPerPageOption()) == -1) {
            // the option's -1 pages nothing: WordPress uses neither a limit nor the offset
            return size;
        }
        builder.offset(start(saved, page, offset));
        return size;
    }

    /**
     * {@code |perPage × (page − 1) + offset|}, or {@link Integer#MAX_VALUE} (beyond the last page of any site) when a
     * step leaves PHP's integer range, where PHP turns it into a float the database cannot use, or the result is
     * beyond Java's integer range.
     */
    private static int start(long perPage, long page, long offset) {
        try {
            long skipped = perPage == 0 ? 0 : Math.multiplyExact(perPage, Math.subtractExact(page, 1));
            long start = Math.absExact(Math.addExact(skipped, offset));
            return start > Integer.MAX_VALUE ? Integer.MAX_VALUE : (int) start;
        } catch (ArithmeticException overflow) {
            return Integer.MAX_VALUE;
        }
    }

    /** Whether the query's page size is the option's: {@code perPage} absent, not numeric, or 0 as PHP reads it. */
    private static boolean takesOption(JsonNode q) {
        JsonNode perPageNode = field(q, "perPage");
        return perPageNode == null || perPageNode.isNull() || !numeric(perPageNode) || absint(perPageNode) == 0;
    }

    /** The option's page size, capped at {@code maxItems}; -1 (every post) is {@code maxItems} too. */
    private static int optionSize(QueryEnvironment environment) {
        long size = optionPerPage(environment.postsPerPageOption());
        return (int) (size == -1 ? environment.maxItems() : Math.min(size, environment.maxItems()));
    }

    /**
     * The {@code posts_per_page} option as {@code WP_Query} normalises it, uncapped: -1 (every post) stays, a value
     * below it becomes its absolute value (the smallest {@code long} the largest), and 0 becomes 1.
     */
    static long optionPerPage(long option) {
        if (option < -1) {
            return option == Long.MIN_VALUE ? Long.MAX_VALUE : -option;
        }
        return option == 0 ? 1 : option;
    }

    /** PHP's {@code absint}: the absolute value of {@code (int)}, the integer range's top for its bottom. */
    private static long absint(JsonNode value) {
        long n = PhpValues.toLong(value);
        return n == Long.MIN_VALUE ? Long.MAX_VALUE : Math.abs(n);
    }

    /** PHP's {@code is_numeric}: a number, or a numeric text. */
    private static boolean numeric(JsonNode value) {
        return value.isNumber()
                || (value.isTextual() && org.quarkword.core.runtime.PhpValues.isNumeric(value.textValue()));
    }

    /**
     * The term clauses of {@code taxQuery}: the new form when its only keys are {@code include} and {@code exclude}.
     */
    private static void taxClauses(
            JsonNode taxQuery, QueryEnvironment environment, int[] budget, List<TaxClause> clauses) {
        Map<String, JsonNode> fields = fields(taxQuery);
        boolean newForm = true;
        for (String key : fields.keySet()) {
            if (!key.equals("include") && !key.equals("exclude")) {
                newForm = false;
                break;
            }
        }
        if (!newForm) {
            taxonomyClauses(taxQuery, TaxClause.Operator.IN, environment, budget, clauses);
            return;
        }
        JsonNode include = fields.get("include");
        if (include != null && include.isContainerNode()) {
            taxonomyClauses(include, TaxClause.Operator.IN, environment, budget, clauses);
        }
        JsonNode excluded = fields.get("exclude");
        if (excluded != null && excluded.isContainerNode()) {
            taxonomyClauses(excluded, TaxClause.Operator.NOT_IN, environment, budget, clauses);
        }
    }

    /** One clause per viewable taxonomy of {@code byTaxonomy} whose list is not empty and is a list or an object. */
    private static void taxonomyClauses(
            JsonNode byTaxonomy,
            TaxClause.Operator operator,
            QueryEnvironment environment,
            int[] budget,
            List<TaxClause> clauses) {
        fields(byTaxonomy).forEach((taxonomy, ids) -> {
            if (!phpEmpty(ids)
                    && ids.isContainerNode()
                    && environment.viewableTaxonomy().test(taxonomy)) {
                clauses.add(terms(taxonomy, ids, operator, budget));
            }
        });
    }

    private static TaxClause terms(String taxonomy, JsonNode ids, TaxClause.Operator operator, int[] budget) {
        return new TaxClause.Terms(taxonomy, absints(ids, false, budget), false, operator);
    }

    /**
     * The term filters with {@code format}'s: a list whose entries print as {@code standard} (posts with no format) or
     * another format slug; none left adds nothing. Alone, the formats are the query's clauses under {@code OR}; next
     * to other clauses, those clauses and the formats are two groups under {@code AND}.
     */
    private static TaxQuery withFormats(List<TaxClause> clauses, JsonNode format, QueryEnvironment environment) {
        List<TaxClause> formats = new ArrayList<>();
        if (!phpEmpty(format) && format.isContainerNode()) {
            Set<String> slugs = new LinkedHashSet<>();
            boolean standard = false;
            for (JsonNode value : format) {
                String slug = PhpValues.scalarString(value);
                if (slug == null || !environment.postFormats().contains(slug)) {
                    continue;
                }
                if (slug.equals("standard")) {
                    standard = true;
                } else {
                    slugs.add("post-format-" + slug);
                }
            }
            if (standard) {
                formats.add(new TaxClause.NotExists("post_format"));
            }
            if (!slugs.isEmpty()) {
                formats.add(new TaxClause.Slugs("post_format", List.copyOf(slugs)));
            }
        }
        if (formats.isEmpty()) {
            return new TaxQuery(TaxClause.Relation.AND, clauses);
        }
        if (clauses.isEmpty()) {
            return new TaxQuery(TaxClause.Relation.OR, formats);
        }
        return new TaxQuery(
                TaxClause.Relation.AND,
                List.of(
                        new TaxClause.Group(TaxClause.Relation.AND, clauses),
                        new TaxClause.Group(TaxClause.Relation.OR, formats)));
    }

    /**
     * The search: a non-empty text (PHP's {@code empty}: not {@code ""} or {@code "0"}), a number or {@code true} as
     * PHP prints it; a non-empty list or object is a search of nothing (WordPress takes it as a search, which puts no
     * sticky posts first, and searches no text); null when there is none.
     */
    private static String search(JsonNode value) {
        if (phpEmpty(value)) {
            return null;
        }
        return value.isContainerNode() ? "" : stripslashes(PhpValues.scalarString(value));
    }

    /**
     * PHP's {@code stripslashes}, which {@code WP_Query} applies to every search: a backslash goes and what follows it
     * stays ({@code \\0} is a NUL); a backslash at the end goes.
     */
    private static String stripslashes(String text) {
        if (text.indexOf('\\') < 0) {
            return text;
        }
        StringBuilder out = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c != '\\') {
                out.append(c);
            } else if (i + 1 < text.length()) {
                char next = text.charAt(++i);
                out.append(next == '0' ? '\u0000' : next);
            }
        }
        return out.toString();
    }

    /**
     * The order: {@code orderBy} as {@code WP_Query} reads it, {@code date} when absent; a search ordered by
     * {@code relevance} or by an empty text is ranked first, in {@code order}'s direction for the date after the rank.
     */
    private static List<PostOrder> orders(JsonNode orderBy, String order, String search) {
        if (orderBy == null || orderBy.isNull()) {
            return PostOrders.parse("date", order);
        }
        if (orderBy.isContainerNode()) {
            Map<String, String> keys = new LinkedHashMap<>();
            fields(orderBy)
                    .forEach((key, direction) -> keys.put(key, direction.isTextual() ? direction.textValue() : "DESC"));
            return PostOrders.parse(keys);
        }
        String text = PhpValues.scalarString(orderBy);
        List<PostOrder> orders = new ArrayList<>(PostOrders.parse(text, order));
        if (search != null && !search.isEmpty() && (text.isEmpty() || text.equals("relevance"))) {
            orders.add(0, new PostOrder(OrderKey.RELEVANCE, order.equals("ASC")));
        }
        return orders;
    }

    /**
     * The order with the post list: WordPress applies a list key's direction when it is one of several keys
     * ({@code FIELD(…) DESC}), which is the list's position in reverse, so a descending {@code POST_IN} becomes an
     * ascending one over the reversed list.
     */
    private static List<PostOrder> postInOrder(List<PostOrder> orders, List<PostId> postIn) {
        List<PostOrder> result = new ArrayList<>(orders);
        for (int i = 0; i < result.size(); i++) {
            if (result.get(i).key() == OrderKey.POST_IN) {
                if (!result.get(i).ascending()) {
                    Collections.reverse(postIn);
                    result.set(i, new PostOrder(OrderKey.POST_IN, true));
                }
                break;
            }
        }
        return result;
    }

    /** The pieces of a comma-separated text, as PHP's {@code explode(',', …)} gives them. */
    private static List<JsonNode> commaPieces(String text) {
        List<JsonNode> pieces = new ArrayList<>();
        int start = 0;
        for (int i = 0; i <= text.length(); i++) {
            if (i == text.length() || text.charAt(i) == ',') {
                pieces.add(TextNode.valueOf(text.substring(start, i)));
                start = i + 1;
            }
        }
        return pieces;
    }

    /**
     * The ids of a list's or object's values as WordPress reads them, PHP's {@code absint}: the absolute value of
     * {@code (int)} (the integer range's top for its bottom); 0 is dropped, or kept with {@code zero} (a parent of 0
     * is the top level). Distinct, in order, the first ones {@code budget} still allows.
     */
    private static List<Long> absints(Iterable<JsonNode> values, boolean zero, int[] budget) {
        Set<Long> kept = new LinkedHashSet<>();
        for (JsonNode value : values) {
            if (budget[0] == 0) {
                break;
            }
            long n = PhpValues.toLong(value);
            long id = n == Long.MIN_VALUE ? Long.MAX_VALUE : Math.abs(n);
            if ((id > 0 || zero) && kept.add(id)) {
                budget[0]--;
            }
        }
        return List.copyOf(kept);
    }

    /** The fields of an object, or a list's entries keyed by their index as PHP keys them. */
    private static Map<String, JsonNode> fields(JsonNode container) {
        Map<String, JsonNode> fields = new LinkedHashMap<>();
        if (container.isObject()) {
            container.properties().forEach(entry -> fields.put(entry.getKey(), entry.getValue()));
        } else {
            int index = 0;
            for (JsonNode value : container) {
                fields.put(Integer.toString(index++), value);
            }
        }
        return fields;
    }

    private static JsonNode field(JsonNode object, String name) {
        return object == null ? null : object.get(name);
    }

    /** PHP's {@code empty}. */
    private static boolean phpEmpty(JsonNode value) {
        return !PhpValues.truthy(value);
    }

    /** PHP's {@code strtoupper}: ASCII letters only. */
    private static String upperAscii(String text) {
        StringBuilder upper = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            upper.append(c >= 'a' && c <= 'z' ? (char) (c - 32) : c);
        }
        return upper.toString();
    }
}
