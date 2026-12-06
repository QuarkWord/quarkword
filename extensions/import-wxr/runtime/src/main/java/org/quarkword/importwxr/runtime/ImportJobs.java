package org.quarkword.importwxr.runtime;

import com.fasterxml.jackson.databind.JsonNode;
import io.quarkus.arc.Arc;
import io.quarkus.arc.ManagedContext;
import io.quarkus.hibernate.orm.panache.PanacheRepositoryBase;
import io.quarkus.narayana.jta.QuarkusTransaction;
import jakarta.enterprise.context.ApplicationScoped;
import java.nio.file.Path;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.Callable;
import org.hibernate.Session;
import org.quarkword.core.SiteId;
import org.quarkword.importwxr.ImportId;
import org.quarkword.importwxr.ImportPhase;
import org.quarkword.importwxr.ImportState;
import org.quarkword.persistence.SiteScopedNativeSql;
import org.quarkword.persistence.runtime.Dialects;

/**
 * The job store. Jobs are inserted as entities; every later change is one targeted statement, and those a worker
 * makes name the version it claimed: when another worker took the job over (its heartbeat had grown old), the
 * statement changes nothing and the worker gives the job up. Statements that name no site read or change one job by
 * its id, or pick the next job of any site for the worker.
 */
@ApplicationScoped
@SiteScopedNativeSql
public class ImportJobs implements PanacheRepositoryBase<ImportJobEntity, Long> {

    private static final String BY_ID = "select * from qw_import_job where id = ?1";

    private static final String OF_SITE =
            "select * from qw_import_job where site_id = ?1 order by created_at desc, id desc";

    private static final String ACTIVE_ON = "select count(*) from qw_import_job where active_site_id = ?1";

    // every site's jobs: the worker takes the oldest queued job, or a running one whose worker stopped beating
    private static final String NEXT = "select id from qw_import_job where state = 'QUEUED' or (state = 'RUNNING'"
            + " and (heartbeat_at is null or heartbeat_at < ?1)) order by id limit 1 for update";

    private static final String CLAIM =
            "update qw_import_job set state = 'RUNNING', version = version + 1," + " heartbeat_at = ?1 where id = ?2";

    private static final String HEARTBEAT =
            "update qw_import_job set heartbeat_at = ?1 where id = ?2 and version = ?3" + " and state = 'RUNNING'";

    private static final String CONTROL =
            "select version, cancel_requested, user_id from qw_import_job where id = ?1 and site_id = ?2";

    private static final String FIRST_PASS = "update qw_import_job set total = ?1, base_site_url = ?2"
            + " where id = ?3 and version = ?4 and state = 'RUNNING'";

    private static final String CLEAR_CSV =
            "update qw_import_job set csv_file = null where id = ?1 and version = ?2 and state = 'RUNNING'";

    private static final String PENDING_KEY = "update qw_import_job set pending_storage_key = ?1 where id = ?2"
            + " and version = ?3 and state = 'RUNNING'";

    // every site's jobs: the files that queued and running jobs still hold
    private static final String REFERENCED =
            "select spool_file, csv_file from qw_import_job" + " where spool_file is not null or csv_file is not null";

    private static final String REQUEUE = "update qw_import_job set state = 'QUEUED', heartbeat_at = null"
            + " where id = ?1 and version = ?2 and state = 'RUNNING'";

    private static final String REQUEST_CANCEL =
            "update qw_import_job set cancel_requested = true where id = ?1" + " and state in ('QUEUED', 'RUNNING')";

    // a queued job no worker ever took holds no work to undo: it ends at once
    private static final String CANCEL_UNSTARTED = "update qw_import_job set state = 'CANCELLED',"
            + " cancel_requested = true, finished_at = ?1, active_site_id = null, spool_file = null, csv_file = null"
            + " where id = ?2 and state = 'QUEUED' and version = 0";

    /**
     * Runs {@code work} in a transaction of its own, with a request context activated for it when none is active: for
     * the worker's thread and for reads that must not join the caller's transaction.
     */
    public <T> T inOwnTransaction(Callable<T> work) {
        ManagedContext requests = Arc.container().requestContext();
        boolean activated = !requests.isActive();
        if (activated) {
            requests.activate();
        }
        try {
            return QuarkusTransaction.requiringNew().call(work);
        } finally {
            if (activated) {
                requests.terminate();
            }
        }
    }

    /** The job, whatever its site. */
    public Optional<ImportJobEntity> byId(ImportId id) {
        return session()
                .createNativeQuery(BY_ID, ImportJobEntity.class)
                .setParameter(1, id.value())
                .getResultStream()
                .findFirst();
    }

    /** The site's jobs, newest first. */
    public List<ImportJobEntity> ofSite(SiteId site, int limit) {
        return session()
                .createNativeQuery(OF_SITE, ImportJobEntity.class)
                .setParameter(1, site.value())
                .setMaxResults(limit)
                .getResultList();
    }

    /** Whether the site has a queued or running job. */
    public boolean activeOn(SiteId site) {
        return session()
                        .createNativeQuery(ACTIVE_ON, Long.class)
                        .setParameter(1, site.value())
                        .getSingleResult()
                > 0;
    }

    /**
     * Takes the next job for this worker: the oldest queued one, or a running one whose heartbeat is older than
     * {@code staleBefore}. It becomes running with a new version and a fresh heartbeat. Call it in a transaction.
     */
    public Optional<ImportJobEntity> claim(Instant now, Instant staleBefore) {
        Session session = session();
        List<Long> next = session.createNativeQuery(NEXT, Long.class)
                .setParameter(1, staleBefore)
                .getResultList();
        if (next.isEmpty()) {
            return Optional.empty();
        }
        long id = next.get(0);
        session.createNativeMutationQuery(CLAIM)
                .setParameter(1, now)
                .setParameter(2, id)
                .executeUpdate();
        return byId(ImportId.of(id));
    }

    /** Keeps the claim alive; false when the job is no longer this worker's. Call it in a transaction. */
    public boolean heartbeat(ImportId id, int version, Instant now) {
        return session()
                        .createNativeMutationQuery(HEARTBEAT)
                        .setParameter(1, now)
                        .setParameter(2, id.value())
                        .setParameter(3, version)
                        .executeUpdate()
                == 1;
    }

    /** What decides whether a batch may run, read in the batch's transaction. */
    public record Control(int version, boolean cancelRequested, Optional<Long> user) {}

    public Optional<Control> control(ImportId id, SiteId site) {
        List<Object[]> rows = session()
                .createNativeQuery(CONTROL, Object[].class)
                .setParameter(1, id.value())
                .setParameter(2, site.value())
                .getResultList();
        if (rows.isEmpty()) {
            return Optional.empty();
        }
        Object[] row = rows.get(0);
        return Optional.of(new Control(
                ((Number) row[0]).intValue(),
                bool(row[1]),
                Optional.ofNullable((Number) row[2]).map(Number::longValue)));
    }

    /**
     * Writes a batch's checkpoint in the batch's transaction: the phase and position reached, the counts, authors and
     * problems so far, a fresh heartbeat, and no pending storage key (the batch's files are committed with it).
     * False when the job is no longer this worker's.
     */
    public boolean checkpoint(
            ImportId id,
            int version,
            ImportPhase phase,
            long position,
            JsonNode counts,
            JsonNode authors,
            JsonNode problems,
            Instant now) {
        Session session = session();
        String sql = "update qw_import_job set phase = ?1, position = ?2, counts = " + json(session, 3)
                + ", authors = " + json(session, 4) + ", problems = " + json(session, 5)
                + ", heartbeat_at = ?6, pending_storage_key = null where id = ?7 and version = ?8 and state = 'RUNNING'";
        return session.createNativeMutationQuery(sql)
                        .setParameter(1, phase.name())
                        .setParameter(2, position)
                        .setParameter(3, counts.toString())
                        .setParameter(4, authors.toString())
                        .setParameter(5, problems.toString())
                        .setParameter(6, now)
                        .setParameter(7, id.value())
                        .setParameter(8, version)
                        .executeUpdate()
                == 1;
    }

    /** Stores what the first pass over the file found. Call it in a transaction. */
    public boolean firstPass(ImportId id, int version, long total, String baseSiteUrl) {
        return session()
                        .createNativeMutationQuery(FIRST_PASS)
                        .setParameter(1, total)
                        .setParameter(2, baseSiteUrl)
                        .setParameter(3, id.value())
                        .setParameter(4, version)
                        .executeUpdate()
                == 1;
    }

    /** Forgets the users CSV, whose file the caller deletes. Call it in a transaction. */
    public boolean clearCsv(ImportId id, int version) {
        return session()
                        .createNativeMutationQuery(CLEAR_CSV)
                        .setParameter(1, id.value())
                        .setParameter(2, version)
                        .executeUpdate()
                == 1;
    }

    /**
     * Ends the job in {@code state} with its final counts, authors and problems; it holds no files and no longer
     * blocks a new import of its site. Call it in a transaction.
     */
    public boolean finish(
            ImportId id,
            int version,
            ImportState state,
            Instant now,
            JsonNode counts,
            JsonNode authors,
            JsonNode problems) {
        Session session = session();
        String sql = "update qw_import_job set state = ?1, finished_at = ?2, active_site_id = null, spool_file = null,"
                + " csv_file = null, pending_storage_key = null, heartbeat_at = ?2, counts = " + json(session, 3)
                + ", authors = " + json(session, 4) + ", problems = " + json(session, 5)
                + " where id = ?6 and version = ?7 and state = 'RUNNING'";
        return session.createNativeMutationQuery(sql)
                        .setParameter(1, state.name())
                        .setParameter(2, now)
                        .setParameter(3, counts.toString())
                        .setParameter(4, authors.toString())
                        .setParameter(5, problems.toString())
                        .setParameter(6, id.value())
                        .setParameter(7, version)
                        .executeUpdate()
                == 1;
    }

    /**
     * Records the storage key a store is about to write; false when the job is no longer this worker's. Call it in a
     * transaction of its own: the batch's checkpoint clears the key.
     */
    public boolean pendingStorageKey(ImportId id, int version, String key) {
        return session()
                        .createNativeMutationQuery(PENDING_KEY)
                        .setParameter(1, key)
                        .setParameter(2, id.value())
                        .setParameter(3, version)
                        .executeUpdate()
                == 1;
    }

    /** The file names (without directory) of the spooled files jobs still hold, whatever their site. */
    public Set<String> referencedFileNames() {
        Set<String> names = new HashSet<>();
        for (Object[] row :
                session().createNativeQuery(REFERENCED, Object[].class).getResultList()) {
            for (Object file : row) {
                if (file != null) {
                    Path name = Path.of(file.toString()).getFileName();
                    if (name != null) {
                        names.add(name.toString());
                    }
                }
            }
        }
        return names;
    }

    /** Hands a running job back to the queue, where any worker takes it at once. Call it in a transaction. */
    public boolean requeue(ImportId id, int version) {
        return session()
                        .createNativeMutationQuery(REQUEUE)
                        .setParameter(1, id.value())
                        .setParameter(2, version)
                        .executeUpdate()
                == 1;
    }

    /** Asks a queued or running job to stop. Call it in a transaction. */
    public boolean requestCancel(ImportId id) {
        return session()
                        .createNativeMutationQuery(REQUEST_CANCEL)
                        .setParameter(1, id.value())
                        .executeUpdate()
                == 1;
    }

    /** Cancels a queued job no worker ever took; false otherwise. Call it in a transaction. */
    public boolean cancelUnstarted(ImportId id, Instant now) {
        return session()
                        .createNativeMutationQuery(CANCEL_UNSTARTED)
                        .setParameter(1, now)
                        .setParameter(2, id.value())
                        .executeUpdate()
                == 1;
    }

    private Session session() {
        return getEntityManager().unwrap(Session.class);
    }

    private static String json(Session session, int parameter) {
        return Dialects.postgresql(session) ? "cast(?" + parameter + " as json)" : "?" + parameter;
    }

    private static boolean bool(Object value) {
        if (value instanceof Boolean flag) {
            return flag;
        }
        return value instanceof Number number && number.intValue() != 0;
    }
}
