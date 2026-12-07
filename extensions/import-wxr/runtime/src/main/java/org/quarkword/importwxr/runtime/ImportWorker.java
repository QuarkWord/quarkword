package org.quarkword.importwxr.runtime;

import io.quarkus.arc.Arc;
import io.quarkus.arc.ArcContainer;
import io.quarkus.runtime.ShutdownEvent;
import io.quarkus.runtime.StartupEvent;
import io.quarkus.runtime.configuration.MemorySize;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Inject;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import org.eclipse.microprofile.config.ConfigProvider;
import org.jboss.logging.Logger;
import org.quarkword.core.QuarkWordClock;
import org.quarkword.importwxr.ImportConfig;

/**
 * The node's import worker: one virtual thread, started with the application, that takes one job at a time (the
 * oldest queued job, or a running job whose heartbeat is older than {@code quarkword.import.resume-after}) and runs it.
 * With nothing to do it waits {@code quarkword.import.poll-interval}, or until {@link #wake}. When the application
 * stops, the job in progress stops before its next batch and goes back to the queue.
 */
@ApplicationScoped
public class ImportWorker {

    private static final Logger LOG = Logger.getLogger(ImportWorker.class);

    /** How long a shutdown waits for the job in progress to reach the end of its batch. */
    private static final Duration SHUTDOWN_WAIT = Duration.ofSeconds(10);

    /** Quarkus's default request body limit, in bytes. */
    private static final long DEFAULT_BODY_LIMIT = 10240L * 1024;

    @Inject
    ImportJobs jobs;

    @Inject
    ImportRun run;

    @Inject
    ImportSteps steps;

    @Inject
    ImportSpool spool;

    @Inject
    ImportConfig config;

    @Inject
    QuarkWordClock clock;

    private final Semaphore wake = new Semaphore(0);

    private Thread thread;

    private volatile boolean stopping;

    private volatile boolean requeue;

    private final ImportRun.Signal signal = new ImportRun.Signal() {
        @Override
        public boolean stopping() {
            return stopping;
        }

        @Override
        public boolean requeue() {
            return requeue;
        }
    };

    void onStart(@Observes StartupEvent event) {
        steps.validate();
        warnAboutTheBodyLimit();
        start();
    }

    void onStop(@Observes ShutdownEvent event) {
        stop(true);
    }

    /** Makes an idle worker look for jobs now. */
    public void wake() {
        wake.release();
    }

    /** Starts the worker again after {@link #stopForTest}; for tests. */
    public void startForTest() {
        start();
    }

    /**
     * Stops the worker as a crash would: the job in progress stops before its next batch and stays running, with its
     * heartbeat, until a worker takes it over. Called from the worker's own thread (by a step), it returns at once;
     * otherwise it waits for the worker to stop. For tests.
     */
    public void stopForTest() {
        stop(false);
    }

    /**
     * Stops the worker as a shutdown does: the job in progress stops before its next batch and goes back to the
     * queue; waits for the worker up to the shutdown wait. For tests.
     */
    public void stopAndRequeueForTest() {
        stop(true);
    }

    /**
     * Starts one more worker loop beside this node's, as another node's worker runs beside it; it ends with
     * {@link #stopForTest}. For tests.
     */
    public Thread startAnotherForTest() {
        return Thread.ofVirtual().name("quarkword-import-worker-other").start(this::loop);
    }

    synchronized void start() {
        if (thread != null && thread.isAlive()) {
            if (!stopping) {
                return;
            }
            join(thread, null);
        }
        stopping = false;
        requeue = false;
        wake.drainPermits();
        thread = Thread.ofVirtual().name("quarkword-import-worker").start(this::loop);
    }

    private void stop(boolean handBack) {
        Thread current;
        synchronized (this) {
            requeue = handBack;
            stopping = true;
            current = thread;
        }
        wake.release();
        if (current != null && current != Thread.currentThread()) {
            join(current, handBack ? SHUTDOWN_WAIT : null);
        }
    }

    private void loop() {
        sweep();
        while (!stopping && running()) {
            boolean worked = false;
            try {
                Instant now = clock.now();
                Optional<ImportJobEntity> job =
                        jobs.inOwnTransaction(() -> jobs.claim(now, now.minus(config.resumeAfter())));
                if (job.isPresent()) {
                    worked = true;
                    run.run(job.get(), signal);
                }
            } catch (Throwable failure) {
                if (!stopping) {
                    LOG.warn("the import worker could not take or run a job", failure);
                }
            }
            if (!worked && !stopping) {
                try {
                    wake.tryAcquire(config.pollInterval().toMillis(), TimeUnit.MILLISECONDS);
                    wake.drainPermits();
                } catch (InterruptedException e) {
                    return;
                }
            }
        }
    }

    /** The youngest a spool file no job holds may be and still be deleted. */
    private static final Duration ORPHAN_AGE = Duration.ofHours(1);

    /**
     * Deletes spool files no job holds any more (left by a crash between spooling and storing a job, or between
     * ending a job and deleting its files), once per start of the worker, on its thread.
     */
    private void sweep() {
        try {
            Duration minAge = config.resumeAfter().compareTo(ORPHAN_AGE) > 0 ? config.resumeAfter() : ORPHAN_AGE;
            int deleted = spool.sweep(jobs.inOwnTransaction(jobs::referencedFileNames), minAge, clock.now());
            if (deleted > 0) {
                LOG.infof("%d import spool files no job held were deleted", deleted);
            }
        } catch (RuntimeException e) {
            LOG.warn("the import spool could not be swept", e);
        }
    }

    /** Whether the application is up: a start that failed after this worker started stops it. */
    private static boolean running() {
        ArcContainer container = Arc.container();
        return container != null && container.isRunning();
    }

    private static void join(Thread thread, Duration wait) {
        try {
            if (wait == null) {
                thread.join();
            } else {
                thread.join(wait);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    /** An upload cannot be larger than the request body limit: say so when the import limit is above it. */
    private void warnAboutTheBodyLimit() {
        long body = ConfigProvider.getConfig()
                .getOptionalValue("quarkus.http.limits.max-body-size", MemorySize.class)
                .map(MemorySize::asLongValue)
                .orElse(DEFAULT_BODY_LIMIT);
        bodyLimitWarning(config.maxSize().map(MemorySize::asLongValue), body).ifPresent(LOG::warn);
    }

    /** The warning for an import limit above the request body limit {@code body}; none when it is not above it. */
    static Optional<String> bodyLimitWarning(Optional<Long> importLimit, long body) {
        if (importLimit.isEmpty() || importLimit.get() <= body) {
            return Optional.empty();
        }
        return Optional.of("quarkword.import.max-size (" + importLimit.get()
                + " bytes) is above quarkus.http.limits.max-body-size (" + body
                + " bytes): uploads stop at the body limit; import larger files from a server path"
                + " (quarkword.import.allowed-directories)");
    }
}
