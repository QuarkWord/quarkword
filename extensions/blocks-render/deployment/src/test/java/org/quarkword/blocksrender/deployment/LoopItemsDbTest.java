package org.quarkword.blocksrender.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import io.quarkus.arc.Arc;
import io.quarkus.arc.ManagedContext;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.annotation.Priority;
import jakarta.enterprise.context.RequestScoped;
import jakarta.enterprise.inject.Alternative;
import jakarta.inject.Inject;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.blocksrender.BlockRenders;
import org.quarkword.blocksrender.LoopItem;
import org.quarkword.blocksrender.MainQuery;
import org.quarkword.blocksrender.MainQueryView;
import org.quarkword.blocksrender.Queried;
import org.quarkword.blocksrender.RenderChains;
import org.quarkword.blocksrender.RenderChains.ContentState;
import org.quarkword.blocksrender.RenderScope;
import org.quarkword.core.PostId;
import org.quarkword.posts.LinkBuilder;
import org.quarkword.posts.PostChanges;
import org.quarkword.posts.PostSnapshot;
import org.quarkword.posts.Posts;
import org.quarkword.security.SystemIdentity;

/**
 * Loop items as WordPress sets them up, on both databases: {@code in_the_loop()}, the global post, and the post data
 * {@code get_the_content()} and {@code wp_link_pages()} read without a post, through the main query's loop, an inherit
 * loop's clone, secondary block queries, {@code wp_reset_postdata()} and latest-posts' {@code setup_postdata()}. Each
 * test drives the loops in the order WordPress's post-template and latest-posts run them, and every expected value is
 * the output of a php run of WordPress 7.1.3 on the same shapes, with this application's ids and addresses put in.
 */
class LoopItemsDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = BlocksRenderApp.with(LoopItemsDbTest.class, Queries.class);

    /** One teaser, a more tag and a second page, classic markup. */
    static final String ZULU = "one <!--more--> rest<!--nextpage-->two";

    /** The same shape in block markup, with a {@code core/nextpage} block. */
    static final String ZULU_BLOCKS = "<!-- wp:paragraph -->\n<p>one</p>\n<!-- /wp:paragraph -->\n\n<!-- wp:more -->\n"
            + "<!--more-->\n<!-- /wp:more -->\n\n<!-- wp:paragraph -->\n<p>rest</p>\n<!-- /wp:paragraph -->\n\n"
            + "<!-- wp:nextpage -->\n<!--nextpage-->\n<!-- /wp:nextpage -->\n\n<!-- wp:paragraph -->\n<p>two</p>\n"
            + "<!-- /wp:paragraph -->";

    /** Three pages in block markup. */
    static final String YOLO =
            "<!-- wp:paragraph -->\n<p>Yolo one</p>\n<!-- /wp:paragraph -->\n\n<!-- wp:nextpage -->\n"
                    + "<!--nextpage-->\n<!-- /wp:nextpage -->\n\n<!-- wp:paragraph -->\n<p>Yolo two</p>\n<!-- /wp:paragraph -->\n\n"
                    + "<!-- wp:nextpage -->\n<!--nextpage-->\n<!-- /wp:nextpage -->\n\n<!-- wp:paragraph -->\n<p>Yolo three</p>\n"
                    + "<!-- /wp:paragraph -->";

    @Inject
    BlockRenders renders;

    @Inject
    RenderChains chains;

    @Inject
    RenderScope scope;

    @Inject
    Posts posts;

    @Inject
    SystemIdentity system;

    @Inject
    LinkBuilder links;

    @Inject
    Queries queries;

    /** The request's main query, as a test sets it for each request; none until set. */
    @Alternative
    @Priority(1)
    @RequestScoped
    public static class Queries implements MainQueryView {

        @Inject
        LinkBuilder links;

        private Optional<MainQuery> query = Optional.empty();

        /** Sets the main query of the current request. */
        public void set(MainQuery value) {
            query = Optional.of(value);
        }

        @Override
        public Optional<MainQuery> mainQuery() {
            return query;
        }

        @Override
        public String pagenumLink(long page) {
            return links.home() + "/?paged=" + page;
        }

        @Override
        public String loginUrl() {
            return links.siteUrl() + "/wp-login.php";
        }

        @Override
        public String logoutUrl(String redirect) {
            return loginUrl() + "?action=logout";
        }

        @Override
        public boolean passwordFormInvalid(PostId post) {
            return false;
        }
    }

    /**
     * A secondary query's item takes page 1 and is not shown in full, even for the main query's own multipage post on
     * its second page; the same post as a main-query item, or as an inherit loop's item, takes page 2 in full.
     */
    @Test
    void secondaryItemsHavePageOneAndNoMore() throws Exception {
        PostSnapshot zulu = create("Zulu", ZULU);
        long id = zulu.id().value();
        String teaser = "one  <a href=\"" + permalink(zulu) + "#more-" + id + "\" class=\"more-link\"><span"
                + " aria-label=\"Continue reading Zulu\">(more&hellip;)</span></a>";
        List<Object> out = inRequest(() -> {
            queries.set(single(zulu, 2));
            List<Object> seen = new ArrayList<>();
            // a custom post-template outside the main loop
            renders.withLoopPost(zulu.renderPost(), LoopItem.secondary(scope.inTheLoop()), () -> {
                seen.add(chains.contentState().orElseThrow());
                seen.add(chains.getTheContent());
                seen.add(scope.inTheLoop());
                return null;
            });
            renders.resetPostData();
            seen.add(chains.contentState().orElseThrow());
            // inside the main loop: the main item, then a custom item, then an inherit item
            renders.withLoopPost(zulu.renderPost(), LoopItem.mainLoop(), () -> {
                seen.add(chains.contentState().orElseThrow());
                renders.withLoopPost(zulu.renderPost(), LoopItem.secondary(scope.inTheLoop()), () -> {
                    seen.add(chains.contentState().orElseThrow());
                    seen.add(chains.getTheContent());
                    seen.add(scope.inTheLoop());
                    return null;
                });
                renders.resetPostData();
                seen.add(chains.contentState().orElseThrow());
                renders.withLoopPost(zulu.renderPost(), LoopItem.mainLoop(), () -> {
                    seen.add(chains.contentState().orElseThrow());
                    seen.add(chains.getTheContent());
                    return null;
                });
                return null;
            });
            return seen;
        });
        assertThat(out)
                .containsExactly(
                        new ContentState(1, 2, false, true),
                        teaser,
                        false,
                        new ContentState(2, 2, true, true),
                        new ContentState(2, 2, true, true),
                        new ContentState(1, 2, false, true),
                        teaser,
                        true,
                        new ContentState(2, 2, true, true),
                        new ContentState(2, 2, true, true),
                        "two");
    }

    /**
     * {@code in_the_loop()} answers for the main query: true in its items and in an inherit loop's items (whose clone is
     * the global query while it loops), and in a secondary item only when the main loop is running around it.
     */
    @Test
    void inTheLoopFollowsTheQuery() throws Exception {
        PostSnapshot kilo = create("Kilo", "Content of Kilo.");
        PostSnapshot mike = create("Mike", "Content of Mike.");
        List<Boolean> out = inRequest(() -> {
            queries.set(home(kilo, List.of(kilo, mike)));
            List<Boolean> seen = new ArrayList<>();
            // a custom post-template, then latest-posts, outside the main loop
            seen.add(renders.withLoopPost(
                    kilo.renderPost(), LoopItem.secondary(scope.inTheLoop()), () -> scope.inTheLoop()));
            seen.add(scope.inTheLoop());
            // an inherit post-template outside the main loop
            seen.add(renders.withLoopPost(kilo.renderPost(), LoopItem.mainLoop(), () -> scope.inTheLoop()));
            seen.add(scope.inTheLoop());
            renders.withLoopPost(mike.renderPost(), LoopItem.mainLoop(), () -> {
                // a custom post-template (or latest-posts) inside the main loop
                seen.add(renders.withLoopPost(
                        kilo.renderPost(), LoopItem.secondary(scope.inTheLoop()), () -> scope.inTheLoop()));
                // an inherit post-template inside the main loop, over its clone of the main query
                seen.add(renders.withLoopPost(kilo.renderPost(), LoopItem.mainQueryClone(), () -> scope.inTheLoop()));
                seen.add(scope.inTheLoop());
                return null;
            });
            seen.add(scope.loopItem().isPresent());
            return seen;
        });
        assertThat(out).containsExactly(false, false, true, false, true, true, true, false);
    }

    /**
     * After a loop nested in an outer custom item, {@code wp_reset_postdata()} gives the post data to the main query's
     * current post with its flags, while the global post stays the outer item's: the outer item's post-content shows the
     * main query's post. That post is the main loop's current one inside the main loop, the inherit item's own one
     * inside an inherit loop, and the main query's first post otherwise.
     */
    @Test
    void resetPostDataRestoresTheMainQueryPost() throws Exception {
        PostSnapshot charlie = create("Charlie", "Content of Charlie.");
        PostSnapshot kilo = create("Kilo", "Content of Kilo.");
        PostSnapshot classic = create("Classic", "Content of Classic.");
        PostSnapshot india = create("India", "Content of India.");
        PostSnapshot mike = create("Mike", "Content of Mike.");
        long kiloId = kilo.id().value();
        List<Object> home = inRequest(() -> {
            queries.set(home(charlie, List.of(charlie, kilo, classic)));
            List<Object> seen = new ArrayList<>();
            // an outer custom item over Kilo, with a custom loop over India inside it
            renders.withLoopPost(kilo.renderPost(), LoopItem.secondary(scope.inTheLoop()), () -> {
                seen.add(chains.getTheContent());
                renders.withLoopPost(india.renderPost(), LoopItem.secondary(scope.inTheLoop()), () -> null);
                renders.resetPostData();
                seen.add(currentId());
                seen.add(chains.getTheContent());
                seen.add(chains.contentState().orElseThrow());
                return null;
            });
            renders.resetPostData();
            seen.add(currentId());
            // inside the main loop's item Kilo: an outer custom item over Classic, with an inner loop
            renders.withLoopPost(kilo.renderPost(), LoopItem.mainLoop(), () -> {
                renders.withLoopPost(classic.renderPost(), LoopItem.secondary(scope.inTheLoop()), () -> {
                    renders.withLoopPost(india.renderPost(), LoopItem.secondary(scope.inTheLoop()), () -> null);
                    renders.resetPostData();
                    seen.add(currentId());
                    seen.add(chains.getTheContent());
                    return null;
                });
                return null;
            });
            // an inherit item over Kilo, with a custom loop inside it
            renders.withLoopPost(kilo.renderPost(), LoopItem.mainLoop(), () -> {
                renders.withLoopPost(india.renderPost(), LoopItem.secondary(scope.inTheLoop()), () -> null);
                renders.resetPostData();
                seen.add(chains.getTheContent());
                seen.add(scope.inTheLoop());
                return null;
            });
            return seen;
        });
        assertThat(home)
                .containsExactly(
                        "Content of Kilo.",
                        kiloId,
                        "Content of Charlie.",
                        new ContentState(1, 1, false, false),
                        charlie.id().value(),
                        classic.id().value(),
                        "Content of Kilo.",
                        "Content of Kilo.",
                        true);

        // on a single post's page, the queried post comes back shown in full; also after an inner inherit loop
        List<Object> single = inRequest(() -> {
            queries.set(single(mike, 0));
            List<Object> seen = new ArrayList<>();
            renders.withLoopPost(kilo.renderPost(), LoopItem.secondary(scope.inTheLoop()), () -> {
                renders.withLoopPost(india.renderPost(), LoopItem.secondary(scope.inTheLoop()), () -> null);
                renders.resetPostData();
                seen.add(chains.getTheContent());
                seen.add(chains.contentState().orElseThrow());
                return null;
            });
            renders.withLoopPost(kilo.renderPost(), LoopItem.secondary(scope.inTheLoop()), () -> {
                renders.withLoopPost(mike.renderPost(), LoopItem.mainLoop(), () -> null);
                renders.resetPostData();
                seen.add(currentId());
                seen.add(chains.getTheContent());
                seen.add(chains.contentState().orElseThrow());
                seen.add(scope.inTheLoop());
                return null;
            });
            return seen;
        });
        assertThat(single)
                .containsExactly(
                        "Content of Mike.",
                        new ContentState(1, 1, true, false),
                        kiloId,
                        "Content of Mike.",
                        new ContentState(1, 1, true, false),
                        false);
    }

    /**
     * An inherit post-template inside the main loop loops over a clone of the main query, which never moves the main
     * query's current post: a reset inside one of its items comes back to the main loop's post, so every item's
     * post-content shows that post, while outside the main loop an inherit item comes back to itself.
     */
    @Test
    void resetInsideAnInheritLoopInTheMainLoopComesBackToTheMainLoopPost() throws Exception {
        PostSnapshot charlie = create("Charlie", "Content of Charlie.");
        PostSnapshot kilo = create("Kilo", "Content of Kilo.");
        PostSnapshot classic = create("Classic", "Content of Classic.");
        PostSnapshot india = create("India", "Content of India.");
        List<Object> out = inRequest(() -> {
            queries.set(home(charlie, List.of(charlie, kilo, classic)));
            List<Object> seen = new ArrayList<>();
            // the main loop's second post, Kilo, holds an inherit post-template whose items hold a custom loop
            renders.withLoopPost(kilo.renderPost(), LoopItem.mainLoop(), () -> {
                for (PostSnapshot item : List.of(charlie, kilo, classic)) {
                    renders.withLoopPost(item.renderPost(), LoopItem.mainQueryClone(), () -> {
                        renders.withLoopPost(india.renderPost(), LoopItem.secondary(scope.inTheLoop()), () -> null);
                        renders.resetPostData();
                        seen.add(currentId());
                        seen.add(chains.getTheContent());
                        seen.add(scope.inTheLoop());
                        return null;
                    });
                }
                renders.resetPostData();
                seen.add(chains.getTheContent());
                return null;
            });
            return seen;
        });
        assertThat(out)
                .containsExactly(
                        charlie.id().value(),
                        "Content of Kilo.",
                        true,
                        kilo.id().value(),
                        "Content of Kilo.",
                        true,
                        classic.id().value(),
                        "Content of Kilo.",
                        true,
                        "Content of Kilo.");
    }

    /**
     * A protected main post the visitor has not unlocked never shows its content through another post's blocks after
     * a nested loop: its own password form, as on its own page (WordPress shows the protected content there).
     */
    @Test
    void aProtectedPostDataPostShowsItsPasswordForm() throws Exception {
        PostSnapshot mike = system.call(() -> posts.create(PostChanges.builder()
                .type("post")
                .status("publish")
                .title("Mike")
                .content("Content of Mike.")
                .password("pw")
                .build()));
        PostSnapshot kilo = create("Kilo", "Content of Kilo.");
        PostSnapshot india = create("India", "Content of India.");
        long mikeId = mike.id().value();
        List<Object> out = inRequest(() -> {
            queries.set(single(mike, 0));
            List<Object> seen = new ArrayList<>();
            renders.withLoopPost(kilo.renderPost(), LoopItem.secondary(scope.inTheLoop()), () -> {
                renders.withLoopPost(india.renderPost(), LoopItem.secondary(scope.inTheLoop()), () -> null);
                renders.resetPostData();
                seen.add(currentId());
                seen.add(chains.getTheContent());
                return null;
            });
            return seen;
        });
        assertThat(out.get(0)).isEqualTo(kilo.id().value());
        assertThat((String) out.get(1))
                .startsWith("<form action=\"")
                .contains("class=\"post-password-form\"")
                .contains("<label for=\"pwbox-" + mikeId + "\">")
                .doesNotContain("Content of Mike.");
    }

    /**
     * On the second page of a multipage post, an outer custom item shows its own content until an inner loop ends,
     * then the queried post's second page; the queried post as the outer item shows its teaser, then its second page.
     */
    @Test
    void resetPostDataOnAMultipagePostsSecondPage() throws Exception {
        PostSnapshot zulu = create("Zulu", ZULU);
        PostSnapshot kilo = create("Kilo", "Content of Kilo.");
        PostSnapshot mike = create("Mike", "Content of Mike.");
        long id = zulu.id().value();
        String teaser = "one  <a href=\"" + permalink(zulu) + "#more-" + id + "\" class=\"more-link\"><span"
                + " aria-label=\"Continue reading Zulu\">(more&hellip;)</span></a>";
        List<Object> out = inRequest(() -> {
            queries.set(single(zulu, 2));
            List<Object> seen = new ArrayList<>();
            for (PostSnapshot outer : List.of(kilo, zulu)) {
                renders.withLoopPost(outer.renderPost(), LoopItem.secondary(scope.inTheLoop()), () -> {
                    seen.add(chains.getTheContent());
                    renders.withLoopPost(mike.renderPost(), LoopItem.secondary(scope.inTheLoop()), () -> null);
                    renders.resetPostData();
                    seen.add(chains.getTheContent());
                    seen.add(chains.contentState().orElseThrow());
                    return null;
                });
            }
            return seen;
        });
        assertThat(out)
                .containsExactly(
                        "Content of Kilo.",
                        "two",
                        new ContentState(2, 2, true, true),
                        teaser,
                        "two",
                        new ContentState(2, 2, true, true));
    }

    /**
     * Without a main query post (a REST render, or a main query that found nothing), the reset leaves the post data
     * as the last item set it, while the global post is the outer item's.
     */
    @Test
    void withoutAMainQueryResetLeavesThePost() throws Exception {
        PostSnapshot kilo = create("Kilo", "Content of Kilo.");
        PostSnapshot india = create("India", "Content of India.");
        for (Optional<MainQuery> main : List.of(Optional.<MainQuery>empty(), Optional.of(nothingFound()))) {
            List<Object> out = inRequest(() -> {
                main.ifPresent(queries::set);
                List<Object> seen = new ArrayList<>();
                renders.withLoopPost(kilo.renderPost(), LoopItem.secondary(scope.inTheLoop()), () -> {
                    renders.withLoopPost(india.renderPost(), LoopItem.secondary(scope.inTheLoop()), () -> null);
                    renders.resetPostData();
                    seen.add(currentId());
                    seen.add(chains.getTheContent());
                    seen.add(chains.linkPages());
                    return null;
                });
                seen.add(scope.currentPost().isPresent());
                return seen;
            });
            assertThat(out)
                    .as("main query %s", main.isPresent())
                    .containsExactly(kilo.id().value(), "Content of India.", "", false);
        }
    }

    /** latest-posts sets its previous post up again with the main query's flags. */
    @Test
    void setupPostDataRestoresWithTheMainFlags() throws Exception {
        PostSnapshot kilo = create("Kilo", "Content of Kilo.");
        PostSnapshot xray = create("Xray", "Content of Xray.");
        PostSnapshot mike = create("Mike", "Content of Mike.");
        List<Object> out = inRequest(() -> {
            queries.set(single(mike, 0));
            List<Object> seen = new ArrayList<>();
            renders.withLoopPost(kilo.renderPost(), LoopItem.secondary(scope.inTheLoop()), () -> {
                renders.withLoopPost(xray.renderPost(), LoopItem.secondary(scope.inTheLoop()), () -> {
                    seen.add(chains.getTheContent());
                    seen.add(scope.inTheLoop());
                    return null;
                });
                renders.setupPostData(kilo.renderPost());
                seen.add(currentId());
                seen.add(chains.getTheContent());
                seen.add(chains.contentState().orElseThrow());
                return null;
            });
            return seen;
        });
        assertThat(out)
                .containsExactly(
                        "Content of Xray.",
                        false,
                        kilo.id().value(),
                        "Content of Kilo.",
                        new ContentState(1, 1, false, false));
    }

    /**
     * {@code get_the_content()} and {@code wp_link_pages()} without a post take the content, the pages and the shown
     * page from the post data, and the more anchor and every address from the global post.
     */
    @Test
    void contentAndPageLinksSplitBetweenThePostDataAndTheGlobalPost() throws Exception {
        PostSnapshot zulu = create("Zulu", ZULU_BLOCKS);
        PostSnapshot yolo = create("Yolo", YOLO);
        PostSnapshot kilo = create("Kilo", "Content of Kilo.");
        PostSnapshot india = create("India", "Content of India.");
        long kiloId = kilo.id().value();
        long yoloId = yolo.id().value();
        String firstPage = "<!-- wp:paragraph -->\n<p>one</p>\n<!-- /wp:paragraph -->\n\n\n<span id=\"more-%d\"></span>"
                + "\n\n\n<!-- wp:paragraph -->\n<p>rest</p>\n<!-- /wp:paragraph -->\n\n";
        String secondPage = "\n\n<!-- wp:paragraph -->\n<p>two</p>\n<!-- /wp:paragraph -->";
        String yoloOwn = "<!-- wp:paragraph -->\n<p>Yolo one</p>\n<!-- /wp:paragraph -->\n\n";
        String yoloLinks = "<p class=\"post-nav-links\">Pages: " + link(page(yolo, 1), 1) + " " + link(page(yolo, 2), 2)
                + " " + link(page(yolo, 3), 3) + "</p>";
        assertThat(nested(zulu, 0, List.of(kilo, yolo), india))
                .containsExactly(
                        "Content of Kilo.",
                        "",
                        firstPage.formatted(kiloId),
                        "<p class=\"post-nav-links\">Pages: " + current(1) + " " + link(page(kilo, 2), 2) + "</p>",
                        yoloOwn,
                        yoloLinks,
                        firstPage.formatted(yoloId),
                        "<p class=\"post-nav-links\">Pages: " + current(1) + " " + link(page(yolo, 2), 2) + "</p>");
        assertThat(nested(zulu, 2, List.of(kilo, yolo), india))
                .containsExactly(
                        "Content of Kilo.",
                        "",
                        secondPage,
                        "<p class=\"post-nav-links\">Pages: " + link(page(kilo, 1), 1) + " " + current(2) + "</p>",
                        yoloOwn,
                        yoloLinks,
                        secondPage,
                        "<p class=\"post-nav-links\">Pages: " + link(page(yolo, 1), 1) + " " + current(2) + "</p>");
    }

    /**
     * For each outer custom item over {@code items} on {@code main}'s page {@code page}: the content and page links
     * without a post before, then after, a custom loop over {@code inner}.
     */
    private List<String> nested(PostSnapshot main, int page, List<PostSnapshot> items, PostSnapshot inner)
            throws Exception {
        return inRequest(() -> {
            queries.set(single(main, page));
            List<String> seen = new ArrayList<>();
            for (PostSnapshot outer : items) {
                renders.withLoopPost(outer.renderPost(), LoopItem.secondary(scope.inTheLoop()), () -> {
                    seen.add(chains.getTheContent());
                    seen.add(chains.linkPages());
                    renders.withLoopPost(inner.renderPost(), LoopItem.secondary(scope.inTheLoop()), () -> null);
                    renders.resetPostData();
                    seen.add(chains.getTheContent());
                    seen.add(chains.linkPages());
                    return null;
                });
            }
            return seen;
        });
    }

    /**
     * The post data's post ({@code setup_postdata}'s, which WordPress's {@code $authordata} follows): none before any
     * loop; each item's post, kept when the item and its block end; a reset gives the main query's first post, or
     * leaves the last item's when the main query found nothing; latest-posts' setup gives the post it restores. The
     * current post is restored meanwhile. php: an author title after these steps names the matching author.
     */
    @Test
    void postDataPostFollowsTheLastSetUp() throws Exception {
        PostSnapshot charlie = create("Charlie", "Content of Charlie.");
        PostSnapshot kilo = create("Kilo", "Content of Kilo.");
        PostSnapshot india = create("India", "Content of India.");
        List<Object> home = inRequest(() -> {
            queries.set(home(charlie, List.of(charlie, kilo)));
            List<Object> seen = new ArrayList<>();
            seen.add(postDataId());
            renders.withLoopPost(kilo.renderPost(), LoopItem.secondary(scope.inTheLoop()), () -> {
                seen.add(postDataId());
                return null;
            });
            renders.withLoopPost(india.renderPost(), LoopItem.secondary(scope.inTheLoop()), () -> null);
            seen.add(postDataId());
            seen.add(currentId());
            renders.resetPostData();
            seen.add(postDataId());
            renders.setupPostData(kilo.renderPost());
            seen.add(postDataId());
            return seen;
        });
        assertThat(home)
                .containsExactly(
                        0L,
                        kilo.id().value(),
                        india.id().value(),
                        charlie.id().value(),
                        charlie.id().value(),
                        kilo.id().value());
        List<Object> empty = inRequest(() -> {
            queries.set(nothingFound());
            List<Object> seen = new ArrayList<>();
            renders.withLoopPost(india.renderPost(), LoopItem.secondary(scope.inTheLoop()), () -> null);
            renders.resetPostData();
            seen.add(postDataId());
            seen.add(currentId());
            return seen;
        });
        assertThat(empty).containsExactly(india.id().value(), 0L);
    }

    private long postDataId() {
        return scope.postDataPost().map(post -> post.id().value()).orElse(0L);
    }

    private long currentId() {
        return scope.currentPost().map(post -> post.id().value()).orElse(0L);
    }

    private PostSnapshot create(String title, String content) throws Exception {
        return system.call(() -> posts.create(PostChanges.builder()
                .type("post")
                .status("publish")
                .title(title)
                .content(content)
                .build()));
    }

    /** The singular main query of {@code post} on content page {@code page} (0 when the request names none). */
    private static MainQuery single(PostSnapshot post, int page) {
        return new MainQuery(
                List.of(post),
                1,
                0,
                0,
                page,
                Set.of("is_single", "is_singular"),
                Optional.of(new Queried.Post(post)),
                Map.of(),
                Optional.of(post),
                "/",
                Map.of());
    }

    /** The home page listing {@code listed}, whose first post {@code global} is. */
    private static MainQuery home(PostSnapshot global, List<PostSnapshot> listed) {
        return new MainQuery(
                listed,
                listed.size(),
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

    /** A search that found nothing: no posts and no global post. */
    private static MainQuery nothingFound() {
        return new MainQuery(
                List.of(),
                0,
                0,
                0,
                0,
                Set.of("is_search"),
                Optional.empty(),
                Map.of(),
                Optional.empty(),
                "/?s=x",
                Map.of("s", "x"));
    }

    /** The escaped plain link to content page {@code n} of {@code post}. */
    private String page(PostSnapshot post, int n) throws Exception {
        return n == 1 ? permalink(post) : permalink(post) + "&#038;page=" + n;
    }

    private String permalink(PostSnapshot post) throws Exception {
        return inRequest(() -> links.post(post));
    }

    private static String link(String href, int n) {
        return "<a href=\"" + href + "\" class=\"post-page-numbers\">" + n + "</a>";
    }

    private static String current(int n) {
        return "<span class=\"post-page-numbers current\" aria-current=\"page\">" + n + "</span>";
    }

    /** Runs {@code work} on a new thread inside a new request context, as one HTTP request would. */
    private static <T> T inRequest(Callable<T> work) throws Exception {
        AtomicReference<T> result = new AtomicReference<>();
        AtomicReference<Throwable> failure = new AtomicReference<>();
        Thread thread = new Thread(() -> {
            ManagedContext requestContext = Arc.container().requestContext();
            requestContext.activate();
            try {
                result.set(work.call());
            } catch (Throwable t) {
                failure.set(t);
            } finally {
                requestContext.terminate();
            }
        });
        thread.start();
        thread.join();
        if (failure.get() instanceof Exception e) {
            throw e;
        }
        if (failure.get() != null) {
            throw new AssertionError(failure.get());
        }
        return result.get();
    }
}
