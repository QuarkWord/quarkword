package org.quarkword.coreblocks.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.node.TextNode;
import io.quarkus.arc.Arc;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.blocks.BlockInstance;
import org.quarkword.blocks.BlockRenderContext;
import org.quarkword.blocks.BlockRenderer;
import org.quarkword.blocks.BlockRendering;
import org.quarkword.blocks.BlockType;
import org.quarkword.blocks.BlockTypeProvider;
import org.quarkword.blocksrender.BlockRenders;
import org.quarkword.blocksrender.MainQuery;
import org.quarkword.blocksrender.RenderScope;
import org.quarkword.blocksrender.runtime.ScopeAccess;
import org.quarkword.core.SiteId;
import org.quarkword.lib.wpblocks.Block;
import org.quarkword.lib.wpblocks.WpBlocks;
import org.quarkword.media.MediaSnapshot;
import org.quarkword.persistence.Options;
import org.quarkword.persistence.SiteScope;
import org.quarkword.posts.PostSnapshot;
import org.quarkword.security.SystemIdentity;
import org.quarkword.security.UserProfile;

/**
 * Two visitors on two sites at the same moment, each on a page of its own site's posts: the post content block shows
 * the global post (which holds a post content block of its own), and a loop over the main query's two posts shows each
 * post's featured image and its author's avatar twice. The two requests render in step (each waits for the other at
 * every step block, one of them inside the post content), so each runs while the other is half done.
 *
 * <p>Each page has its own post content guard (the nested block of its own post is empty, its paragraphs show once)
 * and its own count of the loop's media, as WordPress counts them for one request: the first image gets
 * {@code fetchpriority="high"}, the first three media are eager and the other three lazy. Each reads its own site's
 * posts and users only: a featured image naming the other site's post shows nothing. Two more requests on one site
 * meet inside the same post's content: each holds the post content guard for that post at the same moment, and each
 * shows the post's paragraphs once.
 */
class PostBlocksIsolationDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = CoreBlocksApp.with(
            PostBlocksIsolationDbTest.class,
            PostBlocksIsolationDbTest.Types.class,
            PostBlocksIsolationDbTest.Steps.class,
            PostBlocksIsolationDbTest.StepRenderer.class,
            PostBlocksIsolationDbTest.Meet.class,
            PostBlocksIsolationDbTest.MeetRenderer.class,
            PostBlocksIsolationDbTest.MainLoopRenderer.class,
            TestMainQueries.class,
            PostFixtures.class,
            PostFixtures.Provisioner.class,
            Jdbc.class);

    /** How long a request waits for the other at a step before the test fails. */
    private static final long STEP_SECONDS = 60;

    /** A block that waits for the other request, then writes nothing. */
    static final String STEP = "<!-- wp:qw-test/step /-->";

    /** The test blocks: the step and a loop over the main query's posts. */
    @ApplicationScoped
    public static class Types implements BlockTypeProvider {
        @Override
        public List<BlockType> blockTypes() {
            return List.of(
                    BlockType.builder("qw-test/step").build(),
                    BlockType.builder("qw-test/meet").build(),
                    BlockType.builder("qw-test/main-loop").build());
        }
    }

    /** The barrier both requests meet at. */
    @ApplicationScoped
    public static class Steps {
        volatile CyclicBarrier barrier;
    }

    @ApplicationScoped
    public static class StepRenderer implements BlockRenderer {

        @Inject
        Steps steps;

        @Override
        public String blockName() {
            return "qw-test/step";
        }

        @Override
        public String render(BlockRenderContext context) {
            try {
                steps.barrier.await(STEP_SECONDS, TimeUnit.SECONDS);
            } catch (Exception e) {
                throw new IllegalStateException("the other request did not reach the step", e);
            }
            return "";
        }
    }

    /** The latch both requests count down at once inside the same post's content. */
    @ApplicationScoped
    public static class Meet {
        volatile CountDownLatch latch;
    }

    /**
     * A block that counts the meeting down and waits (a bounded time) until the other request is there too, then
     * writes nothing: so both requests are inside the post content block of the same post at once.
     */
    @ApplicationScoped
    public static class MeetRenderer implements BlockRenderer {

        @Inject
        Meet meet;

        @Override
        public String blockName() {
            return "qw-test/meet";
        }

        @Override
        public String render(BlockRenderContext context) {
            meet.latch.countDown();
            try {
                meet.latch.await(STEP_SECONDS / 6, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            return "";
        }
    }

    /**
     * {@code core/post-template}'s loop as far as these blocks need it: each post of the request's main query; or,
     * with an {@code ids} attribute, a context naming each of those ids, outside the loop.
     */
    @ApplicationScoped
    public static class MainLoopRenderer implements BlockRenderer {

        @Inject
        BlockRenders renders;

        @Override
        public String blockName() {
            return "qw-test/main-loop";
        }

        @Override
        public boolean skipInnerBlocks() {
            return true;
        }

        @Override
        public String render(BlockRenderContext context) {
            BlockInstance block = context.block().orElseThrow();
            JsonNode ids = context.attributes().get("ids");
            if (ids != null && ids.isArray()) {
                StringBuilder out = new StringBuilder();
                for (JsonNode id : ids) {
                    ObjectNode item = JsonNodeFactory.instance.objectNode();
                    item.set("postId", id);
                    item.put("postType", "post");
                    out.append("<li>").append(renders.renderInner(block, item)).append("</li>");
                }
                return out.toString();
            }
            List<PostSnapshot> posts =
                    renders.scope().mainQuery().map(MainQuery::posts).orElse(List.of());
            StringBuilder out = new StringBuilder();
            for (PostSnapshot post : posts) {
                ObjectNode item = JsonNodeFactory.instance.objectNode();
                item.put("postId", post.id().value());
                item.put("postType", post.type());
                out.append("<li>")
                        .append(renders.withLoopPost(post.renderPost(), () -> renders.renderInner(block, item)))
                        .append("</li>");
            }
            return out.toString();
        }
    }

    /** One site's page: its global post, the main query's two posts, their image and their author. */
    record Page(
            SiteId site,
            String name,
            PostSnapshot global,
            PostSnapshot second,
            MediaSnapshot image,
            UserProfile author) {

        MainQuery query() {
            return new MainQuery(
                    List.of(global, second),
                    2,
                    1,
                    0,
                    0,
                    Set.of("is_home"),
                    Optional.empty(),
                    Map.of(),
                    Optional.of(global),
                    "/",
                    Map.of());
        }
    }

    @Inject
    PostFixtures fixtures;

    @Inject
    Steps steps;

    @Inject
    Meet meet;

    @Inject
    BlockRendering rendering;

    @Inject
    SiteScope sites;

    @Inject
    Options options;

    @Inject
    SystemIdentity system;

    @AfterEach
    void cleanUp() throws Exception {
        fixtures.cleanUp();
    }

    @Test
    void twoRequestsOnTwoSitesShareNoGuardCountOrPost() throws Exception {
        Page a = page("alpha");
        Page b = page("beta");
        steps.barrier = new CyclicBarrier(2);

        CountDownLatch start = new CountDownLatch(1);
        ExecutorService workers = Executors.newFixedThreadPool(2);
        String first;
        String second;
        try {
            Future<String> fa = workers.submit(() -> {
                start.await();
                return render(a, b);
            });
            Future<String> fb = workers.submit(() -> {
                start.await();
                return render(b, a);
            });
            start.countDown();
            first = fa.get(5, TimeUnit.MINUTES);
            second = fb.get(5, TimeUnit.MINUTES);
        } finally {
            workers.shutdownNow();
        }
        assertOwnPage(a, b, first);
        assertOwnPage(b, a, second);
    }

    @Test
    void twoRequestsInsideTheSamePostsContentEachShowIt() throws Exception {
        // one post on one site, its content waiting inside the post content block until both requests are in it:
        // each request's guard holds the post's id at the same moment, and neither empties the other's block
        PostSnapshot shared = fixtures.create(PostFixtures.post(
                "Shared",
                "<!-- wp:paragraph --><p>Shared one</p><!-- /wp:paragraph --><!-- wp:qw-test/meet /-->"
                        + "<!-- wp:post-content /--><!-- wp:paragraph --><p>Shared two</p><!-- /wp:paragraph -->"));
        meet.latch = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService workers = Executors.newFixedThreadPool(2);
        List<String> pages = new ArrayList<>();
        try {
            List<Future<String>> futures = new ArrayList<>();
            for (int i = 0; i < 2; i++) {
                futures.add(workers.submit(() -> {
                    start.await();
                    return renderShared(shared);
                }));
            }
            start.countDown();
            for (Future<String> future : futures) {
                pages.add(future.get(5, TimeUnit.MINUTES));
            }
        } finally {
            workers.shutdownNow();
        }
        assertThat(meet.latch.getCount())
                .as("both requests met inside the content")
                .isZero();
        for (String html : pages) {
            assertThat(count(html, "Shared one")).as(html).isEqualTo(1);
            assertThat(count(html, "Shared two")).as(html).isEqualTo(1);
        }
    }

    /** {@code shared}'s post content block on its own page, in a request of the main site. */
    private String renderShared(PostSnapshot shared) throws Exception {
        return sites.call(
                PostFixtures.MAIN,
                () -> ScopeAccess.run(() -> {
                    RenderScope scope = ScopeAccess.current();
                    Arc.container().instance(TestMainQueries.class).get().set(TestMainQueries.singular(shared));
                    return scope.withPost(Optional.of(shared.renderPost()), () -> {
                        StringBuilder html = new StringBuilder();
                        for (Block block : WpBlocks.parse("<!-- wp:post-content /-->")) {
                            html.append(rendering.render(
                                    block, OptionalLong.of(shared.id().value())));
                        }
                        return html.toString();
                    });
                }));
    }

    /** A site with an author, an image and two posts by that author, both with the image as featured image. */
    private Page page(String name) throws Exception {
        SiteId site = fixtures.site(name);
        // a site made by hand has none of WordPress's installed options; avatars are shown on an installed one
        sites.call(site, () -> system.call(() -> options.set("show_avatars", TextNode.valueOf("1"))));
        UserProfile author = fixtures.user("Author " + name, Optional.of(name + "@example.test"));
        fixtures.member(site, author.id(), "author");
        MediaSnapshot image = fixtures.image(site, name + ".jpg", 2000, 1500, "Image " + name);
        PostSnapshot global = fixtures.create(
                site,
                PostFixtures.post(
                                "Global " + name,
                                "<!-- wp:paragraph --><p>Site " + name + " one</p><!-- /wp:paragraph -->" + STEP
                                        + "<!-- wp:post-content /--><!-- wp:paragraph --><p>Site " + name
                                        + " two</p><!-- /wp:paragraph -->")
                        .author(author.id()));
        PostSnapshot second = fixtures.create(
                site, PostFixtures.post("Second " + name, "<p>Second.</p>").author(author.id()));
        fixtures.thumbnail(global, image.post().id().value());
        fixtures.thumbnail(second, image.post().id().value());
        return new Page(site, name, global, second, image, author);
    }

    /**
     * {@code own}'s page in a request of its site; a featured image and an avatar block last name {@code other}'s
     * post in their context.
     */
    private String render(Page own, Page other) throws Exception {
        String markup = "<!-- wp:post-content /-->" + STEP
                + "<!-- wp:qw-test/main-loop --><!-- wp:post-featured-image /-->" + STEP
                + "<!-- wp:avatar /--><!-- wp:avatar /--><!-- /wp:qw-test/main-loop -->"
                + "<!-- wp:qw-test/main-loop {\"ids\":[" + other.global().id().value() + "]} -->"
                + "<!-- wp:post-featured-image /--><!-- wp:avatar /--><!-- /wp:qw-test/main-loop -->";
        // the site's scope runs on a thread of its own, in a request context of its own: one request
        return sites.call(
                own.site(),
                () -> ScopeAccess.run(() -> {
                    RenderScope scope = ScopeAccess.current();
                    Arc.container().instance(TestMainQueries.class).get().set(own.query());
                    return scope.withPost(Optional.of(own.global().renderPost()), () -> {
                        StringBuilder html = new StringBuilder();
                        for (Block block : WpBlocks.parse(markup)) {
                            html.append(rendering.render(
                                    block, OptionalLong.of(own.global().id().value())));
                        }
                        return html.toString();
                    });
                }));
    }

    private static void assertOwnPage(Page own, Page other, String html) {
        // the global post's paragraphs once: its nested post content block is guarded, in this request only
        assertThat(count(html, "Site " + own.name() + " one")).as(html).isEqualTo(1);
        assertThat(count(html, "Site " + own.name() + " two")).as(html).isEqualTo(1);
        assertThat(html).doesNotContain("Site " + other.name());
        // two featured images and four avatars in the loop, none for the other site's post (an empty item)
        assertThat(html).endsWith("</li><li></li>");
        assertThat(count(html, "<figure class=\"wp-block-post-featured-image\">"))
                .as(html)
                .isEqualTo(2);
        assertThat(html)
                .contains(own.image().url())
                .doesNotContain(other.image().url())
                .contains("alt='Author " + own.name() + " Avatar'")
                .doesNotContain("Author " + other.name());
        // the request's own media count: one priority, three eager, then lazy
        assertThat(count(html, "fetchpriority=\"high\"")).as(html).isEqualTo(1);
        assertThat(lazyFlags(html)).as(html).containsExactly(false, false, false, true, true, true);
    }

    /** For each {@code <img} of {@code html} in order, whether it is lazy. */
    private static List<Boolean> lazyFlags(String html) {
        List<Boolean> flags = new ArrayList<>();
        int at = html.indexOf("<img");
        while (at >= 0) {
            int end = html.indexOf('>', at);
            String tag = html.substring(at, end);
            flags.add(tag.contains("loading=\"lazy\"") || tag.contains("loading='lazy'"));
            at = html.indexOf("<img", end);
        }
        return flags;
    }

    private static int count(String text, String part) {
        int count = 0;
        for (int at = text.indexOf(part); at >= 0; at = text.indexOf(part, at + part.length())) {
            count++;
        }
        return count;
    }
}
