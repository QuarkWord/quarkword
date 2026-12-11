package org.quarkword.coreblocks.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import io.quarkus.arc.Arc;
import io.quarkus.security.identity.CurrentIdentityAssociation;
import io.quarkus.security.runtime.QuarkusPrincipal;
import io.quarkus.security.runtime.QuarkusSecurityIdentity;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.blocks.BlockRendering;
import org.quarkword.blocksrender.MainQuery;
import org.quarkword.blocksrender.Queried;
import org.quarkword.blocksrender.RenderScope;
import org.quarkword.core.SiteId;
import org.quarkword.core.UserId;
import org.quarkword.lib.wpblocks.Block;
import org.quarkword.lib.wpblocks.WpBlocks;
import org.quarkword.media.MediaSnapshot;
import org.quarkword.posts.LinkBuilder;
import org.quarkword.posts.PostSnapshot;
import org.quarkword.security.QuarkWordPrincipal;
import org.quarkword.security.UserProfile;
import org.quarkword.taxonomy.TermSnapshot;

/**
 * {@code core/post-navigation-link} on both databases, with the values WordPress 7.1.3 gives for the same posts and
 * attributes (ids and links are this test's own, on plain permalinks): the link to the post before or after the
 * global post of a singular request, among the posts of its type by date and then id, as the viewer may see them.
 */
class PostNavigationLinkDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = CoreBlocksApp.with(
            PostNavigationLinkDbTest.class,
            CoreRenders.class,
            TestMainQueries.class,
            PostFixtures.class,
            PostFixtures.Provisioner.class,
            Jdbc.class);

    private static final String PREVIOUS = "<!-- wp:post-navigation-link {\"type\":\"previous\"} /-->";

    private static final String NEXT = "<!-- wp:post-navigation-link /-->";

    private static final String EMPTY_NEXT =
            "<div class=\"post-navigation-link-next wp-block-post-navigation-link\"></div>";

    private static final String EMPTY_PREVIOUS =
            "<div class=\"post-navigation-link-previous wp-block-post-navigation-link\"></div>";

    @Inject
    PostFixtures fixtures;

    @Inject
    TestMainQueries queries;

    @Inject
    BlockRendering rendering;

    @Inject
    LinkBuilder links;

    String home;

    TermSnapshot other;

    TermSnapshot local;

    UserProfile bob;

    PostSnapshot prev;

    PostSnapshot main;

    PostSnapshot sametime;

    PostSnapshot locked;

    PostSnapshot mine;

    PostSnapshot draft;

    PostSnapshot next;

    @BeforeEach
    void posts() throws Exception {
        home = CoreRenders.inRequest(scope -> links.home()).html();
        bob = fixtures.user("Bob", Optional.of("bob@example.test"));
        fixtures.member(PostFixtures.MAIN, bob.id(), "author");
        other = fixtures.category("Other", 0);
        local = fixtures.category("Local", 0);
        prev = post("Earlier post", "2021-03-01T10:00:00Z", other);
        main = post("Hello \"World\" -- it's <em>here</em>", "2021-03-04T05:06:07Z", local);
        // the same date as main, made after it, so its id is higher
        sametime = post("Same time", "2021-03-04T05:06:07Z", local);
        locked = fixtures.create(PostFixtures.post("Locked", "<p>Hidden.</p>")
                .password("secret")
                .author(bob.id())
                .dateGmt(Instant.parse("2021-03-05T10:00:00Z")));
        mine = fixtures.create(PostFixtures.post("Mine", "<p>Private.</p>")
                .status("private")
                .author(bob.id())
                .dateGmt(Instant.parse("2021-03-06T10:00:00Z")));
        draft = fixtures.create(PostFixtures.post("Draft one", "<p>Draft.</p>")
                .status("draft")
                .author(bob.id())
                .dateGmt(Instant.parse("2021-03-07T10:00:00Z")));
        next = post("", "2021-03-08T10:00:00Z", other);
    }

    @AfterEach
    void cleanUp() throws Exception {
        fixtures.cleanUp();
    }

    private PostSnapshot post(String title, String date, TermSnapshot category) throws Exception {
        PostSnapshot post = fixtures.create(
                PostFixtures.post(title, "<p>Body.</p>").author(bob.id()).dateGmt(Instant.parse(date)));
        fixtures.terms(post, "category", category.id());
        return post;
    }

    @Test
    void previousAndNextDefaults() {
        assertThat(anonymous(main, PREVIOUS + NEXT))
                .isEqualTo("<div class=\"post-navigation-link-previous wp-block-post-navigation-link\"><a href=\""
                        + home + "/?p=" + prev.id().value() + "\" rel=\"prev\">Previous</a></div>"
                        + "<div class=\"post-navigation-link-next wp-block-post-navigation-link\"><a href=\"" + home
                        + "/?p=" + sametime.id().value() + "\" rel=\"next\">Next</a></div>");
    }

    @Test
    void sameDateTieBreak() {
        // the later of two posts of one date: main is before it, the protected post after it
        assertThat(anonymous(sametime, PREVIOUS + NEXT))
                .isEqualTo("<div class=\"post-navigation-link-previous wp-block-post-navigation-link\"><a href=\""
                        + home + "/?p=" + main.id().value() + "\" rel=\"prev\">Previous</a></div>"
                        + "<div class=\"post-navigation-link-next wp-block-post-navigation-link\"><a href=\"" + home
                        + "/?p=" + locked.id().value() + "\" rel=\"next\">Next</a></div>");
    }

    @Test
    void labelsArrowsAndLinkLabel() {
        String before = home + "/?p=" + prev.id().value();
        String after = home + "/?p=" + sametime.id().value();
        assertThat(anonymous(
                        main,
                        "<!-- wp:post-navigation-link {\"type\":\"previous\",\"showTitle\":true,\"arrow\":\"arrow\"} /-->"
                                + "<!-- wp:post-navigation-link {\"showTitle\":true,\"linkLabel\":true,"
                                + "\"arrow\":\"chevron\"} /-->"
                                + "<!-- wp:post-navigation-link {\"label\":\"Go <b>%title</b> on"
                                + " %date<script>x</script>\"} /-->"
                                + "<!-- wp:post-navigation-link {\"type\":\"previous\",\"label\":\"<i>Prev</i>\","
                                + "\"showTitle\":true} /-->"
                                + "<!-- wp:post-navigation-link {\"label\":\"L\",\"showTitle\":true,\"linkLabel\":true}"
                                + " /-->"))
                .isEqualTo("<div class=\"post-navigation-link-previous wp-block-post-navigation-link\"><span"
                        + " class=\"wp-block-post-navigation-link__arrow-previous is-arrow-arrow\""
                        + " aria-hidden=\"true\">\u2190</span><a href=\"" + before + "\" rel=\"prev\">Earlier post</a>"
                        + "</div><div class=\"post-navigation-link-next wp-block-post-navigation-link\"><a href=\""
                        + after + "\" rel=\"next\"><span class=\"post-navigation-link__label\">Next:</span> <span"
                        + " class=\"post-navigation-link__title\">Same time</span></a><span"
                        + " class=\"wp-block-post-navigation-link__arrow-next is-arrow-chevron\""
                        + " aria-hidden=\"true\">\u00bb</span></div>"
                        + "<div class=\"post-navigation-link-next wp-block-post-navigation-link\"><a href=\"" + after
                        + "\" rel=\"next\">Go <b>Same time</b> on March 4, 2021<script>x</script></a></div>"
                        + "<div class=\"post-navigation-link-previous wp-block-post-navigation-link\"><span"
                        + " class=\"post-navigation-link__label\"><i>Prev</i></span> <a href=\"" + before
                        + "\" rel=\"prev\">Earlier post</a></div>"
                        + "<div class=\"post-navigation-link-next wp-block-post-navigation-link\"><a href=\"" + after
                        + "\" rel=\"next\"><span class=\"post-navigation-link__label\">L</span> <span"
                        + " class=\"post-navigation-link__title\">Same time</span></a></div>");
    }

    @Test
    void titleGoesThroughTheTitleFiltersWithoutAPrefix() {
        // from the earlier post, main is next: its title texturized; the protected post's has no prefix
        assertThat(anonymous(prev, "<!-- wp:post-navigation-link {\"showTitle\":true} /-->"))
                .isEqualTo("<div class=\"post-navigation-link-next wp-block-post-navigation-link\"><a href=\"" + home
                        + "/?p=" + main.id().value() + "\" rel=\"next\">Hello &#8220;World&#8221; &#8212; it&#8217;s"
                        + " <em>here</em></a></div>");
    }

    @Test
    void protectedIsAdjacentUnprefixed() {
        assertThat(anonymous(sametime, "<!-- wp:post-navigation-link {\"showTitle\":true} /-->"))
                .isEqualTo("<div class=\"post-navigation-link-next wp-block-post-navigation-link\"><a href=\"" + home
                        + "/?p=" + locked.id().value() + "\" rel=\"next\">Locked</a></div>");
    }

    @Test
    void emptyTitleFallsBackToNextPost() {
        // from the protected post a visitor skips the private post and the draft
        String link = home + "/?p=" + next.id().value();
        assertThat(anonymous(
                        locked,
                        "<!-- wp:post-navigation-link {\"showTitle\":true} /-->"
                                + "<!-- wp:post-navigation-link {\"showTitle\":true,\"linkLabel\":true} /-->"))
                .isEqualTo("<div class=\"post-navigation-link-next wp-block-post-navigation-link\"><a href=\"" + link
                        + "\" rel=\"next\">Next Post</a></div><div class=\"post-navigation-link-next"
                        + " wp-block-post-navigation-link\"><a href=\"" + link + "\" rel=\"next\"><span"
                        + " class=\"post-navigation-link__label\">Next:</span> <span"
                        + " class=\"post-navigation-link__title\">Next Post</span></a></div>");
        // and the previous one of the earliest post here is the earlier post, never an untitled fallback
        assertThat(anonymous(next, "<!-- wp:post-navigation-link {\"type\":\"previous\",\"showTitle\":true} /-->"))
                .isEqualTo("<div class=\"post-navigation-link-previous wp-block-post-navigation-link\"><a href=\""
                        + home + "/?p=" + locked.id().value() + "\" rel=\"prev\">Locked</a></div>");
    }

    @Test
    void zeroTitleAndPlaceholdersInTexts() throws Exception {
        // a title PHP reads as empty falls back too, whichever the direction
        PostSnapshot zero = post("0", "2021-03-09T10:00:00Z", other);
        assertThat(anonymous(next, "<!-- wp:post-navigation-link {\"showTitle\":true} /-->"))
                .isEqualTo("<div class=\"post-navigation-link-next wp-block-post-navigation-link\"><a href=\"" + home
                        + "/?p=" + zero.id().value() + "\" rel=\"next\">Next Post</a></div>");
        assertThat(anonymous(zero, "<!-- wp:post-navigation-link {\"type\":\"previous\",\"showTitle\":true} /-->"))
                .isEqualTo("<div class=\"post-navigation-link-previous wp-block-post-navigation-link\"><a href=\""
                        + home + "/?p=" + next.id().value() + "\" rel=\"prev\">Previous Post</a></div>");
        // the title's own %date is replaced after %title; a %link in a label beside the title takes the link, and
        // the label in the link has its placeholders replaced
        PostSnapshot marked = post("A %date %title %link B", "2021-03-10T10:00:00Z", other);
        String link = "<a href=\"" + home + "/?p=" + marked.id().value() + "\" rel=\"next\">";
        String title = "A March 10, 2021 %title %link B";
        assertThat(anonymous(
                        zero,
                        "<!-- wp:post-navigation-link {\"showTitle\":true} /-->"
                                + "<!-- wp:post-navigation-link {\"label\":\"%title|%date|%link\",\"showTitle\":true} /-->"
                                + "<!-- wp:post-navigation-link {\"label\":\"%link %title %date\",\"showTitle\":true,"
                                + "\"linkLabel\":true} /--><!-- wp:post-navigation-link {\"label\":\"%link\"} /-->"))
                .isEqualTo("<div class=\"post-navigation-link-next wp-block-post-navigation-link\">" + link + title
                        + "</a></div><div class=\"post-navigation-link-next wp-block-post-navigation-link\"><span"
                        + " class=\"post-navigation-link__label\">%title|%date|" + link + title + "</a></span> " + link
                        + title + "</a></div><div class=\"post-navigation-link-next wp-block-post-navigation-link\">"
                        + link
                        + "<span class=\"post-navigation-link__label\">%link " + title + " March 10, 2021</span> <span"
                        + " class=\"post-navigation-link__title\">" + title + "</span></a></div><div"
                        + " class=\"post-navigation-link-next wp-block-post-navigation-link\">" + link
                        + "%link</a></div>");
    }

    @Test
    void valuesPhpReadsAsEmpty() {
        String next = "<a href=\"" + home + "/?p=" + sametime.id().value() + "\" rel=\"next\">";
        // a label of "0" is no label, a space is one; a taxonomy of "0" is none, so no term is asked for
        assertThat(anonymous(
                        main,
                        "<!-- wp:post-navigation-link {\"label\":\"0\"} /--><!-- wp:post-navigation-link"
                                + " {\"label\":\" \"} /--><!-- wp:post-navigation-link {\"label\":\"0\",\"showTitle\":true,"
                                + "\"linkLabel\":true} /--><!-- wp:post-navigation-link {\"taxonomy\":\"0\"} /-->"))
                .isEqualTo("<div class=\"post-navigation-link-next wp-block-post-navigation-link\">" + next
                        + "Next</a></div><div class=\"post-navigation-link-next wp-block-post-navigation-link\">" + next
                        + " </a></div><div class=\"post-navigation-link-next wp-block-post-navigation-link\">" + next
                        + "<span class=\"post-navigation-link__label\">Next:</span> <span"
                        + " class=\"post-navigation-link__title\">Same time</span></a></div><div"
                        + " class=\"post-navigation-link-next wp-block-post-navigation-link\">" + next
                        + "Next</a></div>");
        // the legacy alignment when set, as PHP writes the value
        StringBuilder expected = new StringBuilder();
        for (String written : List.of("", "0", "0", "", "1", "1.5")) {
            expected.append("<div class=\"post-navigation-link-next has-text-align-")
                    .append(written)
                    .append(" wp-block-post-navigation-link\">")
                    .append(next)
                    .append("Next</a></div>");
        }
        expected.append("<div class=\"post-navigation-link-next wp-block-post-navigation-link\">")
                .append(next)
                .append("Next</a></div>");
        StringBuilder markup = new StringBuilder();
        for (String value : List.of("\"\"", "\"0\"", "0", "false", "true", "1.5", "null")) {
            markup.append("<!-- wp:post-navigation-link {\"textAlign\":")
                    .append(value)
                    .append("} /-->");
        }
        assertThat(anonymous(main, markup.toString())).isEqualTo(expected.toString());
    }

    @Test
    void sameTermAndNoTerms() throws Exception {
        // in the same category: nothing before main in Local, the later post of its date after it
        assertThat(anonymous(
                        main,
                        "<!-- wp:post-navigation-link {\"type\":\"previous\",\"taxonomy\":\"category\","
                                + "\"showTitle\":true} /--><!-- wp:post-navigation-link {\"taxonomy\":\"category\","
                                + "\"showTitle\":true} /-->"))
                .isEqualTo(EMPTY_PREVIOUS + "<div class=\"post-navigation-link-next wp-block-post-navigation-link\">"
                        + "<a href=\"" + home + "/?p=" + sametime.id().value() + "\" rel=\"next\">Same time</a></div>");
        // in Other: next jumps over every post of another category
        assertThat(anonymous(prev, "<!-- wp:post-navigation-link {\"taxonomy\":\"category\"} /-->"))
                .isEqualTo("<div class=\"post-navigation-link-next wp-block-post-navigation-link\"><a href=\"" + home
                        + "/?p=" + next.id().value() + "\" rel=\"next\">Next</a></div>");
        // a post without tags has no post in the same tag
        assertThat(anonymous(main, "<!-- wp:post-navigation-link {\"taxonomy\":\"post_tag\"} /-->"))
                .isEqualTo(EMPTY_NEXT);
    }

    @Test
    void unknownTaxonomy() {
        for (String taxonomy : List.of("nope", "Category", "category ")) {
            assertThat(anonymous(main, "<!-- wp:post-navigation-link {\"taxonomy\":\"" + taxonomy + "\"} /-->"))
                    .as("taxonomy %s", taxonomy)
                    .isEqualTo(EMPTY_NEXT);
        }
    }

    @Test
    void hostileTypeArrowAlign() {
        String nextLink = "<a href=\"" + home + "/?p=" + sametime.id().value() + "\" rel=\"next\">Next</a>";
        // a type other than next or previous writes nothing
        for (String type : List.of("\"up\"", "\"Next\"", "\"next \"", "\"\"")) {
            assertThat(anonymous(main, "<!-- wp:post-navigation-link {\"type\":" + type + "} /-->"))
                    .as("type %s", type)
                    .isEmpty();
        }
        // a type the schema refuses takes the default
        assertThat(anonymous(main, "<!-- wp:post-navigation-link {\"type\":5} /-->"))
                .isEqualTo("<div class=\"post-navigation-link-next wp-block-post-navigation-link\">" + nextLink
                        + "</div>");
        // an arrow not in the map adds none; the legacy alignment is escaped in the class
        assertThat(anonymous(
                        main,
                        "<!-- wp:post-navigation-link {\"arrow\":\"x\\\"y\",\"textAlign\":\"right\"} /-->"
                                + "<!-- wp:post-navigation-link {\"arrow\":\"ARROW\",\"textAlign\":\"r\\\" onclick=\\\"x\"}"
                                + " /-->"))
                .isEqualTo(
                        "<div class=\"post-navigation-link-next has-text-align-right wp-block-post-navigation-link\">"
                                + nextLink + "</div><div class=\"post-navigation-link-next has-text-align-r&quot;"
                                + " onclick=&quot;x wp-block-post-navigation-link\">" + nextLink + "</div>");
    }

    @Test
    void nonSingularRendersNothing() {
        // the home: a list of posts, not singular
        MainQuery list = new MainQuery(
                List.of(main, prev),
                2,
                1,
                0,
                0,
                Set.of("is_home", "is_front_page"),
                Optional.empty(),
                Map.of(),
                Optional.of(main),
                "/",
                Map.of());
        assertThat(render(main, PREVIOUS + NEXT, Optional.of(list), Optional.empty()))
                .isEmpty();
        // no main query at all (a REST render)
        assertThat(render(main, PREVIOUS + NEXT, Optional.empty(), Optional.empty()))
                .isEmpty();
    }

    @Test
    void pagesAmongPages() throws Exception {
        PostSnapshot grand = page("Grand & Co", "2021-01-10T10:00:00Z");
        PostSnapshot parent = page("", "2021-01-11T10:00:00Z");
        PostSnapshot child = page("Child <em>page</em>", "2021-01-12T10:00:00Z");
        MainQuery query = page(parent);
        assertThat(render(parent, PREVIOUS + NEXT, Optional.of(query), Optional.empty()))
                .isEqualTo("<div class=\"post-navigation-link-previous wp-block-post-navigation-link\"><a href=\""
                        + home + "/?page_id=" + grand.id().value() + "\" rel=\"prev\">Previous</a></div>"
                        + "<div class=\"post-navigation-link-next wp-block-post-navigation-link\"><a href=\"" + home
                        + "/?page_id=" + child.id().value() + "\" rel=\"next\">Next</a></div>");
        // pages have no categories, so none is in the same one
        assertThat(render(
                        parent,
                        "<!-- wp:post-navigation-link {\"taxonomy\":\"category\"} /-->",
                        Optional.of(query),
                        Optional.empty()))
                .isEqualTo(EMPTY_NEXT);
    }

    @Test
    void privateAdjacentForItsReader() throws Exception {
        String block = "<!-- wp:post-navigation-link {\"showTitle\":true} /-->";
        String toMine = "<div class=\"post-navigation-link-next wp-block-post-navigation-link\"><a href=\"" + home
                + "/?p=" + mine.id().value() + "\" rel=\"next\">Mine</a></div>";
        String toNext = "<div class=\"post-navigation-link-next wp-block-post-navigation-link\"><a href=\"" + home
                + "/?p=" + next.id().value() + "\" rel=\"next\">Next Post</a></div>";
        UserProfile admin = fixtures.user("Ada Admin", Optional.of("ada@example.test"));
        fixtures.member(PostFixtures.MAIN, admin.id(), "administrator");
        UserProfile eve = fixtures.user("Eve", Optional.of("eve@example.test"));
        fixtures.member(PostFixtures.MAIN, eve.id(), "subscriber");
        UserProfile otto = fixtures.user("Otto", Optional.of("otto@example.test"));
        fixtures.member(PostFixtures.MAIN, otto.id(), "author");
        // an administrator reads every private post, its author reads their own; never a draft, unprefixed
        assertThat(as(locked, block, admin.id())).isEqualTo(toMine);
        assertThat(as(locked, block, bob.id())).isEqualTo(toMine);
        // a subscriber and another author do not, and neither does a visitor
        assertThat(as(locked, block, eve.id())).isEqualTo(toNext);
        assertThat(as(locked, block, otto.id())).isEqualTo(toNext);
        assertThat(anonymous(locked, block)).isEqualTo(toNext);
        // one request's reader is not the next one's
        assertThat(as(locked, block, admin.id())).isEqualTo(toMine);
        assertThat(anonymous(locked, block)).isEqualTo(toNext);
        // from the private post itself, as the administrator: the draft is skipped
        assertThat(as(
                        mine,
                        "<!-- wp:post-navigation-link {\"type\":\"previous\",\"showTitle\":true} /-->" + block,
                        admin.id()))
                .isEqualTo("<div class=\"post-navigation-link-previous wp-block-post-navigation-link\"><a href=\""
                        + home + "/?p=" + locked.id().value() + "\" rel=\"prev\">Locked</a></div>" + toNext);
    }

    @Test
    void otherSitesPostsAreNeverAdjacent() throws Exception {
        SiteId elsewhere = fixtures.site("elsewhere");
        // a post of another site between main and the later post of its date, by date
        fixtures.create(
                elsewhere, PostFixtures.post("Elsewhere", "<p>x</p>").dateGmt(Instant.parse("2021-03-03T00:00:00Z")));
        assertThat(anonymous(main, "<!-- wp:post-navigation-link {\"type\":\"previous\",\"showTitle\":true} /-->"))
                .isEqualTo("<div class=\"post-navigation-link-previous wp-block-post-navigation-link\"><a href=\""
                        + home + "/?p=" + prev.id().value() + "\" rel=\"prev\">Earlier post</a></div>");
    }

    @Test
    void attachmentPreviousIsItsParent() throws Exception {
        MediaSnapshot attached = fixtures.image(PostFixtures.MAIN, "attached.jpg", 120, 80, "", Optional.of(main.id()));
        PostSnapshot attachment = attached.post();
        MainQuery query = attachmentQuery(attachment);
        assertThat(render(attachment, PREVIOUS + NEXT, Optional.of(query), Optional.empty()))
                .isEqualTo("<div class=\"post-navigation-link-previous wp-block-post-navigation-link\"><a href=\""
                        + home + "/?p=" + main.id().value() + "\" rel=\"prev\">Previous</a></div>" + EMPTY_NEXT);
    }

    /**
     * An attachment page whose parent the viewer may not read (a draft, another author's private post): an empty
     * previous link, never the parent's title or link. WordPress names the parent (D37). The main query holds the
     * attachment page; the block reads no context post of its own.
     */
    @Test
    void attachmentWhoseParentTheViewerMayNotReadHasNoPreviousLink() throws Exception {
        UserProfile otto = fixtures.user("Otto", Optional.of("otto@example.test"));
        fixtures.member(PostFixtures.MAIN, otto.id(), "author");
        String block = "<!-- wp:post-navigation-link {\"type\":\"previous\",\"showTitle\":true} /-->" + NEXT;
        for (PostSnapshot parent : List.of(draft, mine)) {
            MediaSnapshot attached =
                    fixtures.image(PostFixtures.MAIN, "hidden-parent.jpg", 120, 80, "", Optional.of(parent.id()));
            PostSnapshot attachment = attached.post();
            MainQuery query = attachmentQuery(attachment);
            for (Optional<UserId> viewer : List.of(Optional.<UserId>empty(), Optional.of(otto.id()))) {
                String html = renderFromTheMainQuery(attachment, block, query, viewer);
                assertThat(html)
                        .as("%s for %s", parent.title(), viewer)
                        .isEqualTo(EMPTY_PREVIOUS + EMPTY_NEXT)
                        .doesNotContain(parent.title())
                        .doesNotContain("p=" + parent.id().value());
            }
            // its author reads it: the link names it
            assertThat(renderFromTheMainQuery(attachment, block, query, Optional.of(bob.id())))
                    .isEqualTo("<div class=\"post-navigation-link-previous wp-block-post-navigation-link\"><a href=\""
                            + home + "/?p=" + parent.id().value() + "\" rel=\"prev\">" + parent.title() + "</a></div>"
                            + EMPTY_NEXT);
        }
    }

    /** A singular main query for the attachment page of {@code attachment}. */
    private static MainQuery attachmentQuery(PostSnapshot attachment) {
        return new MainQuery(
                List.of(attachment),
                1,
                0,
                0,
                0,
                Set.of("is_single", "is_singular", "is_attachment"),
                Optional.of(new Queried.Post(attachment)),
                Map.of(),
                Optional.of(attachment),
                "/",
                Map.of());
    }

    @Test
    void unattachedAttachmentPreviousIsItself() throws Exception {
        MediaSnapshot photo = fixtures.image(PostFixtures.MAIN, "photo.jpg", 120, 80, "");
        PostSnapshot attachment = photo.post();
        MainQuery query = attachmentQuery(attachment);
        assertThat(render(
                        attachment,
                        "<!-- wp:post-navigation-link {\"type\":\"previous\",\"showTitle\":true} /-->" + NEXT,
                        Optional.of(query),
                        Optional.empty()))
                .isEqualTo("<div class=\"post-navigation-link-previous wp-block-post-navigation-link\"><a href=\""
                        + home + "/?attachment_id=" + attachment.id().value() + "\" rel=\"prev\">"
                        + "photo</a></div>" + EMPTY_NEXT);
    }

    @Test
    void labelsGoThroughKsesBesideAndInsideTheLink() {
        String link = "<a href=\"" + home + "/?p=" + sametime.id().value() + "\" rel=\"next\">";
        assertThat(anonymous(
                        main,
                        "<!-- wp:post-navigation-link {\"label\":\"a\\u0000<scr\\u0000ipt>x</script><img src=x"
                                + " onerror=y>\",\"showTitle\":true} /--><!-- wp:post-navigation-link {\"label\":\"<a"
                                + " href=\\\"javascript:z\\\">q</a>\",\"showTitle\":true,\"linkLabel\":true} /-->"
                                + "<!-- wp:post-navigation-link {\"label\":\"a\\u0000<scr\\u0000ipt>x</script><img src=x"
                                + " onerror=y>\",\"showTitle\":true,\"linkLabel\":true} /-->"))
                .isEqualTo("<div class=\"post-navigation-link-next wp-block-post-navigation-link\"><span"
                        + " class=\"post-navigation-link__label\">ax<img src=\"x\"></span> " + link
                        + "Same time</a></div><div class=\"post-navigation-link-next wp-block-post-navigation-link\">"
                        + link + "<span class=\"post-navigation-link__label\"><a href=\"z\">q</a></span> <span"
                        + " class=\"post-navigation-link__title\">Same time</span></a></div><div"
                        + " class=\"post-navigation-link-next wp-block-post-navigation-link\">" + link + "<span"
                        + " class=\"post-navigation-link__label\">ax<img src=\"x\"></span> <span"
                        + " class=\"post-navigation-link__title\">Same time</span></a></div>");
    }

    // ---- rendering

    private String anonymous(PostSnapshot global, String markup) {
        return render(global, markup, Optional.of(TestMainQueries.singular(global)), Optional.empty());
    }

    private String as(PostSnapshot global, String markup, UserId user) {
        return render(global, markup, Optional.of(TestMainQueries.singular(global)), Optional.of(user));
    }

    /** {@code markup} rendered in a request of its own, with {@code global} as the current post. */
    private String render(PostSnapshot global, String markup, Optional<MainQuery> query, Optional<UserId> user) {
        return CoreRenders.inRequest(scope -> {
                    user.ifPresent(id -> Arc.container()
                            .instance(CurrentIdentityAssociation.class)
                            .get()
                            .setIdentity(identity(id)));
                    query.ifPresent(queries::set);
                    return renderHere(scope, global, markup);
                })
                .html();
    }

    /** {@code markup} with {@code global} as the current post and the main query's, and no context post id. */
    private String renderFromTheMainQuery(PostSnapshot global, String markup, MainQuery query, Optional<UserId> user) {
        return CoreRenders.inRequest(scope -> {
                    user.ifPresent(id -> Arc.container()
                            .instance(CurrentIdentityAssociation.class)
                            .get()
                            .setIdentity(identity(id)));
                    queries.set(query);
                    return scope.withPost(Optional.of(global.renderPost()), () -> {
                        StringBuilder out = new StringBuilder();
                        for (Block block : WpBlocks.parse(markup)) {
                            out.append(rendering.render(block, OptionalLong.empty()));
                        }
                        return out.toString();
                    });
                })
                .html();
    }

    private String renderHere(RenderScope scope, PostSnapshot global, String markup) {
        return scope.withPost(Optional.of(global.renderPost()), () -> {
            StringBuilder out = new StringBuilder();
            for (Block block : WpBlocks.parse(markup)) {
                out.append(rendering.render(block, OptionalLong.of(global.id().value())));
            }
            return out.toString();
        });
    }

    private PostSnapshot page(String title, String date) throws Exception {
        return fixtures.create(
                PostFixtures.page(title, "<p>Page.</p>").author(bob.id()).dateGmt(Instant.parse(date)));
    }

    /** A singular main query for the page {@code page}. */
    private static MainQuery page(PostSnapshot page) {
        return new MainQuery(
                List.of(page),
                1,
                0,
                0,
                0,
                Set.of("is_page", "is_singular"),
                Optional.of(new Queried.Post(page)),
                Map.of(),
                Optional.of(page),
                "/",
                Map.of());
    }

    /** The identity a logged-in user's request has. */
    private static QuarkusSecurityIdentity identity(UserId user) {
        String subject = "user-" + user.value();
        return QuarkusSecurityIdentity.builder()
                .setPrincipal(new QuarkusPrincipal(subject))
                .addAttribute(QuarkWordPrincipal.ATTRIBUTE, new QuarkWordPrincipal(user, subject))
                .build();
    }
}
