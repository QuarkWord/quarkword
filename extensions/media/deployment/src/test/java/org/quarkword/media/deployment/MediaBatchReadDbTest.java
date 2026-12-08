package org.quarkword.media.deployment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.hibernate.orm.PersistenceUnit;
import io.quarkus.security.identity.SecurityIdentity;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.core.PostId;
import org.quarkword.core.SiteFeatureDisabledException;
import org.quarkword.core.SiteId;
import org.quarkword.core.UserId;
import org.quarkword.media.Media;
import org.quarkword.media.MediaSnapshot;
import org.quarkword.media.Upload;
import org.quarkword.posts.PostChanges;
import org.quarkword.posts.Posts;
import org.quarkword.testing.wprestparity.MediaFixtures;

/**
 * The batch read of attachments: as WordPress primes its post cache for several ids, one query reads the posts and one
 * their media rows, whatever the number of ids up to a thousand (the request's own reads of its site and options
 * aside), and two each from 1,001 ids on; the attachments come in the order asked, each once, without the ids that are
 * no attachment of the site; no capability is checked.
 */
class MediaBatchReadDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app =
            MediaApp.withoutStorage(MediaBatchReadDbTest.class, TestStorage.class, TestMultisiteMode.class);

    @Inject
    @DataSource("quarkword")
    AgroalDataSource dataSource;

    @Inject
    @PersistenceUnit("quarkword")
    SessionFactory sessions;

    @Inject
    Media media;

    @Inject
    Posts posts;

    @Inject
    TestStorage storage;

    @Inject
    TestClock clock;

    SiteId site;
    UserId bob;

    @BeforeEach
    void setUp() {
        clock.set(Instant.parse("2026-11-05T10:00:00Z"));
        storage.clear();
        site = TestData.siteIn(dataSource, "UTC");
        bob = TestData.profile(dataSource, "editor");
        TestData.member(dataSource, site, bob, "[\"editor\"]");
    }

    @Test
    void readsTheListedAttachmentsInTheirOrderInTwoStatements() throws Exception {
        PostId a = stored(site, "a.pdf", "inherit");
        PostId b = stored(site, "b.pdf", "private");
        PostId page = on(
                        site,
                        Identities.user(bob),
                        () -> posts.create(PostChanges.builder()
                                .type("page")
                                .title("A page")
                                .status("publish")
                                .build()))
                .id();
        PostId rowless = on(
                        site,
                        Identities.user(bob),
                        () -> posts.create(PostChanges.builder()
                                .type("attachment")
                                .status("inherit")
                                .title("no file")
                                .build()))
                .id();
        SiteId other = TestData.siteIn(dataSource, "UTC");
        TestData.member(dataSource, other, bob, "[\"editor\"]");
        PostId elsewhere = stored(other, "c.pdf", "inherit");
        PostId missing = PostId.of(Long.MAX_VALUE);

        Statistics statistics = statistics();
        on(site, Identities.anonymous(), () -> media.read(List.of(a)));
        long one = statistics.getPrepareStatementCount();
        statistics.clear();
        List<MediaSnapshot> read = on(site, Identities.anonymous(), () -> media.read(List.of(b, missing, a)));
        // one read of the posts and one of their media rows; the rest is the request's own (its site and options)
        assertThat(rowReads(statistics)).as(executed(statistics)).isEqualTo(2);
        assertThat(statistics.getPrepareStatementCount()).isEqualTo(one);
        assertThat(ids(read)).containsExactly(b, a);
        // each one as the single read gives it, the private one too
        assertThat(read)
                .containsExactly(
                        on(site, Identities.anonymous(), () -> media.read(b)).orElseThrow(),
                        on(site, Identities.anonymous(), () -> media.read(a)).orElseThrow());

        // a repeated id once, at its first place; a page, an attachment without a media row and another site's
        // attachment are none
        assertThat(ids(on(site, Identities.anonymous(), () -> media.read(List.of(a, page, rowless, elsewhere, b, a)))))
                .containsExactly(a, b);

        statistics.clear();
        assertThat(on(site, Identities.anonymous(), () -> media.read(List.of())))
                .isEmpty();
        assertThat(rowReads(statistics)).isZero();
    }

    @Test
    void fiftyAttachmentsTakeTwoStatements() throws Exception {
        List<PostId> ids = new ArrayList<>();
        for (int i = 0; i < 50; i++) {
            ids.add(stored(site, "f" + i + ".pdf", "inherit"));
        }
        List<PostId> reversed = ids.reversed();
        Statistics statistics = statistics();
        on(site, Identities.anonymous(), () -> media.read(List.of(ids.get(0))));
        long one = statistics.getPrepareStatementCount();
        statistics.clear();
        List<MediaSnapshot> read = on(site, Identities.anonymous(), () -> media.read(reversed));
        assertThat(rowReads(statistics)).as(executed(statistics)).isEqualTo(2);
        assertThat(statistics.getPrepareStatementCount()).isEqualTo(one);
        assertThat(ids(read)).containsExactlyElementsOf(reversed);
    }

    @Test
    void aLongListIsReadAThousandIdsAtATime() throws Exception {
        PostId first = stored(site, "first.pdf", "inherit");
        PostId last = stored(site, "last.pdf", "inherit");
        // 40,000 ids, beyond PostgreSQL's 32,767 binds in one statement: 40 queries of posts, and one of media rows
        // for the two that exist
        List<PostId> ids = new ArrayList<>();
        ids.add(last);
        for (long id = 1; ids.size() < 39_999; id++) {
            if (id != first.value() && id != last.value()) {
                ids.add(PostId.of(Long.MAX_VALUE - id));
            }
        }
        ids.add(first);
        Statistics statistics = statistics();
        long started = System.nanoTime();
        List<MediaSnapshot> read = on(site, Identities.anonymous(), () -> media.read(ids));
        assertThat(System.nanoTime() - started).isLessThan(10_000_000_000L);
        assertThat(rowReads(statistics)).as(executed(statistics)).isEqualTo(41);
        assertThat(ids(read)).containsExactly(last, first);
    }

    @Test
    void aThousandAndOneAttachmentsAreReadInTwoChunks() throws Exception {
        List<PostId> ids = new ArrayList<>();
        for (int i = 0; i < 1001; i++) {
            ids.add(stored(site, "k" + i + ".pdf", "inherit"));
        }
        List<PostId> reversed = ids.reversed();
        Statistics statistics = statistics();
        List<MediaSnapshot> read = on(site, Identities.anonymous(), () -> media.read(reversed));
        // two reads of posts and two of media rows: a thousand ids, then the last one
        assertThat(rowReads(statistics)).as(executed(statistics)).isEqualTo(4);
        assertThat(ids(read)).containsExactlyElementsOf(reversed);
    }

    @Test
    void theBatchReadFollowsTheMediaFeature() throws Exception {
        PostId a = stored(site, "a.pdf", "inherit");
        TestData.siteOption(dataSource, site, "qw_features", "{\"media\": false}");
        assertThatThrownBy(() -> on(site, Identities.anonymous(), () -> media.read(List.of(a))))
                .isInstanceOfSatisfying(
                        SiteFeatureDisabledException.class,
                        refusal -> assertThat(refusal.key()).isEqualTo("media"));
    }

    /** The persistence unit's statistics, switched on and cleared. */
    private Statistics statistics() {
        Statistics statistics = sessions.getStatistics();
        statistics.setStatisticsEnabled(true);
        statistics.clear();
        return statistics;
    }

    /** The executions of reads of post rows and media rows. */
    private static long rowReads(Statistics statistics) {
        long count = 0;
        for (String query : statistics.getQueries()) {
            if (query.contains("PostEntity") || query.contains("MediaEntity")) {
                count += statistics.getQueryStatistics(query).getExecutionCount();
            }
        }
        return count;
    }

    /** The queries the statistics saw, with their executions. */
    private static String executed(Statistics statistics) {
        StringBuilder out = new StringBuilder();
        for (String query : statistics.getQueries()) {
            out.append(statistics.getQueryStatistics(query).getExecutionCount())
                    .append(" x ")
                    .append(query)
                    .append('\n');
        }
        return out.toString();
    }

    private static List<PostId> ids(List<MediaSnapshot> snapshots) {
        return snapshots.stream().map(snapshot -> snapshot.post().id()).toList();
    }

    private PostId stored(SiteId on, String name, String status) throws Exception {
        return on(
                        on,
                        Identities.user(bob),
                        () -> media.store(upload(name).status(status).build()))
                .post()
                .id();
    }

    private static Upload.Builder upload(String name) {
        try {
            Path dir = Files.createDirectories(Path.of("target", "media-batch-read"));
            return Upload.builder(
                            name, Files.write(dir.resolve(UUID.randomUUID().toString()), MediaFixtures.pdf()))
                    .declaredType("application/pdf");
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
    }

    private <T> T on(SiteId on, SecurityIdentity identity, Callable<T> work) throws Exception {
        return Identities.onSite(on, identity, work);
    }
}
