package org.quarkword.importwxr.runtime;

import io.quarkus.arc.All;
import io.quarkus.narayana.jta.QuarkusTransaction;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import org.jboss.logging.Logger;
import org.quarkword.core.QuarkWordClock;
import org.quarkword.core.UserId;
import org.quarkword.importwxr.AuthorOutcome;
import org.quarkword.importwxr.ImportConfig;
import org.quarkword.importwxr.ImportException;
import org.quarkword.importwxr.ImportId;
import org.quarkword.importwxr.ImportPhase;
import org.quarkword.importwxr.ImportProblem;
import org.quarkword.importwxr.ImportState;
import org.quarkword.lib.wxr.WxrException;
import org.quarkword.lib.wxr.WxrProblem;
import org.quarkword.persistence.SiteScope;
import org.quarkword.security.Capabilities;
import org.quarkword.security.RunAs;
import org.quarkword.security.SystemIdentity;
import org.quarkword.taxonomy.TermCounting;

/**
 * Runs one claimed job from its stored phase and position to its end: the first pass over the file, then each phase's
 * step, then DONE. A job that must stop (cancelled, its user lost {@code import}, an error) runs the abort hooks and
 * ends FAILED or CANCELLED. A job whose worker stops is left running, or handed back to the queue when the worker
 * stops for a shutdown; a job another worker took over is left alone. A job that ends loses its spooled files.
 */
@ApplicationScoped
public class ImportRun implements ImportContext.Batches, AbortContext.SystemWork {

    private static final Logger LOG = Logger.getLogger(ImportRun.class);

    /** The capability a job's user needs on the site, checked before every batch. */
    static final String IMPORT = "import";

    /** The problem of a job that stopped on an error QuarkWord did not expect. */
    static final String FAILED = "quarkword_import_failed";

    /** The problem of a job whose file could not be read. */
    static final String UNREADABLE = "quarkword_import_unreadable";

    /** The problem of a job whose file lists more authors and term definitions than the limit. */
    static final String TOO_MANY_DEFINITIONS = "quarkword_import_too_many_definitions";

    /** What the worker tells a run. */
    public interface Signal {
        /** Whether the worker is stopping: the run stops before its next batch. */
        boolean stopping();

        /** Whether a run that stops for that reason hands its job back to the queue. */
        boolean requeue();
    }

    @Inject
    ImportJobs jobs;

    @Inject
    ImportSteps steps;

    @Inject
    @All
    List<ImportAbortHook> abortHooks;

    @Inject
    ImportSpool spool;

    @Inject
    ImportConfig config;

    @Inject
    SiteScope siteScope;

    @Inject
    RunAs runAs;

    @Inject
    SystemIdentity system;

    @Inject
    Capabilities capabilities;

    @Inject
    TermCounting counting;

    @Inject
    QuarkWordClock clock;

    /** The signal of the run on this thread; set while a run is in progress. */
    private final ThreadLocal<Signal> signals = new ThreadLocal<>();

    /** Runs the claimed {@code job} on the calling thread until it ends or must stop. */
    public void run(ImportJobEntity job, Signal signal) {
        ImportId id = ImportId.of(job.id);
        signals.set(signal);
        Heartbeat heartbeat = new Heartbeat(id, job.version);
        ImportContext context = null;
        try {
            context = context(job);
            if (job.cancelRequested) {
                throw new ImportStopped(ImportStopped.Reason.CANCELLED);
            }
            if (job.userId == null) {
                throw new ImportStopped(ImportStopped.Reason.FORBIDDEN);
            }
            FirstPass first = context.firstPass();
            if (!jobs.inOwnTransaction(() -> jobs.firstPass(id, job.version, first.items(), first.baseSiteUrl()))) {
                throw new ImportStopped(ImportStopped.Reason.LOST);
            }
            // the report adds what the reader repaired last: its slots are kept free from the start
            ReportStep.reserve(context);
            // before any step runs (a step may act before its first batch): the claim, cancel and the capability
            transact(context, context.phase, context.position, null);
            ImportPhase[] phases = ImportPhase.values();
            for (int i = context.phase.ordinal(); i < phases.length; i++) {
                ImportPhase phase = phases[i];
                if (phase != context.phase) {
                    enter(context, phase);
                }
                Optional<ImportStep> step = steps.of(phase);
                if (step.isPresent()) {
                    step.get().run(context);
                }
                if (phase == ImportPhase.AUTHORS) {
                    dropUsersCsv(context, job);
                }
            }
            finish(context, job, ImportState.DONE, null);
        } catch (ImportStopped stopped) {
            stop(context, job, signal, stopped.reason());
        } catch (FirstPass.NotWxr refused) {
            if (!leftForLater(signal, job, refused)) {
                WxrProblem repair = refused.problem();
                abort(
                        context,
                        job,
                        ImportState.FAILED,
                        new ImportProblem(
                                ReportStep.WXR + repair.kind().name().toLowerCase(Locale.ROOT),
                                repair.line(),
                                repair.column(),
                                Optional.empty(),
                                FirstPass.NotWxr.MESSAGE));
            }
        } catch (FirstPass.TooManyDefinitions refused) {
            if (!leftForLater(signal, job, refused)) {
                abort(
                        context,
                        job,
                        ImportState.FAILED,
                        ImportProblem.of(
                                TOO_MANY_DEFINITIONS,
                                "The export lists more than " + refused.limit()
                                        + " authors and term definitions, the most an import reads"
                                        + " (quarkword.import.max-definitions): nothing was imported."));
            }
        } catch (WxrException unreadable) {
            if (!leftForLater(signal, job, unreadable)) {
                abort(
                        context,
                        job,
                        ImportState.FAILED,
                        new ImportProblem(
                                UNREADABLE,
                                unreadable.line(),
                                unreadable.column(),
                                Optional.empty(),
                                "The file could not be read as a WordPress export: " + unreadable.getMessage()));
            }
        } catch (Exception | Error failure) {
            if (!leftForLater(signal, job, failure)) {
                LOG.errorf(
                        failure,
                        "import %d of site %d failed",
                        id.value(),
                        job.site().value());
                abort(
                        context,
                        job,
                        ImportState.FAILED,
                        ImportProblem.of(FAILED, "The import stopped on an unexpected error."));
            }
        } finally {
            heartbeat.stop();
            signals.remove();
        }
    }

    /** The context of the claimed job, from its stored row; throws when the row cannot be read. */
    private ImportContext context(ImportJobEntity job) {
        Optional<Path> csv = Optional.ofNullable(job.csvFile).map(Path::of);
        return new ImportContext(
                this,
                ImportId.of(job.id),
                job.site(),
                job.userId == null ? null : UserId.of(job.userId),
                job.version,
                JobJson.options(job.options, csv),
                Path.of(Objects.requireNonNull(job.spoolFile, "the job has no spooled file")),
                csv,
                config,
                ImportPhase.valueOf(job.phase),
                job.position,
                JobJson.counts(job.counts),
                JobJson.problems(job.problems, config.maxProblems()),
                JobJson.authors(job.authors),
                job.pendingStorageKey,
                job.createdAt);
    }

    /**
     * When the worker is stopping, a failure is its stop, not the job's: the job is left for a later worker, back in
     * the queue when the worker stops for a shutdown and the database still answers.
     */
    private boolean leftForLater(Signal signal, ImportJobEntity job, Throwable failure) {
        if (!signal.stopping()) {
            return false;
        }
        LOG.debugf(failure, "import %d interrupted by the worker's stop", job.id);
        if (signal.requeue()) {
            try {
                jobs.inOwnTransaction(() -> jobs.requeue(ImportId.of(job.id), job.version));
            } catch (RuntimeException e) {
                LOG.debugf(e, "import %d stays running until its heartbeat grows old", job.id);
            }
        }
        return true;
    }

    private void stop(ImportContext context, ImportJobEntity job, Signal signal, ImportStopped.Reason reason) {
        switch (reason) {
            case CANCELLED -> abort(context, job, ImportState.CANCELLED, null);
            case FORBIDDEN -> {
                ImportException forbidden = ImportException.forbidden();
                abort(context, job, ImportState.FAILED, ImportProblem.of(forbidden.code(), forbidden.getMessage()));
            }
            case WORKER_STOPPING -> {
                if (signal.requeue()) {
                    jobs.inOwnTransaction(() -> jobs.requeue(ImportId.of(job.id), job.version));
                }
            }
            case LOST -> lost(job);
        }
    }

    /** Leaves a job another worker took over; when its row is gone (its site was deleted), removes its files. */
    private void lost(ImportJobEntity job) {
        if (jobs.inOwnTransaction(() -> jobs.byId(ImportId.of(job.id))).isEmpty()) {
            LOG.infof("import %d no longer exists; its files are removed", job.id);
            spool.delete(job.spoolFile);
            spool.delete(job.csvFile);
        } else {
            LOG.infof("import %d was taken over by another worker", job.id);
        }
    }

    private void enter(ImportContext context, ImportPhase phase) {
        transact(context, phase, 0, null);
    }

    @Override
    public <T> T batch(ImportContext context, long nextPosition, ImportContext.Work<T> work) {
        return transact(context, context.phase, nextPosition, work);
    }

    private <T> T transact(ImportContext context, ImportPhase phase, long nextPosition, ImportContext.Work<T> work) {
        Signal signal = signals.get();
        if (signal != null && signal.stopping()) {
            throw new ImportStopped(ImportStopped.Reason.WORKER_STOPPING);
        }
        Counts counts = context.counts.copy();
        Problems problems = context.problems.copy();
        List<AuthorOutcome> authors = new ArrayList<>(context.authors);
        List<T> result = new ArrayList<>(1);
        ImportStopped.Reason refused;
        try {
            refused = siteScope.call(context.site(), () -> {
                Optional<ImportJobs.Control> control = jobs.control(context.id(), context.site());
                if (control.isEmpty() || control.get().version() != context.version) {
                    return ImportStopped.Reason.LOST;
                }
                if (control.get().cancelRequested()) {
                    return ImportStopped.Reason.CANCELLED;
                }
                if (control.get().user().isEmpty() || context.user() == null) {
                    return ImportStopped.Reason.FORBIDDEN;
                }
                try {
                    return runAs.call(context.user(), () -> {
                        if (!capabilities.can(IMPORT)) {
                            return ImportStopped.Reason.FORBIDDEN;
                        }
                        if (work != null) {
                            result.add(deferred(work));
                        }
                        if (!jobs.checkpoint(
                                context.id(),
                                context.version,
                                phase,
                                nextPosition,
                                JobJson.counts(context.counts),
                                JobJson.authors(context.authors),
                                JobJson.problems(context.problems),
                                clock.now())) {
                            throw new ImportStopped(ImportStopped.Reason.LOST);
                        }
                        return null;
                    });
                } catch (RunAs.UnknownUserException deleted) {
                    return ImportStopped.Reason.FORBIDDEN;
                }
            });
        } catch (RuntimeException e) {
            restore(context, counts, problems, authors);
            throw e;
        } catch (Exception e) {
            restore(context, counts, problems, authors);
            throw new IllegalStateException(e);
        }
        if (refused != null) {
            restore(context, counts, problems, authors);
            throw new ImportStopped(refused);
        }
        context.phase = phase;
        context.position = nextPosition;
        return result.isEmpty() ? null : result.get(0);
    }

    @Override
    public <T> T outside(ImportContext context, ImportContext.Work<T> work) {
        Signal signal = signals.get();
        if (signal != null && signal.stopping()) {
            throw new ImportStopped(ImportStopped.Reason.WORKER_STOPPING);
        }
        List<T> result = new ArrayList<>(1);
        ImportStopped.Reason refused;
        try {
            refused = siteScope.call(context.site(), () -> {
                Optional<ImportJobs.Control> control = jobs.control(context.id(), context.site());
                if (control.isEmpty() || control.get().version() != context.version) {
                    return ImportStopped.Reason.LOST;
                }
                if (control.get().cancelRequested()) {
                    return ImportStopped.Reason.CANCELLED;
                }
                if (control.get().user().isEmpty() || context.user() == null) {
                    return ImportStopped.Reason.FORBIDDEN;
                }
                try {
                    return runAs.call(context.user(), () -> {
                        if (!capabilities.can(IMPORT)) {
                            return ImportStopped.Reason.FORBIDDEN;
                        }
                        // the scope's own transaction, which has written nothing, ends here: the work may take long
                        QuarkusTransaction.commit();
                        T value;
                        try {
                            value = work.run();
                        } catch (Exception | Error thrown) {
                            // the scope ends the transaction it began: it finds a new one, begun now
                            try {
                                QuarkusTransaction.begin();
                            } catch (RuntimeException | Error beginFailure) {
                                thrown.addSuppressed(beginFailure);
                            }
                            throw thrown;
                        }
                        QuarkusTransaction.begin();
                        result.add(value);
                        return null;
                    });
                } catch (RunAs.UnknownUserException deleted) {
                    return ImportStopped.Reason.FORBIDDEN;
                }
            });
        } catch (RuntimeException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
        if (refused != null) {
            throw new ImportStopped(refused);
        }
        return result.isEmpty() ? null : result.get(0);
    }

    /** Runs the work with term counting deferred; a checked exception passes through unchanged. */
    private <T> T deferred(ImportContext.Work<T> work) throws Exception {
        Exception[] thrown = new Exception[1];
        T value = counting.deferred(() -> {
            try {
                return work.run();
            } catch (RuntimeException e) {
                throw e;
            } catch (Exception e) {
                thrown[0] = e;
                return null;
            }
        });
        if (thrown[0] != null) {
            throw thrown[0];
        }
        return value;
    }

    private static void restore(ImportContext context, Counts counts, Problems problems, List<AuthorOutcome> authors) {
        context.counts.restore(counts);
        context.problems.restore(problems);
        context.authors.clear();
        context.authors.addAll(authors);
    }

    @Override
    public <T> T asSystem(AbortContext context, ImportContext.Work<T> work) {
        try {
            return siteScope.call(context.site(), () -> {
                Optional<ImportJobs.Control> control = jobs.control(context.id(), context.site());
                if (control.isEmpty() || control.get().version() != context.version) {
                    throw new ImportStopped(ImportStopped.Reason.LOST);
                }
                return system.call(work::run);
            });
        } catch (RuntimeException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    @Override
    public boolean pendingStorageKey(ImportContext context, String key) {
        return jobs.inOwnTransaction(() -> jobs.pendingStorageKey(context.id(), context.version, key));
    }

    private void dropUsersCsv(ImportContext context, ImportJobEntity job) {
        if (job.csvFile == null) {
            return;
        }
        if (!jobs.inOwnTransaction(() -> jobs.clearCsv(context.id(), context.version))) {
            throw new ImportStopped(ImportStopped.Reason.LOST);
        }
        spool.delete(job.csvFile);
        context.forgetUsersCsv();
    }

    /**
     * Ends a job that must stop: adds {@code problem}, runs the abort hooks, then ends it in {@code state}. The hooks
     * run first so that a stop during them leaves a job that stops again, and runs them again, when it is taken up.
     * {@code context} is null when the job's stored state could not be read.
     */
    private void abort(ImportContext context, ImportJobEntity job, ImportState state, ImportProblem problem) {
        if (context != null) {
            // the report will not run: the slots kept for it are free again
            context.problems.reserve(0);
            if (problem != null) {
                context.problems.add(problem);
            }
        }
        AbortContext aborting = new AbortContext(this, ImportId.of(job.id), job.site(), job.version, state);
        for (ImportAbortHook hook : abortHooks) {
            try {
                hook.aborted(aborting);
            } catch (ImportStopped lost) {
                lost(job);
                return;
            } catch (Exception | Error failure) {
                LOG.errorf(failure, "a hook of import %d failed after the import stopped", job.id);
            }
        }
        finish(context, job, state, context == null ? problem : null);
    }

    /**
     * Ends the job in {@code state} with the context's counts, authors and problems, or, without a context, with none
     * but {@code problem}, then removes its files.
     */
    private void finish(ImportContext context, ImportJobEntity job, ImportState state, ImportProblem problem) {
        Counts counts = context == null ? Counts.empty() : context.counts;
        List<AuthorOutcome> authors = context == null ? List.of() : context.authors;
        Problems problems = context == null ? Problems.empty(config.maxProblems()) : context.problems;
        if (context == null && problem != null) {
            problems.add(problem);
        }
        boolean ended = jobs.inOwnTransaction(() -> jobs.finish(
                ImportId.of(job.id),
                job.version,
                state,
                clock.now(),
                JobJson.counts(counts),
                JobJson.authors(authors),
                JobJson.problems(problems)));
        if (!ended) {
            lost(job);
            return;
        }
        spool.delete(job.spoolFile);
        spool.delete(job.csvFile);
    }

    /** How often a running job's heartbeat is written: a quarter of the takeover age, between 1 s and 1 min. */
    Duration heartbeatInterval() {
        Duration quarter = config.resumeAfter().dividedBy(4);
        if (quarter.compareTo(Duration.ofSeconds(1)) < 0) {
            return Duration.ofSeconds(1);
        }
        return quarter.compareTo(Duration.ofMinutes(1)) > 0 ? Duration.ofMinutes(1) : quarter;
    }

    /** Keeps a running job's heartbeat fresh while a long batch runs, on a thread of its own. */
    private final class Heartbeat {

        private final Semaphore stop = new Semaphore(0);

        Heartbeat(ImportId id, int version) {
            Duration interval = heartbeatInterval();
            Thread.ofVirtual().name("quarkword-import-heartbeat").start(() -> {
                while (true) {
                    try {
                        if (stop.tryAcquire(interval.toMillis(), TimeUnit.MILLISECONDS)) {
                            return;
                        }
                    } catch (InterruptedException e) {
                        return;
                    }
                    try {
                        if (!jobs.inOwnTransaction(() -> jobs.heartbeat(id, version, clock.now()))) {
                            return;
                        }
                    } catch (RuntimeException e) {
                        LOG.debugf(e, "the heartbeat of import %d could not be written", id.value());
                    }
                }
            });
        }

        void stop() {
            stop.release();
        }
    }
}
