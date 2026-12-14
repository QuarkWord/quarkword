package org.quarkword.coreblocks.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import java.lang.management.ManagementFactory;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.blocksrender.MainQuery;
import org.quarkword.blocksrender.runtime.Pipeline;
import org.quarkword.core.RenderContext;
import org.quarkword.core.RenderPost;
import org.quarkword.core.SiteId;
import org.quarkword.posts.PostSnapshot;
import org.quarkword.taxonomy.TermSnapshot;

/**
 * List blocks that reach themselves, rendered cold: in a JVM that only interprets ({@code -Xint}, the
 * {@code cold-depth} test run, {@code -Dcold.depth=true}), on a 512 KB stack. A post holding a Query whose template
 * shows post-content, listed by a Query, stops where WordPress 7.1.3's post-content guard stops it (its php runs give
 * the expected markup), never overflows the stack, and stays within {@link Bounded}'s allocation bound and the cold
 * time budget. The default test run skips this class.
 */
@EnabledIf("cold")
class ListDepthTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = CoreBlocksApp.with(
            ListDepthTest.class,
            CoreRenders.class,
            Bounded.class,
            TestMainQueries.class,
            PostFixtures.class,
            PostFixtures.Provisioner.class,
            Jdbc.class);

    private static final long STACK = 512 * 1024;

    /**
     * As {@code PostContentDepthTest}'s budget: an interpreting JVM on a shared runner is many times slower; quadratic
     * copying is caught by {@link Bounded}'s allocation bound, not by the budget.
     */
    private static final Duration COLD_LIMIT = Duration.ofSeconds(60);

    private static final String QUERY_DIV =
            "<div class=\"wp-block-query is-layout-flow wp-block-query-is-layout-flow\">";

    private static final String UL =
            "<ul class=\"wp-block-post-template is-layout-flow wp-block-post-template-is-layout-flow\">";

    private static final String CONTENT_DIV = "<div class=\"entry-content wp-block-post-content is-layout-flow"
            + " wp-block-post-content-is-layout-flow\">";

    /** Whether this JVM is the cold run's: asked for, and interpreting only. */
    static boolean cold() {
        return "true".equals(System.getProperty("cold.depth"))
                && ManagementFactory.getRuntimeMXBean().getInputArguments().contains("-Xint");
    }

    @Inject
    PostFixtures fixtures;

    @Inject
    TestMainQueries queries;

    @Inject
    Pipeline pipeline;

    @AfterEach
    void cleanUp() throws Exception {
        fixtures.cleanUp();
    }

    @Test
    void queryInsideContentInsideQuery() throws Exception {
        // a post holding a Query of itself whose template shows its content, listed by that Query: its content shows
        // once, and the second time the guard leaves the post-content block empty
        TermSnapshot selfie = fixtures.term("post_tag", "selfie", 0);
        PostSnapshot self = post("Self", "2026-12-05", selfie, selfie);
        String html = render(query(selfie), self);
        String item = "<li class=\"" + classes(self, "selfie") + "\"><h2 class=\"wp-block-post-title\">Self</h2>";
        assertThat(html)
                .isEqualTo(QUERY_DIV + UL + item + CONTENT_DIV + "\n<p class=\"wp-block-paragraph\">Self para</p>\n\n\n"
                        + QUERY_DIV + UL + item + "</li></ul></div></div></li></ul></div>");
    }

    @Test
    void threeQueriesInsideContentStopAtTheFirstPostAgain() throws Exception {
        // Aye lists Bee's content, Bee lists Cee's, Cee lists Aye's: the guard holds Aye's content when Cee reaches it
        List<TermSnapshot> tags = new ArrayList<>();
        for (String name : List.of("ta", "tb", "tc")) {
            tags.add(fixtures.term("post_tag", name, 0));
        }
        List<PostSnapshot> posts = new ArrayList<>();
        String[] titles = {"Aye", "Bee", "Cee"};
        for (int i = 0; i < 3; i++) {
            posts.add(post(titles[i], "2026-12-0" + (5 + i), tags.get(i), tags.get((i + 1) % 3)));
        }
        String html = render(query(tags.get(0)), posts.get(0));
        StringBuilder expected = new StringBuilder();
        for (int i = 0; i < 3; i++) {
            expected.append(QUERY_DIV)
                    .append(UL)
                    .append("<li class=\"")
                    .append(classes(posts.get(i), tags.get(i).name()))
                    .append("\"><h2 class=\"wp-block-post-title\">")
                    .append(titles[i])
                    .append("</h2>")
                    .append(CONTENT_DIV)
                    .append("\n<p class=\"wp-block-paragraph\">")
                    .append(titles[i])
                    .append(" para</p>\n\n\n");
        }
        expected.append(QUERY_DIV)
                .append(UL)
                .append("<li class=\"")
                .append(classes(posts.get(0), "ta"))
                .append("\"><h2 class=\"wp-block-post-title\">Aye</h2></li></ul></div>");
        expected.append("</div></li></ul></div>".repeat(3));
        assertThat(html).isEqualTo(expected.toString());
    }

    @Test
    void latestPostsReachingThemselvesInFull() throws Exception {
        // three posts each listing the three in full: each post's content shows once along a render, and a post
        // already shown above it is listed with an empty content, as WordPress's guard leaves it (its php runs)
        String block = "<!-- wp:latest-posts {\"postsToShow\":3,\"displayPostContent\":true,"
                + "\"displayPostContentRadio\":\"full_post\"} /-->";
        List<PostSnapshot> posts = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            posts.add(fixtures.create(
                    PostFixtures.post("Rec" + i, block).dateGmt(Instant.parse("2026-12-0" + (7 - i) + "T10:00:00Z"))));
        }
        // bounded by what is rendered: 48 items, each a block render with its content filters (2,000 units an item)
        String html = render(block, posts.get(0), "latest posts reaching themselves in full", 48 * 2_000);
        // one shown content per path of distinct posts (3 + 6 + 6 = 15), and an empty one wherever a path meets a
        // post already on it (33): 48 items
        assertThat(count(html, "<div class=\"wp-block-latest-posts__post-full-content\"></div>"))
                .isEqualTo(33);
        assertThat(count(html, "<li>")).isEqualTo(48);
        assertThat(html).startsWith("<ul class=\"wp-block-latest-posts__list").endsWith("</ul>");
    }

    private static int count(String text, String part) {
        int n = 0;
        for (int at = text.indexOf(part); at >= 0; at = text.indexOf(part, at + part.length())) {
            n++;
        }
        return n;
    }

    private static String classes(PostSnapshot post, String tag) {
        return "wp-block-post post-" + post.id().value()
                + " post type-post status-publish format-standard hentry category-uncategorized tag-" + tag;
    }

    /** A Query of one post tagged {@code tag}, its template the post's title and content. */
    private static String query(TermSnapshot tag) {
        return "<!-- wp:query {\"queryId\":1,\"query\":{\"perPage\":1,\"pages\":0,\"offset\":0,\"postType\":\"post\","
                + "\"order\":\"desc\",\"orderBy\":\"date\",\"author\":\"\",\"search\":\"\",\"exclude\":[],"
                + "\"sticky\":\"ignore\",\"inherit\":false,\"taxQuery\":{\"post_tag\":["
                + tag.id().value() + "]}}}"
                + " --><div class=\"wp-block-query\"><!-- wp:post-template --><!-- wp:post-title /-->"
                + "<!-- wp:post-content /--><!-- /wp:post-template --></div><!-- /wp:query -->";
    }

    /** A published post tagged {@code own}, holding its paragraph and a Query of the post tagged {@code listed}. */
    private PostSnapshot post(String title, String day, TermSnapshot own, TermSnapshot listed) throws Exception {
        PostSnapshot post = fixtures.create(PostFixtures.post(
                        title,
                        "<!-- wp:paragraph -->\n<p>" + title + " para</p>\n<!-- /wp:paragraph -->\n\n" + query(listed))
                .dateGmt(Instant.parse(day + "T10:00:00Z")));
        fixtures.terms(post, "post_tag", own.id());
        return post;
    }

    /** {@code markup} on the home page, whose first post is {@code first}, cold on a 512 KB stack. */
    private String render(String markup, PostSnapshot first) {
        return render(markup, first, "a Query reaching itself through post-content", markup.length());
    }

    /** {@code markup} on the home page, whose first post is {@code first}, cold on a 512 KB stack, within {@code size}. */
    private String render(String markup, PostSnapshot first, String label, long size) {
        MainQuery home = new MainQuery(
                List.of(first),
                1,
                1,
                0,
                0,
                Set.of("is_home", "is_front_page"),
                Optional.empty(),
                Map.of(),
                Optional.of(first),
                "/",
                Map.of());
        Supplier<String> work = () -> CoreRenders.inRequestOnThisThread(scope -> {
                    queries.set(home);
                    Optional<RenderPost> global = Optional.of(first.renderPost());
                    return pipeline.doBlocks(markup, new RenderContext() {
                        @Override
                        public SiteId site() {
                            return PostFixtures.MAIN;
                        }

                        @Override
                        public Optional<RenderPost> post() {
                            return global;
                        }
                    });
                })
                .html();
        // the first render loads the classes and statements of the path; the bound is for the render after it
        String warm = work.get();
        String measured = cold(label, size, work);
        assertThat(measured).isEqualTo(warm);
        return measured;
    }

    private static String cold(String label, long size, Supplier<String> work) {
        return Bounded.boundedOnStack(label, size, STACK, COLD_LIMIT, work);
    }
}
