package org.quarkword.posts.deployment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.security.ForbiddenException;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.core.PostId;
import org.quarkword.core.SiteId;
import org.quarkword.core.UserId;
import org.quarkword.posts.PostChanges;
import org.quarkword.posts.PostSnapshot;
import org.quarkword.posts.Posts;

/**
 * A kept id: a new post takes the id it is given when no post of the network has it, and otherwise a new one. An
 * ordinary save that runs while kept ids are inserted never meets a duplicate key.
 */
class ImportIdDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = PostsApp.with(ImportIdDbTest.class);

    @Inject
    @DataSource("quarkword")
    AgroalDataSource dataSource;

    @Inject
    Posts posts;

    SiteId site;
    SiteId other;

    @BeforeEach
    void setUp() {
        site = TestData.site(dataSource);
        other = TestData.site(dataSource);
    }

    private long maxId() {
        return Jdbc.count(dataSource, "select coalesce(max(id), 0) from qw_post");
    }

    /** The id an ordinary save gets now: the identity's last value, which may be above the largest stored id. */
    private long lastDrawn() throws Exception {
        return create(other, plain("Last drawn")).id().value();
    }

    private PostSnapshot create(SiteId on, PostChanges changes) throws Exception {
        return Identities.onSite(on, Identities.system(), () -> posts.create(changes));
    }

    private static PostChanges kept(long id) {
        return PostChanges.builder()
                .title("Kept " + id)
                .status("publish")
                .importId(id)
                .build();
    }

    private static PostChanges plain(String title) {
        return PostChanges.builder().title(title).status("publish").build();
    }

    @Test
    void freeIdIsKept() throws Exception {
        long free = maxId() + 100;
        PostSnapshot post = create(site, kept(free));
        assertThat(post.id()).isEqualTo(PostId.of(free));
        assertThat(post.slug()).isEqualTo("kept-" + free);
        assertThat(Jdbc.count(dataSource, "select site_id from qw_post where id = ?", free))
                .isEqualTo(site.value());
    }

    @Test
    void takenIdGetsANewOne() throws Exception {
        // the id is taken on another site of the network: ids are unique network-wide
        PostId taken = TestData.post(dataSource, other, "post", "publish", "elsewhere", "Elsewhere");
        long max = maxId();
        PostSnapshot post = create(site, kept(taken.value()));
        assertThat(post.id()).isNotEqualTo(taken);
        assertThat(post.id().value()).isGreaterThan(max);
        assertThat(Jdbc.count(dataSource, "select site_id from qw_post where id = ?", taken.value()))
                .isEqualTo(other.value());
    }

    @Test
    void takenIdOnTheSameSiteGetsANewOne() throws Exception {
        PostSnapshot first = create(site, plain("First"));
        PostSnapshot second = create(site, kept(first.id().value()));
        assertThat(second.id()).isNotEqualTo(first.id());
        assertThat(second.title()).isEqualTo("Kept " + first.id().value());
    }

    @Test
    void ordinaryInsertAfterAnExplicitHighIdDoesNotCollide() throws Exception {
        long high = lastDrawn() + 5000;
        assertThat(create(site, kept(high)).id()).isEqualTo(PostId.of(high));
        assertThat(create(site, plain("After")).id()).isEqualTo(PostId.of(high + 1));
        assertThat(create(other, plain("Elsewhere")).id()).isEqualTo(PostId.of(high + 2));
    }

    @Test
    void ordinaryInsertAfterAnExplicitCloseIdDoesNotCollide() throws Exception {
        // a small step past the identity is taken one value at a time, a large one at once: both are covered
        long close = lastDrawn() + 3;
        assertThat(create(site, kept(close)).id()).isEqualTo(PostId.of(close));
        assertThat(create(other, plain("After")).id()).isEqualTo(PostId.of(close + 1));
    }

    @Test
    void anIdBelowTheIdentityThatIsFreeIsKept() throws Exception {
        PostSnapshot gone = create(site, plain("Gone"));
        Jdbc.update(dataSource, "delete from qw_post where id = ?", gone.id().value());
        PostSnapshot later = create(site, plain("Later"));
        assertThat(create(other, kept(gone.id().value())).id()).isEqualTo(gone.id());
        // the identity is not moved back
        assertThat(create(site, plain("Next")).id().value())
                .isGreaterThan(later.id().value());
    }

    @Test
    void anIdAboveTheLargestKeptIdIsNotKept() throws Exception {
        // the default largest kept id is 2147483647: one imported item cannot move the network's identity further
        PostSnapshot post = create(site, kept(2_147_483_648L));
        assertThat(post.id().value()).isLessThan(2_147_483_648L);
        assertThat(create(site, plain("Next")).id().value()).isEqualTo(post.id().value() + 1);
    }

    @Test
    void anIdIsPositive() {
        assertThatThrownBy(() -> PostChanges.builder().importId(0)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> PostChanges.builder().importId(-4)).isInstanceOf(IllegalArgumentException.class);
        assertThat(kept(7).toBuilder().build().importId()).hasValue(7);
        assertThat(PostChanges.none().importId()).isEmpty();
    }

    @Test
    void anUpdateIgnoresTheId() throws Exception {
        PostSnapshot post = create(site, plain("Before"));
        long free = maxId() + 50;
        PostSnapshot updated = Identities.onSite(
                site,
                Identities.system(),
                () -> posts.update(
                        post.id(),
                        PostChanges.builder().title("After").importId(free).build()));
        assertThat(updated.id()).isEqualTo(post.id());
        assertThat(Jdbc.count(dataSource, "select count(*) from qw_post where id = ?", free))
                .isZero();
    }

    @Test
    void keepingAnIdNeedsTheImportCapability() throws Exception {
        UserId editor = TestData.memberOfMain(dataSource, "editor");
        long free = maxId() + 10;
        assertThatThrownBy(
                        () -> Identities.onSite(TestData.MAIN, Identities.user(editor), () -> posts.create(kept(free))))
                .isInstanceOf(ForbiddenException.class)
                .hasMessageContaining("import");
        // without a kept id the same save is allowed
        assertThat(Identities.onSite(TestData.MAIN, Identities.user(editor), () -> posts.create(plain("Allowed")))
                        .id())
                .isNotEqualTo(PostId.of(free));
        UserId admin = TestData.memberOfMain(dataSource, "administrator");
        PostSnapshot post =
                Identities.onSite(TestData.MAIN, Identities.user(admin), () -> posts.create(kept(free + 1)));
        assertThat(post.id()).isEqualTo(PostId.of(free + 1));
    }

    @Test
    void explicitIdDrawnByAnUncommittedInsertTakesANewId() throws Exception {
        // an ordinary save of another site drew the id and has not committed. On PostgreSQL the kept-id insert waits
        // for it, then finds the id taken; on MySQL it sees the id held at once and does not wait. Either way the
        // post takes a new id in the same transaction
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            CompletableFuture<PostId> drawn = new CompletableFuture<>();
            CountDownLatch release = new CountDownLatch(1);
            Future<PostSnapshot> holder = pool.submit(() -> Identities.onSite(other, Identities.system(), () -> {
                PostSnapshot post = posts.create(plain("Holder"));
                drawn.complete(post.id());
                assertThat(release.await(60, TimeUnit.SECONDS)).isTrue();
                return post;
            }));
            PostId id = drawn.get(60, TimeUnit.SECONDS);
            Future<PostSnapshot> importer = pool.submit(() -> create(site, kept(id.value())));
            if (TestDb.kind().equals("postgresql")) {
                assertThat(waitsForATransaction())
                        .as("the kept-id insert waited for the uncommitted row")
                        .isTrue();
            } else {
                PostSnapshot early = importer.get(20, TimeUnit.SECONDS);
                assertThat(early.id()).isNotEqualTo(id);
                assertThat(holder.isDone()).as("the holder is still open").isFalse();
            }
            release.countDown();
            PostSnapshot held = holder.get(60, TimeUnit.SECONDS);
            PostSnapshot imported = importer.get(60, TimeUnit.SECONDS);
            assertThat(held.id()).isEqualTo(id);
            assertThat(imported.id()).isNotEqualTo(id);
            assertThat(Jdbc.count(
                            dataSource,
                            "select site_id from qw_post where id = ?",
                            imported.id().value()))
                    .isEqualTo(site.value());
            assertThat(Jdbc.count(dataSource, "select site_id from qw_post where id = ?", id.value()))
                    .isEqualTo(other.value());
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void aKeptIdInsertNeverLocksAnotherSitesNewPost() throws Exception {
        // the import's transaction stays open after it found the id taken by another site's new post: that post's
        // editor still saves it at once
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            CompletableFuture<PostId> drawn = new CompletableFuture<>();
            CountDownLatch releaseHolder = new CountDownLatch(1);
            CompletableFuture<PostSnapshot> imported = new CompletableFuture<>();
            CountDownLatch releaseImport = new CountDownLatch(1);
            Future<PostSnapshot> holder = pool.submit(() -> Identities.onSite(other, Identities.system(), () -> {
                PostSnapshot post = posts.create(plain("Editor's"));
                drawn.complete(post.id());
                assertThat(releaseHolder.await(60, TimeUnit.SECONDS)).isTrue();
                return post;
            }));
            PostId id = drawn.get(60, TimeUnit.SECONDS);
            Future<PostSnapshot> importer = pool.submit(() -> Identities.onSite(site, Identities.system(), () -> {
                PostSnapshot post = posts.create(kept(id.value()));
                imported.complete(post);
                assertThat(releaseImport.await(60, TimeUnit.SECONDS)).isTrue();
                return post;
            }));
            if (TestDb.kind().equals("postgresql")) {
                assertThat(waitsForATransaction()).isTrue();
            }
            releaseHolder.countDown();
            holder.get(60, TimeUnit.SECONDS);
            assertThat(imported.get(60, TimeUnit.SECONDS).id()).isNotEqualTo(id);
            // the import has not committed; the editor's update must not wait for it
            Future<PostSnapshot> edit = pool.submit(() -> Identities.onSite(
                    other,
                    Identities.system(),
                    () -> posts.update(id, PostChanges.builder().title("Edited").build())));
            PostSnapshot edited;
            try {
                edited = edit.get(10, TimeUnit.SECONDS);
            } finally {
                releaseImport.countDown();
            }
            assertThat(edited.title()).isEqualTo("Edited");
            importer.get(60, TimeUnit.SECONDS);
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void ordinarySaveThatDrewAKeptIdTakesAnotherOne() throws Exception {
        // an ordinary save of a large post draws its id, then spends milliseconds storing the content before the id
        // reaches the primary key; a kept-id insert of that id in this window wins the id, and the ordinary save
        // takes another one instead of failing on the duplicate key
        long next = lastDrawn() + 1;
        String large = largeContent(6 * 1024 * 1024);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Future<PostSnapshot> ordinary = pool.submit(() -> create(
                    other,
                    PostChanges.builder()
                            .title("Large")
                            .content(large)
                            .status("publish")
                            .build()));
            CountDownLatch releaseImport = new CountDownLatch(1);
            Future<PostSnapshot> importer;
            if (TestDb.kind().equals("postgresql")) {
                // the moment the ordinary save draws the id, the import inserts it and keeps its transaction open
                awaitIdentityAt(next);
                CompletableFuture<PostSnapshot> imported = new CompletableFuture<>();
                importer = pool.submit(() -> Identities.onSite(site, Identities.system(), () -> {
                    PostSnapshot post = posts.create(kept(next));
                    imported.complete(post);
                    assertThat(releaseImport.await(60, TimeUnit.SECONDS)).isTrue();
                    return post;
                }));
                assertThat(imported.get(60, TimeUnit.SECONDS).id()).isEqualTo(PostId.of(next));
                Thread.sleep(500);
            } else {
                importer = pool.submit(() -> create(site, kept(next)));
            }
            releaseImport.countDown();
            PostSnapshot saved = ordinary.get(120, TimeUnit.SECONDS);
            PostSnapshot kept = importer.get(60, TimeUnit.SECONDS);
            assertThat(saved.id()).isNotEqualTo(kept.id());
            assertThat(saved.content()).hasSize(large.length());
            if (TestDb.kind().equals("postgresql")) {
                assertThat(saved.id()).isNotEqualTo(PostId.of(next));
            }
            assertThat(Jdbc.count(
                            dataSource,
                            "select site_id from qw_post where id = ?",
                            saved.id().value()))
                    .isEqualTo(other.value());
        } finally {
            pool.shutdownNow();
        }
    }

    /** Text that compresses badly, so the database spends time storing it. */
    private static String largeContent(int size) {
        StringBuilder text = new StringBuilder(size);
        java.util.Random random = new java.util.Random(42);
        while (text.length() < size) {
            text.append(Long.toHexString(random.nextLong()));
        }
        return text.substring(0, size);
    }

    /** Waits, polling without pause, until the PostgreSQL identity's last value is {@code id}. */
    private void awaitIdentityAt(long id) {
        long last = Jdbc.awaitAtLeast(
                dataSource,
                "select coalesce(pg_sequence_last_value(cast(pg_get_serial_sequence('qw_post', 'id') as regclass)), 0)",
                id,
                60);
        assertThat(last).as("nothing else drew an id").isEqualTo(id);
    }

    /** Whether, within 20 seconds, a PostgreSQL transaction waits for another transaction to end. */
    private boolean waitsForATransaction() throws InterruptedException {
        long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(20);
        while (System.nanoTime() < until) {
            if (Jdbc.count(dataSource, "select count(*) from pg_locks where not granted and locktype = 'transactionid'")
                    > 0) {
                return true;
            }
            Thread.sleep(20);
        }
        return false;
    }

    @Test
    void concurrentOrdinaryInsertDuringExplicitIdInserts() throws Exception {
        // the kept ids start just above the identity and leave gaps, so ordinary saves draw some of the ids the
        // import wants and miss others
        long base = Math.max(10_000, maxId() + 5);
        int rounds = 50;
        List<Callable<Object>> writers = new ArrayList<>();
        writers.add(() -> {
            List<PostSnapshot> saved = new ArrayList<>();
            for (int i = 0; i < rounds; i++) {
                saved.add(create(site, kept(base + STRIDE * i)));
            }
            return saved;
        });
        writers.add(() -> ordinary(other, rounds));
        writers.add(() -> ordinary(site, rounds));
        List<Object> results = Races.run(writers);
        for (Object result : results) {
            if (result instanceof Throwable failure) {
                throw new AssertionError(Failures.messages(failure), failure);
            }
        }
        @SuppressWarnings("unchecked")
        List<PostSnapshot> imported = (List<PostSnapshot>) results.get(0);
        @SuppressWarnings("unchecked")
        List<PostSnapshot> elsewhere = (List<PostSnapshot>) results.get(1);
        @SuppressWarnings("unchecked")
        List<PostSnapshot> alongside = (List<PostSnapshot>) results.get(2);
        Set<Long> ids = new HashSet<>();
        for (List<PostSnapshot> list : List.of(imported, elsewhere, alongside)) {
            assertThat(list).hasSize(rounds);
            for (PostSnapshot post : list) {
                assertThat(ids.add(post.id().value()))
                        .as("id %s", post.id().value())
                        .isTrue();
                assertThat(Jdbc.count(
                                dataSource,
                                "select site_id from qw_post where id = ?",
                                post.id().value()))
                        .isEqualTo(post.site().value());
            }
        }
        for (int i = 0; i < rounds; i++) {
            PostSnapshot post = imported.get(i);
            long wanted = base + STRIDE * i;
            assertThat(post.title()).isEqualTo("Kept " + wanted);
            if (post.id().value() != wanted) {
                // a new id: the kept one was drawn by an ordinary save
                assertThat(ids).contains(wanted);
            }
        }
    }

    /** The step between the kept ids of the concurrent test. */
    static final int STRIDE = 3;

    private List<PostSnapshot> ordinary(SiteId on, int rounds) throws Exception {
        List<PostSnapshot> saved = new ArrayList<>();
        for (int i = 0; i < rounds; i++) {
            saved.add(create(on, plain("Ordinary " + i)));
        }
        return saved;
    }
}
