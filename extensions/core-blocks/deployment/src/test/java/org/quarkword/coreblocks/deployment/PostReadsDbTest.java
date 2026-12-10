package org.quarkword.coreblocks.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.quarkus.test.QuarkusExtensionTest;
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
import org.quarkword.blocksrender.MainQuery;
import org.quarkword.blocksrender.Queried;
import org.quarkword.blocksrender.RenderScope;
import org.quarkword.coreblocks.runtime.blocks.PostReads;
import org.quarkword.posts.PostSnapshot;
import org.quarkword.security.RunAs;
import org.quarkword.security.UserProfile;

/**
 * The two posts the post blocks read, on both databases: the global post (the main query's, with a preview's changes,
 * when it is the current post) and the post a block context's {@code postId} names (read as the viewer may read it,
 * its id taken only when it is a positive integer or a text of digits).
 */
class PostReadsDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = CoreBlocksApp.with(
            PostReadsDbTest.class,
            CoreRenders.class,
            TestMainQueries.class,
            PostFixtures.class,
            PostFixtures.Provisioner.class,
            Jdbc.class);

    private static final JsonNodeFactory JSON = JsonNodeFactory.instance;

    @Inject
    PostFixtures fixtures;

    @Inject
    TestMainQueries queries;

    @Inject
    RunAs runAs;

    @AfterEach
    void cleanUp() throws Exception {
        fixtures.cleanUp();
    }

    /** A block context whose {@code postId} is {@code id}; none at all for a Java null. */
    private static BlockRenderContext context(JsonNode id) {
        ObjectNode blockContext = JSON.objectNode();
        if (id != null) {
            blockContext.set("postId", id);
        }
        return new BlockRenderContext(
                "core/post-date", JSON.objectNode(), OptionalLong.empty(), "", blockContext, Optional.empty());
    }

    /** The title of the context post {@code id} names, read in a request of its own; {@code none} when empty. */
    private static String contextTitle(JsonNode id) {
        return CoreRenders.inRequest(scope -> title(PostReads.contextPost(context(id), scope)))
                .html();
    }

    private static String title(Optional<PostSnapshot> post) {
        return post.map(PostSnapshot::title).orElse("none");
    }

    @Test
    void contextIdsGoThroughPositiveId() throws Exception {
        PostSnapshot post = fixtures.create(PostFixtures.post("Stored", "x"));
        long id = post.id().value();
        assertThat(contextTitle(JSON.numberNode(id))).isEqualTo("Stored");
        assertThat(contextTitle(JSON.textNode(Long.toString(id)))).isEqualTo("Stored");
        List<JsonNode> junk = List.of(
                JSON.numberNode(-id),
                JSON.numberNode(id + 0.5),
                JSON.textNode(id + "abc"),
                JSON.booleanNode(true),
                JSON.numberNode(0),
                JSON.nullNode());
        for (JsonNode value : junk) {
            assertThat(contextTitle(value)).as("postId %s", value).isEqualTo("none");
        }
        assertThat(contextTitle(null)).isEqualTo("none");
        // isset: any value but null sets it
        for (JsonNode value : junk) {
            assertThat(PostReads.hasContextPostId(context(value)))
                    .as("postId %s", value)
                    .isEqualTo(!value.isNull());
        }
        assertThat(PostReads.hasContextPostId(context(null))).isFalse();
    }

    @Test
    void globalPostKeepsThePreview() throws Exception {
        PostSnapshot post = fixtures.create(PostFixtures.post("Stored", "x"));
        PostSnapshot other = fixtures.create(PostFixtures.post("Other", "y"));
        PostSnapshot preview = withTitle(post, "Previewed");
        String read = CoreRenders.inRequest(scope -> {
                    queries.set(singular(preview));
                    String global = title(PostReads.globalPost(scope));
                    String context = title(PostReads.contextPost(
                            context(JSON.numberNode(post.id().value())), scope));
                    // another current post is read as the viewer may read it
                    String pushed =
                            scope.withPost(Optional.of(other.renderPost()), () -> title(PostReads.globalPost(scope)));
                    return global + "|" + context + "|" + pushed;
                })
                .html();
        assertThat(read).isEqualTo("Previewed|Stored|Other");
        // no current post: no global post
        assertThat(CoreRenders.inRequest(scope -> title(PostReads.globalPost(scope)))
                        .html())
                .isEqualTo("none");
    }

    @Test
    void unreadablePostsAreEmpty() throws Exception {
        UserProfile author = fixtures.user("Ann Author", Optional.of("ann@example.test"));
        UserProfile other = fixtures.user("Otto Other", Optional.of("otto@example.test"));
        fixtures.member(PostFixtures.MAIN, author.id(), "author");
        fixtures.member(PostFixtures.MAIN, other.id(), "author");
        PostSnapshot draft = fixtures.create(PostFixtures.post("Draft", "x").status("draft"));
        PostSnapshot othersPrivate = fixtures.create(
                PostFixtures.post("Hidden", "x").status("private").author(other.id()));
        PostSnapshot ownPrivate =
                fixtures.create(PostFixtures.post("Own", "x").status("private").author(author.id()));
        PostSnapshot elsewhere = fixtures.create(fixtures.site("elsewhere"), PostFixtures.post("Elsewhere", "x"));

        assertThat(both(draft, Optional.empty())).isEqualTo("none|none");
        assertThat(both(elsewhere, Optional.empty())).isEqualTo("none|none");
        assertThat(both(othersPrivate, Optional.of(author))).isEqualTo("none|none");
        // the same reads find what the viewer may read
        assertThat(both(ownPrivate, Optional.of(author))).isEqualTo("Own|Own");
    }

    /**
     * The context post and the global post (pushed as the current post) for {@code post}, in a request of its own,
     * as {@code viewer} (a visitor when empty).
     */
    private String both(PostSnapshot post, Optional<UserProfile> viewer) {
        return CoreRenders.inRequest(scope -> {
                    try {
                        return viewer.isEmpty()
                                ? reads(post, scope)
                                : runAs.call(viewer.get().id(), () -> reads(post, scope));
                    } catch (Exception e) {
                        throw new IllegalStateException(e);
                    }
                })
                .html();
    }

    private static String reads(PostSnapshot post, RenderScope scope) {
        String context =
                title(PostReads.contextPost(context(JSON.numberNode(post.id().value())), scope));
        String global = scope.withPost(Optional.of(post.renderPost()), () -> title(PostReads.globalPost(scope)));
        return context + "|" + global;
    }

    /** A singular main query for {@code post}, as its own page shows it. */
    private static MainQuery singular(PostSnapshot post) {
        return new MainQuery(
                List.of(post),
                1,
                0,
                0,
                0,
                Set.of("is_single", "is_singular"),
                Optional.of(new Queried.Post(post)),
                Map.of(),
                Optional.of(post),
                "/",
                Map.of());
    }

    /** {@code post} with another title, as a preview's changes give it. */
    private static PostSnapshot withTitle(PostSnapshot post, String title) {
        return new PostSnapshot(
                post.id(),
                post.site(),
                post.type(),
                post.status(),
                post.slug(),
                title,
                post.content(),
                post.excerpt(),
                post.author(),
                post.parent(),
                post.menuOrder(),
                post.publishedAt(),
                post.createdAt(),
                post.modifiedAt(),
                post.commentStatus(),
                post.pingStatus(),
                post.password(),
                post.sticky(),
                post.guid(),
                post.meta(),
                post.version());
    }
}
