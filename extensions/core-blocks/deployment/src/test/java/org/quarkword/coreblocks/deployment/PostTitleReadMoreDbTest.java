package org.quarkword.coreblocks.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import java.util.List;
import java.util.Optional;
import java.util.OptionalLong;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.blocks.BlockRendering;
import org.quarkword.blocksrender.BlockRenders;
import org.quarkword.lib.wpblocks.Block;
import org.quarkword.lib.wpblocks.WpBlocks;
import org.quarkword.posts.LinkBuilder;
import org.quarkword.posts.PostSnapshot;
import org.quarkword.security.RunAs;
import org.quarkword.security.UserProfile;

/**
 * {@code core/post-title} and {@code core/read-more} on both databases, with the values WordPress 7.1.3 gives for the
 * same posts: the title's text is the global post's and its link the context post's; read more names the context
 * post. {@code {P}} in an expected value is the test's permalink of the context post.
 */
class PostTitleReadMoreDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = CoreBlocksApp.with(
            PostTitleReadMoreDbTest.class,
            CoreRenders.class,
            TestMainQueries.class,
            PostFixtures.class,
            PostFixtures.Provisioner.class,
            Jdbc.class);

    /** The main post's title as WordPress's title filters write it. */
    static final String MAIN_TITLE = "Hello &#8220;World&#8221; &#8212; it&#8217;s <em>here</em>";

    @Inject
    PostFixtures fixtures;

    @Inject
    TestMainQueries queries;

    @Inject
    BlockRendering rendering;

    @Inject
    BlockRenders renders;

    @Inject
    LinkBuilder links;

    @Inject
    RunAs runAs;

    @AfterEach
    void cleanUp() throws Exception {
        fixtures.cleanUp();
    }

    private PostSnapshot main() throws Exception {
        return fixtures.create(PostFixtures.post("Hello \"World\" -- it's <em>here</em>", "<p>Body.</p>"));
    }

    @Test
    void defaultTitleIsTheGlobalPostsUnescaped() throws Exception {
        PostSnapshot main = main();
        assertThat(on(main, "<!-- wp:post-title /-->"))
                .isEqualTo("<h2 class=\"wp-block-post-title\">" + MAIN_TITLE + "</h2>");
    }

    @Test
    void noContextRendersNothing() throws Exception {
        PostSnapshot main = main();
        // no global post gives no context postId
        String html = CoreRenders.inRequest(
                        scope -> render("<!-- wp:post-title /--><!-- wp:read-more /-->", OptionalLong.empty()))
                .html();
        assertThat(html).isEmpty();
    }

    @Test
    void levelZeroLinkAndHostileRelTarget() throws Exception {
        PostSnapshot main = main();
        String markup = "<!-- wp:post-title {\"level\":0,\"isLink\":true,\"rel\":\"noopener\\\" onmouseover=\\\"x\","
                + "\"linkTarget\":\"_blank\\\"><script>\"} /-->";
        assertThat(on(main, markup))
                .isEqualTo("<p class=\"wp-block-post-title\"><a href=\"" + permalink(main)
                        + "\" target=\"_blank&quot;&gt;&lt;script&gt;\" rel=\"noopener&quot; onmouseover=&quot;x\">"
                        + MAIN_TITLE + "</a></p>");
    }

    @Test
    void levelValues() throws Exception {
        PostSnapshot main = main();
        assertThat(on(main, "<!-- wp:post-title {\"level\":\"3\"} /-->")).startsWith("<h3 ");
        assertThat(on(main, "<!-- wp:post-title {\"level\":2.5} /-->")).startsWith("<h2 ");
        assertThat(on(main, "<!-- wp:post-title {\"level\":6} /-->")).startsWith("<h6 ");
        assertThat(on(main, "<!-- wp:post-title {\"level\":1} /-->")).startsWith("<h1 ");
        // WordPress writes <h7>, <h-1>, <h0> and <h0>: the default level instead
        for (String level : List.of("7", "-1", "\"0\"", "0.0", "1e2", "\"abc\"")) {
            String html = on(main, "<!-- wp:post-title {\"level\":" + level + "} /-->");
            assertThat(html)
                    .as("level %s", level)
                    .isEqualTo("<h2 class=\"wp-block-post-title\">" + MAIN_TITLE + "</h2>");
        }
    }

    @Test
    void protectedAndPrivatePrefixes() throws Exception {
        UserProfile author = fixtures.user("Pat Author", Optional.of("pat@example.test"));
        fixtures.member(PostFixtures.MAIN, author.id(), "author");
        PostSnapshot locked =
                fixtures.create(PostFixtures.post("Locked", "<p>Hidden.</p>").password("secret"));
        PostSnapshot mine = fixtures.create(
                PostFixtures.post("Mine", "<p>Private.</p>").status("private").author(author.id()));
        assertThat(on(locked, "<!-- wp:post-title /-->"))
                .isEqualTo("<h2 class=\"wp-block-post-title\">Protected: Locked</h2>");
        String asAuthor = CoreRenders.inRequest(scope -> {
                    try {
                        return runAs.call(author.id(), () -> {
                            queries.set(TestMainQueries.singular(mine));
                            return scope.withPost(
                                    Optional.of(mine.renderPost()),
                                    () -> render(
                                            "<!-- wp:post-title /-->",
                                            OptionalLong.of(mine.id().value())));
                        });
                    } catch (Exception e) {
                        throw new IllegalStateException(e);
                    }
                })
                .html();
        assertThat(asAuthor).isEqualTo("<h2 class=\"wp-block-post-title\">Private: Mine</h2>");
    }

    @Test
    void emptyTitleRendersNothing() throws Exception {
        PostSnapshot untitled = fixtures.create(PostFixtures.post("", "<p>Later.</p>"));
        assertThat(on(untitled, "<!-- wp:post-title {\"isLink\":true} /-->")).isEmpty();
        PostSnapshot zero = fixtures.create(PostFixtures.post("0", "<p>Zero.</p>"));
        assertThat(on(zero, "<!-- wp:post-title /-->")).isEmpty();
    }

    @Test
    void linkUsesTheContextTextTheGlobal() throws Exception {
        PostSnapshot prev = fixtures.create(PostFixtures.post("Earlier post", "<p>Earlier.</p>"));
        PostSnapshot main = main();
        String html = CoreRenders.inRequest(scope -> {
                    queries.set(TestMainQueries.singular(main));
                    // a loop's context names prev while main stays the global post
                    ObjectNode loopContext = JsonNodeFactory.instance.objectNode();
                    loopContext.put("postId", prev.id().value());
                    loopContext.put("postType", "post");
                    return scope.withPost(
                            Optional.of(main.renderPost()),
                            () -> renders.render(
                                    WpBlocks.parse("<!-- wp:post-title {\"isLink\":true} /-->")
                                            .get(0),
                                    loopContext,
                                    true));
                })
                .html();
        assertThat(html)
                .isEqualTo("<h2 class=\"wp-block-post-title\"><a href=\"" + permalink(prev) + "\" target=\"_self\" >"
                        + MAIN_TITLE + "</a></h2>");
    }

    @Test
    void legacyAlignAndLinkColour() throws Exception {
        PostSnapshot main = main();
        String markup = "<!-- wp:post-title {\"textAlign\":\"center\\\" x=\\\"y\",\"style\":{\"elements\":{\"link\":"
                + "{\"color\":{\"text\":\"#f00\"}}},\"typography\":{\"textAlign\":\"right\"}}} /-->";
        assertThat(on(main, markup))
                .isEqualTo("<h2 class=\"has-text-align-center&quot; x=&quot;y has-link-color wp-elements-1"
                        + " wp-block-post-title has-text-align-right\">" + MAIN_TITLE + "</h2>");
    }

    @Test
    void readMoreDefault() throws Exception {
        PostSnapshot main = main();
        assertThat(on(main, "<!-- wp:read-more /-->"))
                .isEqualTo("<a class=\"wp-block-read-more\" href=\"" + permalink(main) + "\" target=\"_self\">"
                        + "Read more<span class=\"screen-reader-text\">: " + MAIN_TITLE + "</span></a>");
    }

    @Test
    void readMoreContentTargetJustify() throws Exception {
        PostSnapshot main = main();
        String markup = "<!-- wp:read-more {\"content\":\"Keep <b>reading</b><script>x</script>\","
                + "\"linkTarget\":\"_blank\",\"justifyContent\":\"right\"} /-->";
        assertThat(on(main, markup))
                .isEqualTo("<a class=\"is-justified-right wp-block-read-more\" href=\"" + permalink(main)
                        + "\" target=\"_blank\">Keep <b>reading</b>x<span class=\"screen-reader-text\">: "
                        + MAIN_TITLE + "</span></a>");
    }

    @Test
    void readMoreUntitledAndProtected() throws Exception {
        PostSnapshot untitled = fixtures.create(PostFixtures.post("", "<p>Later.</p>"));
        assertThat(on(untitled, "<!-- wp:read-more /-->"))
                .isEqualTo("<a class=\"wp-block-read-more\" href=\"" + permalink(untitled) + "\" target=\"_self\">"
                        + "Read more<span class=\"screen-reader-text\">: untitled post "
                        + untitled.id().value() + "</span></a>");
        PostSnapshot locked =
                fixtures.create(PostFixtures.post("Locked", "<p>Hidden.</p>").password("secret"));
        assertThat(on(locked, "<!-- wp:read-more /-->"))
                .isEqualTo("<a class=\"wp-block-read-more\" href=\"" + permalink(locked) + "\" target=\"_self\">"
                        + "Read more<span class=\"screen-reader-text\">: Protected: Locked</span></a>");
    }

    /** {@code markup} rendered on {@code post}'s own page: it is the global post and the top-level context post. */
    private String on(PostSnapshot post, String markup) {
        return CoreRenders.inRequest(scope -> {
                    queries.set(TestMainQueries.singular(post));
                    return scope.withPost(
                            Optional.of(post.renderPost()),
                            () -> render(markup, OptionalLong.of(post.id().value())));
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

    /** {@code post}'s permalink as the blocks write it, read in a request. */
    private String permalink(PostSnapshot post) {
        return CoreRenders.inRequest(scope -> links.post(post)).html();
    }
}
