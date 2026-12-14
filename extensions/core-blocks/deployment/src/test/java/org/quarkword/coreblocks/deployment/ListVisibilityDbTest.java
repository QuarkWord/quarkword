package org.quarkword.coreblocks.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import io.quarkus.arc.Arc;
import io.quarkus.security.identity.CurrentIdentityAssociation;
import io.quarkus.security.runtime.QuarkusPrincipal;
import io.quarkus.security.runtime.QuarkusSecurityIdentity;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.blocksrender.MainQuery;
import org.quarkword.blocksrender.runtime.Pipeline;
import org.quarkword.core.PostId;
import org.quarkword.core.RenderContext;
import org.quarkword.core.RenderPost;
import org.quarkword.core.SiteId;
import org.quarkword.core.UserId;
import org.quarkword.media.MediaSnapshot;
import org.quarkword.posts.PostSnapshot;
import org.quarkword.security.QuarkWordPrincipal;

/**
 * What the list blocks show to a visitor, an author, an editor and an administrator on one page of the list blocks'
 * site, on both databases, as WordPress 7.1.3 shows it (its php runs): only the posts each may read, never a draft, a
 * scheduled post or another site's post, and a protected post's title, classes and excerpt as its password decides.
 */
class ListVisibilityDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = CoreBlocksApp.with(
            ListVisibilityDbTest.class,
            LatestPostsLists.class,
            LoopPrimingDbTest.Types.class,
            LoopPrimingDbTest.EachRenderer.class,
            CoreRenders.class,
            TestMainQueries.class,
            PostFixtures.class,
            PostFixtures.Provisioner.class,
            Jdbc.class);

    /** Every post of the site, twenty a page, without the sticky rule; each item's title and excerpt. */
    private static final String LIST = "<!-- wp:query {\"queryId\":1,\"query\":{\"perPage\":20,\"pages\":0,"
            + "\"offset\":0,\"postType\":\"post\",\"order\":\"desc\",\"orderBy\":\"date\",\"author\":\"\","
            + "\"search\":\"\",\"exclude\":[],\"sticky\":\"ignore\",\"inherit\":false}} -->"
            + "<div class=\"wp-block-query\">"
            + "<!-- wp:post-template --><!-- wp:post-title /--><!-- wp:post-excerpt /--><!-- /wp:post-template -->"
            + "</div><!-- /wp:query -->";

    private static final String PUBLIC_TITLES =
            "Kilo|Classic|Mike||India|Hotel|Protected: Echo|Delta|Charlie|Bravo|Alpha";

    private static final String READER_TITLES =
            "Kilo|Classic|Mike||India|Hotel|Private: Foxtrot|Protected: Echo|Delta|Charlie|Bravo|Alpha";

    @Inject
    PostFixtures fixtures;

    @Inject
    TestMainQueries queries;

    @Inject
    Pipeline pipeline;

    PostFixtures.ListSite site;

    @BeforeEach
    void site() throws Exception {
        site = fixtures.listSite();
    }

    @AfterEach
    void cleanUp() throws Exception {
        fixtures.cleanUp();
    }

    @Test
    void listsShowWhatTheViewerMayRead() throws Exception {
        SiteId other = fixtures.site("Other site");
        fixtures.create(other, PostFixtures.post("Elsewhere", "<p>Content of Elsewhere.</p>"));
        String locked =
                "<li class=\"wp-block-post post-" + site.post("echo").id().value() + " post type-post"
                        + " status-publish format-standard post-password-required hentry category-uncategorized\">"
                        + "<h2 class=\"wp-block-post-title\">Protected: Echo</h2><div class=\"wp-block-post-excerpt\">"
                        + "<p class=\"wp-block-post-excerpt__excerpt\">"
                        + "There is no excerpt because this is a protected post. "
                        + "</p></div></li>";
        String privatePost =
                "<li class=\"wp-block-post post-" + site.post("foxtrot").id().value() + " post"
                        + " type-post status-private format-standard hentry category-uncategorized\">"
                        + "<h2 class=\"wp-block-post-title\">Private: Foxtrot</h2><div class=\"wp-block-post-excerpt\">"
                        + "<p class=\"wp-block-post-excerpt__excerpt\">Content of Foxtrot. </p></div></li>";

        // a visitor and an author (who may not read another author's private post)
        for (Optional<UserId> viewer :
                List.of(Optional.<UserId>empty(), Optional.of(site.carol().id()))) {
            String html = render(viewer, 0);
            assertThat(titles(html)).as("%s", viewer).isEqualTo(PUBLIC_TITLES);
            assertThat(html).as("%s", viewer).contains(locked).doesNotContain("Foxtrot", "Golf", "Lima", "Elsewhere");
        }
        // an editor and an administrator also read the private post
        for (UserId reader : List.of(site.bob().id(), site.alice().id())) {
            String html = render(Optional.of(reader), 0);
            assertThat(titles(html)).isEqualTo(READER_TITLES);
            assertThat(html).contains(locked, privatePost).doesNotContain("Golf", "Lima", "Elsewhere");
        }
        // with its password the protected post shows its excerpt and its protected class
        String unlocked = render(Optional.empty(), site.post("echo").id().value());
        assertThat(titles(unlocked)).isEqualTo(PUBLIC_TITLES);
        assertThat(unlocked)
                .contains("<li class=\"wp-block-post post-"
                        + site.post("echo").id().value() + " post type-post"
                        + " status-publish format-standard post-password-protected hentry category-uncategorized\">"
                        + "<h2 class=\"wp-block-post-title\">Protected: Echo</h2><div class=\"wp-block-post-excerpt\">"
                        + "<p class=\"wp-block-post-excerpt__excerpt\">Content of Echo. </p></div></li>");
    }

    @Test
    void latestPostsListPublishedPostsOnly() throws Exception {
        SiteId other = fixtures.site("Other site");
        fixtures.create(other, PostFixtures.post("Elsewhere", "<p>Content of Elsewhere.</p>"));
        // php: the published posts only, whoever views: no private post even for an administrator, no draft, no
        // scheduled post, nothing of another site; the protected post with its prefix and its fixed sentence
        List<String> html = renderInOneRequest(
                "<!-- wp:latest-posts {\"postsToShow\":20,\"displayPostContent\":true} /-->"
                        + "<!-- wp:latest-posts {\"postsToShow\":20,\"displayPostContent\":true,"
                        + "\"displayPostContentRadio\":\"full_post\"} /-->",
                List.of(
                        Optional.empty(),
                        Optional.of(site.carol().id()),
                        Optional.of(site.bob().id()),
                        Optional.of(site.alice().id())));
        for (String page : html) {
            String list = page.substring(0, page.indexOf("</ul>") + 5);
            assertThat(LatestPostsLists.titles(page.substring(list.length()))).isEqualTo(LatestPostsLists.titles(list));
            // the full content of the protected post is not shown either
            assertThat(page)
                    .contains("Protected: Echo</a><div class=\"wp-block-latest-posts__post-full-content\">This content"
                            + " is password protected.</div>");
            assertThat(LatestPostsLists.titles(list))
                    .containsExactly(
                            "Kilo",
                            "Classic",
                            "Mike",
                            "(no title)",
                            "India",
                            "Hotel",
                            "Protected: Echo",
                            "Delta",
                            "Charlie",
                            "Bravo",
                            "Alpha");
            assertThat(list)
                    .contains("Protected: Echo</a><div class=\"wp-block-latest-posts__post-excerpt\">This content is"
                            + " password protected.</div>");
            assertThat(page).doesNotContain("Foxtrot", "Golf", "Lima", "Elsewhere");
        }
    }

    @Test
    void archivesCountPublishedPostsOnly() throws Exception {
        SiteId other = fixtures.site("Other site");
        fixtures.create(other, PostFixtures.post("Elsewhere", "<p>Content of Elsewhere.</p>"));
        // php: the same months, counts and posts whoever views: no private post even for an administrator, no draft,
        // no scheduled post, nothing of another site; the protected post counted and listed without its prefix
        String types = "";
        for (String type : new String[] {"monthly", "yearly", "daily", "weekly", "postbypost", "alpha"}) {
            types += "<!-- wp:archives {\"type\":\"" + type + "\",\"showPostCounts\":true} /-->";
        }
        List<String> html = renderInOneRequest(
                types,
                List.of(
                        Optional.empty(),
                        Optional.of(site.carol().id()),
                        Optional.of(site.bob().id()),
                        Optional.of(site.alice().id())));
        for (String page : html) {
            assertThat(page).isEqualTo(html.get(0));
            assertThat(page)
                    .contains(">May 2025</a>&nbsp;(2)</li>")
                    .contains(">2025</a>&nbsp;(10)</li>", ">2026</a>&nbsp;(1)</li>")
                    .contains(">Echo</a></li>")
                    .doesNotContain("April 2025", "January 2027", "Foxtrot", "Golf", "Lima", "Elsewhere", "Protected");
        }
    }

    @Test
    void categoriesCountPublishedPostsOnly() throws Exception {
        SiteId other = fixtures.site("Other site");
        PostSnapshot elsewhere = fixtures.create(other, PostFixtures.post("Elsewhere", "<p>Content of Elsewhere.</p>"));
        // a private post, a draft and a scheduled post in Europe, Zeta and Empty Cat; Foxtrot, Golf and Lima are
        // uncategorized: php gives the same lists and counts whoever views, published posts only, protected Echo
        // counted, padded counts too
        fixtures.terms(
                site.post("foxtrot"), "category", site.terms().get("europe").id());
        fixtures.terms(site.post("golf"), "category", site.terms().get("zeta").id());
        fixtures.terms(site.post("lima"), "category", site.terms().get("empty").id());
        String markup = "<!-- wp:categories {\"showPostCounts\":true} /-->"
                + "<!-- wp:categories {\"showPostCounts\":true,\"showHierarchy\":true} /-->"
                + "<!-- wp:categories {\"showPostCounts\":true,\"displayAsDropdown\":true,\"showHierarchy\":true} /-->";
        List<String> html = renderInOneRequest(
                markup,
                List.of(
                        Optional.empty(),
                        Optional.of(site.carol().id()),
                        Optional.of(site.bob().id()),
                        Optional.of(site.alice().id())));
        for (int i = 0; i < html.size(); i++) {
            // each request numbers its own dropdown
            String page = html.get(i).replace("wp-block-categories-" + (3 * i + 3), "wp-block-categories-3");
            assertThat(page).isEqualTo(html.get(0));
            assertThat(page)
                    .contains(">Europe</a> (1)\n", ">News</a> (1)\n", ">News</a> (2)\n", ">Zeta</a> (1)\n")
                    .contains(">Uncategorized</a> (8)\n", ">Uncategorized&nbsp;&nbsp;(8)</option>")
                    .contains(">News&nbsp;&nbsp;(2)</option>", ">&nbsp;&nbsp;&nbsp;Europe&nbsp;&nbsp;(1)</option>")
                    .doesNotContain("Empty Cat", "Elsewhere");
        }
        assertThat(elsewhere.id()).isNotNull();
    }

    @Test
    void calendarMarksPublishedPostsOnly() throws Exception {
        SiteId other = fixtures.site("Other site");
        fixtures.create(
                other,
                PostFixtures.post("Elsewhere", "<p>Content of Elsewhere.</p>")
                        .dateGmt(Instant.parse("2025-04-15T10:00:00Z")));
        // php: April 2025 holds only the private Foxtrot and the draft Golf: no day is linked, for a visitor as for
        // an administrator; the neighbours are March and May; on the home page the scheduled Lima links no later month
        String april = "<!-- wp:calendar /-->";
        MainQuery month = new MainQuery(
                List.of(),
                0,
                0,
                0,
                0,
                Set.of("is_archive", "is_date", "is_month"),
                Optional.empty(),
                Map.of("m", "202504"),
                Optional.empty(),
                "/?m=202504",
                Map.of("m", "202504"));
        List<String> pages = new ArrayList<>();
        for (Optional<UserId> viewer : List.of(
                Optional.<UserId>empty(),
                Optional.of(site.carol().id()),
                Optional.of(site.bob().id()),
                Optional.of(site.alice().id()))) {
            pages.add(CoreRenders.inRequest(scope -> {
                        viewer.ifPresent(user -> Arc.container()
                                .instance(CurrentIdentityAssociation.class)
                                .get()
                                .setIdentity(identity(user)));
                        queries.set(month);
                        return pipeline.doBlocks(april, context(0));
                    })
                    .html());
        }
        for (String page : pages) {
            assertThat(page).isEqualTo(pages.get(0));
        }
        assertThat(pages.get(0))
                .contains("<caption>April 2025</caption>")
                .contains("<span class=\"wp-calendar-nav-prev\"><a href=\"")
                .contains("/?m=202503\">&laquo; Mar</a></span>", "/?m=202505\">May &raquo;</a></span>")
                .doesNotContain("aria-label=\"Posts published on");
        String home = renderInOneRequest(april, List.of(Optional.of(site.alice().id())))
                .get(0);
        assertThat(home).contains("<span class=\"wp-calendar-nav-next\">&nbsp;</span>");
    }

    @Test
    void whatALoopPrimesForOneViewerServesNoOther() throws Exception {
        // featured images, authors and terms of a private post and a public one, read in one request by an
        // administrator first, then by a visitor: the visitor's list shows nothing of the private post
        MediaSnapshot hidden = fixtures.image(PostFixtures.MAIN, "foxtrot-pic.jpg", 4, 3, "Foxtrot pic");
        MediaSnapshot shown = fixtures.image(PostFixtures.MAIN, "hotel-pic.jpg", 4, 3, "Hotel pic");
        fixtures.thumbnail(site.post("foxtrot"), hidden.post().id().value());
        fixtures.thumbnail(site.post("hotel"), shown.post().id().value());
        fixtures.terms(
                site.post("foxtrot"), "post_tag", site.terms().get("food").id());
        String blocks = "<!-- wp:post-author-name /--><!-- wp:post-terms {\"term\":\"post_tag\"} /-->"
                + "<!-- wp:post-featured-image /-->";
        // the list, then the private post's blocks by its id, outside the list
        String loop = LIST.replace("<!-- wp:post-excerpt /-->", blocks)
                + "<!-- wp:qw-test/each {\"ids\":[" + site.post("foxtrot").id().value() + "]} -->" + blocks
                + "<!-- /wp:qw-test/each -->";
        List<String> seen =
                renderInOneRequest(loop, List.of(Optional.of(site.alice().id()), Optional.empty()));
        assertThat(titles(seen.get(0))).isEqualTo(READER_TITLES);
        assertThat(seen.get(0)).contains("foxtrot-pic.jpg", "hotel-pic.jpg").doesNotContain("<li></li>");
        assertThat(titles(seen.get(1))).isEqualTo(PUBLIC_TITLES);
        assertThat(seen.get(1))
                .contains("hotel-pic.jpg", ">Food</a>")
                .endsWith("</ul></div><li></li>")
                .doesNotContain(
                        "Foxtrot",
                        "foxtrot-pic.jpg",
                        "post-" + site.post("foxtrot").id().value() + " ");
        // Food is Alpha's tag too: the visitor sees it once, on Alpha
        assertThat(seen.get(1).indexOf(">Food</a>")).isEqualTo(seen.get(1).lastIndexOf(">Food</a>"));
    }

    /** The identity a logged-in user's request has. */
    private static QuarkusSecurityIdentity identity(UserId user) {
        String subject = "user-" + user.value();
        return QuarkusSecurityIdentity.builder()
                .setPrincipal(new QuarkusPrincipal(subject))
                .addAttribute(QuarkWordPrincipal.ATTRIBUTE, new QuarkWordPrincipal(user, subject))
                .build();
    }

    /** The item titles in order, joined by {@code |} (an untitled item gives an empty title). */
    private static String titles(String html) {
        List<String> found = new ArrayList<>();
        for (String item : html.split("<li ")) {
            if (!item.startsWith("class=\"wp-block-post ")) {
                continue;
            }
            String open = "<h2 class=\"wp-block-post-title\">";
            int at = item.indexOf(open);
            found.add(at < 0 ? "" : item.substring(at + open.length(), item.indexOf("</h2>", at)));
        }
        return String.join("|", found);
    }

    /** {@code markup} on the home page, rendered once for each of {@code viewers} in turn, all in one request. */
    private List<String> renderInOneRequest(String markup, List<Optional<UserId>> viewers) {
        List<String> out = new ArrayList<>();
        CoreRenders.inRequest(scope -> {
            queries.set(homeMain());
            CurrentIdentityAssociation identities =
                    Arc.container().instance(CurrentIdentityAssociation.class).get();
            for (Optional<UserId> viewer : viewers) {
                identities.setIdentity(viewer.map(ListVisibilityDbTest::identity)
                        .orElseGet(() -> QuarkusSecurityIdentity.builder()
                                .setAnonymous(true)
                                .build()));
                out.add(pipeline.doBlocks(markup, context(0)));
            }
            return "";
        });
        return out;
    }

    /** The home page's main query. */
    private MainQuery homeMain() {
        List<PostSnapshot> home = List.of(site.post("charlie"), site.post("kilo"));
        return new MainQuery(
                home,
                11,
                2,
                0,
                0,
                Set.of("is_home", "is_front_page"),
                Optional.empty(),
                Map.of(),
                Optional.of(home.get(0)),
                "/",
                Map.of());
    }

    /** The home page's render context, whose cookie gives the password of {@code given}. */
    private RenderContext context(long given) {
        Optional<RenderPost> global = Optional.of(site.post("charlie").renderPost());
        return new RenderContext() {
            @Override
            public SiteId site() {
                return PostFixtures.MAIN;
            }

            @Override
            public Optional<RenderPost> post() {
                return global;
            }

            @Override
            public boolean passwordGiven(PostId post) {
                return post.value() == given;
            }
        };
    }

    /** {@link #LIST} on the home page for {@code viewer}, whose cookie gives the password of {@code given}. */
    private String render(Optional<UserId> viewer, long given) {
        List<PostSnapshot> home = List.of(site.post("charlie"), site.post("kilo"));
        MainQuery main = new MainQuery(
                home,
                11,
                2,
                0,
                0,
                Set.of("is_home", "is_front_page"),
                Optional.empty(),
                Map.of(),
                Optional.of(home.get(0)),
                "/",
                Map.of());
        return CoreRenders.inRequest(scope -> {
                    viewer.ifPresent(user -> Arc.container()
                            .instance(CurrentIdentityAssociation.class)
                            .get()
                            .setIdentity(identity(user)));
                    queries.set(main);
                    Optional<RenderPost> global = Optional.of(home.get(0).renderPost());
                    return pipeline.doBlocks(LIST, new RenderContext() {
                        @Override
                        public SiteId site() {
                            return PostFixtures.MAIN;
                        }

                        @Override
                        public Optional<RenderPost> post() {
                            return global;
                        }

                        @Override
                        public boolean passwordGiven(PostId post) {
                            return post.value() == given;
                        }
                    });
                })
                .html();
    }
}
