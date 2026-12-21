package org.quarkword.posts.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.Callable;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import org.jboss.logmanager.ExtLogRecord;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.core.PostId;
import org.quarkword.core.PostTypeDefinition;
import org.quarkword.core.SiteId;
import org.quarkword.core.UserId;
import org.quarkword.posts.OEmbedCachePosts;
import org.quarkword.posts.PostQuery;
import org.quarkword.posts.PostSnapshot;
import org.quarkword.posts.PostTypes;
import org.quarkword.posts.Posts;
import org.quarkword.posts.runtime.PostLocks;

/**
 * WordPress's {@code oembed_cache} posts: the post an embed rendered without a post is cached in, as WordPress writes
 * it (published, named by the key, untitled, closed, authored by the user whose render caused it, content stored
 * unfiltered), updated by later HTML and never replaced by {@code {{unknown}}}; one post per key and site under
 * concurrent writers; never listed by queries or searches; kept when its author is deleted; and a write that cannot
 * take the site's lock changes nothing.
 */
class OEmbedCachePostsDbTest {

    static final String LOGGER = "org.quarkword.posts.runtime.JpaOEmbedCachePosts";

    @RegisterExtension
    static final QuarkusExtensionTest app = PostsApp.with(OEmbedCachePostsDbTest.class)
            .overrideConfigKey("quarkus.log.category.\"" + LOGGER + "\".level", "DEBUG");

    /** The cache key of a YouTube watch URL under the default embed sizes. */
    static final String KEY = "a0e3844a9f56043cf8b99717da5274ec";

    /** The YouTube answer the cache holds: 178 characters, an iframe kses would strip for a visitor. */
    static final String YT = "<iframe title=\"My &quot;Video&quot;\" width=\"500\" height=\"281\""
            + " src=\"https://www.youtube.com/embed/abc123?feature=oembed\" frameborder=\"0\" allow=\"autoplay\""
            + " allowfullscreen></iframe>";

    static final String SECOND = "<iframe title=\"Second\" width=\"640\" height=\"360\""
            + " src=\"https://www.youtube.com/embed/abc123?feature=oembed&amp;v=2\" frameborder=\"0\""
            + " allowfullscreen></iframe>";

    @Inject
    @DataSource("quarkword")
    AgroalDataSource dataSource;

    @Inject
    OEmbedCachePosts cache;

    @Inject
    Posts posts;

    @Inject
    PostTypes types;

    @Inject
    PostLocks locks;

    private <T> T visitor(SiteId site, Callable<T> work) throws Exception {
        return Identities.onSite(site, Identities.anonymous(), work);
    }

    private boolean store(SiteId site, String key, String html) throws Exception {
        return visitor(site, () -> cache.store(key, html));
    }

    private boolean storeUnknown(SiteId site, String key) throws Exception {
        return visitor(site, () -> cache.storeUnknown(key));
    }

    private Optional<String> find(SiteId site, String key) throws Exception {
        return visitor(site, () -> cache.find(key));
    }

    /** The site's cache posts whose slug starts with {@code key}. */
    private long count(SiteId site, String key) {
        return Jdbc.count(
                dataSource,
                "select count(*) from qw_post where site_id = ? and type = 'oembed_cache' and slug like ?",
                site.value(),
                key + "%");
    }

    /** The site's one cache post named {@code key}, read as the system. */
    private PostSnapshot stored(SiteId site, String key) throws Exception {
        long id = Jdbc.count(
                dataSource,
                "select id from qw_post where site_id = ? and type = 'oembed_cache' and slug = ?",
                site.value(),
                key);
        return Identities.onSite(site, Identities.system(), () -> posts.find(PostId.of(id)))
                .orElseThrow();
    }

    @Test
    void storesAsWordPress() throws Exception {
        SiteId site = TestData.site(dataSource);
        Instant before = Instant.now().minusSeconds(1);
        assertThat(store(site, KEY, YT)).isTrue();
        Instant after = Instant.now().plusSeconds(1);
        PostSnapshot post = stored(site, KEY);
        assertThat(post.type()).isEqualTo("oembed_cache");
        assertThat(post.status()).isEqualTo("publish");
        assertThat(post.slug()).isEqualTo(KEY);
        assertThat(post.title()).isEmpty();
        assertThat(post.excerpt()).isEmpty();
        assertThat(post.password()).isEmpty();
        assertThat(post.commentStatus()).isEqualTo("closed");
        assertThat(post.pingStatus()).isEqualTo("closed");
        assertThat(post.parent()).isEmpty();
        assertThat(post.menuOrder()).isZero();
        // a visitor's render: no author; the iframe is kept as it is (no kses)
        assertThat(post.author()).isEmpty();
        assertThat(post.content()).isEqualTo(YT).hasSize(178);
        assertThat(post.publishedAt())
                .hasValueSatisfying(date -> assertThat(date).isBetween(before, after));
        assertThat(post.modifiedAt()).isEqualTo(post.publishedAt().orElseThrow());
        assertThat(find(site, KEY)).contains(YT);
        assertThat(count(site, KEY)).isEqualTo(1);

        // an administrator's render: the administrator is the author
        UserId admin = TestData.memberOfMain(dataSource, "administrator");
        SiteId other = TestData.site(dataSource);
        Identities.onSite(other, Identities.user(admin), () -> {
            cache.store(KEY, YT);
            return null;
        });
        assertThat(stored(other, KEY).author()).contains(admin);
    }

    @Test
    void laterHtmlUpdatesTheContentAndModifiedTimeOnly() throws Exception {
        SiteId site = TestData.site(dataSource);
        UserId admin = TestData.memberOfMain(dataSource, "administrator");
        Identities.onSite(site, Identities.user(admin), () -> {
            cache.store(KEY, YT);
            return null;
        });
        PostId id = stored(site, KEY).id();
        Jdbc.update(
                dataSource,
                "update qw_post set published_at = " + TestDb.instant() + ", modified_at = " + TestDb.instant()
                        + " where id = ?",
                TestDb.instantText("2020-01-01T00:00:00Z"),
                TestDb.instantText("2020-01-01T00:00:00Z"),
                id.value());
        Instant before = Instant.now().minusSeconds(1);
        // a visitor's later fetch
        store(site, KEY, SECOND);
        PostSnapshot post = stored(site, KEY);
        assertThat(post.id()).isEqualTo(id);
        assertThat(post.content()).isEqualTo(SECOND).hasSize(155);
        assertThat(post.publishedAt()).contains(Instant.parse("2020-01-01T00:00:00Z"));
        assertThat(post.modifiedAt()).isAfter(before);
        assertThat(post.author()).contains(admin);
        assertThat(post.slug()).isEqualTo(KEY);
        assertThat(count(site, KEY)).isEqualTo(1);
    }

    @Test
    void unknownOnlyWhenAbsent() throws Exception {
        SiteId site = TestData.site(dataSource);
        assertThat(storeUnknown(site, KEY)).isTrue();
        assertThat(find(site, KEY)).contains("{{unknown}}");
        PostSnapshot post = stored(site, KEY);
        assertThat(post.content()).isEqualTo("{{unknown}}");
        assertThat(post.status()).isEqualTo("publish");
        // a second failure changes nothing
        assertThat(storeUnknown(site, KEY)).isFalse();
        assertThat(stored(site, KEY).modifiedAt()).isEqualTo(post.modifiedAt());
        // over HTML, and over content PHP counts as empty, a failure writes nothing
        String other = "b2c800415acab409591ac3518937a43c";
        store(site, other, YT);
        assertThat(storeUnknown(site, other)).isFalse();
        assertThat(find(site, other)).contains(YT);
        Jdbc.update(
                dataSource,
                "update qw_post set content = '' where id = ?",
                stored(site, other).id().value());
        assertThat(storeUnknown(site, other)).isFalse();
        assertThat(find(site, other)).contains("");
        assertThat(count(site, KEY)).isEqualTo(1);
        assertThat(count(site, other)).isEqualTo(1);
    }

    @Test
    void htmlReplacesUnknown() throws Exception {
        SiteId site = TestData.site(dataSource);
        storeUnknown(site, KEY);
        PostId id = stored(site, KEY).id();
        assertThat(store(site, KEY, YT)).isTrue();
        assertThat(find(site, KEY)).contains(YT);
        assertThat(stored(site, KEY).id()).isEqualTo(id);
        assertThat(count(site, KEY)).isEqualTo(1);
    }

    @Test
    void onePostPerKeyAndSite() throws Exception {
        SiteId site = TestData.site(dataSource);
        List<Callable<Object>> writers = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            String html = i % 2 == 0 ? YT : SECOND;
            writers.add(() -> {
                store(site, KEY, html);
                return "stored";
            });
        }
        writers.add(() -> {
            storeUnknown(site, KEY);
            return "stored";
        });
        assertThat(Races.run(writers)).containsOnly("stored");
        assertThat(count(site, KEY)).isEqualTo(1);
        assertThat(find(site, KEY))
                .hasValueSatisfying(content -> assertThat(content).isIn(YT, SECOND, "{{unknown}}"));
        // another site never sees it, and keeps its own
        SiteId other = TestData.site(dataSource);
        assertThat(find(other, KEY)).isEmpty();
        storeUnknown(other, KEY);
        assertThat(find(other, KEY)).contains("{{unknown}}");
        assertThat(count(other, KEY)).isEqualTo(1);
        assertThat(count(site, KEY)).isEqualTo(1);
        assertThat(find(site, KEY)).isNotEqualTo(Optional.of("{{unknown}}")).isPresent();
    }

    @Test
    void registeredWithWordPresssArguments() {
        PostTypeDefinition type = types.find("oembed_cache").orElseThrow();
        assertThat(type.publicly()).isFalse();
        assertThat(type.publiclyQueryable()).isFalse();
        assertThat(type.embeddable()).isFalse();
        assertThat(type.excludeFromSearch()).isTrue();
        assertThat(type.hierarchical()).isFalse();
        assertThat(type.showUi()).isFalse();
        assertThat(type.showInMenu()).isFalse();
        assertThat(type.showInNavMenus()).isFalse();
        assertThat(type.showInAdminBar()).isFalse();
        assertThat(type.capabilityType()).isEqualTo("post");
        assertThat(type.mapMetaCap()).isTrue();
        assertThat(type.queryVar()).isEmpty();
        assertThat(type.rewrite()).isEmpty();
        assertThat(type.hasArchive()).isFalse();
        assertThat(type.showInRest()).isFalse();
        assertThat(type.builtIn()).isTrue();
        assertThat(type.description()).isEmpty();
        assertThat(type.supports()).containsExactly("title", "editor", "autosave");
        assertThat(type.labels())
                .containsExactlyInAnyOrderEntriesOf(Map.ofEntries(
                        Map.entry("name", "oEmbed Responses"),
                        Map.entry("singular_name", "oEmbed Response"),
                        Map.entry("add_new", "Add"),
                        Map.entry("add_new_item", "Add Post"),
                        Map.entry("edit_item", "Edit Post"),
                        Map.entry("new_item", "New Post"),
                        Map.entry("view_item", "View Post"),
                        Map.entry("view_items", "View Posts"),
                        Map.entry("search_items", "Search Posts"),
                        Map.entry("not_found", "No posts found."),
                        Map.entry("not_found_in_trash", "No posts found in Trash."),
                        Map.entry("all_items", "oEmbed Responses"),
                        Map.entry("archives", "oEmbed Responses"),
                        Map.entry("attributes", "Post Attributes"),
                        Map.entry("insert_into_item", "Insert into post"),
                        Map.entry("uploaded_to_this_item", "Uploaded to this post"),
                        Map.entry("featured_image", "Featured image"),
                        Map.entry("set_featured_image", "Set featured image"),
                        Map.entry("remove_featured_image", "Remove featured image"),
                        Map.entry("use_featured_image", "Use as featured image"),
                        Map.entry("filter_items_list", "Filter posts list"),
                        Map.entry("filter_by_date", "Filter by date"),
                        Map.entry("items_list_navigation", "Posts list navigation"),
                        Map.entry("items_list", "Posts list"),
                        Map.entry("item_published", "Post published."),
                        Map.entry("item_published_privately", "Post published privately."),
                        Map.entry("item_reverted_to_draft", "Post reverted to draft."),
                        Map.entry("item_trashed", "Post trashed."),
                        Map.entry("item_scheduled", "Post scheduled."),
                        Map.entry("item_updated", "Post updated."),
                        Map.entry("item_link", "Post Link"),
                        Map.entry("item_link_description", "A link to a post."),
                        Map.entry("menu_name", "oEmbed Responses"),
                        Map.entry("name_admin_bar", "oEmbed Response"),
                        Map.entry("template_name", "Single item: oEmbed Response")));
    }

    @Test
    void neverListed() throws Exception {
        SiteId site = TestData.site(dataSource);
        store(site, KEY, YT);
        assertThat(types.searchable()).doesNotContain("oembed_cache");
        // a query for any type, a search (its content says youtube), and a query by its name without a type
        List<PostSnapshot> any = visitor(
                site,
                () -> posts.query(PostQuery.builder().types("any").perPage(-1).build())
                        .posts());
        List<PostSnapshot> search = visitor(
                site,
                () -> posts.query(PostQuery.builder()
                                .search("youtube")
                                .perPage(-1)
                                .build())
                        .posts());
        List<PostSnapshot> searchAny = visitor(
                site,
                () -> posts.query(PostQuery.builder()
                                .types("any")
                                .search("youtube")
                                .perPage(-1)
                                .build())
                        .posts());
        List<PostSnapshot> named = visitor(
                site,
                () -> posts.query(PostQuery.builder().name(KEY).perPage(-1).build())
                        .posts());
        assertThat(any).extracting(PostSnapshot::type).doesNotContain("oembed_cache");
        assertThat(search).isEmpty();
        assertThat(searchAny).isEmpty();
        assertThat(named).isEmpty();
    }

    @Test
    void aFailedWriteChangesNothing() throws Exception {
        SiteId site = TestData.site(dataSource);
        SiteId other = TestData.site(dataSource);
        store(site, KEY, YT);
        List<LogRecord> records = new CopyOnWriteArrayList<>();
        Handler handler = new Handler() {
            @Override
            public void publish(LogRecord record) {
                records.add(record);
            }

            @Override
            public void flush() {}

            @Override
            public void close() {}
        };
        Logger logger = Logger.getLogger(LOGGER);
        logger.addHandler(handler);
        try {
            // a write from a scope its site's lock holder waits for: the lock is refused at once
            Optional<String> seen = Identities.onSite(site, Identities.system(), () -> {
                locks.lock(site);
                return Identities.onSite(
                        other,
                        Identities.system(),
                        () -> visitor(site, () -> {
                            assertThat(cache.store(KEY, SECOND)).isFalse();
                            assertThat(cache.storeUnknown("b2c800415acab409591ac3518937a43c"))
                                    .isFalse();
                            return cache.find(KEY);
                        }));
            });
            assertThat(seen).contains(YT);
        } finally {
            logger.removeHandler(handler);
        }
        assertThat(find(site, KEY)).contains(YT);
        assertThat(count(site, "b2c800415acab409591ac3518937a43c")).isZero();
        // each refused write is logged at debug, naming its key
        assertThat(records)
                .filteredOn(record -> record.getLevel().intValue() <= Level.FINE.intValue())
                .extracting(
                        record -> record instanceof ExtLogRecord ext ? ext.getFormattedMessage() : record.getMessage())
                .containsExactly(
                        "the oEmbed cache post " + KEY + " not written: the posts of site " + site.value()
                                + " are locked by a transaction that waits for this change: change the posts of one"
                                + " site in one transaction at a time",
                        "the oEmbed cache post b2c800415acab409591ac3518937a43c not written: the posts of site "
                                + site.value() + " are locked by a transaction that waits for this change: change the"
                                + " posts of one site in one transaction at a time");
    }

    @Test
    void keysThatNameNoPostAreNeverFoundOrWritten() throws Exception {
        SiteId site = TestData.site(dataSource);
        String tooLong = "a".repeat(201);
        for (String key : List.of("", "A0E3", "a b", "../x", "%41", "\u00e9", tooLong)) {
            assertThat(store(site, key, YT)).as(key).isFalse();
            assertThat(storeUnknown(site, key)).as(key).isFalse();
            assertThat(find(site, key)).as(key).isEmpty();
        }
        assertThat(Jdbc.count(
                        dataSource,
                        "select count(*) from qw_post where site_id = ? and type = 'oembed_cache'",
                        site.value()))
                .isZero();
        // the longest key is kept as it is
        String longest = "a".repeat(200);
        store(site, longest, YT);
        assertThat(find(site, longest)).contains(YT);
    }

    @Test
    void anUnpublishedPostNamedByTheKeyTakesNoWrite() throws Exception {
        for (String status : List.of("draft", "private", "pending")) {
            SiteId site = TestData.site(dataSource);
            TestData.post(dataSource, site, "oembed_cache", status, KEY, "");
            // never found, and neither HTML nor a failure adds a numbered post beside it
            assertThat(find(site, KEY)).as(status).isEmpty();
            assertThat(store(site, KEY, YT)).as(status).isFalse();
            assertThat(storeUnknown(site, KEY)).as(status).isFalse();
            assertThat(store(site, KEY, SECOND)).as(status).isFalse();
            assertThat(find(site, KEY)).as(status).isEmpty();
            assertThat(count(site, KEY)).as(status).isEqualTo(1);
        }
    }

    @Test
    void userDeletionAsWordPress() throws Exception {
        SiteId site = TestData.site(dataSource);
        UserId admin = TestData.profile(dataSource, "administrator");
        Identities.onSite(site, Identities.user(admin), () -> {
            cache.store(KEY, YT);
            return null;
        });
        assertThat(stored(site, KEY).author()).contains(admin);
        Jdbc.update(dataSource, "delete from qw_user_profile where id = ?", admin.value());
        // the cache post is not deleted with its author: it stays, published, and still answers
        PostSnapshot post = stored(site, KEY);
        assertThat(post.status()).isEqualTo("publish");
        assertThat(post.author()).isEmpty();
        assertThat(find(site, KEY)).contains(YT);
        assertThat(count(site, KEY)).isEqualTo(1);
    }
}
