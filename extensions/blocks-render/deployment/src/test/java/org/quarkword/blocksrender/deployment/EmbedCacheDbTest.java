package org.quarkword.blocksrender.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.TextNode;
import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.arc.All;
import io.quarkus.arc.Arc;
import io.quarkus.arc.InstanceHandle;
import io.quarkus.arc.ManagedContext;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Alternative;
import jakarta.inject.Inject;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.core.ContentFilter;
import org.quarkword.core.Filters;
import org.quarkword.core.PostId;
import org.quarkword.core.RenderContext;
import org.quarkword.core.RenderPost;
import org.quarkword.core.SiteId;
import org.quarkword.oembed.OEmbed;
import org.quarkword.persistence.SiteScope;
import org.quarkword.posts.InternalPostMeta;
import org.quarkword.posts.PostChanges;
import org.quarkword.posts.PostMeta;
import org.quarkword.posts.PostSnapshot;
import org.quarkword.posts.Posts;
import org.quarkword.security.SystemIdentity;

/**
 * WordPress's {@code _oembed_*} post-meta cache through the whole {@code the_content} chain on a stored post, on both
 * databases: the first render stores the HTML and its time (CC-G121), later renders ask nothing, a stale entry and a
 * row WordPress wrote (imported content) are used as they are (CC-G151, H6, H7), a URL that gives nothing stores
 * {@code {{unknown}}} without a time (CC-G130), an update of the post keeps the cache (pre-flight F12), and two first
 * renders at once leave one value per key (Review Focus 3). The provider is a stub: no network.
 */
class EmbedCacheDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = BlocksRenderApp.with(EmbedCacheDbTest.class, StubOEmbed.class);

    static final String U = "https://www.youtube.com/watch?v=abc123";
    static final String KEY = "a0e3844a9f56043cf8b99717da5274ec";
    static final String YT = "<iframe title=\"T\" src=\"https://www.youtube.com/embed/abc123\"></iframe>";
    /** The iframe's source: the content tags at priority 12 add loading attributes inside the tag. */
    static final String SRC = "src=\"https://www.youtube.com/embed/abc123\"></iframe>";

    @Inject
    Posts posts;

    @Inject
    PostMeta postMeta;

    @Inject
    InternalPostMeta internal;

    @Inject
    SystemIdentity system;

    @Inject
    SiteScope scopes;

    @Inject
    @DataSource("quarkword")
    AgroalDataSource dataSource;

    @Inject
    StubOEmbed oembed;

    @Inject
    @All
    List<InstanceHandle<ContentFilter>> handles;

    /** A YouTube-only provider that answers {@link #YT}, counting its asks; a barrier makes the asks meet. */
    @Alternative
    @Priority(1)
    @ApplicationScoped
    public static class StubOEmbed extends OEmbed {

        private final List<String> asked = new CopyOnWriteArrayList<>();
        private volatile CyclicBarrier meet;

        /** The asks so far (a method: the injected client proxy has no state of its own). */
        public List<String> asked() {
            return asked;
        }

        public void meet(CyclicBarrier barrier) {
            this.meet = barrier;
        }

        @Override
        public boolean hasProvider(String url) {
            return url.startsWith("https://www.youtube.com/watch");
        }

        @Override
        public Optional<String> html(String url, long width, long height) {
            asked.add(url + "|" + width + "|" + height);
            CyclicBarrier barrier = meet;
            if (barrier != null) {
                try {
                    barrier.await(20, TimeUnit.SECONDS);
                } catch (Exception e) {
                    throw new IllegalStateException(e);
                }
            }
            return hasProvider(url) ? Optional.of(YT) : Optional.empty();
        }
    }

    record Rendering(Optional<RenderPost> post) implements RenderContext {
        @Override
        public SiteId site() {
            return SiteId.of(1);
        }
    }

    private PostSnapshot post(String content) throws Exception {
        return system.call(() -> posts.create(PostChanges.builder()
                .type("post")
                .status("publish")
                .title("Embeds")
                .content(content)
                .build()));
    }

    private String render(PostSnapshot post) throws Exception {
        List<ContentFilter> chain = Filters.ordered(handles);
        Rendering rendering = new Rendering(Optional.of(post.renderPost()));
        return inRequest(() -> Filters.apply(chain, post.content(), (f, v) -> f.apply(v, rendering)));
    }

    private List<JsonNode> meta(PostSnapshot post, String key) throws Exception {
        return inRequest(() -> internal.get(post.id(), key));
    }

    @Test
    void firstRenderStoresAndLaterRendersAskNothing() throws Exception {
        oembed.asked().clear();
        PostSnapshot post = post("[embed]" + U + "[/embed]");
        assertThat(render(post)).contains(SRC);
        assertThat(oembed.asked()).containsExactly(U + "|500|750");
        // CC-G121
        assertThat(meta(post, "_oembed_" + KEY)).containsExactly(TextNode.valueOf(YT));
        List<JsonNode> time = meta(post, "_oembed_time_" + KEY);
        assertThat(time).hasSize(1);
        assertThat(time.get(0).asLong()).isGreaterThan(1_700_000_000L);
        assertThat(render(post)).contains(SRC);
        assertThat(oembed.asked()).hasSize(1);
    }

    @Test
    void updateKeepsTheCache() throws Exception {
        oembed.asked().clear();
        PostSnapshot post = post("[embed]" + U + "[/embed]");
        render(post);
        PostSnapshot updated = system.call(() -> posts.update(
                post.id(),
                PostChanges.builder()
                        .content("Changed\n\n[embed]" + U + "[/embed]")
                        .build()));
        assertThat(render(updated)).startsWith("<p>Changed</p>").contains(SRC);
        assertThat(oembed.asked()).hasSize(1);
    }

    @Test
    void staleAndWordPressWrittenEntriesAreUsed() throws Exception {
        oembed.asked().clear();
        PostSnapshot post = post("[embed]" + U + "[/embed]\n\n[embed width=\"320\" height=\"240\"]" + U + "[/embed]");
        PostId id = post.id();
        // CC-G151: a time of 1 (very stale)
        system.run(() -> {
            postMeta.add(id, "_oembed_" + KEY, TextNode.valueOf("<b>OLD</b>"), false);
            postMeta.add(id, "_oembed_time_" + KEY, TextNode.valueOf("1"), false);
            // the row WordPress writes for the string sizes (an import keeps it): its key is WordPress's md5
            postMeta.add(id, "_oembed_01d9948f4a0c7ae648d910030cc61d6e", TextNode.valueOf("<i>WP</i>"), false);
        });
        assertThat(render(post)).isEqualTo("<p><b>OLD</b></p>\n<p><i>WP</i></p>\n");
        assertThat(oembed.asked()).isEmpty();
    }

    @Test
    void anUnknownUrlStoresUnknownWithoutATime() throws Exception {
        oembed.asked().clear();
        PostSnapshot post = post("https://noembed.example/x");
        assertThat(render(post)).isEqualTo("<p>https://noembed.example/x</p>\n");
        // CC-G130: no provider is asked, {{unknown}} is stored without a time
        assertThat(oembed.asked()).isEmpty();
        assertThat(meta(post, "_oembed_39c88c06d98880054e9e79861812f690"))
                .containsExactly(TextNode.valueOf("{{unknown}}"));
        assertThat(meta(post, "_oembed_time_39c88c06d98880054e9e79861812f690")).isEmpty();
    }

    @Test
    void concurrentFirstRendersStoreOneEntry() throws Exception {
        oembed.asked().clear();
        PostSnapshot post = post("[embed]" + U + "[/embed]");
        oembed.meet(new CyclicBarrier(2));
        try {
            AtomicReference<String> first = new AtomicReference<>();
            AtomicReference<Throwable> failure = new AtomicReference<>();
            Thread other = new Thread(() -> {
                try {
                    first.set(render(post));
                } catch (Throwable t) {
                    failure.set(t);
                }
            });
            other.start();
            String second = render(post);
            other.join();
            assertThat(failure.get()).isNull();
            assertThat(first.get()).contains(SRC);
            assertThat(second).contains(SRC);
        } finally {
            oembed.meet(null);
        }
        assertThat(oembed.asked()).hasSize(2);
        assertThat(meta(post, "_oembed_" + KEY)).containsExactly(TextNode.valueOf(YT));
        assertThat(meta(post, "_oembed_time_" + KEY)).hasSize(1);
    }

    @Test
    void aThousandUnknownUrlsAreStoredInOneRender() throws Exception {
        StringBuilder content = new StringBuilder();
        for (int i = 0; i < 1_000; i++) {
            content.append("https://noembed.example/k").append(i).append('\n');
        }
        PostSnapshot post = post(content.toString());
        long start = System.nanoTime();
        assertThat(render(post)).startsWith("<p>https://noembed.example/k0<br />\n");
        assertThat(TimeUnit.NANOSECONDS.toSeconds(System.nanoTime() - start)).isLessThan(10);
        Map<String, List<JsonNode>> rows = inRequest(() -> internal.withPrefix(post.id(), "_oembed_"));
        assertThat(rows).hasSize(1_000);
        assertThat(rows.values())
                .allSatisfy(values -> assertThat(values).containsExactly(TextNode.valueOf("{{unknown}}")));
    }

    @Test
    void anotherSitesPostReadsEmptyAndTakesNoWrite() throws Exception {
        PostSnapshot post = post("x");
        PostId id = post.id();
        inRequest(() -> {
            internal.update(id, "_oembed_mine", TextNode.valueOf("<b>mine</b>"));
            return null;
        });
        SiteId other = otherSite();
        List<Object> seen = scopes.call(
                other,
                () -> List.of(
                        internal.get(id, "_oembed_mine"),
                        internal.withPrefix(id, "_oembed_"),
                        internal.addUnique(id, "_oembed_theirs", TextNode.valueOf("t"))));
        assertThat(seen).containsExactly(List.of(), Map.of(), false);
        scopes.run(other, () -> {
            internal.update(id, "_oembed_mine", TextNode.valueOf("changed"));
            internal.apply(id, List.of(new InternalPostMeta.Change("_oembed_batch", TextNode.valueOf("b"), false)));
        });
        assertThat(inRequest(() -> internal.withPrefix(id, "_oembed_")))
                .containsExactly(Map.entry("_oembed_mine", List.of(TextNode.valueOf("<b>mine</b>"))));
    }

    /** A second site of the network, inserted as its row alone. */
    private SiteId otherSite() throws Exception {
        String domain = "embeds-" + UUID.randomUUID() + ".test";
        try (Connection connection = dataSource.getConnection()) {
            try (PreparedStatement insert =
                    connection.prepareStatement("insert into qw_site (domain, path, name) values (?, '/', 'embeds')")) {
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

    /** Runs {@code work} on a new thread inside a new request context, as one HTTP request would. */
    private static <T> T inRequest(Supplier<T> work) throws Exception {
        AtomicReference<T> result = new AtomicReference<>();
        AtomicReference<Throwable> failure = new AtomicReference<>();
        Thread thread = new Thread(() -> {
            ManagedContext requestContext = Arc.container().requestContext();
            requestContext.activate();
            try {
                result.set(work.get());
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
