package org.quarkword.coreblocks.deployment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.quarkword.coreblocks.deployment.BindingRequests.metaKey;
import static org.quarkword.coreblocks.deployment.BindingRequests.p;
import static org.quarkword.coreblocks.deployment.BindingRequests.paragraph;
import static org.quarkword.coreblocks.deployment.BindingRequests.postData;

import com.fasterxml.jackson.databind.node.TextNode;
import io.quarkus.arc.Arc;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.blocksrender.runtime.Pipeline;
import org.quarkword.blocksrender.runtime.ScopeAccess;
import org.quarkword.core.SiteId;
import org.quarkword.persistence.SiteScope;
import org.quarkword.posts.PostSnapshot;
import org.quarkword.taxonomy.TermSnapshot;

/**
 * Bound blocks in loops and in concurrent requests read their own post or term, on both databases: each post template
 * item its own post's meta and date (a password-protected item keeps the saved text, as in WordPress 7.1.3), two
 * requests of two sites at the same moment each their own site's post, and each item of two sites' term templates,
 * rendered at the same moment, its own term; a synced pattern in each item its item's post and its own overrides,
 * and requests at the same moment each the overrides they give.
 */
class BindingsIsolationDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = CoreBlocksApp.with(
            BindingsIsolationDbTest.class,
            BindingRequests.class,
            BindingRequests.MetaKeys.class,
            CoreRenders.class,
            TestMainQueries.class,
            PostFixtures.class,
            PostFixtures.Provisioner.class,
            TermBlocksDbTest.class,
            Bounded.class,
            Jdbc.class);

    @Inject
    PostFixtures fixtures;

    @Inject
    BindingRequests requests;

    @Inject
    Pipeline pipeline;

    @Inject
    SiteScope sites;

    @AfterEach
    void cleanUp() throws Exception {
        fixtures.cleanUp();
    }

    @Test
    void eachItemAndRequestReadsItsOwn() throws Exception {
        TermSnapshot category = fixtures.category("Bound", 0);
        List<PostSnapshot> posts = new ArrayList<>();
        String[] names = {"A", "B", "C", "D", "E"};
        for (int i = 0; i < names.length; i++) {
            PostSnapshot post = fixtures.create(PostFixtures.post(names[i], "")
                    .status(names[i].equals("E") ? "private" : "publish")
                    .password(names[i].equals("D") ? "pw" : "")
                    .dateGmt(Instant.parse("2025-0" + (i + 1) + "-0" + (i + 1) + "T10:00:00Z")));
            fixtures.terms(post, "category", category.id());
            fixtures.meta(post, "pub", TextNode.valueOf("meta of " + names[i]));
            posts.add(post);
        }
        String loop = "<!-- wp:query {\"queryId\":1,\"query\":{\"perPage\":5,\"postType\":\"post\",\"order\":\"asc\","
                + "\"orderBy\":\"title\",\"inherit\":false,\"taxQuery\":{\"category\":["
                + category.id().value()
                + "]}}} --><div class=\"wp-block-query\"><!-- wp:post-template -->"
                + paragraph(metaKey("pub"), "Saved") + paragraph(postData("date"), "Saved")
                + "<!-- /wp:post-template --></div><!-- /wp:query -->";
        // the private item is not listed for a visitor; the protected one keeps its saved texts
        String html = requests.render(loop, Optional.empty());
        assertThat(BindingRequests.paragraphs(html))
                .containsExactly(
                        p("meta of A"),
                        p("2025-01-01T10:00:00+00:00"),
                        p("meta of B"),
                        p("2025-02-02T10:00:00+00:00"),
                        p("meta of C"),
                        p("2025-03-03T10:00:00+00:00"),
                        p("Saved"),
                        p("Saved"));

        // two requests of two sites at the same moment, each reading its own site's post
        SiteId one = fixtures.site("one");
        SiteId two = fixtures.site("two");
        PostSnapshot first = fixtures.create(one, PostFixtures.post("One", ""));
        PostSnapshot second = fixtures.create(two, PostFixtures.post("Two", ""));
        fixtures.meta(first, "pub", TextNode.valueOf("meta of one"));
        fixtures.meta(second, "pub", TextNode.valueOf("meta of two"));
        String bound = paragraph(metaKey("pub"), "Saved").repeat(20);
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService workers = Executors.newFixedThreadPool(2);
        try {
            List<Future<String>> pages = new ArrayList<>();
            for (int i = 0; i < 10; i++) {
                pages.add(workers.submit(() -> {
                    start.await();
                    return renderOn(one, first, bound);
                }));
                pages.add(workers.submit(() -> {
                    start.await();
                    return renderOn(two, second, bound);
                }));
            }
            start.countDown();
            for (int i = 0; i < pages.size(); i++) {
                String expected = i % 2 == 0 ? "meta of one" : "meta of two";
                assertThat(pages.get(i).get(5, TimeUnit.MINUTES))
                        .isEqualTo(p(expected).repeat(20));
            }
        } finally {
            workers.shutdownNow();
        }
    }

    @Test
    void termTemplateItemsOfTwoSitesReadTheirOwnTerms() throws Exception {
        SiteId one = fixtures.site("terms-one");
        SiteId two = fixtures.site("terms-two");
        Map<SiteId, String> templates = new HashMap<>();
        for (SiteId site : List.of(one, two)) {
            String name = site.equals(one) ? "Term of one" : "Term of two";
            List<Long> ids = new ArrayList<>();
            for (int i = 0; i < 3; i++) {
                ids.add(fixtures.term(site, "category", name + " " + i).id().value());
            }
            templates.put(
                    site,
                    TermBlocksDbTest.tq(
                            Map.of(
                                    "hideEmpty",
                                    "false",
                                    "include",
                                    ids.toString().replace(" ", "")),
                            "<!-- wp:term-template -->" + paragraph(BindingRequests.termData("name"), "Saved")
                                    + "<!-- /wp:term-template -->"));
        }
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService workers = Executors.newFixedThreadPool(2);
        try {
            List<Future<String>> pages = new ArrayList<>();
            for (int i = 0; i < 10; i++) {
                for (SiteId site : List.of(one, two)) {
                    pages.add(workers.submit(() -> {
                        start.await();
                        return sites.call(
                                site,
                                () -> ScopeAccess.run(() -> pipeline.doBlocks(
                                        templates.get(site), BindingRequests.context(site, Optional.empty(), 0))));
                    }));
                }
            }
            start.countDown();
            for (int i = 0; i < pages.size(); i++) {
                String name = i % 2 == 0 ? "Term of one" : "Term of two";
                assertThat(BindingRequests.paragraphs(pages.get(i).get(5, TimeUnit.MINUTES)))
                        .containsExactly(p(name + " 0"), p(name + " 1"), p(name + " 2"));
            }
        } finally {
            workers.shutdownNow();
        }
    }

    @Test
    void syncedPatternsInLoopsAndRequestsTakeTheirOwnOverrides() throws Exception {
        // a synced pattern in each post template item: its post-data paragraph shows the item's date, its override
        // paragraph the override
        TermSnapshot category = fixtures.category("Looped patterns", 0);
        String[][] items = {{"A", "2020-01-01T10:00:00Z"}, {"B", "2021-02-02T11:00:00Z"}};
        for (String[] item : items) {
            PostSnapshot post = fixtures.create(PostFixtures.post(item[0], "").dateGmt(Instant.parse(item[1])));
            fixtures.terms(post, "category", category.id());
        }
        PostSnapshot synced = fixtures.syncedPattern(paragraph(postData("date"), "Saved") + GREETING, "publish", "");
        String loop = "<!-- wp:query {\"queryId\":1,\"query\":{\"perPage\":3,\"postType\":\"post\",\"order\":\"asc\","
                + "\"orderBy\":\"title\",\"inherit\":false,\"taxQuery\":{\"category\":["
                + category.id().value()
                + "]}}} --><div class=\"wp-block-query\"><!-- wp:post-template -->"
                + override(synced, "Over")
                + "<!-- /wp:post-template --></div><!-- /wp:query -->";
        assertThat(BindingRequests.paragraphs(requests.render(loop, Optional.empty())))
                .containsExactly(p("2020-01-01T10:00:00+00:00"), p("Over"), p("2021-02-02T11:00:00+00:00"), p("Over"));

        // twenty requests at the same moment, each giving the same pattern its own override, and one after them
        // giving none
        PostSnapshot greeting = fixtures.syncedPattern(GREETING, "publish", "");
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService workers = Executors.newFixedThreadPool(4);
        try {
            List<Future<String>> pages = new ArrayList<>();
            for (int i = 0; i < 20; i++) {
                String markup = override(greeting, "Request " + i).repeat(10);
                pages.add(workers.submit(() -> {
                    start.await();
                    return renderOnMain(markup);
                }));
            }
            start.countDown();
            for (int i = 0; i < pages.size(); i++) {
                assertThat(pages.get(i).get(5, TimeUnit.MINUTES))
                        .isEqualTo(p("Request " + i).repeat(10));
            }
        } finally {
            workers.shutdownNow();
        }
        assertThat(renderOnMain("<!-- wp:block {\"ref\":" + greeting.id().value() + "} /-->"))
                .isEqualTo(p("Original"));
    }

    /** A paragraph bound to the pattern overrides under the name Greeting. */
    private static final String GREETING = "<!-- wp:paragraph {\"metadata\":{\"name\":\"Greeting\",\"bindings\":"
            + "{\"__default\":{\"source\":\"core/pattern-overrides\"}}}} --><p>Original</p><!-- /wp:paragraph -->";

    /** A core/block of {@code synced} overriding its Greeting's content with {@code text}. */
    private static String override(PostSnapshot synced, String text) {
        return "<!-- wp:block {\"ref\":" + synced.id().value() + ",\"content\":{\"Greeting\":{\"content\":\"" + text
                + "\"}}} /-->";
    }

    /** {@code markup} in one request of the main site, with no post. */
    private String renderOnMain(String markup) throws Exception {
        return sites.call(
                PostFixtures.MAIN,
                () -> ScopeAccess.run(() ->
                        pipeline.doBlocks(markup, BindingRequests.context(PostFixtures.MAIN, Optional.empty(), 0))));
    }

    /** {@code markup} on {@code post}'s own page, in one request of {@code site}. */
    private String renderOn(SiteId site, PostSnapshot post, String markup) throws Exception {
        return sites.call(
                site,
                () -> ScopeAccess.run(() -> {
                    Arc.container().instance(TestMainQueries.class).get().set(TestMainQueries.singular(post));
                    return pipeline.doBlocks(markup, BindingRequests.context(site, Optional.of(post.renderPost()), 0));
                }));
    }
}
