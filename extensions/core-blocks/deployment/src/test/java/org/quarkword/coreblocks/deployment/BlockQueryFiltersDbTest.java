package org.quarkword.coreblocks.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import io.quarkus.arc.Arc;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.blocksrender.BlockRenders;
import org.quarkword.blocksrender.runtime.Pipeline;
import org.quarkword.core.PostId;
import org.quarkword.core.RenderContext;
import org.quarkword.core.RenderPost;
import org.quarkword.core.SiteId;
import org.quarkword.posts.PostQuery;
import org.quarkword.posts.PostQueryFilter;
import org.quarkword.posts.QueryContext;

/**
 * A query filter runs on every block query, and the request's memo of block queries keeps a page under the query as
 * the filter left it, as WordPress's query cache keys on the query after {@code pre_get_posts} (php: two identical
 * Query blocks, the second's query changed by {@code pre_get_posts} or {@code posts_where}, list differently). Here a
 * filter leaves out the loop's current post: a Query block in each item of another lists the newest posts but that
 * item's own.
 */
class BlockQueryFiltersDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = CoreBlocksApp.with(
            BlockQueryFiltersDbTest.class,
            BlockQueryFiltersDbTest.WithoutCurrentPost.class,
            CoreRenders.class,
            TestMainQueries.class,
            PostFixtures.class,
            PostFixtures.Provisioner.class,
            Jdbc.class);

    /** Leaves the render's current post out of every query, while a test turns it on. */
    @ApplicationScoped
    public static class WithoutCurrentPost implements PostQueryFilter {

        static volatile boolean on;

        @Inject
        BlockRenders renders;

        @Override
        public PostQuery apply(PostQuery query, QueryContext context) {
            if (!on || !Arc.container().requestContext().isActive()) {
                return query;
            }
            Optional<RenderPost> current = renders.scope().currentPost();
            return current.isEmpty()
                    ? query
                    : query.toBuilder().postNotIn(current.get().id()).build();
        }
    }

    @Inject
    PostFixtures fixtures;

    @Inject
    TestMainQueries queries;

    @Inject
    Pipeline pipeline;

    PostFixtures.ListSite site;

    @BeforeEach
    void site() throws Exception {
        site = fixtures.listSite();
    }

    @AfterEach
    void cleanUp() throws Exception {
        WithoutCurrentPost.on = false;
        fixtures.cleanUp();
    }

    /** A Query block of the three newest posts holding {@code inner} in its post template. */
    static String query(int id, String inner) {
        return "<!-- wp:query {\"queryId\":" + id + ",\"query\":{\"perPage\":3,\"pages\":0,\"offset\":0,"
                + "\"postType\":\"post\",\"order\":\"desc\",\"orderBy\":\"date\",\"author\":\"\",\"search\":\"\","
                + "\"exclude\":[],\"sticky\":\"ignore\",\"inherit\":false}} --><div class=\"wp-block-query\">"
                + "<!-- wp:post-template -->" + inner + "<!-- /wp:post-template --></div><!-- /wp:query -->";
    }

    @Test
    void aFilterAnsweringDifferentlyGivesEachLoopItemItsOwnList() {
        String markup =
                query(1, "<!-- wp:post-title {\"level\":3} /-->" + query(2, "<!-- wp:post-title {\"level\":4} /-->"));
        WithoutCurrentPost.on = true;
        Map<String, List<String>> lists = lists(render(markup));
        assertThat(lists).hasSize(3);
        for (Map.Entry<String, List<String>> item : lists.entrySet()) {
            // the inner list is the newest posts but the item's own (Juliet, untitled, shows no title)
            assertThat(item.getValue()).as(item.getKey()).hasSize(2).doesNotContain(item.getKey());
        }
        assertThat(new ArrayList<>(lists.values()).stream().distinct()).hasSize(3);
        // without the filter every item lists the same posts, its own among them
        WithoutCurrentPost.on = false;
        Map<String, List<String>> plain = lists(render(markup));
        assertThat(new ArrayList<>(plain.values()).stream().distinct()).hasSize(1);
        assertThat(plain.keySet())
                .containsExactlyElementsOf(plain.values().iterator().next());
    }

    /** Each outer item's title and the titles its inner list shows, in order. */
    private static Map<String, List<String>> lists(String html) {
        Map<String, List<String>> lists = new LinkedHashMap<>();
        String item = null;
        for (int at = html.indexOf("<h"); at >= 0; at = html.indexOf("<h", at + 1)) {
            char level = html.charAt(at + 2);
            if (level != '3' && level != '4') {
                continue;
            }
            int start = html.indexOf('>', at) + 1;
            String title = html.substring(start, html.indexOf("</h" + level + ">", start));
            if (level == '3') {
                item = title;
                lists.put(item, new ArrayList<>());
            } else {
                lists.get(item).add(title);
            }
        }
        return lists;
    }

    /** {@code markup} on alpha's page, for a visitor, in a request of its own. */
    private String render(String markup) {
        return CoreRenders.inRequest(scope -> {
                    queries.set(TestMainQueries.singular(site.post("alpha")));
                    return pipeline.doBlocks(markup, context());
                })
                .html();
    }

    private RenderContext context() {
        RenderPost global = site.post("alpha").renderPost();
        return new RenderContext() {
            @Override
            public SiteId site() {
                return PostFixtures.MAIN;
            }

            @Override
            public Optional<RenderPost> post() {
                return Optional.of(global);
            }

            @Override
            public boolean passwordGiven(PostId id) {
                return false;
            }
        };
    }
}
