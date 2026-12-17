package org.quarkword.coreblocks.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.blocks.BlockRenderContext;
import org.quarkword.blocks.BlockRenderer;
import org.quarkword.blocks.BlockRendering;
import org.quarkword.blocks.BlockType;
import org.quarkword.blocks.BlockTypeProvider;
import org.quarkword.blocksrender.BlockRenders;
import org.quarkword.blocksrender.LoopItem;
import org.quarkword.blocksrender.MainQuery;
import org.quarkword.blocksrender.Queried;
import org.quarkword.blocksrender.RenderChains;
import org.quarkword.lib.wpblocks.Block;
import org.quarkword.lib.wpblocks.WpBlocks;
import org.quarkword.posts.LinkBuilder;
import org.quarkword.posts.PostSnapshot;

/**
 * {@code core/post-content} on both databases, with the values WordPress 7.1.3 gives for the same posts: the global
 * post's content page through the {@code the_content} filters, in its wrapper, guarded per request by the context's
 * {@code postId}. {@code {P}} in an expected value is the test's permalink of the post.
 */
class PostContentDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = CoreBlocksApp.with(
            PostContentDbTest.class,
            CoreRenders.class,
            TestMainQueries.class,
            PostFixtures.class,
            PostFixtures.Provisioner.class,
            Jdbc.class,
            ThrowingType.class,
            Throwing.class);

    /** The wrapper's start tag on the test application's theme, without the tag name. */
    static final String WRAPPER =
            " class=\"entry-content wp-block-post-content is-layout-flow wp-block-post-content-is-layout-flow\">";

    static final String MAIN_CONTENT =
            "<!-- wp:paragraph -->\n<p>First paragraph with <strong>bold</strong> words.</p>\n"
                    + "<!-- /wp:paragraph -->\n\n<!-- wp:paragraph -->\n<p>Second &amp; last -- paragraph&nbsp;here.</p>\n"
                    + "<!-- /wp:paragraph -->";

    static final String MAIN_SHOWN = "\n<p class=\"wp-block-paragraph\">First paragraph with <strong>bold</strong>"
            + " words.</p>\n\n\n\n<p class=\"wp-block-paragraph\">Second &amp; last &#8212; paragraph&nbsp;here.</p>\n";

    static final String SELF_CONTENT = "<!-- wp:paragraph -->\n<p>Before.</p>\n<!-- /wp:paragraph -->\n\n"
            + "<!-- wp:post-content /-->\n\n<!-- wp:paragraph -->\n<p>After.</p>\n<!-- /wp:paragraph -->";

    /** The self-referencing post through one post-content block: the inner block writes nothing. */
    static final String SELF_ONCE = "<div" + WRAPPER + "\n<p class=\"wp-block-paragraph\">Before.</p>\n\n\n\n\n\n"
            + "<p class=\"wp-block-paragraph\">After.</p>\n</div>";

    static final String MORE_CONTENT = "<!-- wp:paragraph -->\n<p>Teaser text.</p>\n<!-- /wp:paragraph -->\n\n"
            + "<!-- wp:more -->\n<!--more-->\n<!-- /wp:more -->\n\n<!-- wp:paragraph -->\n<p>Rest text.</p>\n"
            + "<!-- /wp:paragraph -->";

    static final String PAGED_CONTENT = "<!-- wp:paragraph -->\n<p>Page one.</p>\n<!-- /wp:paragraph -->\n\n"
            + "<!-- wp:nextpage -->\n<!--nextpage-->\n<!-- /wp:nextpage -->\n\n<!-- wp:paragraph -->\n<p>Page two.</p>\n"
            + "<!-- /wp:paragraph -->";

    private static final JsonNodeFactory JSON = JsonNodeFactory.instance;

    @Inject
    PostFixtures fixtures;

    @Inject
    TestMainQueries queries;

    @Inject
    BlockRendering rendering;

    @Inject
    BlockRenders renders;

    @Inject
    RenderChains chains;

    @Inject
    LinkBuilder links;

    @AfterEach
    void cleanUp() throws Exception {
        fixtures.cleanUp();
    }

    @Test
    void contentOfTheGlobalPostInItsWrapper() throws Exception {
        PostSnapshot main = fixtures.create(PostFixtures.post("Main", MAIN_CONTENT));
        assertThat(on(main, "<!-- wp:post-content /-->")).isEqualTo("<div" + WRAPPER + MAIN_SHOWN + "</div>");
    }

    @Test
    void noContextRendersNothing() throws Exception {
        fixtures.create(PostFixtures.post("Main", MAIN_CONTENT));
        String html = CoreRenders.inRequest(scope -> render("<!-- wp:post-content /-->", OptionalLong.empty()))
                .html();
        assertThat(html).isEmpty();
    }

    @Test
    void contextPostIdOtherThanTheGlobalPostShowsTheGlobalPostsContent() throws Exception {
        PostSnapshot main = fixtures.create(PostFixtures.post("Main", MAIN_CONTENT));
        PostSnapshot other = fixtures.create(PostFixtures.post("Other", "<p>Other.</p>"));
        String expected = "<div" + WRAPPER + MAIN_SHOWN + "</div>";
        // the context names another post, a junk id or no post: WordPress shows the global post's content all the same
        for (JsonNode id : List.<JsonNode>of(
                JSON.numberNode(other.id().value()),
                JSON.textNode("abc"),
                JSON.numberNode(999999),
                JSON.numberNode(-3),
                JSON.textNode(""))) {
            assertThat(withContext(main, "<!-- wp:post-content /-->", id))
                    .as("postId %s", id)
                    .isEqualTo(expected);
        }
        // a list or an object as the id stops WordPress's page; nothing is written
        assertThat(withContext(
                        main, "<!-- wp:post-content /-->", JSON.arrayNode().add(1)))
                .isEmpty();
        assertThat(withContext(main, "<!-- wp:post-content /-->", JSON.objectNode()))
                .isEmpty();
    }

    @Test
    void tagNameValues() throws Exception {
        PostSnapshot main = fixtures.create(PostFixtures.post("Main", MAIN_CONTENT));
        assertThat(on(main, "<!-- wp:post-content {\"tagName\":\"SECTION\"} /-->"))
                .isEqualTo("<section" + WRAPPER + MAIN_SHOWN + "</section>");
        assertThat(on(main, "<!-- wp:post-content {\"tagName\":\"main\"} /-->"))
                .isEqualTo("<main" + WRAPPER + MAIN_SHOWN + "</main>");
        assertThat(on(main, "<!-- wp:post-content {\"tagName\":\"ArTiClE\"} /-->"))
                .isEqualTo("<article" + WRAPPER + MAIN_SHOWN + "</article>");
        for (String tagName : List.of("\"span\"", "5", "[\"main\"]", "{\"a\":\"main\"}", "\"main \"", "\"\"")) {
            assertThat(on(main, "<!-- wp:post-content {\"tagName\":" + tagName + "} /-->"))
                    .as("tagName %s", tagName)
                    .isEqualTo("<div" + WRAPPER + MAIN_SHOWN + "</div>");
        }
    }

    @Test
    void guardKeyedByContextId() throws Exception {
        PostSnapshot self = fixtures.create(PostFixtures.post("Self", SELF_CONTENT));
        long id = self.id().value();
        // through the block: the content once, the inner block empty
        assertThat(on(self, "<!-- wp:post-content /-->")).isEqualTo(SELF_ONCE);
        // two siblings both render: the guard holds the id only while its block renders
        assertThat(on(self, "<!-- wp:post-content /--><!-- wp:post-content /-->"))
                .isEqualTo(SELF_ONCE + SELF_ONCE);
        // through the_content the outer pass is not guarded, so the content shows twice
        String theContent = CoreRenders.inRequest(scope -> {
                    queries.set(TestMainQueries.singular(self));
                    return chains.content(self);
                })
                .html();
        assertThat(theContent)
                .isEqualTo("\n<p class=\"wp-block-paragraph\">Before.</p>\n\n\n" + SELF_ONCE
                        + "\n\n\n<p class=\"wp-block-paragraph\">After.</p>\n");
        // the key is the post id PHP's (int) reads: every spelling of the id is the same key, so the inner block
        // (whose context names the global post by its integer id) is held. WordPress keys the id as a PHP array key,
        // where " n", "0n" and "n.0" are other keys, so there the content shows once more inside (php, blocks-render
        // D11)
        for (String text : List.of(Long.toString(id), " " + id, "0" + id, id + ".0", id + "x")) {
            assertThat(withContext(self, "<!-- wp:post-content /-->", JSON.textNode(text)))
                    .as(text)
                    .isEqualTo(SELF_ONCE);
        }
        // a float is read as its integer part, a fraction included
        assertThat(withContext(self, "<!-- wp:post-content /-->", JSON.numberNode(id + 0.0)))
                .isEqualTo(SELF_ONCE);
        assertThat(withContext(self, "<!-- wp:post-content /-->", JSON.numberNode(id + 0.5)))
                .isEqualTo(SELF_ONCE);
        // true is the id 1, another post: the content shows once more inside
        String twice = "<div" + WRAPPER + "\n<p class=\"wp-block-paragraph\">Before.</p>\n\n\n" + SELF_ONCE
                + "\n\n\n<p class=\"wp-block-paragraph\">After.</p>\n</div>";
        assertThat(withContext(self, "<!-- wp:post-content /-->", JSON.booleanNode(true)))
                .isEqualTo(twice);
    }

    /** A test block that throws while it is armed. */
    @ApplicationScoped
    public static class ThrowingType implements BlockTypeProvider {
        @Override
        public List<BlockType> blockTypes() {
            return List.of(BlockType.builder("qw-test/throws").build());
        }
    }

    @ApplicationScoped
    public static class Throwing implements BlockRenderer {

        private volatile boolean armed;

        /** Makes the next render throw. */
        public void arm() {
            armed = true;
        }

        /** Whether the next render will throw. */
        public boolean armed() {
            return armed;
        }

        @Override
        public String blockName() {
            return "qw-test/throws";
        }

        @Override
        public String render(BlockRenderContext context) {
            if (armed) {
                armed = false;
                throw new IllegalStateException("thrown inside the post's content");
            }
            return "";
        }
    }

    @Inject
    Throwing throwing;

    @Test
    void theGuardIsReleasedWhenARenderInsideTheContentThrows() throws Exception {
        PostSnapshot post = fixtures.create(PostFixtures.post(
                "Throws",
                "<!-- wp:paragraph -->\n<p>Kept.</p>\n<!-- /wp:paragraph -->\n\n<!-- wp:qw-test/throws /-->"));
        throwing.arm();
        String[] out = CoreRenders.inRequest(scope -> {
                    queries.set(TestMainQueries.singular(post));
                    return scope.withPost(Optional.of(post.renderPost()), () -> {
                        String first;
                        try {
                            first = render(
                                    "<!-- wp:post-content /-->",
                                    OptionalLong.of(post.id().value()));
                        } catch (RuntimeException e) {
                            first = "threw";
                        }
                        // a later sibling in the same request renders in full: the guard was released
                        return first + "\u0000"
                                + render(
                                        "<!-- wp:post-content /-->",
                                        OptionalLong.of(post.id().value()));
                    });
                })
                .html()
                .split("\u0000", -1);
        assertThat(throwing.armed()).isFalse();
        assertThat(out[1]).isEqualTo("<div" + WRAPPER + "\n<p class=\"wp-block-paragraph\">Kept.</p>\n\n\n</div>");
    }

    @Test
    void cdataIsEscapedBeforeTheFilters() throws Exception {
        PostSnapshot cdata = fixtures.create(
                PostFixtures.post("Cdata", "<!-- wp:paragraph -->\n<p>a]]>b</p>\n<!-- /wp:paragraph -->"));
        assertThat(on(cdata, "<!-- wp:post-content /-->"))
                .isEqualTo("<div" + WRAPPER + "\n<p class=\"wp-block-paragraph\">a]]&gt;b</p>\n</div>");
    }

    @Test
    void emptyContentNoWrapper() throws Exception {
        PostSnapshot empty = fixtures.create(PostFixtures.post("Empty body", ""));
        assertThat(on(empty, "<!-- wp:post-content /-->")).isEmpty();
        // a content of 0 goes through wpautop, which writes a paragraph: not empty
        PostSnapshot zero = fixtures.create(PostFixtures.post("Zero body", "0"));
        assertThat(on(zero, "<!-- wp:post-content /-->")).isEqualTo("<div" + WRAPPER + "<p>0</p>\n</div>");
    }

    @Test
    void nextpageAppendsLinkPagesBeforeTheFilters() throws Exception {
        PostSnapshot paged = fixtures.create(PostFixtures.post("Paged", PAGED_CONTENT));
        String[] pages = CoreRenders.inRequest(scope -> links.postPage(paged, 1) + "|" + links.postPage(paged, 2))
                .html()
                .replace("&", "&#038;")
                .split("\\|");
        assertThat(onPage(paged, 1, "<!-- wp:post-content /-->"))
                .isEqualTo("<div" + WRAPPER + "\n<p class=\"wp-block-paragraph\">Page one.</p>\n\n\n"
                        + "<p class=\"post-nav-links\">Pages: <span class=\"post-page-numbers current\""
                        + " aria-current=\"page\">1</span> <a href=\"" + pages[1]
                        + "\" class=\"post-page-numbers\">2</a></p></div>");
        assertThat(onPage(paged, 2, "<!-- wp:post-content /-->"))
                .isEqualTo("<div" + WRAPPER + "\n\n\n<p class=\"wp-block-paragraph\">Page two.</p>\n"
                        + "<p class=\"post-nav-links\">Pages: <a href=\"" + pages[0]
                        + "\" class=\"post-page-numbers\">1</a> <span class=\"post-page-numbers current\""
                        + " aria-current=\"page\">2</span></p></div>");
    }

    @Test
    void moreTagSingularAndInAList() throws Exception {
        PostSnapshot more = fixtures.create(PostFixtures.post("More", MORE_CONTENT));
        long id = more.id().value();
        assertThat(on(more, "<!-- wp:post-content /-->"))
                .isEqualTo("<div" + WRAPPER + "\n<p class=\"wp-block-paragraph\">Teaser text.</p>\n\n\n\n"
                        + "<span id=\"more-" + id + "\"></span>\n\n\n\n<p class=\"wp-block-paragraph\">Rest text.</p>\n"
                        + "</div>");
        // a list (the home page) whose global post is the post: the teaser and the more link
        String permalink = CoreRenders.inRequest(scope -> links.post(more)).html();
        String listed = CoreRenders.inRequest(scope -> {
                    queries.set(home(more));
                    return scope.withPost(
                            Optional.of(more.renderPost()),
                            () -> render("<!-- wp:post-content /-->", OptionalLong.of(id)));
                })
                .html();
        assertThat(listed)
                .isEqualTo("<div" + WRAPPER + "\n<p class=\"wp-block-paragraph\">Teaser text.</p>\n\n\n\n <a href=\""
                        + permalink + "#more-" + id + "\" class=\"more-link\"><span aria-label=\"Continue reading"
                        + " More\">(more&hellip;)</span></a></div>");
    }

    /**
     * After a post loop nested in an outer custom item, WordPress's reset gives the post data to the main query's post
     * while the global post stays the item's: the item's post-content shows the main query's post, and its
     * time-to-read counts that post's shown page.
     */
    @Test
    void afterANestedLoopTheItemShowsTheMainQueryPost() throws Exception {
        PostSnapshot charlie = fixtures.create(PostFixtures.post("Charlie", "Content of Charlie."));
        PostSnapshot kilo = fixtures.create(PostFixtures.post("Kilo", "Content of Kilo."));
        PostSnapshot india = fixtures.create(PostFixtures.post("India", "Content of India."));
        PostSnapshot zulu = fixtures.create(PostFixtures.post(
                "Zulu",
                "<!-- wp:paragraph -->\n<p>one</p>\n<!-- /wp:paragraph -->\n\n<!-- wp:more -->\n<!--more-->\n"
                        + "<!-- /wp:more -->\n\n<!-- wp:paragraph -->\n<p>rest</p>\n<!-- /wp:paragraph -->\n\n"
                        + "<!-- wp:nextpage -->\n<!--nextpage-->\n<!-- /wp:nextpage -->\n\n<!-- wp:paragraph -->\n"
                        + "<p>two</p>\n<!-- /wp:paragraph -->"));
        String markup = "<!-- wp:post-content /--><!-- wp:post-time-to-read {\"displayMode\":\"words\"} /-->";
        long id = kilo.id().value();
        String home = CoreRenders.inRequest(scope -> {
                    queries.set(home(charlie));
                    return renders.withLoopPost(kilo.renderPost(), LoopItem.secondary(scope.inTheLoop()), () -> {
                        String before = render("<!-- wp:post-content /-->", OptionalLong.of(id));
                        renders.withLoopPost(india.renderPost(), LoopItem.secondary(scope.inTheLoop()), () -> "");
                        renders.resetPostData();
                        return before + "|" + render("<!-- wp:post-content /-->", OptionalLong.of(id));
                    });
                })
                .html();
        assertThat(home)
                .isEqualTo("<div" + WRAPPER + "<p>Content of Kilo.</p>\n</div>|<div" + WRAPPER
                        + "<p>Content of Charlie.</p>\n</div>");
        String paged = CoreRenders.inRequest(scope -> {
                    queries.set(singular(zulu, 2));
                    return renders.withLoopPost(kilo.renderPost(), LoopItem.secondary(scope.inTheLoop()), () -> {
                        renders.withLoopPost(india.renderPost(), LoopItem.secondary(scope.inTheLoop()), () -> "");
                        renders.resetPostData();
                        return render(markup, OptionalLong.of(id));
                    });
                })
                .html();
        assertThat(paged)
                .isEqualTo("<div" + WRAPPER + "\n\n\n<p class=\"wp-block-paragraph\">two</p>\n</div>"
                        + "<div class=\"wp-block-post-time-to-read\">1 word</div>");
    }

    /**
     * A protected main post the visitor has not unlocked, as the post data after a nested loop: the item's
     * post-content shows that post's password form, and its time-to-read counts the form's words, as that post's own
     * page shows them (WordPress shows and counts the protected content there).
     */
    @Test
    void aProtectedPostDataPostShowsItsFormAfterANestedLoop() throws Exception {
        PostSnapshot mike =
                fixtures.create(PostFixtures.post("Mike", MAIN_CONTENT).password("pw"));
        PostSnapshot kilo = fixtures.create(PostFixtures.post("Kilo", "Content of Kilo."));
        PostSnapshot india = fixtures.create(PostFixtures.post("India", "Content of India."));
        String markup = "<!-- wp:post-content /--><!-- wp:post-time-to-read {\"displayMode\":\"words\"} /-->";
        long id = kilo.id().value();
        String html = CoreRenders.inRequest(scope -> {
                    queries.set(singular(mike, 0));
                    return renders.withLoopPost(kilo.renderPost(), LoopItem.secondary(scope.inTheLoop()), () -> {
                        renders.withLoopPost(india.renderPost(), LoopItem.secondary(scope.inTheLoop()), () -> "");
                        renders.resetPostData();
                        return render(markup, OptionalLong.of(id));
                    });
                })
                .html();
        assertThat(html)
                .startsWith("<div" + WRAPPER + "<form action=\"")
                .contains("<label for=\"pwbox-" + mike.id().value() + "\">")
                .doesNotContain("First paragraph")
                .endsWith("</div><div class=\"wp-block-post-time-to-read\">13 words</div>");
    }

    /** {@code markup} rendered on {@code post}'s own page: it is the global post and the top-level context post. */
    private String on(PostSnapshot post, String markup) {
        return onPage(post, 1, markup);
    }

    /** {@link #on} on content page {@code page} of the post's own page. */
    private String onPage(PostSnapshot post, int page, String markup) {
        return CoreRenders.inRequest(scope -> {
                    queries.set(singular(post, page));
                    return scope.withPost(
                            Optional.of(post.renderPost()),
                            () -> render(markup, OptionalLong.of(post.id().value())));
                })
                .html();
    }

    /** {@code markup} on {@code post}'s own page, with a context whose {@code postId} is {@code id}. */
    private String withContext(PostSnapshot post, String markup, JsonNode id) {
        return CoreRenders.inRequest(scope -> {
                    queries.set(TestMainQueries.singular(post));
                    ObjectNode context = JSON.objectNode();
                    context.set("postId", id);
                    context.put("postType", "post");
                    return scope.withPost(
                            Optional.of(post.renderPost()),
                            () -> renders.render(WpBlocks.parse(markup).get(0), context, true));
                })
                .html();
    }

    private String render(String markup, OptionalLong postId) {
        StringBuilder out = new StringBuilder();
        for (Block block : WpBlocks.parse(markup)) {
            out.append(rendering.render(block, postId));
        }
        return out.toString();
    }

    /** The singular main query of {@code post} on content page {@code page}. */
    static MainQuery singular(PostSnapshot post, int page) {
        return new MainQuery(
                List.of(post),
                1,
                1,
                0,
                page,
                Set.of("is_single", "is_singular"),
                Optional.of(new Queried.Post(post)),
                Map.of(),
                Optional.of(post),
                "/",
                Map.of());
    }

    /** The home page's main query, listing {@code post} as its global post. */
    static MainQuery home(PostSnapshot post) {
        return new MainQuery(
                List.of(post),
                1,
                1,
                0,
                0,
                Set.of("is_home"),
                Optional.empty(),
                Map.of(),
                Optional.of(post),
                "/",
                Map.of());
    }
}
