package org.quarkword.coreblocks.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import io.quarkus.arc.Arc;
import io.quarkus.arc.ManagedContext;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.blocks.BlockRenderContext;
import org.quarkword.blocks.BlockRenderer;
import org.quarkword.blocks.BlockType;
import org.quarkword.blocks.BlockTypeProvider;
import org.quarkword.blocksrender.MainQuery;
import org.quarkword.blocksrender.runtime.Pipeline;
import org.quarkword.blocksrender.runtime.ScopeAccess;
import org.quarkword.core.RenderContext;
import org.quarkword.core.RenderPost;
import org.quarkword.core.SiteContext;
import org.quarkword.core.SiteId;
import org.quarkword.media.Media;
import org.quarkword.media.MediaChanges;
import org.quarkword.media.MediaSnapshot;
import org.quarkword.persistence.SiteScope;
import org.quarkword.posts.PostSnapshot;
import org.quarkword.security.SystemIdentity;
import org.quarkword.security.UserProfile;
import org.quarkword.taxonomy.TermChanges;
import org.quarkword.taxonomy.TermSnapshot;
import org.quarkword.taxonomy.Terms;

/**
 * Two visitors on two sites at the same moment, each on a page of its own site holding an enhanced-pagination Query
 * whose post-template shows each post's title, author, category and featured image. The two requests meet inside
 * their loops, so each primes and reads its loop while the other holds its own. Each shows its own site's post, author,
 * category and image only, and its own enhanced-pagination region; and what a request primed is its own: a later
 * request, after the post's category and the image's alternative text changed, shows the new ones.
 */
class ListBlocksIsolationDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = CoreBlocksApp.with(
            ListBlocksIsolationDbTest.class,
            ListBlocksIsolationDbTest.Types.class,
            ListBlocksIsolationDbTest.Steps.class,
            ListBlocksIsolationDbTest.StepRenderer.class,
            ListBlocksIsolationDbTest.PublishRenderer.class,
            TestMainQueries.class,
            PostFixtures.class,
            PostFixtures.Provisioner.class,
            Jdbc.class);

    /** How long a request waits for the other at the step before the test fails. */
    private static final long STEP_SECONDS = 60;

    /** The test block: a step both requests meet at. */
    @ApplicationScoped
    public static class Types implements BlockTypeProvider {
        @Override
        public List<BlockType> blockTypes() {
            return List.of(
                    BlockType.builder("qw-test/loop-step").build(),
                    BlockType.builder("qw-test/publish").build());
        }
    }

    /** The barrier both requests meet at. */
    @ApplicationScoped
    public static class Steps {
        volatile CyclicBarrier barrier;
    }

    /** Waits for the other request (when a barrier is set), then writes nothing. */
    @ApplicationScoped
    public static class StepRenderer implements BlockRenderer {

        @Inject
        Steps steps;

        @Override
        public String blockName() {
            return "qw-test/loop-step";
        }

        @Override
        public String render(BlockRenderContext context) {
            CyclicBarrier barrier = steps.barrier;
            if (barrier != null) {
                try {
                    barrier.await(STEP_SECONDS, TimeUnit.SECONDS);
                } catch (Exception e) {
                    throw new IllegalStateException("the other request did not reach the step", e);
                }
            }
            return "";
        }
    }

    /** Publishes a post dated January 25, 2025 on the rendering site, then writes nothing. */
    @ApplicationScoped
    public static class PublishRenderer implements BlockRenderer {

        @Inject
        PostFixtures fixtures;

        @Inject
        SiteContext site;

        @Override
        public String blockName() {
            return "qw-test/publish";
        }

        @Override
        public String render(BlockRenderContext context) {
            try {
                fixtures.create(
                        site.siteId(),
                        PostFixtures.post("Published in the request", "<p>x</p>")
                                .dateGmt(Instant.parse("2025-01-25T10:00:00Z")));
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
            return "";
        }
    }

    /** The page: an enhanced-pagination Query of the site's posts, each item stepping once. */
    static final String PAGE = "<!-- wp:query {\"queryId\":1,\"enhancedPagination\":true,\"query\":{\"perPage\":5,"
            + "\"pages\":0,\"offset\":0,\"postType\":\"post\",\"order\":\"desc\",\"orderBy\":\"date\",\"author\":\"\","
            + "\"search\":\"\",\"exclude\":[],\"sticky\":\"ignore\",\"inherit\":false}} --><div class=\"wp-block-query\">"
            + "<!-- wp:post-template --><!-- wp:post-title /--><!-- wp:post-author-name /-->"
            + "<!-- wp:post-terms {\"term\":\"category\"} /--><!-- wp:post-featured-image /-->"
            + "<!-- wp:qw-test/loop-step /--><!-- /wp:post-template --></div><!-- /wp:query -->";

    /** One site's post, its author, its category and its featured image. */
    record Site(SiteId id, PostSnapshot post, UserProfile author, TermSnapshot category, MediaSnapshot image) {}

    @Inject
    PostFixtures fixtures;

    @Inject
    Steps steps;

    @Inject
    SiteScope sites;

    @Inject
    SystemIdentity system;

    @Inject
    Media media;

    @Inject
    Pipeline pipeline;

    @Inject
    Terms terms;

    @AfterEach
    void cleanUp() throws Exception {
        steps.barrier = null;
        fixtures.cleanUp();
    }

    @Test
    void twoRequestsShareNoCounterGuardOrCache() throws Exception {
        Site main = site(PostFixtures.MAIN, "Alpha");
        Site other = site(fixtures.site("beta"), "Beta");
        steps.barrier = new CyclicBarrier(2);
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService workers = Executors.newFixedThreadPool(2);
        String first;
        String second;
        try {
            Future<String> one = workers.submit(() -> {
                start.await();
                return render(main);
            });
            Future<String> two = workers.submit(() -> {
                start.await();
                return render(other);
            });
            start.countDown();
            first = one.get(5, TimeUnit.MINUTES);
            second = two.get(5, TimeUnit.MINUTES);
        } finally {
            workers.shutdownNow();
        }
        steps.barrier = null;
        assertOwn(first, main, other);
        assertOwn(second, other, main);

        // a later request reads again what changed since: a new category and a new alternative text
        TermSnapshot renamed = fixtures.category("Alpha Moved", 0);
        fixtures.terms(main.post(), "category", renamed.id());
        sites.call(
                PostFixtures.MAIN,
                () -> system.call(() -> {
                    return media.update(
                            main.image().post().id(),
                            MediaChanges.builder().altText("Alpha new pic").build());
                }));
        String later = render(main);
        assertThat(later)
                .contains(">Alpha Moved</a>", "alt=\"Alpha new pic\"")
                .doesNotContain(">Alpha Cat</a>", "alt=\"Alpha Post pic\"");
    }

    @Test
    void latestPostsGuardIsPerRequest() throws Exception {
        // two requests show the same post's content in full at the same moment: each holds its own guard, so each
        // shows the content once and its nested list of the same post empty; a guard shared between the requests
        // would leave the second empty before its step, and the first would wait at the step in vain
        UserProfile writer = fixtures.user("Guard Writer", Optional.empty());
        fixtures.member(PostFixtures.MAIN, writer.id(), "author");
        String block = "<!-- wp:latest-posts {\"postsToShow\":1,\"displayPostContent\":true,"
                + "\"displayPostContentRadio\":\"full_post\",\"selectedAuthor\":"
                + writer.id().value() + "} /-->";
        PostSnapshot guarded = fixtures.create(PostFixtures.post("Guarded", "<!-- wp:qw-test/loop-step /-->" + block)
                .author(writer.id()));
        steps.barrier = new CyclicBarrier(2);
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService workers = Executors.newFixedThreadPool(2);
        List<String> pages = new ArrayList<>();
        try {
            List<Future<String>> renders = new ArrayList<>();
            for (int i = 0; i < 2; i++) {
                renders.add(workers.submit(() -> {
                    start.await();
                    return render(PostFixtures.MAIN, guarded, block);
                }));
            }
            start.countDown();
            for (Future<String> render : renders) {
                pages.add(render.get(5, TimeUnit.MINUTES));
            }
        } finally {
            workers.shutdownNow();
            steps.barrier = null;
        }
        String ul = "<ul class=\"wp-block-latest-posts__list wp-block-latest-posts is-layout-flow"
                + " wp-block-latest-posts-is-layout-flow\">";
        String full = "<div class=\"wp-block-latest-posts__post-full-content\">";
        for (String page : pages) {
            assertThat(page)
                    .startsWith(ul + "<li><a class=\"wp-block-latest-posts__post-title\" href=\"")
                    .endsWith(">Guarded</a>" + full + "</div></li>\n</ul></div></li>\n</ul>")
                    .contains(full + ul);
            assertThat(count(page, ">Guarded</a>")).isEqualTo(2);
        }
    }

    @Test
    void archivesIdsAndPostsArePerRequest() throws Exception {
        // two requests on two sites, each with two archives dropdowns of its posts around a step both meet at: each
        // numbers its dropdowns 1 and 2 and lists its own site's post only
        Site main = site(PostFixtures.MAIN, "Alpha");
        Site other = site(fixtures.site("beta"), "Beta");
        String markup = "<!-- wp:archives {\"type\":\"postbypost\",\"displayAsDropdown\":true} /-->"
                + "<!-- wp:qw-test/loop-step /-->"
                + "<!-- wp:archives {\"type\":\"alpha\",\"displayAsDropdown\":true} /-->";
        steps.barrier = new CyclicBarrier(2);
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService workers = Executors.newFixedThreadPool(2);
        List<String> pages = new ArrayList<>();
        try {
            List<Future<String>> renders = new ArrayList<>();
            for (Site each : List.of(main, other)) {
                renders.add(workers.submit(() -> {
                    start.await();
                    return render(each.id(), each.post(), markup);
                }));
            }
            start.countDown();
            for (Future<String> render : renders) {
                pages.add(render.get(5, TimeUnit.MINUTES));
            }
        } finally {
            workers.shutdownNow();
            steps.barrier = null;
        }
        for (int i = 0; i < 2; i++) {
            Site own = i == 0 ? main : other;
            Site notOwn = i == 0 ? other : main;
            String page = pages.get(i);
            assertThat(count(page, "<select id=\"wp-block-archives-1\"")).isEqualTo(1);
            assertThat(count(page, "<select id=\"wp-block-archives-2\"")).isEqualTo(1);
            assertThat(page).doesNotContain("wp-block-archives-3");
            assertThat(count(page, "> " + own.post().title() + " </option>")).isEqualTo(2);
            assertThat(page).doesNotContain(notOwn.post().title());
        }
    }

    @Test
    void categoriesCountersAndTermsArePerRequest() throws Exception {
        // two requests on two sites, each with a categories list, then two dropdowns around a step both meet at: each
        // numbers its blocks 1 to 3 and lists its own site's category only
        Site main = site(PostFixtures.MAIN, "Alpha");
        Site other = site(fixtures.site("beta"), "Beta");
        String markup = "<!-- wp:categories /--><!-- wp:categories {\"displayAsDropdown\":true} /-->"
                + "<!-- wp:qw-test/loop-step /-->"
                + "<!-- wp:categories {\"displayAsDropdown\":true} /-->";
        steps.barrier = new CyclicBarrier(2);
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService workers = Executors.newFixedThreadPool(2);
        List<String> pages = new ArrayList<>();
        try {
            List<Future<String>> renders = new ArrayList<>();
            for (Site each : List.of(main, other)) {
                renders.add(workers.submit(() -> {
                    start.await();
                    return render(each.id(), each.post(), markup);
                }));
            }
            start.countDown();
            for (Future<String> render : renders) {
                pages.add(render.get(5, TimeUnit.MINUTES));
            }
        } finally {
            workers.shutdownNow();
            steps.barrier = null;
        }
        for (int i = 0; i < 2; i++) {
            Site own = i == 0 ? main : other;
            Site notOwn = i == 0 ? other : main;
            String page = pages.get(i);
            assertThat(count(page, " id='wp-block-categories-2' ")).isEqualTo(1);
            assertThat(count(page, " id='wp-block-categories-3' ")).isEqualTo(1);
            assertThat(page).doesNotContain("wp-block-categories-1", "wp-block-categories-4");
            assertThat(count(page, ">" + own.category().name() + "</a>")).isEqualTo(1);
            assertThat(count(page, ">" + own.category().name() + "</option>")).isEqualTo(2);
            assertThat(page).doesNotContain(notOwn.category().name());
        }
    }

    @Test
    void calendarCachesArePerRequest() throws Exception {
        // two requests on two sites at the same moment, each showing January 2025 twice: the first site's request
        // keeps its table before the second site's request draws its own (two steps both meet at), and the second
        // site publishes a post before its second calendar, which shows it; each request shows only its site's posts
        // and keeps its own table for the same month
        fixtures.create(PostFixtures.post("Main January", "<p>x</p>").dateGmt(Instant.parse("2025-01-05T10:00:00Z")));
        SiteId beta = fixtures.site("beta");
        fixtures.create(
                beta, PostFixtures.post("Beta January", "<p>x</p>").dateGmt(Instant.parse("2025-01-20T10:00:00Z")));
        String calendar = "<!-- wp:calendar /-->";
        steps.barrier = new CyclicBarrier(2);
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService workers = Executors.newFixedThreadPool(2);
        List<String> pages = new ArrayList<>();
        try {
            List<Future<String>> renders = new ArrayList<>();
            renders.add(workers.submit(() -> {
                start.await();
                return inRequest(
                        PostFixtures.MAIN,
                        calendar + "<!-- wp:qw-test/loop-step /--><!-- wp:qw-test/loop-step /-->" + calendar);
            }));
            renders.add(workers.submit(() -> {
                start.await();
                return inRequest(
                        beta,
                        "<!-- wp:qw-test/loop-step /-->" + calendar
                                + "<!-- wp:qw-test/loop-step /--><!-- wp:qw-test/publish /-->" + calendar);
            }));
            start.countDown();
            for (Future<String> render : renders) {
                pages.add(render.get(5, TimeUnit.MINUTES));
            }
        } finally {
            workers.shutdownNow();
            steps.barrier = null;
        }
        String day = "aria-label=\"Posts published on January ";
        String main = pages.get(0);
        String other = pages.get(1);
        assertThat(count(main, day + "5, 2025\">5</a>")).as(main).isEqualTo(2);
        assertThat(main).doesNotContain(day + "20,", day + "25,");
        assertThat(count(other, day + "20, 2025\">20</a>")).as(other).isEqualTo(2);
        assertThat(other).doesNotContain(day + "5,");
        assertThat(count(other, day + "25, 2025\">25</a>")).isEqualTo(1);
        assertThat(other.substring(other.indexOf("</div>") + 6)).contains(day + "25, 2025");
    }

    /** {@code markup} on the month archive of January 2025 of {@code site}, for a visitor, as one request. */
    private String inRequest(SiteId site, String markup) throws Exception {
        ManagedContext request = Arc.container().requestContext();
        request.activate();
        try {
            return sites.call(
                    site,
                    () -> ScopeAccess.run(() -> {
                        Arc.container()
                                .instance(TestMainQueries.class)
                                .get()
                                .set(new MainQuery(
                                        List.of(),
                                        0,
                                        0,
                                        0,
                                        0,
                                        Set.of("is_archive", "is_date", "is_month"),
                                        Optional.empty(),
                                        Map.of("m", "202501"),
                                        Optional.empty(),
                                        "/?m=202501",
                                        Map.of("m", "202501")));
                        return pipeline.doBlocks(markup, new RenderContext() {
                            @Override
                            public SiteId site() {
                                return site;
                            }

                            @Override
                            public Optional<RenderPost> post() {
                                return Optional.empty();
                            }
                        });
                    }));
        } finally {
            request.terminate();
        }
    }

    /** {@code html} shows {@code own}'s post, author, category and image, and nothing of {@code other}'s. */
    private static void assertOwn(String html, Site own, Site other) {
        assertThat(html)
                .contains(
                        own.post().title(),
                        own.author().displayName(),
                        ">" + own.category().name() + "</a>")
                .contains("alt=\"" + own.post().title() + " pic\"")
                .contains("data-wp-key=\"post-template-item-" + own.post().id().value() + "\"")
                .doesNotContain(
                        other.post().title(),
                        other.author().displayName(),
                        other.category().name());
        assertThat(count(html, "data-wp-router-region=\"query-1\"")).isEqualTo(1);
    }

    private static int count(String text, String part) {
        int n = 0;
        for (int at = text.indexOf(part); at >= 0; at = text.indexOf(part, at + part.length())) {
            n++;
        }
        return n;
    }

    /** A post on {@code site} named {@code name} by an author of its own, with a category and a featured image. */
    private Site site(SiteId site, String name) throws Exception {
        UserProfile author = fixtures.user(name + " Writer", Optional.empty());
        fixtures.member(site, author.id(), "author");
        PostSnapshot post = fixtures.create(
                site, PostFixtures.post(name + " Post", "<p>" + name + ".</p>").author(author.id()));
        TermSnapshot category = site.equals(PostFixtures.MAIN)
                ? fixtures.category(name + " Cat", 0)
                : sites.call(site, () -> system.call(() -> termOn(name + " Cat")));
        fixtures.terms(post, "category", category.id());
        MediaSnapshot image = fixtures.image(site, name.toLowerCase() + ".jpg", 4, 3, name + " Post pic");
        fixtures.thumbnail(post, image.post().id().value());
        return new Site(site, post, author, category, image);
    }

    /** A category of the bound site named {@code name}. */
    private TermSnapshot termOn(String name) {
        return terms.create("category", TermChanges.builder().name(name).build());
    }

    /** {@code markup} on {@code global}'s own page of {@code site}, for a visitor, in a request of that site. */
    private String render(SiteId site, PostSnapshot global, String markup) throws Exception {
        return sites.call(
                site,
                () -> ScopeAccess.run(() -> {
                    Arc.container().instance(TestMainQueries.class).get().set(TestMainQueries.singular(global));
                    RenderPost post = global.renderPost();
                    return pipeline.doBlocks(markup, new RenderContext() {
                        @Override
                        public SiteId site() {
                            return site;
                        }

                        @Override
                        public Optional<RenderPost> post() {
                            return Optional.of(post);
                        }
                    });
                }));
    }

    /** The page on {@code site}'s front, for a visitor, in a request of that site. */
    private String render(Site site) throws Exception {
        return sites.call(
                site.id(),
                () -> ScopeAccess.run(() -> {
                    Arc.container().instance(TestMainQueries.class).get().set(TestMainQueries.singular(site.post()));
                    RenderPost global = site.post().renderPost();
                    return pipeline.doBlocks(PAGE, new RenderContext() {
                        @Override
                        public SiteId site() {
                            return site.id();
                        }

                        @Override
                        public Optional<RenderPost> post() {
                            return Optional.of(global);
                        }
                    });
                }));
    }
}
