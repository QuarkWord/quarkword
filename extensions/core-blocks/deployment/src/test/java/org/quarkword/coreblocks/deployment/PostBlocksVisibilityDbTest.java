package org.quarkword.coreblocks.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.OptionalLong;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.blocks.BlockRendering;
import org.quarkword.lib.wpblocks.Block;
import org.quarkword.lib.wpblocks.WpBlocks;
import org.quarkword.media.MediaSnapshot;
import org.quarkword.posts.LinkBuilder;
import org.quarkword.posts.PostSnapshot;
import org.quarkword.security.UserProfile;
import org.quarkword.taxonomy.TermSnapshot;

/**
 * A loop whose items name posts a visitor may not read (a draft, another author's private post, a post of another
 * site, an id no post has) beside one the visitor may read, on both databases: the post blocks (the avatar, the
 * author blocks, the featured image and the post terms among them) show nothing of the posts the visitor may not
 * read, and what WordPress shows of the readable one.
 */
class PostBlocksVisibilityDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = CoreBlocksApp.with(
            PostBlocksVisibilityDbTest.class,
            CoreRenders.class,
            TestMainQueries.class,
            PostFixtures.class,
            PostFixtures.Provisioner.class,
            Jdbc.class,
            FootnotesDbTest.LoopType.class,
            FootnotesDbTest.Loop.class,
            FootnotesDbTest.LoopRenderer.class);

    private static final JsonNodeFactory JSON = JsonNodeFactory.instance;

    /** The readable item's excerpt. */
    private static final String EXCERPT =
            "<div class=\"wp-block-post-excerpt\"><p class=\"wp-block-post-excerpt__excerpt\">Shown body. </p></div>";

    /** The Gravatar address of {@code wanda@example.test}. */
    private static final String AVATAR =
            "https://secure.gravatar.com/avatar/" + "20cf0ccfb9789b3695e338d06c488b9f42c85bd4791a77d92eaf37ad251e07e5";

    /** The readable item's date, on the site's default zone (UTC). */
    private static final String DATE = "<time datetime=\"2026-03-04T04:06:07+00:00\">March 4, 2026</time>";

    /** The author blocks, each with what it can show of the author: avatar, link, biography. */
    private static final String AUTHORS =
            "<!-- wp:post-author {\"showBio\":true,\"isLink\":true} /-->|<!-- wp:post-author-name {\"isLink\":true} /-->|"
                    + "<!-- wp:post-author-biography /-->|";

    /** The post terms block, with a prefix and a suffix of its own. */
    private static final String TERMS =
            "<!-- wp:post-terms {\"term\":\"category\",\"prefix\":\"In: \",\"suffix\":\".\"} /-->";

    /** The post blocks rendered in each item, separated so that an empty one shows. */
    private static final String BLOCKS =
            "<!-- wp:qw-test/notes-loop --><!-- wp:post-title {\"isLink\":true} /-->|<!-- wp:read-more /-->|"
                    + "<!-- wp:post-excerpt /-->|<!-- wp:post-date {\"isLink\":true} /-->|"
                    + "<!-- wp:avatar {\"isLink\":true} /-->|" + AUTHORS
                    + "<!-- wp:post-featured-image {\"isLink\":true} /-->|" + TERMS + "<!-- /wp:qw-test/notes-loop -->";

    /** {@link #BLOCKS} with an unlinked title. */
    private static final String UNLINKED =
            "<!-- wp:qw-test/notes-loop --><!-- wp:post-title /-->|<!-- wp:read-more /-->|<!-- wp:post-excerpt /-->"
                    + "|<!-- wp:post-date /-->|<!-- wp:avatar /-->|" + AUTHORS
                    + "<!-- wp:post-featured-image /-->|" + TERMS + "<!-- /wp:qw-test/notes-loop -->";

    @Inject
    PostFixtures fixtures;

    @Inject
    FootnotesDbTest.Loop loop;

    @Inject
    BlockRendering rendering;

    @Inject
    LinkBuilder links;

    @Inject
    TestMainQueries queries;

    @AfterEach
    void cleanUp() throws Exception {
        loop.items = List.of();
        fixtures.cleanUp();
    }

    @Test
    void unreadableContextPostsShowNothing() throws Exception {
        UserProfile other = fixtures.user("Otto Other", Optional.of("otto@example.test"), "Otto's own words.");
        fixtures.member(PostFixtures.MAIN, other.id(), "author");
        UserProfile writer = fixtures.user("Wanda Writer", Optional.of("wanda@example.test"), "Wanda writes.");
        fixtures.member(PostFixtures.MAIN, writer.id(), "author");
        PostSnapshot shown = fixtures.create(PostFixtures.post("Shown", "<p>Shown body.</p>")
                .author(writer.id())
                .dateGmt(Instant.parse("2026-03-04T04:06:07Z")));
        PostSnapshot draft =
                fixtures.create(PostFixtures.post("Draft", "<p>Draft body.</p>").status("draft"));
        PostSnapshot hidden = fixtures.create(PostFixtures.post("Hidden", "<p>Hidden body.</p>")
                .status("private")
                .author(other.id()));
        PostSnapshot elsewhere =
                fixtures.create(fixtures.site("elsewhere"), PostFixtures.post("Elsewhere", "<p>Elsewhere body.</p>"));
        // every post of the loop has a featured image; only the readable one may show it
        MediaSnapshot image = fixtures.image(PostFixtures.MAIN, "shown.jpg", 2000, 1500, "Shown image");
        for (PostSnapshot post : List.of(shown, draft, hidden)) {
            fixtures.thumbnail(post, image.post().id().value());
        }
        fixtures.thumbnail(elsewhere, image.post().id().value());
        // the readable post's category, and one only the posts the visitor may not read have
        TermSnapshot topic = fixtures.category("Topic", 0);
        TermSnapshot secret = fixtures.category("Secret topic", 0);
        fixtures.terms(shown, "category", topic.id());
        fixtures.terms(draft, "category", secret.id());
        fixtures.terms(hidden, "category", secret.id());
        loop.items = List.of(
                item(shown.id().value()),
                item(draft.id().value()),
                item(hidden.id().value()),
                item(elsewhere.id().value()),
                item(999999));

        // the loop is on a page the visitor reads, so the global post is readable while four items are not
        PostSnapshot page = fixtures.create(PostFixtures.page("Host page", "<p>Host body.</p>"));
        String link = CoreRenders.inRequest(scope -> links.post(shown)).html();
        String authorLink =
                CoreRenders.inRequest(scope -> links.author(writer.id())).html();
        // the readable item's author's avatar; in the main loop, so the first media are not lazy
        String avatar = "<img alt='Wanda Writer Avatar' src='" + AVATAR + "?s=96&#038;d=mm&#038;r=g' srcset='" + AVATAR
                + "?s=192&#038;d=mm&#038;r=g 2x' class='avatar avatar-96 photo wp-block-avatar__image' height='96'"
                + " width='96' decoding='async'/>";
        // the readable item's author blocks; the post author block's avatar is the item's second medium, so eager too
        String authors = "|<div class=\"wp-block-post-author\"><div class=\"wp-block-post-author__avatar\"><img alt=''"
                + " src='" + AVATAR + "?s=48&#038;d=mm&#038;r=g' srcset='" + AVATAR + "?s=96&#038;d=mm&#038;r=g 2x'"
                + " class='avatar avatar-48 photo' height='48' width='48' decoding='async'/></div><div"
                + " class=\"wp-block-post-author__content\"><p class=\"wp-block-post-author__name\"><a href=\""
                + authorLink + "\" target=\"_self\">Wanda Writer</a></p><p class=\"wp-block-post-author__bio\">Wanda"
                + " writes.</p></div></div>|<div class=\"wp-block-post-author-name\"><a href=\"" + authorLink
                + "\" target=\"_self\" class=\"wp-block-post-author-name__link\">Wanda Writer</a></div>|<div"
                + " class=\"wp-block-post-author-biography\">Wanda writes.</div>|";
        // the readable item's featured image: its third medium in the main loop and its first large one
        String featured =
                "<img width=\"2000\" height=\"1500\" src=\"" + image.url() + "\" class=\"attachment-post-thumbnail"
                        + " size-post-thumbnail wp-post-image\" alt=\"%s\" style=\"object-fit:cover;\" decoding=\"async\""
                        + " fetchpriority=\"high\" />";

        // the readable item's terms
        String terms = "<div class=\"taxonomy-category wp-block-post-terms\"><span"
                + " class=\"wp-block-post-terms__prefix\">In: </span><a href=\""
                + CoreRenders.inRequest(scope -> links.term("category", topic.id(), topic.slug()))
                        .html()
                + "\" rel=\"tag\">Topic</a><span class=\"wp-block-post-terms__suffix\">.</span></div>";
        String readable = "<li><h2 class=\"wp-block-post-title\"><a href=\"" + link + "\" target=\"_self\" >Shown</a>"
                + "</h2>|<a class=\"wp-block-read-more\" href=\"" + link + "\" target=\"_self\">Read more"
                + "<span class=\"screen-reader-text\">: Shown</span></a>|" + EXCERPT
                + "|<div class=\"wp-block-post-date\">"
                + "<a href=\"" + link + "\">" + DATE + "</a></div>|<div class=\"wp-block-avatar\"><a href=\""
                + authorLink + "\" target=\"_self\"  class=\"wp-block-avatar__link\">" + avatar + "</a></div>" + authors
                + "<figure class=\"wp-block-post-featured-image\"><a href=\"" + link + "\" target=\"_self\" >"
                + featured.formatted("Shown") + "</a></figure>|" + terms + "</li>";
        String unlinked = "<li><h2 class=\"wp-block-post-title\">Shown</h2>|<a class=\"wp-block-read-more\" href=\""
                + link + "\" target=\"_self\">Read more<span class=\"screen-reader-text\">: Shown</span></a>|" + EXCERPT
                + "|<div class=\"wp-block-post-date\">" + DATE + "</div>|<div class=\"wp-block-avatar\">" + avatar
                + "</div>" + authors + "<figure class=\"wp-block-post-featured-image\">"
                + featured.formatted("Shown image") + "</figure>|" + terms + "</li>";
        String linkedItems = onPage(page, BLOCKS);
        String unlinkedItems = onPage(page, UNLINKED);
        assertThat(linkedItems).isEqualTo(readable + "<li>|||||||||</li>".repeat(4));
        assertThat(unlinkedItems).isEqualTo(unlinked + "<li>|||||||||</li>".repeat(4));
        for (String items : List.of(linkedItems, unlinkedItems)) {
            for (String name :
                    List.of("Draft", "Hidden", "Elsewhere", "Host page", "Host body", "Otto", "own words", "Secret")) {
                assertThat(items).doesNotContain(name);
            }
        }
    }

    @Test
    void timeToReadCountsThePostDataWhateverTheContextNames() throws Exception {
        UserProfile other = fixtures.user("Otto Other", Optional.of("otto@example.test"), "Otto's own words.");
        fixtures.member(PostFixtures.MAIN, other.id(), "author");
        String five = "<p>Five words of hidden text.</p>";
        PostSnapshot shown = fixtures.create(PostFixtures.post("Shown", "<p>Shown body.</p>"));
        PostSnapshot draft = fixtures.create(PostFixtures.post("Draft", five).status("draft"));
        PostSnapshot hidden = fixtures.create(
                PostFixtures.post("Hidden", five).status("private").author(other.id()));
        PostSnapshot elsewhere = fixtures.create(fixtures.site("elsewhere"), PostFixtures.post("Elsewhere", five));
        loop.items = List.of(
                item(shown.id().value()),
                item(draft.id().value()),
                item(hidden.id().value()),
                item(elsewhere.id().value()),
                item(999999));
        PostSnapshot page = fixtures.create(PostFixtures.page("Host page", "<p>One two three.</p>"));

        // WordPress counts get_the_content() of the post data, never the post the context names: the readable item
        // sets the post data up, so its own two words; the others are no loop items, so the post data stays on it and
        // they count its two words too, never the five words of a post the visitor may not read
        String items = onPage(
                page,
                "<!-- wp:qw-test/notes-loop --><!-- wp:post-time-to-read {\"displayMode\":\"words\"} /-->"
                        + "<!-- /wp:qw-test/notes-loop -->");
        assertThat(items)
                .isEqualTo("<li><div class=\"wp-block-post-time-to-read\">2 words</div></li>"
                        + "<li><div class=\"wp-block-post-time-to-read\">2 words</div></li>".repeat(4));
    }

    @Test
    void breadcrumbsListNothingOfUnreadableContextPosts() throws Exception {
        UserProfile other = fixtures.user("Otto Other", Optional.of("otto@example.test"), "Otto's own words.");
        fixtures.member(PostFixtures.MAIN, other.id(), "author");
        PostSnapshot shown = fixtures.create(PostFixtures.post("Shown", "<p>Shown body.</p>"));
        PostSnapshot draft =
                fixtures.create(PostFixtures.post("Draft", "<p>Draft body.</p>").status("draft"));
        PostSnapshot hidden = fixtures.create(PostFixtures.post("Hidden", "<p>Hidden body.</p>")
                .status("private")
                .author(other.id()));
        PostSnapshot elsewhere =
                fixtures.create(fixtures.site("elsewhere"), PostFixtures.post("Elsewhere", "<p>Elsewhere body.</p>"));
        TermSnapshot topic = fixtures.category("Topic", 0);
        TermSnapshot secret = fixtures.category("Secret topic", 0);
        fixtures.terms(shown, "category", topic.id());
        fixtures.terms(draft, "category", secret.id());
        fixtures.terms(hidden, "category", secret.id());
        loop.items = List.of(
                item(shown.id().value()),
                item(draft.id().value()),
                item(hidden.id().value()),
                item(elsewhere.id().value()),
                item(999999));
        PostSnapshot page = fixtures.create(PostFixtures.page("Host page", "<p>Host body.</p>"));
        String home = CoreRenders.inRequest(scope -> links.home()).html();

        // the readable item's trail; nothing at all for the others (WordPress writes the trail of any post)
        String items =
                onPage(page, "<!-- wp:qw-test/notes-loop --><!-- wp:breadcrumbs /--><!-- /wp:qw-test/notes-loop -->");
        assertThat(items)
                .isEqualTo("<li><nav style=\"--separator: &quot;/&quot;\" class=\"wp-block-breadcrumbs\""
                        + " aria-label=\"Breadcrumbs\"><ol><li><a href=\"" + home + "/\">Home</a></li><li><a href=\""
                        + home + "/?cat=" + topic.id().value() + "\">Topic</a></li><li><span aria-current=\"page\">"
                        + "Shown</span></li></ol></nav></li>" + "<li></li>".repeat(4));
        for (String name : List.of("Draft", "Hidden", "Elsewhere", "Secret", "Host page")) {
            assertThat(items).doesNotContain(name);
        }
    }

    /** {@code markup} rendered on {@code page}'s own request: the page is the main query's and the global post. */
    private String onPage(PostSnapshot page, String markup) {
        return CoreRenders.inRequest(scope -> {
                    queries.set(TestMainQueries.singular(page));
                    return scope.withPost(Optional.of(page.renderPost()), () -> {
                        StringBuilder out = new StringBuilder();
                        for (Block block : WpBlocks.parse(markup)) {
                            out.append(rendering.render(
                                    block, OptionalLong.of(page.id().value())));
                        }
                        return out.toString();
                    });
                })
                .html();
    }

    private static ObjectNode item(long postId) {
        ObjectNode item = JSON.objectNode();
        item.put("postId", postId);
        item.put("postType", "post");
        return item;
    }
}
