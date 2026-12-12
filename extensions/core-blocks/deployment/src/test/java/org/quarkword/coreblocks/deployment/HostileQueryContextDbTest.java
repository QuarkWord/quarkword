package org.quarkword.coreblocks.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.quarkus.hibernate.orm.PersistenceUnit;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Set;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.blocks.BlockRenderContext;
import org.quarkword.coreblocks.runtime.blocks.BlockQueries;
import org.quarkword.posts.PostPage;
import org.quarkword.posts.PostSnapshot;

/**
 * Query block contexts saved to hurt the site, as an author without {@code unfiltered_html} can save them, run through
 * the block query for a visitor on both databases, with the cap on a page at 4: the query never fails, never lists more
 * than the cap plus the sticky post, never lists a post the visitor may not read, and runs the same few statements
 * for a list of about 1 MB as for a short one.
 */
class HostileQueryContextDbTest {

    private static final int CAP = 4;

    /**
     * The most statements one block query runs: the sticky option, the terms of the term clauses, the page, its count
     * and the sticky posts' fetch.
     */
    private static final long STATEMENTS = 8;

    @RegisterExtension
    static final QuarkusExtensionTest app = CoreBlocksApp.with(
                    HostileQueryContextDbTest.class,
                    CoreRenders.class,
                    TestMainQueries.class,
                    PostFixtures.class,
                    PostFixtures.Provisioner.class,
                    Jdbc.class,
                    Bounded.class)
            .overrideConfigKey("quarkword.blocks.max-query-items", Integer.toString(CAP));

    private static final ObjectMapper JSON = new ObjectMapper();

    /** The posts a visitor may not read: private, draft and scheduled. */
    private static final Set<String> HIDDEN = Set.of("foxtrot", "golf", "lima");

    @Inject
    PostFixtures fixtures;

    @Inject
    BlockQueries blockQueries;

    @Inject
    @PersistenceUnit("quarkword")
    SessionFactory sessions;

    PostFixtures.ListSite site;

    @BeforeEach
    void site() throws Exception {
        site = fixtures.listSite();
    }

    @AfterEach
    void cleanUp() throws Exception {
        fixtures.cleanUp();
    }

    @Test
    void savedQueryContextStaysBounded() throws Exception {
        // a NUL-laden taxonomy name of about 1 MB, longer than a JSON parser's default limit for a name
        String nulName = "nav\u0000menu".repeat(110_000);
        String hurt = "\"perPage\":100000000000,\"offset\":-2,\"order\":[\"x\"],"
                + "\"orderBy\":\"post_title DESC, (SELECT SLEEP(1))\",\"exclude\":[16,\"x\",-3,\"15abc\"],"
                + "\"parents\":[\"x\"],\"author\":\"3,x,0\",\"postType\":\"wp_block\",\"sticky\":\"\","
                + "\"taxQuery\":{\"nav_menu\":[1]}";
        Map<String, String> cases = new LinkedHashMap<>();
        cases.put("every hostile value", "{" + hurt + "}");
        cases.put("hostile values without an author", "{" + hurt.replace("\"author\":\"3,x,0\",", "") + "}");
        cases.put("a NUL in the search", "{\"search\":\"al\\u0000pha\"}");
        cases.put("a NUL in an id and a type", "{\"exclude\":[\"16\\u0000\"],\"postType\":\"pa\\u0000ge\"}");
        cases.put("a 1 MB search", "{\"search\":\"" + "alpha ".repeat(175_000) + "\"}");
        cases.put(
                "a 1 MB order",
                "{\"orderBy\":\"" + "title ".repeat(175_000) + "\",\"order\":\"" + "a".repeat(1_000_000) + "\"}");
        // values of the wrong type, each a type error in WordPress
        cases.put("exclude text", "{\"exclude\":\"5\"}");
        cases.put("parents text", "{\"postType\":\"page\",\"parents\":\"18\"}");
        cases.put("categoryIds text", "{\"categoryIds\":\"2\"}");
        cases.put("tagIds text", "{\"tagIds\":\"6\"}");
        cases.put("old taxQuery text", "{\"taxQuery\":{\"category\":\"2\"}}");
        cases.put("new taxQuery text", "{\"taxQuery\":{\"include\":{\"category\":\"2\"}}}");
        cases.put("order object", "{\"order\":{\"a\":\"asc\"}}");
        for (Map.Entry<String, String> c : cases.entrySet()) {
            JsonNode query = JSON.readTree(c.getValue());
            if (query.get("taxQuery") instanceof ObjectNode taxQuery && taxQuery.has("nav_menu")) {
                taxQuery.set(nulName, JSON.readTree("[2]"));
            }
            for (long page : new long[] {1, 2, -2, Long.MAX_VALUE, Long.MIN_VALUE}) {
                String label = c.getKey() + " on page " + page;
                PostPage found =
                        Bounded.bounded(label, c.getValue().length() + nulName.length(), () -> custom(query, page));
                assertListed(label, found);
            }
        }
    }

    @Test
    void largeIdListsRunTheSameFewStatements() throws Exception {
        Map<String, String> lists = new LinkedHashMap<>();
        lists.put("exclude", "{\"exclude\":%s}");
        lists.put("parents", "{\"postType\":\"page\",\"parents\":%s}");
        lists.put("author", "{\"author\":%s}");
        lists.put("author text", "{\"author\":\"%s\"}");
        lists.put("categoryIds", "{\"categoryIds\":%s}");
        lists.put("old taxQuery", "{\"taxQuery\":{\"category\":%s}}");
        lists.put("new taxQuery", "{\"taxQuery\":{\"include\":{\"post_tag\":%s},\"exclude\":{\"category\":%s}}}");
        lists.put(
                "every term list",
                "{\"categoryIds\":%s,\"tagIds\":%s,\"taxQuery\":{\"category\":%s,\"post_tag\":%s,"
                        + "\"post_format\":%s}}");
        lists.put(
                "every list",
                "{\"postType\":\"page\",\"exclude\":%s,\"parents\":%s,\"author\":%s,\"orderBy\":"
                        + "\"post_parent__in title\",\"taxQuery\":{\"include\":{\"category\":%s},\"exclude\":"
                        + "{\"post_tag\":%s}}}");
        // the site's own term ids first, so that a short list and a long one resolve the same terms
        StringBuilder known = new StringBuilder();
        for (var term : site.terms().values()) {
            known.append(known.isEmpty() ? "" : ",").append(term.id().value());
        }
        String small = "[" + known + ",1,2,3]";
        String smallText = known + ",1,2,3";
        StringBuilder large = new StringBuilder("[").append(known);
        StringBuilder largeText = new StringBuilder(known);
        for (int i = 1; i <= 150_000; i++) {
            large.append(',').append(i);
            largeText.append(',').append(i);
        }
        large.append(']');
        Statistics statistics = sessions.getStatistics();
        statistics.setStatisticsEnabled(true);
        try {
            for (Map.Entry<String, String> list : lists.entrySet()) {
                boolean text = list.getKey().endsWith("text");
                JsonNode few = JSON.readTree(list.getValue().replace("%s", text ? smallText : small));
                String manyText = list.getValue().replace("%s", text ? largeText : large);
                JsonNode many = JSON.readTree(manyText);
                long before = statistics.getPrepareStatementCount();
                assertListed(list.getKey() + " (three ids)", custom(few, 1));
                long fewStatements = statistics.getPrepareStatementCount() - before;
                before = statistics.getPrepareStatementCount();
                PostPage found = Bounded.bounded(list.getKey(), manyText.length(), () -> custom(many, 1));
                long manyStatements = statistics.getPrepareStatementCount() - before;
                assertListed(list.getKey(), found);
                // the same few statements, whatever the list's length (the count runs only when a row is found)
                assertThat(fewStatements).as(list.getKey()).isBetween(1L, STATEMENTS);
                assertThat(manyStatements).as(list.getKey()).isBetween(1L, STATEMENTS);
            }
        } finally {
            statistics.setStatisticsEnabled(false);
        }
    }

    private void assertListed(String label, PostPage found) {
        List<String> keys =
                found.posts().stream().map(PostSnapshot::id).map(site::key).toList();
        assertThat(keys).as(label).hasSizeLessThanOrEqualTo(CAP + 1);
        assertThat(keys).as(label).doesNotContainAnyElementsOf(HIDDEN);
    }

    /** The block query of {@code query} at {@code page}, for a visitor, on this thread. */
    private PostPage custom(JsonNode query, long page) {
        ObjectNode blockContext = JSON.createObjectNode();
        blockContext.put("queryId", "1\"><x");
        blockContext.set("query", query);
        BlockRenderContext context = new BlockRenderContext(
                "core/post-template",
                JSON.createObjectNode(),
                OptionalLong.empty(),
                "",
                blockContext,
                Optional.empty());
        PostPage[] result = new PostPage[1];
        CoreRenders.inRequestOnThisThread(scope -> {
            result[0] = blockQueries.custom(context, page);
            return "";
        });
        return result[0];
    }
}
