package org.quarkword.coreblocks.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.blocksrender.runtime.Pipeline;
import org.quarkword.core.PostId;
import org.quarkword.core.RenderContext;
import org.quarkword.core.RenderPost;
import org.quarkword.core.SiteId;
import org.quarkword.posts.LinkBuilder;
import org.quarkword.posts.PostSnapshot;

/**
 * A password-protected post on its own page, with and without its password, on both databases: each post block shows
 * what WordPress shows for it, and only the post's own password (the visitor's cookie for it) unlocks it.
 */
class ProtectedPostBlocksDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = CoreBlocksApp.with(
            ProtectedPostBlocksDbTest.class,
            CoreRenders.class,
            TestMainQueries.class,
            PostFixtures.class,
            PostFixtures.Provisioner.class,
            Jdbc.class);

    /** Every post block, each followed by a bar so that an empty one shows. */
    static final String BLOCKS = "<!-- wp:post-title /-->|<!-- wp:post-content /-->|"
            + "<!-- wp:post-excerpt {\"moreText\":\"More\"} /-->|" + "<!-- wp:post-date /-->|";

    @Inject
    PostFixtures fixtures;

    @Inject
    TestMainQueries queries;

    @Inject
    Pipeline pipeline;

    @Inject
    LinkBuilder links;

    /** A front-end request for {@code post}'s page whose visitor's cookie gives the password of {@code given} only. */
    record Visit(SiteId site, Optional<RenderPost> post, long given) implements RenderContext {
        @Override
        public boolean passwordGiven(PostId id) {
            return id.value() == given;
        }
    }

    @AfterEach
    void cleanUp() throws Exception {
        fixtures.cleanUp();
    }

    @Test
    void everyPostBlockFollowsThePassword() throws Exception {
        PostSnapshot other =
                fixtures.create(PostFixtures.post("Other", "<p>Other.</p>").password("other"));
        PostSnapshot locked = fixtures.create(
                PostFixtures.post("Locked", "<!-- wp:paragraph -->\n<p>Hidden words here.</p>\n<!-- /wp:paragraph -->")
                        .password("secret")
                        .dateGmt(Instant.parse("2026-03-04T04:06:07Z")));
        long id = locked.id().value();
        String[] urls = CoreRenders.inRequest(scope -> queries.loginUrl() + "\u0000" + links.post(locked))
                .html()
                .split("\u0000", -1);

        String title = "<h2 class=\"wp-block-post-title\">Protected: Locked</h2>|";
        String form =
                "<div class=\"entry-content wp-block-post-content is-layout-flow wp-block-post-content-is-layout-flow\"><form action=\""
                        + urls[0]
                        + "?action=postpass\" class=\"post-password-form\" method=\"post\"><input type=\"hidden\""
                        + " name=\"redirect_to\" value=\"" + urls[1]
                        + "\" /></p>\n<p>This content is password-protected. To"
                        + " view it, please enter the password below.</p>\n<p><label for=\"pwbox-" + id + "\">Password:"
                        + " <input name=\"post_password\" id=\"pwbox-" + id
                        + "\" type=\"password\" spellcheck=\"false\""
                        + " required size=\"20\" /></label> <input type=\"submit\" name=\"Submit\" value=\"Enter\" /></p>\n"
                        + "</form>\n</div>|";
        String content =
                "<div class=\"entry-content wp-block-post-content is-layout-flow wp-block-post-content-is-layout-flow\">\n<p class=\"wp-block-paragraph\">Hidden"
                        + " words here.</p>\n</div>|";

        String more = "</p><p class=\"wp-block-post-excerpt__more-text\"><a class=\"wp-block-post-excerpt__more-link\""
                + " href=\"" + urls[1] + "\">More</a></p></div>|";
        String literal = "<div class=\"wp-block-post-excerpt\"><p class=\"wp-block-post-excerpt__excerpt\">There is no"
                + " excerpt because this is a protected post." + more;
        String excerpt =
                "<div class=\"wp-block-post-excerpt\"><p class=\"wp-block-post-excerpt__excerpt\">Hidden words here."
                        + more;

        String date = "<div class=\"wp-block-post-date\"><time datetime=\"2026-03-04T04:06:07+00:00\">March 4, 2026"
                + "</time></div>|";

        // no cookie: the prefixed title, the password form, the excerpt's literal with its more link, and no date
        assertThat(visit(locked, 0)).isEqualTo(title + form + literal + "|");
        // the cookie for this post: its content, its excerpt and its date
        assertThat(visit(locked, id)).isEqualTo(title + content + excerpt + date);
        // the cookie for another post unlocks nothing here
        assertThat(visit(locked, other.id().value())).isEqualTo(title + form + literal + "|");
    }

    /** {@link #BLOCKS} on {@code post}'s own page, for a visitor whose cookie gives the password of {@code given}. */
    private String visit(PostSnapshot post, long given) {
        return CoreRenders.inRequest(scope -> {
                    queries.set(TestMainQueries.singular(post));
                    return pipeline.doBlocks(BLOCKS, new Visit(post.site(), Optional.of(post.renderPost()), given));
                })
                .html();
    }
}
