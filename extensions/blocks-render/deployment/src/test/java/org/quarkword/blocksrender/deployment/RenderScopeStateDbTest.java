package org.quarkword.blocksrender.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.node.TextNode;
import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.blocksrender.PhpJsonEncode;
import org.quarkword.blocksrender.RenderScope;
import org.quarkword.blocksrender.runtime.Pipeline;
import org.quarkword.core.PostId;
import org.quarkword.core.RenderContext;
import org.quarkword.core.SiteId;
import org.quarkword.persistence.SiteScope;
import org.quarkword.posts.PostChanges;
import org.quarkword.posts.PostImports;
import org.quarkword.posts.PostMeta;
import org.quarkword.posts.PostSnapshot;
import org.quarkword.posts.Posts;
import org.quarkword.security.SystemIdentity;

/**
 * Two visitors on two sites render at the same moment: each request's ids, guards, interactivity state, outer render
 * context and post cache start fresh and never mix, on both databases. A request's primed posts follow the read rule of
 * its post cache, and a post re-parented in the request is read again. Each visit runs in the site scope of its own
 * site (its own request context on its own thread), and the two meet at a barrier between every step, so each step of
 * one request runs while the other request holds its state.
 */
class RenderScopeStateDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = BlocksRenderApp.with(RenderScopeStateDbTest.class);

    @Inject
    RenderScope scope;

    @Inject
    SiteScope sites;

    @Inject
    Posts posts;

    @Inject
    SystemIdentity system;

    @Inject
    Pipeline pipeline;

    @Inject
    PostImports imports;

    @Inject
    PostMeta postMeta;

    @Inject
    @DataSource("quarkword")
    AgroalDataSource dataSource;

    /** The outer render of a request whose visitor gave the password of the post {@code given}. */
    record Visitor(SiteId site, long given) implements RenderContext {
        @Override
        public boolean passwordGiven(PostId post) {
            return post.value() == given;
        }
    }

    /** What one request saw. */
    record Seen(
            List<String> ids,
            List<String> uniqids,
            Optional<String> guard,
            String state,
            long siteBefore,
            boolean ownVerdict,
            boolean otherVerdict,
            long siteAfter,
            boolean postFound,
            boolean postCached) {}

    @Test
    void parallelRequestsOnTwoSitesShareNothing() throws Exception {
        SiteId first = SiteId.of(1);
        SiteId second = otherSite();
        PostSnapshot post = system.call(() -> posts.create(PostChanges.builder()
                .type("post")
                .status("publish")
                .title("Shared")
                .content("x")
                .build()));
        assertThat(post.site()).isEqualTo(first);
        CyclicBarrier barrier = new CyclicBarrier(2);
        ExecutorService visitors = Executors.newFixedThreadPool(2);
        try {
            Future<Seen> one = visitors.submit(() -> sites.call(first, () -> visit(1, post.id(), barrier)));
            Future<Seen> two = visitors.submit(() -> sites.call(second, () -> visit(2, post.id(), barrier)));
            Seen a = one.get(60, TimeUnit.SECONDS);
            Seen b = two.get(60, TimeUnit.SECONDS);

            // each request counts its own ids from 1
            assertThat(a.ids()).containsExactly("x1", "x2", "x3");
            assertThat(b.ids()).containsExactly("x1", "x2", "x3");
            // uniqid in PHP's shape, distinct within each request
            for (Seen seen : List.of(a, b)) {
                assertThat(seen.uniqids()).allMatch(id -> id.matches("p[0-9a-f]{13}"));
                assertThat(new HashSet<>(seen.uniqids())).hasSameSizeAs(seen.uniqids());
            }
            // both outer guards ran while the other request held the same key; each nested call ran nothing
            assertThat(a.guard()).contains("outer only");
            assertThat(b.guard()).contains("outer only");
            // each request sees only its own interactivity state
            assertThat(a.state()).isEqualTo("{\"a\":1}");
            assertThat(b.state()).isEqualTo("{\"a\":2}");
            // the render context is the site's before a render, then the request's own outer render
            assertThat(a.siteBefore()).isEqualTo(first.value());
            assertThat(b.siteBefore()).isEqualTo(second.value());
            assertThat(a.siteAfter()).isEqualTo(first.value());
            assertThat(b.siteAfter()).isEqualTo(second.value());
            assertThat(a.ownVerdict()).isTrue();
            assertThat(b.ownVerdict()).isTrue();
            assertThat(a.otherVerdict()).isFalse();
            assertThat(b.otherVerdict()).isFalse();
            // the post cache is the request's and its site's: the other site never finds the first site's post
            assertThat(a.postFound()).isTrue();
            assertThat(a.postCached()).isTrue();
            assertThat(b.postFound()).isFalse();

            // the cache is the request's: a later request on the same site, after an update, sees the new title
            system.call(() -> posts.update(
                    post.id(), PostChanges.builder().title("Renamed").build()));
            String later =
                    sites.call(first, () -> scope.post(post.id()).orElseThrow().title());
            assertThat(later).isEqualTo("Renamed");
        } finally {
            visitors.shutdownNow();
        }
    }

    @Test
    void primedPostsFollowTheReadRuleAndWritesAreReadAgain() throws Exception {
        SiteId first = SiteId.of(1);
        PostSnapshot parent = system.call(() -> posts.create(PostChanges.builder()
                .type("page")
                .status("publish")
                .title("Parent")
                .content("x")
                .build()));
        PostSnapshot child = system.call(() -> posts.create(PostChanges.builder()
                .type("page")
                .status("publish")
                .title("Child")
                .content("x")
                .build()));
        PostSnapshot draft = system.call(() -> posts.create(PostChanges.builder()
                .type("post")
                .status("draft")
                .title("Draft")
                .content("x")
                .build()));
        List<Object> seen = sites.call(first, () -> {
            List<Object> out = new ArrayList<>();
            // a visitor's request primes three posts: the published one, a draft and a missing id
            scope.primePosts(List.of(child.id(), draft.id(), PostId.of(999_999_999L)));
            Optional<PostSnapshot> primed = scope.post(child.id());
            out.add(primed.map(PostSnapshot::title).orElse(""));
            out.add(scope.post(draft.id()).isPresent());
            out.add(scope.post(PostId.of(999_999_999L)).isPresent());
            // primed once: the same read again
            scope.primePosts(List.of(child.id()));
            out.add(scope.post(child.id()).orElseThrow() == primed.orElseThrow());
            out.add(primed.orElseThrow().parent().isPresent());
            // a new parent in the request is read again
            system.call(() -> {
                imports.setParent(child.id(), parent.id());
                return null;
            });
            out.add(scope.post(child.id())
                    .flatMap(PostSnapshot::parent)
                    .map(PostId::value)
                    .orElse(0L));
            // and so is a post meta value written in the request (a featured image, an alternative text)
            out.add(scope.post(child.id()).orElseThrow().metaText("colour").orElse(""));
            system.call(() -> postMeta.update(child.id(), "colour", TextNode.valueOf("red")));
            out.add(scope.post(child.id()).orElseThrow().metaText("colour").orElse(""));
            return out;
        });
        assertThat(seen)
                .containsExactly("Child", false, false, true, false, parent.id().value(), "", "red");
    }

    /** One request's steps, each followed by a meeting with the other request. */
    private Seen visit(int visitor, PostId post, CyclicBarrier barrier) throws Exception {
        List<String> ids = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            ids.add(scope.uniqueId("x"));
            meet(barrier);
        }
        List<String> uniqids = new ArrayList<>();
        for (int i = 0; i < 1_000; i++) {
            uniqids.add(scope.uniqid("p"));
        }
        meet(barrier);
        Optional<String> guard = scope.guarded("post-content", "5", () -> {
            meet(barrier);
            Optional<String> nested = scope.guarded("post-content", "5", () -> "nested");
            meet(barrier);
            return nested.isPresent() ? "nested ran" : "outer only";
        });
        ObjectNode state = JsonNodeFactory.instance.objectNode().put("a", visitor);
        scope.interactivity().state("core/x", state);
        meet(barrier);
        String seenState =
                PhpJsonEncode.encode(scope.interactivity().state("core/x", JsonNodeFactory.instance.objectNode()));
        long siteBefore = scope.renderContext().site().value();
        meet(barrier);
        pipeline.doBlocks("", new Visitor(scope.renderContext().site(), 100 + visitor));
        meet(barrier);
        boolean own = scope.renderContext().passwordGiven(PostId.of(100 + visitor));
        boolean other = scope.renderContext().passwordGiven(PostId.of(100 + (3 - visitor)));
        long siteAfter = scope.renderContext().site().value();
        Optional<PostSnapshot> found = scope.post(post);
        meet(barrier);
        boolean cached = found.isPresent() && scope.post(post).get() == found.get();
        return new Seen(ids, uniqids, guard, seenState, siteBefore, own, other, siteAfter, found.isPresent(), cached);
    }

    private static void meet(CyclicBarrier barrier) {
        try {
            barrier.await(30, TimeUnit.SECONDS);
        } catch (Exception e) {
            throw new IllegalStateException("the other request did not arrive", e);
        }
    }

    /** A second site of the network. */
    private SiteId otherSite() throws Exception {
        String domain = "scope-" + UUID.randomUUID() + ".test";
        try (Connection connection = dataSource.getConnection()) {
            try (PreparedStatement insert =
                    connection.prepareStatement("insert into qw_site (domain, path, name) values (?, '/', 'second')")) {
                insert.setString(1, domain);
                insert.executeUpdate();
            }
            try (PreparedStatement select = connection.prepareStatement("select id from qw_site where domain = ?")) {
                select.setString(1, domain);
                try (ResultSet row = select.executeQuery()) {
                    row.next();
                    return SiteId.of(row.getLong(1));
                }
            }
        }
    }
}
