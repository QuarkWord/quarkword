package org.quarkword.blocksrender.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.arc.All;
import io.quarkus.arc.InstanceHandle;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Alternative;
import jakarta.inject.Inject;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.core.ContentFilter;
import org.quarkword.core.Filters;
import org.quarkword.core.RenderContext;
import org.quarkword.core.RenderPost;
import org.quarkword.core.SiteId;
import org.quarkword.oembed.OEmbed;
import org.quarkword.persistence.SiteScope;
import org.quarkword.persistence.SiteScopedNativeSql;
import org.quarkword.posts.runtime.PostLocks;

/**
 * WordPress's cache for an embed rendered without a post, through the whole {@code the_content} chain on both
 * databases: the answer is kept in the site's {@code oembed_cache} post named by the cache key, later renders ask
 * nothing, a URL that gives nothing keeps {@code {{unknown}}} and its fallback, an empty cache post counts as none, a
 * write that cannot take the site's lock still renders the page, two first renders at once leave one post, and
 * another site keeps its own. The provider is a stub: no network. The posts are read and changed with plain SQL naming
 * their site.
 */
@SiteScopedNativeSql
class EmbedWithoutPostDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = BlocksRenderApp.with(EmbedWithoutPostDbTest.class, StubOEmbed.class);

    static final String U = "https://www.youtube.com/watch?v=abc123";

    /** The cache key of {@link #U} under the default embed sizes. */
    static final String KEY = "a0e3844a9f56043cf8b99717da5274ec";

    /** YouTube's answer after the title filter: 178 characters. */
    static final String YT = "<iframe title=\"My &quot;Video&quot;\" width=\"500\" height=\"281\""
            + " src=\"https://www.youtube.com/embed/abc123?feature=oembed\" frameborder=\"0\" allow=\"autoplay\""
            + " allowfullscreen></iframe>";

    /** The iframe's source: the content tags at priority 12 add loading attributes inside the tag. */
    static final String SRC = "src=\"https://www.youtube.com/embed/abc123?feature=oembed\" frameborder=\"0\""
            + " allow=\"autoplay\" allowfullscreen></iframe>";

    static final String FALLBACK = "<p><a href=\"" + U + "\">" + U + "</a></p>\n";

    @Inject
    SiteScope scopes;

    @Inject
    PostLocks locks;

    @Inject
    @DataSource("quarkword")
    AgroalDataSource dataSource;

    @Inject
    StubOEmbed oembed;

    @Inject
    @All
    List<InstanceHandle<ContentFilter>> handles;

    /** A YouTube-only provider that answers {@link #YT}, or nothing while failing, counting its asks. */
    @Alternative
    @Priority(1)
    @ApplicationScoped
    public static class StubOEmbed extends OEmbed {

        private final List<String> asked = new CopyOnWriteArrayList<>();
        private volatile CyclicBarrier meet;
        private volatile boolean failing;

        /** The asks so far (a method: the injected client proxy has no state of its own). */
        public List<String> asked() {
            return asked;
        }

        public void meet(CyclicBarrier barrier) {
            this.meet = barrier;
        }

        public void failing(boolean value) {
            this.failing = value;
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
            return hasProvider(url) && !failing ? Optional.of(YT) : Optional.empty();
        }
    }

    /** A render without a post, for {@code site}. */
    record Rendering(SiteId site) implements RenderContext {
        @Override
        public Optional<RenderPost> post() {
            return Optional.empty();
        }
    }

    /** The content chain over {@code content} without a post, bound to {@code site} as one request would be. */
    private String render(SiteId site, String content) throws Exception {
        List<ContentFilter> chain = Filters.ordered(handles);
        return scopes.call(site, () -> Filters.apply(chain, content, (f, v) -> f.apply(v, new Rendering(site))));
    }

    /** The contents of the site's {@code oembed_cache} posts whose slug starts with {@code key}, by id. */
    private List<String> cachePosts(SiteId site, String key) throws Exception {
        List<String> contents = new ArrayList<>();
        try (Connection connection = dataSource.getConnection();
                PreparedStatement select = connection.prepareStatement("select slug, status, content from qw_post"
                        + " where site_id = ? and type = 'oembed_cache' and slug like ? order by id")) {
            select.setLong(1, site.value());
            select.setString(2, key + "%");
            try (ResultSet rows = select.executeQuery()) {
                while (rows.next()) {
                    contents.add(rows.getString(1) + " " + rows.getString(2) + " " + rows.getString(3));
                }
            }
        }
        return contents;
    }

    private void setContent(SiteId site, String key, String content) throws Exception {
        try (Connection connection = dataSource.getConnection();
                PreparedStatement update = connection.prepareStatement(
                        "update qw_post set content = ? where site_id = ? and type = 'oembed_cache' and slug = ?")) {
            update.setString(1, content);
            update.setLong(2, site.value());
            update.setString(3, key);
            assertThat(update.executeUpdate()).isEqualTo(1);
        }
    }

    @Test
    void cachesAsWordPress() throws Exception {
        SiteId site = newSite();
        oembed.asked().clear();
        // the first render asks and keeps the answer in the post named by the key, which its next use finds
        assertThat(render(site, "[embed]" + U + "[/embed]\n\n" + U)).contains(SRC);
        assertThat(oembed.asked()).containsExactly(U + "|500|750");
        assertThat(cachePosts(site, KEY)).containsExactly(KEY + " publish " + YT);
        assertThat(cachePosts(site, KEY).get(0)).hasSize(KEY.length() + " publish ".length() + 178);
        // a second render, as [embed] or autoembed, answers from it with no exchange
        assertThat(render(site, "[embed]" + U + "[/embed]")).contains(SRC);
        assertThat(render(site, U)).contains(SRC);
        assertThat(oembed.asked()).hasSize(1);
        assertThat(cachePosts(site, KEY)).hasSize(1);
    }

    @Test
    void aFailureKeepsUnknownAndItsFallback() throws Exception {
        SiteId site = newSite();
        oembed.asked().clear();
        oembed.failing(true);
        try {
            assertThat(render(site, "[embed]" + U + "[/embed]")).isEqualTo(FALLBACK);
        } finally {
            oembed.failing(false);
        }
        assertThat(oembed.asked()).hasSize(1);
        assertThat(cachePosts(site, KEY)).containsExactly(KEY + " publish {{unknown}}");
        // a stored {{unknown}} gives the fallback with no exchange, though the provider would answer now
        assertThat(render(site, "[embed]" + U + "[/embed]")).isEqualTo(FALLBACK);
        assertThat(render(site, U)).isEqualTo("<p>" + U + "</p>\n");
        assertThat(oembed.asked()).hasSize(1);
        assertThat(cachePosts(site, KEY)).containsExactly(KEY + " publish {{unknown}}");
    }

    @Test
    void anEmptyCachePostCountsAsNone() throws Exception {
        SiteId site = newSite();
        oembed.asked().clear();
        render(site, "[embed]" + U + "[/embed]");
        setContent(site, KEY, "");
        // asked again: the HTML goes into the same post
        assertThat(render(site, "[embed]" + U + "[/embed]")).contains(SRC);
        assertThat(oembed.asked()).hasSize(2);
        assertThat(cachePosts(site, KEY)).containsExactly(KEY + " publish " + YT);
        // "0" is empty to PHP too; a failure over it writes nothing
        setContent(site, KEY, "0");
        oembed.failing(true);
        try {
            assertThat(render(site, "[embed]" + U + "[/embed]")).isEqualTo(FALLBACK);
        } finally {
            oembed.failing(false);
        }
        assertThat(oembed.asked()).hasSize(3);
        assertThat(cachePosts(site, KEY)).containsExactly(KEY + " publish 0");
    }

    @Test
    void aFailedWriteStillRendersThePage() throws Exception {
        SiteId site = newSite();
        SiteId other = newSite();
        oembed.asked().clear();
        // a render from a scope its site's lock holder waits for: the cache write is refused at once
        String page = scopes.call(site, () -> {
            locks.lock(site);
            return scopes.call(other, () -> render(site, "[embed]" + U + "[/embed]"));
        });
        assertThat(page).contains(SRC);
        assertThat(oembed.asked()).hasSize(1);
        assertThat(cachePosts(site, KEY)).isEmpty();
        // the next render asks again and keeps it
        assertThat(render(site, "[embed]" + U + "[/embed]")).contains(SRC);
        assertThat(oembed.asked()).hasSize(2);
        assertThat(cachePosts(site, KEY)).containsExactly(KEY + " publish " + YT);
    }

    @Test
    void concurrentFirstRendersLeaveOnePost() throws Exception {
        SiteId site = newSite();
        oembed.asked().clear();
        oembed.meet(new CyclicBarrier(2));
        try {
            AtomicReference<String> first = new AtomicReference<>();
            AtomicReference<Throwable> failure = new AtomicReference<>();
            Thread thread = new Thread(() -> {
                try {
                    first.set(render(site, "[embed]" + U + "[/embed]"));
                } catch (Throwable t) {
                    failure.set(t);
                }
            });
            thread.start();
            String second = render(site, U);
            thread.join();
            assertThat(failure.get()).isNull();
            assertThat(first.get()).contains(SRC);
            assertThat(second).contains(SRC);
        } finally {
            oembed.meet(null);
        }
        assertThat(oembed.asked()).hasSize(2);
        assertThat(cachePosts(site, KEY)).containsExactly(KEY + " publish " + YT);
    }

    @Test
    void eachSiteKeepsItsOwn() throws Exception {
        SiteId site = newSite();
        SiteId other = newSite();
        oembed.asked().clear();
        oembed.failing(true);
        try {
            render(site, "[embed]" + U + "[/embed]");
        } finally {
            oembed.failing(false);
        }
        // the other site's render does not see the first site's {{unknown}}
        assertThat(render(other, "[embed]" + U + "[/embed]")).contains(SRC);
        assertThat(oembed.asked()).hasSize(2);
        assertThat(cachePosts(site, KEY)).containsExactly(KEY + " publish {{unknown}}");
        assertThat(cachePosts(other, KEY)).containsExactly(KEY + " publish " + YT);
    }

    @Test
    void aDraftNamedByTheKeyTakesNoCachePost() throws Exception {
        SiteId site = newSite();
        render(site, "[embed]" + U + "[/embed]");
        try (Connection connection = dataSource.getConnection();
                PreparedStatement update = connection.prepareStatement(
                        "update qw_post set status = 'draft' where site_id = ? and type = 'oembed_cache' and slug = ?")) {
            update.setLong(1, site.value());
            update.setString(2, KEY);
            assertThat(update.executeUpdate()).isEqualTo(1);
        }
        oembed.asked().clear();
        // each render asks (a draft is no cache) and renders the answer, and no post is added beside the draft
        assertThat(render(site, "[embed]" + U + "[/embed]")).contains(SRC);
        assertThat(render(site, U)).contains(SRC);
        assertThat(oembed.asked()).hasSize(2);
        // inside one render too: the write wrote nothing, so the next use looks the post up again and asks again
        assertThat(render(site, "[embed]" + U + "[/embed]\n\n" + U)).contains(SRC);
        assertThat(oembed.asked()).hasSize(4);
        assertThat(cachePosts(site, KEY)).containsExactly(KEY + " draft " + YT);
    }

    /** A second site of the network, inserted as its row alone. */
    private SiteId newSite() throws Exception {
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
}
