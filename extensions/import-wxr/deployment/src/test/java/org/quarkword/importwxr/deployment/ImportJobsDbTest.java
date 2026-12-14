package org.quarkword.importwxr.deployment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.arc.Arc;
import io.quarkus.security.identity.CurrentIdentityAssociation;
import io.quarkus.security.identity.SecurityIdentity;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.core.SiteId;
import org.quarkword.core.UserId;
import org.quarkword.importwxr.ImportException;
import org.quarkword.importwxr.ImportId;
import org.quarkword.importwxr.ImportOptions;
import org.quarkword.importwxr.ImportPhase;
import org.quarkword.importwxr.ImportProblem;
import org.quarkword.importwxr.ImportSource;
import org.quarkword.importwxr.ImportState;
import org.quarkword.importwxr.ImportStatus;
import org.quarkword.importwxr.WxrImports;
import org.quarkword.importwxr.runtime.ImportContext;
import org.quarkword.importwxr.runtime.ImportMap;
import org.quarkword.importwxr.runtime.ImportWorker;
import org.quarkword.security.QuarkWordPrincipal;
import org.quarkword.security.SystemIdentity;

class ImportJobsDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app =
            ImportWxrApp.multisite(ImportJobsDbTest.class, TestSteps.class, RecordingAbortHook.class, Exports.class);

    private static final Duration WAIT = Duration.ofSeconds(10);

    @Inject
    @DataSource("quarkword")
    AgroalDataSource dataSource;

    @Inject
    WxrImports imports;

    @Inject
    ImportWorker worker;

    @Inject
    TestSteps steps;

    @Inject
    RecordingAbortHook hooks;

    /** Latches a test's step waits on; released after every test so that no job stays blocked. */
    private final List<CountDownLatch> latches = new CopyOnWriteArrayList<>();

    @AfterEach
    void noJobStaysActive() throws InterruptedException {
        latches.forEach(CountDownLatch::countDown);
        worker.startForTest();
        long deadline = System.nanoTime() + WAIT.toNanos();
        while (System.nanoTime() < deadline
                && Jdbc.count(dataSource, "select count(*) from qw_import_job where active_site_id is not null") > 0) {
            Thread.sleep(50);
        }
        steps.reset();
        Jdbc.update(
                dataSource,
                "update qw_import_job set state = 'CANCELLED', active_site_id = null where active_site_id is not null");
    }

    @Test
    void startQueuesAndTheWorkerFinishes() throws Exception {
        SiteId site = TestData.site(dataSource);
        UserId alice = admin(site, "alice");
        worker.stopForTest();

        ImportId id = start(site, alice);
        ImportStatus queued = status(site, alice, id);
        assertThat(queued.state()).isEqualTo(ImportState.QUEUED);
        assertThat(queued.phase()).isEqualTo(ImportPhase.AUTHORS);
        assertThat(queued.site()).isEqualTo(site);
        assertThat(queued.user()).contains(alice);
        assertThat(queued.finishedAt()).isEmpty();
        assertThat(queued.problems()).isEmpty();
        assertThat(queued.cancelRequested()).isFalse();
        Path spooled = Path.of(spoolFile(id));
        assertThat(spooled).exists();
        assertThat(spooled.getParent()).isEqualTo(Path.of(ImportWxrApp.SPOOL).toAbsolutePath());

        worker.startForTest();
        awaitState(id, "DONE");

        ImportStatus done = status(site, alice, id);
        assertThat(done.state()).isEqualTo(ImportState.DONE);
        assertThat(done.phase()).isEqualTo(ImportPhase.REPORT);
        assertThat(done.total()).isEqualTo(1);
        assertThat(done.finishedAt()).isPresent();
        assertThat(steps.ofJob(id.value()))
                .extracting(TestSteps.Seen::phase)
                .containsExactly(
                        ImportPhase.AUTHORS,
                        ImportPhase.TERMS,
                        ImportPhase.ITEMS,
                        ImportPhase.FIXUPS,
                        ImportPhase.RECOUNT,
                        ImportPhase.REPORT);
        awaitGone(spooled);
        assertThat(Jdbc.strings(
                        dataSource,
                        "select base_site_url from qw_import_job where id = ? and spool_file is null"
                                + " and active_site_id is null",
                        id.value()))
                .containsExactly("http://old.example.test");
        assertThat(hooks.aborts()).noneMatch(abort -> abort.job() == id.value());
    }

    @Test
    void aStartThatLosesTheRaceAtTheUniqueIndexIs409AndKeepsNoFile() throws Exception {
        SiteId site = TestData.site(dataSource);
        UserId alice = admin(site, "alice");
        worker.stopForTest();
        long spooled = spoolFiles();
        // another start's row, inserted but not committed: the start sees no active job, then meets that row in the
        // unique index once it commits
        String name = "racing-" + java.util.UUID.randomUUID();
        java.sql.Connection other = Jdbc.uncommitted(
                dataSource,
                "insert into qw_import_job (site_id, user_id, state, phase, source_name, options, counts, problems,"
                        + " active_site_id, created_at) values (?, ?, 'QUEUED', 'AUTHORS', ?, " + TestDb.json() + ", "
                        + TestDb.json() + ", " + TestDb.json() + ", ?, " + TestDb.now() + ")",
                site.value(),
                alice.value(),
                name,
                "{}",
                "{}",
                "[]",
                site.value());
        java.util.concurrent.CompletableFuture<Object> racing;
        try (other) {
            racing = java.util.concurrent.CompletableFuture.supplyAsync(
                    () -> {
                        try {
                            return start(site, alice);
                        } catch (Exception e) {
                            return e;
                        }
                    },
                    threads());
            // let the start reach its insert, which waits on the uncommitted row
            Thread.sleep(1500);
            other.commit();
        }
        Object outcome = racing.get(30, TimeUnit.SECONDS);
        assertThat(outcome).isInstanceOfSatisfying(ImportException.class, refused -> {
            assertThat(refused.code()).isEqualTo("quarkword_import_running");
            assertThat(refused.status()).isEqualTo(409);
        });
        assertThat(Jdbc.count(
                        dataSource,
                        "select count(*) from qw_import_job where site_id = ? and active_site_id is not null",
                        site.value()))
                .isOne();
        // the loser's spooled copy is deleted
        assertThat(spoolFiles()).isEqualTo(spooled);
        Jdbc.update(
                dataSource,
                "update qw_import_job set state = 'CANCELLED', active_site_id = null where source_name = ?",
                name);
    }

    @Test
    void twoStartsAtOnceGiveOneJobAndOne409() throws Exception {
        worker.stopForTest();
        long spooled = spoolFiles();
        for (int round = 0; round < 10; round++) {
            SiteId site = TestData.site(dataSource);
            UserId alice = admin(site, "alice");
            UserId erin = admin(site, "erin");
            CountDownLatch go = new CountDownLatch(1);
            List<java.util.concurrent.CompletableFuture<Object>> starts = new java.util.ArrayList<>();
            for (UserId user : List.of(alice, erin)) {
                starts.add(java.util.concurrent.CompletableFuture.supplyAsync(
                        () -> {
                            try {
                                go.await();
                                return start(site, user);
                            } catch (Exception e) {
                                return e;
                            }
                        },
                        threads()));
            }
            go.countDown();
            List<Object> outcomes = new java.util.ArrayList<>();
            for (java.util.concurrent.CompletableFuture<Object> start : starts) {
                outcomes.add(start.get(30, TimeUnit.SECONDS));
            }
            assertThat(outcomes).filteredOn(ImportId.class::isInstance).hasSize(1);
            assertThat(outcomes)
                    .filteredOn(ImportException.class::isInstance)
                    .singleElement()
                    .satisfies(refused ->
                            assertThat(((ImportException) refused).code()).isEqualTo("quarkword_import_running"));
            assertThat(Jdbc.count(
                            dataSource,
                            "select count(*) from qw_import_job where site_id = ? and active_site_id is not null",
                            site.value()))
                    .isOne();
            ImportId winner = (ImportId) outcomes.stream()
                    .filter(ImportId.class::isInstance)
                    .findFirst()
                    .orElseThrow();
            assertThat(cancel(site, alice, winner).state()).isEqualTo(ImportState.CANCELLED);
        }
        // the losers' copies were deleted, and the cancelled winners' too
        assertThat(spoolFiles()).isEqualTo(spooled);
    }

    @Test
    void secondStartOnTheSameSiteIs409() throws Exception {
        SiteId site = TestData.site(dataSource);
        SiteId other = TestData.site(dataSource);
        UserId alice = admin(site, "alice");
        TestData.member(dataSource, other, alice, "[\"administrator\"]");
        UserId erin = admin(site, "erin");
        worker.stopForTest();

        ImportId first = start(site, alice);
        assertThatThrownBy(() -> start(site, alice)).isInstanceOfSatisfying(ImportException.class, refused -> {
            assertThat(refused.code()).isEqualTo("quarkword_import_running");
            assertThat(refused.status()).isEqualTo(409);
        });
        // another administrator of the site is refused too, and another site is free
        assertThatThrownBy(() -> start(site, erin))
                .isInstanceOfSatisfying(
                        ImportException.class,
                        refused -> assertThat(refused.status()).isEqualTo(409));
        ImportId elsewhere = start(other, alice);

        // a queued job that never ran ends cancelled at once and frees the site
        Path spooled = Path.of(spoolFile(first));
        ImportStatus cancelled = cancel(site, alice, first);
        assertThat(cancelled.state()).isEqualTo(ImportState.CANCELLED);
        assertThat(cancelled.finishedAt()).isPresent();
        assertThat(spooled).doesNotExist();
        ImportId again = start(site, alice);
        assertThat(again).isNotEqualTo(first);

        cancel(site, alice, again);
        cancel(other, alice, elsewhere);
        assertThat(steps.ofJob(first.value())).isEmpty();
    }

    @Test
    void editorIsForbidden() throws Exception {
        SiteId site = TestData.site(dataSource);
        UserId alice = admin(site, "alice");
        UserId bob = TestData.profile(dataSource, "bob");
        TestData.member(dataSource, site, bob, "[\"editor\"]");
        long spooled = spoolFiles();

        assertThatThrownBy(() -> start(site, bob)).isInstanceOfSatisfying(ImportException.class, refused -> {
            assertThat(refused.code()).isEqualTo("quarkword_import_forbidden");
            assertThat(refused.status()).isEqualTo(403);
        });
        assertThatThrownBy(() -> Identities.onSite(
                        site, Identities.anonymous(), () -> imports.start(site, upload(), ImportOptions.defaults())))
                .isInstanceOfSatisfying(
                        ImportException.class,
                        refused -> assertThat(refused.status()).isEqualTo(403));
        assertThat(spoolFiles()).isEqualTo(spooled);

        worker.stopForTest();
        ImportId id = start(site, alice);
        assertThat(as(site, bob, () -> imports.status(id))).isEmpty();
        assertThatThrownBy(() -> as(site, bob, () -> imports.list(site, 10)))
                .isInstanceOfSatisfying(
                        ImportException.class,
                        refused -> assertThat(refused.status()).isEqualTo(403));
        assertThatThrownBy(() -> as(site, bob, () -> imports.cancel(id)))
                .isInstanceOfSatisfying(ImportException.class, refused -> {
                    assertThat(refused.code()).isEqualTo("quarkword_import_not_found");
                    assertThat(refused.status()).isEqualTo(404);
                });
        assertThat(as(site, alice, () -> imports.list(site, 10)))
                .extracting(ImportStatus::id)
                .containsExactly(id);
        assertThat(status(site, alice, id).state()).isEqualTo(ImportState.QUEUED);
        cancel(site, alice, id);
    }

    @Test
    void refusedOptionsAndServerPathsLeaveNothing() throws Exception {
        SiteId site = TestData.site(dataSource);
        UserId alice = admin(site, "alice");
        long spooled = spoolFiles();

        ImportOptions unknownAuthor = new ImportOptions(
                true, true, true, java.util.Map.of(), Optional.empty(), Optional.of(UserId.of(Long.MAX_VALUE)));
        assertThatThrownBy(() -> as(site, alice, () -> imports.start(site, upload(), unknownAuthor)))
                .isInstanceOfSatisfying(ImportException.class, refused -> {
                    assertThat(refused.code()).isEqualTo("quarkword_import_invalid_option");
                    assertThat(refused.status()).isEqualTo(400);
                });
        // on a network only a network administrator may name a server path; the site's administrator is refused first
        Path export = Exports.file(Exports.ONE_ITEM);
        assertThatThrownBy(() -> as(
                        site,
                        alice,
                        () -> imports.start(site, new ImportSource.ServerPath(export), ImportOptions.defaults())))
                .isInstanceOfSatisfying(ImportException.class, refused -> {
                    assertThat(refused.code()).isEqualTo("quarkword_import_forbidden");
                    assertThat(refused.status()).isEqualTo(403);
                    assertThat(refused.getMessage())
                            .isEqualTo("Sorry, you are not allowed to import a file from the server.");
                });
        // no directory is allowed in the test applications
        UserId root = TestData.profile(dataSource, "root");
        Jdbc.update(dataSource, "insert into qw_network_admin (user_id) values (?)", root.value());
        assertThatThrownBy(() -> as(
                        site,
                        root,
                        () -> imports.start(site, new ImportSource.ServerPath(export), ImportOptions.defaults())))
                .isInstanceOfSatisfying(ImportException.class, refused -> {
                    assertThat(refused.code()).isEqualTo("quarkword_import_path_not_allowed");
                    assertThat(refused.status()).isEqualTo(400);
                });
        assertThatThrownBy(() -> as(site, alice, () -> imports.list(site, 101)))
                .isInstanceOfSatisfying(
                        ImportException.class,
                        refused -> assertThat(refused.status()).isEqualTo(400));
        assertThat(spoolFiles()).isEqualTo(spooled);
        assertThat(Jdbc.count(dataSource, "select count(*) from qw_import_job where site_id = ?", site.value()))
                .isZero();
    }

    @Test
    void restartResumesFromTheCheckpoint() throws Exception {
        SiteId site = TestData.site(dataSource);
        UserId alice = admin(site, "alice");
        Crash crash = new Crash();
        steps.script(ImportPhase.ITEMS, context -> {
            if (context.position() == 0) {
                context.batch(1, () -> record(context, "k1"));
                crash.stopTheWorker();
                context.batch(2, () -> record(context, "k2"));
            } else {
                context.batch(2, () -> record(context, "k2"));
            }
        });

        ImportId id = start(site, alice);
        awaitRow(id, "RUNNING", ImportPhase.ITEMS, 1);
        crash.awaitStopped();
        // a job whose heartbeat is fresh is not taken over
        worker.startForTest();
        Thread.sleep(1000);
        assertThat(phases(id, ImportPhase.ITEMS)).containsExactly(0L);
        assertThat(state(id)).isEqualTo("RUNNING");

        ageHeartbeat(id);
        awaitState(id, "DONE");
        assertThat(phases(id, ImportPhase.ITEMS)).containsExactly(0L, 1L);
        assertThat(mapKeys(site)).containsExactlyInAnyOrder("k1", "k2");
        ImportStatus done = status(site, alice, id);
        assertThat(done.counts()).containsEntry("posts_created", 2L);
        assertThat(Jdbc.count(dataSource, "select version from qw_import_job where id = ?", id.value()))
                .isEqualTo(2);
    }

    @Test
    void batchesCommitIndependently() throws Exception {
        SiteId site = TestData.site(dataSource);
        UserId alice = admin(site, "alice");
        Crash crash = new Crash();
        steps.script(ImportPhase.ITEMS, context -> {
            if (context.position() == 0) {
                context.batch(1, () -> record(context, "k1"));
                context.batch(2, () -> record(context, "k2"));
                crash.stopTheWorker();
                context.batch(3, () -> record(context, "k3"));
            } else {
                context.batch(3, () -> record(context, "k3"));
            }
        });

        ImportId id = start(site, alice);
        awaitRow(id, "RUNNING", ImportPhase.ITEMS, 2);
        assertThat(mapKeys(site)).containsExactlyInAnyOrder("k1", "k2");

        crash.awaitStopped();
        worker.startForTest();
        ageHeartbeat(id);
        awaitState(id, "DONE");
        assertThat(phases(id, ImportPhase.ITEMS)).containsExactly(0L, 2L);
        assertThat(mapKeys(site)).containsExactlyInAnyOrder("k1", "k2", "k3");
    }

    @Test
    void aFailingBatchWritesNothingAndFailsTheJob() throws Exception {
        SiteId site = TestData.site(dataSource);
        UserId alice = admin(site, "alice");
        steps.script(ImportPhase.ITEMS, context -> {
            context.batch(1, () -> record(context, "k1"));
            context.batch(2, () -> {
                record(context, "k2");
                context.problems().add(ImportProblem.of("quarkword_import_test", "rolled back"));
                throw new IllegalStateException("the batch fails");
            });
        });

        ImportId id = start(site, alice);
        Path spooled = Path.of(spoolFile(id));
        awaitState(id, "FAILED");

        assertThat(mapKeys(site)).containsExactly("k1");
        ImportStatus failed = status(site, alice, id);
        assertThat(failed.counts()).containsEntry("posts_created", 1L);
        assertThat(failed.problems()).extracting(ImportProblem::code).containsExactly("quarkword_import_failed");
        assertThat(failed.finishedAt()).isPresent();
        awaitGone(spooled);
        assertThat(hooks.aborts()).contains(new RecordingAbortHook.Abort(id.value(), ImportState.FAILED, true));
        assertThat(steps.ofJob(id.value())).extracting(TestSteps.Seen::phase).doesNotContain(ImportPhase.FIXUPS);
    }

    @Test
    void cancelStopsAtTheNextBatch() throws Exception {
        SiteId site = TestData.site(dataSource);
        UserId alice = admin(site, "alice");
        CountDownLatch reached = latch();
        CountDownLatch release = latch();
        AtomicBoolean secondRan = new AtomicBoolean();
        steps.script(ImportPhase.ITEMS, context -> {
            context.batch(1, () -> record(context, "k1"));
            reached.countDown();
            release.await(WAIT.toSeconds(), TimeUnit.SECONDS);
            context.batch(2, () -> {
                secondRan.set(true);
                return record(context, "k2");
            });
        });

        ImportId id = start(site, alice);
        Path spooled = Path.of(spoolFile(id));
        assertThat(reached.await(WAIT.toSeconds(), TimeUnit.SECONDS)).isTrue();
        ImportStatus asked = cancel(site, alice, id);
        assertThat(asked.state()).isEqualTo(ImportState.RUNNING);
        assertThat(asked.cancelRequested()).isTrue();
        release.countDown();
        awaitState(id, "CANCELLED");

        ImportStatus cancelled = status(site, alice, id);
        assertThat(cancelled.finishedAt()).isPresent();
        assertThat(cancelled.cancelRequested()).isTrue();
        assertThat(cancelled.problems()).isEmpty();
        assertThat(secondRan).isFalse();
        assertThat(mapKeys(site)).containsExactly("k1");
        awaitGone(spooled);
        assertThat(hooks.aborts()).contains(new RecordingAbortHook.Abort(id.value(), ImportState.CANCELLED, true));
        // the site is free again
        worker.stopForTest();
        cancel(site, alice, start(site, alice));
    }

    @Test
    void jobStopsWhenItsUserLosesTheCapability() throws Exception {
        // demoted while the job runs
        SiteId site = TestData.site(dataSource);
        UserId alice = admin(site, "alice");
        UserId erin = admin(site, "erin");
        stopsForbidden(site, alice, () -> TestData.roles(dataSource, site, alice, "[\"editor\"]"), erin);

        // deleted while the job runs: the profile goes, and its memberships with it
        SiteId other = TestData.site(dataSource);
        UserId carol = admin(other, "carol");
        UserId dave = admin(other, "dave");
        ImportId gone = stopsForbidden(
                other,
                carol,
                () -> Jdbc.update(dataSource, "delete from qw_user_profile where id = ?", carol.value()),
                dave);
        assertThat(status(other, dave, gone).user()).isEmpty();
    }

    private ImportId stopsForbidden(SiteId site, UserId user, Runnable loss, UserId reader) throws Exception {
        CountDownLatch reached = latch();
        CountDownLatch release = latch();
        AtomicBoolean secondRan = new AtomicBoolean();
        steps.script(ImportPhase.ITEMS, context -> {
            context.batch(1, () -> record(context, "k1"));
            reached.countDown();
            release.await(WAIT.toSeconds(), TimeUnit.SECONDS);
            context.batch(2, () -> {
                secondRan.set(true);
                return record(context, "k2");
            });
        });

        ImportId id = start(site, user);
        assertThat(reached.await(WAIT.toSeconds(), TimeUnit.SECONDS)).isTrue();
        loss.run();
        release.countDown();
        awaitState(id, "FAILED");

        ImportStatus failed = status(site, reader, id);
        assertThat(failed.problems()).extracting(ImportProblem::code).containsExactly("quarkword_import_forbidden");
        assertThat(secondRan).isFalse();
        assertThat(mapKeys(site)).containsExactly("k1");
        assertThat(steps.ofJob(id.value())).extracting(TestSteps.Seen::phase).doesNotContain(ImportPhase.FIXUPS);
        assertThat(hooks.aborts()).contains(new RecordingAbortHook.Abort(id.value(), ImportState.FAILED, true));
        return id;
    }

    @Test
    void aUserDemotedWhileQueuedStopsBeforeAnyStep() throws Exception {
        SiteId site = TestData.site(dataSource);
        UserId alice = admin(site, "alice");
        UserId erin = admin(site, "erin");
        worker.stopForTest();
        ImportId id = start(site, alice);
        TestData.roles(dataSource, site, alice, "[\"editor\"]");
        worker.startForTest();
        awaitState(id, "FAILED");

        assertThat(status(site, erin, id).problems())
                .extracting(ImportProblem::code)
                .containsExactly("quarkword_import_forbidden");
        assertThat(steps.ofJob(id.value())).isEmpty();
    }

    @Test
    void stepsWriteOnlyAsTheJobsUser() throws Exception {
        assertThat(ImportContext.class.getMethods())
                .extracting(java.lang.reflect.Method::getName)
                .doesNotContain("asSystem");
        SiteId site = TestData.site(dataSource);
        UserId alice = admin(site, "alice");
        List<Object> seen = new CopyOnWriteArrayList<>();
        steps.script(
                ImportPhase.AUTHORS,
                context -> context.batch(0, () -> {
                    SecurityIdentity current = Arc.container()
                            .instance(CurrentIdentityAssociation.class)
                            .get()
                            .getIdentity();
                    seen.add(SystemIdentity.isSystem(current));
                    seen.add(QuarkWordPrincipal.of(current)
                            .map(QuarkWordPrincipal::user)
                            .orElse(null));
                    try {
                        Arc.container().instance(SystemIdentity.class).get().call(() -> Boolean.TRUE);
                        seen.add("system ran");
                    } catch (IllegalStateException refused) {
                        seen.add("system refused");
                    }
                    return null;
                }));

        ImportId id = start(site, alice);
        awaitState(id, "DONE");
        assertThat(seen).containsExactly(false, alice, "system refused");
    }

    @Test
    void aWorkerThatLostTheJobCommitsNothing() throws Exception {
        SiteId site = TestData.site(dataSource);
        UserId alice = admin(site, "alice");
        AtomicBoolean takenOver = new AtomicBoolean();
        steps.script(ImportPhase.ITEMS, context -> {
            if (takenOver.compareAndSet(false, true)) {
                context.batch(1, () -> record(context, "k1"));
                context.batch(2, () -> {
                    // written without the job's id, so that the batch holds no lock on the job's row
                    Arc.container()
                            .instance(ImportMap.class)
                            .get()
                            .record(
                                    context.site(),
                                    context.source(),
                                    ImportMap.Kind.POST,
                                    "k2",
                                    1,
                                    null,
                                    true,
                                    null,
                                    null);
                    context.counts().add("posts_created");
                    // another worker takes the job over while this batch runs
                    Jdbc.update(
                            dataSource,
                            "update qw_import_job set version = version + 1 where id = ?",
                            context.id().value());
                    return null;
                });
            } else {
                context.batch(2, () -> record(context, "k2"));
            }
        });

        ImportId id = start(site, alice);
        Path spooled = Path.of(spoolFile(id));
        long deadline = System.nanoTime() + WAIT.toNanos();
        while (System.nanoTime() < deadline
                && Jdbc.count(dataSource, "select version from qw_import_job where id = ?", id.value()) < 2) {
            Thread.sleep(50);
        }
        Thread.sleep(500);

        assertThat(mapKeys(site)).containsExactly("k1");
        assertThat(state(id)).isEqualTo("RUNNING");
        assertThat(status(site, alice, id).counts()).containsEntry("posts_created", 1L);
        assertThat(hooks.aborts()).noneMatch(abort -> abort.job() == id.value());
        assertThat(spooled).exists();

        // the new owner finishes it
        ageHeartbeat(id);
        awaitState(id, "DONE");
        assertThat(mapKeys(site)).containsExactlyInAnyOrder("k1", "k2");
    }

    @Test
    void orphanedSpoolFilesAreSweptWhenTheWorkerStarts() throws Exception {
        worker.stopForTest();
        Path directory = Files.createDirectories(Path.of(ImportWxrApp.SPOOL).toAbsolutePath());
        java.nio.file.attribute.FileTime old =
                java.nio.file.attribute.FileTime.from(java.time.Instant.now().minus(Duration.ofHours(2)));
        Path orphan = spoolFile(directory, "a".repeat(32) + ".wxr", old);
        Path orphanCsv = spoolFile(directory, "b".repeat(32) + ".csv", old);
        Path young = spoolFile(directory, "c".repeat(32) + ".wxr", null);
        Path held = spoolFile(directory, "d".repeat(32) + ".wxr", old);
        Path foreign = spoolFile(directory, "notes.txt", old);
        Path upper = spoolFile(directory, "E".repeat(32) + ".wxr", old);
        SiteId site = TestData.site(dataSource);
        long job = TestData.job(dataSource, site, null, "DONE", null);
        Jdbc.update(dataSource, "update qw_import_job set spool_file = ? where id = ?", held.toString(), job);

        worker.startForTest();
        long deadline = System.nanoTime() + WAIT.toNanos();
        while (System.nanoTime() < deadline && (Files.exists(orphan) || Files.exists(orphanCsv))) {
            Thread.sleep(50);
        }
        assertThat(orphan).doesNotExist();
        assertThat(orphanCsv).doesNotExist();
        assertThat(young).exists();
        assertThat(held).exists();
        assertThat(foreign).exists();
        assertThat(upper).exists();
        for (Path file : List.of(young, held, foreign, upper)) {
            Files.deleteIfExists(file);
        }
    }

    @Test
    void aJobWhoseSiteIsDeletedLeavesNoFiles() throws Exception {
        SiteId site = TestData.site(dataSource);
        UserId alice = admin(site, "alice");
        CountDownLatch reached = latch();
        CountDownLatch release = latch();
        steps.script(ImportPhase.ITEMS, context -> {
            context.batch(1, () -> record(context, "k1"));
            reached.countDown();
            release.await(WAIT.toSeconds(), TimeUnit.SECONDS);
            context.batch(2, () -> record(context, "k2"));
        });

        ImportId id = start(site, alice);
        Path spooled = Path.of(spoolFile(id));
        assertThat(reached.await(WAIT.toSeconds(), TimeUnit.SECONDS)).isTrue();
        Jdbc.update(dataSource, "delete from qw_site where id = ?", site.value());
        release.countDown();
        awaitGone(spooled);
        assertThat(hooks.aborts()).noneMatch(abort -> abort.job() == id.value());
    }

    @Test
    void theUsersCsvIsDeletedAtEveryEnd() throws Exception {
        SiteId site = TestData.site(dataSource);
        UserId alice = admin(site, "alice");

        // done: gone as soon as the authors phase ends
        worker.stopForTest();
        ImportId done = as(site, alice, () -> imports.start(site, upload(), withCsv()));
        Path csv = Path.of(csvFile(done));
        assertThat(csv).exists();
        assertThat(csv.getFileName().toString()).endsWith(".csv");
        List<Object> seen = new CopyOnWriteArrayList<>();
        steps.script(
                ImportPhase.AUTHORS,
                context -> seen.add(context.usersCsv().map(Files::exists).orElse(false)));
        steps.script(ImportPhase.TERMS, context -> {
            seen.add(Files.exists(csv));
            seen.add(Jdbc.strings(dataSource, "select csv_file from qw_import_job where id = ?", done.value())
                    .get(0));
            seen.add(context.usersCsv().isPresent());
        });
        worker.startForTest();
        awaitState(done, "DONE");
        assertThat(seen).containsExactly(true, false, null, false);

        // failed
        steps.reset();
        steps.script(ImportPhase.AUTHORS, context -> {
            throw new IllegalStateException("the authors fail");
        });
        worker.stopForTest();
        ImportId failed = as(site, alice, () -> imports.start(site, upload(), withCsv()));
        Path failedCsv = Path.of(csvFile(failed));
        worker.startForTest();
        awaitState(failed, "FAILED");
        awaitGone(failedCsv);
        assertThat(Jdbc.strings(dataSource, "select csv_file from qw_import_job where id = ?", failed.value()))
                .containsExactly((String) null);

        // cancelled while queued
        worker.stopForTest();
        ImportId cancelled = as(site, alice, () -> imports.start(site, upload(), withCsv()));
        Path cancelledCsv = Path.of(csvFile(cancelled));
        cancel(site, alice, cancelled);
        assertThat(cancelledCsv).doesNotExist();
    }

    @Test
    void anUnreadableJobRowFailsAndFreesItsSite() throws Exception {
        SiteId site = TestData.site(dataSource);
        UserId alice = admin(site, "alice");
        worker.stopForTest();
        ImportId id = start(site, alice);
        Path spooled = Path.of(spoolFile(id));
        Jdbc.update(dataSource, "update qw_import_job set phase = 'BOGUS' where id = ?", id.value());
        worker.startForTest();
        awaitState(id, "FAILED");

        assertThat(Jdbc.strings(dataSource, "select problems from qw_import_job where id = ?", id.value())
                        .get(0))
                .contains("quarkword_import_failed");
        awaitGone(spooled);
        assertThat(hooks.aborts()).contains(new RecordingAbortHook.Abort(id.value(), ImportState.FAILED, true));
        worker.stopForTest();
        cancel(site, alice, start(site, alice));
    }

    @Test
    void cancelBetweenPhasesStopsBeforeTheNextPhase() throws Exception {
        SiteId site = TestData.site(dataSource);
        UserId alice = admin(site, "alice");
        CountDownLatch reached = latch();
        CountDownLatch release = latch();
        steps.script(ImportPhase.AUTHORS, context -> {
            reached.countDown();
            release.await(WAIT.toSeconds(), TimeUnit.SECONDS);
        });

        ImportId id = start(site, alice);
        assertThat(reached.await(WAIT.toSeconds(), TimeUnit.SECONDS)).isTrue();
        cancel(site, alice, id);
        release.countDown();
        awaitState(id, "CANCELLED");
        assertThat(steps.ofJob(id.value())).extracting(TestSteps.Seen::phase).containsExactly(ImportPhase.AUTHORS);
    }

    @Test
    void aRacingStartOnTheSameSiteIs409() throws Exception {
        SiteId site = TestData.site(dataSource);
        UserId alice = admin(site, "alice");
        worker.stopForTest();
        long spooled = spoolFiles();
        String name = "racing-" + java.util.UUID.randomUUID();
        java.util.concurrent.ExecutorService executor = java.util.concurrent.Executors.newSingleThreadExecutor();
        try (java.sql.Connection other = Jdbc.uncommitted(
                dataSource,
                "insert into qw_import_job (site_id, state, phase, source_name, options, counts, problems,"
                        + " active_site_id, created_at) values (?, 'DONE', 'AUTHORS', ?, " + TestDb.json() + ", "
                        + TestDb.json() + ", " + TestDb.json() + ", ?, " + TestDb.now() + ")",
                site.value(),
                name,
                "{}",
                "{}",
                "[]",
                site.value())) {
            // the other start's row is not committed: this start's check passes, its insert waits on the index
            java.util.concurrent.Future<ImportId> racing = executor.submit(() -> start(site, alice));
            Thread.sleep(1500);
            assertThat(racing).isNotDone();
            other.commit();
            assertThatThrownBy(() -> racing.get(WAIT.toSeconds(), TimeUnit.SECONDS))
                    .hasCauseInstanceOf(ImportException.class)
                    .satisfies(failure -> {
                        ImportException refused = (ImportException) failure.getCause();
                        assertThat(refused.code()).isEqualTo("quarkword_import_running");
                        assertThat(refused.status()).isEqualTo(409);
                    });
        } finally {
            executor.shutdownNow();
            Jdbc.update(dataSource, "delete from qw_import_job where source_name = ?", name);
        }
        assertThat(spoolFiles()).isEqualTo(spooled);
    }

    @Test
    void shutdownHandsTheJobBackToTheQueue() throws Exception {
        SiteId site = TestData.site(dataSource);
        UserId alice = admin(site, "alice");
        CountDownLatch reached = latch();
        CountDownLatch release = latch();
        steps.script(ImportPhase.ITEMS, context -> {
            if (context.position() == 0) {
                context.batch(1, () -> record(context, "k1"));
                reached.countDown();
                release.await(WAIT.toSeconds(), TimeUnit.SECONDS);
            }
            context.batch(2, () -> record(context, "k2"));
        });

        ImportId id = start(site, alice);
        assertThat(reached.await(WAIT.toSeconds(), TimeUnit.SECONDS)).isTrue();
        Thread stopping = Thread.ofVirtual().start(worker::stopAndRequeueForTest);
        Thread.sleep(300);
        release.countDown();
        stopping.join(WAIT.toMillis());

        assertThat(row(id)).isEqualTo("QUEUED ITEMS 1");
        assertThat(Jdbc.strings(dataSource, "select heartbeat_at from qw_import_job where id = ?", id.value()))
                .containsExactly((String) null);
        assertThat(mapKeys(site)).containsExactly("k1");
        worker.startForTest();
        awaitState(id, "DONE");
        assertThat(phases(id, ImportPhase.ITEMS)).containsExactly(0L, 1L);
        assertThat(mapKeys(site)).containsExactlyInAnyOrder("k1", "k2");
    }

    @Test
    void thePendingStorageKeyIsWrittenAtOnceAndClearedByTheCheckpoint() throws Exception {
        SiteId site = TestData.site(dataSource);
        UserId alice = admin(site, "alice");
        List<Object> seen = new CopyOnWriteArrayList<>();
        steps.script(ImportPhase.ITEMS, context -> {
            seen.add(context.pendingStorageKey().isPresent());
            context.batch(1, () -> {
                context.pendingStorageKey("2021/06/blob.png");
                seen.add(Jdbc.strings(
                                dataSource,
                                "select pending_storage_key from qw_import_job where id = ?",
                                context.id().value())
                        .get(0));
                return null;
            });
            seen.add(Jdbc.strings(
                            dataSource,
                            "select pending_storage_key from qw_import_job where id = ?",
                            context.id().value())
                    .get(0));
        });

        ImportId id = start(site, alice);
        awaitState(id, "DONE");
        assertThat(seen).containsExactly(false, "2021/06/blob.png", null);
    }

    // --- helpers

    /** A new thread per task, with the application's class loader, as the test thread has it. */
    private static java.util.concurrent.Executor threads() {
        ClassLoader loader = Thread.currentThread().getContextClassLoader();
        return task -> {
            Thread thread = new Thread(task);
            thread.setContextClassLoader(loader);
            thread.start();
        };
    }

    private UserId admin(SiteId site, String label) {
        UserId user = TestData.profile(dataSource, label);
        TestData.member(dataSource, site, user, "[\"administrator\"]");
        return user;
    }

    private static ImportOptions withCsv() {
        Path csv = Exports.file("ID,user_login,user_email,user_pass\n1,admin,admin@example.test,x\n");
        return new ImportOptions(true, true, true, java.util.Map.of(), Optional.of(csv), Optional.empty());
    }

    private String csvFile(ImportId id) {
        return Jdbc.strings(dataSource, "select csv_file from qw_import_job where id = ?", id.value())
                .get(0);
    }

    private static Path spoolFile(Path directory, String name, java.nio.file.attribute.FileTime modified)
            throws IOException {
        Path file = Files.writeString(directory.resolve(name), "x");
        if (modified != null) {
            Files.setLastModifiedTime(file, modified);
        }
        return file;
    }

    private CountDownLatch latch() {
        CountDownLatch latch = new CountDownLatch(1);
        latches.add(latch);
        return latch;
    }

    private static ImportSource upload() {
        return new ImportSource.Upload(Exports.file(Exports.ONE_ITEM), "one-item.xml");
    }

    private ImportId start(SiteId site, UserId user) throws Exception {
        return as(site, user, () -> imports.start(site, upload(), ImportOptions.defaults()));
    }

    private ImportStatus status(SiteId site, UserId user, ImportId id) throws Exception {
        Optional<ImportStatus> status = as(site, user, () -> imports.status(id));
        assertThat(status).isPresent();
        return status.get();
    }

    private ImportStatus cancel(SiteId site, UserId user, ImportId id) throws Exception {
        return as(site, user, () -> imports.cancel(id));
    }

    private static <T> T as(SiteId site, UserId user, java.util.concurrent.Callable<T> work) throws Exception {
        SecurityIdentity identity = Identities.user(user);
        return Identities.onSite(site, identity, work);
    }

    /** A map row for {@code key}, written in the batch, and one more post counted. */
    private static Object record(ImportContext context, String key) {
        Arc.container()
                .instance(ImportMap.class)
                .get()
                .record(context.site(), context.source(), ImportMap.Kind.POST, key, 1, context.id(), true, null, null);
        context.counts().add("posts_created");
        return null;
    }

    private List<String> mapKeys(SiteId site) {
        return Jdbc.strings(dataSource, "select old_key from qw_import_map where site_id = ?", site.value());
    }

    private List<Long> phases(ImportId id, ImportPhase phase) {
        return steps.ofJob(id.value()).stream()
                .filter(seen -> seen.phase() == phase)
                .map(TestSteps.Seen::position)
                .toList();
    }

    private String state(ImportId id) {
        return Jdbc.strings(dataSource, "select state from qw_import_job where id = ?", id.value())
                .get(0);
    }

    private String spoolFile(ImportId id) {
        return Jdbc.strings(dataSource, "select spool_file from qw_import_job where id = ?", id.value())
                .get(0);
    }

    private void ageHeartbeat(ImportId id) {
        Jdbc.update(
                dataSource,
                "update qw_import_job set heartbeat_at = " + TestDb.instant() + " where id = ?",
                TestDb.instantText("2000-01-01T00:00:00Z"),
                id.value());
    }

    /**
     * A worker crash a step causes right after a checkpoint. The checkpoint is visible before the step asks the
     * worker to stop, so a test that restarted the worker on seeing it could restart a worker that was not stopping
     * yet (a no-op) and then lose it to the step's stop. The step holds until the test has seen the checkpoint, and
     * the test restarts only once the stop was asked for, so this order is the only one.
     */
    private final class Crash {
        private final CountDownLatch seen = latch();
        private final CountDownLatch asked = latch();

        /** On the worker's thread: waits for the test, then stops the worker as a crash would. */
        void stopTheWorker() {
            try {
                if (!seen.await(WAIT.toMillis(), TimeUnit.MILLISECONDS)) {
                    throw new IllegalStateException("the test never saw the checkpoint before the crash");
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException(e);
            }
            worker.stopForTest();
            asked.countDown();
        }

        /** On the test's thread, after it saw the checkpoint: returns once the worker was asked to stop. */
        void awaitStopped() throws InterruptedException {
            seen.countDown();
            assertThat(asked.await(WAIT.toMillis(), TimeUnit.MILLISECONDS))
                    .as("the step stopped the worker")
                    .isTrue();
        }
    }

    private void awaitState(ImportId id, String state) throws InterruptedException {
        long deadline = System.nanoTime() + WAIT.toNanos();
        while (System.nanoTime() < deadline && !state.equals(state(id))) {
            Thread.sleep(50);
        }
        assertThat(state(id)).as("state of job %s", id.value()).isEqualTo(state);
    }

    /**
     * Waits for a spooled file of a job the worker ended: the worker commits the end first and deletes the files after,
     * so a test that has seen the ended row can still find the file for a moment.
     */
    private static void awaitGone(Path file) throws InterruptedException {
        long deadline = System.nanoTime() + WAIT.toNanos();
        while (System.nanoTime() < deadline && Files.exists(file)) {
            Thread.sleep(50);
        }
        assertThat(file).doesNotExist();
    }

    private void awaitRow(ImportId id, String state, ImportPhase phase, long position) throws InterruptedException {
        String expected = state + " " + phase.name() + " " + position;
        long deadline = System.nanoTime() + WAIT.toNanos();
        while (System.nanoTime() < deadline && !expected.equals(row(id))) {
            Thread.sleep(50);
        }
        assertThat(row(id)).isEqualTo(expected);
    }

    private String row(ImportId id) {
        String state = Jdbc.strings(dataSource, "select state from qw_import_job where id = ?", id.value())
                .get(0);
        String phase = Jdbc.strings(dataSource, "select phase from qw_import_job where id = ?", id.value())
                .get(0);
        long position = Jdbc.count(dataSource, "select position from qw_import_job where id = ?", id.value());
        return state + " " + phase + " " + position;
    }

    private static long spoolFiles() throws IOException {
        Path directory = Path.of(ImportWxrApp.SPOOL);
        if (!Files.isDirectory(directory)) {
            return 0;
        }
        try (Stream<Path> files = Files.list(directory)) {
            return files.count();
        }
    }
}
