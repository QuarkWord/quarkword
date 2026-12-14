package org.quarkword.coreblocks.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.lang.management.ManagementFactory;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.function.Supplier;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.blocks.BlockInstance;
import org.quarkword.blocks.BlockRenderContext;
import org.quarkword.blocks.BlockRenderer;
import org.quarkword.blocks.BlockRendering;
import org.quarkword.blocks.BlockType;
import org.quarkword.blocks.BlockTypeProvider;
import org.quarkword.blocksrender.BlockRenders;
import org.quarkword.blocksrender.RenderChains;
import org.quarkword.core.PostId;
import org.quarkword.lib.wpblocks.Block;
import org.quarkword.lib.wpblocks.WpBlocks;
import org.quarkword.posts.PostSnapshot;

/**
 * Posts that reach themselves through {@code core/post-content}, rendered cold: in a JVM that only interprets
 * ({@code -Xint}, the {@code cold-depth} test run, {@code -Dcold.depth=true}), as the first request after start-up
 * renders, and on a 512 KB stack. Each render stops as WordPress's guard stops it, or at the request's render depth,
 * and never overflows the stack; each stays within {@link Bounded}'s allocation bound and the {@link #COLD_LIMIT}. The
 * default test run skips this class.
 */
@EnabledIf("cold")
class PostContentDepthTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = CoreBlocksApp.with(
            PostContentDepthTest.class,
            CoreRenders.class,
            Bounded.class,
            TestMainQueries.class,
            PostFixtures.class,
            PostFixtures.Provisioner.class,
            Jdbc.class,
            FootnotesDbTest.LoopType.class,
            FootnotesDbTest.Loop.class,
            FootnotesDbTest.LoopRenderer.class,
            OnePostType.class,
            OnePostRenderer.class);

    private static final long STACK = 512 * 1024;

    /**
     * The time budget of a cold render. An interpreting JVM renders many times slower than a compiled one, and a shared
     * CI runner slower again: the megabyte of content takes about 3.5 s on a developer machine and took more than 10 s
     * on a CI runner. The budget is not what catches quadratic work: copying that grows with the square of the content
     * allocates far past {@link Bounded}'s allocation bound (200 bytes a unit), which does not depend on the runner's
     * speed. Work that grew with the square of the content would also take hours on a megabyte, so the budget still
     * tells linear work from quadratic where nothing is allocated.
     */
    private static final Duration COLD_LIMIT = Duration.ofSeconds(60);

    private static final JsonNodeFactory JSON = JsonNodeFactory.instance;

    private static final String POST_CONTENT = "<!-- wp:post-content /-->";

    /** Whether this JVM is the cold run's: asked for, and interpreting only. */
    static boolean cold() {
        return "true".equals(System.getProperty("cold.depth"))
                && ManagementFactory.getRuntimeMXBean().getInputArguments().contains("-Xint");
    }

    /**
     * A block that renders its inner blocks once, as the loop item of the post its {@code id} attribute names, then
     * resets the post data as a post loop does when it ends.
     */
    @ApplicationScoped
    public static class OnePostType implements BlockTypeProvider {
        @Override
        public List<BlockType> blockTypes() {
            ObjectNode attributes = JSON.objectNode();
            attributes.putObject("id").put("type", "integer");
            return List.of(
                    BlockType.builder("qw-test/one-post").attributes(attributes).build());
        }
    }

    @ApplicationScoped
    public static class OnePostRenderer implements BlockRenderer {

        @Inject
        BlockRenders renders;

        @Override
        public String blockName() {
            return "qw-test/one-post";
        }

        @Override
        public boolean skipInnerBlocks() {
            return true;
        }

        @Override
        public String render(BlockRenderContext context) {
            BlockInstance block = context.block().orElseThrow();
            JsonNode id = context.attributes().get("id");
            Optional<PostSnapshot> post = id != null && id.isIntegralNumber()
                    ? renders.scope().post(PostId.of(id.longValue()))
                    : Optional.empty();
            if (post.isEmpty()) {
                return "";
            }
            ObjectNode item = JSON.objectNode().put("postId", id.longValue()).put("postType", "post");
            String html = renders.withLoopPost(post.get().renderPost(), () -> renders.renderInner(block, item));
            // a post loop ends with wp_reset_postdata(), which gives the post data back to the main query's post
            renders.resetPostData();
            return html;
        }
    }

    @Inject
    PostFixtures fixtures;

    @Inject
    TestMainQueries queries;

    @Inject
    FootnotesDbTest.Loop loop;

    @Inject
    BlockRendering rendering;

    @Inject
    RenderChains chains;

    @AfterEach
    void cleanUp() throws Exception {
        loop.items = List.of();
        fixtures.cleanUp();
    }

    @Test
    void selfAndMutualReferenceStopAsWordPressDoes() throws Exception {
        PostSnapshot a = fixtures.create(PostFixtures.post("Mutual A", paragraph("A") + "\n\n" + POST_CONTENT));
        PostSnapshot b = fixtures.create(PostFixtures.post("Mutual B", paragraph("B") + "\n\n" + POST_CONTENT));
        loop.items = List.of(item(a), item(b));

        // one loop over both posts: each item shows its own paragraph once, its inner block empty
        String looped = cold(
                "a loop over two posts holding post-content",
                1,
                () -> CoreRenders.inRequestOnThisThread(scope -> {
                            StringBuilder out = new StringBuilder();
                            for (Block block : WpBlocks.parse("<!-- wp:qw-test/notes-loop -->" + POST_CONTENT
                                    + "<!-- /wp:qw-test/notes-loop -->")) {
                                out.append(rendering.render(block, OptionalLong.empty()));
                            }
                            return out.toString();
                        })
                        .html());
        assertThat(count(looped, "<p class=\"wp-block-paragraph\">A</p>")).isEqualTo(1);
        assertThat(count(looped, "<p class=\"wp-block-paragraph\">B</p>")).isEqualTo(1);
        assertThat(count(looped, "<div class=\"entry-content")).isEqualTo(2);

        // through its own block: once; as two siblings: once each; through the_content: twice
        assertThat(count(on(a, POST_CONTENT), "<p class=\"wp-block-paragraph\">A</p>"))
                .isEqualTo(1);
        assertThat(count(on(a, POST_CONTENT + POST_CONTENT), "<p class=\"wp-block-paragraph\">A</p>"))
                .isEqualTo(2);
        String theContent = cold(
                "the_content of a post holding post-content",
                1,
                () -> CoreRenders.inRequestOnThisThread(scope -> {
                            queries.set(TestMainQueries.singular(a));
                            return chains.content(a);
                        })
                        .html());
        assertThat(count(theContent, "<p class=\"wp-block-paragraph\">A</p>")).isEqualTo(2);
    }

    /**
     * Post A holds its paragraph, post-content and an excerpt of B; B holds its paragraph and post-content. A's
     * paragraph and B's excerpt show as often as WordPress shows them (once through A's own block, twice as two
     * siblings or through the_content), and B's paragraph never: the generated excerpt leaves B's post-content out.
     */
    @Test
    void aPostHoldingItsContentAndAnExcerptOfAnother() throws Exception {
        PostSnapshot b = fixtures.create(PostFixtures.post("B", paragraph("Bee words") + "\n\n" + POST_CONTENT));
        PostSnapshot a = fixtures.create(PostFixtures.post(
                "A",
                paragraph("Aye words") + "\n\n" + POST_CONTENT + "\n\n<!-- wp:qw-test/one-post {\"id\":"
                        + b.id().value() + "} --><!-- wp:post-excerpt /--><!-- /wp:qw-test/one-post -->"));
        String aye = "<p class=\"wp-block-paragraph\">Aye words</p>";
        String bee = "<p class=\"wp-block-paragraph\">Bee words</p>";
        String excerpt = "<p class=\"wp-block-post-excerpt__excerpt\">Bee words";

        String own = on(a, POST_CONTENT);
        assertThat(count(own, aye)).isEqualTo(1);
        assertThat(count(own, excerpt)).isEqualTo(1);
        assertThat(count(own, "<div class=\"entry-content")).isEqualTo(1);
        assertThat(own).doesNotContain(bee);

        String siblings = on(a, POST_CONTENT + POST_CONTENT);
        assertThat(count(siblings, aye)).isEqualTo(2);
        assertThat(count(siblings, excerpt)).isEqualTo(2);
        assertThat(count(siblings, "<div class=\"entry-content")).isEqualTo(2);
        assertThat(siblings).doesNotContain(bee);

        String theContent = cold(
                "the_content of a post holding post-content and an excerpt of another",
                a.content().length(),
                () -> CoreRenders.inRequestOnThisThread(scope -> {
                            queries.set(TestMainQueries.singular(a));
                            return chains.content(a);
                        })
                        .html());
        assertThat(count(theContent, aye)).isEqualTo(2);
        assertThat(count(theContent, excerpt)).isEqualTo(2);
        assertThat(count(theContent, "<div class=\"entry-content")).isEqualTo(1);
        assertThat(theContent).doesNotContain(bee);
    }

    @Test
    void aCycleOfPostsStopsAtTheFirstPostAgain() throws Exception {
        // A shows B, B shows C, C shows A: the guard holds A when C reaches it
        List<PostSnapshot> posts = chain(3);
        String html = on(posts.get(0), POST_CONTENT);
        for (int i = 0; i < 3; i++) {
            assertThat(count(html, "<p class=\"wp-block-paragraph\">P" + i + "</p>"))
                    .as("post %d", i)
                    .isEqualTo(1);
        }
        assertThat(count(html, "<div class=\"entry-content")).isEqualTo(3);
        assertThat(html.indexOf(">P0<")).isLessThan(html.indexOf(">P1<"));
        assertThat(html.indexOf(">P1<")).isLessThan(html.indexOf(">P2<"));
    }

    @Test
    void aLongChainOfPostsStopsAtTheRenderDepth() throws Exception {
        // each post shows the next one through post-content: WordPress follows all 300; the request's render depth
        // stops the chain long before, with no stack overflow
        List<PostSnapshot> posts = chain(300);
        String html = on(posts.get(0), POST_CONTENT);
        assertThat(html).contains("<p class=\"wp-block-paragraph\">P0</p>", "<p class=\"wp-block-paragraph\">P1</p>");
        assertThat(html).doesNotContain(">P299<");
        assertThat(count(html, "<div class=\"entry-content")).isLessThan(20);
    }

    @Test
    void aMegabyteOfContentIsBounded() throws Exception {
        StringBuilder content = new StringBuilder();
        while (content.length() < 1_000_000) {
            content.append(paragraph("word word word &amp; more")).append("\n\n");
        }
        PostSnapshot big = fixtures.create(PostFixtures.post("Big", content.toString()));
        String html = on(big, POST_CONTENT);
        assertThat(html).startsWith("<div class=\"entry-content").endsWith("</div>");
        assertThat(count(html, "<p class=\"wp-block-paragraph\">")).isEqualTo(count(content.toString(), "<p>"));
    }

    /**
     * {@code size} posts {@code P0}, {@code P1}, …, each holding its paragraph and a post-content block inside
     * {@code qw-test/one-post} naming the next post; the last names the first.
     */
    private List<PostSnapshot> chain(int size) throws Exception {
        List<PostSnapshot> posts = new ArrayList<>();
        for (int i = 0; i < size; i++) {
            posts.add(fixtures.create(PostFixtures.post("P" + i, paragraph("P" + i))));
        }
        List<PostSnapshot> linked = new ArrayList<>();
        for (int i = 0; i < size; i++) {
            long next = posts.get((i + 1) % size).id().value();
            linked.add(fixtures.update(
                    posts.get(i),
                    paragraph("P" + i) + "\n\n<!-- wp:qw-test/one-post {\"id\":" + next + "} -->" + POST_CONTENT
                            + "<!-- /wp:qw-test/one-post -->"));
        }
        return linked;
    }

    /** {@code markup} on {@code post}'s own page, cold, on a 512 KB stack, within {@link Bounded}'s bound. */
    private String on(PostSnapshot post, String markup) {
        return cold(
                "post-content of " + post.title(),
                post.content().length(),
                () -> CoreRenders.inRequestOnThisThread(scope -> {
                            queries.set(TestMainQueries.singular(post));
                            return scope.withPost(Optional.of(post.renderPost()), () -> {
                                StringBuilder out = new StringBuilder();
                                for (Block block : WpBlocks.parse(markup)) {
                                    out.append(rendering.render(
                                            block, OptionalLong.of(post.id().value())));
                                }
                                return out.toString();
                            });
                        })
                        .html());
    }

    private static String cold(String label, long size, Supplier<String> work) {
        return Bounded.boundedOnStack(label, size, STACK, COLD_LIMIT, work);
    }

    private static String paragraph(String text) {
        return "<!-- wp:paragraph -->\n<p>" + text + "</p>\n<!-- /wp:paragraph -->";
    }

    private static ObjectNode item(PostSnapshot post) {
        return JSON.objectNode().put("postId", post.id().value()).put("postType", "post");
    }

    private static int count(String text, String part) {
        int n = 0;
        for (int at = text.indexOf(part); at >= 0; at = text.indexOf(part, at + part.length())) {
            n++;
        }
        return n;
    }
}
