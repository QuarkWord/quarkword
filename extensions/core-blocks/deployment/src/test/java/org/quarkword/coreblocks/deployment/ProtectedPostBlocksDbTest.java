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
import org.quarkword.media.MediaSnapshot;
import org.quarkword.posts.LinkBuilder;
import org.quarkword.posts.PostSnapshot;
import org.quarkword.security.UserProfile;
import org.quarkword.taxonomy.TermSnapshot;

/**
 * A password-protected post on its own page, with and without its password, on both databases: each post block shows
 * what WordPress shows for it, and only the post's own password (the visitor's cookie for it) unlocks it. The
 * featured image shows either way, as in WordPress; the first image of the post's content needs the password.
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
            + "<!-- wp:post-excerpt {\"moreText\":\"More\"} /-->|" + "<!-- wp:post-date /-->|"
            + "<!-- wp:post-time-to-read {\"displayMode\":\"words\"} /-->|"
            + "<!-- wp:post-terms {\"term\":\"category\"} /-->|<!-- wp:post-author {\"showAvatar\":false} /-->|"
            + "<!-- wp:post-author /-->|<!-- wp:avatar /-->|";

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
        UserProfile bob = fixtures.user("Bob <b>Writer</b> & \"Co\"", Optional.of(" Bob.Writer@Example.COM "));
        fixtures.member(PostFixtures.MAIN, bob.id(), "author");
        TermSnapshot local = fixtures.category("Local", 0);
        PostSnapshot other =
                fixtures.create(PostFixtures.post("Other", "<p>Other.</p>").password("other"));
        PostSnapshot locked = fixtures.create(
                PostFixtures.post("Locked", "<!-- wp:paragraph -->\n<p>Hidden words here.</p>\n<!-- /wp:paragraph -->")
                        .password("secret")
                        .author(bob.id())
                        .dateGmt(Instant.parse("2026-03-04T04:06:07Z")));
        fixtures.terms(locked, "category", local.id());
        long id = locked.id().value();
        String[] urls = CoreRenders.inRequest(scope -> queries.loginUrl() + "\u0000" + links.post(locked) + "\u0000"
                        + links.term("category", local.id(), local.slug()))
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

        String formWords = "<div class=\"wp-block-post-time-to-read\">13 words</div>|";
        String contentWords = "<div class=\"wp-block-post-time-to-read\">3 words</div>|";

        // the terms, the author and the avatar show with or without the password, as in WordPress
        String shown = "<div class=\"taxonomy-category wp-block-post-terms\"><a href=\"" + urls[2]
                + "\" rel=\"tag\">Local</a></div>|" + PostAuthorDbTest.PLAIN + "|" + PostAuthorDbTest.DEFAULT + "|"
                + AvatarDbTest.DEFAULT + "|";

        // no cookie: the prefixed title, the password form, the excerpt's literal with its more link, no date, and the
        // form's words
        assertThat(visit(locked, 0)).isEqualTo(title + form + literal + "|" + formWords + shown);
        // the cookie for this post: its content, its excerpt, its date and its words
        assertThat(visit(locked, id)).isEqualTo(title + content + excerpt + date + contentWords + shown);
        // the cookie for another post unlocks nothing here
        assertThat(visit(locked, other.id().value())).isEqualTo(title + form + literal + "|" + formWords + shown);
    }

    @Test
    void theFeaturedImageShowsAndTheFirstImageNeedsThePassword() throws Exception {
        MediaSnapshot photo = fixtures.image(PostFixtures.MAIN, "locked.jpg", 2000, 1500, "Alt");
        String content = "<p><img src=\"http://wp.test/secret.jpg\"></p>";
        PostSnapshot locked =
                fixtures.create(PostFixtures.post("Locked", content).password("secret"));
        fixtures.thumbnail(locked, photo.post().id().value());
        PostSnapshot imageOnly =
                fixtures.create(PostFixtures.post("Image only", content).password("secret"));
        String both = "<!-- wp:post-featured-image {\"isLink\":true} /-->|"
                + "<!-- wp:post-featured-image {\"useFirstImageFromPost\":true} /-->|";
        String url = CoreRenders.inRequest(scope -> links.post(locked)).html();

        // the featured image, with the prefixed title as the link's alternative text, wins over the first image
        String image =
                "<img width=\"2000\" height=\"1500\" src=\"" + photo.url() + "\" class=\"attachment-post-thumbnail"
                        + " size-post-thumbnail wp-post-image\" alt=\"Protected: Locked\" style=\"object-fit:cover;\""
                        + " decoding=\"async\" loading=\"lazy\" />";
        String featured = "<figure class=\"wp-block-post-featured-image\"><a href=\"" + url + "\" target=\"_self\" >"
                + image + "</a></figure>|<figure class=\"wp-block-post-featured-image\">"
                + image.replace(" alt=\"Protected: Locked\"", " alt=\"Alt\"") + "</figure>|";
        assertThat(visit(locked, 0, both)).isEqualTo(featured);
        assertThat(visit(locked, locked.id().value(), both)).isEqualTo(featured);

        // without a featured image: the first image only with the post's own password
        String first = "<!-- wp:post-featured-image {\"useFirstImageFromPost\":true} /-->|";
        assertThat(visit(imageOnly, 0, first)).isEqualTo("|");
        assertThat(visit(imageOnly, locked.id().value(), first)).isEqualTo("|");
        assertThat(visit(imageOnly, imageOnly.id().value(), first))
                .isEqualTo("<figure class=\"wp-block-post-featured-image\"><img src=\"http://wp.test/secret.jpg\""
                        + " style=\"object-fit:cover;\"></figure>|");
    }

    /** {@link #BLOCKS} on {@code post}'s own page, for a visitor whose cookie gives the password of {@code given}. */
    private String visit(PostSnapshot post, long given) {
        return visit(post, given, BLOCKS);
    }

    /** {@code markup} on {@code post}'s own page, for a visitor whose cookie gives the password of {@code given}. */
    private String visit(PostSnapshot post, long given, String markup) {
        return CoreRenders.inRequest(scope -> {
                    queries.set(TestMainQueries.singular(post));
                    return pipeline.doBlocks(markup, new Visit(post.site(), Optional.of(post.renderPost()), given));
                })
                .html();
    }
}
